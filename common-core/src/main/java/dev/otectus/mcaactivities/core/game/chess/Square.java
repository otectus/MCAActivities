package dev.otectus.mcaactivities.core.game.chess;

/**
 * 0-indexed square coordinates matching standard FEN rank order and Table Top Craft's BoardUtils:
 * 0 = a8 .. 7 = h8, 56 = a1 .. 63 = h1.
 */
public final class Square {
    public static final int A8 = 0, B8 = 1, C8 = 2, D8 = 3, E8 = 4, F8 = 5, G8 = 6, H8 = 7;
    public static final int A1 = 56, B1 = 57, C1 = 58, D1 = 59, E1 = 60, F1 = 61, G1 = 62, H1 = 63;

    private static final String[] ALGEBRAIC = new String[64];

    static {
        for (int sq = 0; sq < 64; sq++) {
            int file = sq & 7;
            int rank = 8 - (sq >>> 3);
            ALGEBRAIC[sq] = "" + (char) ('a' + file) + (char) ('0' + rank);
        }
    }

    private Square() {}

    public static boolean isValid(int sq) {
        return sq >= 0 && sq < 64;
    }

    public static int file(int sq) {
        return sq & 7;
    }

    /** Returns 0 for rank 8 (top), 7 for rank 1 (bottom). */
    public static int rankFromTop(int sq) {
        return sq >>> 3;
    }

    /** Returns standard 1..8 chess rank. */
    public static int rankNumber(int sq) {
        return 8 - (sq >>> 3);
    }

    public static int of(int file, int rankFromTop) {
        return (rankFromTop << 3) | file;
    }

    public static boolean isLightSquare(int sq) {
        return ((file(sq) + rankFromTop(sq)) & 1) == 0;
    }

    public static String toAlgebraic(int sq) {
        return isValid(sq) ? ALGEBRAIC[sq] : "-";
    }

    public static int fromAlgebraic(String algebraic) {
        if (algebraic == null || algebraic.length() != 2) {
            return -1;
        }
        int file = algebraic.charAt(0) - 'a';
        int rank = algebraic.charAt(1) - '0';
        if (file < 0 || file > 7 || rank < 1 || rank > 8) {
            return -1;
        }
        return of(file, 8 - rank);
    }
}
