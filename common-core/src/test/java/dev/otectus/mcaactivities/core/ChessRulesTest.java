package dev.otectus.mcaactivities.core;

import dev.otectus.mcaactivities.core.game.GameActionResult;
import dev.otectus.mcaactivities.core.game.GameEndReason;
import dev.otectus.mcaactivities.core.game.GameStatus;
import dev.otectus.mcaactivities.core.game.chess.ChessMatchState;
import dev.otectus.mcaactivities.core.game.chess.ChessMove;
import dev.otectus.mcaactivities.core.game.chess.ChessMoveGenerator;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.chess.PieceType;
import dev.otectus.mcaactivities.core.game.chess.Square;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ChessRulesTest {

    @Test
    void foolsMateAndSanFormatting() {
        UUID w = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        ChessMatchState match = new ChessMatchState(UUID.randomUUID(), w, "White", false, b, "Black", true, null);

        assertTrue(match.submitMove(w, Square.fromAlgebraic("f2"), Square.fromAlgebraic("f3"), null, match.getRevision()).accepted());
        assertTrue(match.submitMove(b, Square.fromAlgebraic("e7"), Square.fromAlgebraic("e5"), null, match.getRevision()).accepted());
        assertTrue(match.submitMove(w, Square.fromAlgebraic("g2"), Square.fromAlgebraic("g4"), null, match.getRevision()).accepted());
        GameActionResult mate = match.submitMove(b, Square.fromAlgebraic("d8"), Square.fromAlgebraic("h4"), null, match.getRevision());

        assertTrue(mate.accepted());
        assertTrue(mate.gameEnded());
        assertEquals(GameEndReason.CHECKMATE, mate.endReason());
        assertEquals(b, mate.winnerId());
        assertEquals("Qh4#", match.getSanHistory().get(3));
    }

    @Test
    void stalemateAndInsufficientMaterial() {
        ChessPosition stalematePos = ChessPosition.fromFen("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1");
        assertTrue(ChessMoveGenerator.generateLegalMoves(stalematePos).isEmpty());
        assertFalse(stalematePos.isInCheck(stalematePos.sideToMove()));

        // White plays Qf7 to stalemate black
        UUID w = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        ChessMatchState match = new ChessMatchState(UUID.randomUUID(), w, "W", false, b, "B", true,
                ChessPosition.fromFen("7k/8/5QK1/8/8/8/8/8 w - - 0 1"));
        GameActionResult res = match.submitMove(w, Square.fromAlgebraic("f6"), Square.fromAlgebraic("f7"), null, match.getRevision());
        assertTrue(res.gameEnded());
        assertEquals(GameEndReason.STALEMATE, res.endReason());
        assertNull(res.winnerId());

        assertTrue(ChessPosition.fromFen("4k3/8/8/8/8/8/8/4K3 w - - 0 1").hasInsufficientMaterial());
        assertTrue(ChessPosition.fromFen("4k3/8/8/8/8/8/8/3BK3 w - - 0 1").hasInsufficientMaterial());
        assertTrue(ChessPosition.fromFen("4k3/8/8/8/8/8/8/3NK3 w - - 0 1").hasInsufficientMaterial());
        // Same-color bishops (c1 dark, f8 dark) -> insufficient
        assertTrue(ChessPosition.fromFen("5b1k/8/8/8/8/8/8/2B1K3 w - - 0 1").hasInsufficientMaterial());
        // Opposite-color bishops (c1 dark, g8 light) -> NOT insufficient
        assertFalse(ChessPosition.fromFen("6bk/8/8/8/8/8/8/2B1K3 w - - 0 1").hasInsufficientMaterial());
    }

    @Test
    void castlingBlockedThroughCheckAndEnPassant() {
        ChessPosition castleCheck = ChessPosition.fromFen("4k2r/8/8/8/8/8/4r3/R3K2R w KQ - 0 1");
        // White in check on e1 -> cannot castle either side
        assertTrue(ChessMoveGenerator.findLegalMove(castleCheck, Square.E1, Square.G1, null).isEmpty());
        assertTrue(ChessMoveGenerator.findLegalMove(castleCheck, Square.E1, Square.C1, null).isEmpty());

        ChessPosition ep = ChessPosition.fromFen("4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1");
        ChessMove epMove = ChessMoveGenerator.findLegalMove(ep, Square.fromAlgebraic("e5"), Square.fromAlgebraic("d6"), null).orElseThrow();
        assertTrue(epMove.enPassant());
        ChessPosition afterEp = ep.apply(epMove);
        assertEquals(ChessPosition.EMPTY, afterEp.pieceAt(Square.fromAlgebraic("d5")));
    }

    @Test
    void claimableThreefoldVsAutomaticFivefoldAndConcurrencyValidation() {
        UUID w = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        ChessMatchState match = new ChessMatchState(UUID.randomUUID(), w, "W", false, b, "B", true, null);

        // Reject out-of-turn & stale revision
        assertFalse(match.submitMove(b, Square.fromAlgebraic("g8"), Square.fromAlgebraic("f6"), null, match.getRevision()).accepted());
        assertFalse(match.submitMove(w, Square.fromAlgebraic("g1"), Square.fromAlgebraic("f3"), null, 999L).accepted());

        // Repeat knight moves to reach 3-fold repetition
        for (int cycle = 0; cycle < 2; cycle++) {
            assertTrue(match.submitMove(w, Square.fromAlgebraic("g1"), Square.fromAlgebraic("f3"), null, match.getRevision()).accepted());
            assertTrue(match.submitMove(b, Square.fromAlgebraic("g8"), Square.fromAlgebraic("f6"), null, match.getRevision()).accepted());
            assertTrue(match.submitMove(w, Square.fromAlgebraic("f3"), Square.fromAlgebraic("g1"), null, match.getRevision()).accepted());
            assertTrue(match.submitMove(b, Square.fromAlgebraic("f6"), Square.fromAlgebraic("g8"), null, match.getRevision()).accepted());
        }
        assertEquals(GameStatus.ACTIVE, match.getStatus()); // 3-fold is claimable, NOT automatic!
        assertTrue(match.canClaimThreefoldRepetition());

        // Continue 2 more cycles -> automatic 5-fold draw!
        for (int cycle = 0; cycle < 2; cycle++) {
            assertTrue(match.submitMove(w, Square.fromAlgebraic("g1"), Square.fromAlgebraic("f3"), null, match.getRevision()).accepted());
            assertTrue(match.submitMove(b, Square.fromAlgebraic("g8"), Square.fromAlgebraic("f6"), null, match.getRevision()).accepted());
            assertTrue(match.submitMove(w, Square.fromAlgebraic("f3"), Square.fromAlgebraic("g1"), null, match.getRevision()).accepted());
            match.submitMove(b, Square.fromAlgebraic("f6"), Square.fromAlgebraic("g8"), null, match.getRevision());
        }
        assertEquals(GameStatus.COMPLETED, match.getStatus());
        assertEquals(GameEndReason.DRAW_FIVEFOLD_REPETITION, match.getEndReason());
    }

    @Test
    void fenRoundTripAndDrawOfferAndResignAndRematch() {
        String complex = "r1bqkb1r/pppp1ppp/2n2n2/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4";
        ChessPosition pos = ChessPosition.fromFen(complex);
        assertEquals(complex, pos.toFen());

        UUID w = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        ChessMatchState match = new ChessMatchState(UUID.randomUUID(), w, "Alice", false, b, "Bob", false, pos);
        // Self draw accept rejected
        assertTrue(match.offerOrAcceptDraw(w).accepted());
        assertFalse(match.offerOrAcceptDraw(w).accepted());
        assertTrue(match.offerOrAcceptDraw(b).accepted());
        assertEquals(GameEndReason.DRAW_AGREEMENT, match.getEndReason());

        ChessMatchState rematch = match.createRematch(UUID.randomUUID(), true);
        assertEquals(b, rematch.getWhitePlayerId());
        assertEquals(w, rematch.getBlackPlayerId());
        GameActionResult resigned = rematch.resign(b);
        assertTrue(resigned.gameEnded());
        assertEquals(w, resigned.winnerId());
        assertEquals(GameEndReason.RESIGNATION, resigned.endReason());
    }

    @Test
    void pawnPromotionSupportsAllFourPieces() {
        ChessPosition promoPos = ChessPosition.fromFen("4k3/P7/8/8/8/8/8/4K3 w - - 0 1");
        for (PieceType pt : new PieceType[]{PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT}) {
            ChessMove move = ChessMoveGenerator.findLegalMove(promoPos, Square.fromAlgebraic("a7"), Square.fromAlgebraic("a8"), pt).orElseThrow();
            assertEquals(pt, move.promotion());
        }
    }
}
