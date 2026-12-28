package dev.otectus.mcaactivities.gametest;

import dev.otectus.mcaactivities.ActivitiesRuntime;
import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.ai.ActivityNpcController;
import dev.otectus.mcaactivities.ai.overhaul.LockAndAccessGuard;
import dev.otectus.mcaactivities.ai.overhaul.NavigationTags;
import dev.otectus.mcaactivities.ai.overhaul.SafePositionValidator;
import dev.otectus.mcaactivities.ai.overhaul.SettlementSurvivalCoordinator;
import dev.otectus.mcaactivities.ai.overhaul.VillagerContextBehaviorController;
import dev.otectus.mcaactivities.ai.overhaul.VillagerOverhaulManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.Set;

/**
 * Live-world GameTests verifying the Villager AI, Navigation &amp; Self-Sufficiency Overhaul
 * on a real running Forge 1.20.1 server without optional dependencies (standalone quarantine).
 */
@GameTestHolder(McaActivitiesMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VillagerOverhaulGameTests {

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

    @GameTest(template = "arena_16x8x16", batch = "overhaul_survival_core", timeoutTicks = 120)
    public static void autonomousSurvivalCropsCookingWaterAndAntiHoarding(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ActivitiesRuntime rt = McaActivitiesMod.runtime();
        VillagerOverhaulManager overhaul = rt.villagerOverhaul();

        buildFlatFloor(h, 9, 9);

        // Place communal chest, filled water cauldron, lit campfire, mature wheat crop, and roofed shelter with bed
        BlockPos chestRel = new BlockPos(2, 2, 2);
        BlockPos cauldronRel = new BlockPos(4, 2, 2);
        BlockPos fireRel = new BlockPos(6, 2, 2);
        BlockPos farmSoilRel = new BlockPos(2, 1, 6);
        BlockPos cropRel = new BlockPos(2, 2, 6);

        h.setBlock(chestRel, Blocks.CHEST);
        h.setBlock(cauldronRel, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));
        h.setBlock(fireRel, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true));
        h.setBlock(farmSoilRel, Blocks.FARMLAND);
        h.setBlock(cropRel, Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7));

        // Roofed bed shelter at (6,2,6)
        h.setBlock(new BlockPos(6, 2, 6), Blocks.RED_BED.defaultBlockState()
                .setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.HEAD));
        h.setBlock(new BlockPos(6, 2, 5), Blocks.RED_BED.defaultBlockState()
                .setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.FOOT));
        for (int x = 5; x <= 7; x++) {
            for (int z = 4; z <= 7; z++) {
                h.setBlock(x, 5, z, Blocks.OAK_PLANKS);
            }
        }

        Villager depositor = null;
        Villager harvester = null;
        Villager cook = null;
        BlockPos chestAbs = h.absolutePos(chestRel);
        try {
            BlockPos centerAbs = h.absolutePos(new BlockPos(4, 2, 4));
            overhaul.settlements().clearAll();
            SettlementSurvivalCoordinator.SettlementCache cache = overhaul.settlements().getOrScan(level, centerAbs, rt.compatHub());

            check(!cache.communalContainers.isEmpty(), "Settlement scanner failed to discover communal chest");
            check(!cache.waterSources.isEmpty(), "Settlement scanner failed to discover filled water cauldron");
            check(!cache.cookingStations.isEmpty(), "Settlement scanner failed to discover lit campfire");
            check(!cache.matureCrops.isEmpty(), "Settlement scanner failed to discover mature wheat crop");
            check(!cache.availableBeds.isEmpty(), "Settlement scanner failed to discover available bed");
            check(!cache.shelterSpots.isEmpty(), "Settlement scanner failed to discover indoor shelter spot");

            // Villager 1: carries surplus bread (8) -> anti-hoarding deposits surplus into unlocked communal chest
            depositor = spawnEnhanced(h, new BlockPos(2, 2, 3));
            depositor.getInventory().addItem(new ItemStack(Items.BREAD, 8));
            boolean dutyRan = overhaul.survival().tickSettlementDuty(level, depositor, cache, overhaul.navigation(), rt.compatHub(), false);
            check(dutyRan, "Surplus carrier should execute anti-hoarding deposit duty");
            ChestBlockEntity chest = (ChestBlockEntity) level.getBlockEntity(chestAbs);
            check(chest != null && chest.countItem(Items.BREAD) >= 3,
                    "Expected >= 3 surplus bread deposited into communal chest, found "
                            + (chest == null ? -1 : chest.countItem(Items.BREAD))
                            + " (lastAction=" + overhaul.survival().stateOf(depositor.getUUID()).lastSurvivalAction
                            + ", containers=" + cache.communalContainers.size() + ")");

            // Villager 2: next to mature wheat crop -> harvests and replants at age 0
            harvester = spawnEnhanced(h, new BlockPos(3, 2, 6));
            // Make food scarce by clearing bread from chest temporarily so harvester harvests mature crop
            chest.clearContent();
            overhaul.settlements().invalidateNear(level, centerAbs);
            cache = overhaul.settlements().getOrScan(level, centerAbs, rt.compatHub());
            boolean harvested = overhaul.survival().tickSettlementDuty(level, harvester, cache, overhaul.navigation(), rt.compatHub(), false);
            check(harvested, "Harvester should harvest mature crop during food shortage");
            check(level.getBlockState(h.absolutePos(cropRel)).getValue(CropBlock.AGE) == 0,
                    "Harvested wheat crop must be replanted at age 0");

            // Villager 3: next to lit campfire with raw beef -> cooks real cooked beef
            cook = spawnEnhanced(h, new BlockPos(6, 2, 3));
            cook.getInventory().addItem(new ItemStack(Items.BEEF, 2));
            boolean cooked = overhaul.survival().tickSettlementDuty(level, cook, cache, overhaul.navigation(), rt.compatHub(), false);
            check(cooked, "Villager near lit campfire with raw beef should cook it");
            check(cook.getInventory().countItem(Items.COOKED_BEEF) >= 1, "Cooked beef not produced from raw beef");
        } finally {
            if (depositor != null) { overhaul.onEntityRemovedOrDied(depositor.getUUID()); depositor.discard(); }
            if (harvester != null) { overhaul.onEntityRemovedOrDied(harvester.getUUID()); harvester.discard(); }
            if (cook != null) { overhaul.onEntityRemovedOrDied(cook.getUUID()); cook.discard(); }
            if (level.getBlockEntity(chestAbs) instanceof ChestBlockEntity c) c.clearContent();
            h.setBlock(chestRel, Blocks.AIR);
            h.setBlock(cauldronRel, Blocks.AIR);
            h.setBlock(fireRel, Blocks.AIR);
            h.setBlock(cropRel, Blocks.AIR);
            h.setBlock(new BlockPos(6, 2, 6), Blocks.AIR);
            h.setBlock(new BlockPos(6, 2, 5), Blocks.AIR);
            overhaul.settlements().clearAll();
        }
        h.succeed();
    }

    @GameTest(template = "arena_16x8x16", timeoutTicks = 120)
    public static void doorsGatesIronDoorSafetyAndMultiVillagerNoSlam(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ActivitiesRuntime rt = McaActivitiesMod.runtime();
        VillagerOverhaulManager overhaul = rt.villagerOverhaul();

        buildFlatFloor(h, 9, 9);

        // Wooden door at (3,2,4), fence gate at (5,2,4), iron door at (7,2,4)
        BlockPos woodRel = new BlockPos(3, 2, 4);
        BlockPos gateRel = new BlockPos(5, 2, 4);
        BlockPos ironRel = new BlockPos(7, 2, 4);
        h.setBlock(woodRel, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER).setValue(DoorBlock.OPEN, false));
        h.setBlock(woodRel.above(), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER).setValue(DoorBlock.OPEN, false));
        h.setBlock(gateRel, Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.OPEN, false));
        h.setBlock(ironRel, Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER).setValue(DoorBlock.OPEN, false));
        h.setBlock(ironRel.above(), Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER).setValue(DoorBlock.OPEN, false));

        Villager v1 = spawnEnhanced(h, new BlockPos(3, 2, 3));
        Villager v2 = spawnEnhanced(h, new BlockPos(3, 2, 5));

        BlockPos woodAbs = h.absolutePos(woodRel);
        BlockPos gateAbs = h.absolutePos(gateRel);
        BlockPos ironAbs = h.absolutePos(ironRel);

        long now = level.getGameTime();
        check(overhaul.navigation().doorHandler().tryOpenIfEntrance(level, v1, woodAbs, now, rt.compatHub()),
                "Villager must reliably open unlocked wooden door");
        check(level.getBlockState(woodAbs).getValue(DoorBlock.OPEN), "Wooden door did not open");

        // Move v1 next to fence gate & iron door
        v1.moveTo(gateAbs.getX() + 0.5, gateAbs.getY(), gateAbs.getZ() - 0.8, 0f, 0f);
        check(overhaul.navigation().doorHandler().tryOpenIfEntrance(level, v1, gateAbs, now, rt.compatHub()),
                "Villager must reliably open unlocked fence gate");
        check(level.getBlockState(gateAbs).getValue(FenceGateBlock.OPEN), "Fence gate did not open");

        v1.moveTo(ironAbs.getX() + 0.5, ironAbs.getY(), ironAbs.getZ() - 0.8, 0f, 0f);
        check(!overhaul.navigation().doorHandler().tryOpenIfEntrance(level, v1, ironAbs, now, rt.compatHub()),
                "Villager must NEVER open iron door");
        check(!level.getBlockState(ironAbs).getValue(DoorBlock.OPEN), "Iron door must remain closed");

        // Hazard & preferred path classification checks
        check(NavigationTags.isNavigationHazard(Blocks.SWEET_BERRY_BUSH.defaultBlockState()), "Sweet berry bush must be hazard");
        check(NavigationTags.isNavigationHazard(Blocks.CACTUS.defaultBlockState()), "Cactus must be hazard");
        check(NavigationTags.isPreferredPathSurface(Blocks.DIRT_PATH.defaultBlockState()), "Dirt path must be preferred surface");
        check(NavigationTags.isConfinementBarrier(Blocks.IRON_BARS.defaultBlockState()), "Iron bars must be confinement barrier");

        // Keep door open while v2 is right beside woodAbs even after v1 walks away
        h.runAfterDelay(20, () -> {
            v1.moveTo(ironAbs.getX() + 0.5, ironAbs.getY(), ironAbs.getZ() - 0.8, 0f, 0f);
            v2.moveTo(woodAbs.getX() + 0.5, woodAbs.getY(), woodAbs.getZ() + 1.0, 0f, 0f);
            overhaul.navigation().doorHandler().tickDoors(level, v1, rt.compatHub());
            check(level.getBlockState(woodAbs).getValue(DoorBlock.OPEN),
                    "Door must stay open while another villager is standing in/near the doorway");
            // Move v2 away and verify door safely closes
            v2.moveTo(ironAbs.getX() + 0.5, ironAbs.getY(), ironAbs.getZ() + 2.0, 0f, 0f);
            overhaul.navigation().doorHandler().tickDoors(level, v1, rt.compatHub());
            check(!level.getBlockState(woodAbs).getValue(DoorBlock.OPEN),
                    "Door should close cleanly once all villagers clear the doorway");
            v1.discard();
            v2.discard();
            h.succeed();
        });
    }

    @GameTest(template = "arena_16x8x16", timeoutTicks = 160)
    public static void waterEscapeHoleEscapeAndStrictPrisonConfinement(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ActivitiesRuntime rt = McaActivitiesMod.runtime();
        VillagerOverhaulManager overhaul = rt.villagerOverhaul();

        buildFlatFloor(h, 11, 11);

        // 1. Accidental 2-block deep dirt pit at (2, 2, 2) with rim at y=4
        for (int x = 1; x <= 3; x++) {
            for (int z = 1; z <= 3; z++) {
                for (int y = 2; y <= 3; y++) {
                    if (x == 2 && z == 2) continue;
                    h.setBlock(x, y, z, Blocks.DIRT);
                }
            }
        }
        Villager pitVillager = spawnEnhanced(h, new BlockPos(2, 2, 2));
        BlockPos pitAbs = h.absolutePos(new BlockPos(2, 2, 2));

        // 2. Intentional iron-bar prison cell at (7, 2, 2) + detained marker
        for (int x = 6; x <= 8; x++) {
            for (int z = 1; z <= 3; z++) {
                for (int y = 2; y <= 3; y++) {
                    if (x == 7 && z == 2) continue;
                    h.setBlock(x, y, z, Blocks.IRON_BARS);
                }
            }
        }
        Villager prisoner = spawnEnhanced(h, new BlockPos(7, 2, 2));
        prisoner.getPersistentData().putBoolean(ActivityNpcController.CRIME_DETAINED_KEY, true);
        BlockPos cellAbs = h.absolutePos(new BlockPos(7, 2, 2));

        // 3. Recessed 3x3 water basin centered at (2, 2, 7) with stone floor at y=0 and dry grass rim at y=2
        for (int x = 1; x <= 3; x++) {
            for (int z = 6; z <= 8; z++) {
                h.setBlock(x, 0, z, Blocks.STONE);
                h.setBlock(x, 1, z, Blocks.WATER);
            }
        }
        Villager swimmer = spawnEnhanced(h, new BlockPos(2, 1, 7));

        h.runAfterDelay(2, () -> {
            swimmer.setAirSupply(30); // Imminent drowning after real fluid tick sets isInWater()
            check(swimmer.isInWater(), "Swimmer should be immersed in water pool before recovery");

            // Confinement signals check
            var pitSignals = LockAndAccessGuard.detectConfinement(level, pitVillager, false, rt.compatHub());
            var cellSignals = LockAndAccessGuard.detectConfinement(level, prisoner, false, rt.compatHub());
            check(!pitSignals.isIntentionallyConfined(), "Accidental dirt pit must NOT be classified as intentional confinement");
            check(cellSignals.isIntentionallyConfined(), "Iron-bar prison cell + detained must be classified as intentional confinement");

            // Tick navigation controller deterministically across recovery window
            for (int step = 0; step < 30; step++) {
                overhaul.navigation().tickNavigation(level, pitVillager,
                        dev.otectus.mcaactivities.core.autonomy.VillagerPriorityTier.IDLE,
                        false, false, false, rt.compatHub(), 5);
                overhaul.navigation().tickNavigation(level, prisoner,
                        dev.otectus.mcaactivities.core.autonomy.VillagerPriorityTier.EXTERNALLY_CONTROLLED,
                        false, false, true, rt.compatHub(), 5);
                overhaul.navigation().tickNavigation(level, swimmer,
                        dev.otectus.mcaactivities.core.autonomy.VillagerPriorityTier.IMMINENT_ENVIRONMENTAL_DANGER,
                        false, false, false, rt.compatHub(), 5);
            }

            check(!pitVillager.blockPosition().equals(pitAbs),
                    "Villager trapped in accidental dirt pit must escape to validated safe ground");
            check(SafePositionValidator.isSafeStandingPos(level, pitVillager, pitVillager.blockPosition(), rt.compatHub()),
                    "Pit escape destination must be a safe standing position");

            check(prisoner.blockPosition().equals(cellAbs),
                    "Imprisoned villager in iron-bar cell MUST NEVER escape confinement");

            check(!level.getFluidState(swimmer.blockPosition()).is(net.minecraft.tags.FluidTags.WATER),
                    "Drowning villager in water pool must be rescued onto safe dry land");

            pitVillager.discard();
            prisoner.discard();
            swimmer.discard();
            h.succeed();
        });
    }

    @GameTest(template = "arena_16x8x16", batch = "overhaul_stay", timeoutTicks = 100)
    public static void authoritativeStayOverridesWalkTargetsAndPermitsSelfCare(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ActivitiesRuntime rt = McaActivitiesMod.runtime();
        VillagerOverhaulManager overhaul = rt.villagerOverhaul();

        buildFlatFloor(h, 9, 9);

        BlockPos postRel = new BlockPos(4, 2, 4);
        BlockPos chestRel = new BlockPos(5, 2, 4);
        h.setBlock(chestRel, Blocks.CHEST);
        BlockPos chestAbs = h.absolutePos(chestRel);
        ChestBlockEntity chest = (ChestBlockEntity) level.getBlockEntity(chestAbs);
        check(chest != null, "Adjacent chest missing");
        chest.setItem(0, new ItemStack(Items.COOKED_BEEF, 2));

        Villager staying = spawnEnhanced(h, postRel);
        try {
            BlockPos postAbs = h.absolutePos(postRel);
            VillagerContextBehaviorController.setPersistedStayAnchor(staying, level, postAbs);
            check(VillagerContextBehaviorController.isStayActive(staying), "Persisted Stay anchor must activate Stay");
            check(!overhaul.permitsRecreation(staying), "Authoritative Stay must block voluntary recreation");

            // Inject an unrelated walk target & injure villager slightly to trigger stationary self-care
            staying.getBrain().setMemory(MemoryModuleType.WALK_TARGET,
                    new WalkTarget(h.absolutePos(new BlockPos(8, 2, 8)), 0.6f, 0));
            staying.setHealth(12.0f);

            // Run stay enforcement + stationary self-care
            overhaul.contextBehavior().tickAuthoritativeStay(level, staying,
                    dev.otectus.mcaactivities.compat.townstead.TownsteadDeepBridge.DeepNeedsView.UNAVAILABLE,
                    overhaul.survival(), rt.compatHub());

            check(!staying.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET),
                    "Authoritative Stay must clear competing walk targets");
            check(staying.blockPosition().closerThan(postAbs, 2.0),
                    "Staying villager must remain at Stay anchor");
            check(chest.countItem(Items.COOKED_BEEF) < 2,
                    "Staying villager should consume food from adjacent unlocked chest without leaving post");

            // Verify Stay anchor persists cleanly in entity NBT
            check(VillagerContextBehaviorController.getPersistedStayAnchor(staying, level)
                    .map(postAbs::equals).orElse(false), "Stay anchor must persist in entity NBT");
        } finally {
            overhaul.onEntityRemovedOrDied(staying.getUUID());
            staying.discard();
            chest.clearContent();
            h.setBlock(chestRel, Blocks.AIR);
        }
        h.succeed();
    }

    @GameTest(template = "arena_16x8x16", batch = "overhaul_bed_recovery", timeoutTicks = 100)
    public static void brokenHomeBedRecoversToAvailableVillageBed(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ActivitiesRuntime rt = McaActivitiesMod.runtime();
        VillagerOverhaulManager overhaul = rt.villagerOverhaul();

        buildFlatFloor(h, 9, 9);

        BlockPos brokenHomeAbs = h.absolutePos(new BlockPos(2, 2, 2));
        BlockPos realBedHeadRel = new BlockPos(6, 2, 4);
        BlockPos realBedFootRel = new BlockPos(6, 2, 3);
        h.setBlock(realBedHeadRel, Blocks.BLUE_BED.defaultBlockState()
                .setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.HEAD));
        h.setBlock(realBedFootRel, Blocks.BLUE_BED.defaultBlockState()
                .setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.FOOT));

        Villager villager = spawnEnhanced(h, new BlockPos(3, 2, 4));
        villager.getBrain().setMemory(MemoryModuleType.HOME, GlobalPos.of(level.dimension(), brokenHomeAbs));

        h.runAfterDelay(2, () -> {
            long prevDayTime = level.getDayTime();
            try {
                level.setDayTime(13000L); // Nighttime
                overhaul.settlements().clearAll();
                var cache = overhaul.settlements().getOrScan(level, villager.blockPosition(), rt.compatHub());
                boolean recovered = overhaul.contextBehavior().tickHomeNightAndWeather(level, villager,
                        dev.otectus.mcaactivities.compat.townstead.TownsteadDeepBridge.DeepNeedsView.UNAVAILABLE,
                        cache, overhaul.navigation(), rt.compatHub());
                check(recovered, "Villager with broken home bed at night must recover to available village bed"
                        + " (beds=" + cache.availableBeds.size() + ", onGround=" + villager.onGround()
                        + ", pos=" + villager.blockPosition().toShortString() + ")");
                check(villager.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET) || villager.isSleeping(),
                        "Villager should navigate to or sleep in recovered village bed");
            } finally {
                level.setDayTime(prevDayTime);
                overhaul.onEntityRemovedOrDied(villager.getUUID());
                villager.discard();
                h.setBlock(realBedHeadRel, Blocks.AIR);
                h.setBlock(realBedFootRel, Blocks.AIR);
                overhaul.settlements().clearAll();
            }
            h.succeed();
        });
    }

    @GameTest(template = "arena_16x8x16", batch = "overhaul_trapdoor_nav", timeoutTicks = 120)
    public static void verticalTrapdoorGateBlockedAndRoutedAround(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ActivitiesRuntime rt = McaActivitiesMod.runtime();
        VillagerOverhaulManager overhaul = rt.villagerOverhaul();

        buildFlatFloor(h, 11, 9);

        // Enclose outer arena perimeter so the villager cannot drop off onto superflat ground outside the arena
        for (int x = 0; x < 11; x++) {
            for (int y = 2; y <= 4; y++) {
                h.setBlock(x, y, 0, Blocks.STONE_BRICKS);
                h.setBlock(x, y, 8, Blocks.STONE_BRICKS);
            }
        }
        for (int z = 0; z < 9; z++) {
            for (int y = 2; y <= 4; y++) {
                h.setBlock(0, y, z, Blocks.STONE_BRICKS);
                h.setBlock(10, y, z, Blocks.STONE_BRICKS);
            }
        }

        // Build dividing wall along x=5 (z=1..7, y=2..4) with:
        // - Vertical wooden trapdoor gate (OPEN=true) at (5, 2..4, 4)
        // - Real open archway at (5, 2..3, 2)
        // - Low top-half horizontal trapdoor ceiling at (5, 3, 6) with open feet at (5, 2, 6)
        for (int z = 1; z < 8; z++) {
            for (int y = 2; y <= 4; y++) {
                h.setBlock(5, y, z, Blocks.STONE_BRICKS);
            }
        }
        for (int y = 2; y <= 4; y++) {
            h.setBlock(5, y, 4, Blocks.OAK_TRAPDOOR.defaultBlockState()
                    .setValue(TrapDoorBlock.FACING, Direction.EAST)
                    .setValue(TrapDoorBlock.OPEN, true)
                    .setValue(TrapDoorBlock.HALF, Half.BOTTOM));
        }
        h.setBlock(5, 2, 2, Blocks.AIR);
        h.setBlock(5, 3, 2, Blocks.AIR);

        // Low trapdoor ceiling corridor at (5, 2, 6) -> open feet, closed top-half trapdoor at head (1.8125m < 1.95m)
        h.setBlock(5, 2, 6, Blocks.AIR);
        h.setBlock(5, 3, 6, Blocks.OAK_TRAPDOOR.defaultBlockState()
                .setValue(TrapDoorBlock.FACING, Direction.EAST)
                .setValue(TrapDoorBlock.OPEN, false)
                .setValue(TrapDoorBlock.HALF, Half.TOP));

        Villager v = spawnEnhanced(h, new BlockPos(3, 2, 4));
        BlockPos trapdoorAbs = h.absolutePos(new BlockPos(5, 2, 4));
        BlockPos goalAbs = h.absolutePos(new BlockPos(7, 2, 4));

        // Wait 2 ticks so Minecraft physics sets v.onGround() == true naturally before live pathfinding
        h.runAfterDelay(2, () -> {
            try {
                check(v.onGround(), "Test villager must land on ground before pathfinding probe");
                // 1. Vertical trapdoors must NEVER be classified as openable entrances or toggled by VillagerDoorHandler
                check(!NavigationTags.isOpenableEntrance(level.getBlockState(trapdoorAbs)),
                        "Vertical wooden trapdoor must NOT be classified as an openable entrance");
                check(!overhaul.navigation().doorHandler().tryOpenIfEntrance(level, v, trapdoorAbs, level.getGameTime(), rt.compatHub()),
                        "VillagerDoorHandler must refuse to toggle trapdoors");
                check(!SafePositionValidator.hasClearLineOfTravel(level, h.absolutePos(new BlockPos(4, 2, 4)),
                                h.absolutePos(new BlockPos(6, 2, 4)), rt.compatHub()),
                        "SafePositionValidator must reject line-of-travel through vertical trapdoors");

                // 2. Pathfinding must route around the vertical trapdoor gate through the real archway at z=2
                Path routed = v.getNavigation().createPath(goalAbs, 0);
                BlockPos archAbs = h.absolutePos(new BlockPos(5, 2, 2));
                check(routed != null && routed.canReach(),
                        "Villager must find a reachable detour through the real archway around the trapdoor gate ("
                                + (routed == null ? "null" : "canReach=" + routed.canReach() + " end=" + routed.getEndNode() + " count=" + routed.getNodeCount())
                                + ", vPos=" + v.blockPosition().toShortString() + ", goal=" + goalAbs.toShortString()
                                + ", archBlocks=[" + level.getBlockState(archAbs.below()).getBlock() + ","
                                + level.getBlockState(archAbs).getBlock() + ","
                                + level.getBlockState(archAbs.above()).getBlock() + ","
                                + level.getBlockState(archAbs.above(2)).getBlock() + "])");
                for (int i = 0; i < routed.getNodeCount(); i++) {
                    Node n = routed.getNode(i);
                    check(!(n.x == trapdoorAbs.getX() && n.z == trapdoorAbs.getZ()),
                            "Path must NEVER pass through vertical trapdoor gate at " + trapdoorAbs.toShortString());
                }

                // 3. Seal the real archway at z=2 so ONLY the vertical trapdoor gate and low trapdoor ceiling remain
                h.setBlock(5, 2, 2, Blocks.STONE_BRICKS);
                h.setBlock(5, 3, 2, Blocks.STONE_BRICKS);
                check(!overhaul.navigation().isDestinationAccessible(level, v, goalAbs, rt.compatHub()),
                        "Destination separated only by vertical trapdoors or low head-height trapdoor ceiling must be unreachable");
            } finally {
                overhaul.onEntityRemovedOrDied(v.getUUID());
                v.discard();
            }
            h.succeed();
        });
    }

    @GameTest(template = "arena_16x8x16", batch = "overhaul_chest_spreading", timeoutTicks = 120)
    public static void multiVillagerFoodChestSpreadingAndUnreachableFallback(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ActivitiesRuntime rt = McaActivitiesMod.runtime();
        VillagerOverhaulManager overhaul = rt.villagerOverhaul();

        buildFlatFloor(h, 11, 11);

        // Chest A at (2, 2, 5): closest to villagers at x=6, but sealed inside vertical trapdoors!
        BlockPos chestARel = new BlockPos(2, 2, 5);
        h.setBlock(chestARel, Blocks.CHEST);
        ((ChestBlockEntity) level.getBlockEntity(h.absolutePos(chestARel))).setItem(0, new ItemStack(Items.BREAD, 16));
        int[][] ring = {{1, 5}, {3, 5}, {2, 4}, {2, 6}};
        for (int[] c : ring) {
            for (int y = 2; y <= 3; y++) {
                h.setBlock(c[0], y, c[1], Blocks.OAK_TRAPDOOR.defaultBlockState()
                        .setValue(TrapDoorBlock.FACING, Direction.EAST)
                        .setValue(TrapDoorBlock.OPEN, true));
            }
        }
        h.setBlock(2, 3, 5, Blocks.STONE_BRICKS);

        // Chest B at (9, 2, 2) and Chest C at (9, 2, 8): accessible food chests
        BlockPos chestBRel = new BlockPos(9, 2, 2);
        BlockPos chestCRel = new BlockPos(9, 2, 8);
        h.setBlock(chestBRel, Blocks.CHEST);
        h.setBlock(chestCRel, Blocks.CHEST);
        ((ChestBlockEntity) level.getBlockEntity(h.absolutePos(chestBRel))).setItem(0, new ItemStack(Items.BREAD, 16));
        ((ChestBlockEntity) level.getBlockEntity(h.absolutePos(chestCRel))).setItem(0, new ItemStack(Items.BREAD, 16));

        BlockPos chestAAbs = h.absolutePos(chestARel);
        BlockPos chestBAbs = h.absolutePos(chestBRel);
        BlockPos chestCAbs = h.absolutePos(chestCRel);

        Villager[] villagers = {
                spawnEnhanced(h, new BlockPos(6, 2, 4)),
                spawnEnhanced(h, new BlockPos(6, 2, 5)),
                spawnEnhanced(h, new BlockPos(6, 2, 6)),
                spawnEnhanced(h, new BlockPos(5, 2, 5))
        };

        h.runAfterDelay(2, () -> {
            try {
                BlockPos centerAbs = h.absolutePos(new BlockPos(5, 2, 5));
                overhaul.settlements().invalidateNear(level, centerAbs);
                var cache = overhaul.settlements().getOrScan(level, centerAbs, rt.compatHub());

                Set<BlockPos> chosenChests = new HashSet<>();
                for (Villager v : villagers) {
                    check(v.onGround(), "Test villager must be grounded before live pathing");
                    v.setHealth(10.0f); // Triggers standalone proactive hunger
                    boolean acted = overhaul.survival().tickPersonalSurvival(level, v,
                            dev.otectus.mcaactivities.compat.townstead.TownsteadDeepBridge.DeepNeedsView.UNAVAILABLE,
                            cache, overhaul.navigation(), rt.compatHub());
                    check(acted, "Hungry villager should select an accessible food chest");
                    var active = overhaul.navigation().stateOf(v.getUUID()).activeTarget;
                    check(active != null && active.logicalTarget() != null, "Active target must be tracked");
                    check(!chestAAbs.equals(active.logicalTarget()),
                            "Villager must NOT target Chest A sealed behind vertical trapdoors");
                    check(chestBAbs.equals(active.logicalTarget()) || chestCAbs.equals(active.logicalTarget()),
                            "Villager must choose an accessible chest (B or C), got " + active.logicalTarget().toShortString());
                    chosenChests.add(active.logicalTarget());
                }
                check(chosenChests.size() == 2,
                        "4 hungry villagers must spread across BOTH accessible chests instead of dogpiling 1");
            } finally {
                for (Villager v : villagers) {
                    overhaul.onEntityRemovedOrDied(v.getUUID());
                    v.discard();
                }
                if (level.getBlockEntity(chestAAbs) instanceof ChestBlockEntity c) c.clearContent();
                if (level.getBlockEntity(chestBAbs) instanceof ChestBlockEntity c) c.clearContent();
                if (level.getBlockEntity(chestCAbs) instanceof ChestBlockEntity c) c.clearContent();
                h.setBlock(chestARel, Blocks.AIR);
                h.setBlock(chestBRel, Blocks.AIR);
                h.setBlock(chestCRel, Blocks.AIR);
                overhaul.settlements().clearAll();
            }
            h.succeed();
        });
    }
}
