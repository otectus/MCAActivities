package dev.otectus.mcaactivities.gametest;

import dev.otectus.mcaactivities.ActivitiesRuntime;
import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.ai.overhaul.DropOriginTracker;
import dev.otectus.mcaactivities.ai.overhaul.SettlementSurvivalCoordinator;
import dev.otectus.mcaactivities.ai.overhaul.VillagerLogisticsController;
import dev.otectus.mcaactivities.ai.overhaul.VillagerOverhaulManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * Live-world GameTests verifying end-to-end villager item collection, intelligent sorting,
 * storage routing, composting with reserves, safe waste disposal, player priority &amp; death-drop
 * protection, competition reservations, full/inaccessible storage, and interruption safety (Forge 1.20.1).
 */
@GameTestHolder(McaActivitiesMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VillagerLogisticsGameTests {

    private static void check(boolean cond, String msg) {
        if (!cond) throw new GameTestAssertException(msg);
    }

    private static void buildFlatFloor(GameTestHelper h, int sizeX, int sizeZ) {
        for (int x = 0; x < sizeX; x++) {
            for (int z = 0; z < sizeZ; z++) {
                h.setBlock(x, 1, z, Blocks.GRASS_BLOCK);
            }
        }
    }

    private static Villager spawnEnhanced(GameTestHelper h, BlockPos rel) {
        ServerLevel level = h.getLevel();
        Villager v = EntityType.VILLAGER.create(level);
        check(v != null, "Failed to create test villager");
        v.addTag(VillagerOverhaulManager.ENHANCED_TEST_TAG);
        BlockPos abs = h.absolutePos(rel);
        v.moveTo(abs.getX() + 0.5, abs.getY(), abs.getZ() + 0.5, 0f, 0f);
        level.addFreshEntity(v);
        return v;
    }

    private static ItemEntity spawnAgedDrop(GameTestHelper h, BlockPos rel, ItemStack stack, int ageTicks) {
        ServerLevel level = h.getLevel();
        BlockPos abs = h.absolutePos(rel);
        ItemEntity drop = new ItemEntity(level, abs.getX() + 0.5, abs.getY() + 0.1, abs.getZ() + 0.5, stack.copy());
        drop.setDeltaMovement(Vec3.ZERO);
        drop.setNoPickUpDelay();
        level.addFreshEntity(drop);
        for (int i = 0; i < ageTicks; i++) {
            drop.tick();
        }
        return drop;
    }

    @GameTest(template = "arena_16x8x16", batch = "logistics_sorting", timeoutTicks = 120)
    public static void abandonedDropsCollectedSortedAndStoredWithoutDuplication(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ActivitiesRuntime rt = McaActivitiesMod.runtime();
        VillagerOverhaulManager overhaul = rt.villagerOverhaul();
        VillagerLogisticsController logistics = overhaul.logistics();

        buildFlatFloor(h, 11, 11);

        // Pantry chest beside Smoker at (2,2,2), Armory chest beside Smithing Table at (8,2,2),
        // Workshop chest beside Stonecutter at (2,2,8)
        BlockPos pantryRel = new BlockPos(2, 2, 2);
        BlockPos armoryRel = new BlockPos(8, 2, 2);
        BlockPos workshopRel = new BlockPos(2, 2, 8);
        h.setBlock(pantryRel, Blocks.CHEST);
        h.setBlock(new BlockPos(1, 2, 2), Blocks.SMOKER);
        h.setBlock(armoryRel, Blocks.CHEST);
        h.setBlock(new BlockPos(9, 2, 2), Blocks.SMITHING_TABLE);
        h.setBlock(workshopRel, Blocks.CHEST);
        h.setBlock(new BlockPos(1, 2, 8), Blocks.STONECUTTER);

        Villager v = spawnEnhanced(h, new BlockPos(5, 2, 5));

        BlockPos pantryAbs = h.absolutePos(pantryRel);
        BlockPos armoryAbs = h.absolutePos(armoryRel);
        BlockPos workshopAbs = h.absolutePos(workshopRel);

        h.runAfterDelay(2, () -> {
            ItemEntity breadDrop = null;
            ItemEntity swordDrop = null;
            ItemEntity cobbleDrop = null;
            try {
                overhaul.settlements().clearAll();
                overhaul.navigation().clearAll();
                logistics.clearAll();
                v.getInventory().clearContent();
                v.getPersistentData().remove(VillagerLogisticsController.NBT_PENDING_DELIVERIES);
                BlockPos centerAbs = h.absolutePos(new BlockPos(5, 2, 5));
                v.moveTo(centerAbs.getX() + 0.5, centerAbs.getY(), centerAbs.getZ() + 0.5);

                // Spawn drops after villager settles so vanilla Villager#aiStep cannot auto-pickup bread pre-test
                breadDrop = spawnAgedDrop(h, new BlockPos(5, 2, 4), new ItemStack(Items.BREAD, 4), 220);
                swordDrop = spawnAgedDrop(h, new BlockPos(6, 2, 5), new ItemStack(Items.DIAMOND_SWORD, 1), 220);
                cobbleDrop = spawnAgedDrop(h, new BlockPos(4, 2, 5), new ItemStack(Items.COBBLESTONE, 8), 220);

                SettlementSurvivalCoordinator.SettlementCache cache = overhaul.settlements().getOrScan(level, centerAbs, rt.compatHub());
                check(cache.communalContainers.size() == 3,
                        "Scanner must discover exactly 3 specialized chests (excluding Smoker), found " + cache.communalContainers.size());

                // Drive 3 complete collect -> move to target -> deliver cycles deterministically
                for (int cycle = 0; cycle < 3; cycle++) {
                    var st = logistics.stateOf(v.getUUID());
                    st.lastScanTick = Long.MIN_VALUE;
                    st.cooldownUntilTick = Long.MIN_VALUE;

                    // Pick up next highest-priority drop
                    boolean picked = logistics.tickLogistics(level, v, cache, overhaul.navigation(), rt.compatHub(), false);
                    check(picked, "Villager should collect drop on cycle " + cycle + " (last=" + st.lastAction + ")");
                    if (st.phase == VillagerLogisticsController.Phase.COLLECTING && st.targetPos != null) {
                        v.moveTo(st.targetPos.getX() + 0.5, st.targetPos.getY(), st.targetPos.getZ() + 0.5);
                        logistics.tickLogistics(level, v, cache, overhaul.navigation(), rt.compatHub(), false);
                    }
                    // Route to chosen specialized container & deliver upon arrival
                    boolean routed = logistics.tickLogistics(level, v, cache, overhaul.navigation(), rt.compatHub(), false);
                    check(routed, "Villager should route/deliver on cycle " + cycle + " (last=" + st.lastAction + ")");
                    if (st.targetPos != null) {
                        v.moveTo(st.targetPos.getX() + 0.5, st.targetPos.getY(), st.targetPos.getZ() + 1.0);
                        boolean delivered = logistics.tickLogistics(level, v, cache, overhaul.navigation(), rt.compatHub(), false);
                        check(delivered, "Villager should complete delivery on cycle " + cycle + " (last=" + st.lastAction + ")");
                    }
                    // Move back to center for next drop
                    v.moveTo(centerAbs.getX() + 0.5, centerAbs.getY(), centerAbs.getZ() + 0.5);
                }

                ChestBlockEntity pantry = (ChestBlockEntity) level.getBlockEntity(pantryAbs);
                ChestBlockEntity armory = (ChestBlockEntity) level.getBlockEntity(armoryAbs);
                ChestBlockEntity workshop = (ChestBlockEntity) level.getBlockEntity(workshopAbs);

                check(pantry != null && pantry.countItem(Items.BREAD) == 4,
                        "Expected exactly 4 bread sorted into Pantry chest, found " + (pantry == null ? -1 : pantry.countItem(Items.BREAD)));
                check(armory != null && armory.countItem(Items.DIAMOND_SWORD) == 1,
                        "Expected exactly 1 diamond sword sorted into Armory chest, found " + (armory == null ? -1 : armory.countItem(Items.DIAMOND_SWORD)));
                check(workshop != null && workshop.countItem(Items.COBBLESTONE) == 8,
                        "Expected exactly 8 cobblestone sorted into Workshop chest, found " + (workshop == null ? -1 : workshop.countItem(Items.COBBLESTONE)));

                // Verify zero duplication across villager inventory & ground
                int totalBread = pantry.countItem(Items.BREAD) + v.getInventory().countItem(Items.BREAD)
                        + (breadDrop.isAlive() ? breadDrop.getItem().getCount() : 0);
                int totalSwords = armory.countItem(Items.DIAMOND_SWORD) + v.getInventory().countItem(Items.DIAMOND_SWORD)
                        + (swordDrop.isAlive() ? swordDrop.getItem().getCount() : 0);
                int totalCobble = workshop.countItem(Items.COBBLESTONE) + v.getInventory().countItem(Items.COBBLESTONE)
                        + (cobbleDrop.isAlive() ? cobbleDrop.getItem().getCount() : 0);
                check(totalBread == 4 && totalSwords == 1 && totalCobble == 8,
                        "Item conservation invariant violated (bread=" + totalBread + ", swords=" + totalSwords + ", cobble=" + totalCobble + ")");
            } finally {
                overhaul.onEntityRemovedOrDied(v.getUUID());
                v.discard();
                if (breadDrop != null) breadDrop.discard();
                if (swordDrop != null) swordDrop.discard();
                if (cobbleDrop != null) cobbleDrop.discard();
                if (level.getBlockEntity(pantryAbs) instanceof ChestBlockEntity c) c.clearContent();
                if (level.getBlockEntity(armoryAbs) instanceof ChestBlockEntity c) c.clearContent();
                if (level.getBlockEntity(workshopAbs) instanceof ChestBlockEntity c) c.clearContent();
                h.setBlock(pantryRel, Blocks.AIR);
                h.setBlock(armoryRel, Blocks.AIR);
                h.setBlock(workshopRel, Blocks.AIR);
                overhaul.settlements().clearAll();
                logistics.clearAll();
            }
            h.succeed();
        });
    }

    @GameTest(template = "arena_16x8x16", batch = "logistics_protection", timeoutTicks = 120)
    public static void playerDeathDropsIntentionalTossesOwnershipAndAntiLoopProtected(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ActivitiesRuntime rt = McaActivitiesMod.runtime();
        VillagerOverhaulManager overhaul = rt.villagerOverhaul();
        VillagerLogisticsController logistics = overhaul.logistics();

        buildFlatFloor(h, 9, 9);
        BlockPos chestRel = new BlockPos(2, 2, 2);
        h.setBlock(chestRel, Blocks.CHEST);

        Villager v = spawnEnhanced(h, new BlockPos(4, 2, 4));

        // 1. Player death drop (marked explicitly via NBT stamp as LivingDropsEvent does)
        ItemEntity deathDrop = spawnAgedDrop(h, new BlockPos(4, 2, 3), new ItemStack(Items.DIAMOND, 3), 250);
        deathDrop.getPersistentData().putBoolean(DropOriginTracker.NBT_PLAYER_DEATH_DROP, true);

        // 2. Player intentional toss at age 300 (< 1200 playerDropGraceTicks)
        ItemEntity playerToss = spawnAgedDrop(h, new BlockPos(5, 2, 4), new ItemStack(Items.EMERALD, 2), 300);
        playerToss.getPersistentData().putBoolean(DropOriginTracker.NBT_PLAYER_TOSSED, true);

        // 3. Exclusive target UUID belonging to another entity
        ItemEntity targetedDrop = spawnAgedDrop(h, new BlockPos(4, 2, 5), new ItemStack(Items.GOLD_INGOT, 2), 250);
        targetedDrop.setTarget(UUID.randomUUID());

        // 4. Villager-dropped item within anti-loop cooldown
        ItemEntity selfDropped = spawnAgedDrop(h, new BlockPos(3, 2, 4), new ItemStack(Items.APPLE, 2), 250);
        DropOriginTracker.markVillagerDropped(selfDropped, v.getUUID(), level.getGameTime());

        BlockPos chestAbs = h.absolutePos(chestRel);

        h.runAfterDelay(2, () -> {
            try {
                overhaul.settlements().clearAll();
                logistics.clearAll();
                var cache = overhaul.settlements().getOrScan(level, h.absolutePos(new BlockPos(4, 2, 4)), rt.compatHub());

                boolean acted = logistics.tickLogistics(level, v, cache, overhaul.navigation(), rt.compatHub(), false);
                check(!acted, "Villager MUST NOT collect protected death drops, young player tosses, owned targets, or own redrops");
                check(deathDrop.isAlive() && deathDrop.getItem().getCount() == 3, "Player death drop must remain untouched");
                check(playerToss.isAlive() && playerToss.getItem().getCount() == 2, "Fresh player-tossed item must remain untouched during grace");
                check(targetedDrop.isAlive() && targetedDrop.getItem().getCount() == 2, "Target-owned drop must remain untouched");
                check(selfDropped.isAlive() && selfDropped.getItem().getCount() == 2, "Villager self-dropped item must respect anti-loop cooldown");
            } finally {
                overhaul.onEntityRemovedOrDied(v.getUUID());
                v.discard();
                deathDrop.discard();
                playerToss.discard();
                targetedDrop.discard();
                selfDropped.discard();
                if (level.getBlockEntity(chestAbs) instanceof ChestBlockEntity c) c.clearContent();
                h.setBlock(chestRel, Blocks.AIR);
                overhaul.settlements().clearAll();
                logistics.clearAll();
            }
            h.succeed();
        });
    }

    @GameTest(template = "arena_16x8x16", batch = "logistics_composting", timeoutTicks = 120)
    public static void compostingSurplusOrganicsRespectsSettlementReserves(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ActivitiesRuntime rt = McaActivitiesMod.runtime();
        VillagerOverhaulManager overhaul = rt.villagerOverhaul();
        VillagerLogisticsController logistics = overhaul.logistics();

        buildFlatFloor(h, 9, 9);
        BlockPos chestRel = new BlockPos(2, 2, 2);
        BlockPos compRel = new BlockPos(6, 2, 2);
        h.setBlock(chestRel, Blocks.CHEST);
        h.setBlock(compRel, Blocks.COMPOSTER.defaultBlockState().setValue(ComposterBlock.LEVEL, 0));

        Villager v = spawnEnhanced(h, new BlockPos(4, 2, 3));
        BlockPos chestAbs = h.absolutePos(chestRel);
        BlockPos compAbs = h.absolutePos(compRel);

        h.runAfterDelay(2, () -> {
            ItemEntity seedsDrop = null;
            ItemEntity leavesDrop = null;
            try {
                overhaul.settlements().clearAll();
                logistics.clearAll();
                BlockPos centerAbs = h.absolutePos(new BlockPos(4, 2, 3));

                // Scenario A: Empty village chest (food/seed shortage) -> wheat seeds MUST be stored, NOT composted!
                seedsDrop = spawnAgedDrop(h, new BlockPos(4, 2, 3), new ItemStack(Items.WHEAT_SEEDS, 4), 220);
                var cache = overhaul.settlements().getOrScan(level, centerAbs, rt.compatHub());
                check(!cache.composters.isEmpty(), "Scanner must discover composter");

                logistics.tickLogistics(level, v, cache, overhaul.navigation(), rt.compatHub(), false);
                v.moveTo(chestAbs.getX() + 0.5, chestAbs.getY(), chestAbs.getZ() + 1.0);
                logistics.tickLogistics(level, v, cache, overhaul.navigation(), rt.compatHub(), false);

                ChestBlockEntity chest = (ChestBlockEntity) level.getBlockEntity(chestAbs);
                check(chest != null && chest.countItem(Items.WHEAT_SEEDS) == 4,
                        "Scarce seeds during low reserves must be stored in chest, not composted");
                check(level.getBlockState(compAbs).getValue(ComposterBlock.LEVEL) == 0,
                        "Composter must remain empty when seeds are conserved");

                // Scenario B: Healthy reserves -> oak leaves are authentically composted!
                chest.setItem(1, new ItemStack(Items.BREAD, 64));
                chest.setItem(2, new ItemStack(Items.WHEAT_SEEDS, 64));
                overhaul.settlements().invalidateNear(level, centerAbs);
                cache = overhaul.settlements().getOrScan(level, centerAbs, rt.compatHub());

                v.moveTo(compAbs.getX() + 0.5, compAbs.getY(), compAbs.getZ() + 1.0);
                leavesDrop = spawnAgedDrop(h, new BlockPos(6, 2, 3), new ItemStack(Items.OAK_LEAVES, 4), 220);
                var st = logistics.stateOf(v.getUUID());
                st.lastScanTick = Long.MIN_VALUE;
                st.cooldownUntilTick = Long.MIN_VALUE;

                int beforeComposted = logistics.itemsComposted();
                logistics.tickLogistics(level, v, cache, overhaul.navigation(), rt.compatHub(), false); // pick up leaves
                logistics.tickLogistics(level, v, cache, overhaul.navigation(), rt.compatHub(), false); // insert into composter

                check(logistics.itemsComposted() > beforeComposted,
                        "Surplus oak leaves must be authentically composted (last=" + st.lastAction + ")");
            } finally {
                overhaul.onEntityRemovedOrDied(v.getUUID());
                v.discard();
                if (seedsDrop != null) seedsDrop.discard();
                if (leavesDrop != null) leavesDrop.discard();
                if (level.getBlockEntity(chestAbs) instanceof ChestBlockEntity c) c.clearContent();
                h.setBlock(chestRel, Blocks.AIR);
                h.setBlock(compRel, Blocks.AIR);
                overhaul.settlements().clearAll();
                logistics.clearAll();
            }
            h.succeed();
        });
    }

    @GameTest(template = "arena_16x8x16", batch = "logistics_disposal", timeoutTicks = 120)
    public static void explicitWasteDisposedWhileValuableNamedAndUnknownItemsPreserved(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ActivitiesRuntime rt = McaActivitiesMod.runtime();
        VillagerOverhaulManager overhaul = rt.villagerOverhaul();
        VillagerLogisticsController logistics = overhaul.logistics();

        buildFlatFloor(h, 9, 9);
        BlockPos storageRel = new BlockPos(2, 2, 2);
        BlockPos trashRel = new BlockPos(6, 2, 2);
        h.setBlock(storageRel, Blocks.CHEST);
        h.setBlock(trashRel, Blocks.CHEST);

        BlockPos storageAbs = h.absolutePos(storageRel);
        BlockPos trashAbs = h.absolutePos(trashRel);
        ChestBlockEntity trashChest = (ChestBlockEntity) level.getBlockEntity(trashAbs);
        check(trashChest != null, "Trash chest missing");
        trashChest.setCustomName(Component.literal("Trash Bin"));

        Villager v = spawnEnhanced(h, new BlockPos(4, 2, 3));

        // 1. Plain poisonous potato (explicitly tagged #mcaactivities:disposable_waste) -> Trash Bin
        ItemEntity wasteDrop = spawnAgedDrop(h, new BlockPos(4, 2, 3), new ItemStack(Items.POISONOUS_POTATO, 2), 220);

        // 2. Custom-named poisonous potato -> MUST be preserved in normal storage, NEVER trashed!
        ItemStack namedPotato = new ItemStack(Items.POISONOUS_POTATO, 1);
        namedPotato.setHoverName(Component.literal("Lucky Spud"));
        ItemEntity namedDrop = spawnAgedDrop(h, new BlockPos(4, 2, 4), namedPotato, 220);

        // 3. Enchanted stick (non-waste + enchanted) -> MUST be preserved in normal storage!
        ItemStack enchantedStick = new ItemStack(Items.STICK, 1);
        enchantedStick.enchant(Enchantments.SHARPNESS, 1);
        ItemEntity enchantedDrop = spawnAgedDrop(h, new BlockPos(3, 2, 3), enchantedStick, 220);

        h.runAfterDelay(2, () -> {
            try {
                overhaul.settlements().clearAll();
                logistics.clearAll();
                BlockPos centerAbs = h.absolutePos(new BlockPos(4, 2, 3));
                var cache = overhaul.settlements().getOrScan(level, centerAbs, rt.compatHub());
                check(cache.disposalReceptacles.contains(trashAbs), "Scanner must classify custom-named Trash Bin as disposal receptacle");
                check(!cache.communalContainers.contains(trashAbs), "Trash Bin must NOT be mixed into normal storage containers");

                for (int cycle = 0; cycle < 3; cycle++) {
                    var st = logistics.stateOf(v.getUUID());
                    st.lastScanTick = Long.MIN_VALUE;
                    st.cooldownUntilTick = Long.MIN_VALUE;
                    logistics.tickLogistics(level, v, cache, overhaul.navigation(), rt.compatHub(), false);
                    if (st.phase == VillagerLogisticsController.Phase.COLLECTING && st.targetPos != null) {
                        v.moveTo(st.targetPos.getX() + 0.5, st.targetPos.getY(), st.targetPos.getZ() + 0.5);
                        logistics.tickLogistics(level, v, cache, overhaul.navigation(), rt.compatHub(), false);
                    }
                    logistics.tickLogistics(level, v, cache, overhaul.navigation(), rt.compatHub(), false);
                    if (st.targetPos != null) {
                        v.moveTo(st.targetPos.getX() + 0.5, st.targetPos.getY(), st.targetPos.getZ() + 1.0);
                        logistics.tickLogistics(level, v, cache, overhaul.navigation(), rt.compatHub(), false);
                    }
                    v.moveTo(centerAbs.getX() + 0.5, centerAbs.getY(), centerAbs.getZ() + 0.5);
                }

                ChestBlockEntity storageChest = (ChestBlockEntity) level.getBlockEntity(storageAbs);
                check(trashChest.countItem(Items.POISONOUS_POTATO) == 2,
                        "Expected 2 plain poisonous potatoes in Trash Bin, got " + trashChest.countItem(Items.POISONOUS_POTATO));
                check(trashChest.countItem(Items.STICK) == 0, "Enchanted stick must NEVER enter Trash Bin");
                check(storageChest != null && storageChest.countItem(Items.POISONOUS_POTATO) == 1,
                        "Custom-named poisonous potato MUST be preserved in normal storage");
                check(storageChest.countItem(Items.STICK) == 1,
                        "Enchanted item MUST be preserved in normal storage");
            } finally {
                overhaul.onEntityRemovedOrDied(v.getUUID());
                v.discard();
                wasteDrop.discard();
                namedDrop.discard();
                enchantedDrop.discard();
                if (level.getBlockEntity(storageAbs) instanceof ChestBlockEntity c) c.clearContent();
                trashChest.clearContent();
                h.setBlock(storageRel, Blocks.AIR);
                h.setBlock(trashRel, Blocks.AIR);
                overhaul.settlements().clearAll();
                logistics.clearAll();
            }
            h.succeed();
        });
    }

    @GameTest(template = "arena_16x8x16", batch = "logistics_edge_cases", timeoutTicks = 120)
    public static void fullStorageInaccessibleContainerCompetitionAndInterruptionHandledSafely(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ActivitiesRuntime rt = McaActivitiesMod.runtime();
        VillagerOverhaulManager overhaul = rt.villagerOverhaul();
        VillagerLogisticsController logistics = overhaul.logistics();

        buildFlatFloor(h, 11, 11);

        // Chest A: sealed behind vertical trapdoors (inaccessible!)
        BlockPos sealedRel = new BlockPos(2, 2, 5);
        h.setBlock(sealedRel, Blocks.CHEST);
        for (int[] c : new int[][]{{1, 5}, {3, 5}, {2, 4}, {2, 6}}) {
            for (int y = 2; y <= 3; y++) {
                h.setBlock(c[0], y, c[1], Blocks.OAK_TRAPDOOR.defaultBlockState()
                        .setValue(TrapDoorBlock.FACING, Direction.EAST)
                        .setValue(TrapDoorBlock.OPEN, true));
            }
        }
        h.setBlock(2, 3, 5, Blocks.STONE_BRICKS);

        // Chest B: accessible, but completely full of granite!
        BlockPos fullRel = new BlockPos(8, 2, 5);
        h.setBlock(fullRel, Blocks.CHEST);
        BlockPos sealedAbs = h.absolutePos(sealedRel);
        BlockPos fullAbs = h.absolutePos(fullRel);
        ChestBlockEntity fullChest = (ChestBlockEntity) level.getBlockEntity(fullAbs);
        check(fullChest != null, "Full chest missing");
        for (int i = 0; i < fullChest.getContainerSize(); i++) {
            fullChest.setItem(i, new ItemStack(Items.GRANITE, 64));
        }

        Villager v1 = spawnEnhanced(h, new BlockPos(5, 2, 5));
        Villager v2 = spawnEnhanced(h, new BlockPos(5, 2, 6));
        ItemEntity ironDrop = spawnAgedDrop(h, new BlockPos(5, 2, 4), new ItemStack(Items.IRON_INGOT, 3), 220);

        h.runAfterDelay(2, () -> {
            try {
                overhaul.settlements().clearAll();
                logistics.clearAll();
                BlockPos centerAbs = h.absolutePos(new BlockPos(5, 2, 5));
                var cache = overhaul.settlements().getOrScan(level, centerAbs, rt.compatHub());

                // 1. When all accessible chests are full and the empty one is sealed, wait safely on delivery deferral
                v1.getInventory().addItem(new ItemStack(Items.COAL, 5));
                VillagerLogisticsController.addPendingDelivery(v1, "minecraft:coal", 5);
                int beforeDefer = logistics.fullStorageDeferrals();
                boolean delivered = logistics.tickLogistics(level, v1, cache, overhaul.navigation(), rt.compatHub(), false);
                check(!delivered, "Cannot deliver coal when accessible chest is full and empty chest is sealed");
                check(logistics.fullStorageDeferrals() > beforeDefer, "Must record clean full-storage deferral");
                check(v1.getInventory().countItem(Items.COAL) == 5, "Carried coal must be retained safely with zero loss");

                // 2. Free 1 slot in Chest B -> clear v1's pending coal so both v1 & v2 compete for ironDrop
                fullChest.setItem(0, ItemStack.EMPTY);
                v1.getInventory().clearContent();
                v1.getPersistentData().remove(VillagerLogisticsController.NBT_PENDING_DELIVERIES);
                logistics.stateOf(v1.getUUID()).fullStorageBackoffUntilTick = Long.MIN_VALUE;
                logistics.stateOf(v1.getUUID()).lastScanTick = Long.MIN_VALUE;
                logistics.stateOf(v2.getUUID()).lastScanTick = Long.MIN_VALUE;

                // Move v1 and v2 slightly away from ironDrop (4 blocks) so they reserve & walk instead of instant pickup
                v1.moveTo(centerAbs.getX() + 0.5, centerAbs.getY(), centerAbs.getZ() + 3.0);
                v2.moveTo(centerAbs.getX() + 1.5, centerAbs.getY(), centerAbs.getZ() + 3.0);

                boolean v1Claimed = logistics.tickLogistics(level, v1, cache, overhaul.navigation(), rt.compatHub(), false);
                boolean v2Claimed = logistics.tickLogistics(level, v2, cache, overhaul.navigation(), rt.compatHub(), false);
                check(v1Claimed, "First villager should reserve eligible iron drop");
                check(!v2Claimed, "Competing second villager must NOT double-reserve the same drop");

                // 3. Interruption releases reservation cleanly so v2 can take over later
                logistics.onVillagerInterrupted(v1.getUUID());
                check(!logistics.reservations().isReservedByOther(ironDrop.getUUID(), v2.getUUID(), level.getGameTime()),
                        "Interrupted villager must release its drop reservation immediately");
            } finally {
                overhaul.onEntityRemovedOrDied(v1.getUUID());
                overhaul.onEntityRemovedOrDied(v2.getUUID());
                v1.discard();
                v2.discard();
                ironDrop.discard();
                if (level.getBlockEntity(sealedAbs) instanceof ChestBlockEntity c) c.clearContent();
                fullChest.clearContent();
                h.setBlock(sealedRel, Blocks.AIR);
                h.setBlock(fullRel, Blocks.AIR);
                overhaul.settlements().clearAll();
                logistics.clearAll();
            }
            h.succeed();
        });
    }
}
