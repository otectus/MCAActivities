package dev.otectus.mcaactivities.core;

import dev.otectus.mcaactivities.core.game.chess.ChessMoveGenerator;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.chess.Square;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessDifficulty;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessSearchEngine;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class ChessAiTest {

    @Test
    void allDifficultiesReturnLegalMoves() {
        ChessPosition pos = ChessPosition.fromFen("r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 2 3");
        String origFen = pos.toFen();
        Random rng = new Random(42L);
        for (ChessDifficulty diff : ChessDifficulty.values()) {
            ChessSearchEngine engine = new ChessSearchEngine();
            ChessSearchEngine.SearchResult res = engine.search(pos, diff, 0, 0, rng, new AtomicBoolean(false));
            assertNotNull(res.bestMove());
            assertTrue(ChessMoveGenerator.generateLegalMoves(pos).contains(res.bestMove()));
        }
        assertEquals(origFen, pos.toFen());
    }

    @Test
    void findsMateInOneOnCasualAndAbove() {
        ChessPosition mateIn1 = ChessPosition.fromFen("6k1/5ppp/8/8/8/8/4Q3/6K1 w - - 0 1");
        ChessSearchEngine engine = new ChessSearchEngine();
        ChessSearchEngine.SearchResult res = engine.search(mateIn1, ChessDifficulty.CASUAL, 0, 500, new Random(1L), new AtomicBoolean(false));
        assertNotNull(res.bestMove());
        ChessPosition after = mateIn1.apply(res.bestMove());
        assertTrue(after.isInCheck(after.sideToMove()));
        assertTrue(ChessMoveGenerator.generateLegalMoves(after).isEmpty());
    }

    @Test
    void findsForcedMateInTwoOnSkilled() {
        ChessPosition mateIn2 = ChessPosition.fromFen("2r3k1/5ppp/8/8/8/8/3Q1PPP/3R2K1 w - - 0 1");
        ChessSearchEngine engine = new ChessSearchEngine();
        ChessSearchEngine.SearchResult res = engine.search(mateIn2, ChessDifficulty.SKILLED, 0, 800, new Random(1L), new AtomicBoolean(false));
        assertNotNull(res.bestMove());
        assertEquals(Square.fromAlgebraic("d2"), res.bestMove().from());
        assertEquals(Square.fromAlgebraic("d8"), res.bestMove().to());
    }

    @Test
    void cancellationFlagStopsSearchSafely() {
        ChessPosition start = ChessPosition.standard();
        ChessSearchEngine engine = new ChessSearchEngine();
        AtomicBoolean cancel = new AtomicBoolean(true);
        ChessSearchEngine.SearchResult res = engine.search(start, ChessDifficulty.EXPERT, 100_000, 2000, new Random(1L), cancel);
        assertTrue(res.cancelled());
        assertNotNull(res.bestMove());
        assertTrue(ChessMoveGenerator.generateLegalMoves(start).contains(res.bestMove()));
    }
}
