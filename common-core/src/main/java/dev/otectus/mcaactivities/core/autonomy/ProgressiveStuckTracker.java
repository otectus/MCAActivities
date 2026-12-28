package dev.otectus.mcaactivities.core.autonomy;

/**
 * Escalating stuck-recovery state machine distinguishing genuine navigation obstructions
 * from intentional inactivity (working, sleeping, conversing, staying, waiting, sitting).
 *
 * <p>Exact recovery timeline (20 ticks = 1 second):
 * <ul>
 *   <li>20 ticks (1s): {@link Action#LOCAL_CORRECTION}</li>
 *   <li>40 ticks (2s): {@link Action#RECALCULATE_ROUTE}</li>
 *   <li>100 ticks (5s): {@link Action#SAFE_REPOSITION}</li>
 *   <li>160 ticks (8s): {@link Action#ABANDON_DESTINATION}</li>
 * </ul>
 *
 * <p><b>Progress invariant:</b> Only genuine progress toward the logical destination resets
 * escalation state. Vertical jumping/bouncing ({@code dy}) and small sideways crowd jostling
 * never reset the stuck timer; large horizontal detours without reducing goal distance are
 * bounded by a total non-progress budget so back-and-forth oscillation still escalates cleanly.
 */
public final class ProgressiveStuckTracker {
    public static final int TICKS_LOCAL_CORRECTION = 20;   // 1 second
    public static final int TICKS_RECALCULATE_ROUTE = 40;  // 2 seconds
    public static final int TICKS_SAFE_REPOSITION = 100;   // 5 seconds
    public static final int TICKS_ABANDON_TARGET = 160;    // 8 seconds

    /** Significant horizontal detour movement (1.25 blocks) when walking around walls/corners. */
    private static final double DETOUR_HORIZ_MOVE_SQ = 1.25 * 1.25;
    /** Minimum real distance reduction toward logical destination to prove genuine progress. */
    private static final double MIN_GOAL_REDUCTION = 0.50;
    /** Maximum cumulative ticks of non-progressing detours/oscillation before forced abandonment. */
    public static final int MAX_NON_PROGRESS_TICKS = 240;  // 12 seconds

    public enum Action {
        NONE,
        LOCAL_CORRECTION,
        RECALCULATE_ROUTE,
        SAFE_REPOSITION,
        ABANDON_DESTINATION
    }

    private int stuckTicks;
    private int noGoalProgressTicks;
    private int highestStageFired;
    private double anchorX;
    private double anchorY;
    private double anchorZ;
    private double bestGoalDist = Double.MAX_VALUE;
    private long activeTargetKey = Long.MIN_VALUE;
    private boolean initialized;

    private int totalRecoveries;
    private int totalAbandons;

    public int stuckTicks() {
        return stuckTicks;
    }

    public int noGoalProgressTicks() {
        return noGoalProgressTicks;
    }

    public int totalRecoveries() {
        return totalRecoveries;
    }

    public int totalAbandons() {
        return totalAbandons;
    }

    public void reset() {
        stuckTicks = 0;
        noGoalProgressTicks = 0;
        highestStageFired = 0;
        bestGoalDist = Double.MAX_VALUE;
        activeTargetKey = Long.MIN_VALUE;
        initialized = false;
    }

    /**
     * Advances the stuck tracker by {@code dtTicks} (typically 1..5 ticks depending on cadence).
     *
     * @param hasActiveDestination    true if the villager currently intends to move to a target
     * @param intentionallyStationary true if the villager is legitimately stationary (sleeping,
     *                                working, conversing, interacting, sitting, staying, waiting, collapsed)
     * @param targetKey               stable hash/packed BlockPos identifying the current destination
     * @param x                       current villager X
     * @param y                       current villager Y
     * @param z                       current villager Z
     * @param distToGoal              Euclidean distance to destination
     * @param dtTicks                 number of ticks elapsed since last evaluation (&gt;= 1)
     */
    public Action update(boolean hasActiveDestination,
                         boolean intentionallyStationary,
                         long targetKey,
                         double x, double y, double z,
                         double distToGoal,
                         int dtTicks) {
        if (!hasActiveDestination || intentionallyStationary || distToGoal <= 1.35) {
            reset();
            return Action.NONE;
        }

        int step = Math.max(1, dtTicks);
        if (!initialized || targetKey != activeTargetKey) {
            initialized = true;
            activeTargetKey = targetKey;
            anchorX = x;
            anchorY = y;
            anchorZ = z;
            bestGoalDist = distToGoal;
            stuckTicks = 0;
            noGoalProgressTicks = 0;
            highestStageFired = 0;
            return Action.NONE;
        }

        // Genuine progress toward the logical destination resets all stuck & oscillation timers.
        boolean madeGoalProgress = distToGoal + MIN_GOAL_REDUCTION < bestGoalDist;
        if (madeGoalProgress) {
            anchorX = x;
            anchorY = y;
            anchorZ = z;
            bestGoalDist = distToGoal;
            stuckTicks = 0;
            noGoalProgressTicks = 0;
            highestStageFired = 0;
            return Action.NONE;
        }

        // Track cumulative time without getting genuinely closer to the goal (catches oscillation loops).
        noGoalProgressTicks += step;

        // Horizontal-only displacement from anchor (vertical jumping/bouncing dy NEVER counts as progress!).
        double dx = x - anchorX;
        double dz = z - anchorZ;
        double horizMovedSq = dx * dx + dz * dz;

        if (horizMovedSq >= DETOUR_HORIZ_MOVE_SQ && noGoalProgressTicks < MAX_NON_PROGRESS_TICKS) {
            // Villager is actively walking around a corner/wall/obstacle; update anchor and hold stuckTicks
            // (do NOT reset noGoalProgressTicks so endless sideways pacing still times out!).
            anchorX = x;
            anchorY = y;
            anchorZ = z;
            stuckTicks = Math.max(0, stuckTicks - step);
            return Action.NONE;
        }

        stuckTicks += step;

        if ((stuckTicks >= TICKS_ABANDON_TARGET || noGoalProgressTicks >= MAX_NON_PROGRESS_TICKS)
                && highestStageFired < 4) {
            highestStageFired = 4;
            totalAbandons++;
            return Action.ABANDON_DESTINATION;
        }
        if (stuckTicks >= TICKS_SAFE_REPOSITION && highestStageFired < 3) {
            highestStageFired = 3;
            totalRecoveries++;
            return Action.SAFE_REPOSITION;
        }
        if (stuckTicks >= TICKS_RECALCULATE_ROUTE && highestStageFired < 2) {
            highestStageFired = 2;
            totalRecoveries++;
            return Action.RECALCULATE_ROUTE;
        }
        if (stuckTicks >= TICKS_LOCAL_CORRECTION && highestStageFired < 1) {
            highestStageFired = 1;
            totalRecoveries++;
            return Action.LOCAL_CORRECTION;
        }
        return Action.NONE;
    }
}
