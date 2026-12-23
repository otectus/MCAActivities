package dev.otectus.mcaactivities.core.game.chess;

import java.util.Arrays;

/**
 * Immutable chess position snapshot safe for off-thread AI search and server validation.
 */
public final class ChessPosition {
    public static final String START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

    public static final int EMPTY = 0;
    public static final int WP = 1, WN = 2, WB = 3, WR = 4, WQ = 5, WK = 6;
    public static final int BP = 7, BN = 8, BB = 9, BR = 10, BQ = 11, BK = 12;

    public static final int CASTLE_WK = 1;
    public static final int CASTLE_WQ = 2;
    public static final int CASTLE_BK = 4;
    public static final int CASTLE_BQ = 8;

    private static final int[] KNIGHT_OFFSETS = {-17, -15, -10, -6, 6, 10, 15, 17};
    private static final int[] KING_OFFSETS = {-9, -8, -7, -1, 1, 7, 8, 9};

    public record AdoptionValidation(
            boolean valid,
            ChessPosition position,
            boolean alreadyTerminal,
            String terminalReason,
            String errorKey
    ) {}

    private final int[] board;
    private final PieceColor sideToMove;
    private final int castlingRights;
    private final int enPassantSquare;
    private final int halfmoveClock;
    private final int fullmoveNumber;
    private final int whiteKingSq;
    private final int blackKingSq;
    private final long zobristHash;

    public ChessPosition(int[] board, PieceColor sideToMove, int castlingRights,
                         int enPassantSquare, int halfmoveClock, int fullmoveNumber) {
        this.board = Arrays.copyOf(board, 64);
        this.sideToMove = sideToMove;
        this.castlingRights = castlingRights & 0xF;
        this.enPassantSquare = Square.isValid(enPassantSquare) ? enPassantSquare : -1;
        this.halfmoveClock = Math.max(0, halfmoveClock);
        this.fullmoveNumber = Math.max(1, fullmoveNumber);
        int wk = -1;
        int bk = -1;
        long hash = 0L;
        for (int sq = 0; sq < 64; sq++) {
            int p = this.board[sq];
            if (p != EMPTY) {
                hash ^= Zobrist.PIECE_SQUARE[p][sq];
                if (p == WK) {
                    wk = sq;
                } else if (p == BK) {
                    bk = sq;
                }
            }
        }
        if (sideToMove == PieceColor.BLACK) {
            hash ^= Zobrist.SIDE_TO_MOVE;
        }
        hash ^= Zobrist.CASTLING[this.castlingRights];
        if (this.enPassantSquare >= 0) {
            hash ^= Zobrist.EN_PASSANT_FILE[Square.file(this.enPassantSquare)];
        }
        this.whiteKingSq = wk;
        this.blackKingSq = bk;
        this.zobristHash = hash;
    }

    public static ChessPosition standard() {
        return fromFen(START_FEN);
    }

    public static ChessPosition fromFen(String fen) {
        if (fen == null || fen.isBlank()) {
            throw new IllegalArgumentException("FEN cannot be empty");
        }
        String[] parts = fen.trim().split("\\s+");
        if (parts.length < 4) {
            throw new IllegalArgumentException("Invalid FEN (expected at least 4 fields): " + fen);
        }
        String[] ranks = parts[0].split("/");
        if (ranks.length != 8) {
            throw new IllegalArgumentException("Invalid FEN ranks: " + parts[0]);
        }
        int[] squares = new int[64];
        for (int r = 0; r < 8; r++) {
            int f = 0;
            String rankStr = ranks[r];
            for (int i = 0; i < rankStr.length(); i++) {
                char c = rankStr.charAt(i);
                if (c >= '1' && c <= '8') {
                    f += c - '0';
                } else {
                    int code = pieceFromFenChar(c);
                    if (code == EMPTY || f >= 8) {
                        throw new IllegalArgumentException("Invalid FEN character '" + c + "' in " + fen);
                    }
                    squares[Square.of(f, r)] = code;
                    f++;
                }
            }
            if (f != 8) {
                throw new IllegalArgumentException("FEN rank " + (8 - r) + " has width " + f + ": " + fen);
            }
        }
        PieceColor side = switch (parts[1]) {
            case "w" -> PieceColor.WHITE;
            case "b" -> PieceColor.BLACK;
            default -> throw new IllegalArgumentException("Invalid side to move: " + parts[1]);
        };
        int castling = 0;
        if (!"-".equals(parts[2])) {
            for (int i = 0; i < parts[2].length(); i++) {
                switch (parts[2].charAt(i)) {
                    case 'K' -> castling |= CASTLE_WK;
                    case 'Q' -> castling |= CASTLE_WQ;
                    case 'k' -> castling |= CASTLE_BK;
                    case 'q' -> castling |= CASTLE_BQ;
                    default -> throw new IllegalArgumentException("Invalid castling char in FEN: " + parts[2]);
                }
            }
        }
        int ep = "-".equals(parts[3]) ? -1 : Square.fromAlgebraic(parts[3]);
        if (!"-".equals(parts[3]) && ep < 0) {
            throw new IllegalArgumentException("Invalid en passant square in FEN: " + parts[3]);
        }
        int halfmove = parts.length >= 5 ? Integer.parseInt(parts[4]) : 0;
        int fullmove = parts.length >= 6 ? Integer.parseInt(parts[5]) : 1;
        return new ChessPosition(squares, side, castling, ep, halfmove, fullmove);
    }

    /**
     * Strictly validates a FEN setup for adopting an existing physical TTC chess board into a managed match.
     * Checks king counts/adjacency, opponent-not-in-check, pawn ranks, castling consistency, en passant legality,
     * and whether the position is already terminal.
     */
    public static AdoptionValidation validateForAdoption(String fen) {
        ChessPosition pos;
        try {
            pos = fromFen(fen);
        } catch (IllegalArgumentException ex) {
            return new AdoptionValidation(false, null, false, "", "game.mcaactivities.chess.invalid_fen");
        }

        int wkCount = 0;
        int bkCount = 0;
        int wkSq = -1;
        int bkSq = -1;
        for (int sq = 0; sq < 64; sq++) {
            int p = pos.board[sq];
            if (p == WK) { wkCount++; wkSq = sq; }
            else if (p == BK) { bkCount++; bkSq = sq; }
            else if (p == WP || p == BP) {
                int r = Square.rankFromTop(sq);
                if (r == 0 || r == 7) {
                    return new AdoptionValidation(false, null, false, "", "game.mcaactivities.chess.invalid_pawn_rank");
                }
            }
        }
        if (wkCount != 1 || bkCount != 1) {
            return new AdoptionValidation(false, null, false, "", "game.mcaactivities.chess.invalid_kings");
        }
        int df = Math.abs(Square.file(wkSq) - Square.file(bkSq));
        int dr = Math.abs(Square.rankFromTop(wkSq) - Square.rankFromTop(bkSq));
        if (df <= 1 && dr <= 1) {
            return new AdoptionValidation(false, null, false, "", "game.mcaactivities.chess.adjacent_kings");
        }
        // Side NOT to move cannot already be in check
        if (pos.isInCheck(pos.sideToMove.opposite())) {
            return new AdoptionValidation(false, null, false, "", "game.mcaactivities.chess.opponent_in_check");
        }
        // Castling rights must match king and rook placement
        if ((pos.castlingRights & CASTLE_WK) != 0 && (pos.board[Square.E1] != WK || pos.board[Square.H1] != WR)) {
            return new AdoptionValidation(false, null, false, "", "game.mcaactivities.chess.invalid_castling");
        }
        if ((pos.castlingRights & CASTLE_WQ) != 0 && (pos.board[Square.E1] != WK || pos.board[Square.A1] != WR)) {
            return new AdoptionValidation(false, null, false, "", "game.mcaactivities.chess.invalid_castling");
        }
        if ((pos.castlingRights & CASTLE_BK) != 0 && (pos.board[Square.E8] != BK || pos.board[Square.H8] != BR)) {
            return new AdoptionValidation(false, null, false, "", "game.mcaactivities.chess.invalid_castling");
        }
        if ((pos.castlingRights & CASTLE_BQ) != 0 && (pos.board[Square.E8] != BK || pos.board[Square.A8] != BR)) {
            return new AdoptionValidation(false, null, false, "", "game.mcaactivities.chess.invalid_castling");
        }
        // En passant validation
        if (pos.enPassantSquare >= 0) {
            int epRank = Square.rankFromTop(pos.enPassantSquare);
            int expectedEpRank = pos.sideToMove == PieceColor.WHITE ? 2 : 5;
            if (epRank != expectedEpRank || pos.board[pos.enPassantSquare] != EMPTY) {
                return new AdoptionValidation(false, null, false, "", "game.mcaactivities.chess.invalid_en_passant");
            }
            int pawnSq = pos.sideToMove == PieceColor.WHITE ? pos.enPassantSquare + 8 : pos.enPassantSquare - 8;
            int originSq = pos.sideToMove == PieceColor.WHITE ? pos.enPassantSquare - 8 : pos.enPassantSquare + 8;
            int expectedPawn = pos.sideToMove == PieceColor.WHITE ? BP : WP;
            if (pos.board[pawnSq] != expectedPawn || pos.board[originSq] != EMPTY) {
                return new AdoptionValidation(false, null, false, "", "game.mcaactivities.chess.invalid_en_passant");
            }
        }

        if (ChessMoveGenerator.generateLegalMoves(pos).isEmpty()) {
            String term = pos.isInCheck(pos.sideToMove) ? "CHECKMATE" : "STALEMATE";
            return new AdoptionValidation(true, pos, true, term, "");
        }
        if (pos.hasInsufficientMaterial()) {
            return new AdoptionValidation(true, pos, true, "DRAW_INSUFFICIENT_MATERIAL", "");
        }
        return new AdoptionValidation(true, pos, false, "", "");
    }

    public String toFen() {
        StringBuilder sb = new StringBuilder(72);
        for (int r = 0; r < 8; r++) {
            int empty = 0;
            for (int f = 0; f < 8; f++) {
                int p = board[Square.of(f, r)];
                if (p == EMPTY) {
                    empty++;
                } else {
                    if (empty > 0) {
                        sb.append(empty);
                        empty = 0;
                    }
                    sb.append(fenCharOf(p));
                }
            }
            if (empty > 0) {
                sb.append(empty);
            }
            if (r < 7) {
                sb.append('/');
            }
        }
        sb.append(' ').append(sideToMove == PieceColor.WHITE ? 'w' : 'b').append(' ');
        if (castlingRights == 0) {
            sb.append('-');
        } else {
            if ((castlingRights & CASTLE_WK) != 0) sb.append('K');
            if ((castlingRights & CASTLE_WQ) != 0) sb.append('Q');
            if ((castlingRights & CASTLE_BK) != 0) sb.append('k');
            if ((castlingRights & CASTLE_BQ) != 0) sb.append('q');
        }
        sb.append(' ').append(enPassantSquare >= 0 ? Square.toAlgebraic(enPassantSquare) : "-");
        sb.append(' ').append(halfmoveClock).append(' ').append(fullmoveNumber);
        return sb.toString();
    }

    /** Placement + side + castling + representable en passant (4-field key for physical TTC comparison). */
    public String toPhysicalKey() {
        String fen = toFen();
        int sp1 = fen.indexOf(' ');
        int sp2 = fen.indexOf(' ', sp1 + 1);
        int sp3 = fen.indexOf(' ', sp2 + 1);
        int sp4 = fen.indexOf(' ', sp3 + 1);
        return sp4 > 0 ? fen.substring(0, sp4) : fen;
    }

    public String toPlacementAndSideKey() {
        String fen = toFen();
        int sp1 = fen.indexOf(' ');
        int sp2 = fen.indexOf(' ', sp1 + 1);
        return sp2 > 0 ? fen.substring(0, sp2) : fen;
    }

    public int pieceAt(int sq) {
        if (sq < 0 || sq >= 64) {
            return EMPTY;
        }
        return board[sq];
    }

    public int[] boardCopy() {
        return Arrays.copyOf(board, 64);
    }

    public PieceColor sideToMove() { return sideToMove; }
    public int castlingRights() { return castlingRights; }
    public int enPassantSquare() { return enPassantSquare; }
    public int halfmoveClock() { return halfmoveClock; }
    public int fullmoveNumber() { return fullmoveNumber; }
    public long zobristHash() { return zobristHash; }

    /**
     * FIDE repetition hash: includes piece placement, side to move, castling rights,
     * and en passant file ONLY when an en passant capture is strictly legal (not pinned).
     */
    public long repetitionHash() {
        if (enPassantSquare < 0) {
            return zobristHash;
        }
        return hasLegalEnPassantCapture()
                ? zobristHash
                : (zobristHash ^ Zobrist.EN_PASSANT_FILE[Square.file(enPassantSquare)]);
    }

    public boolean hasLegalEnPassantCapture() {
        if (enPassantSquare < 0) return false;
        int epFile = Square.file(enPassantSquare);
        int epRank = Square.rankFromTop(enPassantSquare);
        int pawnCode = sideToMove == PieceColor.WHITE ? WP : BP;
        int pawnRank = sideToMove == PieceColor.WHITE ? epRank + 1 : epRank - 1;
        if (pawnRank < 0 || pawnRank > 7) return false;

        for (int df = -1; df <= 1; df += 2) {
            int pf = epFile + df;
            if (pf < 0 || pf > 7) continue;
            int fromSq = Square.of(pf, pawnRank);
            if (board[fromSq] == pawnCode) {
                ChessMove epMove = new ChessMove(fromSq, enPassantSquare, null, true, true, false, false, false);
                if (!apply(epMove).isInCheck(sideToMove)) {
                    return true;
                }
            }
        }
        return false;
    }

    public int kingSquare(PieceColor color) {
        return color == PieceColor.WHITE ? whiteKingSq : blackKingSq;
    }

    public boolean isInCheck(PieceColor color) {
        int kingSq = kingSquare(color);
        return kingSq >= 0 && isSquareAttacked(kingSq, color.opposite());
    }

    public ChessPosition apply(ChessMove move) {
        int[] next = Arrays.copyOf(board, 64);
        int moved = next[move.from()];
        int captured = next[move.to()];
        next[move.from()] = EMPTY;

        int placed = moved;
        if (move.promotion() != null) {
            placed = encodePiece(move.promotion(), sideToMove);
        }
        next[move.to()] = placed;

        if (move.enPassant()) {
            int capSq = sideToMove == PieceColor.WHITE ? move.to() + 8 : move.to() - 8;
            next[capSq] = EMPTY;
        } else if (move.castleKingSide()) {
            if (sideToMove == PieceColor.WHITE) {
                next[Square.H1] = EMPTY;
                next[Square.F1] = WR;
            } else {
                next[Square.H8] = EMPTY;
                next[Square.F8] = BR;
            }
        } else if (move.castleQueenSide()) {
            if (sideToMove == PieceColor.WHITE) {
                next[Square.A1] = EMPTY;
                next[Square.D1] = WR;
            } else {
                next[Square.A8] = EMPTY;
                next[Square.D8] = BR;
            }
        }

        int newCastling = castlingRights;
        newCastling &= clearCastlingMaskForSquare(move.from());
        newCastling &= clearCastlingMaskForSquare(move.to());

        int newEp = -1;
        if (move.doublePawnPush()) {
            newEp = (move.from() + move.to()) >>> 1;
        }

        boolean isPawnMove = moved == WP || moved == BP;
        boolean isCapture = captured != EMPTY || move.enPassant();
        int newHalfmove = (isPawnMove || isCapture) ? 0 : halfmoveClock + 1;
        int newFullmove = sideToMove == PieceColor.BLACK ? fullmoveNumber + 1 : fullmoveNumber;

        return new ChessPosition(next, sideToMove.opposite(), newCastling, newEp, newHalfmove, newFullmove);
    }

    public boolean isSquareAttacked(int sq, PieceColor attacker) {
        int r = Square.rankFromTop(sq);
        int f = Square.file(sq);

        int pawnCode = attacker == PieceColor.WHITE ? WP : BP;
        int pawnSourceRank = attacker == PieceColor.WHITE ? r + 1 : r - 1;
        if (pawnSourceRank >= 0 && pawnSourceRank < 8) {
            if (f > 0 && board[Square.of(f - 1, pawnSourceRank)] == pawnCode) return true;
            if (f < 7 && board[Square.of(f + 1, pawnSourceRank)] == pawnCode) return true;
        }

        int knightCode = attacker == PieceColor.WHITE ? WN : BN;
        for (int off : KNIGHT_OFFSETS) {
            int nsq = sq + off;
            if (nsq >= 0 && nsq < 64) {
                int df = Math.abs(Square.file(nsq) - f);
                int dr = Math.abs(Square.rankFromTop(nsq) - r);
                if (df + dr == 3 && (df == 1 || df == 2) && board[nsq] == knightCode) {
                    return true;
                }
            }
        }

        int kingCode = attacker == PieceColor.WHITE ? WK : BK;
        for (int off : KING_OFFSETS) {
            int ksq = sq + off;
            if (ksq >= 0 && ksq < 64) {
                if (Math.abs(Square.file(ksq) - f) <= 1 && Math.abs(Square.rankFromTop(ksq) - r) <= 1
                        && board[ksq] == kingCode) {
                    return true;
                }
            }
        }

        int rookCode = attacker == PieceColor.WHITE ? WR : BR;
        int queenCode = attacker == PieceColor.WHITE ? WQ : BQ;
        int[][] orthoDirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] dir : orthoDirs) {
            int cf = f + dir[0];
            int cr = r + dir[1];
            while (cf >= 0 && cf < 8 && cr >= 0 && cr < 8) {
                int p = board[Square.of(cf, cr)];
                if (p != EMPTY) {
                    if (p == rookCode || p == queenCode) return true;
                    break;
                }
                cf += dir[0];
                cr += dir[1];
            }
        }

        int bishopCode = attacker == PieceColor.WHITE ? WB : BB;
        int[][] diagDirs = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
        for (int[] dir : diagDirs) {
            int cf = f + dir[0];
            int cr = r + dir[1];
            while (cf >= 0 && cf < 8 && cr >= 0 && cr < 8) {
                int p = board[Square.of(cf, cr)];
                if (p != EMPTY) {
                    if (p == bishopCode || p == queenCode) return true;
                    break;
                }
                cf += dir[0];
                cr += dir[1];
            }
        }

        return false;
    }

    public boolean hasInsufficientMaterial() {
        int whiteMinor = 0;
        int blackMinor = 0;
        int whiteBishopSq = -1;
        int blackBishopSq = -1;
        int whiteBishops = 0;
        int blackBishops = 0;
        for (int sq = 0; sq < 64; sq++) {
            int p = board[sq];
            switch (p) {
                case EMPTY, WK, BK -> {}
                case WN -> whiteMinor++;
                case WB -> {
                    whiteMinor++;
                    whiteBishops++;
                    whiteBishopSq = sq;
                }
                case BN -> blackMinor++;
                case BB -> {
                    blackMinor++;
                    blackBishops++;
                    blackBishopSq = sq;
                }
                default -> {
                    return false;
                }
            }
        }
        if (whiteMinor == 0 && blackMinor == 0) return true;
        if (whiteMinor == 1 && blackMinor == 0) return true;
        if (blackMinor == 1 && whiteMinor == 0) return true;
        if (whiteMinor == 1 && blackMinor == 1 && whiteBishops == 1 && blackBishops == 1) {
            return Square.isLightSquare(whiteBishopSq) == Square.isLightSquare(blackBishopSq);
        }
        return false;
    }

    private static int clearCastlingMaskForSquare(int sq) {
        return switch (sq) {
            case Square.E1 -> ~(CASTLE_WK | CASTLE_WQ);
            case Square.H1 -> ~CASTLE_WK;
            case Square.A1 -> ~CASTLE_WQ;
            case Square.E8 -> ~(CASTLE_BK | CASTLE_BQ);
            case Square.H8 -> ~CASTLE_BK;
            case Square.A8 -> ~CASTLE_BQ;
            default -> ~0;
        };
    }

    public static PieceColor colorOf(int code) {
        if (code >= WP && code <= WK) return PieceColor.WHITE;
        if (code >= BP && code <= BK) return PieceColor.BLACK;
        return null;
    }

    public static PieceType typeOf(int code) {
        return switch (code) {
            case WP, BP -> PieceType.PAWN;
            case WN, BN -> PieceType.KNIGHT;
            case WB, BB -> PieceType.BISHOP;
            case WR, BR -> PieceType.ROOK;
            case WQ, BQ -> PieceType.QUEEN;
            case WK, BK -> PieceType.KING;
            default -> null;
        };
    }

    public static int encodePiece(PieceType type, PieceColor color) {
        int base = switch (type) {
            case PAWN -> 1;
            case KNIGHT -> 2;
            case BISHOP -> 3;
            case ROOK -> 4;
            case QUEEN -> 5;
            case KING -> 6;
        };
        return color == PieceColor.WHITE ? base : base + 6;
    }

    public static int pieceFromFenChar(char c) {
        return switch (c) {
            case 'P' -> WP;
            case 'N' -> WN;
            case 'B' -> WB;
            case 'R' -> WR;
            case 'Q' -> WQ;
            case 'K' -> WK;
            case 'p' -> BP;
            case 'n' -> BN;
            case 'b' -> BB;
            case 'r' -> BR;
            case 'q' -> BQ;
            case 'k' -> BK;
            default -> EMPTY;
        };
    }

    public static char fenCharOf(int code) {
        return switch (code) {
            case WP -> 'P';
            case WN -> 'N';
            case WB -> 'B';
            case WR -> 'R';
            case WQ -> 'Q';
            case WK -> 'K';
            case BP -> 'p';
            case BN -> 'n';
            case BB -> 'b';
            case BR -> 'r';
            case BQ -> 'q';
            case BK -> 'k';
            default -> '.';
        };
    }
}
