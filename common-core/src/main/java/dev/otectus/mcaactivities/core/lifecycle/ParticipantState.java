package dev.otectus.mcaactivities.core.lifecycle;

public enum ParticipantState {
    INVITED,
    ACCEPTED,
    TRAVELING,
    ARRIVED,
    ACTIVE,
    WITHDRAWN,
    DECLINED;

    public boolean isCommitted() {
        return this == ACCEPTED || this == TRAVELING || this == ARRIVED || this == ACTIVE;
    }

    public boolean isPresent() {
        return this == ARRIVED || this == ACTIVE;
    }
}
