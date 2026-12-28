package dev.otectus.mcaactivities.core.autonomy;

/**
 * Pure policy governing authoritative Stay behavior and pet-like safe Follow catch-up.
 */
public final class StayAndFollowPolicy {
    /** Maximum radius a staying villager may reach for stationary self-care (adjacent chest/water) without leaving post. */
    public static final double STAY_SELF_CARE_REACH_BLOCKS = 2.75;
    /** Drift threshold beyond which a staying villager gently steps back to their exact post. */
    public static final double STAY_MAX_DRIFT_BLOCKS = 2.25;

    /** Distance at which a following villager switches to brisk catch-up movement. */
    public static final double FOLLOW_SPRINT_DISTANCE = 8.0;
    /** Distance at which a separated follower triggers safe pet-like catch-up teleport. */
    public static final double FOLLOW_TELEPORT_DISTANCE = 22.0;
    /** Obstruction duration (ticks) at moderate separation before safe catch-up teleport triggers. */
    public static final int FOLLOW_OBSTRUCTED_TELEPORT_TICKS = 100; // 5 seconds
    /** Minimum distance when obstructed before catch-up teleport is used. */
    public static final double FOLLOW_OBSTRUCTED_MIN_DISTANCE = 10.0;
    /** Cooldown between consecutive catch-up teleports (ticks). */
    public static final long FOLLOW_TELEPORT_COOLDOWN_TICKS = 80L; // 4 seconds

    public enum StayAction {
        HOLD_POSITION,
        RETURN_TO_ANCHOR,
        STATIONARY_SELF_CARE
    }

    public enum FollowAction {
        IDLE_NEAR_PLAYER,
        WALK_FOLLOW,
        BRISK_FOLLOW,
        SAFE_CATCH_UP_TELEPORT,
        HOLD_FOR_SAFETY
    }

    private StayAndFollowPolicy() {}

    /**
     * Evaluates what a villager under an authoritative Stay command should do.
     * Never allows autonomous roaming, home-seeking, or leaving the stay anchor.
     */
    public static StayAction evaluateStay(double distFromAnchor,
                                          boolean hasSurvivalNeed,
                                          boolean canSatisfyInPlaceOrAdjacent) {
        if (distFromAnchor > STAY_MAX_DRIFT_BLOCKS) {
            return StayAction.RETURN_TO_ANCHOR;
        }
        if (hasSurvivalNeed && canSatisfyInPlaceOrAdjacent) {
            return StayAction.STATIONARY_SELF_CARE;
        }
        return StayAction.HOLD_POSITION;
    }

    /**
     * Evaluates follow responsiveness and pet-like catch-up eligibility.
     */
    public static FollowAction evaluateFollow(boolean sameDimension,
                                              boolean playerAliveAndOnGround,
                                              boolean stayActive,
                                              boolean detainedOrConfined,
                                              boolean inActiveCombat,
                                              boolean targetAreaSafe,
                                              double distanceToPlayer,
                                              int obstructedTicks,
                                              long ticksSinceLastTeleport) {
        if (!sameDimension || stayActive || detainedOrConfined || inActiveCombat) {
            return FollowAction.HOLD_FOR_SAFETY;
        }
        if (distanceToPlayer <= 3.0) {
            return FollowAction.IDLE_NEAR_PLAYER;
        }
        boolean cooldownReady = ticksSinceLastTeleport >= FOLLOW_TELEPORT_COOLDOWN_TICKS;
        if (playerAliveAndOnGround && targetAreaSafe && cooldownReady) {
            if (distanceToPlayer >= FOLLOW_TELEPORT_DISTANCE
                    || (distanceToPlayer >= FOLLOW_OBSTRUCTED_MIN_DISTANCE
                    && obstructedTicks >= FOLLOW_OBSTRUCTED_TELEPORT_TICKS)) {
                return FollowAction.SAFE_CATCH_UP_TELEPORT;
            }
        }
        if (distanceToPlayer >= FOLLOW_SPRINT_DISTANCE) {
            return FollowAction.BRISK_FOLLOW;
        }
        return FollowAction.WALK_FOLLOW;
    }

    /**
     * Computes dusk return-home start time scaled by distance from home so distant villagers
     * leave early enough to reach their beds before dark (vanilla dusk is ~12000).
     *
     * @param distanceToHomeBlocks Euclidean horizontal distance to home bed
     * @return dayTime-of-day (0..23999) when the villager should start heading home
     */
    public static long duskRecallStartTime(double distanceToHomeBlocks) {
        double clamped = Math.max(0.0, Math.min(200.0, distanceToHomeBlocks));
        // Base recall at 11500 (~25s before sunset); subtract ~8 ticks per block beyond 24 blocks, down to 10200.
        long extraLead = clamped > 24.0 ? (long) ((clamped - 24.0) * 8.0) : 0L;
        return Math.max(10200L, 11500L - extraLead);
    }

    public static boolean isWithinDuskOrNightRecallWindow(long dayTimeOfDay, double distanceToHomeBlocks) {
        long t = Math.floorMod(dayTimeOfDay, 24000L);
        long start = duskRecallStartTime(distanceToHomeBlocks);
        return t >= start || t < 500L;
    }
}
