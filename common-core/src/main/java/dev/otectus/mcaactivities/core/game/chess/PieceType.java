package dev.otectus.mcaactivities.core.game.chess;

public enum PieceType {
    PAWN('p', 'P', 100),
    KNIGHT('n', 'N', 320),
    BISHOP('b', 'B', 330),
    ROOK('r', 'R', 500),
    QUEEN('q', 'Q', 900),
    KING('k', 'K', 20000);

    private final char lower;
    private final char upper;
    private final int centipawnValue;

    PieceType(char lower, char upper, int centipawnValue) {
        this.lower = lower;
        this.upper = upper;
        this.centipawnValue = centipawnValue;
    }

    public char lowerChar() { return lower; }
    public char upperChar() { return upper; }
    public int centipawnValue() { return centipawnValue; }

    public char fenChar(PieceColor color) {
        return color == PieceColor.WHITE ? upper : lower;
    }

    public static PieceType fromPromoChar(char c) {
        return switch (Character.toLowerCase(c)) {
            case 'q' -> QUEEN;
            case 'r' -> ROOK;
            case 'b' -> BISHOP;
            case 'n' -> KNIGHT;
            default -> null;
        };
    }
}
