package dev.otectus.mcaactivities.core.lifecycle;

/**
 * Explicit persistence recovery behavior applied when reloading a world save.
 */
public enum PersistencePolicy {
    /** Reattach and continue active state if location and participants remain valid (e.g., Chess/Dice matches). */
    RESUME,
    /** Safely release participants and finalize cleanly on restart (e.g., walks, campfire/tavern gatherings). */
    TERMINATE_CLEANLY,
    /** Keep valid future invitations alive until expiration; cancel if obsolete or participants missing. */
    CANCEL_INVITATION
}
