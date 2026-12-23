package dev.otectus.mcaactivities.core.game.chess.ai;

import dev.otectus.mcaactivities.core.game.NpcGameProfile;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.chess.PieceColor;
import dev.otectus.mcaactivities.core.game.chess.PieceType;
import dev.otectus.mcaactivities.core.game.chess.Square;

/**
 * Fast, zero-allocation, deterministic tapered middlegame/endgame static chess evaluator
 * (perspective-relative centipawns: positive favors side to move).
 */
public final class ChessEvaluator {
    private static final int[] PAWN_MID_PST = {
             0,   0,   0,   0,   0,   0,   0,   0,
            50,  50,  50,  50,  50,  50,  50,  50,
            12,  14,  22,  32,  32,  22,  14,  12,
             6,   6,  12,  28,  28,  12,   6,   6,
             0,   0,   4,  24,  24,   4,   0,   0,
             5,  -4,  -8,   2,   2,  -8,  -4,   5,
             5,  10,  10, -22, -22,  10,  10,   5,
             0,   0,   0,   0,   0,   0,   0,   0
    };

    private static final int[] PAWN_END_PST = {
             0,   0,   0,   0,   0,   0,   0,   0,
            80,  80,  80,  80,  80,  80,  80,  80,
            50,  50,  50,  50,  50,  50,  50,  50,
            30,  30,  30,  30,  30,  30,  30,  30,
            15,  15,  15,  15,  15,  15,  15,  15,
             5,   5,   5,   5,   5,   5,   5,   5,
             0,   0,   0,   0,   0,   0,   0,   0,
             0,   0,   0,   0,   0,   0,   0,   0
    };

    private static final int[] KNIGHT_PST = {
            -50, -40, -30, -30, -30, -30, -40, -50,
            -40, -20,   0,   0,   0,   0, -20, -40,
            -30,   0,  12,  16,  16,  12,   0, -30,
            -30,   5,  16,  22,  22,  16,   5, -30,
            -30,   0,  16,  22,  22,  16,   0, -30,
            -30,   5,  12,  16,  16,  12,   5, -30,
            -40, -20,   0,   5,   5,   0, -20, -40,
            -50, -40, -30, -30, -30, -30, -40, -50
    };

    private static final int[] BISHOP_PST = {
            -20, -10, -10, -10, -10, -10, -10, -20,
            -10,   0,   0,   0,   0,   0,   0, -10,
            -10,   0,   8,  12,  12,   8,   0, -10,
            -10,   6,   8,  12,  12,   8,   6, -10,
            -10,   0,  12,  12,  12,  12,   0, -10,
            -10,  10,  10,  12,  12,  10,  10, -10,
            -10,   6,   0,   0,   0,   0,   6, -10,
            -20, -10, -10, -10, -10, -10, -10, -20
    };

    private static final int[] ROOK_PST = {
              0,   0,   2,   5,   5,   2,   0,   0,
              6,  12,  12,  12,  12,  12,  12,   6,
             -5,   0,   0,   0,   0,   0,   0,  -5,
             -5,   0,   0,   0,   0,   0,   0,  -5,
             -5,   0,   0,   0,   0,   0,   0,  -5,
             -5,   0,   0,   0,   0,   0,   0,  -5,
             -5,   0,   0,   0,   0,   0,   0,  -5,
              0,   0,   2,   8,   8,   2,   0,   0
    };

    private static final int[] QUEEN_PST = {
            -20, -10, -10,  -5,  -5, -10, -10, -20,
            -10,   0,   0,   0,   0,   0,   0, -10,
            -10,   0,   6,   6,   6,   6,   0, -10,
             -5,   0,   6,   6,   6,   6,   0,  -5,
              0,   0,   6,   6,   6,   6,   0,  -5,
            -10,   5,   6,   6,   6,   6,   0, -10,
            -10,   0,   5,   0,   0,   0,   0, -10,
            -20, -10, -10,  -5,  -5, -10, -10, -20
    };

    private static final int[] KING_MID_PST = {
            -30, -40, -40, -50, -50, -40, -40, -30,
            -30, -40, -40, -50, -50, -40, -40, -30,
            -30, -40, -40, -50, -50, -40, -40, -30,
            -30, -40, -40, -50, -50, -40, -40, -30,
            -20, -30, -30, -40, -40, -30, -30, -20,
            -10, -20, -20, -20, -20, -20, -20, -10,
             20,  20,   0,   0,   0,   0,  20,  20,
             20,  32,  10,   0,   0,  10,  32,  20
    };

    private static final int[] KING_END_PST = {
            -50, -35, -25, -20, -20, -25, -35, -50,
            -30, -15,  -5,   0,   0,  -5, -15, -30,
            -25,  -5,  15,  25,  25,  15,  -5, -25,
            -20,   0,  25,  35,  35,  25,   0, -20,
            -20,   0,  25,  35,  35,  25,   0, -20,
            -25,  -5,  15,  25,  25,  15,  -5, -25,
            -30, -15,  -5,   0,   0,  -5, -15, -30,
            -50, -35, -25, -20, -20, -25, -35, -50
    };

    private static final int[] PASSED_BONUS_MID = {0, 5, 10, 18, 32, 55, 85, 0};
    private static final int[] PASSED_BONUS_END = {0, 12, 22, 38, 65, 105, 160, 0};

    private ChessEvaluator() {}

    public static int evaluate(ChessPosition pos) {
        return evaluate(pos, NpcGameProfile.PlayStyle.NEUTRAL);
    }

    /**
     * Evaluates position from the side-to-move's perspective (positive = side-to-move advantage).
     * Style only nudges minor positional tastes (never overrides material/tactical wins).
     */
    public static int evaluate(ChessPosition pos, NpcGameProfile.PlayStyle style) {
        int mgWhite = 0, egWhite = 0;
        int mgBlack = 0, egBlack = 0;
        int phase = 0;

        int whiteBishops = 0, blackBishops = 0;
        int wPawnFileMask = 0, bPawnFileMask = 0;
        int wPawnDoubled = 0, bPawnDoubled = 0;
        long wPawnBits = 0L, bPawnBits = 0L;
        int wNonPawnMat = 0, bNonPawnMat = 0;

        // First pass: material, PSTs, phase, pawn bitmasks
        for (int sq = 0; sq < 64; sq++) {
            int p = pos.pieceAt(sq);
            if (p == ChessPosition.EMPTY) continue;
            int file = sq & 7;
            int rankTop = sq >>> 3;
            int mirrorSq = ((7 - rankTop) << 3) | file;

            switch (p) {
                case ChessPosition.WP -> {
                    mgWhite += 100 + PAWN_MID_PST[sq];
                    egWhite += 110 + PAWN_END_PST[sq];
                    int bit = 1 << file;
                    if ((wPawnFileMask & bit) != 0) wPawnDoubled++;
                    wPawnFileMask |= bit;
                    wPawnBits |= (1L << sq);
                }
                case ChessPosition.WN -> {
                    mgWhite += 320 + KNIGHT_PST[sq];
                    egWhite += 315 + KNIGHT_PST[sq];
                    phase += 1;
                    wNonPawnMat += 320;
                }
                case ChessPosition.WB -> {
                    mgWhite += 330 + BISHOP_PST[sq];
                    egWhite += 340 + BISHOP_PST[sq];
                    whiteBishops++;
                    phase += 1;
                    wNonPawnMat += 330;
                }
                case ChessPosition.WR -> {
                    mgWhite += 500 + ROOK_PST[sq];
                    egWhite += 520 + ROOK_PST[sq];
                    phase += 2;
                    wNonPawnMat += 500;
                }
                case ChessPosition.WQ -> {
                    mgWhite += 900 + QUEEN_PST[sq];
                    egWhite += 940 + QUEEN_PST[sq];
                    phase += 4;
                    wNonPawnMat += 900;
                }
                case ChessPosition.WK -> {
                    mgWhite += KING_MID_PST[sq];
                    egWhite += KING_END_PST[sq];
                }
                case ChessPosition.BP -> {
                    mgBlack += 100 + PAWN_MID_PST[mirrorSq];
                    egBlack += 110 + PAWN_END_PST[mirrorSq];
                    int bit = 1 << file;
                    if ((bPawnFileMask & bit) != 0) bPawnDoubled++;
                    bPawnFileMask |= bit;
                    bPawnBits |= (1L << sq);
                }
                case ChessPosition.BN -> {
                    mgBlack += 320 + KNIGHT_PST[mirrorSq];
                    egBlack += 315 + KNIGHT_PST[mirrorSq];
                    phase += 1;
                    bNonPawnMat += 320;
                }
                case ChessPosition.BB -> {
                    mgBlack += 330 + BISHOP_PST[mirrorSq];
                    egBlack += 340 + BISHOP_PST[mirrorSq];
                    blackBishops++;
                    phase += 1;
                    bNonPawnMat += 330;
                }
                case ChessPosition.BR -> {
                    mgBlack += 500 + ROOK_PST[mirrorSq];
                    egBlack += 520 + ROOK_PST[mirrorSq];
                    phase += 2;
                    bNonPawnMat += 500;
                }
                case ChessPosition.BQ -> {
                    mgBlack += 900 + QUEEN_PST[mirrorSq];
                    egBlack += 940 + QUEEN_PST[mirrorSq];
                    phase += 4;
                    bNonPawnMat += 900;
                }
                case ChessPosition.BK -> {
                    mgBlack += KING_MID_PST[mirrorSq];
                    egBlack += KING_END_PST[mirrorSq];
                }
                default -> {}
            }
        }

        if (phase > 24) phase = 24;

        // Bishop pair
        if (whiteBishops >= 2) { mgWhite += 30; egWhite += 45; }
        if (blackBishops >= 2) { mgBlack += 30; egBlack += 45; }

        // Doubled pawns
        mgWhite -= wPawnDoubled * 12;
        egWhite -= wPawnDoubled * 16;
        mgBlack -= bPawnDoubled * 12;
        egBlack -= bPawnDoubled * 16;

        // Second pass: passed & isolated pawns, rook files & 7th rank, lightweight mobility
        for (int sq = 0; sq < 64; sq++) {
            int p = pos.pieceAt(sq);
            if (p == ChessPosition.EMPTY || p == ChessPosition.WK || p == ChessPosition.BK) continue;
            int file = sq & 7;
            int rankTop = sq >>> 3;

            switch (p) {
                case ChessPosition.WP -> {
                    int adjMask = ((file > 0 ? (1 << (file - 1)) : 0) | (file < 7 ? (1 << (file + 1)) : 0));
                    if ((wPawnFileMask & adjMask) == 0) {
                        mgWhite -= 12;
                        egWhite -= 14;
                    }
                    if (isPassedWhitePawn(file, rankTop, bPawnBits)) {
                        int progress = 7 - rankTop;
                        mgWhite += PASSED_BONUS_MID[progress];
                        egWhite += PASSED_BONUS_END[progress];
                    }
                }
                case ChessPosition.BP -> {
                    int adjMask = ((file > 0 ? (1 << (file - 1)) : 0) | (file < 7 ? (1 << (file + 1)) : 0));
                    if ((bPawnFileMask & adjMask) == 0) {
                        mgBlack -= 12;
                        egBlack -= 14;
                    }
                    if (isPassedBlackPawn(file, rankTop, wPawnBits)) {
                        int progress = rankTop;
                        mgBlack += PASSED_BONUS_MID[progress];
                        egBlack += PASSED_BONUS_END[progress];
                    }
                }
                case ChessPosition.WR -> {
                    int fBit = 1 << file;
                    if ((wPawnFileMask & fBit) == 0) {
                        boolean open = (bPawnFileMask & fBit) == 0;
                        mgWhite += open ? 20 : 10;
                        egWhite += open ? 15 : 8;
                    }
                    if (rankTop == 1) { mgWhite += 18; egWhite += 26; }
                    int mob = countSlidingMobility(pos, sq, true, false);
                    mgWhite += mob * 2;
                    egWhite += mob * 3;
                }
                case ChessPosition.BR -> {
                    int fBit = 1 << file;
                    if ((bPawnFileMask & fBit) == 0) {
                        boolean open = (wPawnFileMask & fBit) == 0;
                        mgBlack += open ? 20 : 10;
                        egBlack += open ? 15 : 8;
                    }
                    if (rankTop == 6) { mgBlack += 18; egBlack += 26; }
                    int mob = countSlidingMobility(pos, sq, true, false);
                    mgBlack += mob * 2;
                    egBlack += mob * 3;
                }
                case ChessPosition.WB -> {
                    int mob = countSlidingMobility(pos, sq, false, true);
                    mgWhite += mob * 3;
                    egWhite += mob * 3;
                }
                case ChessPosition.BB -> {
                    int mob = countSlidingMobility(pos, sq, false, true);
                    mgBlack += mob * 3;
                    egBlack += mob * 3;
                }
                case ChessPosition.WN -> {
                    int mob = countKnightMobility(pos, sq, PieceColor.WHITE);
                    mgWhite += mob * 3;
                    egWhite += mob * 2;
                }
                case ChessPosition.BN -> {
                    int mob = countKnightMobility(pos, sq, PieceColor.BLACK);
                    mgBlack += mob * 3;
                    egBlack += mob * 2;
                }
                default -> {}
            }
        }

        // Middlegame King Safety (pawn shield)
        int wkSq = pos.kingSquare(PieceColor.WHITE);
        int bkSq = pos.kingSquare(PieceColor.BLACK);
        if (wkSq >= 0 && phase > 6) {
            mgWhite += kingShieldBonus(pos, wkSq, PieceColor.WHITE, wPawnFileMask);
        }
        if (bkSq >= 0 && phase > 6) {
            mgBlack += kingShieldBonus(pos, bkSq, PieceColor.BLACK, bPawnFileMask);
        }

        // Elementary endgame mop-up: drive enemy king to corner and bring our king close when winning
        if (phase <= 8 && wkSq >= 0 && bkSq >= 0) {
            int matDiff = (wNonPawnMat + Long.bitCount(wPawnBits) * 100)
                    - (bNonPawnMat + Long.bitCount(bPawnBits) * 100);
            if (matDiff >= 300) {
                egWhite += mopUpBonus(wkSq, bkSq);
            } else if (matDiff <= -300) {
                egBlack += mopUpBonus(bkSq, wkSq);
            }
        }

        int mgDiff = mgWhite - mgBlack;
        int egDiff = egWhite - egBlack;
        int net = (mgDiff * phase + egDiff * (24 - phase)) / 24;

        // Subtle style nuance (<= 8 cp) so bold players favor active pieces / attacks and patient players favor calm structure
        if (style != null) {
            int aggBias = (int) Math.round((style.aggression() - 0.5) * 10.0);
            int patBias = (int) Math.round((style.patience() - 0.5) * 8.0);
            if (pos.sideToMove() == PieceColor.WHITE) {
                net += (phase > 12 ? aggBias : patBias) / 2;
            } else {
                net -= (phase > 12 ? aggBias : patBias) / 2;
            }
        }

        return pos.sideToMove() == PieceColor.WHITE ? net : -net;
    }

    private static boolean isPassedWhitePawn(int file, int rankTop, long blackPawns) {
        int minF = Math.max(0, file - 1);
        int maxF = Math.min(7, file + 1);
        for (int r = rankTop - 1; r >= 0; r--) {
            for (int f = minF; f <= maxF; f++) {
                if ((blackPawns & (1L << ((r << 3) | f))) != 0L) return false;
            }
        }
        return true;
    }

    private static boolean isPassedBlackPawn(int file, int rankTop, long whitePawns) {
        int minF = Math.max(0, file - 1);
        int maxF = Math.min(7, file + 1);
        for (int r = rankTop + 1; r <= 7; r++) {
            for (int f = minF; f <= maxF; f++) {
                if ((whitePawns & (1L << ((r << 3) | f))) != 0L) return false;
            }
        }
        return true;
    }

    private static int kingShieldBonus(ChessPosition pos, int kingSq, PieceColor color, int ownPawnFileMask) {
        int kf = kingSq & 7;
        int kr = kingSq >>> 3;
        int shieldRank = color == PieceColor.WHITE ? kr - 1 : kr + 1;
        int secondRank = color == PieceColor.WHITE ? kr - 2 : kr + 2;
        int ownPawn = color == PieceColor.WHITE ? ChessPosition.WP : ChessPosition.BP;
        int bonus = 0;

        // Only reward shield when king is on home back two ranks
        boolean backRanks = color == PieceColor.WHITE ? kr >= 6 : kr <= 1;
        if (backRanks && shieldRank >= 0 && shieldRank <= 7) {
            for (int f = Math.max(0, kf - 1); f <= Math.min(7, kf + 1); f++) {
                if (pos.pieceAt((shieldRank << 3) | f) == ownPawn) {
                    bonus += 14;
                } else if (secondRank >= 0 && secondRank <= 7 && pos.pieceAt((secondRank << 3) | f) == ownPawn) {
                    bonus += 6;
                } else if ((ownPawnFileMask & (1 << f)) == 0) {
                    bonus -= 14; // Open file in front of king
                }
            }
        }
        return bonus;
    }

    private static int mopUpBonus(int winningKingSq, int losingKingSq) {
        int lf = losingKingSq & 7;
        int lr = losingKingSq >>> 3;
        int centerDist = Math.max(3 - lf, lf - 4) + Math.max(3 - lr, lr - 4);
        int wf = winningKingSq & 7;
        int wr = winningKingSq >>> 3;
        int kingDist = Math.abs(wf - lf) + Math.abs(wr - lr);
        return centerDist * 14 + (14 - kingDist) * 6;
    }

    private static int countKnightMobility(ChessPosition pos, int sq, PieceColor us) {
        int f = sq & 7;
        int r = sq >>> 3;
        int count = 0;
        int[][] deltas = {{-1, -2}, {1, -2}, {-2, -1}, {2, -1}, {-2, 1}, {2, 1}, {-1, 2}, {1, 2}};
        for (int[] d : deltas) {
            int nf = f + d[0];
            int nr = r + d[1];
            if (nf >= 0 && nf < 8 && nr >= 0 && nr < 8) {
                int p = pos.pieceAt((nr << 3) | nf);
                if (p == ChessPosition.EMPTY || ChessPosition.colorOf(p) != us) count++;
            }
        }
        return count;
    }

    private static int countSlidingMobility(ChessPosition pos, int sq, boolean ortho, boolean diag) {
        int f = sq & 7;
        int r = sq >>> 3;
        PieceColor us = ChessPosition.colorOf(pos.pieceAt(sq));
        int count = 0;
        if (ortho) {
            count += rayMob(pos, f, r, 1, 0, us) + rayMob(pos, f, r, -1, 0, us)
                    + rayMob(pos, f, r, 0, 1, us) + rayMob(pos, f, r, 0, -1, us);
        }
        if (diag) {
            count += rayMob(pos, f, r, 1, 1, us) + rayMob(pos, f, r, 1, -1, us)
                    + rayMob(pos, f, r, -1, 1, us) + rayMob(pos, f, r, -1, -1, us);
        }
        return count;
    }

    private static int rayMob(ChessPosition pos, int f, int r, int df, int dr, PieceColor us) {
        int cf = f + df;
        int cr = r + dr;
        int c = 0;
        while (cf >= 0 && cf < 8 && cr >= 0 && cr < 8) {
            int p = pos.pieceAt((cr << 3) | cf);
            if (p == ChessPosition.EMPTY) {
                c++;
            } else {
                if (ChessPosition.colorOf(p) != us) c++;
                break;
            }
            cf += df;
            cr += dr;
        }
        return c;
    }
}
