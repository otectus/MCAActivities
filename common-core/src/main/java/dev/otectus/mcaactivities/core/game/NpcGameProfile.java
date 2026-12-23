package dev.otectus.mcaactivities.core.game;

import dev.otectus.mcaactivities.core.game.chess.ai.ChessDifficulty;
import dev.otectus.mcaactivities.core.lifecycle.PersonalityNormalizer;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Per-villager, per-game skill, progression, temperament, and rivalry profile.
 * Separates recreational interest (NpcPreferenceProfile) from actual game skill and play style.
 */
public final class NpcGameProfile {
    public static final int MAX_XP = 1000;
    public static final int MAX_RIVALRY_ENTRIES = 16;

    public record PlayStyle(
            double aggression,      // 0..1: bold attacks vs cautious consolidation
            double patience,        // 0..1: willing to simplify/defend long endgames
            double rematchDesire,   // 0..1: eagerness to play again after a loss or close game
            double drawWillingness, // 0..1: willingness to agree to equal draws
            long styleSeed
    ) {
        public static final PlayStyle NEUTRAL = new PlayStyle(0.5, 0.5, 0.5, 0.5, 0L);

        public static PlayStyle derive(UUID npcId, String gameId, String personality, String profession, Set<String> traits) {
            long h = (npcId == null ? 0L : npcId.getMostSignificantBits() ^ (npcId.getLeastSignificantBits() * 31L));
            h ^= (gameId == null ? 0L : gameId.hashCode() * 0x9E3779B97F4A7C15L);
            Random rng = new Random(h);

            double agg = 0.30 + rng.nextDouble() * 0.40;
            double pat = 0.30 + rng.nextDouble() * 0.40;
            double rem = 0.35 + rng.nextDouble() * 0.40;
            double drw = 0.30 + rng.nextDouble() * 0.35;

            String p = PersonalityNormalizer.normalize(personality);
            switch (p) {
                case "confident", "greedy", "crabby", "playful" -> {
                    agg += 0.20;
                    rem += 0.22;
                    drw -= 0.14;
                }
                case "peaceful", "introverted", "relaxed", "sensitive", "gloomy" -> {
                    pat += 0.22;
                    agg -= 0.14;
                    drw += 0.16;
                }
                case "extroverted", "friendly", "upbeat", "peppy", "flirty" -> {
                    rem += 0.15;
                    drw += 0.08;
                }
                case "odd" -> {
                    agg += 0.10;
                    pat -= 0.06;
                }
                default -> {}
            }

            String prof = profession == null ? "" : profession.trim().toLowerCase(Locale.ROOT);
            if (prof.contains("librarian") || prof.contains("cartographer") || prof.contains("cleric")) {
                pat += 0.14;
            } else if (prof.contains("guard") || prof.contains("weaponsmith") || prof.contains("armorer")) {
                agg += 0.15;
                rem += 0.12;
            }

            if (traits != null) {
                for (String t : traits) {
                    String tl = t == null ? "" : t.toLowerCase(Locale.ROOT);
                    if (tl.contains("athletic") || tl.contains("bold")) agg += 0.10;
                    if (tl.contains("patient") || tl.contains("calm")) pat += 0.10;
                }
            }

            return new PlayStyle(clamp01(agg), clamp01(pat), clamp01(rem), clamp01(drw), h);
        }
    }

    public static final class GameRecord {
        private ChessDifficulty baseTier;
        private int experience;
        private int gamesPlayed;
        private int wins;
        private int draws;
        private int losses;

        public GameRecord(ChessDifficulty baseTier) {
            this.baseTier = baseTier == null ? ChessDifficulty.CASUAL : baseTier;
        }

        public ChessDifficulty baseTier() { return baseTier; }
        public void setBaseTier(ChessDifficulty tier) { this.baseTier = tier == null ? ChessDifficulty.CASUAL : tier; }
        public int experience() { return experience; }
        public int gamesPlayed() { return gamesPlayed; }
        public int wins() { return wins; }
        public int draws() { return draws; }
        public int losses() { return losses; }

        public void restore(ChessDifficulty tier, int xp, int played, int w, int d, int l) {
            this.baseTier = tier == null ? ChessDifficulty.CASUAL : tier;
            this.experience = Math.max(0, Math.min(MAX_XP, xp));
            this.gamesPlayed = Math.max(0, played);
            this.wins = Math.max(0, w);
            this.draws = Math.max(0, d);
            this.losses = Math.max(0, l);
        }

        public ChessDifficulty effectiveTier() {
            int bonus = 0;
            if (experience >= 420) bonus = 2;
            else if (experience >= 150) bonus = 1;
            int idx = Math.min(ChessDifficulty.values().length - 1, baseTier.ordinal() + bonus);
            return ChessDifficulty.values()[idx];
        }

        public int addExperience(int delta) {
            int before = experience;
            experience = Math.max(0, Math.min(MAX_XP, experience + Math.max(0, delta)));
            return experience - before;
        }

        public void recordOutcome(int outcomeSign) {
            gamesPlayed++;
            if (outcomeSign > 0) wins++;
            else if (outcomeSign < 0) losses++;
            else draws++;
        }
    }

    public static final class RivalryRecord {
        private int npcWins;
        private int opponentWins;
        private int draws;
        private String lastGameId = "";
        private String lastOutcome = ""; // "npc_win", "opponent_win", "draw"
        private long lastWorldDay = -1L;
        private int rewardedGamesOnDay;

        public int npcWins() { return npcWins; }
        public int opponentWins() { return opponentWins; }
        public int draws() { return draws; }
        public int totalGames() { return npcWins + opponentWins + draws; }
        public String lastGameId() { return lastGameId; }
        public String lastOutcome() { return lastOutcome; }
        public long lastWorldDay() { return lastWorldDay; }
        public int rewardedGamesOnDay() { return rewardedGamesOnDay; }

        public void restore(int nw, int ow, int dr, String lastGame, String lastOut, long day, int dayCount) {
            this.npcWins = Math.max(0, nw);
            this.opponentWins = Math.max(0, ow);
            this.draws = Math.max(0, dr);
            this.lastGameId = lastGame == null ? "" : lastGame;
            this.lastOutcome = lastOut == null ? "" : lastOut;
            this.lastWorldDay = day;
            this.rewardedGamesOnDay = Math.max(0, dayCount);
        }

        public int countForDay(long worldDay) {
            return lastWorldDay == worldDay ? rewardedGamesOnDay : 0;
        }

        public void record(String gameId, int npcOutcomeSign, long worldDay, boolean countedReward) {
            if (npcOutcomeSign > 0) {
                npcWins++;
                lastOutcome = "npc_win";
            } else if (npcOutcomeSign < 0) {
                opponentWins++;
                lastOutcome = "opponent_win";
            } else {
                draws++;
                lastOutcome = "draw";
            }
            lastGameId = gameId == null ? "" : gameId;
            if (lastWorldDay != worldDay) {
                lastWorldDay = worldDay;
                rewardedGamesOnDay = 0;
            }
            if (countedReward) {
                rewardedGamesOnDay++;
            }
        }
    }

    private final UUID npcId;
    private final Map<String, GameRecord> games = new LinkedHashMap<>();
    private final Map<UUID, RivalryRecord> rivalries = new LinkedHashMap<>();

    public NpcGameProfile(UUID npcId) {
        this.npcId = npcId;
    }

    public UUID getNpcId() { return npcId; }
    public Map<String, GameRecord> gamesView() { return Collections.unmodifiableMap(games); }
    public Map<UUID, RivalryRecord> rivalriesView() { return Collections.unmodifiableMap(rivalries); }

    public GameRecord getOrSeedGame(String gameId, String personality, String profession,
                                    Set<String> traits, ChessDifficulty fallbackDefault) {
        return games.computeIfAbsent(gameId, id -> new GameRecord(
                seedBaseTier(npcId, id, personality, profession, traits, fallbackDefault)));
    }

    public GameRecord putGameRecord(String gameId, GameRecord rec) {
        return games.put(gameId, rec);
    }

    public RivalryRecord getRivalry(UUID opponentId) {
        return opponentId == null ? null : rivalries.get(opponentId);
    }

    public RivalryRecord getOrCreateRivalry(UUID opponentId) {
        if (opponentId == null) return null;
        RivalryRecord existing = rivalries.get(opponentId);
        if (existing != null) return existing;
        while (rivalries.size() >= MAX_RIVALRY_ENTRIES) {
            UUID oldest = rivalries.keySet().iterator().next();
            rivalries.remove(oldest);
        }
        RivalryRecord fresh = new RivalryRecord();
        rivalries.put(opponentId, fresh);
        return fresh;
    }

    /**
     * Resolves effective difficulty honoring server cap, optional approved override, villager profile, and fallback.
     */
    public ChessDifficulty resolveDifficulty(String gameId, ChessDifficulty serverCap,
                                             ChessDifficulty requestedOverride, boolean allowOverride,
                                             ChessDifficulty fallbackDefault,
                                             String personality, String profession, Set<String> traits) {
        ChessDifficulty base;
        if (allowOverride && requestedOverride != null) {
            base = requestedOverride;
        } else {
            GameRecord rec = getOrSeedGame(gameId, personality, profession, traits, fallbackDefault);
            base = rec.effectiveTier();
        }
        return base.clampToCap(serverCap);
    }

    /**
     * Applies small capped progression XP with diminishing returns per opponent per day.
     * Rejects farming via practice matches, custom setups, or trivial/immediate resignations.
     */
    public int recordMeaningfulCompletion(String gameId, UUID opponentId, int npcOutcomeSign,
                                          int moveCount, boolean practiceMatch, boolean customSetup,
                                          boolean progressionEnabled, long worldDay,
                                          String personality, String profession, Set<String> traits,
                                          ChessDifficulty fallbackDefault) {
        GameRecord rec = getOrSeedGame(gameId, personality, profession, traits, fallbackDefault);
        int minMoves = minimumMeaningfulMoves(gameId);
        boolean meaningful = !practiceMatch && !customSetup && moveCount >= minMoves;
        if (!meaningful) {
            return 0;
        }
        rec.recordOutcome(npcOutcomeSign);

        RivalryRecord riv = getOrCreateRivalry(opponentId);
        int priorToday = riv == null ? 0 : riv.countForDay(worldDay);
        boolean grantXp = progressionEnabled && priorToday < 3;
        int gained = 0;
        if (grantXp) {
            int baseXp = npcOutcomeSign > 0 ? 22 : (npcOutcomeSign == 0 ? 16 : 12);
            double decay = priorToday == 0 ? 1.0 : (priorToday == 1 ? 0.6 : 0.3);
            gained = rec.addExperience(Math.max(2, (int) Math.round(baseXp * decay)));
        }
        if (riv != null) {
            riv.record(gameId, npcOutcomeSign, worldDay, grantXp);
        }
        return gained;
    }

    public static int minimumMeaningfulMoves(String gameId) {
        if (TabletopGameId.CHESS.equals(gameId)) return 6;
        if (TabletopGameId.CONNECT_FOUR.equals(gameId)) return 6;
        if (TabletopGameId.TIC_TAC_TOE.equals(gameId)) return 4;
        return 2;
    }

    public static ChessDifficulty seedBaseTier(UUID npcId, String gameId, String personality,
                                               String profession, Set<String> traits,
                                               ChessDifficulty fallbackDefault) {
        long h = (npcId == null ? 0L : npcId.getMostSignificantBits() ^ (npcId.getLeastSignificantBits() * 17L));
        h ^= (gameId == null ? 0L : gameId.hashCode() * 0x517CC1B727220A95L);
        Random rng = new Random(h);
        double score = rng.nextDouble(); // 0..1

        String prof = profession == null ? "" : profession.trim().toLowerCase(Locale.ROOT);
        if (TabletopGameId.CHESS.equals(gameId)) {
            if (prof.contains("librarian") || prof.contains("cartographer") || prof.contains("cleric")) score += 0.24;
            else if (prof.contains("nitwit")) score -= 0.25;
        } else if (TabletopGameId.CONNECT_FOUR.equals(gameId)) {
            if (prof.contains("mason") || prof.contains("toolsmith") || prof.contains("weaponsmith")) score += 0.16;
        }

        String p = PersonalityNormalizer.normalize(personality);
        if ("confident".equals(p) || "upbeat".equals(p) || "introverted".equals(p)) {
            score += 0.08;
        } else if ("relaxed".equals(p) || "odd".equals(p)) {
            score -= 0.06;
        }

        if (score >= 0.88) return ChessDifficulty.EXPERT;
        if (score >= 0.56) return ChessDifficulty.SKILLED;
        if (score >= 0.24) return ChessDifficulty.CASUAL;
        return fallbackDefault != null && score < 0.0 ? fallbackDefault : ChessDifficulty.BEGINNER;
    }

    private static double clamp01(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }
}
