package dev.otectus.mcaactivities.core.lifecycle;

public enum ParticipantRole {
    ORGANIZER,
    HOST,
    PARTICIPANT,
    SPECTATOR;

    public boolean countsTowardCapacity() {
        return this != SPECTATOR;
    }
}
