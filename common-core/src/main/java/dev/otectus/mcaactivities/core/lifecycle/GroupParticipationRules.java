package dev.otectus.mcaactivities.core.lifecycle;

/**
 * Pure-Java validation helpers for group capacity, arrival thresholds, and departure survival.
 */
public final class GroupParticipationRules {
    private GroupParticipationRules() {}

    public static boolean canJoin(ActivityDefinitionSpec spec, ActivityInstanceState state, ParticipantRole role) {
        return canJoin(spec, state, role, spec.maxParticipants());
    }

    public static boolean canJoin(ActivityDefinitionSpec spec, ActivityInstanceState state, ParticipantRole role,
                                  int globalMaxGroupSize) {
        if (state.getLifecycleState() == ActivityLifecycleState.CLOSED
                || state.getLifecycleState() == ActivityLifecycleState.COMPLETING
                || state.getLifecycleState() == ActivityLifecycleState.CONSEQUENCES_APPLIED) {
            return false;
        }
        if (!role.countsTowardCapacity()) {
            return true;
        }
        int effectiveMax = Math.max(spec.minParticipants(), Math.min(spec.maxParticipants(), Math.max(1, globalMaxGroupSize)));
        return state.countActiveOrCommittedNonSpectators() < effectiveMax;
    }

    public static boolean canStartWithArrivals(ActivityDefinitionSpec spec, ActivityInstanceState state) {
        int arrived = state.countArrivedOrActiveNonSpectators();
        if (spec.requiresFixedParticipants()) {
            int committed = state.countActiveOrCommittedNonSpectators();
            return arrived >= spec.minParticipants() && arrived >= committed;
        }
        return arrived >= spec.minParticipants();
    }

    public static boolean survivesDeparture(ActivityDefinitionSpec spec, ActivityInstanceState state) {
        int remaining = state.countActiveOrCommittedNonSpectators();
        if (spec.requiresFixedParticipants()) {
            return remaining >= spec.minParticipants();
        }
        return remaining >= spec.minParticipants();
    }

    public static boolean allowsAutonomousSettlementActivity(int activeSettlementActivities,
                                                           int maxSettlementActivities,
                                                           int activeAutonomousNpcsInSettlement,
                                                           int totalKnownResidents,
                                                           double maxPopulationFraction) {
        if (activeSettlementActivities >= maxSettlementActivities) {
            return false;
        }
        if (totalKnownResidents <= 0) {
            return true;
        }
        int cap = Math.max(2, (int) Math.floor(totalKnownResidents * maxPopulationFraction));
        return activeAutonomousNpcsInSettlement < cap;
    }
}
