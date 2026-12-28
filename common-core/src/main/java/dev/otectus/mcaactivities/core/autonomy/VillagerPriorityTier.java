package dev.otectus.mcaactivities.core.autonomy;

/**
 * Coherent, strictly ordered behavioral priority tiers for autonomous villagers.
 * Lower {@link #rank()} values indicate higher urgency and preempt lower-urgency tiers.
 */
public enum VillagerPriorityTier {
    /** Immediate life-threatening hazard: drowning, fire, lava, suffocation. */
    IMMINENT_ENVIRONMENTAL_DANGER(0, 10, true),
    /** External authoritative lease: custody/detention, imprisonment, military duty, quest escort. */
    EXTERNALLY_CONTROLLED(1, 20, true),
    /** Active combat, hurt/panic, grieving, or immediate hostile threat. */
    COMBAT_OR_PANIC(2, 40, true),
    /** Explicit player Stay order — authoritative over autonomous wandering, home-seeking, and scheduling. */
    AUTHORITATIVE_STAY(3, 20, true),
    /** Explicit player interaction: Follow order, active conversation, or player-assigned chore. */
    PLAYER_DIRECTED(4, 30, true),
    /** Critical survival needs: starving, severely dehydrated, collapsed/exhausted, critical health. */
    CRITICAL_SURVIVAL(5, 80, false),
    /** Urgent shelter seeking during thunderstorms, unsafe nights without bed access, or settlement crisis. */
    EMERGENCY_SHELTER(6, 60, false),
    /** Proactive survival: eating, drinking, or resting before hitting slowness/collapse thresholds. */
    PROACTIVE_SURVIVAL(7, 80, false),
    /** Settlement-level shortage response: gathering crops, fetching/purifying water, cooking, resupply. */
    SETTLEMENT_SHORTAGE_DUTY(8, 120, false),
    /** Scheduled dusk return-home and nighttime sleep. */
    SCHEDULED_REST_OR_RETURN_HOME(9, 100, false),
    /** Profession workstations, farming, fishing, cooking, and normal duties. */
    PROFESSION_WORK(10, 100, false),
    /** Assisting hungry, thirsty, injured, collapsed, elderly, or child villagers. */
    CAREGIVING(11, 80, false),
    /** Settlement tidying: collecting abandoned drops, sorting into storage, composting, and waste disposal. */
    SETTLEMENT_MAINTENANCE(12, 80, false),
    /** Voluntary social gatherings, tabletop games, and recreational activities. */
    SOCIAL_AND_RECREATION(13, 120, false),
    /** Default idle / strolling state. */
    IDLE(14, 20, false);

    private final int rank;
    private final int minCommitmentTicks;
    private final boolean hardInterrupt;

    VillagerPriorityTier(int rank, int minCommitmentTicks, boolean hardInterrupt) {
        this.rank = rank;
        this.minCommitmentTicks = minCommitmentTicks;
        this.hardInterrupt = hardInterrupt;
    }

    public int rank() {
        return rank;
    }

    /** Minimum commitment window preventing rapid oscillation between comparable tiers. */
    public int minCommitmentTicks() {
        return minCommitmentTicks;
    }

    /** Whether this tier immediately preempts any lower-priority commitment regardless of hysteresis. */
    public boolean isHardInterrupt() {
        return hardInterrupt;
    }

    public boolean outranks(VillagerPriorityTier other) {
        return other == null || this.rank < other.rank;
    }

    public boolean permitsAutonomousRecreation() {
        return this == SOCIAL_AND_RECREATION || this == IDLE;
    }

    public boolean isSurvivalOrHigher() {
        return this.rank <= PROACTIVE_SURVIVAL.rank;
    }
}
