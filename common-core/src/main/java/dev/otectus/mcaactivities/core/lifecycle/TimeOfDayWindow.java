package dev.otectus.mcaactivities.core.lifecycle;

public enum TimeOfDayWindow {
    ANY,
    SUNRISE,
    MORNING,
    AFTERNOON,
    SUNSET,
    EVENING,
    NIGHT;

    /**
     * Checks Minecraft dayTime (0..23999) against this preferred window.
     */
    public boolean matchesWorldTime(long dayTime) {
        long t = Math.floorMod(dayTime, 24000L);
        return switch (this) {
            case ANY -> true;
            case SUNRISE -> t >= 22800L || t <= 1200L;
            case MORNING -> t >= 0L && t < 6000L;
            case AFTERNOON -> t >= 6000L && t < 11500L;
            case SUNSET -> t >= 11500L && t <= 13500L;
            case EVENING -> t >= 11500L && t < 16500L;
            case NIGHT -> t >= 13000L && t < 23000L;
        };
    }
}
