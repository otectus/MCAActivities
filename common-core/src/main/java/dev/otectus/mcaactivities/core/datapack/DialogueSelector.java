package dev.otectus.mcaactivities.core.datapack;

import dev.otectus.mcaactivities.core.lifecycle.PersonalityNormalizer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

/**
 * Selects restrained, context-appropriate dialogue keys across personalities, relationships, and moods.
 */
public final class DialogueSelector {
    public record DialogueCandidate(
            String translationKey,
            String situation,
            String personalityFilter,
            String relationshipBand,
            boolean quietFriendly,
            int weight
    ) {}

    private final Map<String, List<DialogueCandidate>> bySituation = new LinkedHashMap<>();

    public void clear() {
        bySituation.clear();
    }

    public void register(DialogueCandidate candidate) {
        if (candidate == null || candidate.translationKey() == null || candidate.translationKey().isBlank()) {
            return;
        }
        String key = candidate.situation().trim().toLowerCase(Locale.ROOT);
        bySituation.computeIfAbsent(key, ignored -> new ArrayList<>()).add(candidate);
    }

    public int countForSituation(String situation) {
        return bySituation.getOrDefault(situation.trim().toLowerCase(Locale.ROOT), List.of()).size();
    }

    public Map<String, List<DialogueCandidate>> allEntries() {
        return Collections.unmodifiableMap(bySituation);
    }

    public Optional<String> pick(String situation, String personality, String relationshipBand,
                                 boolean quietActivity, Random rng) {
        String normSituation = situation == null ? "" : situation.trim().toLowerCase(Locale.ROOT);
        List<DialogueCandidate> pool = bySituation.get(normSituation);
        if ((pool == null || pool.isEmpty()) && normSituation.startsWith("active_")) {
            pool = bySituation.get(normSituation.substring("active_".length()));
        }
        if (pool == null || pool.isEmpty()) {
            return Optional.empty();
        }
        String normP = PersonalityNormalizer.normalize(personality);
        String normRel = relationshipBand == null ? "" : relationshipBand.trim().toLowerCase(Locale.ROOT);

        List<DialogueCandidate> matched = new ArrayList<>();
        int totalWeight = 0;
        for (DialogueCandidate c : pool) {
            String filterP = PersonalityNormalizer.normalize(c.personalityFilter());
            if (!filterP.isEmpty() && !filterP.equalsIgnoreCase(normP)) {
                continue;
            }
            if (!c.relationshipBand().isEmpty() && !c.relationshipBand().equalsIgnoreCase(normRel)) {
                continue;
            }
            if (quietActivity && !c.quietFriendly()) {
                continue;
            }
            int w = Math.max(1, c.weight());
            if (!c.personalityFilter().isEmpty()) {
                w *= 2;
            }
            if (!c.relationshipBand().isEmpty()) {
                w *= 2;
            }
            matched.add(new DialogueCandidate(c.translationKey(), c.situation(), c.personalityFilter(),
                    c.relationshipBand(), c.quietFriendly(), w));
            totalWeight += w;
        }
        if (matched.isEmpty()) {
            for (DialogueCandidate c : pool) {
                if (!quietActivity || c.quietFriendly()) {
                    matched.add(c);
                    totalWeight += Math.max(1, c.weight());
                }
            }
        }
        if (matched.isEmpty()) {
            return Optional.empty();
        }
        int roll = rng.nextInt(Math.max(1, totalWeight));
        int acc = 0;
        for (DialogueCandidate c : matched) {
            acc += Math.max(1, c.weight());
            if (roll < acc) {
                return Optional.of(c.translationKey());
            }
        }
        return Optional.of(matched.get(0).translationKey());
    }
}
