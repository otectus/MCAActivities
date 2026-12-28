package dev.otectus.mcaactivities.core.autonomy;

/**
 * Escalating unintentional water entrapment & drowning survival tracker.
 *
 * <p>Exact recovery timeline (20 ticks = 1 second):
 * <ul>
 *   <li>Imminent drowning ({@code airSupply <= 60} or submerged with low air): immediate {@link Action#DROWNING_EMERGENCY_RESCUE}</li>
 *   <li>60 ticks (3s) unintentionally stranded in water: {@link Action#SEEK_SHORELINE}</li>
 *   <li>200 ticks (10s) unsuccessful water escape: {@link Action#REPOSITION_DRY_LAND}</li>
 * </ul>
 */
public final class WaterRecoveryTracker {
    public static final int TICKS_SEEK_SHORELINE = 60;       // 3 seconds
    public static final int TICKS_REPOSITION_DRY_LAND = 200; // 10 seconds
    public static final int DROWNING_CRITICAL_AIR = 60;      // 3 seconds of air remaining (max 300)
    public static final int DROWNING_SUBMERGED_AIR = 120;    // 6 seconds while fully underwater

    public enum Action {
        NONE,
        SEEK_SHORELINE,
        REPOSITION_DRY_LAND,
        DROWNING_EMERGENCY_RESCUE
    }

    private int waterTicks;
    private boolean shorelineRequested;
    private long lastRescueTick = Long.MIN_VALUE;
    private int totalWaterRescues;

    public int waterTicks() {
        return waterTicks;
    }

    public int totalWaterRescues() {
        return totalWaterRescues;
    }

    public void reset() {
        waterTicks = 0;
        shorelineRequested = false;
    }

    /**
     * Updates water entrapment state.
     *
     * @param inWater            true when entity is immersed in water
     * @param underWater         true when entity's eyes are submerged in water
     * @param airSupply          current air ticks (vanilla max = 300)
     * @param intentionalOrExempt true when villager is aquatic, intentionally boating/swimming,
     *                            or intentionally confined where repositioning is prohibited
     * @param canRepositionSafely true when not detained/confined/staying
     * @param gameTime           current world gameTime
     * @param dtTicks            ticks elapsed since last update (&gt;= 1)
     */
    public Action update(boolean inWater,
                         boolean underWater,
                         int airSupply,
                         boolean intentionalOrExempt,
                         boolean canRepositionSafely,
                         long gameTime,
                         int dtTicks) {
        if (!inWater && !underWater) {
            reset();
            return Action.NONE;
        }

        // Imminent drowning always takes top priority unless villager is genuinely aquatic/water-breathing.
        if (!intentionalOrExempt && (airSupply <= DROWNING_CRITICAL_AIR
                || (underWater && airSupply <= DROWNING_SUBMERGED_AIR))) {
            if (lastRescueTick == Long.MIN_VALUE || gameTime - lastRescueTick >= 20L) {
                lastRescueTick = gameTime;
                totalWaterRescues++;
                return Action.DROWNING_EMERGENCY_RESCUE;
            }
            return Action.NONE;
        }

        if (intentionalOrExempt) {
            reset();
            return Action.NONE;
        }

        waterTicks += Math.max(1, dtTicks);

        if (waterTicks >= TICKS_REPOSITION_DRY_LAND && canRepositionSafely) {
            if (lastRescueTick == Long.MIN_VALUE || gameTime - lastRescueTick >= 60L) {
                lastRescueTick = gameTime;
                waterTicks = 0;
                shorelineRequested = false;
                totalWaterRescues++;
                return Action.REPOSITION_DRY_LAND;
            }
            return Action.NONE;
        }

        if (waterTicks >= TICKS_SEEK_SHORELINE && (!shorelineRequested || waterTicks % 40 < Math.max(1, dtTicks))) {
            shorelineRequested = true;
            return Action.SEEK_SHORELINE;
        }

        return Action.NONE;
    }
}
