package dev.otectus.mcaactivities.ai.overhaul;

import dev.otectus.mcaactivities.compat.CompatHub;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.compat.townstead.TownsteadDeepBridge;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.autonomy.CrowdYieldCoordinator;
import dev.otectus.mcaactivities.core.autonomy.HoleEnclosureTracker;
import dev.otectus.mcaactivities.core.autonomy.ProgressiveStuckTracker;
import dev.otectus.mcaactivities.core.autonomy.UnreachableTargetMemory;
import dev.otectus.mcaactivities.core.autonomy.VillagerPriorityTier;
import dev.otectus.mcaactivities.core.autonomy.WaterRecoveryTracker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Runtime navigation, obstacle, progressive stuck recovery, water escape, hole escape,
 * unreachable-target memory, and crowd/doorway yielding controller.
 */
public final class VillagerNavigationController {

    /** Tracks the logical resource/goal alongside the physical standing target so failures blacklist both. */
    public record ActiveTarget(
            BlockPos logicalTarget,
            BlockPos standTarget,
            String category,
            String claimKey,
            long issuedTick
    ) {}

    public static final class NavState {
        public final ProgressiveStuckTracker stuck = new ProgressiveStuckTracker();
        public final WaterRecoveryTracker water = new WaterRecoveryTracker();
        public final HoleEnclosureTracker hole = new HoleEnclosureTracker();
        public final UnreachableTargetMemory unreachable = new UnreachableTargetMemory();
        public ActiveTarget activeTarget;
        public int mutualObstructionTicks;
        public int consecutiveYieldWaits;
        public long yieldWaitUntilTick = Long.MIN_VALUE;
        public long lastRecalcTick = Long.MIN_VALUE;
        public long lastNavConfiguredTick = Long.MIN_VALUE;
        public boolean lastExternallyControlled;
        public boolean lastCollapsed;
        public String lastRecoveryEvent = "none";
    }

    private final Map<UUID, NavState> states = new ConcurrentHashMap<>();
    private final VillagerDoorHandler doorHandler = new VillagerDoorHandler();
    private final CrowdYieldCoordinator crowdCoordinator = new CrowdYieldCoordinator();

    private final AtomicInteger totalStuckRecoveries = new AtomicInteger();
    private final AtomicInteger totalTargetAbandons = new AtomicInteger();
    private final AtomicInteger totalWaterRescues = new AtomicInteger();
    private final AtomicInteger totalHoleEscapes = new AtomicInteger();
    private final AtomicInteger totalCrowdYields = new AtomicInteger();

    public NavState stateOf(UUID id) {
        return states.computeIfAbsent(id, k -> new NavState());
    }

    public CrowdYieldCoordinator crowdCoordinator() {
        return crowdCoordinator;
    }

    public VillagerDoorHandler doorHandler() {
        return doorHandler;
    }

    public int totalStuckRecoveries() { return totalStuckRecoveries.get(); }
    public int totalTargetAbandons() { return totalTargetAbandons.get(); }
    public int totalWaterRescues() { return totalWaterRescues.get(); }
    public int totalHoleEscapes() { return totalHoleEscapes.get(); }
    public int totalCrowdYields() { return totalCrowdYields.get(); }

    public void releaseMob(UUID mobId) {
        if (mobId == null) return;
        states.remove(mobId);
        doorHandler.releaseMob(mobId);
        crowdCoordinator.releaseAllForHolder(mobId);
    }

    public void clearAll() {
        states.clear();
        doorHandler.clear();
        crowdCoordinator.clear();
    }

    /**
     * Dynamically invalidates cached unreachable targets near a changed block so villagers
     * immediately notice newly opened doors, broken walls, or placed bridges.
     */
    public void onWorldBlockChanged(BlockPos pos) {
        if (pos == null || states.isEmpty()) return;
        for (NavState st : states.values()) {
            st.unreachable.invalidateNear(pos.getX(), pos.getY(), pos.getZ(), 10);
        }
    }

    public void pruneExpired(long nowTick) {
        crowdCoordinator.pruneExpired(nowTick);
        for (NavState st : states.values()) {
            st.unreachable.pruneExpired(nowTick);
        }
    }

    public boolean isTargetTemporarilyUnreachable(UUID mobId, BlockPos target, long nowTick) {
        if (mobId == null || target == null) return false;
        NavState st = states.get(mobId);
        return st != null && st.unreachable.isUnreachable(target.getX(), target.getY(), target.getZ(), nowTick);
    }

    public boolean isTargetTemporarilyUnreachable(ServerLevel level, Mob mob, BlockPos target, long nowTick) {
        if (mob == null || target == null) return false;
        if (isTargetTemporarilyUnreachable(mob.getUUID(), target, nowTick)) {
            return true;
        }
        return level != null && !TownsteadDeepBridge.canAttemptTarget(level, mob, target);
    }

    public void markTargetUnreachable(UUID mobId, BlockPos target, long nowTick) {
        if (mobId == null || target == null) return;
        stateOf(mobId).unreachable.markUnreachable(target.getX(), target.getY(), target.getZ(), nowTick);
    }

    public void markTargetUnreachable(ServerLevel level, Mob mob, BlockPos target, long nowTick, int townsteadTtl) {
        if (mob == null || target == null) return;
        markTargetUnreachable(mob.getUUID(), target, nowTick);
        if (level != null) {
            TownsteadDeepBridge.recordUnreachableTarget(level, mob, target, townsteadTtl);
        }
    }

    /**
     * Issues a walk target ONLY when starting a new destination or when the current path finished
     * before arrival. Avoids tearing down smooth active A* paths every second.
     *
     * @return {@code true} if navigation is active or successfully started; {@code false} if unreachable
     */
    public boolean navigateIfNeeded(ServerLevel level,
                                    Mob mob,
                                    BlockPos logicalTarget,
                                    BlockPos standTarget,
                                    String category,
                                    String claimKey,
                                    int maxConcurrent,
                                    double speed,
                                    int closeEnoughDist,
                                    long now,
                                    long claimTtlTicks) {
        if (level == null || mob == null || logicalTarget == null || standTarget == null) return false;
        NavState state = stateOf(mob.getUUID());
        BlockPos logicalImm = logicalTarget.immutable();
        BlockPos standImm = standTarget.immutable();

        // Reserve exclusive or bounded multi-slot claim
        if (claimKey != null && !claimKey.isEmpty()) {
            boolean reserved = maxConcurrent <= 1
                    ? crowdCoordinator.tryClaim(claimKey, mob.getUUID(), category, now, claimTtlTicks)
                    : crowdCoordinator.tryReserveSlot(claimKey, mob.getUUID(), category, maxConcurrent, now, claimTtlTicks);
            if (!reserved) {
                return false;
            }
        }

        // If already smoothly navigating toward this exact target, refresh TTL without trashing the live A* path!
        ActiveTarget cur = state.activeTarget;
        boolean sameTarget = cur != null && cur.standTarget().equals(standImm);
        if (sameTarget && mob.getNavigation().isInProgress() && state.stuck.stuckTicks() < 40) {
            state.activeTarget = new ActiveTarget(logicalImm, standImm, category, claimKey, cur.issuedTick());
            return true;
        }

        // Release any previous different claim held by this mob in the same category
        if (cur != null && cur.claimKey() != null && !cur.claimKey().equals(claimKey)) {
            crowdCoordinator.release(cur.claimKey(), mob.getUUID());
        }

        // GroundPathNavigation#createPath returns null while mid-jump (!onGround); never falsely blacklist targets!
        if (!canCreateGroundPath(mob)) {
            state.activeTarget = new ActiveTarget(logicalImm, standImm, category, claimKey, now);
            mob.getBrain().setMemory(MemoryModuleType.WALK_TARGET,
                    new WalkTarget(standImm, (float) speed, Math.max(1, closeEnoughDist)));
            return true;
        }

        // Compute and validate path before committing: use accuracy 0 when targeting a resolved walkable
        // standing tile so vanilla PathFinder cannot declare canReach=true 2 blocks early across a wall!
        int pathAccuracy = standImm.equals(logicalImm) ? Math.max(1, Math.min(2, closeEnoughDist)) : 0;
        Path path = mob.getNavigation().createPath(standImm, pathAccuracy);
        if (path == null || path.getNodeCount() == 0) {
            rejectUnreachable(level, mob, state, logicalImm, standImm, claimKey, now);
            return false;
        }
        Node end = path.getEndNode();
        VillagerOverhaulManager activeMgr = VillagerOverhaulManager.active();
        CompatHub compatHub = activeMgr != null ? activeMgr.compatHub() : null;
        if (end == null || !isHonestPathToTarget(level, mob, path, end.asBlockPos(), standImm, logicalImm, compatHub)) {
            rejectUnreachable(level, mob, state, logicalImm, standImm, claimKey, now);
            return false;
        }

        state.activeTarget = new ActiveTarget(logicalImm, standImm, category, claimKey, now);
        mob.getBrain().setMemory(MemoryModuleType.WALK_TARGET,
                new WalkTarget(standImm, (float) speed, Math.max(1, closeEnoughDist)));
        mob.getNavigation().moveTo(path, speed);
        return true;
    }

    private static boolean canCreateGroundPath(Mob mob) {
        return mob.onGround() || mob.isInWater() || mob.isInLava() || mob.isPassenger();
    }

    /**
     * Enforces honest partial-path acceptance:
     * <ul>
     *   <li>Full reachable paths ({@code path.canReach()}) are accepted if the endpoint is actually near the target.</li>
     *   <li>Short-range (&lt;= 48 blocks) partial paths are ONLY accepted if the endpoint is within 2 blocks
     *       AND has unobstructed physical reach (no wall/vertical trapdoor/locked door between endpoint and target).</li>
     *   <li>Long-range (&gt; 48 blocks) partial paths are accepted only if they make meaningful progress toward the target.</li>
     * </ul>
     */
    private static boolean isHonestPathToTarget(ServerLevel level, Mob mob, Path path, BlockPos endPos,
                                                BlockPos standTarget, BlockPos logicalTarget, CompatHub compatHub) {
        if (endPos.equals(standTarget)) {
            return true;
        }
        double endToStandSq = endPos.distSqr(standTarget);
        double endToLogicalSq = endPos.distSqr(logicalTarget);
        if (endToStandSq <= 4.0 && SafePositionValidator.hasUnobstructedReach(level, endPos, standTarget, compatHub)) {
            return true;
        }
        if (endToLogicalSq <= 4.0 && SafePositionValidator.hasUnobstructedReach(level, endPos, logicalTarget, compatHub)) {
            return true;
        }
        if (!path.canReach()) {
            double startDistSq = mob.blockPosition().distSqr(standTarget);
            if (startDistSq > 48.0 * 48.0) {
                return endToStandSq < startDistSq - 16.0;
            }
        }
        return false;
    }

    private void rejectUnreachable(ServerLevel level, Mob mob, NavState state,
                                   BlockPos logical, BlockPos stand, String claimKey, long now) {
        markTargetUnreachable(level, mob, logical, now, 500);
        if (!stand.equals(logical)) {
            markTargetUnreachable(level, mob, stand, now, 500);
        }
        if (claimKey != null && !claimKey.isEmpty()) {
            crowdCoordinator.release(claimKey, mob.getUUID());
        }
        state.activeTarget = null;
    }

    /**
     * Evaluates destination accessibility before committing an activity or survival task.
     * Bounded and chunk-safe (never loads chunks).
     */
    public boolean isDestinationAccessible(ServerLevel level, Mob mob, BlockPos target, CompatHub compatHub) {
        if (level == null || mob == null || target == null || !level.isLoaded(target)) {
            return false;
        }
        long now = level.getGameTime();
        if (isTargetTemporarilyUnreachable(level, mob, target, now)) {
            return false;
        }
        if (LockAndAccessGuard.isBlockLocked(level, target, compatHub)) {
            return false;
        }
        if (mob.blockPosition().distSqr(target) <= 6.25) {
            return SafePositionValidator.hasUnobstructedReach(level, mob.blockPosition(), target, compatHub);
        }
        if (!canCreateGroundPath(mob)) {
            return true; // Do not falsely blacklist accessible targets while villager is momentarily airborne/jumping
        }
        Path probe = mob.getNavigation().createPath(target, 1);
        if (probe == null || probe.getNodeCount() == 0) {
            markTargetUnreachable(level, mob, target, now, 400);
            return false;
        }
        Node end = probe.getEndNode();
        if (end == null || !isHonestPathToTarget(level, mob, probe, end.asBlockPos(), target, target, compatHub)) {
            markTargetUnreachable(level, mob, target, now, 400);
            return false;
        }
        return true;
    }

    /**
     * High-frequency (typically 4 Hz, dtTicks = 5) navigation supervision tick for one enhanced villager.
     */
    public void tickNavigation(ServerLevel level,
                               Mob mob,
                               VillagerPriorityTier currentTier,
                               boolean intentionallyStationary,
                               boolean stayActive,
                               boolean detainedOrExternallyControlled,
                               CompatHub compatHub,
                               int dtTicks) {
        tickNavigation(level, mob, currentTier, id -> VillagerPriorityTier.IDLE,
                intentionallyStationary, stayActive, detainedOrExternallyControlled, compatHub, dtTicks);
    }

    public void tickNavigation(ServerLevel level,
                               Mob mob,
                               VillagerPriorityTier currentTier,
                               java.util.function.Function<UUID, VillagerPriorityTier> tierLookup,
                               boolean intentionallyStationary,
                               boolean stayActive,
                               boolean detainedOrExternallyControlled,
                               CompatHub compatHub,
                               int dtTicks) {
        if (level == null || mob == null || !mob.isAlive() || mob.isPassenger()) {
            return;
        }

        long now = level.getGameTime();
        NavState state = stateOf(mob.getUUID());

        // 1. Reliable door / fence-gate opening & safe closing (respects locks & all nearby travelers; never trapdoors)
        if (!stayActive && !detainedOrExternallyControlled) {
            doorHandler.tickDoors(level, mob, compatHub);
        }

        // 2. Water recovery & imminent drowning rescue (3s shoreline -> 10s dry land + drowning survival)
        if (ActivitiesConfig.COMMON.enableWaterRecovery.get()) {
            if (tickWaterRecovery(level, mob, state, stayActive, detainedOrExternallyControlled, compatHub, now, dtTicks)) {
                return;
            }
        }

        // 3. Respect brief crowd yield wait WITHOUT resetting stuck progress (prevents infinite yield deadlocks)
        if (state.yieldWaitUntilTick > now) {
            mob.getNavigation().stop();
            return;
        }

        // 4. Crowd & doorway yielding
        if (!intentionallyStationary && !stayActive && !detainedOrExternallyControlled
                && ActivitiesConfig.COMMON.enableCrowdYielding.get()) {
            if (tickCrowdYielding(level, mob, currentTier, tierLookup, state, now, dtTicks)) {
                return;
            }
        } else {
            state.mutualObstructionTicks = 0;
            state.consecutiveYieldWaits = 0;
        }

        // 5. Hole & accidental enclosure recovery (strictly respects prisons, jails, locked doors, stalls, Stay)
        if (ActivitiesConfig.COMMON.enableHoleRecovery.get()) {
            if (tickHoleRecovery(level, mob, state, intentionallyStationary, stayActive, compatHub, now, dtTicks)) {
                return;
            }
        }

        // 6. Progressive stuck recovery (1s nudge -> 2s repath -> 5s safe step -> 8s abandon+cooldown)
        if (ActivitiesConfig.COMMON.enableProgressiveStuckRecovery.get()) {
            tickProgressiveStuck(level, mob, state, intentionallyStationary, stayActive, detainedOrExternallyControlled,
                    compatHub, now, dtTicks);
        }
    }

    private boolean tickWaterRecovery(ServerLevel level,
                                      Mob mob,
                                      NavState state,
                                      boolean stayActive,
                                      boolean detained,
                                      CompatHub compatHub,
                                      long now,
                                      int dtTicks) {
        boolean inWater = mob.isInWater();
        boolean underWater = mob.isEyeInFluid(net.minecraft.tags.FluidTags.WATER) || mob.isUnderWater();
        if (!inWater && !underWater) {
            state.water.reset();
            return false;
        }

        // Keep head above water naturally whenever immersed
        if (inWater) {
            mob.getJumpControl().jump();
            Vec3 vel = mob.getDeltaMovement();
            if (vel.y < 0.08) {
                mob.setDeltaMovement(vel.x, Math.min(0.22, vel.y + 0.08), vel.z);
            }
        }

        HoleEnclosureTracker.ConfinementSignals confinement = LockAndAccessGuard.detectConfinement(
                level, mob, stayActive, compatHub);
        boolean canReposition = !detained && !confinement.isIntentionallyConfined();
        boolean intentionalOrExempt = mob.canBreatheUnderwater();

        WaterRecoveryTracker.Action action = state.water.update(
                inWater, underWater, mob.getAirSupply(), intentionalOrExempt, canReposition, now, dtTicks);

        switch (action) {
            case DROWNING_EMERGENCY_RESCUE -> {
                mob.setDeltaMovement(mob.getDeltaMovement().x, 0.35, mob.getDeltaMovement().z);
                if (canReposition) {
                    Optional<BlockPos> land = SafePositionValidator.findNearestSafePos(
                            level, mob, mob.blockPosition(), 8, 3, null, false, compatHub);
                    if (land.isPresent()) {
                        BlockPos dst = land.get();
                        mob.teleportTo(dst.getX() + 0.5, dst.getY(), dst.getZ() + 0.5);
                        mob.setAirSupply(Math.max(mob.getAirSupply(), 120));
                        mob.getNavigation().stop();
                        state.lastRecoveryEvent = "drowning_rescue@" + dst.toShortString();
                        totalWaterRescues.incrementAndGet();
                        return true;
                    }
                }
            }
            case SEEK_SHORELINE -> {
                Optional<BlockPos> shore = SafePositionValidator.findNearestSafePos(
                        level, mob, mob.blockPosition(), 10, 3, null, false, compatHub);
                if (shore.isPresent()) {
                    BlockPos dst = shore.get();
                    mob.getNavigation().moveTo(dst.getX() + 0.5, dst.getY(), dst.getZ() + 0.5, 0.72);
                    mob.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(dst, 0.72f, 1));
                    state.lastRecoveryEvent = "water_seek_shore@" + dst.toShortString();
                }
            }
            case REPOSITION_DRY_LAND -> {
                if (canReposition) {
                    Optional<BlockPos> land = SafePositionValidator.findNearestSafePos(
                            level, mob, mob.blockPosition(), 10, 3, null, false, compatHub);
                    if (land.isPresent()) {
                        BlockPos dst = land.get();
                        mob.teleportTo(dst.getX() + 0.5, dst.getY(), dst.getZ() + 0.5);
                        mob.getNavigation().stop();
                        state.lastRecoveryEvent = "water_dry_reposition@" + dst.toShortString();
                        totalWaterRescues.incrementAndGet();
                        return true;
                    }
                }
            }
            default -> {
            }
        }
        return false;
    }

    private boolean tickHoleRecovery(ServerLevel level,
                                     Mob mob,
                                     NavState state,
                                     boolean intentionallyStationary,
                                     boolean stayActive,
                                     CompatHub compatHub,
                                     long now,
                                     int dtTicks) {
        if (intentionallyStationary || mob.isInWater() || mob.isPassenger()) {
            state.hole.reset();
            return false;
        }
        BlockPos pos = mob.blockPosition();
        // Do not eject villagers standing legitimately at their assigned job site / market booth or home bed
        if (isNearAssignedPost(level, mob, pos) && resolveActiveGoalPos(mob) == null) {
            state.hole.reset();
            return false;
        }
        boolean surroundedOrDepressed = isSurroundedOrInDepression(level, pos);
        if (!surroundedOrDepressed) {
            state.hole.reset();
            return false;
        }

        // If an unlocked door/gate exists within 3 blocks at the same level, this is an ordinary small room, not a pit!
        if (hasUnlockedEntranceNearby(level, mob, pos, compatHub)) {
            state.hole.reset();
            return false;
        }

        Optional<BlockPos> upperExit = findConventionalPitExit(level, mob, pos, compatHub);
        boolean hasConventionalExit = upperExit.isPresent();

        HoleEnclosureTracker.ConfinementSignals confinement = LockAndAccessGuard.detectConfinement(
                level, mob, stayActive, compatHub);
        HoleEnclosureTracker.Action action = state.hole.update(
                true, hasConventionalExit, false, confinement, now, dtTicks);

        if (action == HoleEnclosureTracker.Action.ATTEMPT_CONVENTIONAL_ESCAPE) {
            if (upperExit.isPresent()) {
                BlockPos target = upperExit.get();
                mob.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 0.65);
                if (target.getY() > pos.getY()) {
                    mob.getJumpControl().jump();
                }
                state.lastRecoveryEvent = "hole_conventional_escape";
            } else {
                mob.getJumpControl().jump();
            }
            return false;
        }

        if (action == HoleEnclosureTracker.Action.VALIDATED_ESCAPE_REPOSITION) {
            if (confinement.isIntentionallyConfined()) {
                return false;
            }
            Optional<BlockPos> rim = SafePositionValidator.findNearestSafePos(
                    level, mob, pos.above(), 5, 3, null, false, compatHub);
            if (rim.isPresent()) {
                BlockPos dst = rim.get();
                if (hasConfinementWallBetween(level, pos, dst, compatHub)) {
                    return false;
                }
                mob.teleportTo(dst.getX() + 0.5, dst.getY(), dst.getZ() + 0.5);
                mob.getNavigation().stop();
                state.stuck.reset();
                state.lastRecoveryEvent = "hole_escape@" + dst.toShortString();
                totalHoleEscapes.incrementAndGet();
                return true;
            }
        }
        return false;
    }

    private boolean tickCrowdYielding(ServerLevel level,
                                      Mob mob,
                                      VillagerPriorityTier currentTier,
                                      java.util.function.Function<UUID, VillagerPriorityTier> tierLookup,
                                      NavState state,
                                      long now,
                                      int dtTicks) {
        Path path = mob.getNavigation().getPath();
        if (path == null || path.isDone()) {
            state.mutualObstructionTicks = 0;
            state.consecutiveYieldWaits = 0;
            return false;
        }
        AABB nearBox = mob.getBoundingBox().inflate(0.7, 0.25, 0.7);
        List<Mob> peers = level.getEntitiesOfClass(Mob.class, nearBox,
                m -> m != mob && m.isAlive()
                        && (m instanceof AbstractVillager || McaCompat.isMcaVillager(m)));
        if (peers.isEmpty()) {
            state.mutualObstructionTicks = 0;
            state.consecutiveYieldWaits = 0;
            return false;
        }

        Mob blocker = peers.get(0);
        boolean selfInDoorway = isAtDoorway(level, mob.blockPosition());
        boolean otherInDoorway = isAtDoorway(level, blocker.blockPosition());

        if (mob.getDeltaMovement().horizontalDistanceSqr() > 0.018 && !selfInDoorway && !otherInDoorway) {
            state.mutualObstructionTicks = 0;
            return false;
        }

        state.mutualObstructionTicks += Math.max(1, dtTicks);
        if (state.mutualObstructionTicks < 10) {
            return false;
        }

        VillagerPriorityTier otherTier = tierLookup != null
                ? tierLookup.apply(blocker.getUUID()) : VillagerPriorityTier.IDLE;
        if (otherTier == null) otherTier = VillagerPriorityTier.IDLE;
        CrowdYieldCoordinator.YieldDecision decision = CrowdYieldCoordinator.resolveMutualObstruction(
                mob.getUUID(), currentTier, selfInDoorway,
                blocker.getUUID(), otherTier, otherInDoorway,
                state.mutualObstructionTicks);

        // Cap consecutive WAIT_SHORT yields so villagers never wait indefinitely in jammed bottlenecks
        if (decision == CrowdYieldCoordinator.YieldDecision.WAIT_SHORT && state.consecutiveYieldWaits >= 2) {
            decision = CrowdYieldCoordinator.YieldDecision.REROUTE_ALTERNATE;
        }

        switch (decision) {
            case WAIT_SHORT -> {
                mob.getNavigation().stop();
                state.yieldWaitUntilTick = now + 20L;
                state.consecutiveYieldWaits++;
                state.lastRecoveryEvent = "crowd_wait_doorway";
                totalCrowdYields.incrementAndGet();
                return true;
            }
            case STEP_ASIDE -> {
                Vec3 away = mob.position().subtract(blocker.position());
                double len = Math.hypot(away.x, away.z);
                double nx = len > 1.0e-4 ? away.x / len : 1.0;
                double nz = len > 1.0e-4 ? away.z / len : 0.0;
                // Strictly horizontal perpendicular step-aside (never launches vertically!)
                double sideX = -nz * 0.14 + nx * 0.08;
                double sideZ = nx * 0.14 + nz * 0.08;
                mob.setDeltaMovement(mob.getDeltaMovement().add(sideX, 0.0, sideZ));
                state.lastRecoveryEvent = "crowd_step_aside";
                totalCrowdYields.incrementAndGet();
                return false;
            }
            case REROUTE_ALTERNATE -> {
                if (state.lastRecalcTick == Long.MIN_VALUE || now - state.lastRecalcTick >= 20L) {
                    state.lastRecalcTick = now;
                    mob.getNavigation().recomputePath();
                }
                state.mutualObstructionTicks = 0;
                state.consecutiveYieldWaits = 0;
                state.lastRecoveryEvent = "crowd_reroute";
                totalCrowdYields.incrementAndGet();
                return false;
            }
            default -> {
                return false;
            }
        }
    }

    private void tickProgressiveStuck(ServerLevel level,
                                      Mob mob,
                                      NavState state,
                                      boolean intentionallyStationary,
                                      boolean stayActive,
                                      boolean detained,
                                      CompatHub compatHub,
                                      long now,
                                      int dtTicks) {
        BlockPos goalPos = resolveActiveGoalPos(mob);
        if (goalPos == null || stayActive || detained) {
            state.stuck.reset();
            return;
        }

        double distToGoal = Math.sqrt(mob.blockPosition().distSqr(goalPos));
        long targetKey = UnreachableTargetMemory.packKey(goalPos.getX(), goalPos.getY(), goalPos.getZ());

        ProgressiveStuckTracker.Action action = state.stuck.update(
                true,
                intentionallyStationary,
                targetKey,
                mob.getX(), mob.getY(), mob.getZ(),
                distToGoal,
                dtTicks);

        switch (action) {
            case LOCAL_CORRECTION -> {
                // 1s (20t): Gentle horizontal steering correction toward immediate waypoint.
                // NEVER jump blindly into a 2-block wall or onto another villager's head!
                Vec3 targetVec = resolveImmediateWaypoint(mob, goalPos);
                Vec3 delta = targetVec.subtract(mob.position());
                double horiz = Math.hypot(delta.x, delta.z);
                if (horiz > 1.0e-3) {
                    double ux = delta.x / horiz;
                    double uz = delta.z / horiz;
                    // Slight lateral deflection when colliding with a doorframe/corner
                    double lat = ((mob.getId() & 1) == 0 ? 1.0 : -1.0) * (mob.horizontalCollision ? 0.08 : 0.0);
                    double vx = ux * 0.14 - uz * lat;
                    double vz = uz * 0.14 + ux * lat;
                    mob.setDeltaMovement(vx, mob.getDeltaMovement().y, vz);
                    if (mob.onGround() && targetVec.y > mob.getY() + 0.45 && hasStepUpHeadroom(level, mob, targetVec)) {
                        mob.getJumpControl().jump();
                    }
                }
                state.lastRecoveryEvent = "stuck_1s_nudge";
                totalStuckRecoveries.incrementAndGet();
            }
            case RECALCULATE_ROUTE -> {
                // 2s (40t): Recalculate route accounting for obstruction
                if (state.lastRecalcTick == Long.MIN_VALUE || now - state.lastRecalcTick >= 20L) {
                    state.lastRecalcTick = now;
                    mob.getNavigation().stop();
                    Path repath = mob.getNavigation().createPath(goalPos, 1);
                    if (repath != null && repath.getNodeCount() > 0) {
                        mob.getNavigation().moveTo(repath, 0.6);
                    }
                    state.lastRecoveryEvent = "stuck_2s_repath";
                    totalStuckRecoveries.incrementAndGet();
                }
            }
            case SAFE_REPOSITION -> {
                // 5s (100t): Short validated step ONLY along an active, valid route (never teleport through
                // walls toward an unreachable goal, and never leapfrog over a crowd of peers).
                Path activePath = mob.getNavigation().getPath();
                boolean hasValidPath = activePath != null && !activePath.isDone() && activePath.canReach();
                boolean crowdBlocked = hasNearbyVillagerPeers(level, mob);
                if (hasValidPath && !crowdBlocked) {
                    HoleEnclosureTracker.ConfinementSignals confinement = LockAndAccessGuard.detectConfinement(
                            level, mob, stayActive, compatHub);
                    if (!confinement.isIntentionallyConfined()) {
                        BlockPos waypoint = BlockPos.containing(resolveImmediateWaypoint(mob, goalPos));
                        Optional<BlockPos> safeStep = SafePositionValidator.findSafeStepAlongRoute(
                                level, mob, waypoint, compatHub);
                        if (safeStep.isPresent()) {
                            BlockPos dst = safeStep.get();
                            mob.teleportTo(dst.getX() + 0.5, dst.getY(), dst.getZ() + 0.5);
                            mob.getNavigation().moveTo(goalPos.getX() + 0.5, goalPos.getY(), goalPos.getZ() + 0.5, 0.6);
                            state.lastRecoveryEvent = "stuck_5s_step@" + dst.toShortString();
                            totalStuckRecoveries.incrementAndGet();
                        }
                    }
                }
            }
            case ABANDON_DESTINATION -> {
                // 8s (160t) or 12s oscillation: Abandon failed destination, blacklist BOTH stand & logical targets
                // in our memory AND Townstead's TargetReachabilityCache, release claims, and clear WALK_TARGET.
                markTargetUnreachable(level, mob, goalPos, now, 600);
                ActiveTarget active = state.activeTarget;
                if (active != null) {
                    if (active.logicalTarget() != null && !active.logicalTarget().equals(goalPos)) {
                        markTargetUnreachable(level, mob, active.logicalTarget(), now, 600);
                    }
                    if (active.standTarget() != null && !active.standTarget().equals(goalPos)) {
                        markTargetUnreachable(level, mob, active.standTarget(), now, 600);
                    }
                    if (active.claimKey() != null && !active.claimKey().isEmpty()) {
                        crowdCoordinator.release(active.claimKey(), mob.getUUID());
                    }
                    state.activeTarget = null;
                }
                mob.getNavigation().stop();
                mob.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                state.stuck.reset();
                state.consecutiveYieldWaits = 0;
                state.lastRecoveryEvent = "stuck_8s_abandon@" + goalPos.toShortString();
                totalTargetAbandons.incrementAndGet();
            }
            default -> {
            }
        }
    }

    private static boolean hasStepUpHeadroom(ServerLevel level, Mob mob, Vec3 targetVec) {
        BlockPos stepHead = BlockPos.containing(targetVec.x, Math.floor(mob.getY()) + 2.0, targetVec.z);
        return level.isLoaded(stepHead) && level.getBlockState(stepHead).getCollisionShape(level, stepHead).isEmpty();
    }

    private static boolean hasNearbyVillagerPeers(ServerLevel level, Mob mob) {
        AABB box = mob.getBoundingBox().inflate(0.9, 0.4, 0.9);
        return !level.getEntitiesOfClass(Mob.class, box,
                m -> m != mob && m.isAlive()
                        && (m instanceof AbstractVillager || McaCompat.isMcaVillager(m))).isEmpty();
    }

    private static boolean isNearAssignedPost(ServerLevel level, Mob mob, BlockPos pos) {
        Optional<GlobalPos> job = mob.getBrain().getMemory(MemoryModuleType.JOB_SITE);
        if (job.isPresent() && level.dimension().equals(job.get().dimension())
                && job.get().pos().distSqr(pos) <= 9.0) {
            return true;
        }
        Optional<GlobalPos> home = mob.getBrain().getMemory(MemoryModuleType.HOME);
        return home.isPresent() && level.dimension().equals(home.get().dimension())
                && home.get().pos().distSqr(pos) <= 9.0;
    }

    private static boolean hasUnlockedEntranceNearby(ServerLevel level, Mob mob, BlockPos pos, CompatHub compatHub) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                if (dx == 0 && dz == 0) continue;
                cursor.set(pos.getX() + dx, pos.getY(), pos.getZ() + dz);
                if (!level.isLoaded(cursor)) continue;
                if (NavigationTags.isOpenableEntrance(level.getBlockState(cursor))
                        && LockAndAccessGuard.mayPassEntrance(level, mob, cursor, compatHub)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static BlockPos resolveActiveGoalPos(Mob mob) {
        Optional<WalkTarget> wt = mob.getBrain().getMemory(MemoryModuleType.WALK_TARGET);
        if (wt.isPresent()) {
            return wt.get().getTarget().currentBlockPosition();
        }
        Path path = mob.getNavigation().getPath();
        if (path != null && !path.isDone() && path.getTarget() != null) {
            return path.getTarget();
        }
        return null;
    }

    private static Vec3 resolveImmediateWaypoint(Mob mob, BlockPos goalPos) {
        Path path = mob.getNavigation().getPath();
        if (path != null && !path.isDone() && path.getNextNodeIndex() < path.getNodeCount()) {
            Node n = path.getNextNode();
            return new Vec3(n.x + 0.5, n.y, n.z + 0.5);
        }
        return new Vec3(goalPos.getX() + 0.5, goalPos.getY(), goalPos.getZ() + 0.5);
    }

    private static boolean isAtDoorway(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) return false;
        if (NavigationTags.isOpenableEntrance(level.getBlockState(pos))) return true;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (Math.abs(dx) + Math.abs(dz) != 1) continue;
                BlockPos adj = pos.offset(dx, 0, dz);
                if (level.isLoaded(adj) && NavigationTags.isOpenableEntrance(level.getBlockState(adj))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Checks if all 4 cardinal horizontal directions at feet+head are genuinely blocked or require a >= 2-block step up.
     */
    private static boolean isSurroundedOrInDepression(ServerLevel level, BlockPos pos) {
        int blockedSides = 0;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : dirs) {
            BlockPos side = pos.offset(d[0], 0, d[1]);
            BlockPos sideUp = side.above();
            BlockPos sideUp2 = side.above(2);
            if (!level.isLoaded(side) || !level.isLoaded(sideUp)) {
                return false;
            }
            BlockState s0 = level.getBlockState(side);
            BlockState s1 = level.getBlockState(sideUp);
            if (NavigationTags.isOpenableEntrance(s0)) {
                continue; // Unlocked/operable door or fence gate is a real exit
            }
            VoxelShape shape0 = s0.getCollisionShape(level, side);
            VoxelShape shape1 = s1.getCollisionShape(level, sideUp);
            boolean lowStep0 = shape0.isEmpty() || shape0.max(Direction.Axis.Y) <= 0.6;
            boolean blocked0 = !lowStep0 || NavigationTags.isVerticalTrapdoor(s0)
                    || s0.is(BlockTags.FENCES) || s0.is(BlockTags.WALLS);
            boolean blocked1 = !shape1.isEmpty() || NavigationTags.isVerticalTrapdoor(s1);

            boolean passableSameLevel = !blocked0 && !blocked1 && !NavigationTags.isNavigationHazard(s0);
            boolean canStepUp1 = blocked0 && !NavigationTags.isVerticalTrapdoor(s0)
                    && !s0.is(BlockTags.FENCES) && !s0.is(BlockTags.WALLS)
                    && !blocked1
                    && level.isLoaded(sideUp2)
                    && level.getBlockState(sideUp2).getCollisionShape(level, sideUp2).isEmpty()
                    && !NavigationTags.isNavigationHazard(s0);
            if (!passableSameLevel && !canStepUp1) {
                blockedSides++;
            }
        }
        return blockedSides == 4;
    }

    private static Optional<BlockPos> findConventionalPitExit(ServerLevel level, Mob mob, BlockPos pos, CompatHub compatHub) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx == 0 && dz == 0) continue;
                BlockPos cand = pos.offset(dx, 1, dz);
                if (SafePositionValidator.isSafeStandingPos(level, mob, cand, compatHub)) {
                    Path p = mob.getNavigation().createPath(cand, 0);
                    if (p != null && p.canReach()) {
                        return Optional.of(cand);
                    }
                }
            }
        }
        return Optional.empty();
    }

    private static boolean hasConfinementWallBetween(ServerLevel level, BlockPos from, BlockPos to, CompatHub compatHub) {
        int minX = Math.min(from.getX(), to.getX());
        int maxX = Math.max(from.getX(), to.getX());
        int minY = Math.min(from.getY(), to.getY());
        int maxY = Math.max(from.getY(), to.getY()) + 1;
        int minZ = Math.min(from.getZ(), to.getZ());
        int maxZ = Math.max(from.getZ(), to.getZ());
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    cursor.set(x, y, z);
                    if (!level.isLoaded(cursor)) continue;
                    if (NavigationTags.isConfinementBarrier(level.getBlockState(cursor))
                            || LockAndAccessGuard.isBlockLocked(level, cursor, compatHub)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
