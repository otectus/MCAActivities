package dev.otectus.mcaactivities.core.lifecycle;

import java.util.List;
import java.util.Optional;

/**
 * Transparent, deterministic-leaning invitation evaluation with clear refusal reasons
 * and constructive alternative suggestions rather than opaque RNG failures.
 */
public final class InvitationEvaluator {
    private InvitationEvaluator() {}

    public record EvaluationContext(
            String ageGroup,
            int hearts,
            boolean isFamily,
            boolean isRomanticOrSpouse,
            boolean inDangerOrCombat,
            boolean isBusyWorking,
            boolean isSleepingHours,
            boolean hasExistingActivityOrCommitment,
            boolean inConversationWithOther,
            boolean restrainedOrHostile,
            boolean hasRequiredEquipment,
            boolean hasValidLocation,
            boolean weatherOk,
            boolean cooldownActive,
            long worldDayTime,
            NpcPreferenceProfile profile
    ) {}

    public enum Decision {
        ACCEPT,
        SUGGEST_LATER_TIME,
        SUGGEST_ALTERNATIVE,
        DECLINE
    }

    public record EvaluationResult(
            Decision decision,
            String reasonKey,
            Optional<String> suggestedAlternativeActivityId,
            Optional<TimeOfDayWindow> suggestedWindow
    ) {}

    public static EvaluationResult evaluate(ActivityDefinitionSpec spec,
                                            EvaluationContext ctx,
                                            List<ActivityDefinitionSpec> allDefinitions) {
        if (!spec.enabled()) {
            return decline("reason.mcaactivities.unavailable");
        }
        if (ctx.restrainedOrHostile()) {
            return decline("reason.mcaactivities.restrained_or_hostile");
        }
        if (ctx.inDangerOrCombat()) {
            return decline("reason.mcaactivities.danger_nearby");
        }
        if (!spec.ageEligibility().isEligible(ctx.ageGroup())) {
            return decline("reason.mcaactivities.age_ineligible");
        }
        if (!spec.relationshipRequirement().satisfies(ctx.hearts(), ctx.isFamily(), ctx.isRomanticOrSpouse())) {
            return decline("reason.mcaactivities.relationship_too_low");
        }
        if (ctx.hasExistingActivityOrCommitment() || ctx.inConversationWithOther()) {
            return later("reason.mcaactivities.existing_commitment", firstWindow(spec));
        }
        if (ctx.isSleepingHours()) {
            return later("reason.mcaactivities.sleeping_hours", TimeOfDayWindow.MORNING);
        }
        if (ctx.isBusyWorking()) {
            return later("reason.mcaactivities.busy_working", TimeOfDayWindow.EVENING);
        }
        if (ctx.cooldownActive()) {
            return decline("reason.mcaactivities.cooldown");
        }
        if (!ctx.weatherOk()) {
            Optional<String> indoorAlt = findAlternative(spec, ctx, allDefinitions, true);
            return indoorAlt.map(alt -> new EvaluationResult(
                            Decision.SUGGEST_ALTERNATIVE, "reason.mcaactivities.bad_weather",
                            Optional.of(alt), Optional.empty()))
                    .orElseGet(() -> later("reason.mcaactivities.bad_weather", TimeOfDayWindow.AFTERNOON));
        }
        if (!ctx.hasValidLocation()) {
            return decline("reason.mcaactivities.no_suitable_location");
        }
        if (!ctx.hasRequiredEquipment()) {
            return decline("reason.mcaactivities.missing_equipment");
        }

        double pref = ctx.profile().scoreActivity(spec);
        boolean timeMatch = spec.isPreferredTime(ctx.worldDayTime());
        if (!timeMatch && pref < 0.70) {
            return later("reason.mcaactivities.wrong_time_of_day", firstWindow(spec));
        }

        // Friendly/family baseline boosts willingness without making uninterested NPCs fake enthusiasm.
        double relationshipBoost = Math.max(-0.15, Math.min(0.25, ctx.hearts() / 400.0));
        double familyBoost = ctx.isFamily() ? 0.12 : 0.0;
        double effective = pref + relationshipBoost + familyBoost;

        if (effective >= 0.42) {
            return new EvaluationResult(Decision.ACCEPT, "reason.mcaactivities.accepted",
                    Optional.empty(), Optional.empty());
        }

        Optional<String> alt = findAlternative(spec, ctx, allDefinitions, false);
        if (alt.isPresent()) {
            return new EvaluationResult(Decision.SUGGEST_ALTERNATIVE, "reason.mcaactivities.low_interest_alt",
                    alt, Optional.empty());
        }
        return decline("reason.mcaactivities.low_interest");
    }

    private static Optional<String> findAlternative(ActivityDefinitionSpec rejected,
                                                    EvaluationContext ctx,
                                                    List<ActivityDefinitionSpec> allDefinitions,
                                                    boolean requireSheltered) {
        if (allDefinitions == null) {
            return Optional.empty();
        }
        String bestId = null;
        double bestScore = 0.48;
        for (ActivityDefinitionSpec cand : allDefinitions) {
            if (!cand.enabled() || cand.id().equals(rejected.id())) {
                continue;
            }
            if (!cand.ageEligibility().isEligible(ctx.ageGroup())) {
                continue;
            }
            if (!cand.relationshipRequirement().satisfies(ctx.hearts(), ctx.isFamily(), ctx.isRomanticOrSpouse())) {
                continue;
            }
            if (requireSheltered && cand.weatherRequirement() == WeatherRequirement.CLEAR) {
                continue;
            }
            if (!cand.isPreferredTime(ctx.worldDayTime())) {
                continue;
            }
            double score = ctx.profile().scoreActivity(cand);
            if (score > bestScore) {
                bestScore = score;
                bestId = cand.id();
            }
        }
        return Optional.ofNullable(bestId);
    }

    private static TimeOfDayWindow firstWindow(ActivityDefinitionSpec spec) {
        return spec.preferredTimes().stream().findFirst().orElse(TimeOfDayWindow.EVENING);
    }

    private static EvaluationResult decline(String reasonKey) {
        return new EvaluationResult(Decision.DECLINE, reasonKey, Optional.empty(), Optional.empty());
    }

    private static EvaluationResult later(String reasonKey, TimeOfDayWindow window) {
        return new EvaluationResult(Decision.SUGGEST_LATER_TIME, reasonKey, Optional.empty(), Optional.of(window));
    }
}
