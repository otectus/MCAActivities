package dev.otectus.mcaactivities.core.lifecycle;

/**
 * Explicit twelve-stage lifecycle for every runtime activity instance.
 */
public enum ActivityLifecycleState {
    DISCOVERED,
    INVITED,
    ACCEPTED,
    SCHEDULED,
    LOCATION_SELECTED,
    PREPARING,
    TRAVELING,
    INITIATING,
    ACTIVE,
    COMPLETING,
    CONSEQUENCES_APPLIED,
    CLOSED;

    public boolean isTerminal() {
        return this == CLOSED;
    }

    public boolean isActiveOrAssembling() {
        return this == LOCATION_SELECTED
                || this == PREPARING
                || this == TRAVELING
                || this == INITIATING
                || this == ACTIVE;
    }

    public boolean isPreStart() {
        return ordinal() < ACTIVE.ordinal();
    }
}
