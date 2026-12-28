package dev.otectus.mcaactivities.core.logistics;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Pure-Java multi-factor storage container routing scorer and profession affinity calculator.
 *
 * <p>Integrates Townstead building types, Townstead {@code StorageRoles} &amp; {@code BuildingStorageRoles},
 * MCA Reborn buildings, nearby profession workstations, existing chest item consolidation, and
 * standalone fallbacks so items always route to the most contextually appropriate unlocked storage.
 */
public final class StorageRoutingScorer {

    public record StorageCandidate(
            long packedPos,
            double distSq,
            boolean hasFreeSpaceForItem,
            boolean containsSameItem,
            boolean containsSameCategory,
            boolean isEmptyContainer,
            String buildingType,            // MCA or Townstead building type (lowercase)
            String buildingFamily,          // Townstead building family (lowercase)
            Set<String> buildingStorageRoles, // Townstead BuildingStorageRoles (e.g. "townstead:equipment")
            Set<String> blockStorageRoles,    // Townstead StorageRoles semantic roles (e.g. "STORAGE","INPUTS","OUTPUTS","TOOLS","RESERVES")
            Set<String> blockCategoryHints,   // Tags like "food_storage", "valuable_storage", "workshop_storage"
            Set<String> nearbyWorkstations,   // Block ids of nearby workstations (e.g. "minecraft:blast_furnace")
            int otherClaimants,
            boolean claimedInTownstead
    ) {}

    public record ScoredCandidate(StorageCandidate candidate, double score) {}

    private StorageRoutingScorer() {}

    /**
     * Scores and orders all accessible containers with free space for the given classified item.
     * Higher score = better destination.
     */
    public static List<ScoredCandidate> rankContainers(ItemClassificationEngine.ClassificationResult classification,
                                                       String itemId,
                                                       String villagerProfessionId,
                                                       boolean preferExistingContainers,
                                                       Map<ItemCategory, List<String>> configBuildingOverrides,
                                                       List<StorageCandidate> candidates) {
        if (classification == null || candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        ItemCategory category = classification.category();
        String prof = villagerProfessionId == null ? "" : villagerProfessionId.toLowerCase(Locale.ROOT);
        List<String> configBuildings = configBuildingOverrides != null
                ? configBuildingOverrides.getOrDefault(category, List.of()) : List.of();

        return candidates.stream()
                .filter(StorageCandidate::hasFreeSpaceForItem)
                .map(c -> new ScoredCandidate(c, scoreSingle(c, classification, itemId, prof,
                        preferExistingContainers, configBuildings)))
                .sorted(Comparator.comparingDouble(ScoredCandidate::score).reversed())
                .toList();
    }

    public static Optional<StorageCandidate> selectBest(ItemClassificationEngine.ClassificationResult classification,
                                                        String itemId,
                                                        String villagerProfessionId,
                                                        boolean preferExistingContainers,
                                                        Map<ItemCategory, List<String>> configBuildingOverrides,
                                                        List<StorageCandidate> candidates) {
        List<ScoredCandidate> ranked = rankContainers(classification, itemId, villagerProfessionId,
                preferExistingContainers, configBuildingOverrides, candidates);
        return ranked.isEmpty() ? Optional.empty() : Optional.of(ranked.get(0).candidate());
    }

    public static double scoreSingle(StorageCandidate c,
                                     ItemClassificationEngine.ClassificationResult cls,
                                     String itemId,
                                     String villagerProfession,
                                     boolean preferExistingContainers,
                                     List<String> configBuildings) {
        ItemCategory cat = cls.category();
        double score = 100.0;

        // Distance penalty (smooth so specialized buildings across the village still win over random nearby boxes,
        // while among equal-role chests the nearest wins cleanly)
        double dist = Math.sqrt(Math.max(0.0, c.distSq()));
        score -= dist * 1.4;

        // Congestion spreading
        score -= c.otherClaimants() * 22.0;
        if (c.claimedInTownstead()) {
            score -= 12.0;
        }

        // 1. Datapack & config building/role/workstation overrides (highest specificity)
        String bldg = ((c.buildingType() == null ? "" : c.buildingType()) + " "
                + (c.buildingFamily() == null ? "" : c.buildingFamily())).toLowerCase(Locale.ROOT);
        for (String prefB : cls.preferredBuildings()) {
            if (!prefB.isBlank() && bldg.contains(prefB.toLowerCase(Locale.ROOT))) {
                score += 95.0;
                break;
            }
        }
        for (String cfgB : configBuildings) {
            if (!cfgB.isBlank() && bldg.contains(cfgB.toLowerCase(Locale.ROOT))) {
                score += 85.0;
                break;
            }
        }
        for (String prefRole : cls.preferredStorageRoles()) {
            String nr = prefRole.toLowerCase(Locale.ROOT);
            if (containsIgnoreCase(c.buildingStorageRoles(), nr) || containsIgnoreCase(c.blockStorageRoles(), nr)) {
                score += 80.0;
                break;
            }
        }
        for (String prefWs : cls.preferredWorkstations()) {
            if (containsIgnoreCase(c.nearbyWorkstations(), prefWs.toLowerCase(Locale.ROOT))) {
                score += 65.0;
                break;
            }
        }

        // 2. Semantic category -> building / Townstead role / tag / workstation affinity
        score += buildingAndRoleAffinity(cat, bldg, c.buildingStorageRoles(), c.blockStorageRoles(),
                c.blockCategoryHints(), c.nearbyWorkstations(), itemId, villagerProfession);

        // 3. Stack consolidation & existing-category cohesion (keeps player & standalone chests tidy!)
        if (preferExistingContainers) {
            if (c.containsSameItem()) {
                score += 55.0;
            } else if (c.containsSameCategory()) {
                score += 28.0;
            } else if (c.isEmptyContainer()) {
                score += 6.0; // Clean empty container preferred over unrelated mixed chest
            } else {
                score -= 12.0; // Avoid dumping unrelated items into already-sorted specialized chest
            }
        }

        // 4. Penalize Townstead DISPLAY-only shelves when normal storage exists
        if (containsIgnoreCase(c.blockStorageRoles(), "display") && !containsIgnoreCase(c.blockStorageRoles(), "storage")) {
            score -= 30.0;
        }

        return score;
    }

    private static double buildingAndRoleAffinity(ItemCategory cat,
                                                  String bldg,
                                                  Set<String> buildingRoles,
                                                  Set<String> blockRoles,
                                                  Set<String> tagHints,
                                                  Set<String> workstations,
                                                  String itemId,
                                                  String prof) {
        double bonus = 0.0;
        String idLow = itemId == null ? "" : itemId.toLowerCase(Locale.ROOT);

        switch (cat) {
            case FOOD_READY -> {
                if (matchesAny(bldg, "pantry", "kitchen", "bakery", "dining", "tavern", "inn", "restaurant", "cafe", "granary", "butcher", "cellar")) {
                    bonus += 72.0;
                }
                if (matchesRole(buildingRoles, "food", "pantry", "kitchen", "brewed_drinks", "granary")) bonus += 55.0;
                if (containsIgnoreCase(blockRoles, "outputs") || containsIgnoreCase(blockRoles, "finished_goods")
                        || containsIgnoreCase(blockRoles, "reserves")) bonus += 24.0;
                if (containsIgnoreCase(tagHints, "food_storage")) bonus += 50.0;
                if (matchesAnySet(workstations, "smoker", "campfire", "cooking_pot", "stove", "oven", "barrel")) bonus += 35.0;
            }
            case FOOD_RAW_AND_INGREDIENTS -> {
                if (matchesAny(bldg, "kitchen", "pantry", "butcher", "slaughter", "smokehouse", "bakery", "granary", "mill", "farm", "fisherman", "dock")) {
                    bonus += 72.0;
                }
                if (matchesRole(buildingRoles, "food", "pantry", "kitchen", "granary", "ingredients")) bonus += 55.0;
                if (containsIgnoreCase(blockRoles, "inputs")) bonus += 30.0;
                if (containsIgnoreCase(tagHints, "food_storage")) bonus += 48.0;
                if (matchesAnySet(workstations, "smoker", "campfire", "furnace", "cooking_pot", "cutting_board", "barrel")) bonus += 35.0;
            }
            case AGRICULTURE_SEEDS_AND_CROPS -> {
                if (matchesAny(bldg, "granary", "farm", "mill", "barn", "greenhouse", "garden", "grove", "stable", "pen")) {
                    bonus += 75.0;
                }
                if (matchesRole(buildingRoles, "granary", "farm", "agriculture", "seeds")) bonus += 55.0;
                if (containsIgnoreCase(blockRoles, "inputs") || containsIgnoreCase(blockRoles, "reserves")) bonus += 20.0;
                if (containsIgnoreCase(tagHints, "food_storage")) bonus += 35.0;
                if (matchesAnySet(workstations, "composter", "farmland", "hay_block")) bonus += 42.0;
            }
            case VALUABLES_AND_CURRENCY -> {
                if (matchesAny(bldg, "treasury", "vault", "bank", "town_hall", "great_hall", "armory", "guild", "bookkeeper", "archives")) {
                    bonus += 80.0;
                }
                if (matchesRole(buildingRoles, "valuables", "treasury", "equipment", "reserves", "documents")) bonus += 60.0;
                if (containsIgnoreCase(blockRoles, "reserves")) bonus += 35.0;
                if (containsIgnoreCase(tagHints, "valuable_storage")) bonus += 65.0;
                if (matchesAnySet(workstations, "smithing_table", "enchanting_table", "anvil", "bell", "lectern")) bonus += 25.0;
            }
            case EQUIPMENT_WEAPONS_AND_ARMOR -> {
                if (matchesAny(bldg, "armory", "armorer", "weaponsmith", "blacksmith", "barracks", "guard", "forge", "smithy", "fletcher")) {
                    bonus += 80.0;
                }
                if (matchesRole(buildingRoles, "equipment", "armory", "weapons", "armor")) bonus += 65.0;
                if (containsIgnoreCase(blockRoles, "tools") || containsIgnoreCase(blockRoles, "reserves")) bonus += 30.0;
                if (containsIgnoreCase(tagHints, "valuable_storage")) bonus += 55.0;
                if (matchesAnySet(workstations, "smithing_table", "grindstone", "anvil", "blast_furnace", "fletching_table")) bonus += 42.0;
            }
            case TOOLS_AND_UTILITY -> {
                if (matchesAny(bldg, "toolsmith", "blacksmith", "smithy", "workshop", "armory", "warehouse", "storehouse", "farm", "dock")) {
                    bonus += 68.0;
                }
                if (matchesRole(buildingRoles, "tools", "equipment", "workshop")) bonus += 55.0;
                if (containsIgnoreCase(blockRoles, "tools")) bonus += 45.0;
                if (containsIgnoreCase(tagHints, "workshop_storage") || containsIgnoreCase(tagHints, "valuable_storage")) bonus += 40.0;
                if (matchesAnySet(workstations, "smithing_table", "grindstone", "crafting_table", "anvil")) bonus += 35.0;
            }
            case ORES_AND_METALS -> {
                if (matchesAny(bldg, "blacksmith", "smithy", "forge", "armorer", "toolsmith", "weaponsmith", "smeltery", "mine", "warehouse", "treasury")) {
                    bonus += 76.0;
                }
                if (matchesRole(buildingRoles, "metals", "smithy", "equipment", "reserves")) bonus += 55.0;
                if (containsIgnoreCase(blockRoles, "inputs") || containsIgnoreCase(blockRoles, "reserves")) bonus += 28.0;
                if (containsIgnoreCase(tagHints, "valuable_storage") || containsIgnoreCase(tagHints, "workshop_storage")) bonus += 45.0;
                if (matchesAnySet(workstations, "blast_furnace", "furnace", "anvil", "smithing_table")) bonus += 48.0;
            }
            case BUILDING_MATERIALS -> {
                if (matchesAny(bldg, "mason", "warehouse", "storehouse", "workshop", "lumber", "carpenter", "builder", "quarry", "yard")) {
                    bonus += 70.0;
                }
                if (matchesRole(buildingRoles, "general", "materials", "building", "construction")) bonus += 50.0;
                if (containsIgnoreCase(blockRoles, "storage") || containsIgnoreCase(blockRoles, "inputs")) bonus += 20.0;
                if (containsIgnoreCase(tagHints, "workshop_storage")) bonus += 45.0;
                if (matchesAnySet(workstations, "stonecutter", "crafting_table", "furnace")) bonus += 38.0;
            }
            case CRAFTING_AND_PROFESSION_SUPPLIES -> {
                bonus += professionSpecificSupplyAffinity(bldg, buildingRoles, workstations, idLow, prof);
                if (matchesAny(bldg, "workshop", "warehouse", "storehouse", "market")) bonus += 35.0;
                if (containsIgnoreCase(tagHints, "workshop_storage")) bonus += 40.0;
                if (containsIgnoreCase(blockRoles, "inputs") || containsIgnoreCase(blockRoles, "storage")) bonus += 18.0;
            }
            case UNCLASSIFIED_PRESERVE, COMPOSTABLE_SURPLUS, EXPLICIT_WASTE -> {
                if (matchesAny(bldg, "warehouse", "storehouse", "market", "town_hall", "square")) {
                    bonus += 40.0;
                }
                if (matchesRole(buildingRoles, "general")) bonus += 35.0;
                if (containsIgnoreCase(blockRoles, "storage")) bonus += 15.0;
            }
        }
        return bonus;
    }

    private static double professionSpecificSupplyAffinity(String bldg,
                                                           Set<String> buildingRoles,
                                                           Set<String> workstations,
                                                           String itemId,
                                                           String prof) {
        double bonus = 0.0;
        // Paper, books, ink, maps -> library / archives / cartographer
        if (matchesAny(itemId, "paper", "book", "ink", "map", "quill", "parchment")) {
            if (matchesAny(bldg, "library", "archives", "cartographer", "bookkeeper", "study")) bonus += 65.0;
            if (matchesRole(buildingRoles, "documents")) bonus += 55.0;
            if (matchesAnySet(workstations, "lectern", "cartography_table")) bonus += 45.0;
        }
        // Wool, string, dye, cloth -> weaving mill / tailor / wool shed
        if (matchesAny(itemId, "wool", "string", "dye", "carpet", "cloth", "linen", "fabric", "thread")) {
            if (matchesAny(bldg, "weaving", "wool", "tailor", "shepherd", "loom")) bonus += 65.0;
            if (matchesAnySet(workstations, "loom")) bonus += 45.0;
        }
        // Leather, hide, pelt -> tannery / leatherworker
        if (matchesAny(itemId, "leather", "hide", "pelt", "rabbit_hide")) {
            if (matchesAny(bldg, "tannery", "leatherworker")) bonus += 65.0;
            if (matchesAnySet(workstations, "cauldron")) bonus += 35.0;
        }
        // Arrows, feathers, flint -> fletcher / armory
        if (matchesAny(itemId, "arrow", "feather", "flint")) {
            if (matchesAny(bldg, "fletcher", "armory")) bonus += 65.0;
            if (matchesAnySet(workstations, "fletching_table")) bonus += 45.0;
        }
        // Brewing / alchemical ingredients -> temple / apothecary / witch hut
        if (matchesAny(itemId, "potion", "wart", "blaze", "ghast", "glowstone", "redstone", "glass_bottle", "fermented")) {
            if (matchesAny(bldg, "temple", "cleric", "apothecary", "alchemy", "witch", "herbal")) bonus += 65.0;
            if (matchesAnySet(workstations, "brewing_stand")) bonus += 45.0;
        }
        // Villager's own matching profession building gets a mild natural preference
        if (!prof.isEmpty()) {
            String bareProf = prof.contains(":") ? prof.substring(prof.indexOf(':') + 1) : prof;
            if (!bareProf.equals("none") && !bareProf.equals("nitwit") && bldg.contains(bareProf)) {
                bonus += 20.0;
            }
        }
        return bonus;
    }

    /**
     * Computes profession-based collection priority score so farmers naturally prioritize crops/seeds,
     * blacksmiths prioritize ores/equipment, cooks prioritize food, masons prioritize stone/blocks, etc.
     */
    public static double professionCollectionBonus(String professionId,
                                                   ItemCategory category,
                                                   List<String> rulePreferredProfessions) {
        if (professionId == null || professionId.isBlank() || category == null) return 0.0;
        String prof = professionId.toLowerCase(Locale.ROOT);
        if (rulePreferredProfessions != null) {
            for (String pp : rulePreferredProfessions) {
                if (!pp.isBlank() && prof.contains(pp.toLowerCase(Locale.ROOT))) {
                    return 35.0;
                }
            }
        }
        return switch (category) {
            case AGRICULTURE_SEEDS_AND_CROPS, COMPOSTABLE_SURPLUS ->
                    matchesAny(prof, "farmer", "gardener", "botanist", "shepherd") ? 30.0 : 0.0;
            case FOOD_READY, FOOD_RAW_AND_INGREDIENTS ->
                    matchesAny(prof, "cook", "chef", "baker", "butcher", "fisherman", "farmer", "tavern") ? 28.0 : 0.0;
            case EQUIPMENT_WEAPONS_AND_ARMOR ->
                    matchesAny(prof, "armorer", "weaponsmith", "blacksmith", "guard", "archer", "fletcher") ? 30.0 : 0.0;
            case ORES_AND_METALS, TOOLS_AND_UTILITY ->
                    matchesAny(prof, "toolsmith", "armorer", "weaponsmith", "blacksmith", "miner") ? 28.0 : 0.0;
            case BUILDING_MATERIALS ->
                    matchesAny(prof, "mason", "builder", "carpenter", "lumberjack") ? 26.0 : 0.0;
            case CRAFTING_AND_PROFESSION_SUPPLIES ->
                    matchesAny(prof, "librarian", "cartographer", "cleric", "leatherworker", "shepherd", "fletcher", "tailor") ? 24.0 : 0.0;
            case VALUABLES_AND_CURRENCY ->
                    matchesAny(prof, "merchant", "trader", "librarian", "cleric", "noble", "guard") ? 18.0 : 10.0;
            default -> 0.0;
        };
    }

    private static boolean matchesAny(String text, String... needles) {
        if (text == null || text.isEmpty()) return false;
        for (String n : needles) {
            if (text.contains(n)) return true;
        }
        return false;
    }

    private static boolean matchesRole(Set<String> roles, String... needles) {
        if (roles == null || roles.isEmpty()) return false;
        for (String r : roles) {
            if (r == null) continue;
            String low = r.toLowerCase(Locale.ROOT);
            for (String n : needles) {
                if (low.contains(n)) return true;
            }
        }
        return false;
    }

    private static boolean matchesAnySet(Set<String> set, String... needles) {
        if (set == null || set.isEmpty()) return false;
        for (String s : set) {
            if (s == null) continue;
            String low = s.toLowerCase(Locale.ROOT);
            for (String n : needles) {
                if (low.contains(n)) return true;
            }
        }
        return false;
    }

    private static boolean containsIgnoreCase(Set<String> set, String needle) {
        if (set == null || set.isEmpty() || needle == null || needle.isEmpty()) return false;
        for (String s : set) {
            if (s != null && s.toLowerCase(Locale.ROOT).contains(needle)) return true;
        }
        return false;
    }
}
