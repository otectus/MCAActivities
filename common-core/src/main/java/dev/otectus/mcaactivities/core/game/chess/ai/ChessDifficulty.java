package dev.otectus.mcaactivities.core.game.chess.ai;

public enum ChessDifficulty {
    BEGINNER(2, 1800, 120, 0.35),
    CASUAL(3, 8500, 250, 0.14),
    SKILLED(5, 22000, 420, 0.03),
    EXPERT(8, 30000, 500, 0.0);

    private final int maxDepth;
    private final int defaultNodeBudget;
    private final long defaultTimeBudgetMs;
    private final double blunderNoise;

    ChessDifficulty(int maxDepth, int defaultNodeBudget, long defaultTimeBudgetMs, double blunderNoise) {
        this.maxDepth = maxDepth;
        this.defaultNodeBudget = defaultNodeBudget;
        this.defaultTimeBudgetMs = defaultTimeBudgetMs;
        this.blunderNoise = blunderNoise;
    }

    public int maxDepth() { return maxDepth; }
    public int defaultNodeBudget() { return defaultNodeBudget; }
    public long defaultTimeBudgetMs() { return defaultTimeBudgetMs; }
    public double blunderNoise() { return blunderNoise; }

    public int skillLevel() {
        return ordinal();
    }

    public ChessDifficulty clampToCap(ChessDifficulty cap) {
        if (cap == null) return this;
        return this.ordinal() > cap.ordinal() ? cap : this;
    }

    public ChessDifficulty nextTier() {
        ChessDifficulty[] vals = values();
        return vals[Math.min(vals.length - 1, ordinal() + 1)];
    }

    public static ChessDifficulty fromSkillLevel(int level) {
        if (level <= 0) return BEGINNER;
        if (level == 1) return CASUAL;
        if (level == 2) return SKILLED;
        return EXPERT;
    }

    public static ChessDifficulty fromString(String raw) {
        if (raw == null) return CASUAL;
        for (ChessDifficulty d : values()) {
            if (d.name().equalsIgnoreCase(raw.trim())) {
                return d;
            }
        }
        return CASUAL;
    }
}
