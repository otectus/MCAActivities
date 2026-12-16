package dev.otectus.mcaactivities.core.scheduling;

import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;
import dev.otectus.mcaactivities.core.lifecycle.NpcPreferenceProfile;

import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Lightweight purely abstract social simulation for unloaded NPC settlements.
 * Never loads chunks, never mutates blocks/inventories, and never fabricates physical items.
 */
public final class OffscreenAbstractSimulator {
    private OffscreenAbstractSimulator() {}

    public record AbstractSocialOutcome(
            String activityId,
            UUID npcA,
            UUID npcB,
            double enjoyment,
            boolean strictlyAbstract
    ) {}

    public static AbstractSocialOutcome simulatePair(UUID npcA,
                                                     UUID npcB,
                                                     NpcPreferenceProfile profileA,
                                                     NpcPreferenceProfile profileB,
                                                     List<ActivityDefinitionSpec> eligibleDefinitions,
                                                     long worldDay,
                                                     Random rng) {
        if (eligibleDefinitions == null || eligibleDefinitions.isEmpty() || npcA.equals(npcB)) {
            return null;
        }
        ActivityDefinitionSpec best = null;
        double bestScore = -1.0;
        for (ActivityDefinitionSpec spec : eligibleDefinitions) {
            if (!spec.enabled() || !spec.autonomousEligible() || spec.maxParticipants() < 2) {
                continue;
            }
            double combined = (profileA.scoreActivity(spec) + profileB.scoreActivity(spec)) * 0.5
                    + (rng.nextDouble() * 0.12);
            if (combined > bestScore) {
                bestScore = combined;
                best = spec;
            }
        }
        if (best == null || bestScore < 0.42) {
            return null;
        }
        double enjoyment = Math.max(0.45, Math.min(0.95, bestScore));
        profileA.recordPositiveExperience(best.id(), best.preferenceAxes(), enjoyment);
        profileB.recordPositiveExperience(best.id(), best.preferenceAxes(), enjoyment);
        return new AbstractSocialOutcome(best.id(), npcA, npcB, enjoyment, true);
    }
}
