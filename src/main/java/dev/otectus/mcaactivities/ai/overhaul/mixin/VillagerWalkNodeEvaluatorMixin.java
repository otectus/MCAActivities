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
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Narrow vanilla {@link WalkNodeEvaluator} enhancement for NeoForge 1.21.1 strictly scoped to
 * MCA villagers and opt-in GameTest villagers via {@link VillagerOverhaulManager#isEnhancedVillager}.
 */
@Mixin(WalkNodeEvaluator.class)
public abstract class VillagerWalkNodeEvaluatorMixin extends NodeEvaluator {
    @Unique
    private final BlockPos.MutableBlockPos mcaactivities$cellCursor = new BlockPos.MutableBlockPos();
    @Unique
    private final BlockPos.MutableBlockPos mcaactivities$nodeCursor = new BlockPos.MutableBlockPos();

    @Inject(method = "getPathType", at = @At("RETURN"), cancellable = true)
    private void mcaactivities$enhancePathType(PathfindingContext context, int x, int y, int z,
                                               CallbackInfoReturnable<PathType> cir) {
        if (this.mob == null || !VillagerOverhaulManager.isEnhancedVillager(this.mob)) return;
        if (!ActivitiesConfig.COMMON.enableVillagerAiOverhaul.get()
                || !ActivitiesConfig.COMMON.enableEnhancedPathfinding.get()) {
            return;
        }
        this.mcaactivities$cellCursor.set(x, y, z);
        BlockState state = context.getBlockState(this.mcaactivities$cellCursor);
        if (state.isAir()) return;

        if (NavigationTags.isNavigationHazard(state)) {
            cir.setReturnValue(PathType.DAMAGE_OTHER);
            return;
        }
        if (NavigationTags.isConfinementBarrier(state)) {
            cir.setReturnValue(PathType.BLOCKED);
            return;
        }
        if (state.getBlock() instanceof TrapDoorBlock) {
            if (NavigationTags.isVerticalTrapdoor(state) || NavigationTags.isTopHorizontalTrapdoor(state)) {
                cir.setReturnValue(PathType.BLOCKED);
            }
            return;
        }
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
                    cir.setReturnValue(PathType.BLOCKED);
                    return;
                }
            }
            boolean isOpen = state.hasProperty(BlockStateProperties.OPEN)
                    && state.getValue(BlockStateProperties.OPEN);
            cir.setReturnValue(isOpen ? PathType.DOOR_OPEN : PathType.DOOR_WOOD_CLOSED);
        }
    }

    @Inject(method = "findAcceptedNode", at = @At("RETURN"), cancellable = true)
    private void mcaactivities$validateNodeGeometryAndRoadPreference(int x, int y, int z, int stepUp,
                                                                     double floorLevel, Direction dir,
                                                                     PathType originType,
                                                                     CallbackInfoReturnable<Node> cir) {
        Node node = cir.getReturnValue();
        if (node == null || this.mob == null || this.currentContext == null) return;
        if (!VillagerOverhaulManager.isEnhancedVillager(this.mob)) return;
        if (!ActivitiesConfig.COMMON.enableVillagerAiOverhaul.get()
                || !ActivitiesConfig.COMMON.enableEnhancedPathfinding.get()) {
            return;
        }

        BlockPos.MutableBlockPos cur = this.mcaactivities$nodeCursor;
        var collisionLevel = this.currentContext.level();

        cur.set(node.x, node.y, node.z);
        BlockState feetState = this.currentContext.getBlockState(cur);
        if (NavigationTags.isVerticalTrapdoor(feetState) || NavigationTags.isTopHorizontalTrapdoor(feetState)) {
            cir.setReturnValue(null);
            return;
        }

        cur.set(node.x, node.y + 1, node.z);
        BlockState headState = this.currentContext.getBlockState(cur);
        if (headState.getBlock() instanceof TrapDoorBlock) {
            cir.setReturnValue(null);
            return;
        }

        double feetFloorTop = 0.0;
        if (!feetState.isAir() && !NavigationTags.isOpenableEntrance(feetState) && !feetState.is(BlockTags.CLIMBABLE)) {
            cur.set(node.x, node.y, node.z);
            VoxelShape feetShape = feetState.getCollisionShape(collisionLevel, cur);
            if (!feetShape.isEmpty()) {
                feetFloorTop = feetShape.max(Direction.Axis.Y);
            }
        }
        double requiredHeight = Math.max(0.85, this.mob.getBbHeight() - 0.05);
        if (!headState.isAir() && !NavigationTags.isOpenableEntrance(headState) && !headState.is(BlockTags.CLIMBABLE)) {
            cur.set(node.x, node.y + 1, node.z);
            VoxelShape headShape = headState.getCollisionShape(collisionLevel, cur);
            if (!headShape.isEmpty()) {
                double availableHeadroom = (1.0 + headShape.min(Direction.Axis.Y)) - feetFloorTop;
                if (availableHeadroom < requiredHeight) {
                    cir.setReturnValue(null);
                    return;
                }
            }
        }
        if (feetFloorTop >= 0.45 && feetFloorTop <= 0.65 && !(feetState.getBlock() instanceof StairBlock)) {
            cur.set(node.x, node.y + 2, node.z);
            BlockState ceilingState = this.currentContext.getBlockState(cur);
            if (!ceilingState.isAir() && !NavigationTags.isOpenableEntrance(ceilingState)) {
                VoxelShape ceilShape = ceilingState.getCollisionShape(collisionLevel, cur);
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
        BlockState floorState = this.currentContext.getBlockState(cur);

        if (NavigationTags.isVerticalTrapdoor(floorState)) {
            cir.setReturnValue(null);
            return;
        }
        if (originType != PathType.FENCE && isFenceOrBarrierTop(floorState)) {
            cir.setReturnValue(null);
            return;
        }
        if (NavigationTags.isNavigationHazard(floorState)) {
            node.type = PathType.DAMAGE_OTHER;
            node.costMalus = Math.max(node.costMalus, 16.0f);
            return;
        }
        if (ActivitiesConfig.COMMON.preferRoadsAndBridges.get()
                && node.type == PathType.WALKABLE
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
