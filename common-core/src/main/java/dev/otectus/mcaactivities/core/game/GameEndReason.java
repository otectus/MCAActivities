package dev.otectus.mcaactivities.core.game;

public enum GameEndReason {
    NONE,
    CHECKMATE,
    STALEMATE,
    DRAW_AGREEMENT,
    DRAW_INSUFFICIENT_MATERIAL,
    DRAW_THREEFOLD_REPETITION,
    DRAW_FIVEFOLD_REPETITION,
    DRAW_FIFTY_MOVE,
    DRAW_SEVENTY_FIVE_MOVE,
    RESIGNATION,
    HIGH_SCORE,
    FOUR_IN_ROW,
    THREE_IN_ROW,
    BOARD_FULL,
    FLAG_FALL,
    TIMEOUT,
    DISCONNECT_TIMEOUT,
    CANCELED;

    public boolean isDraw() {
        return this == STALEMATE
                || this == DRAW_AGREEMENT
                || this == DRAW_INSUFFICIENT_MATERIAL
                || this == DRAW_THREEFOLD_REPETITION
                || this == DRAW_FIVEFOLD_REPETITION
                || this == DRAW_FIFTY_MOVE
                || this == DRAW_SEVENTY_FIVE_MOVE
                || this == BOARD_FULL;
    }
}
