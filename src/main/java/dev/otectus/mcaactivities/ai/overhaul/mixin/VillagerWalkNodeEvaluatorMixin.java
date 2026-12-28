package dev.otectus.mcaactivities.ai.overhaul.mixin;

import dev.otectus.mcaactivities.ai.overhaul.LockAndAccessGuard;
import dev.otectus.mcaactivities.ai.overhaul.NavigationTags;
import dev.otectus.mcaactivities.ai.overhaul.VillagerOverhaulManager;
import dev.otectus.mcaactivities.compat.CompatHub;
import dev.otectus.mcaactivities.compat.townstead.TownsteadDeepBridge;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Narrow vanilla {@link WalkNodeEvaluator} enhancement strictly scoped to MCA villagers
 * (and opt-in test villagers) via {@link VillagerOverhaulManager#isEnhancedVillager}.
 *
 * <p>Injects at per-cell {@code getBlockPathType(BlockGetter, int, int, int)} (exact cell coordinates
 * for both feet and head, BEFORE {@code evaluateBlockPathType} converts {@code DOOR_WOOD_CLOSED}
 * into {@code WALKABLE_DOOR}) and at {@code findAcceptedNode} for exact vertical clearance,
 * partial-block/trapdoor safety, barrier-top rejection, and admissible road/bridge preferences.
 */
@Mixin(WalkNodeEvaluator.class)
public abstract class VillagerWalkNodeEvaluatorMixin extends NodeEvaluator {
    @Unique
    private final BlockPos.MutableBlockPos mcaactivities$cellCursor = new BlockPos.MutableBlockPos();
    @Unique
    private final BlockPos.MutableBlockPos mcaactivities$nodeCursor = new BlockPos.MutableBlockPos();

    @Inject(
            method = "getBlockPathType(Lnet/minecraft/world/level/BlockGetter;III)Lnet/minecraft/world/level/pathfinder/BlockPathTypes;",
            at = @At("RETURN"),
            cancellable = true
    )
    private void mcaactivities$enhanceCellBlockPathType(BlockGetter getter, int x, int y, int z,
                                                        CallbackInfoReturnable<BlockPathTypes> cir) {
        if (this.mob == null || !VillagerOverhaulManager.isEnhancedVillager(this.mob)) {
            return;
        }
        if (!ActivitiesConfig.COMMON.enableVillagerAiOverhaul.get()
                || !ActivitiesConfig.COMMON.enableEnhancedPathfinding.get()) {
            return;
        }

        this.mcaactivities$cellCursor.set(x, y, z);
        BlockState state = getter.getBlockState(this.mcaactivities$cellCursor);
        if (state.isAir()) return;

        // 1. Strict avoidance of damaging/trapping hazards at both feet and head height
        if (NavigationTags.isNavigationHazard(state)) {
            cir.setReturnValue(BlockPathTypes.DAMAGE_OTHER);
            return;
        }

        // 2. Never path through iron bars / iron doors / iron trapdoors / confinement barriers
        if (NavigationTags.isConfinementBarrier(state)) {
            cir.setReturnValue(BlockPathTypes.BLOCKED);
            return;
        }

        // 3. Trapdoors:
        //    - Vertical trapdoors (OPEN=true) stand upright and block horizontal movement (walls, gates, shutters);
        //      vanilla TrapDoorBlock.isPathfindable(LAND) erroneously returns true, causing villagers to pile into them.
        //    - Top-half horizontal trapdoors (OPEN=false, HALF=TOP) occupy [0.8125..1.0], blocking standing inside
        //      this cell and blocking headroom at y+1, while air at y+1 above them remains WALKABLE via vanilla below-check.
        //    - Bottom-half horizontal trapdoors (OPEN=false, HALF=BOTTOM) remain vanilla TRAPDOOR (walkable floor/bridge).
        if (state.getBlock() instanceof TrapDoorBlock) {
            if (NavigationTags.isVerticalTrapdoor(state) || NavigationTags.isTopHorizontalTrapdoor(state)) {
                cir.setReturnValue(BlockPathTypes.BLOCKED);
            }
            return;
        }

        // 4. Hand-openable wooden doors, fence gates, and modded doors (strictly respecting locks & Townstead privacy)
        if (NavigationTags.isOpenableEntrance(state)) {
            VillagerOverhaulManager mgr = VillagerOverhaulManager.active();
            CompatHub hub = mgr != null ? mgr.compatHub() : null;
            if (this.mob.level() instanceof ServerLevel sl) {
                BlockPos checkPos = this.mcaactivities$cellCursor;
                if (state.hasProperty(DoorBlock.HALF) && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER) {
                    checkPos = this.mcaactivities$cellCursor.below();
                }
                if (LockAndAccessGuard.isBlockLocked(sl, checkPos, hub)
                        || !TownsteadDeepBridge.mayAccess(sl, this.mob, checkPos)) {
                    cir.setReturnValue(BlockPathTypes.BLOCKED);
                    return;
                }
            }
            boolean isOpen = state.hasProperty(BlockStateProperties.OPEN)
                    && state.getValue(BlockStateProperties.OPEN);
            // Returning DOOR_WOOD_CLOSED here lets vanilla evaluateBlockPathType() cleanly upgrade it to WALKABLE_DOOR.
            cir.setReturnValue(isOpen ? BlockPathTypes.DOOR_OPEN : BlockPathTypes.DOOR_WOOD_CLOSED);
        }
    }

    @Inject(method = "findAcceptedNode", at = @At("RETURN"), cancellable = true)
    private void mcaactivities$validateNodeGeometryAndRoadPreference(int x, int y, int z, int stepUp,
                                                                     double floorLevel, Direction dir,
                                                                     BlockPathTypes originType,
                                                                     CallbackInfoReturnable<Node> cir) {
        Node node = cir.getReturnValue();
        if (node == null || this.mob == null || this.level == null) return;
        if (!VillagerOverhaulManager.isEnhancedVillager(this.mob)) return;
        if (!ActivitiesConfig.COMMON.enableVillagerAiOverhaul.get()
                || !ActivitiesConfig.COMMON.enableEnhancedPathfinding.get()) {
            return;
        }

        BlockPos.MutableBlockPos cur = this.mcaactivities$nodeCursor;

        // 1. Inspect feet, head, and floor blocks at the exact accepted node (node.x, node.y, node.z)
        cur.set(node.x, node.y, node.z);
        BlockState feetState = this.level.getBlockState(cur);
        if (NavigationTags.isVerticalTrapdoor(feetState) || NavigationTags.isTopHorizontalTrapdoor(feetState)) {
            cir.setReturnValue(null);
            return;
        }

        cur.set(node.x, node.y + 1, node.z);
        BlockState headState = this.level.getBlockState(cur);
        // No adult/child villager fits through a vertical trapdoor or beneath any trapdoor at head height (y+1)
        if (headState.getBlock() instanceof TrapDoorBlock) {
            cir.setReturnValue(null);
            return;
        }

        // Exact vertical clearance check for partial blocks at head height (top slabs, hanging lanterns, sloped stairs)
        double feetFloorTop = 0.0;
        if (!feetState.isAir() && !NavigationTags.isOpenableEntrance(feetState) && !feetState.is(BlockTags.CLIMBABLE)) {
            cur.set(node.x, node.y, node.z);
            VoxelShape feetShape = feetState.getCollisionShape(this.level, cur);
            if (!feetShape.isEmpty()) {
                feetFloorTop = feetShape.max(Direction.Axis.Y);
            }
        }
        double requiredHeight = Math.max(0.85, this.mob.getBbHeight() - 0.05);
        if (!headState.isAir() && !NavigationTags.isOpenableEntrance(headState) && !headState.is(BlockTags.CLIMBABLE)) {
            cur.set(node.x, node.y + 1, node.z);
            VoxelShape headShape = headState.getCollisionShape(this.level, cur);
            if (!headShape.isEmpty()) {
                double availableHeadroom = (1.0 + headShape.min(Direction.Axis.Y)) - feetFloorTop;
                if (availableHeadroom < requiredHeight) {
                    cir.setReturnValue(null);
                    return;
                }
            }
        }
        // Bottom-slab / raised-floor clearance check against ceiling at y+2 (e.g., bottom slab under 2-high lintel)
        if (feetFloorTop >= 0.45 && feetFloorTop <= 0.65 && !(feetState.getBlock() instanceof StairBlock)) {
            cur.set(node.x, node.y + 2, node.z);
            BlockState ceilingState = this.level.getBlockState(cur);
            if (!ceilingState.isAir() && !NavigationTags.isOpenableEntrance(ceilingState)) {
                VoxelShape ceilShape = ceilingState.getCollisionShape(this.level, cur);
                if (!ceilShape.isEmpty()) {
                    double availableHeadroom = (2.0 + ceilShape.min(Direction.Axis.Y)) - feetFloorTop;
                    if (availableHeadroom < requiredHeight) {
                        cir.setReturnValue(null);
                        return;
                    }
                }
            }
        }

        cur.set(node.x, node.y - 1, node.z);
        BlockState floorState = this.level.getBlockState(cur);

        // 2. Reject balancing on thin vertical trapdoor edges or stepping onto fences/walls/closed fence gates
        if (NavigationTags.isVerticalTrapdoor(floorState)) {
            cir.setReturnValue(null);
            return;
        }
        if (originType != BlockPathTypes.FENCE && isFenceOrBarrierTop(floorState)) {
            cir.setReturnValue(null);
            return;
        }

        // 3. Guard against stepping directly onto burning/damaging floors (magma, lit campfires, custom hazards)
        if (NavigationTags.isNavigationHazard(floorState)) {
            node.type = BlockPathTypes.DAMAGE_OTHER;
            node.costMalus = Math.max(node.costMalus, 16.0f);
            return;
        }

        // 4. Admissible A* road/bridge/stair preference: idempotent slight off-road penalty so roads & bridges are preferred
        //    (must NOT use += because WalkNodeEvaluator reuses cached Node instances across neighbor checks!)
        if (ActivitiesConfig.COMMON.preferRoadsAndBridges.get()
                && node.type == BlockPathTypes.WALKABLE
                && node.costMalus >= 0.0f
                && node.costMalus < 0.25f
                && !NavigationTags.isPreferredPathSurface(floorState)) {
            node.costMalus = 0.25f;
        }
    }

    @Unique
    private static boolean isFenceOrBarrierTop(BlockState floorState) {
        if (floorState.is(BlockTags.FENCES) || floorState.is(BlockTags.WALLS)) {
            return true;
        }
        return floorState.getBlock() instanceof FenceGateBlock
                && floorState.hasProperty(FenceGateBlock.OPEN)
                && !floorState.getValue(FenceGateBlock.OPEN);
    }
}
