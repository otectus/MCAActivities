package dev.otectus.mcaactivities.ai.overhaul;

import dev.otectus.mcaactivities.compat.CompatHub;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reliable entrance handler for unlocked wooden doors, fence gates, and modded hand-openable doors.
 *
 * <p>Guarantees:
 * <ol>
 *   <li>Only opens entrances actually lying on the villager's active path (or directly obstructing a
 *       colliding move toward a goal), never toggling random roadside doors or any {@link TrapDoorBlock}.</li>
 *   <li>Strictly refuses iron doors, confinement barriers, locked doors ({@code LocksReforged} /
 *       {@code MCA: Crime}), and Townstead private rooms.</li>
 *   <li>Only closes entrances that THIS handler actually opened, and only once ALL nearby villagers
 *       (any MCA gender / vanilla villager), players, and active neighbor paths have cleared the doorway.</li>
 * </ol>
 */
public final class VillagerDoorHandler {
    private static final long MAX_TRACKED_DOOR_TICKS = 160L;

    private final Map<UUID, Map<BlockPos, Long>> openedDoorsByMob = new ConcurrentHashMap<>();

    public void tickDoors(ServerLevel level, Mob mob, CompatHub compatHub) {
        if (level == null || mob == null || !mob.isAlive()) return;
        long now = level.getGameTime();

        // 1. Open unlocked accessible doors/gates strictly along the active path
        Path path = mob.getNavigation().getPath();
        if (path != null && !path.isDone()) {
            int nextIdx = path.getNextNodeIndex();
            int endIdx = Math.min(path.getNodeCount() - 1, nextIdx + 2);
            for (int i = Math.max(0, nextIdx - 1); i <= endIdx; i++) {
                Node node = path.getNode(i);
                BlockPos nodePos = node.asBlockPos();
                tryOpenIfEntrance(level, mob, nodePos, now, compatHub);
            }
            // Only probe directly ahead if actively colliding with a closed door/gate on the way to the next node
            if (mob.horizontalCollision && nextIdx < path.getNodeCount()) {
                BlockPos ahead = mob.blockPosition().relative(mob.getDirection());
                tryOpenIfEntrance(level, mob, ahead, now, compatHub);
                tryOpenIfEntrance(level, mob, mob.blockPosition(), now, compatHub);
            }
        }

        // 2. Safely close previously opened doors once this villager AND all other nearby travelers are clear
        Map<BlockPos, Long> tracked = openedDoorsByMob.get(mob.getUUID());
        if (tracked == null || tracked.isEmpty()) return;

        Iterator<Map.Entry<BlockPos, Long>> it = tracked.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Long> entry = it.next();
            BlockPos doorPos = entry.getKey();
            long openedAt = entry.getValue();

            if (!level.isLoaded(doorPos)) {
                it.remove();
                continue;
            }
            if (now - openedAt < 14L) {
                continue; // Give villager a brief moment to step cleanly through
            }

            double distSq = mob.position().distanceToSqr(
                    doorPos.getX() + 0.5, doorPos.getY() + 0.5, doorPos.getZ() + 0.5);
            boolean timedOut = (now - openedAt) >= MAX_TRACKED_DOOR_TICKS;
            if (distSq < 2.25 && !timedOut) {
                continue; // Still inside or immediately adjacent to doorway
            }

            if (isAnyOtherTravelerNearOrUsingDoor(level, mob, doorPos)) {
                if (timedOut) {
                    it.remove(); // Stop tracking; let the last traveler close it
                }
                continue;
            }

            closeEntranceSafely(level, mob, doorPos);
            it.remove();
        }
        if (tracked.isEmpty()) {
            openedDoorsByMob.remove(mob.getUUID());
        }
    }

    public void releaseMob(UUID mobId) {
        if (mobId != null) {
            openedDoorsByMob.remove(mobId);
        }
    }

    public void clear() {
        openedDoorsByMob.clear();
    }

    public boolean tryOpenIfEntrance(ServerLevel level, Mob mob, BlockPos pos, long now, CompatHub compatHub) {
        if (level == null || pos == null || !level.isLoaded(pos)) return false;
        BlockState state = level.getBlockState(pos);
        if (!NavigationTags.isOpenableEntrance(state)) return false;

        // Normalize double-height doors to lower half
        BlockPos canonical = normalizeDoorPos(level, pos, state);
        state = level.getBlockState(canonical);
        if (!NavigationTags.isOpenableEntrance(state)) return false;

        // Must be close enough to reach physically
        if (mob.position().distanceToSqr(canonical.getX() + 0.5, canonical.getY() + 0.5, canonical.getZ() + 0.5) > 9.0) {
            return false;
        }

        // Strict lock & permission check
        if (!LockAndAccessGuard.mayPassEntrance(level, mob, canonical, compatHub)) {
            return false;
        }

        if (isOpen(state)) {
            return true;
        }

        if (setEntranceOpen(level, mob, canonical, state, true)) {
            openedDoorsByMob.computeIfAbsent(mob.getUUID(), k -> new LinkedHashMap<>())
                    .put(canonical.immutable(), now);
            return true;
        }
        return false;
    }

    private void closeEntranceSafely(ServerLevel level, Mob mob, BlockPos pos) {
        if (!level.isLoaded(pos)) return;
        BlockState state = level.getBlockState(pos);
        if (!NavigationTags.isOpenableEntrance(state) || !isOpen(state)) return;
        setEntranceOpen(level, mob, pos, state, false);
    }

    private static BlockPos normalizeDoorPos(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.hasProperty(DoorBlock.HALF) && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER) {
            BlockPos below = pos.below();
            if (level.isLoaded(below) && level.getBlockState(below).getBlock() == state.getBlock()) {
                return below;
            }
        }
        return pos;
    }

    private static boolean isOpen(BlockState state) {
        if (state.getBlock() instanceof DoorBlock) {
            return state.getValue(DoorBlock.OPEN);
        }
        if (state.getBlock() instanceof FenceGateBlock) {
            return state.getValue(FenceGateBlock.OPEN);
        }
        return state.hasProperty(BlockStateProperties.OPEN) && state.getValue(BlockStateProperties.OPEN);
    }

    private static boolean setEntranceOpen(ServerLevel level, Mob mob, BlockPos pos, BlockState state, boolean open) {
        if (state.getBlock() instanceof TrapDoorBlock) {
            return false; // Never toggle trapdoors
        }
        if (state.getBlock() instanceof DoorBlock door) {
            door.setOpen(mob, level, state, pos, open);
            return true;
        }
        if (state.getBlock() instanceof FenceGateBlock) {
            level.setBlock(pos, state.setValue(FenceGateBlock.OPEN, open), 10);
            level.playSound(null, pos, open ? SoundEvents.FENCE_GATE_OPEN : SoundEvents.FENCE_GATE_CLOSE,
                    SoundSource.BLOCKS, 0.7f, 1.0f);
            level.gameEvent(mob, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);
            return true;
        }
        if (state.hasProperty(BlockStateProperties.OPEN)) {
            level.setBlock(pos, state.setValue(BlockStateProperties.OPEN, open), 10);
            level.gameEvent(mob, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);
            return true;
        }
        return false;
    }

    /**
     * Checks ALL nearby living villagers (any MCA gender / vanilla villager) and players, plus
     * approaching villagers whose next 3 path nodes cross {@code doorPos}, so doors never slam in
     * front of approaching peers.
     */
    private static boolean isAnyOtherTravelerNearOrUsingDoor(ServerLevel level, Mob self, BlockPos doorPos) {
        AABB box = new AABB(doorPos).inflate(3.0, 1.5, 3.0);
        List<LivingEntity> nearby = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != self && e.isAlive()
                        && (e instanceof Player || e instanceof AbstractVillager || McaCompat.isMcaVillager(e)));
        for (LivingEntity other : nearby) {
            double dSq = other.position().distanceToSqr(
                    doorPos.getX() + 0.5, doorPos.getY() + 0.5, doorPos.getZ() + 0.5);
            if (dSq <= 2.4 * 2.4) {
                return true;
            }
            if (other instanceof Mob otherMob) {
                Path otherPath = otherMob.getNavigation().getPath();
                if (otherPath != null && !otherPath.isDone()) {
                    int start = Math.max(0, otherPath.getNextNodeIndex() - 1);
                    int end = Math.min(otherPath.getNodeCount() - 1, otherPath.getNextNodeIndex() + 3);
                    for (int i = start; i <= end; i++) {
                        BlockPos np = otherPath.getNode(i).asBlockPos();
                        if (np.equals(doorPos) || np.below().equals(doorPos)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }
}
