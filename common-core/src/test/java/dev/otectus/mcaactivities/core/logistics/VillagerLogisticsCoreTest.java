package dev.otectus.mcaactivities.core.logistics;

import dev.otectus.mcaactivities.core.autonomy.SettlementShortagePlanner;
import dev.otectus.mcaactivities.core.autonomy.VillagerPriorityArbiter;
import dev.otectus.mcaactivities.core.autonomy.VillagerPriorityTier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure JVM unit tests verifying dynamic classification, preservation invariants, composting reserve
 * protection, drop eligibility, storage routing, reservations, datapack rules, and priority arbitration.
 */
class VillagerLogisticsCoreTest {

    @Test
    void unrecognizedModdedItemAlwaysPreservedNeverDisposedOrComposted() {
        ItemClassificationSignals unknown = ItemClassificationSignals.builder("some_rpg_mod:mysterious_crystal_shard")
                .build();
        var ctx = ItemClassificationEngine.PolicyContext.defaults();

        var result = ItemClassificationEngine.classify(unknown, ctx, List.of());
        assertEquals(ItemCategory.UNCLASSIFIED_PRESERVE, result.category());
        assertEquals(ItemDisposition.STORE, result.disposition());
        assertTrue(result.isPreserved(), "Unrecognized modded items must ALWAYS default to preservation");
    }

    @Test
    void enchantedCustomNamedRareAndContainerItemsNeverDisposedEvenIfTaggedWaste() {
        var ctx = ItemClassificationEngine.PolicyContext.defaults();

        ItemClassificationSignals enchantedWaste = ItemClassificationSignals.builder("minecraft:poisonous_potato")
                .taggedExplicitWaste(true)
                .enchanted(true)
                .build();
        assertEquals(ItemDisposition.STORE, ItemClassificationEngine.classify(enchantedWaste, ctx, List.of()).disposition());

        ItemClassificationSignals namedWaste = ItemClassificationSignals.builder("minecraft:poisonous_potato")
                .taggedExplicitWaste(true)
                .customNamed(true)
                .build();
        assertEquals(ItemDisposition.STORE, ItemClassificationEngine.classify(namedWaste, ctx, List.of()).disposition());

        ItemClassificationSignals shulkerWithItems = ItemClassificationSignals.builder("minecraft:shulker_box")
                .taggedExplicitWaste(true)
                .hasContainerContents(true)
                .build();
        assertEquals(ItemDisposition.STORE, ItemClassificationEngine.classify(shulkerWithItems, ctx, List.of()).disposition());

        ItemClassificationSignals rareModRelic = ItemClassificationSignals.builder("mod:ancient_amulet")
                .taggedExplicitWaste(true)
                .rarityOrdinal(2)
                .build();
        var relicRes = ItemClassificationEngine.classify(rareModRelic, ctx, List.of());
        assertEquals(ItemDisposition.STORE, relicRes.disposition());
        assertEquals(ItemCategory.VALUABLES_AND_CURRENCY, relicRes.category());
    }

    @Test
    void explicitWasteDisposesOnlyWhenEnabledAndReceptacleExists() {
        ItemClassificationSignals waste = ItemClassificationSignals.builder("minecraft:poisonous_potato")
                .taggedExplicitWaste(true)
                .edibleHarmful(true)
                .build();

        var enabledWithBin = ItemClassificationEngine.PolicyContext.defaults();
        var r1 = ItemClassificationEngine.classify(waste, enabledWithBin, List.of());
        assertEquals(ItemCategory.EXPLICIT_WASTE, r1.category());
        assertEquals(ItemDisposition.DISPOSE, r1.disposition());

        var noBin = new ItemClassificationEngine.PolicyContext(
                false, true, true, false, 8, 6, true, 4, 32, 48,
                SettlementShortagePlanner.Severity.NONE, true, false);
        var r2 = ItemClassificationEngine.classify(waste, noBin, List.of());
        assertEquals(ItemDisposition.STORE, r2.disposition(), "Must never destroy waste without designated receptacle");

        var disposalDisabled = new ItemClassificationEngine.PolicyContext(
                false, true, true, false, 8, 6, false, 4, 32, 48,
                SettlementShortagePlanner.Severity.NONE, true, true);
        var r3 = ItemClassificationEngine.classify(waste, disposalDisabled, List.of());
        assertEquals(ItemDisposition.STORE, r3.disposition(), "Must never destroy waste when disposal is disabled");
    }

    @Test
    void compostingRespectsSettlementFoodAndSeedReserves() {
        ItemClassificationSignals seeds = ItemClassificationSignals.builder("minecraft:wheat_seeds")
                .seedOrSapling(true)
                .composterChance(0.3f)
                .build();
        ItemClassificationSignals bread = ItemClassificationSignals.builder("minecraft:bread")
                .edibleSafeReady(true)
                .composterChance(0.85f)
                .build();
        ItemClassificationSignals leaves = ItemClassificationSignals.builder("minecraft:oak_leaves")
                .taggedCompostPriority(true)
                .composterChance(0.3f)
                .build();

        // Low seed reserve & food shortage: seeds MUST be stored, NOT composted!
        var scarceCtx = new ItemClassificationEngine.PolicyContext(
                false, true, true, false, 8, 6, true, 4, 10, 8,
                SettlementShortagePlanner.Severity.LOW, true, true);
        assertEquals(ItemDisposition.STORE, ItemClassificationEngine.classify(seeds, scarceCtx, List.of()).disposition());
        assertEquals(ItemDisposition.STORE, ItemClassificationEngine.classify(bread, scarceCtx, List.of()).disposition());

        // Healthy reserves (4 villagers -> need 24 food & 32 seeds; we have 32 food & 48 seeds)
        var healthyCtx = ItemClassificationEngine.PolicyContext.defaults();
        assertEquals(ItemDisposition.COMPOST, ItemClassificationEngine.classify(seeds, healthyCtx, List.of()).disposition());
        assertEquals(ItemDisposition.COMPOST, ItemClassificationEngine.classify(leaves, healthyCtx, List.of()).disposition());
        // Edible ready food STILL conserved by default (allowCompostSurplusFood = false)!
        assertEquals(ItemDisposition.STORE, ItemClassificationEngine.classify(bread, healthyCtx, List.of()).disposition());
    }

    @Test
    void moddedRecipeIngredientsRecognizedAsCraftingSupplies() {
        ItemClassificationSignals moddedGear = ItemClassificationSignals.builder("create:cogwheel")
                .recipeIngredient(true)
                .build();
        var res = ItemClassificationEngine.classify(moddedGear, ItemClassificationEngine.PolicyContext.defaults(), List.of());
        assertEquals(ItemCategory.CRAFTING_AND_PROFESSION_SUPPLIES, res.category());
        assertEquals(ItemDisposition.STORE, res.disposition());
    }

    @Test
    void datapackSortingRulesOverrideCategoryAndRoutingByPriority() {
        SortingRuleSpec lowRule = new SortingRuleSpec(
                "pack:generic_mod", 10, true, Set.of(), Set.of(), Set.of("my_mod"),
                ItemCategory.BUILDING_MATERIALS, List.of("warehouse"), List.of(), List.of(), List.of(),
                null, null, null, null);
        SortingRuleSpec highRule = new SortingRuleSpec(
                "pack:magic_gems", 80, true, Set.of("my_mod:star_gem"), Set.of(), Set.of(),
                ItemCategory.VALUABLES_AND_CURRENCY, List.of("treasury", "archives"),
                List.of("townstead:equipment"), List.of("minecraft:enchanting_table"), List.of("librarian"),
                false, false, true, false);

        ItemClassificationSignals gem = ItemClassificationSignals.builder("my_mod:star_gem").build();
        var res = ItemClassificationEngine.classify(gem, ItemClassificationEngine.PolicyContext.defaults(),
                List.of(lowRule, highRule));
        assertEquals("pack:magic_gems", res.matchedRuleId());
        assertEquals(ItemCategory.VALUABLES_AND_CURRENCY, res.category());
        assertEquals(ItemDisposition.STORE, res.disposition());
        assertTrue(res.preferredBuildings().contains("treasury"));
    }

    @Test
    void dropEligibilityEnforcesPlayerProximityGraceDeathDropsOwnershipAndLoopProtection() {
        UUID villagerA = UUID.randomUUID();
        UUID villagerB = UUID.randomUUID();
        UUID otherOwner = UUID.randomUUID();
        var cfg = DropEligibilityPolicy.Config.DEFAULT;

        // 1. Player nearby -> always yields
        var nearPlayer = new DropEligibilityPolicy.DropContext(
                true, false, false, 500, false, false, null, null, Long.MIN_VALUE,
                true, true, false, false, false, true, false);
        assertEquals(DropEligibilityPolicy.Verdict.REJECT_PLAYER_NEARBY,
                DropEligibilityPolicy.evaluate(nearPlayer, villagerA, 1000L, cfg));

        // 2. Player death drop -> strictly protected even after 10,000 ticks
        var deathDrop = new DropEligibilityPolicy.DropContext(
                true, false, false, 10000, true, true, null, null, Long.MIN_VALUE,
                false, true, false, false, false, true, false);
        assertEquals(DropEligibilityPolicy.Verdict.REJECT_PLAYER_DEATH_DROP,
                DropEligibilityPolicy.evaluate(deathDrop, villagerA, 10000L, cfg));

        // 3. Player intentional toss waits for 1200 ticks, whereas non-player drop only needs 200 ticks
        var freshPlayerDrop = new DropEligibilityPolicy.DropContext(
                true, false, false, 400, false, true, null, null, Long.MIN_VALUE,
                false, true, false, false, false, true, false);
        assertEquals(DropEligibilityPolicy.Verdict.REJECT_GRACE_PERIOD,
                DropEligibilityPolicy.evaluate(freshPlayerDrop, villagerA, 1000L, cfg));

        var agedPlayerDrop = new DropEligibilityPolicy.DropContext(
                true, false, false, 1250, false, true, null, null, Long.MIN_VALUE,
                false, true, false, false, false, true, false);
        assertEquals(DropEligibilityPolicy.Verdict.ELIGIBLE,
                DropEligibilityPolicy.evaluate(agedPlayerDrop, villagerA, 2000L, cfg));

        // 4. Exclusive target UUID belonging to another entity
        var ownedTarget = new DropEligibilityPolicy.DropContext(
                true, false, false, 500, false, false, otherOwner, null, Long.MIN_VALUE,
                false, true, false, false, false, true, false);
        assertEquals(DropEligibilityPolicy.Verdict.REJECT_OWNED_BY_OTHER_TARGET,
                DropEligibilityPolicy.evaluate(ownedTarget, villagerA, 1000L, cfg));

        // 5. Anti pickup/drop loop for villager-dropped items
        var selfRedrop = new DropEligibilityPolicy.DropContext(
                true, false, false, 300, false, false, null, villagerA, 900L,
                false, true, false, false, false, true, false);
        assertEquals(DropEligibilityPolicy.Verdict.REJECT_VILLAGER_REDROP_COOLDOWN,
                DropEligibilityPolicy.evaluate(selfRedrop, villagerA, 1100L, cfg));
        // Peer can collect after peer cooldown (100t) elapses
        assertEquals(DropEligibilityPolicy.Verdict.ELIGIBLE,
                DropEligibilityPolicy.evaluate(selfRedrop, villagerB, 1100L, cfg));

        // 6. Outside settlement boundaries rejected when boundary enforcement is active
        var outside = new DropEligibilityPolicy.DropContext(
                true, false, false, 500, false, false, null, null, Long.MIN_VALUE,
                false, false, false, false, false, true, false);
        assertEquals(DropEligibilityPolicy.Verdict.REJECT_OUTSIDE_SETTLEMENT,
                DropEligibilityPolicy.evaluate(outside, villagerA, 1000L, cfg));
    }

    @Test
    void storageRoutingMatchesBuildingsTownsteadRolesWorkstationsAndStackConsolidation() {
        var pantry = new StorageRoutingScorer.StorageCandidate(
                1L, 100.0, true, false, true, false,
                "kitchen", "food", Set.of("townstead:pantry"), Set.of("outputs"),
                Set.of("food_storage"), Set.of("minecraft:smoker"), 0, false);
        var armory = new StorageRoutingScorer.StorageCandidate(
                2L, 36.0, true, false, false, true,
                "armory", "military", Set.of("townstead:equipment"), Set.of("reserves"),
                Set.of("valuable_storage"), Set.of("minecraft:smithing_table"), 0, false);
        var masonYard = new StorageRoutingScorer.StorageCandidate(
                3L, 64.0, true, true, true, false,
                "mason", "craft", Set.of("townstead:general"), Set.of("storage"),
                Set.of("workshop_storage"), Set.of("minecraft:stonecutter"), 0, false);
        var fullChest = new StorageRoutingScorer.StorageCandidate(
                4L, 4.0, false, true, true, false,
                "kitchen", "food", Set.of(), Set.of(), Set.of(), Set.of(), 0, false);

        List<StorageRoutingScorer.StorageCandidate> all = List.of(pantry, armory, masonYard, fullChest);

        var foodCls = new ItemClassificationEngine.ClassificationResult(
                ItemCategory.FOOD_READY, ItemDisposition.STORE, "", "food", List.of(), List.of(), List.of(), List.of());
        var bestFood = StorageRoutingScorer.selectBest(foodCls, "minecraft:bread", "minecraft:farmer", true, Map.of(), all);
        assertTrue(bestFood.isPresent());
        assertEquals(1L, bestFood.get().packedPos(), "Food must route to Pantry/Kitchen over closer Armory and skip full chest");

        var swordCls = new ItemClassificationEngine.ClassificationResult(
                ItemCategory.EQUIPMENT_WEAPONS_AND_ARMOR, ItemDisposition.STORE, "", "gear", List.of(), List.of(), List.of(), List.of());
        var bestGear = StorageRoutingScorer.selectBest(swordCls, "minecraft:diamond_sword", "minecraft:armorer", true, Map.of(), all);
        assertTrue(bestGear.isPresent());
        assertEquals(2L, bestGear.get().packedPos(), "Equipment must route to Armory/Equipment storage");

        var stoneCls = new ItemClassificationEngine.ClassificationResult(
                ItemCategory.BUILDING_MATERIALS, ItemDisposition.STORE, "", "blocks", List.of(), List.of(), List.of(), List.of());
        var bestBlocks = StorageRoutingScorer.selectBest(stoneCls, "minecraft:cobblestone", "minecraft:mason", true, Map.of(), all);
        assertTrue(bestBlocks.isPresent());
        assertEquals(3L, bestBlocks.get().packedPos(), "Building blocks must route to Mason yard with matching stack");
    }

    @Test
    void reservationTablePreventsCompetitionAndCapsSettlementCollectors() {
        ItemCollectionReservationTable table = new ItemCollectionReservationTable();
        UUID drop1 = UUID.randomUUID();
        UUID v1 = UUID.randomUUID();
        UUID v2 = UUID.randomUUID();
        UUID v3 = UUID.randomUUID();

        assertTrue(table.tryReserveItem(drop1, v1, "s1", 100L, 100L));
        assertFalse(table.tryReserveItem(drop1, v2, "s1", 120L, 100L), "Peer must not steal reserved drop");
        assertTrue(table.isReservedByOther(drop1, v2, 120L));
        assertFalse(table.isReservedByOther(drop1, v1, 120L));

        // Expires cleanly after TTL
        assertFalse(table.isReservedByOther(drop1, v2, 205L));
        assertTrue(table.tryReserveItem(drop1, v2, "s1", 205L, 100L));

        // Settlement collector cap
        assertTrue(table.tryEnterCollectorSlot(v1, "s1", 2, 210L, 100L));
        assertTrue(table.tryEnterCollectorSlot(v2, "s1", 2, 210L, 100L));
        assertFalse(table.tryEnterCollectorSlot(v3, "s1", 2, 210L, 100L), "Must enforce maxActiveCollectorsPerSettlement");

        // Releasing a villager on interruption frees slot immediately
        table.releaseVillager(v1);
        assertTrue(table.tryEnterCollectorSlot(v3, "s1", 2, 215L, 100L));
    }

    @Test
    void settlementMaintenanceYieldsToEmergenciesSurvivalStayWorkAndSleep() {
        VillagerPriorityArbiter arbiter = new VillagerPriorityArbiter();

        // Idle + maintenance -> SETTLEMENT_MAINTENANCE
        var maintCtx = new VillagerPriorityArbiter.Context(
                false, false, false, false, false, false, false, false, false,
                false, false, false, false, true, false);
        assertEquals(VillagerPriorityTier.SETTLEMENT_MAINTENANCE, arbiter.arbitrate(maintCtx, 100L).tier());

        // Combat immediately preempts maintenance
        var combatCtx = new VillagerPriorityArbiter.Context(
                false, false, true, false, false, false, false, false, false,
                false, false, false, false, true, false);
        assertEquals(VillagerPriorityTier.COMBAT_OR_PANIC, arbiter.arbitrate(combatCtx, 105L).tier());

        // Critical survival immediately preempts maintenance
        var maintAgain = arbiter.arbitrate(maintCtx, 200L).tier();
        assertEquals(VillagerPriorityTier.SETTLEMENT_MAINTENANCE, maintAgain);
        var starvingCtx = new VillagerPriorityArbiter.Context(
                false, false, false, false, false, true, false, true, false,
                false, false, false, false, true, false);
        assertEquals(VillagerPriorityTier.CRITICAL_SURVIVAL, arbiter.arbitrate(starvingCtx, 205L).tier());

        // Stay immediately preempts maintenance
        var stayCtx = new VillagerPriorityArbiter.Context(
                false, false, false, true, false, false, false, false, false,
                false, false, false, false, true, false);
        assertEquals(VillagerPriorityTier.AUTHORITATIVE_STAY, VillagerPriorityArbiter.evaluateRaw(stayCtx));

        // Scheduled night sleep outranks maintenance
        var sleepCtx = new VillagerPriorityArbiter.Context(
                false, false, false, false, false, false, false, false, false,
                true, false, false, false, true, false);
        assertEquals(VillagerPriorityTier.SCHEDULED_REST_OR_RETURN_HOME, VillagerPriorityArbiter.evaluateRaw(sleepCtx));
    }
}
