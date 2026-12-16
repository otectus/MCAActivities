package dev.otectus.mcaactivities.core.lifecycle;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Enforces legal state transitions and lifecycle cleanup/recovery invariants.
 */
public final class ActivityLifecycleMachine {
    private static final Map<ActivityLifecycleState, Set<ActivityLifecycleState>> ALLOWED =
            new EnumMap<>(ActivityLifecycleState.class);

    static {
        ALLOWED.put(ActivityLifecycleState.DISCOVERED, EnumSet.of(
                ActivityLifecycleState.INVITED, ActivityLifecycleState.ACCEPTED,
                ActivityLifecycleState.LOCATION_SELECTED, ActivityLifecycleState.CLOSED));
        ALLOWED.put(ActivityLifecycleState.INVITED, EnumSet.of(
                ActivityLifecycleState.ACCEPTED, ActivityLifecycleState.SCHEDULED,
                ActivityLifecycleState.COMPLETING, ActivityLifecycleState.CLOSED));
        ALLOWED.put(ActivityLifecycleState.ACCEPTED, EnumSet.of(
                ActivityLifecycleState.SCHEDULED, ActivityLifecycleState.LOCATION_SELECTED,
                ActivityLifecycleState.PREPARING, ActivityLifecycleState.COMPLETING, ActivityLifecycleState.CLOSED));
        ALLOWED.put(ActivityLifecycleState.SCHEDULED, EnumSet.of(
                ActivityLifecycleState.LOCATION_SELECTED, ActivityLifecycleState.PREPARING,
                ActivityLifecycleState.COMPLETING, ActivityLifecycleState.CLOSED));
        ALLOWED.put(ActivityLifecycleState.LOCATION_SELECTED, EnumSet.of(
                ActivityLifecycleState.PREPARING, ActivityLifecycleState.TRAVELING,
                ActivityLifecycleState.INITIATING, ActivityLifecycleState.COMPLETING, ActivityLifecycleState.CLOSED));
        ALLOWED.put(ActivityLifecycleState.PREPARING, EnumSet.of(
                ActivityLifecycleState.TRAVELING, ActivityLifecycleState.INITIATING,
                ActivityLifecycleState.COMPLETING, ActivityLifecycleState.CLOSED));
        ALLOWED.put(ActivityLifecycleState.TRAVELING, EnumSet.of(
                ActivityLifecycleState.INITIATING, ActivityLifecycleState.ACTIVE,
                ActivityLifecycleState.COMPLETING, ActivityLifecycleState.CLOSED));
        ALLOWED.put(ActivityLifecycleState.INITIATING, EnumSet.of(
                ActivityLifecycleState.ACTIVE, ActivityLifecycleState.COMPLETING, ActivityLifecycleState.CLOSED));
        ALLOWED.put(ActivityLifecycleState.ACTIVE, EnumSet.of(
                ActivityLifecycleState.COMPLETING, ActivityLifecycleState.CONSEQUENCES_APPLIED, ActivityLifecycleState.CLOSED));
        ALLOWED.put(ActivityLifecycleState.COMPLETING, EnumSet.of(
                ActivityLifecycleState.CONSEQUENCES_APPLIED, ActivityLifecycleState.CLOSED));
        ALLOWED.put(ActivityLifecycleState.CONSEQUENCES_APPLIED, EnumSet.of(
                ActivityLifecycleState.CLOSED));
        ALLOWED.put(ActivityLifecycleState.CLOSED, EnumSet.noneOf(ActivityLifecycleState.class));
    }

    private ActivityLifecycleMachine() {}

    public static boolean canTransition(ActivityLifecycleState from, ActivityLifecycleState to) {
        if (from == to) {
            return true;
        }
        return ALLOWED.getOrDefault(from, Set.of()).contains(to);
    }

    public static void transition(ActivityInstanceState instance, ActivityLifecycleState next, long worldTick) {
        ActivityLifecycleState current = instance.getLifecycleState();
        if (!canTransition(current, next)) {
            throw new IllegalStateException("Illegal activity lifecycle transition " + current + " -> " + next
                    + " for " + instance.getDefinitionId());
        }
        instance.setLifecycleState(next);
        instance.setLastActiveTick(worldTick);
        if (next == ActivityLifecycleState.ACTIVE && instance.getStartedTick() < 0L) {
            instance.setStartedTick(worldTick);
        }
        if (next == ActivityLifecycleState.CLOSED && instance.getEndedTick() < 0L) {
            instance.setEndedTick(worldTick);
        }
    }

    public static boolean finish(ActivityInstanceState instance, ActivityOutcome outcome,
                                 String reason, long worldTick) {
        if (instance.getLifecycleState() == ActivityLifecycleState.CLOSED) {
            return false;
        }
        instance.setOutcome(outcome);
        if (reason != null && !reason.isBlank()) {
            instance.setInterruptionReason(reason);
        }
        if (instance.getLifecycleState() != ActivityLifecycleState.COMPLETING
                && instance.getLifecycleState() != ActivityLifecycleState.CONSEQUENCES_APPLIED) {
            transition(instance, ActivityLifecycleState.COMPLETING, worldTick);
        }
        return true;
    }

    public static boolean markConsequencesAppliedIdempotent(ActivityInstanceState instance, long worldTick) {
        if (instance.isConsequencesApplied()) {
            return false;
        }
        instance.markConsequencesApplied();
        if (canTransition(instance.getLifecycleState(), ActivityLifecycleState.CONSEQUENCES_APPLIED)) {
            transition(instance, ActivityLifecycleState.CONSEQUENCES_APPLIED, worldTick);
        }
        return true;
    }

    public static void close(ActivityInstanceState instance, long worldTick) {
        if (instance.getLifecycleState() == ActivityLifecycleState.CLOSED) {
            return;
        }
        if (instance.getOutcome() == ActivityOutcome.NONE) {
            instance.setOutcome(ActivityOutcome.CANCELED);
        }
        instance.setLifecycleState(ActivityLifecycleState.CLOSED);
        instance.setEndedTick(worldTick);
        instance.setLastActiveTick(worldTick);
    }

    /**
     * Evaluates what should happen to a saved instance on server restart.
     */
    public static RecoveryDecision evaluateRecovery(ActivityInstanceState instance,
                                                    boolean definitionExists,
                                                    boolean locationLoadedAndValid,
                                                    boolean hasMinimumParticipants) {
        if (instance.getLifecycleState() == ActivityLifecycleState.CLOSED) {
            return RecoveryDecision.DROP;
        }
        if (!definitionExists) {
            return RecoveryDecision.CANCEL_MISSING_DEFINITION;
        }
        if (instance.getPersistencePolicy() == PersistencePolicy.TERMINATE_CLEANLY) {
            return RecoveryDecision.TERMINATE_CLEANLY;
        }
        if (instance.getPersistencePolicy() == PersistencePolicy.CANCEL_INVITATION
                && instance.getLifecycleState().isPreStart()) {
            return hasMinimumParticipants ? RecoveryDecision.RESUME : RecoveryDecision.CANCEL_INVALID;
        }
        if (!locationLoadedAndValid || !hasMinimumParticipants) {
            return RecoveryDecision.TERMINATE_CLEANLY;
        }
        return RecoveryDecision.RESUME;
    }

    public enum RecoveryDecision {
        RESUME,
        TERMINATE_CLEANLY,
        CANCEL_INVALID,
        CANCEL_MISSING_DEFINITION,
        DROP
    }
}
