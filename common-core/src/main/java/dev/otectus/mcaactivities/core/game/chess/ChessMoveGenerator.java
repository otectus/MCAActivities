package dev.otectus.mcaactivities.core.game.chess;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Generates exact legal chess moves, handles SAN formatting, and supports perft verification.
 */
public final class ChessMoveGenerator {
    private static final PieceType[] PROMOTIONS = {
            PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT
    };
    private static final int[][] KNIGHT_DELTAS = {
            {-1, -2}, {1, -2}, {-2, -1}, {2, -1}, {-2, 1}, {2, 1}, {-1, 2}, {1, 2}
    };
    private static final int[][] KING_DELTAS = {
            {-1, -1}, {0, -1}, {1, -1}, {-1, 0}, {1, 0}, {-1, 1}, {0, 1}, {1, 1}
    };
    private static final int[][] BISHOP_DIRS = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
    private static final int[][] ROOK_DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int[][] QUEEN_DIRS = {
            {1, 1}, {1, -1}, {-1, 1}, {-1, -1}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}
    };

    private ChessMoveGenerator() {}

    public static List<ChessMove> generateLegalMoves(ChessPosition pos) {
        List<ChessMove> pseudo = generatePseudoLegalMoves(pos);
        List<ChessMove> legal = new ArrayList<>(pseudo.size());
        PieceColor us = pos.sideToMove();
        for (ChessMove move : pseudo) {
            ChessPosition after = pos.apply(move);
            if (!after.isInCheck(us)) {
                legal.add(move);
            }
        }
        return legal;
    }

    public static List<ChessMove> generateLegalMovesFrom(ChessPosition pos, int fromSquare) {
        List<ChessMove> all = generateLegalMoves(pos);
        List<ChessMove> filtered = new ArrayList<>();
        for (ChessMove m : all) {
            if (m.from() == fromSquare) {
                filtered.add(m);
            }
        }
        return filtered;
    }

    public static Optional<ChessMove> findLegalMove(ChessPosition pos, int from, int to, PieceType promotion) {
        for (ChessMove m : generateLegalMoves(pos)) {
            if (m.sameCoreMove(from, to, promotion)) {
                return Optional.of(m);
            }
        }
        return Optional.empty();
    }

    public static long perft(ChessPosition pos, int depth) {
        if (depth <= 0) {
            return 1L;
        }
        List<ChessMove> moves = generateLegalMoves(pos);
        if (depth == 1) {
            return moves.size();
        }
        long nodes = 0L;
        for (ChessMove m : moves) {
            nodes += perft(pos.apply(m), depth - 1);
        }
        return nodes;
    }

    public static String toSan(ChessPosition before, ChessMove move, List<ChessMove> allLegalBefore) {
        if (move.castleKingSide()) {
            return appendCheckSuffix(before.apply(move), "O-O");
        }
        if (move.castleQueenSide()) {
            return appendCheckSuffix(before.apply(move), "O-O-O");
        }
        int pieceCode = before.pieceAt(move.from());
        PieceType type = ChessPosition.typeOf(pieceCode);
        StringBuilder sb = new StringBuilder();
        if (type == PieceType.PAWN) {
            if (move.capture()) {
                sb.append((char) ('a' + Square.file(move.from()))).append('x');
            }
            sb.append(Square.toAlgebraic(move.to()));
            if (move.promotion() != null) {
                sb.append('=').append(move.promotion().upperChar());
            }
        } else if (type != null) {
            sb.append(type.upperChar());
            boolean sameFile = false;
            boolean sameRank = false;
            boolean needsDisambig = false;
            for (ChessMove other : allLegalBefore) {
                if (other.from() != move.from() && other.to() == move.to()
                        && before.pieceAt(other.from()) == pieceCode) {
                    needsDisambig = true;
                    if (Square.file(other.from()) == Square.file(move.from())) sameFile = true;
                    if (Square.rankFromTop(other.from()) == Square.rankFromTop(move.from())) sameRank = true;
                }
            }
            if (needsDisambig) {
                if (!sameFile) {
                    sb.append((char) ('a' + Square.file(move.from())));
                } else if (!sameRank) {
                    sb.append(Square.rankNumber(move.from()));
                } else {
                    sb.append(Square.toAlgebraic(move.from()));
                }
            }
            if (move.capture()) {
                sb.append('x');
            }
            sb.append(Square.toAlgebraic(move.to()));
        }
        return appendCheckSuffix(before.apply(move), sb.toString());
    }

    private static String appendCheckSuffix(ChessPosition after, String base) {
        if (!after.isInCheck(after.sideToMove())) {
            return base;
        }
        return generateLegalMoves(after).isEmpty() ? base + "#" : base + "+";
    }

    private static List<ChessMove> generatePseudoLegalMoves(ChessPosition pos) {
        List<ChessMove> moves = new ArrayList<>(48);
        PieceColor us = pos.sideToMove();
        for (int sq = 0; sq < 64; sq++) {
            int p = pos.pieceAt(sq);
            if (p == ChessPosition.EMPTY || ChessPosition.colorOf(p) != us) {
                continue;
            }
            PieceType type = ChessPosition.typeOf(p);
            switch (type) {
                case PAWN -> addPawnMoves(pos, sq, us, moves);
                case KNIGHT -> addJumpMoves(pos, sq, us, KNIGHT_DELTAS, moves);
                case BISHOP -> addSlidingMoves(pos, sq, us, BISHOP_DIRS, moves);
                case ROOK -> addSlidingMoves(pos, sq, us, ROOK_DIRS, moves);
                case QUEEN -> addSlidingMoves(pos, sq, us, QUEEN_DIRS, moves);
                case KING -> {
                    addJumpMoves(pos, sq, us, KING_DELTAS, moves);
                    addCastlingMoves(pos, sq, us, moves);
                }
            }
        }
        return moves;
    }

    private static void addPawnMoves(ChessPosition pos, int sq, PieceColor us, List<ChessMove> out) {
        int dir = us == PieceColor.WHITE ? -1 : 1;
        int startRankTop = us == PieceColor.WHITE ? 6 : 1;
        int promoRankTop = us == PieceColor.WHITE ? 0 : 7;
        int f = Square.file(sq);
        int r = Square.rankFromTop(sq);
        int nr = r + dir;
        if (nr < 0 || nr > 7) {
            return;
        }

        // Single push
        int oneStep = Square.of(f, nr);
        if (pos.pieceAt(oneStep) == ChessPosition.EMPTY) {
            if (nr == promoRankTop) {
                for (PieceType pt : PROMOTIONS) {
                    out.add(new ChessMove(sq, oneStep, pt, false, false, false, false, false));
                }
            } else {
                out.add(new ChessMove(sq, oneStep, null, false, false, false, false, false));
                // Double push
                if (r == startRankTop) {
                    int twoStep = Square.of(f, r + 2 * dir);
                    if (pos.pieceAt(twoStep) == ChessPosition.EMPTY) {
                        out.add(new ChessMove(sq, twoStep, null, false, false, false, false, true));
                    }
                }
            }
        }

        // Captures + en passant
        for (int df : new int[]{-1, 1}) {
            int nf = f + df;
            if (nf < 0 || nf > 7) continue;
            int targetSq = Square.of(nf, nr);
            int targetPiece = pos.pieceAt(targetSq);
            if (targetPiece != ChessPosition.EMPTY && ChessPosition.colorOf(targetPiece) != us) {
                if (nr == promoRankTop) {
                    for (PieceType pt : PROMOTIONS) {
                        out.add(new ChessMove(sq, targetSq, pt, true, false, false, false, false));
                    }
                } else {
                    out.add(new ChessMove(sq, targetSq, null, true, false, false, false, false));
                }
            } else if (targetSq == pos.enPassantSquare()) {
                out.add(new ChessMove(sq, targetSq, null, true, true, false, false, false));
            }
        }
    }

    private static void addJumpMoves(ChessPosition pos, int sq, PieceColor us, int[][] deltas, List<ChessMove> out) {
        int f = Square.file(sq);
        int r = Square.rankFromTop(sq);
        for (int[] d : deltas) {
            int nf = f + d[0];
            int nr = r + d[1];
            if (nf < 0 || nf > 7 || nr < 0 || nr > 7) continue;
            int targetSq = Square.of(nf, nr);
            int targetPiece = pos.pieceAt(targetSq);
            if (targetPiece == ChessPosition.EMPTY) {
                out.add(new ChessMove(sq, targetSq, null, false, false, false, false, false));
            } else if (ChessPosition.colorOf(targetPiece) != us) {
                out.add(new ChessMove(sq, targetSq, null, true, false, false, false, false));
            }
        }
    }

    private static void addSlidingMoves(ChessPosition pos, int sq, PieceColor us, int[][] dirs, List<ChessMove> out) {
        int f = Square.file(sq);
        int r = Square.rankFromTop(sq);
        for (int[] d : dirs) {
            int cf = f + d[0];
            int cr = r + d[1];
            while (cf >= 0 && cf < 8 && cr >= 0 && cr < 8) {
                int targetSq = Square.of(cf, cr);
                int targetPiece = pos.pieceAt(targetSq);
                if (targetPiece == ChessPosition.EMPTY) {
                    out.add(new ChessMove(sq, targetSq, null, false, false, false, false, false));
                } else {
                    if (ChessPosition.colorOf(targetPiece) != us) {
                        out.add(new ChessMove(sq, targetSq, null, true, false, false, false, false));
                    }
                    break;
                }
                cf += d[0];
                cr += d[1];
            }
        }
    }

    private static void addCastlingMoves(ChessPosition pos, int kingSq, PieceColor us, List<ChessMove> out) {
        PieceColor them = us.opposite();
        if (us == PieceColor.WHITE && kingSq == Square.E1) {
            if ((pos.castlingRights() & ChessPosition.CASTLE_WK) != 0
                    && pos.pieceAt(Square.H1) == ChessPosition.WR
                    && pos.pieceAt(Square.F1) == ChessPosition.EMPTY
                    && pos.pieceAt(Square.G1) == ChessPosition.EMPTY
                    && !pos.isSquareAttacked(Square.E1, them)
                    && !pos.isSquareAttacked(Square.F1, them)
                    && !pos.isSquareAttacked(Square.G1, them)) {
                out.add(new ChessMove(Square.E1, Square.G1, null, false, false, true, false, false));
            }
            if ((pos.castlingRights() & ChessPosition.CASTLE_WQ) != 0
                    && pos.pieceAt(Square.A1) == ChessPosition.WR
                    && pos.pieceAt(Square.D1) == ChessPosition.EMPTY
                    && pos.pieceAt(Square.C1) == ChessPosition.EMPTY
                    && pos.pieceAt(Square.B1) == ChessPosition.EMPTY
                    && !pos.isSquareAttacked(Square.E1, them)
                    && !pos.isSquareAttacked(Square.D1, them)
                    && !pos.isSquareAttacked(Square.C1, them)) {
                out.add(new ChessMove(Square.E1, Square.C1, null, false, false, false, true, false));
            }
        } else if (us == PieceColor.BLACK && kingSq == Square.E8) {
            if ((pos.castlingRights() & ChessPosition.CASTLE_BK) != 0
                    && pos.pieceAt(Square.H8) == ChessPosition.BR
                    && pos.pieceAt(Square.F8) == ChessPosition.EMPTY
                    && pos.pieceAt(Square.G8) == ChessPosition.EMPTY
                    && !pos.isSquareAttacked(Square.E8, them)
                    && !pos.isSquareAttacked(Square.F8, them)
                    && !pos.isSquareAttacked(Square.G8, them)) {
                out.add(new ChessMove(Square.E8, Square.G8, null, false, false, true, false, false));
            }
            if ((pos.castlingRights() & ChessPosition.CASTLE_BQ) != 0
                    && pos.pieceAt(Square.A8) == ChessPosition.BR
                    && pos.pieceAt(Square.D8) == ChessPosition.EMPTY
                    && pos.pieceAt(Square.C8) == ChessPosition.EMPTY
                    && pos.pieceAt(Square.B8) == ChessPosition.EMPTY
                    && !pos.isSquareAttacked(Square.E8, them)
                    && !pos.isSquareAttacked(Square.D8, them)
                    && !pos.isSquareAttacked(Square.C8, them)) {
                out.add(new ChessMove(Square.E8, Square.C8, null, false, false, false, true, false));
            }
        }
    }
}
