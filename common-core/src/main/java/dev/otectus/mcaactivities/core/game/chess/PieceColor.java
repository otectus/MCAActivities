package dev.otectus.mcaactivities.core.game.chess;

public enum PieceColor {
    WHITE,
    BLACK;

    public PieceColor opposite() {
        return this == WHITE ? BLACK : WHITE;
    }

    public int sign() {
        return this == WHITE ? 1 : -1;
    }
}
