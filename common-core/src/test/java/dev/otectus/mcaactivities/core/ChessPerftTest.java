package dev.otectus.mcaactivities.core;

import dev.otectus.mcaactivities.core.game.chess.ChessMoveGenerator;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChessPerftTest {

    @Test
    void standardStartingPositionPerftThroughDepthFour() {
        ChessPosition start = ChessPosition.standard();
        assertEquals(20L, ChessMoveGenerator.perft(start, 1));
        assertEquals(400L, ChessMoveGenerator.perft(start, 2));
        assertEquals(8902L, ChessMoveGenerator.perft(start, 3));
        assertEquals(197281L, ChessMoveGenerator.perft(start, 4));
    }

    @Test
    void kiwipeteTacticalPositionPerft() {
        ChessPosition kiwipete = ChessPosition.fromFen(
                "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1");
        assertEquals(48L, ChessMoveGenerator.perft(kiwipete, 1));
        assertEquals(2039L, ChessMoveGenerator.perft(kiwipete, 2));
        assertEquals(97862L, ChessMoveGenerator.perft(kiwipete, 3));
    }

    @Test
    void positionThreeHorizontalEnPassantPinPerft() {
        ChessPosition pos3 = ChessPosition.fromFen("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1");
        assertEquals(14L, ChessMoveGenerator.perft(pos3, 1));
        assertEquals(191L, ChessMoveGenerator.perft(pos3, 2));
        assertEquals(2812L, ChessMoveGenerator.perft(pos3, 3));
        assertEquals(43238L, ChessMoveGenerator.perft(pos3, 4));
    }

    @Test
    void positionFourPromotionsAndCastlingPerft() {
        ChessPosition pos4 = ChessPosition.fromFen(
                "r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1");
        assertEquals(6L, ChessMoveGenerator.perft(pos4, 1));
        assertEquals(264L, ChessMoveGenerator.perft(pos4, 2));
        assertEquals(9467L, ChessMoveGenerator.perft(pos4, 3));
    }

    @Test
    void positionFivePromotionAndChecksPerft() {
        ChessPosition pos5 = ChessPosition.fromFen(
                "rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8");
        assertEquals(44L, ChessMoveGenerator.perft(pos5, 1));
        assertEquals(1486L, ChessMoveGenerator.perft(pos5, 2));
        assertEquals(62379L, ChessMoveGenerator.perft(pos5, 3));
    }
}
