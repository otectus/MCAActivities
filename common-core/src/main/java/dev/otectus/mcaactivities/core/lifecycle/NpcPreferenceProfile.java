package dev.otectus.mcaactivities.core.lifecycle;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Persistent recreational preference profile for an individual NPC.
 * Tracks baseline weights, bounded dynamic experience drift, and natural discovery per player.
 */
public final class NpcPreferenceProfile {
    public static final double MIN_WEIGHT = 0.05;
    public static final double MAX_WEIGHT = 0.95;
    public static final double MAX_DRIFT = 0.25;

    private final UUID npcId;
    private final Map<String, Double> baseline = new LinkedHashMap<>();
    private final Map<String, Double> drift = new LinkedHashMap<>();
    private final Map<UUID, Set<String>> discoveredInterestsByPlayer = new LinkedHashMap<>();
    private final Map<String, Integer> activityCounts = new LinkedHashMap<>();
    private int preferredGroupSize = 2;

    public NpcPreferenceProfile(UUID npcId) {
        this.npcId = npcId;
    }

    public UUID getNpcId() {
        return npcId;
    }

    public int getPreferredGroupSize() {
        return preferredGroupSize;
    }

    public void setPreferredGroupSize(int preferredGroupSize) {
        this.preferredGroupSize = Math.max(1, Math.min(8, preferredGroupSize));
    }

    public Map<String, Double> getBaselineView() {
        return Collections.unmodifiableMap(baseline);
    }

    public Map<String, Double> getDriftView() {
        return Collections.unmodifiableMap(drift);
    }

    public Map<String, Integer> getActivityCountsView() {
        return Collections.unmodifiableMap(activityCounts);
    }

    public Map<UUID, Set<String>> getDiscoveredInterestsView() {
        return Collections.unmodifiableMap(discoveredInterestsByPlayer);
    }

    public void putBaseline(String axis, double value) {
        String key = PreferenceAxis.normalize(axis);
        if (!key.isEmpty()) {
            baseline.put(key, clamp(value, MIN_WEIGHT, MAX_WEIGHT));
        }
    }

    public void putDrift(String axis, double value) {
        String key = PreferenceAxis.normalize(axis);
        if (!key.isEmpty()) {
            drift.put(key, clamp(value, -MAX_DRIFT, MAX_DRIFT));
        }
    }

    public void putActivityCount(String activityId, int count) {
        if (activityId != null && !activityId.isBlank()) {
            activityCounts.put(activityId, Math.max(0, count));
        }
    }

    public double weight(String axis) {
        String key = PreferenceAxis.normalize(axis);
        double base = baseline.getOrDefault(key, 0.45);
        double delta = drift.getOrDefault(key, 0.0);
        return clamp(base + delta, MIN_WEIGHT, MAX_WEIGHT);
    }

    /**
     * Bounded drift adjustment after meaningful activity enjoyment.
     */
    public void recordPositiveExperience(String activityId, List<String> axes, double enjoyment01) {
        activityCounts.merge(activityId, 1, Integer::sum);
        if (enjoyment01 < 0.45 || axes == null) {
            return;
        }
        double delta = (enjoyment01 - 0.45) * 0.08;
        for (String axis : axes) {
            String key = PreferenceAxis.normalize(axis);
            if (!key.isEmpty()) {
                double current = drift.getOrDefault(key, 0.0);
                drift.put(key, clamp(current + delta, -MAX_DRIFT, MAX_DRIFT));
            }
        }
    }

    public boolean markInterestDiscovered(UUID playerId, String axis) {
        String key = PreferenceAxis.normalize(axis);
        if (playerId == null || key.isEmpty()) {
            return false;
        }
        return discoveredInterestsByPlayer.computeIfAbsent(playerId, ignored -> new LinkedHashSet<>()).add(key);
    }

    public Set<String> getDiscoveredInterests(UUID playerId) {
        Set<String> set = discoveredInterestsByPlayer.get(playerId);
        return set == null ? Set.of() : Collections.unmodifiableSet(set);
    }

    public double scoreActivity(ActivityDefinitionSpec spec) {
        if (spec.preferenceAxes().isEmpty()) {
            return clamp(spec.basePreferenceWeight(), MIN_WEIGHT, MAX_WEIGHT);
        }
        double sum = 0.0;
        for (String axis : spec.preferenceAxes()) {
            sum += weight(axis);
        }
        double avg = sum / spec.preferenceAxes().size();
        return clamp((avg * 0.8) + (spec.basePreferenceWeight() * 0.2), MIN_WEIGHT, MAX_WEIGHT);
    }

    /**
     * Qualitative interest label suitable for player-facing UI without dumping raw stats.
     */
    public String qualitativeAffinityKey(String axis) {
        double w = weight(axis);
        if (w >= 0.72) {
            return "affinity.mcaactivities.fond";
        }
        if (w >= 0.52) {
            return "affinity.mcaactivities.enjoys";
        }
        if (w >= 0.35) {
            return "affinity.mcaactivities.open";
        }
        return "affinity.mcaactivities.uninterested";
    }

    public String strongestAxis(List<String> candidates) {
        String best = candidates.isEmpty() ? PreferenceAxis.WALKING : PreferenceAxis.normalize(candidates.get(0));
        double bestWeight = -1.0;
        for (String c : candidates) {
            double w = weight(c);
            if (w > bestWeight) {
                bestWeight = w;
                best = PreferenceAxis.normalize(c);
            }
        }
        return best;
    }

    public List<String> topInterests(int limit) {
        return PreferenceAxis.ALL_BUILTIN.stream()
                .sorted((a, b) -> Double.compare(weight(b), weight(a)))
                .limit(Math.max(1, limit))
                .toList();
    }

    /**
     * Deterministically generates a coherent, non-stereotyped baseline profile from existing MCA/companion data.
     */
    public static NpcPreferenceProfile createSeeded(UUID npcId, String personality, String profession,
                                                    Set<String> mcaTraits, Set<String> conversationInterests,
                                                    String culturalTag) {
        return createSeeded(npcId, personality, profession, mcaTraits, conversationInterests, culturalTag, Map.of());
    }

    /**
     * Deterministically generates a coherent, non-stereotyped baseline profile from existing MCA/companion data
     * plus optional datapack profession defaults.
     */
    public static NpcPreferenceProfile createSeeded(UUID npcId, String personality, String profession,
                                                    Set<String> mcaTraits, Set<String> conversationInterests,
                                                    String culturalTag, Map<String, Double> professionDefaults) {
        NpcPreferenceProfile profile = new NpcPreferenceProfile(npcId);
        long seed = npcId.getMostSignificantBits() ^ (npcId.getLeastSignificantBits() * 31L);
        Random rng = new Random(seed);

        for (String axis : PreferenceAxis.ALL_BUILTIN) {
            double base = 0.35 + rng.nextDouble() * 0.30; // Individual variance (0.35..0.65)
            profile.putBaseline(axis, base);
        }

        String p = PersonalityNormalizer.normalize(personality);
        switch (p) {
            case "introverted", "peaceful", "gloomy", "sensitive" -> {
                nudge(profile, PreferenceAxis.QUIET_COMPANIONSHIP, 0.22);
                nudge(profile, PreferenceAxis.FISHING, 0.16);
                nudge(profile, PreferenceAxis.READING, 0.18);
                nudge(profile, PreferenceAxis.CHESS, 0.12);
                nudge(profile, PreferenceAxis.WALKING, 0.10);
                nudge(profile, PreferenceAxis.SOCIAL_GATHERINGS, -0.14);
                profile.setPreferredGroupSize(2);
            }
            case "extroverted", "upbeat", "peppy", "playful", "friendly", "flirty" -> {
                nudge(profile, PreferenceAxis.SOCIAL_GATHERINGS, 0.24);
                nudge(profile, PreferenceAxis.DICE, 0.18);
                nudge(profile, PreferenceAxis.STORYTELLING, 0.18);
                nudge(profile, PreferenceAxis.MUSIC, 0.14);
                nudge(profile, PreferenceAxis.FOOD_AND_COOKING, 0.12);
                profile.setPreferredGroupSize(4);
            }
            case "relaxed" -> {
                nudge(profile, PreferenceAxis.QUIET_COMPANIONSHIP, 0.18);
                nudge(profile, PreferenceAxis.FISHING, 0.20);
                nudge(profile, PreferenceAxis.NATURE, 0.16);
                nudge(profile, PreferenceAxis.OUTDOOR_RECREATION, 0.12);
                profile.setPreferredGroupSize(2);
            }
            case "confident", "greedy", "crabby" -> {
                nudge(profile, PreferenceAxis.COMPETITIVE_GAMES, 0.20);
                nudge(profile, PreferenceAxis.CHESS, 0.16);
                nudge(profile, PreferenceAxis.DICE, 0.14);
                profile.setPreferredGroupSize(2);
            }
            case "odd", "anxious" -> {
                nudge(profile, PreferenceAxis.NATURE, 0.14);
                nudge(profile, PreferenceAxis.EXPLORATION, 0.14);
                nudge(profile, PreferenceAxis.QUIET_COMPANIONSHIP, 0.14);
                profile.setPreferredGroupSize(2);
            }
            default -> profile.setPreferredGroupSize(2 + rng.nextInt(2));
        }

        if (professionDefaults != null && !professionDefaults.isEmpty()) {
            for (Map.Entry<String, Double> entry : professionDefaults.entrySet()) {
                String axis = PreferenceAxis.normalize(entry.getKey());
                if (!axis.isEmpty() && entry.getValue() != null) {
                    double current = profile.baseline.getOrDefault(axis, 0.45);
                    profile.putBaseline(axis, (current * 0.4) + (clamp(entry.getValue(), MIN_WEIGHT, MAX_WEIGHT) * 0.6));
                }
            }
        }

        String prof = profession == null ? "" : profession.trim().toLowerCase(Locale.ROOT);
        if (prof.contains("fisherman")) {
            nudge(profile, PreferenceAxis.FISHING, 0.25);
            nudge(profile, PreferenceAxis.OUTDOOR_RECREATION, 0.15);
        } else if (prof.contains("librarian") || prof.contains("cartographer") || prof.contains("cleric")) {
            nudge(profile, PreferenceAxis.READING, 0.22);
            nudge(profile, PreferenceAxis.CHESS, 0.18);
            nudge(profile, PreferenceAxis.STORYTELLING, 0.12);
        } else if (prof.contains("farmer") || prof.contains("shepherd")) {
            nudge(profile, PreferenceAxis.GARDENING, 0.20);
            nudge(profile, PreferenceAxis.NATURE, 0.18);
            nudge(profile, PreferenceAxis.FOOD_AND_COOKING, 0.12);
        } else if (prof.contains("butcher") || prof.contains("baker") || prof.contains("cook")) {
            nudge(profile, PreferenceAxis.FOOD_AND_COOKING, 0.24);
            nudge(profile, PreferenceAxis.SOCIAL_GATHERINGS, 0.10);
        } else if (prof.contains("guard") || prof.contains("weaponsmith") || prof.contains("armorer")) {
            nudge(profile, PreferenceAxis.DICE, 0.16);
            nudge(profile, PreferenceAxis.COMPETITIVE_GAMES, 0.14);
            nudge(profile, PreferenceAxis.WALKING, 0.10);
        }

        if (conversationInterests != null) {
            for (String ci : conversationInterests) {
                String k = PreferenceAxis.normalize(ci);
                switch (k) {
                    case "cooking" -> nudge(profile, PreferenceAxis.FOOD_AND_COOKING, 0.20);
                    case "music" -> nudge(profile, PreferenceAxis.MUSIC, 0.22);
                    case "gardening" -> nudge(profile, PreferenceAxis.GARDENING, 0.22);
                    case "games" -> {
                        nudge(profile, PreferenceAxis.CHESS, 0.18);
                        nudge(profile, PreferenceAxis.DICE, 0.18);
                        nudge(profile, PreferenceAxis.COMPETITIVE_GAMES, 0.18);
                    }
                    case "stories", "local_history" -> nudge(profile, PreferenceAxis.STORYTELLING, 0.22);
                    case "exploration" -> {
                        nudge(profile, PreferenceAxis.EXPLORATION, 0.20);
                        nudge(profile, PreferenceAxis.WALKING, 0.15);
                    }
                    case "quiet_places" -> nudge(profile, PreferenceAxis.QUIET_COMPANIONSHIP, 0.22);
                    case "animals", "weather" -> nudge(profile, PreferenceAxis.NATURE, 0.18);
                    default -> {
                    }
                }
            }
        }

        if (mcaTraits != null) {
            for (String trait : mcaTraits) {
                String t = PreferenceAxis.normalize(trait);
                if (t.contains("athletic")) {
                    nudge(profile, PreferenceAxis.WALKING, 0.14);
                    nudge(profile, PreferenceAxis.OUTDOOR_RECREATION, 0.14);
                } else if (t.contains("vegetarian")) {
                    nudge(profile, PreferenceAxis.GARDENING, 0.10);
                    nudge(profile, PreferenceAxis.NATURE, 0.10);
                }
            }
        }

        if (culturalTag != null && !culturalTag.isBlank()) {
            String c = culturalTag.toLowerCase(Locale.ROOT);
            if (c.contains("elv") || c.contains("fae") || c.contains("forest")) {
                nudge(profile, PreferenceAxis.NATURE, 0.08);
                nudge(profile, PreferenceAxis.MUSIC, 0.06);
            } else if (c.contains("dwar") || c.contains("stone")) {
                nudge(profile, PreferenceAxis.DICE, 0.08);
                nudge(profile, PreferenceAxis.FOOD_AND_COOKING, 0.06);
            }
        }
        return profile;
    }

    private static void nudge(NpcPreferenceProfile profile, String axis, double delta) {
        double current = profile.baseline.getOrDefault(axis, 0.45);
        profile.putBaseline(axis, current + delta);
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
