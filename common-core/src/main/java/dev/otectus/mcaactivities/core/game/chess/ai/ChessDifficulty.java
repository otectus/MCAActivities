package dev.otectus.mcaactivities.core.game.chess.ai;

public enum ChessDifficulty {
    BEGINNER(1, 2500, 150, 0.35),
    CASUAL(2, 12000, 350, 0.15),
    SKILLED(3, 60000, 750, 0.03),
    EXPERT(4, 180000, 1500, 0.0);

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
