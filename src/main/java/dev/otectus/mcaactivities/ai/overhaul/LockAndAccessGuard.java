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
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Map;

/**
 * Unified server-authoritative guard for locked doors/containers, private room access,
 * and intentional confinement detection across Vanilla, LocksReforged, MCA: Crime, and Townstead.
 *
 * <p>Uses pure reflection for LocksReforged and delegates to CompatHub/TownsteadDeepBridge so
 * standalone execution has zero optional bytecode linkage.
 */
public final class LockAndAccessGuard {

    // Purely reflective LocksReforged binding (zero compile-time dependency)
    private static volatile boolean locksResolved;
    private static volatile Method locksUtilLockedMethod;
    private static volatile Capability<?> locksHandlerCapability;
    private static volatile Method getInChunkMethod;
    private static volatile Field lockableBbField;
    private static volatile Field lockableLockField;
    private static volatile Method lockIsLockedMethod;
    private static volatile Method cuboidIntersectsPosMethod;
    private static volatile Field cuboidX1Field, cuboidY1Field, cuboidZ1Field, cuboidX2Field, cuboidY2Field, cuboidZ2Field;

    private LockAndAccessGuard() {}

    /**
     * Checks whether a door, gate, trapdoor, or container at {@code pos} is locked by
     * LocksReforged or MCA: Crime. Safe to call during pathfinding (never loads chunks).
     */
    public static boolean isBlockLocked(BlockGetter levelOrRegion, BlockPos pos, CompatHub compatHub) {
        if (pos == null) return false;
        if (levelOrRegion instanceof ServerLevel sl) {
            if (!sl.isLoaded(pos)) return false;
            if (compatHub != null && compatHub.isBlockLockedByCrime(sl, pos)) {
                return true;
            }
            if (isLockedByLocksReforged(sl, pos)) {
                return true;
            }
        } else if (levelOrRegion instanceof Level lvl) {
            if (!lvl.isLoaded(pos)) return false;
            if (isLockedByLocksReforged(lvl, pos)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if {@code mob} is allowed to open or pass through the entrance at {@code pos}.
     */
    public static boolean mayPassEntrance(ServerLevel level, Mob mob, BlockPos pos, CompatHub compatHub) {
        if (level == null || pos == null || !level.isLoaded(pos)) return false;
        BlockState state = level.getBlockState(pos);
        if (NavigationTags.isConfinementBarrier(state)) return false;
        if (isBlockLocked(level, pos, compatHub)) return false;
        if (mob != null && !TownsteadDeepBridge.mayAccess(level, mob, pos)) {
            return false;
        }
        return true;
    }

    /**
     * Returns true if {@code mob} is allowed to access (withdraw/deposit) container storage at {@code pos}.
     */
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

    /**
     * Returns true if {@code mob} may sleep in the bed at {@code pos}.
     */
    public static boolean maySleepAt(ServerLevel level, Mob mob, BlockPos pos, CompatHub compatHub) {
        if (level == null || pos == null || !level.isLoaded(pos)) return false;
        if (isBlockLocked(level, pos, compatHub)) return false;
        return mob == null || TownsteadDeepBridge.maySleep(level, mob, pos);
    }

    /**
     * Builds full confinement signals so recovery mechanics NEVER free villagers from prisons,
     * jail cells, locked rooms, restricted private rooms, or explicit Stay commands.
     */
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
        boolean prisonOrCell = false;
        boolean ironOrLockedEnclosure = false;

        int barrierCount = 0;
        int lockedCount = 0;
        // Bounded 3-block horizontal / 2-block vertical scan around mob (chunk-loaded only)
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
        if (barrierCount >= 2 || lockedCount >= 1) {
            ironOrLockedEnclosure = true;
        }
        if (barrierCount >= 4 || (barrierCount >= 2 && lockedCount >= 1)) {
            prisonOrCell = true;
        }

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
     * Purely reflective LocksReforged lock check. Prefers {@code LocksUtil.locked(Level, BlockPos)}
     * (handles cuboids, bound doors, and Create vaults without loading chunks) with capability fallback.
     */
    public static boolean isLockedByLocksReforged(Level level, BlockPos pos) {
        if (level == null || pos == null) return false;
        resolveLocksReforged();
        Method lockedMethod = locksUtilLockedMethod;
        if (lockedMethod != null) {
            try {
                Object res = lockedMethod.invoke(null, level, pos);
                return res instanceof Boolean b && b;
            } catch (Throwable ignored) {
            }
        }
        Capability<?> cap = locksHandlerCapability;
        if (cap == null || getInChunkMethod == null || lockableBbField == null
                || lockableLockField == null || lockIsLockedMethod == null) {
            return false;
        }
        try {
            @SuppressWarnings({"unchecked", "rawtypes"})
            LazyOptional<?> opt = level.getCapability((Capability) cap);
            if (!opt.isPresent()) return false;
            Object handler = opt.orElse(null);
            if (handler == null) return false;
            Object inChunk = getInChunkMethod.invoke(handler, pos);
            if (!(inChunk instanceof Map<?, ?> map) || map.isEmpty()) {
                return false;
            }
            Collection<?> values = map.values();
            for (Object lockable : values) {
                if (lockable == null) continue;
                Object lock = lockableLockField.get(lockable);
                if (lock == null) continue;
                Object locked = lockIsLockedMethod.invoke(lock);
                if (!(locked instanceof Boolean b) || !b) continue;
                Object bb = lockableBbField.get(lockable);
                if (bb != null && cuboidContains(bb, pos)) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static boolean cuboidContains(Object bb, BlockPos pos) throws Throwable {
        if (cuboidIntersectsPosMethod != null) {
            Object res = cuboidIntersectsPosMethod.invoke(bb, pos);
            return res instanceof Boolean b && b;
        }
        if (cuboidX1Field != null) {
            int x1 = cuboidX1Field.getInt(bb);
            int y1 = cuboidY1Field.getInt(bb);
            int z1 = cuboidZ1Field.getInt(bb);
            int x2 = cuboidX2Field.getInt(bb);
            int y2 = cuboidY2Field.getInt(bb);
            int z2 = cuboidZ2Field.getInt(bb);
            int px = pos.getX();
            int py = pos.getY();
            int pz = pos.getZ();
            return px >= Math.min(x1, x2) && px < Math.max(x1, x2)
                    && py >= Math.min(y1, y2) && py < Math.max(y1, y2)
                    && pz >= Math.min(z1, z2) && pz < Math.max(z1, z2);
        }
        return false;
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
                try {
                    Class<?> locksUtil = Class.forName("melonslise.locks.common.util.LocksUtil", false, cl);
                    locksUtilLockedMethod = locksUtil.getMethod("locked", Level.class, BlockPos.class);
                    return;
                } catch (Throwable ignored) {
                    locksUtilLockedMethod = null;
                }
                Class<?> caps = Class.forName("melonslise.locks.common.init.LocksCapabilities", false, cl);
                Field capField = caps.getField("LOCKABLE_HANDLER");
                Object rawCap = capField.get(null);
                if (!(rawCap instanceof Capability<?> c)) {
                    return;
                }
                Class<?> handlerCls = Class.forName("melonslise.locks.common.capability.ILockableHandler", false, cl);
                Class<?> lockableCls = Class.forName("melonslise.locks.common.util.Lockable", false, cl);
                Class<?> lockCls = Class.forName("melonslise.locks.common.util.Lock", false, cl);
                Method inChunk = handlerCls.getMethod("getInChunk", BlockPos.class);
                Field bbF = lockableCls.getField("bb");
                Field lockF = lockableCls.getField("lock");
                Method isLocked = lockCls.getMethod("isLocked");

                Class<?> cuboidCls = bbF.getType();
                Method intersects = null;
                try {
                    intersects = cuboidCls.getMethod("intersects", BlockPos.class);
                } catch (NoSuchMethodException ignored) {
                    cuboidX1Field = cuboidCls.getField("x1");
                    cuboidY1Field = cuboidCls.getField("y1");
                    cuboidZ1Field = cuboidCls.getField("z1");
                    cuboidX2Field = cuboidCls.getField("x2");
                    cuboidY2Field = cuboidCls.getField("y2");
                    cuboidZ2Field = cuboidCls.getField("z2");
                }

                locksHandlerCapability = c;
                getInChunkMethod = inChunk;
                lockableBbField = bbF;
                lockableLockField = lockF;
                lockIsLockedMethod = isLocked;
                cuboidIntersectsPosMethod = intersects;
            } catch (Throwable ignored) {
                locksHandlerCapability = null;
            }
        }
    }
}
