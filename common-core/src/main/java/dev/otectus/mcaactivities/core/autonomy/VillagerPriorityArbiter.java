package dev.otectus.mcaactivities.core.autonomy;

/**
 * Context-aware behavioral priority arbitrator with hysteresis and anti-oscillation guarantees.
 * Evaluates a villager's complete situation into a single coherent {@link VillagerPriorityTier}
 * while preventing rapid task thrashing and contradictory goals.
 */
public final class VillagerPriorityArbiter {

    /**
     * Immutable snapshot of a villager's current context for one arbitration step.
     */
    public record Context(
            boolean imminentDrowningOrHazard,
            boolean externallyControlledOrDetained,
            boolean inCombatOrPanic,
            boolean stayCommandActive,
            boolean followingOrConversingOrChore,
            boolean criticalSurvivalNeed,
            boolean needsEmergencyShelter,
            boolean proactiveSurvivalNeed,
            boolean assignedShortageDuty,
            boolean duskOrScheduledRest,
            boolean nocturnalOrNightDuty,
            boolean hasProfessionWork,
            boolean canCaregiveDependent,
            boolean hasSettlementMaintenance,
            boolean inSocialOrRecreation
    ) {
        /** Backward-compatible 14-argument constructor defaulting settlement maintenance to false. */
        public Context(
                boolean imminentDrowningOrHazard,
                boolean externallyControlledOrDetained,
                boolean inCombatOrPanic,
                boolean stayCommandActive,
                boolean followingOrConversingOrChore,
                boolean criticalSurvivalNeed,
                boolean needsEmergencyShelter,
                boolean proactiveSurvivalNeed,
                boolean assignedShortageDuty,
                boolean duskOrScheduledRest,
                boolean nocturnalOrNightDuty,
                boolean hasProfessionWork,
                boolean canCaregiveDependent,
                boolean inSocialOrRecreation
        ) {
            this(imminentDrowningOrHazard, externallyControlledOrDetained, inCombatOrPanic,
                    stayCommandActive, followingOrConversingOrChore, criticalSurvivalNeed,
                    needsEmergencyShelter, proactiveSurvivalNeed, assignedShortageDuty,
                    duskOrScheduledRest, nocturnalOrNightDuty, hasProfessionWork,
                    canCaregiveDependent, false, inSocialOrRecreation);
        }

        public static Context idle() {
            return new Context(false, false, false, false, false, false, false, false,
                    false, false, false, false, false, false, false);
        }
    }

    public record Decision(
            VillagerPriorityTier tier,
            boolean switched,
            String reason
    ) {}

    private VillagerPriorityTier currentTier = VillagerPriorityTier.IDLE;
    private long committedSinceTick = Long.MIN_VALUE;
    private int recentSwitches = 0;
    private long switchWindowStartTick = Long.MIN_VALUE;

    /** Maximum voluntary (non-hard-interrupt) switches allowed per 200-tick (10s) window. */
    private static final int MAX_VOLUNTARY_SWITCHES_PER_WINDOW = 3;
    private static final long SWITCH_WINDOW_TICKS = 200L;

    public VillagerPriorityTier currentTier() {
        return currentTier;
    }

    public long committedSinceTick() {
        return committedSinceTick;
    }

    public int recentSwitches() {
        return recentSwitches;
    }

    public void reset() {
        currentTier = VillagerPriorityTier.IDLE;
        committedSinceTick = Long.MIN_VALUE;
        recentSwitches = 0;
        switchWindowStartTick = Long.MIN_VALUE;
    }

    /**
     * Computes the desired highest-priority tier purely from {@code ctx} without hysteresis.
     */
    public static VillagerPriorityTier evaluateRaw(Context ctx) {
        if (ctx == null) {
            return VillagerPriorityTier.IDLE;
        }
        if (ctx.imminentDrowningOrHazard()) {
            return VillagerPriorityTier.IMMINENT_ENVIRONMENTAL_DANGER;
        }
        if (ctx.externallyControlledOrDetained()) {
            return VillagerPriorityTier.EXTERNALLY_CONTROLLED;
        }
        if (ctx.inCombatOrPanic()) {
            return VillagerPriorityTier.COMBAT_OR_PANIC;
        }
        if (ctx.stayCommandActive()) {
            return VillagerPriorityTier.AUTHORITATIVE_STAY;
        }
        if (ctx.followingOrConversingOrChore()) {
            return VillagerPriorityTier.PLAYER_DIRECTED;
        }
        if (ctx.criticalSurvivalNeed()) {
            return VillagerPriorityTier.CRITICAL_SURVIVAL;
        }
        if (ctx.needsEmergencyShelter() && !ctx.nocturnalOrNightDuty()) {
            return VillagerPriorityTier.EMERGENCY_SHELTER;
        }
        if (ctx.proactiveSurvivalNeed()) {
            return VillagerPriorityTier.PROACTIVE_SURVIVAL;
        }
        if (ctx.assignedShortageDuty()) {
            return VillagerPriorityTier.SETTLEMENT_SHORTAGE_DUTY;
        }
        if (ctx.duskOrScheduledRest() && !ctx.nocturnalOrNightDuty()) {
            return VillagerPriorityTier.SCHEDULED_REST_OR_RETURN_HOME;
        }
        if (ctx.hasProfessionWork()) {
            return VillagerPriorityTier.PROFESSION_WORK;
        }
        if (ctx.canCaregiveDependent()) {
            return VillagerPriorityTier.CAREGIVING;
        }
        if (ctx.hasSettlementMaintenance()) {
            return VillagerPriorityTier.SETTLEMENT_MAINTENANCE;
        }
        if (ctx.inSocialOrRecreation()) {
            return VillagerPriorityTier.SOCIAL_AND_RECREATION;
        }
        return VillagerPriorityTier.IDLE;
    }

    /**
     * Arbitrates the next behavioral tier applying commitment hysteresis and anti-oscillation damping.
     */
    public Decision arbitrate(Context ctx, long gameTime) {
        VillagerPriorityTier desired = evaluateRaw(ctx);

        if (switchWindowStartTick == Long.MIN_VALUE || gameTime - switchWindowStartTick >= SWITCH_WINDOW_TICKS) {
            switchWindowStartTick = gameTime;
            recentSwitches = 0;
        }

        if (committedSinceTick == Long.MIN_VALUE) {
            currentTier = desired;
            committedSinceTick = gameTime;
            return new Decision(currentTier, false, "initial");
        }

        if (desired == currentTier) {
            return new Decision(currentTier, false, "steady");
        }

        // Hard-interrupt tiers (drowning/fire, detention, combat/panic, Stay, player Follow/conversation)
        // or leaving a hard-interrupt tier that is no longer active always transition immediately.
        if (desired.isHardInterrupt() || currentTier.isHardInterrupt()) {
            return commit(desired, gameTime, desired.outranks(currentTier) ? "hard_preempt" : "hard_cleared");
        }

        // Critical survival immediately preempts work, rest, caregiving, recreation, and idle.
        if (desired == VillagerPriorityTier.CRITICAL_SURVIVAL && desired.outranks(currentTier)) {
            return commit(desired, gameTime, "critical_survival");
        }

        long elapsed = Math.max(0L, gameTime - committedSinceTick);

        // If the current tier's condition is still active, enforce minimum commitment window
        // before switching to a lower-priority tier, and damp rapid horizontal/adjacent thrashing.
        boolean currentStillRequested = isTierConditionActive(currentTier, ctx);
        if (currentStillRequested && !desired.outranks(currentTier) && elapsed < currentTier.minCommitmentTicks()) {
            return new Decision(currentTier, false, "hysteresis_hold");
        }

        // Anti-oscillation guard for voluntary transitions among mid/low tiers
        if (currentStillRequested && recentSwitches >= MAX_VOLUNTARY_SWITCHES_PER_WINDOW
                && desired.rank() >= VillagerPriorityTier.PROACTIVE_SURVIVAL.rank()) {
            return new Decision(currentTier, false, "anti_oscillation_hold");
        }

        // Higher-priority non-hard tier may preempt after a short stabilization delay (20t) unless current is IDLE.
        if (desired.outranks(currentTier)) {
            if (currentTier == VillagerPriorityTier.IDLE || !currentStillRequested || elapsed >= 20L) {
                recentSwitches++;
                return commit(desired, gameTime, "priority_upgrade");
            }
            return new Decision(currentTier, false, "upgrade_debounce");
        }

        // Stepping down once higher-priority need/condition clears
        if (!currentStillRequested || elapsed >= currentTier.minCommitmentTicks()) {
            recentSwitches++;
            return commit(desired, gameTime, "completed_or_stepdown");
        }

        return new Decision(currentTier, false, "hold");
    }

    private Decision commit(VillagerPriorityTier next, long gameTime, String reason) {
        this.currentTier = next;
        this.committedSinceTick = gameTime;
        return new Decision(next, true, reason);
    }

    private static boolean isTierConditionActive(VillagerPriorityTier tier, Context ctx) {
        if (ctx == null) return false;
        return switch (tier) {
            case IMMINENT_ENVIRONMENTAL_DANGER -> ctx.imminentDrowningOrHazard();
            case EXTERNALLY_CONTROLLED -> ctx.externallyControlledOrDetained();
            case COMBAT_OR_PANIC -> ctx.inCombatOrPanic();
            case AUTHORITATIVE_STAY -> ctx.stayCommandActive();
            case PLAYER_DIRECTED -> ctx.followingOrConversingOrChore();
            case CRITICAL_SURVIVAL -> ctx.criticalSurvivalNeed();
            case EMERGENCY_SHELTER -> ctx.needsEmergencyShelter() && !ctx.nocturnalOrNightDuty();
            case PROACTIVE_SURVIVAL -> ctx.proactiveSurvivalNeed();
            case SETTLEMENT_SHORTAGE_DUTY -> ctx.assignedShortageDuty();
            case SCHEDULED_REST_OR_RETURN_HOME -> ctx.duskOrScheduledRest() && !ctx.nocturnalOrNightDuty();
            case PROFESSION_WORK -> ctx.hasProfessionWork();
            case CAREGIVING -> ctx.canCaregiveDependent();
            case SETTLEMENT_MAINTENANCE -> ctx.hasSettlementMaintenance();
            case SOCIAL_AND_RECREATION -> ctx.inSocialOrRecreation();
            case IDLE -> true;
        };
    }
}
