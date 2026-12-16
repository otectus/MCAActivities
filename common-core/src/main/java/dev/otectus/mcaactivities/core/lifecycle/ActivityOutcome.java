package dev.otectus.mcaactivities.core.lifecycle;

/**
 * Distinct terminal or deferral outcomes for an activity or invitation.
 * Recreational interruptions are explicitly separate from quest failures.
 */
public enum ActivityOutcome {
    NONE(false, false),
    COMPLETED(true, true),
    INTERRUPTED(true, false),
    CANCELED(true, false),
    EXPIRED(true, false),
    FAILED(true, false),
    POSTPONED(false, false),
    WITHDRAWN(true, false);

    private final boolean terminal;
    private final boolean positive;

    ActivityOutcome(boolean terminal, boolean positive) {
        this.terminal = terminal;
        this.positive = positive;
    }

    public boolean isTerminal() {
        return terminal;
    }

    public boolean isPositive() {
        return positive;
    }
}
