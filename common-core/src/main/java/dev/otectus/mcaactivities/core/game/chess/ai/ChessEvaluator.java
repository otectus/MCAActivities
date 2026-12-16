package dev.otectus.mcaactivities.core.game.chess.ai;

import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.chess.PieceColor;
import dev.otectus.mcaactivities.core.game.chess.PieceType;
import dev.otectus.mcaactivities.core.game.chess.Square;

/**
 * Fast, deterministic static chess position evaluator (perspective-relative centipawns).
 */
public final class ChessEvaluator {
    private static final int[] PAWN_PST = {
            0,  0,  0,  0,  0,  0,  0,  0,
            50, 50, 50, 50, 50, 50, 50, 50,
            10, 10, 20, 30, 30, 20, 10, 10,
            5,  5, 10, 27, 27, 10,  5,  5,
            0,  0,  0, 24, 24,  0,  0,  0,
            5, -5,-10,  0,  0,-10, -5,  5,
            5, 10, 10,-24,-24, 10, 10,  5,
            0,  0,  0,  0,  0,  0,  0,  0
    };

    private static final int[] KNIGHT_PST = {
            -50,-40,-30,-30,-30,-30,-40,-50,
            -40,-20,  0,  0,  0,  0,-20,-40,
            -30,  0, 10, 15, 15, 10,  0,-30,
            -30,  5, 15, 20, 20, 15,  5,-30,
            -30,  0, 15, 20, 20, 15,  0,-30,
            -30,  5, 10, 15, 15, 10,  5,-30,
            -40,-20,  0,  5,  5,  0,-20,-40,
            -50,-40,-30,-30,-30,-30,-40,-50
    };

    private static final int[] BISHOP_PST = {
            -20,-10,-10,-10,-10,-10,-10,-20,
            -10,  0,  0,  0,  0,  0,  0,-10,
            -10,  0,  5, 10, 10,  5,  0,-10,
            -10,  5,  5, 10, 10,  5,  5,-10,
            -10,  0, 10, 10, 10, 10,  0,-10,
            -10, 10, 10, 10, 10, 10, 10,-10,
            -10,  5,  0,  0,  0,  0,  5,-10,
            -20,-10,-10,-10,-10,-10,-10,-20
    };

    private static final int[] ROOK_PST = {
            0,  0,  0,  0,  0,  0,  0,  0,
            5, 10, 10, 10, 10, 10, 10,  5,
            -5,  0,  0,  0,  0,  0,  0, -5,
            -5,  0,  0,  0,  0,  0,  0, -5,
            -5,  0,  0,  0,  0,  0,  0, -5,
            -5,  0,  0,  0,  0,  0,  0, -5,
            -5,  0,  0,  0,  0,  0,  0, -5,
            0,  0,  0,  5,  5,  0,  0,  0
    };

    private static final int[] QUEEN_PST = {
            -20,-10,-10, -5, -5,-10,-10,-20,
            -10,  0,  0,  0,  0,  0,  0,-10,
            -10,  0,  5,  5,  5,  5,  0,-10,
            -5,  0,  5,  5,  5,  5,  0, -5,
            0,  0,  5,  5,  5,  5,  0, -5,
            -10,  5,  5,  5,  5,  5,  0,-10,
            -10,  0,  5,  0,  0,  0,  0,-10,
            -20,-10,-10, -5, -5,-10,-10,-20
    };

    private static final int[] KING_MID_PST = {
            -30,-40,-40,-50,-50,-40,-40,-30,
            -30,-40,-40,-50,-50,-40,-40,-30,
            -30,-40,-40,-50,-50,-40,-40,-30,
            -30,-40,-40,-50,-50,-40,-40,-30,
            -20,-30,-30,-40,-40,-30,-30,-20,
            -10,-20,-20,-20,-20,-20,-20,-10,
            20, 20,  0,  0,  0,  0, 20, 20,
            20, 30, 10,  0,  0, 10, 30, 20
    };

    private ChessEvaluator() {}

    /**
     * Evaluates position from the side-to-move's perspective (positive = side-to-move advantage).
     */
    public static int evaluate(ChessPosition pos) {
        int whiteScore = 0;
        int blackScore = 0;
        int[] whiteFilePawns = new int[8];
        int[] blackFilePawns = new int[8];
        int whiteBishops = 0;
        int blackBishops = 0;

        for (int sq = 0; sq < 64; sq++) {
            int p = pos.pieceAt(sq);
            if (p == ChessPosition.EMPTY) continue;
            PieceColor color = ChessPosition.colorOf(p);
            PieceType type = ChessPosition.typeOf(p);
            int pstSq = color == PieceColor.WHITE ? sq : Square.of(Square.file(sq), 7 - Square.rankFromTop(sq));
            int val = type.centipawnValue() + pstBonus(type, pstSq);
            if (color == PieceColor.WHITE) {
                whiteScore += val;
                if (type == PieceType.PAWN) whiteFilePawns[Square.file(sq)]++;
                if (type == PieceType.BISHOP) whiteBishops++;
            } else {
                blackScore += val;
                if (type == PieceType.PAWN) blackFilePawns[Square.file(sq)]++;
                if (type == PieceType.BISHOP) blackBishops++;
            }
        }

        if (whiteBishops >= 2) whiteScore += 30;
        if (blackBishops >= 2) blackScore += 30;

        for (int f = 0; f < 8; f++) {
            if (whiteFilePawns[f] > 1) whiteScore -= 12 * (whiteFilePawns[f] - 1);
            if (blackFilePawns[f] > 1) blackScore -= 12 * (blackFilePawns[f] - 1);
        }

        int net = whiteScore - blackScore;
        return pos.sideToMove() == PieceColor.WHITE ? net : -net;
    }

    private static int pstBonus(PieceType type, int pstSq) {
        return switch (type) {
            case PAWN -> PAWN_PST[pstSq];
            case KNIGHT -> KNIGHT_PST[pstSq];
            case BISHOP -> BISHOP_PST[pstSq];
            case ROOK -> ROOK_PST[pstSq];
            case QUEEN -> QUEEN_PST[pstSq];
            case KING -> KING_MID_PST[pstSq];
        };
    }
}
