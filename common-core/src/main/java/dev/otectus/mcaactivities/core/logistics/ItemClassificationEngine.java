package dev.otectus.mcaactivities.core.logistics;

import dev.otectus.mcaactivities.core.autonomy.SettlementShortagePlanner;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Pure, deterministic multi-signal item classification and disposition engine.
 *
 * <p>Guarantees absolute protection against unintended item loss:
 * <ul>
 *   <li>Enchanted, custom-named, rare/epic, container-bearing, relic, or custom-data items are NEVER disposed or composted.</li>
 *   <li>Unrecognized or ambiguous modded items ALWAYS resolve to {@link ItemCategory#UNCLASSIFIED_PRESERVE} / {@link ItemDisposition#STORE}.</li>
 *   <li>Waste disposal ONLY fires for items explicitly tagged/configured/ruled as worthless AND passing every preservation check.</li>
 *   <li>Composting respects settlement food and seed reserves and never destroys needed meals or scarce crops.</li>
 * </ul>
 */
public final class ItemClassificationEngine {

    public record PolicyContext(
            boolean whitelistActive,
            boolean compostingEnabled,
            boolean allowCompostSurplusSeeds,
            boolean allowCompostSurplusFood,
            int seedReservePerVillager,
            int foodReservePerVillager,
            boolean disposalEnabled,
            int population,
            int settlementReadyFoodCount,
            int settlementSeedCount,
            SettlementShortagePlanner.Severity foodSeverity,
            boolean hasAccessibleComposter,
            boolean hasDesignatedDisposal
    ) {
        public static PolicyContext defaults() {
            return new PolicyContext(false, true, true, false, 8, 6, true,
                    4, 32, 48, SettlementShortagePlanner.Severity.NONE, true, true);
        }
    }

    public record ClassificationResult(
            ItemCategory category,
            ItemDisposition disposition,
            String matchedRuleId,
            String reason,
            List<String> preferredBuildings,
            List<String> preferredStorageRoles,
            List<String> preferredWorkstations,
            List<String> preferredProfessions
    ) {
        public boolean isPreserved() {
            return disposition != ItemDisposition.DISPOSE && disposition != ItemDisposition.COMPOST;
        }
    }

    private ItemClassificationEngine() {}

    public static ClassificationResult classify(ItemClassificationSignals s,
                                                PolicyContext ctx,
                                                List<SortingRuleSpec> datapackRules) {
        if (s == null || "minecraft:air".equals(s.itemId())) {
            return simple(ItemCategory.UNCLASSIFIED_PRESERVE, ItemDisposition.IGNORE, "", "empty_item");
        }
        PolicyContext p = ctx != null ? ctx : PolicyContext.defaults();

        // Match highest-priority enabled datapack rule (if any)
        SortingRuleSpec matchedRule = findBestMatchingRule(s, datapackRules);
        String ruleId = matchedRule != null ? matchedRule.id() : "";
        List<String> prefBuildings = matchedRule != null ? matchedRule.preferredBuildings() : List.of();
        List<String> prefRoles = matchedRule != null ? matchedRule.preferredStorageRoles() : List.of();
        List<String> prefStations = matchedRule != null ? matchedRule.preferredWorkstations() : List.of();
        List<String> prefProfs = matchedRule != null ? matchedRule.preferredProfessions() : List.of();

        // 1. Explicit collection ignore / blacklist / whitelist gate
        if (s.configBlacklisted() || s.taggedIgnoredDrop()
                || (matchedRule != null && Boolean.TRUE.equals(matchedRule.ignoreCollection()))) {
            return new ClassificationResult(ItemCategory.UNCLASSIFIED_PRESERVE, ItemDisposition.IGNORE,
                    ruleId, "blacklisted_or_ignored", prefBuildings, prefRoles, prefStations, prefProfs);
        }
        if (p.whitelistActive() && !s.configWhitelisted()) {
            return new ClassificationResult(ItemCategory.UNCLASSIFIED_PRESERVE, ItemDisposition.IGNORE,
                    ruleId, "not_in_whitelist", prefBuildings, prefRoles, prefStations, prefProfs);
        }

        boolean hardProtected = s.isHardProtectedFromDestruction()
                || (matchedRule != null && Boolean.TRUE.equals(matchedRule.protectPreserve()));

        // 2. Irreplaceable / unique / enchanted / named / container-with-contents items ALWAYS preserve!
        if (s.isIrreplaceableOrUnique()) {
            ItemCategory cat = resolvePreservedCategoryForSpecial(s, matchedRule);
            return new ClassificationResult(cat, ItemDisposition.STORE, ruleId,
                    "protected_unique_or_enchanted", prefBuildings, prefRoles, prefStations, prefProfs);
        }

        // 3. Determine semantic category (datapack rule -> explicit mod tags -> dynamic properties/tags/recipes -> safe fallback)
        ItemCategory category = resolveSemanticCategory(s, matchedRule, hardProtected);

        // 4. Evaluate safe explicit waste disposal (ONLY explicitly recognized worthless items, NEVER uncertain items)
        boolean explicitWasteSignal = s.taggedExplicitWaste()
                || s.configExplicitWaste()
                || (matchedRule != null && Boolean.TRUE.equals(matchedRule.allowDispose()))
                || category == ItemCategory.EXPLICIT_WASTE;
        boolean ruleForbidsDispose = matchedRule != null && Boolean.FALSE.equals(matchedRule.allowDispose());

        if (explicitWasteSignal && !hardProtected && !ruleForbidsDispose) {
            // Even if marked as waste, prefer composting if it is actually compostable and composting is available!
            if (p.compostingEnabled() && p.hasAccessibleComposter() && s.composterChance() > 0.0f
                    && (matchedRule == null || !Boolean.FALSE.equals(matchedRule.allowCompost()))) {
                return new ClassificationResult(ItemCategory.COMPOSTABLE_SURPLUS, ItemDisposition.COMPOST,
                        ruleId, "compost_explicit_organic_waste", prefBuildings, prefRoles, prefStations, prefProfs);
            }
            if (p.disposalEnabled() && p.hasDesignatedDisposal() && isSafeToDispose(s, matchedRule)) {
                return new ClassificationResult(ItemCategory.EXPLICIT_WASTE, ItemDisposition.DISPOSE,
                        ruleId, "explicit_worthless_waste", prefBuildings, prefRoles, prefStations, prefProfs);
            }
            // No designated disposal receptacle or disposal disabled -> preserve safely in storage (or ignore on ground)
            return new ClassificationResult(ItemCategory.EXPLICIT_WASTE, ItemDisposition.STORE,
                    ruleId, "waste_preserved_no_disposal", prefBuildings, prefRoles, prefStations, prefProfs);
        }

        // 5. Evaluate composting for surplus compostable materials (respects food & seed reserves!)
        if (!hardProtected && p.compostingEnabled() && p.hasAccessibleComposter() && s.composterChance() > 0.0f) {
            boolean ruleAllowsCompost = matchedRule == null || !Boolean.FALSE.equals(matchedRule.allowCompost());
            boolean ruleForcesCompost = matchedRule != null && Boolean.TRUE.equals(matchedRule.allowCompost());
            if (ruleAllowsCompost && shouldCompost(s, category, p, ruleForcesCompost)) {
                return new ClassificationResult(ItemCategory.COMPOSTABLE_SURPLUS, ItemDisposition.COMPOST,
                        ruleId, "surplus_compostable", prefBuildings, prefRoles, prefStations, prefProfs);
            }
        }

        // 6. Default: preserve and route intelligently to matching storage!
        String reason = category == ItemCategory.UNCLASSIFIED_PRESERVE
                ? "uncertain_default_preserve"
                : "classified_" + category.name().toLowerCase(java.util.Locale.ROOT);
        return new ClassificationResult(category, ItemDisposition.STORE,
                ruleId, reason, prefBuildings, prefRoles, prefStations, prefProfs);
    }

    private static SortingRuleSpec findBestMatchingRule(ItemClassificationSignals s, List<SortingRuleSpec> rules) {
        if (rules == null || rules.isEmpty()) return null;
        SortingRuleSpec best = null;
        for (SortingRuleSpec r : rules) {
            if (r == null || !r.enabled()) continue;
            if (!r.matches(s.itemId(), s.namespace(), s.itemTags())) continue;
            if (best == null || r.priority() > best.priority()) {
                best = r;
            }
        }
        return best;
    }

    private static ItemCategory resolvePreservedCategoryForSpecial(ItemClassificationSignals s, SortingRuleSpec rule) {
        if (rule != null && rule.categoryOverride() != null && !rule.categoryOverride().isDisposableCategory()) {
            return rule.categoryOverride();
        }
        if (s.weapon() || s.armor()) return ItemCategory.EQUIPMENT_WEAPONS_AND_ARMOR;
        if (s.toolOrUtility()) return ItemCategory.TOOLS_AND_UTILITY;
        if (s.gemOrCurrencyOrValuable() || s.uniqueOrRelic() || s.enchanted() || s.rarityOrdinal() >= 1 || s.hasContainerContents()) {
            return ItemCategory.VALUABLES_AND_CURRENCY;
        }
        if (s.edibleSafeReady() || s.drinkItem()) return ItemCategory.FOOD_READY;
        return ItemCategory.VALUABLES_AND_CURRENCY;
    }

    private static ItemCategory resolveSemanticCategory(ItemClassificationSignals s,
                                                        SortingRuleSpec rule,
                                                        boolean hardProtected) {
        if (rule != null && rule.categoryOverride() != null) {
            if (!hardProtected || !rule.categoryOverride().isDisposableCategory()) {
                return rule.categoryOverride();
            }
        }
        if (s.explicitTagCategory() != null) {
            if (!hardProtected || !s.explicitTagCategory().isDisposableCategory()) {
                return s.explicitTagCategory();
            }
        }
        if ((s.taggedExplicitWaste() || s.configExplicitWaste()) && !hardProtected && isSafeToDispose(s, rule)) {
            return ItemCategory.EXPLICIT_WASTE;
        }
        if (s.weapon() || s.armor()) {
            return ItemCategory.EQUIPMENT_WEAPONS_AND_ARMOR;
        }
        if (s.gemOrCurrencyOrValuable()) {
            return ItemCategory.VALUABLES_AND_CURRENCY;
        }
        if (s.edibleSafeReady() || s.drinkItem()) {
            return ItemCategory.FOOD_READY;
        }
        if (s.cookableRawFood()) {
            return ItemCategory.FOOD_RAW_AND_INGREDIENTS;
        }
        if (s.seedOrSapling() || s.agriculturalCropOrSupply()) {
            return ItemCategory.AGRICULTURE_SEEDS_AND_CROPS;
        }
        if (s.oreOrMetalOrFuel()) {
            return ItemCategory.ORES_AND_METALS;
        }
        if (s.toolOrUtility()) {
            return ItemCategory.TOOLS_AND_UTILITY;
        }
        if (s.taggedCompostPriority() && s.composterChance() > 0.0f) {
            return ItemCategory.COMPOSTABLE_SURPLUS;
        }
        if (s.solidBuildingBlock()) {
            return ItemCategory.BUILDING_MATERIALS;
        }
        if (s.professionCraftSupply() || s.smeltableMaterial() || s.furnaceFuel() || s.recipeIngredient()) {
            return ItemCategory.CRAFTING_AND_PROFESSION_SUPPLIES;
        }
        if (s.composterChance() > 0.0f && !s.blockItem()) {
            return ItemCategory.COMPOSTABLE_SURPLUS;
        }
        if (s.blockItem()) {
            return ItemCategory.BUILDING_MATERIALS;
        }
        // Uncertain or unknown modded item -> ALWAYS preserve safely!
        return ItemCategory.UNCLASSIFIED_PRESERVE;
    }

    /**
     * Safety gate ensuring useful, valuable, weapon/armor/tool, ore, or edible items are never
     * accidentally treated as worthless waste unless explicitly overridden by a non-unique rule.
     */
    private static boolean isSafeToDispose(ItemClassificationSignals s, SortingRuleSpec rule) {
        if (s.isHardProtectedFromDestruction()) return false;
        boolean explicitOverride = s.taggedExplicitWaste() || s.configExplicitWaste()
                || (rule != null && Boolean.TRUE.equals(rule.allowDispose()));
        if (!explicitOverride) return false;
        // Even with an explicit tag/config entry, never destroy armor, weapons, gems, currency, or container items
        if (s.weapon() || s.armor() || s.gemOrCurrencyOrValuable() || s.hasContainerContents()) {
            return false;
        }
        return true;
    }

    private static boolean shouldCompost(ItemClassificationSignals s,
                                         ItemCategory category,
                                         PolicyContext p,
                                         boolean ruleForcesCompost) {
        int pop = Math.max(1, p.population());
        int requiredFood = pop * Math.max(0, p.foodReservePerVillager());
        int requiredSeeds = pop * Math.max(0, p.seedReservePerVillager());
        boolean foodHealthy = p.foodSeverity() == SettlementShortagePlanner.Severity.NONE
                && p.settlementReadyFoodCount() >= requiredFood;

        // Never compost equipment, valuables, metals, tools, or solid building blocks
        if (category == ItemCategory.VALUABLES_AND_CURRENCY
                || category == ItemCategory.EQUIPMENT_WEAPONS_AND_ARMOR
                || category == ItemCategory.ORES_AND_METALS
                || category == ItemCategory.TOOLS_AND_UTILITY
                || category == ItemCategory.BUILDING_MATERIALS) {
            return false;
        }

        // Safe ready food / cookable food: ONLY if explicitly enabled AND settlement food reserves are healthy
        if (s.edibleSafeReady() || s.cookableRawFood() || s.drinkItem()
                || category == ItemCategory.FOOD_READY || category == ItemCategory.FOOD_RAW_AND_INGREDIENTS) {
            return (p.allowCompostSurplusFood() || ruleForcesCompost) && foodHealthy;
        }

        // Seeds / saplings / crops: ONLY when surplus above settlement seed reserves (and food healthy)
        if (s.seedOrSapling() || s.agriculturalCropOrSupply() || category == ItemCategory.AGRICULTURE_SEEDS_AND_CROPS) {
            if (!p.allowCompostSurplusSeeds() && !ruleForcesCompost) {
                return false;
            }
            return foodHealthy && p.settlementSeedCount() >= requiredSeeds;
        }

        // Dedicated non-food organic plant trimmings (leaves, vines, ferns, tall grass, moss, flowers, etc.)
        if (category == ItemCategory.COMPOSTABLE_SURPLUS || s.taggedCompostPriority() || ruleForcesCompost) {
            return !s.edibleSafeReady() && !s.cookableRawFood();
        }

        return false;
    }

    private static ClassificationResult simple(ItemCategory cat, ItemDisposition disp, String ruleId, String reason) {
        return new ClassificationResult(cat, disp, ruleId, reason, List.of(), List.of(), List.of(), List.of());
    }

    /**
     * Resolves sorting priority rank from configured category order (lower index = higher priority).
     */
    public static int priorityWeight(ItemCategory category, List<String> configuredOrder) {
        if (category == null) return 0;
        if (configuredOrder != null && !configuredOrder.isEmpty()) {
            for (int i = 0; i < configuredOrder.size(); i++) {
                ItemCategory parsed = ItemCategory.parseOrNull(configuredOrder.get(i));
                if (parsed == category) {
                    return 200 - i * 10;
                }
            }
        }
        return category.defaultPriority();
    }

    public static List<SortingRuleSpec> sortRulesDescending(List<SortingRuleSpec> rules) {
        if (rules == null || rules.isEmpty()) return List.of();
        List<SortingRuleSpec> copy = new ArrayList<>(rules);
        copy.sort(Comparator.comparingInt(SortingRuleSpec::priority).reversed());
        return List.copyOf(copy);
    }
}
