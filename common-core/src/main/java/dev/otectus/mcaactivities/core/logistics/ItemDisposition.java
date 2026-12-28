package dev.otectus.mcaactivities.core.logistics;

/**
 * Planned server-authoritative handling disposition for a collected or candidate item stack.
 */
public enum ItemDisposition {
    /** Do not collect this drop (blacklisted, protected by player proximity/grace/ownership, etc.). */
    IGNORE,
    /** Keep briefly for personal survival or immediate profession need (respecting ration caps). */
    KEEP_FOR_SELF,
    /** Deliver to the best-scoring accessible storage container (or safe overflow storage). */
    STORE,
    /** Deposit surplus organic material into an accessible composter when reserves are healthy. */
    COMPOST,
    /** Deliver ONLY explicitly recognized worthless waste to an explicitly designated disposal receptacle. */
    DISPOSE
}
