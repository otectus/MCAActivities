package dev.otectus.mcaactivities.core.lifecycle;

public enum InvitationState {
    PENDING,
    ACCEPTED,
    DECLINED,
    POSTPONED,
    CANCELED,
    EXPIRED,
    CONSUMED;

    public boolean isOpen() {
        return this == PENDING || this == ACCEPTED || this == POSTPONED;
    }
}
