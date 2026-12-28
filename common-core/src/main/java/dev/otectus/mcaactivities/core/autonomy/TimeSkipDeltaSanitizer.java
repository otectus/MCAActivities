package dev.otectus.mcaactivities.core.autonomy;

/**
 * Distinguishes normal elapsed simulation ticks from abrupt {@code dayTime} jumps
 * (e.g., players sleeping through the night or {@code /time set}) and chunk-unload / world-reload gaps.
 *
 * <p>Does NOT alter or nerf genuine survival drain during active gameplay; instead it identifies
 * spurious single-tick catch-up bursts where {@code deltaDayTime} jumps far ahead of {@code deltaGameTime}
 * or across an unloaded interval so survival needs stay realistic and fair.
 */
public final class TimeSkipDeltaSanitizer {

    /** Threshold above which a gameTime gap is treated as a chunk-unload or world-reload pause. */
    public static final long UNLOAD_GAP_TICKS = 200L; // 10 seconds
    /** Threshold above which (dayTimeDelta - gameTimeDelta) indicates a sleep or command time skip. */
    public static final long TIME_SKIP_EXCESS_TICKS = 240L; // 12 seconds

    public record Classification(
            boolean abnormalGapOrSkip,
            boolean wasTimeSkip,
            boolean wasUnloadGap,
            long excessDayTicks,
            long gameDeltaTicks
    ) {
        public static final Classification NORMAL = new Classification(false, false, false, 0L, 1L);
    }

    private long lastGameTime = Long.MIN_VALUE;
    private long lastDayTime = Long.MIN_VALUE;

    public void reset(long gameTime, long dayTime) {
        this.lastGameTime = gameTime;
        this.lastDayTime = dayTime;
    }

    public boolean isInitialized() {
        return lastGameTime != Long.MIN_VALUE;
    }

    public Classification observe(long nowGameTime, long nowDayTime) {
        if (lastGameTime == Long.MIN_VALUE) {
            lastGameTime = nowGameTime;
            lastDayTime = nowDayTime;
            return Classification.NORMAL;
        }

        long gameDelta = Math.max(0L, nowGameTime - lastGameTime);
        long dayDelta = nowDayTime - lastDayTime;
        lastGameTime = nowGameTime;
        lastDayTime = nowDayTime;

        boolean unloadGap = gameDelta >= UNLOAD_GAP_TICKS;
        long excessDay = dayDelta > gameDelta ? (dayDelta - gameDelta) : 0L;
        boolean timeSkip = excessDay >= TIME_SKIP_EXCESS_TICKS || dayDelta < -TIME_SKIP_EXCESS_TICKS;

        if (!unloadGap && !timeSkip) {
            return new Classification(false, false, false, 0L, gameDelta);
        }
        return new Classification(true, timeSkip, unloadGap, excessDay, gameDelta);
    }

    /**
     * Computes a fair, non-cheating restoration clamp ONLY for sudden single-tick loss caused by
     * a detected time-skip or unload burst. During normal ticks this always returns {@code currentValue}.
     *
     * @param prevValue      recorded value immediately before the abnormal jump
     * @param currentValue   value observed right after the abnormal jump
     * @param maxAllowedLoss maximum legitimate loss permitted during a single time-skip/unload transition
     *                       (e.g., 1 step when awake, 0 when sleeping through the night)
     */
    public static int clampSuddenLoss(int prevValue, int currentValue, int maxAllowedLoss, boolean abnormalEvent) {
        if (!abnormalEvent || currentValue >= prevValue) {
            return currentValue;
        }
        int floor = Math.max(0, prevValue - Math.max(0, maxAllowedLoss));
        return Math.max(currentValue, floor);
    }

    /**
     * Analogous clamp for fatigue/exhaustion where higher values are worse (0 = rested, 20 = collapsed).
     */
    public static int clampSuddenGain(int prevValue, int currentValue, int maxAllowedGain, boolean abnormalEvent) {
        if (!abnormalEvent || currentValue <= prevValue) {
            return currentValue;
        }
        int ceiling = prevValue + Math.max(0, maxAllowedGain);
        return Math.min(currentValue, ceiling);
    }
}
