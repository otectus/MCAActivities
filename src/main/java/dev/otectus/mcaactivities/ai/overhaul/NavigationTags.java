package dev.otectus.mcaactivities.ai.overhaul;

import dev.otectus.mcaactivities.McaActivitiesMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.BeaconBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BrewingStandBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.ChiseledBookShelfBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.JukeboxBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.MagmaBlock;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SmokerBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WitherRoseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.material.Fluids;

/**
 * Extensible block tags and fast block-state classifiers supporting vanilla, Townstead,
 * Farmer's Delight, Macaw's, and other modded infrastructure and hazards without static dependencies.
 */
public final class NavigationTags {
    public static final TagKey<Block> NAVIGATION_HAZARDS = tag(McaActivitiesMod.MOD_ID, "navigation_hazards");
    public static final TagKey<Block> PREFERRED_PATHS = tag(McaActivitiesMod.MOD_ID, "preferred_paths");
    public static final TagKey<Block> DRINKABLE_WATER_BLOCKS = tag(McaActivitiesMod.MOD_ID, "drinkable_water_blocks");
    public static final TagKey<Block> COOKING_STATIONS = tag(McaActivitiesMod.MOD_ID, "cooking_stations");
    public static final TagKey<Block> CONFINEMENT_BARRIERS = tag(McaActivitiesMod.MOD_ID, "confinement_barriers");

    // Soft tag references for Townstead / ecosystem data packs (zero static class dependency)
    public static final TagKey<Block> TOWNSTEAD_CLEAN_WATER = tag("townstead", "clean_water");
    public static final TagKey<Block> TOWNSTEAD_NOT_STORAGE = tag("townstead", "not_storage");
    public static final TagKey<Block> TOWNSTEAD_PERSONAL_STORAGE = tag("townstead", "storage_roles/personal");
    public static final TagKey<Block> TOWNSTEAD_KITCHEN_STATIONS = tag("townstead", "kitchen/cooking_stations");
    public static final TagKey<Block> TOWNSTEAD_KITCHEN_HEAT = tag("townstead", "kitchen/heat_sources");
    public static final TagKey<Block> TOWNSTEAD_STORAGE = tag("townstead", "storage");

    private static TagKey<Block> tag(String namespace, String path) {
        return TagKey.create(Registries.BLOCK, new ResourceLocation(namespace, path));
    }

    private NavigationTags() {}

    /**
     * Returns true for blocks that damage, trap, burn, or dangerously impede villagers.
     */
    public static boolean isNavigationHazard(BlockState state) {
        if (state == null || state.isAir()) return false;
        if (state.is(NAVIGATION_HAZARDS)) return true;
        if (state.is(BlockTags.FIRE) || state.is(Blocks.LAVA) || state.getFluidState().is(Fluids.LAVA)
                || state.getFluidState().is(Fluids.FLOWING_LAVA)) {
            return true;
        }
        Block block = state.getBlock();
        if (block instanceof SweetBerryBushBlock
                || block == Blocks.CACTUS
                || block instanceof MagmaBlock
                || block instanceof WitherRoseBlock
                || block instanceof PowderSnowBlock
                || block == Blocks.POINTED_DRIPSTONE
                || block == Blocks.COBWEB) {
            return true;
        }
        if (block instanceof CampfireBlock) {
            return state.hasProperty(CampfireBlock.LIT) && state.getValue(CampfireBlock.LIT);
        }
        return false;
    }

    /**
     * Returns true for established roads, paths, bridges, planks, stairs, and modded paths.
     */
    public static boolean isPreferredPathSurface(BlockState state) {
        if (state == null || state.isAir()) return false;
        if (state.is(PREFERRED_PATHS)) return true;
        Block b = state.getBlock();
        if (b == Blocks.DIRT_PATH || b == Blocks.GRAVEL || b == Blocks.COBBLESTONE
                || b == Blocks.MOSSY_COBBLESTONE || b == Blocks.STONE_BRICKS
                || b == Blocks.SMOOTH_STONE || b == Blocks.POLISHED_ANDESITE
                || b == Blocks.BRICKS || b == Blocks.SANDSTONE
                || b instanceof StairBlock || b instanceof SlabBlock) {
            return true;
        }
        return state.is(BlockTags.PLANKS) || state.is(BlockTags.STONE_BRICKS);
    }

    /**
     * Returns true if the block is a vertical (open) trapdoor standing upright like a gate, wall,
     * shutter, or railing. Vertical trapdoors obstruct horizontal walking and must NEVER be treated
     * as passable open doors.
     */
    public static boolean isVerticalTrapdoor(BlockState state) {
        return state != null
                && state.getBlock() instanceof TrapDoorBlock
                && state.hasProperty(TrapDoorBlock.OPEN)
                && state.getValue(TrapDoorBlock.OPEN);
    }

    /**
     * Returns true if the block is a horizontal closed trapdoor placed on the top half of its block
     * (walkable on top at {@code y + 1}, but obstructs standing/headroom inside {@code y}).
     */
    public static boolean isTopHorizontalTrapdoor(BlockState state) {
        return state != null
                && state.getBlock() instanceof TrapDoorBlock
                && state.hasProperty(TrapDoorBlock.OPEN)
                && !state.getValue(TrapDoorBlock.OPEN)
                && state.hasProperty(TrapDoorBlock.HALF)
                && state.getValue(TrapDoorBlock.HALF) == Half.TOP;
    }

    /**
     * Returns true if the block is a non-iron, hand-openable horizontal entrance (wooden doors,
     * fence gates, or modded doors/gates exposing {@link BlockStateProperties#OPEN}).
     *
     * <p>Trapdoors are deliberately excluded: horizontal trapdoors serve as bridge decks/floors/ceilings
     * and vertical trapdoors serve as shutters, railings, or decorative walls.
     */
    public static boolean isOpenableEntrance(BlockState state) {
        if (state == null || state.isAir()) return false;
        Block b = state.getBlock();
        if (b instanceof TrapDoorBlock || b == Blocks.IRON_DOOR || b == Blocks.IRON_TRAPDOOR
                || state.is(CONFINEMENT_BARRIERS)) {
            return false;
        }
        if (b instanceof DoorBlock door) {
            return door.type().canOpenByHand();
        }
        if (b instanceof FenceGateBlock) {
            return true;
        }
        // Modded doors/gates (e.g., Macaw's Doors / Dramatic Doors) tagged as doors/fence_gates with OPEN property
        if ((state.is(BlockTags.WOODEN_DOORS) || state.is(BlockTags.FENCE_GATES))
                && state.hasProperty(BlockStateProperties.OPEN)) {
            return true;
        }
        return false;
    }

    public static boolean isConfinementBarrier(BlockState state) {
        if (state == null || state.isAir()) return false;
        if (state.is(CONFINEMENT_BARRIERS)) return true;
        Block b = state.getBlock();
        return b == Blocks.IRON_BARS || b == Blocks.IRON_DOOR || b == Blocks.IRON_TRAPDOOR
                || b == Blocks.REINFORCED_DEEPSLATE || b == Blocks.BEDROCK;
    }

    /**
     * Returns true if the block can provide real drinking water (water cauldron, clean water block,
     * water source, or kitchen sink/well tagged via datapack).
     */
    public static boolean isWaterSourceBlock(BlockState state) {
        if (state == null || state.isAir()) return false;
        if (state.is(DRINKABLE_WATER_BLOCKS) || state.is(TOWNSTEAD_CLEAN_WATER)) {
            return true;
        }
        if (state.is(Blocks.WATER_CAULDRON)) {
            return state.hasProperty(LayeredCauldronBlock.LEVEL) && state.getValue(LayeredCauldronBlock.LEVEL) > 0;
        }
        return state.getFluidState().is(Fluids.WATER) && state.getFluidState().isSource();
    }

    /**
     * Returns true if the block is a clean/treated water source (cauldron, clean-water tag, kitchen sink).
     */
    public static boolean isCleanWaterBlock(BlockState state) {
        if (state == null || state.isAir()) return false;
        if (state.is(DRINKABLE_WATER_BLOCKS) || state.is(TOWNSTEAD_CLEAN_WATER)) {
            return true;
        }
        return state.is(Blocks.WATER_CAULDRON)
                && state.hasProperty(LayeredCauldronBlock.LEVEL)
                && state.getValue(LayeredCauldronBlock.LEVEL) > 0;
    }

    /**
     * Returns true if the block is a usable cooking/boiling heat source (lit campfire, furnace, smoker,
     * or Farmer's Delight / Townstead stove / cooking station).
     */
    public static boolean isUsableCookingStation(BlockState state) {
        if (state == null || state.isAir()) return false;
        if (state.is(COOKING_STATIONS) || state.is(TOWNSTEAD_KITCHEN_STATIONS) || state.is(TOWNSTEAD_KITCHEN_HEAT)) {
            if (state.hasProperty(BlockStateProperties.LIT)) {
                return state.getValue(BlockStateProperties.LIT);
            }
            return true;
        }
        Block b = state.getBlock();
        if (b instanceof CampfireBlock) {
            return state.hasProperty(CampfireBlock.LIT) && state.getValue(CampfireBlock.LIT);
        }
        return b instanceof SmokerBlock || b instanceof FurnaceBlock;
    }

    public static boolean isUnlitCampfire(BlockState state) {
        return state != null && state.getBlock() instanceof CampfireBlock
                && state.hasProperty(CampfireBlock.LIT)
                && !state.getValue(CampfireBlock.LIT);
    }

    public static boolean isDisallowedStorage(BlockState state) {
        if (state == null) return true;
        if (state.is(TOWNSTEAD_NOT_STORAGE) || state.is(TOWNSTEAD_PERSONAL_STORAGE)
                || state.is(Blocks.ENDER_CHEST)) {
            return true;
        }
        Block b = state.getBlock();
        return b instanceof AbstractFurnaceBlock
                || b instanceof BrewingStandBlock
                || b instanceof HopperBlock
                || b instanceof DispenserBlock
                || b instanceof CampfireBlock
                || b instanceof JukeboxBlock
                || b instanceof ChiseledBookShelfBlock
                || b instanceof LecternBlock
                || b instanceof BeaconBlock
                || b instanceof EnderChestBlock;
    }
}
