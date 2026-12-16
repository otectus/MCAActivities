package dev.otectus.mcaactivities.core.game.chess;

/**
 * Deterministic 64-bit Zobrist hash keys for chess repetition detection and search transposition tables.
 */
final class Zobrist {
    // 13 piece slots (0 empty unused, 1..6 white P..K, 7..12 black P..K) x 64 squares
    static final long[][] PIECE_SQUARE = new long[13][64];
    static final long SIDE_TO_MOVE;
    static final long[] CASTLING = new long[16];
    static final long[] EN_PASSANT_FILE = new long[8];

    static {
        long s = 0x9E3779B97F4A7C15L;
        for (int p = 1; p < 13; p++) {
            for (int sq = 0; sq < 64; sq++) {
                s = splitMix64(s);
                PIECE_SQUARE[p][sq] = s;
            }
        }
        s = splitMix64(s);
        SIDE_TO_MOVE = s;
        for (int i = 0; i < 16; i++) {
            s = splitMix64(s);
            CASTLING[i] = s;
        }
        for (int f = 0; f < 8; f++) {
            s = splitMix64(s);
            EN_PASSANT_FILE[f] = s;
        }
    }

    private Zobrist() {}

    private static long splitMix64(long z) {
        z += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
