package dev.otectus.mcaactivities.ai.overhaul;

import dev.otectus.mcaactivities.ai.ActivityNpcController;
import dev.otectus.mcaactivities.compat.CompatHub;
import dev.otectus.mcaactivities.compat.townstead.TownsteadDeepBridge;
import dev.otectus.mcaactivities.core.autonomy.HoleEnclosureTracker;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;

import java.lang.reflect.Method;

/**
 * Unified server-authoritative guard for locked doors/containers, private room access,
 * and intentional confinement detection across Vanilla, LocksReforged, MCA: Crime, and Townstead.
 */
public final class LockAndAccessGuard {
    private static volatile boolean locksResolved;
    private static volatile Method locksUtilLockedMethod;

    private LockAndAccessGuard() {}

    public static boolean isBlockLocked(BlockGetter levelOrRegion, BlockPos pos, CompatHub compatHub) {
        if (pos == null) return false;
        if (levelOrRegion instanceof ServerLevel sl) {
            if (!sl.isLoaded(pos)) return false;
            if (compatHub != null && compatHub.isBlockLockedByCrime(sl, pos)) {
                return true;
            }
            return isLockedByLocksReforged(sl, pos);
        } else if (levelOrRegion instanceof Level lvl) {
            if (!lvl.isLoaded(pos)) return false;
            return isLockedByLocksReforged(lvl, pos);
        }
        return false;
    }

    public static boolean mayPassEntrance(ServerLevel level, Mob mob, BlockPos pos, CompatHub compatHub) {
        if (level == null || pos == null || !level.isLoaded(pos)) return false;
        BlockState state = level.getBlockState(pos);
        if (NavigationTags.isConfinementBarrier(state)) return false;
        if (isBlockLocked(level, pos, compatHub)) return false;
        return mob == null || TownsteadDeepBridge.mayAccess(level, mob, pos);
    }

    public static boolean mayAccessStorage(ServerLevel level, Mob mob, BlockPos pos, boolean extract, CompatHub compatHub) {
        if (level == null || pos == null || !level.isLoaded(pos)) return false;
        BlockState state = level.getBlockState(pos);
        if (NavigationTags.isDisallowedStorage(state) || TownsteadDeepBridge.isStorageDenied(state)) return false;
        if (isBlockLocked(level, pos, compatHub)) return false;
        if (compatHub != null && compatHub.blocksAutomatedTransferByCrime(level, pos, extract)) {
            return false;
        }
        return mob == null || TownsteadDeepBridge.mayAccess(level, mob, pos);
    }

    public static boolean maySleepAt(ServerLevel level, Mob mob, BlockPos pos, CompatHub compatHub) {
        if (level == null || pos == null || !level.isLoaded(pos)) return false;
        if (isBlockLocked(level, pos, compatHub)) return false;
        return mob == null || TownsteadDeepBridge.maySleep(level, mob, pos);
    }

    public static HoleEnclosureTracker.ConfinementSignals detectConfinement(ServerLevel level,
                                                                            Mob mob,
                                                                            boolean stayActive,
                                                                            CompatHub compatHub) {
        if (level == null || mob == null) {
            return HoleEnclosureTracker.ConfinementSignals.none();
        }
        boolean detained = (compatHub != null && compatHub.isRestrainedOrDetained(level, mob.getUUID()))
                || mob.getPersistentData().getBoolean(ActivityNpcController.CRIME_DETAINED_KEY)
                || mob.getTags().contains(ActivityNpcController.CRIME_DETAINED_KEY);

        BlockPos origin = mob.blockPosition();
        int barrierCount = 0;
        int lockedCount = 0;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dy = 0; dy <= 2; dy++) {
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    if (dx == 0 && dz == 0 && dy == 0) continue;
                    if (Math.abs(dx) + Math.abs(dz) > 4) continue;
                    cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    if (!level.isLoaded(cursor)) continue;
                    BlockState st = level.getBlockState(cursor);
                    if (NavigationTags.isConfinementBarrier(st)) {
                        barrierCount++;
                    } else if (NavigationTags.isOpenableEntrance(st) && isBlockLocked(level, cursor, compatHub)) {
                        lockedCount++;
                    }
                }
            }
        }
        boolean ironOrLockedEnclosure = barrierCount >= 2 || lockedCount >= 1;
        boolean prisonOrCell = barrierCount >= 4 || (barrierCount >= 2 && lockedCount >= 1);

        boolean restrictedPrivate = TownsteadDeepBridge.isPrivate(level, origin)
                && !TownsteadDeepBridge.mayAccess(level, mob, origin);

        return new HoleEnclosureTracker.ConfinementSignals(
                detained,
                stayActive,
                prisonOrCell,
                ironOrLockedEnclosure,
                restrictedPrivate
        );
    }

    /**
     * Purely reflective LocksReforged lock check using {@code LocksUtil.locked(Level, BlockPos)}
     * (handles cuboids, bound doors, and Create vaults without loading chunks or static bytecode links).
     */
    public static boolean isLockedByLocksReforged(Level level, BlockPos pos) {
        if (level == null || pos == null) return false;
        resolveLocksReforged();
        Method lockedMethod = locksUtilLockedMethod;
        if (lockedMethod == null) return false;
        try {
            Object res = lockedMethod.invoke(null, level, pos);
            return res instanceof Boolean b && b;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void resolveLocksReforged() {
        if (locksResolved) return;
        synchronized (LockAndAccessGuard.class) {
            if (locksResolved) return;
            locksResolved = true;
            ModList mods = ModList.get();
            if (mods == null || !mods.isLoaded("locks")) {
                return;
            }
            try {
                ClassLoader cl = LockAndAccessGuard.class.getClassLoader();
                Class<?> locksUtil = Class.forName("melonslise.locks.common.util.LocksUtil", false, cl);
                locksUtilLockedMethod = locksUtil.getMethod("locked", Level.class, BlockPos.class);
            } catch (Throwable ignored) {
                locksUtilLockedMethod = null;
            }
        }
    }
}
