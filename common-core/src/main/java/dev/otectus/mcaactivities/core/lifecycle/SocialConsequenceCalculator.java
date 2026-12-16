package dev.otectus.mcaactivities.core.lifecycle;

/**
 * Anti-farming social consequence calculator.
 * Ensures casual declines and game losses do not punish friendships, and rapid spam yields zero gains.
 */
public final class SocialConsequenceCalculator {
    private SocialConsequenceCalculator() {}

    public record OutcomeInput(
            ActivityDefinitionSpec spec,
            ActivityOutcome outcome,
            int activeTicks,
            int priorSharedCountToday,
            int existingHearts,
            NpcPreferenceProfile profile,
            boolean weatherIdeal,
            boolean interruptedByDanger,
            boolean gameCompletedFairly
    ) {}

    public record SocialDelta(
            double enjoyment,
            int mcaHeartDelta,
            int mcaMoodDelta,
            int conversationsWarmthDelta,
            int conversationsTrustDelta,
            int conversationsFamiliarityDelta,
            double significanceScore,
            boolean qualifiesForMemory,
            boolean shouldConsolidateRecurring
    ) {
        public static final SocialDelta NONE = new SocialDelta(0.0, 0, 0, 0, 0, 0, 0.0, false, false);
    }

    public static SocialDelta compute(OutcomeInput input) {
        ActivityDefinitionSpec spec = input.spec();
        if (input.outcome() == ActivityOutcome.NONE
                || input.outcome() == ActivityOutcome.CANCELED
                || input.outcome() == ActivityOutcome.EXPIRED
                || input.outcome() == ActivityOutcome.FAILED
                || input.outcome() == ActivityOutcome.POSTPONED) {
            return SocialDelta.NONE;
        }

        // Minimum participation check prevents immediate start-and-stop farming exploits.
        boolean metDuration = input.activeTicks() >= spec.minMeaningfulTicks() || input.gameCompletedFairly();
        if (!metDuration && input.outcome() != ActivityOutcome.COMPLETED) {
            return SocialDelta.NONE;
        }
        if (input.outcome() == ActivityOutcome.WITHDRAWN && input.activeTicks() < spec.minMeaningfulTicks()) {
            return SocialDelta.NONE;
        }

        double prefScore = input.profile().scoreActivity(spec);
        double durationFactor = Math.min(1.0, (double) Math.max(1, input.activeTicks()) / spec.expectedDurationTicks());
        double repetitionDamping = switch (Math.max(0, input.priorSharedCountToday())) {
            case 0 -> 1.0;
            case 1 -> 0.5;
            case 2 -> 0.2;
            default -> 0.0; // Strictly capped per day to prevent relationship spam
        };

        double relBonus = Math.min(0.15, Math.max(0.0, input.existingHearts() / 500.0));
        double weatherBonus = input.weatherIdeal() ? 0.08 : -0.08;
        double interruptionPenalty = input.interruptedByDanger() ? -0.15 : 0.0;

        double enjoyment = clamp(
                (prefScore * 0.65) + (durationFactor * 0.25) + relBonus + weatherBonus + interruptionPenalty,
                0.15, 1.0);

        if (repetitionDamping == 0.0) {
            return new SocialDelta(enjoyment, 0, 0, 0, 0, 0, 0.1, false, false);
        }

        double rawWeight = spec.relationshipWeight() * durationFactor * (0.6 + enjoyment * 0.6) * repetitionDamping;
        int heartDelta = metDuration ? Math.max(0, Math.min(6, (int) Math.round(rawWeight * 3.0))) : 0;
        int moodDelta = metDuration ? Math.max(0, Math.min(5, (int) Math.round(enjoyment * 4.0 * repetitionDamping))) : 0;

        int familiarity = metDuration ? Math.max(1, (int) Math.round(3.0 * repetitionDamping)) : 0;
        int warmth = metDuration ? Math.max(0, (int) Math.round(4.0 * enjoyment * repetitionDamping)) : 0;
        int trust = (metDuration && enjoyment >= 0.55) ? Math.max(0, (int) Math.round(2.0 * repetitionDamping)) : 0;

        double significance = clamp(
                spec.memorySignificance() * durationFactor * (0.7 + enjoyment * 0.4) * (input.priorSharedCountToday() == 0 ? 1.0 : 0.4),
                0.0, 1.0);

        int priorTotal = input.profile().getActivityCountsView().getOrDefault(spec.id(), 0);
        boolean firstTime = priorTotal == 0;
        boolean qualifiesMemory = metDuration && (firstTime || significance >= 0.55);
        boolean consolidate = !firstTime && priorTotal >= 2;

        return new SocialDelta(enjoyment, heartDelta, moodDelta, warmth, trust, familiarity,
                significance, qualifiesMemory, consolidate);
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
