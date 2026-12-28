package dev.otectus.mcaactivities.ai.overhaul;

import dev.otectus.mcaactivities.compat.CompatHub;
import dev.otectus.mcaactivities.compat.townstead.TownsteadDeepBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Optional;

/**
 * Validates every repositioning, shoreline landing, hole escape, and follow catch-up destination.
 *
 * <p>Guarantees that recovery NEVER:
 * <ul>
 *   <li>force-loads unloaded chunks,</li>
 *   <li>places villagers into fire, lava, cacti, berry bushes, water, suffocation, trapdoor walls, or cliffs,</li>
 *   <li>crosses locked doors, iron bars, iron doors, fences, walls, vertical trapdoors, prison cells, or restricted private rooms.</li>
 * </ul>
 */
public final class SafePositionValidator {
    private SafePositionValidator() {}

    public static boolean hasSolidRoofOverhead(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos)) return false;
        if (!level.canSeeSky(pos.above())) return true;
        int maxY = Math.min(level.getMaxBuildHeight() - 1, pos.getY() + 12);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = pos.getY() + 2; y <= maxY; y++) {
            cursor.set(pos.getX(), y, pos.getZ());
            BlockState st = level.getBlockState(cursor);
            if (!st.isAir() && !st.getCollisionShape(level, cursor).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks whether {@code pos} is a dry, solid, collision-free, hazard-free standing tile for {@code mob}.
     */
    public static boolean isSafeStandingPos(ServerLevel level, Mob mob, BlockPos pos, CompatHub compatHub) {
        if (level == null || pos == null || !level.isLoaded(pos)) return false;
        BlockPos below = pos.below();
        BlockPos above = pos.above();
        if (!level.isLoaded(below) || !level.isLoaded(above)) return false;

        BlockState floor = level.getBlockState(below);
        BlockState feet = level.getBlockState(pos);
        BlockState head = level.getBlockState(above);

        if (floor.isAir() || !floor.getFluidState().isEmpty() || NavigationTags.isNavigationHazard(floor)) {
            return false;
        }
        if (NavigationTags.isVerticalTrapdoor(floor) || floor.is(BlockTags.FENCES) || floor.is(BlockTags.WALLS)) {
            return false;
        }
        if (floor.getCollisionShape(level, below).isEmpty()) {
            return false;
        }
        if (!feet.getFluidState().isEmpty() || !head.getFluidState().isEmpty()) {
            return false;
        }
        if (NavigationTags.isNavigationHazard(feet) || NavigationTags.isNavigationHazard(head)) {
            return false;
        }
        if (feet.getBlock() instanceof TrapDoorBlock && (NavigationTags.isVerticalTrapdoor(feet) || NavigationTags.isTopHorizontalTrapdoor(feet))) {
            return false;
        }
        if (head.getBlock() instanceof TrapDoorBlock) {
            return false;
        }
        if (!feet.getCollisionShape(level, pos).isEmpty() || !head.getCollisionShape(level, above).isEmpty()) {
            return false;
        }
        // Check immediate neighbors at feet for burning/lava hazard
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                BlockPos adj = pos.offset(dx, 0, dz);
                if (level.isLoaded(adj)) {
                    BlockState adjState = level.getBlockState(adj);
                    if (adjState.getFluidState().is(net.minecraft.world.level.material.Fluids.LAVA)
                            || adjState.is(net.minecraft.tags.BlockTags.FIRE)) {
                        return false;
                    }
                }
            }
        }
        if (mob != null) {
            if (TownsteadDeepBridge.isPrivate(level, pos) && !TownsteadDeepBridge.mayAccess(level, mob, pos)) {
                return false;
            }
            AABB box = mob.getDimensions(mob.getPose()).makeBoundingBox(
                    pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            if (!level.noCollision(mob, box)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Checks that moving linearly from {@code from} to {@code to} does not phase through a
     * confinement barrier, a locked door, a fence/wall, a vertical trapdoor, a head-height barrier,
     * or any solid block taller than normal step height (0.6 blocks) unless it is an unlocked openable door/gate.
     */
    public static boolean hasClearLineOfTravel(ServerLevel level, BlockPos from, BlockPos to, CompatHub compatHub) {
        if (level == null || from == null || to == null) return false;
        Vec3 start = Vec3.atBottomCenterOf(from).add(0.0, 0.5, 0.0);
        Vec3 end = Vec3.atBottomCenterOf(to).add(0.0, 0.5, 0.0);
        int steps = Math.max(2, (int) Math.ceil(start.distanceTo(end) * 3.0));
        BlockPos prev = from;
        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps;
            BlockPos sample = BlockPos.containing(
                    start.x + (end.x - start.x) * t,
                    start.y + (end.y - start.y) * t,
                    start.z + (end.z - start.z) * t);
            if (sample.equals(prev)) continue;
            prev = sample;
            if (!level.isLoaded(sample) || !level.isLoaded(sample.above())) return false;
            BlockState feet = level.getBlockState(sample);
            BlockState head = level.getBlockState(sample.above());

            if (NavigationTags.isConfinementBarrier(feet) || NavigationTags.isConfinementBarrier(head)) {
                return false;
            }
            if (LockAndAccessGuard.isBlockLocked(level, sample, compatHub)
                    || LockAndAccessGuard.isBlockLocked(level, sample.above(), compatHub)) {
                return false;
            }
            if (NavigationTags.isVerticalTrapdoor(feet) || head.getBlock() instanceof TrapDoorBlock) {
                return false;
            }
            if (feet.is(BlockTags.FENCES) || feet.is(BlockTags.WALLS)
                    || head.is(BlockTags.FENCES) || head.is(BlockTags.WALLS)) {
                return false;
            }
            boolean openableFeet = NavigationTags.isOpenableEntrance(feet);
            boolean openableHead = NavigationTags.isOpenableEntrance(head);
            if (!openableHead && !head.getCollisionShape(level, sample.above()).isEmpty()) {
                return false;
            }
            if (!openableFeet) {
                VoxelShape feetShape = feet.getCollisionShape(level, sample);
                if (!feetShape.isEmpty() && feetShape.max(Direction.Axis.Y) > 0.6) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Checks that a villager at {@code from} can physically reach an interactable block at {@code target}
     * (chest, cauldron, furnace, bed) without reaching through a solid wall, vertical trapdoor, fence,
     * locked door, or sealed diagonal corner.
     */
    public static boolean hasUnobstructedReach(ServerLevel level, BlockPos from, BlockPos target, CompatHub compatHub) {
        if (level == null || from == null || target == null) return false;
        if (from.equals(target)) return true;
        int dx = target.getX() - from.getX();
        int dy = target.getY() - from.getY();
        int dz = target.getZ() - from.getZ();
        // Sealed diagonal corner guard (e.g., chest caged by vertical trapdoors on orthogonal faces)
        if (Math.abs(dx) == 1 && Math.abs(dz) == 1 && Math.abs(dy) <= 1) {
            BlockPos sideX = from.offset(dx, 0, 0);
            BlockPos sideZ = from.offset(0, 0, dz);
            if (isReachBlockingBlock(level, sideX, compatHub) && isReachBlockingBlock(level, sideZ, compatHub)) {
                return false;
            }
        }
        if (from.distSqr(target) <= 2.25) return true;
        Vec3 start = Vec3.atBottomCenterOf(from).add(0.0, 1.0, 0.0);
        Vec3 end = Vec3.atCenterOf(target);
        int steps = Math.max(2, (int) Math.ceil(start.distanceTo(end) * 3.0));
        BlockPos prev = from;
        for (int i = 1; i < steps; i++) {
            double t = (double) i / steps;
            BlockPos sample = BlockPos.containing(
                    start.x + (end.x - start.x) * t,
                    start.y + (end.y - start.y) * t,
                    start.z + (end.z - start.z) * t);
            if (sample.equals(prev) || sample.equals(target) || sample.equals(from)) continue;
            prev = sample;
            if (isReachBlockingBlock(level, sample, compatHub)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isReachBlockingBlock(ServerLevel level, BlockPos pos, CompatHub compatHub) {
        if (!level.isLoaded(pos)) return true;
        BlockState st = level.getBlockState(pos);
        if (NavigationTags.isConfinementBarrier(st)
                || LockAndAccessGuard.isBlockLocked(level, pos, compatHub)
                || NavigationTags.isVerticalTrapdoor(st)) {
            return true;
        }
        if (!NavigationTags.isOpenableEntrance(st)) {
            VoxelShape shape = st.getCollisionShape(level, pos);
            return !shape.isEmpty() && shape.max(Direction.Axis.Y) > 0.65;
        }
        return false;
    }

    /**
     * Finds the nearest safe standing position within {@code maxRadius} blocks horizontally and {@code verticalRange}
     * vertically, optionally preferring spots closer to {@code biasTowards}.
     */
    public static Optional<BlockPos> findNearestSafePos(ServerLevel level,
                                                        Mob mob,
                                                        BlockPos center,
                                                        int maxRadius,
                                                        int verticalRange,
                                                        BlockPos biasTowards,
                                                        boolean requireClearLine,
                                                        CompatHub compatHub) {
        if (level == null || center == null) return Optional.empty();
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        BlockPos origin = mob != null ? mob.blockPosition() : center;

        for (int r = 1; r <= maxRadius; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.abs(dx) != r && Math.abs(dz) != r) continue;
                    for (int dy = 0; dy <= verticalRange; dy++) {
                        int[] yOffsets = dy == 0 ? new int[]{0} : new int[]{dy, -dy};
                        for (int yo : yOffsets) {
                            BlockPos cand = center.offset(dx, yo, dz);
                            if (cand.equals(origin)) continue;
                            if (!isSafeStandingPos(level, mob, cand, compatHub)) continue;
                            if (requireClearLine && !hasClearLineOfTravel(level, origin, cand, compatHub)) continue;
                            double score = cand.distSqr(center);
                            if (biasTowards != null) {
                                score = cand.distSqr(biasTowards) + cand.distSqr(origin) * 0.25;
                            }
                            if (score < bestScore) {
                                bestScore = score;
                                best = cand.immutable();
                            }
                        }
                    }
                }
            }
            if (best != null && biasTowards == null) {
                return Optional.of(best);
            }
        }
        return Optional.ofNullable(best);
    }

    /**
     * Finds a short (1-2 block) safe forward step along the intended route toward {@code waypoint}.
     */
    public static Optional<BlockPos> findSafeStepAlongRoute(ServerLevel level,
                                                            Mob mob,
                                                            BlockPos waypoint,
                                                            CompatHub compatHub) {
        if (level == null || mob == null || waypoint == null) return Optional.empty();
        BlockPos origin = mob.blockPosition();
        double currentDistSq = origin.distSqr(waypoint);
        Optional<BlockPos> cand = findNearestSafePos(level, mob, origin, 2, 1, waypoint, true, compatHub);
        if (cand.isPresent() && cand.get().distSqr(waypoint) < currentDistSq + 0.5) {
            return cand;
        }
        return Optional.empty();
    }
}
