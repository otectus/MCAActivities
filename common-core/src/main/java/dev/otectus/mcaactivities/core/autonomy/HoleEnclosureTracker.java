package dev.otectus.mcaactivities.core.autonomy;

/**
 * Detects accidental entrapment in pits, terrain depressions, and unintended enclosures while
 * strictly distinguishing accidental traps from intentional confinement (prisons, jail cells,
 * locked doors, restricted areas, or authoritative Stay commands).
 */
public final class HoleEnclosureTracker {
    public static final int TICKS_ATTEMPT_ESCAPE = 20;     // 1s: attempt jump/climb/nav out
    public static final int TICKS_VALIDATED_RECOVERY = 80; // 4s: recover if conventional escape impossible

    public enum Action {
        NONE,
        ATTEMPT_CONVENTIONAL_ESCAPE,
        VALIDATED_ESCAPE_REPOSITION
    }

    /**
     * Signals describing whether an entity's enclosure is intentional confinement rather than an accidental pit.
     */
    public record ConfinementSignals(
            boolean detainedOrImprisoned,
            boolean stayCommandActive,
            boolean insidePrisonOrCellStructure,
            boolean enclosedByIronOrLockedBarriers,
            boolean insideRestrictedPrivateRoom
    ) {
        public static ConfinementSignals none() {
            return new ConfinementSignals(false, false, false, false, false);
        }

        public boolean isIntentionallyConfined() {
            return detainedOrImprisoned
                    || stayCommandActive
                    || insidePrisonOrCellStructure
                    || enclosedByIronOrLockedBarriers
                    || insideRestrictedPrivateRoom;
        }
    }

    private int trappedTicks;
    private long lastRecoveryTick = Long.MIN_VALUE;
    private int totalEscapes;

    public int trappedTicks() {
        return trappedTicks;
    }

    public int totalEscapes() {
        return totalEscapes;
    }

    public void reset() {
        trappedTicks = 0;
    }

    /**
     * Evaluates entrapment state.
     *
     * @param surroundedOrDepressed   true if villager is in a pit/depression or enclosed space with blocked horizontal exits
     * @param conventionalExitExists  true if a valid climb/stair/jump/walk path out exists
     * @param intentionallyStationary true if sleeping, sitting, conversing, or legitimately working in place
     * @param confinement             signals identifying prisons, jails, locked cells, or Stay orders
     * @param gameTime                current world gameTime
     * @param dtTicks                 ticks since last check
     */
    public Action update(boolean surroundedOrDepressed,
                         boolean conventionalExitExists,
                         boolean intentionallyStationary,
                         ConfinementSignals confinement,
                         long gameTime,
                         int dtTicks) {
        if (!surroundedOrDepressed || intentionallyStationary) {
            trappedTicks = 0;
            return Action.NONE;
        }

        // Strict security/gameplay boundary: NEVER escape intentional confinement!
        if (confinement != null && confinement.isIntentionallyConfined()) {
            trappedTicks = 0;
            return Action.NONE;
        }

        trappedTicks += Math.max(1, dtTicks);

        if (conventionalExitExists) {
            if (trappedTicks >= TICKS_ATTEMPT_ESCAPE && trappedTicks % 20 < Math.max(1, dtTicks)) {
                return Action.ATTEMPT_CONVENTIONAL_ESCAPE;
            }
            return Action.NONE;
        }

        // No conventional exit exists: attempt jump/climb briefly first, then recover to validated safe spot.
        if (trappedTicks >= TICKS_VALIDATED_RECOVERY) {
            if (lastRecoveryTick == Long.MIN_VALUE || gameTime - lastRecoveryTick >= 100L) {
                lastRecoveryTick = gameTime;
                trappedTicks = 0;
                totalEscapes++;
                return Action.VALIDATED_ESCAPE_REPOSITION;
            }
            return Action.NONE;
        }

        if (trappedTicks >= TICKS_ATTEMPT_ESCAPE && trappedTicks % 20 < Math.max(1, dtTicks)) {
            return Action.ATTEMPT_CONVENTIONAL_ESCAPE;
        }
        return Action.NONE;
    }
}
