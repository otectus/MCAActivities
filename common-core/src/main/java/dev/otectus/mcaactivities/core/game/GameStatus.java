package dev.otectus.mcaactivities.core.game;

public enum GameStatus {
    WAITING,
    ACTIVE,
    PAUSED,
    COMPLETED,
    ABANDONED;

    public boolean isTerminal() {
        return this == COMPLETED || this == ABANDONED;
    }
}
