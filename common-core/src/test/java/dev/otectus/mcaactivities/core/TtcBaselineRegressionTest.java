package dev.otectus.mcaactivities.core;

import dev.otectus.mcaactivities.core.game.chess.ChessMatchState;
import dev.otectus.mcaactivities.core.game.chess.ChessMove;
import dev.otectus.mcaactivities.core.game.chess.ChessMoveGenerator;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.chess.Square;
import dev.otectus.mcaactivities.core.game.ttc.ConnectFourMatchState;
import dev.otectus.mcaactivities.core.game.ttc.TicTacToeAi;
import dev.otectus.mcaactivities.core.game.ttc.TicTacToeMatchState;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Reproducible T1-T6 baseline and acceptance tests for MCA: Activities x Table Top Craft.
 */
class TtcBaselineRegressionTest {
    private static final int[][] TTT_LINES = {
            {0, 1, 2}, {3, 4, 5}, {6, 7, 8},
            {0, 3, 6}, {1, 4, 7}, {2, 5, 8},
            {0, 4, 8}, {2, 4, 6}
    };

    private static boolean tttWin(char[] b, char mark) {
        for (int[] l : TTT_LINES) {
            if (b[l[0]] == mark && b[l[1]] == mark && b[l[2]] == mark) return true;
        }
        return false;
    }

    private static boolean tttFull(char[] b) {
        for (char c : b) if (c == '-') return false;
        return true;
    }

    /** Independent win/draw/loss minimax oracle (+1 side-to-move wins, 0 draw, -1 side-to-move loses). */
    private static int oracleValue(char[] board, char turn, Map<String, Integer> memo) {
        String key = new String(board) + turn;
        Integer cached = memo.get(key);
        if (cached != null) return cached;
        char opp = turn == 'X' ? 'O' : 'X';
        if (tttWin(board, opp)) {
            memo.put(key, -1);
            return -1;
        }
        if (tttWin(board, turn)) {
            memo.put(key, 1);
            return 1;
        }
        if (tttFull(board)) {
            memo.put(key, 0);
            return 0;
        }
        int best = -2;
        for (int i = 0; i < 9; i++) {
            if (board[i] == '-') {
                board[i] = turn;
                int val = -oracleValue(board, opp, memo);
                board[i] = '-';
                if (val > best) best = val;
            }
        }
        memo.put(key, best);
        return best;
    }

    @Test
    void t1TicTacToeOracleZeroSuboptimalExpert() {
        Map<String, Character> reachable = new LinkedHashMap<>();
        Queue<String> queue = new ArrayDeque<>();
        String start = "---------";
        reachable.put(start, 'X');
        queue.add(start);

        int nonterminal = 0;
        while (!queue.isEmpty()) {
            String s = queue.poll();
            char turn = reachable.get(s);
            char[] b = s.toCharArray();
            if (tttWin(b, 'X') || tttWin(b, 'O') || tttFull(b)) {
                continue;
            }
            nonterminal++;
            char next = turn == 'X' ? 'O' : 'X';
            for (int i = 0; i < 9; i++) {
                if (b[i] == '-') {
                    b[i] = turn;
                    String ns = new String(b);
                    b[i] = '-';
                    if (!reachable.containsKey(ns)) {
                        reachable.put(ns, next);
                        queue.add(ns);
                    }
                }
            }
        }

        assertEquals(5478, reachable.size(), "Reachable Tic-Tac-Toe state count");
        assertEquals(4520, nonterminal, "Reachable nonterminal Tic-Tac-Toe state count");

        Map<String, Integer> memo = new HashMap<>();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        Random rng = new Random(42L);
        int suboptimal = 0;
        int illegal = 0;

        for (Map.Entry<String, Character> e : reachable.entrySet()) {
            char[] b = e.getKey().toCharArray();
            char turn = e.getValue();
            if (tttWin(b, 'X') || tttWin(b, 'O') || tttFull(b)) continue;

            String formatted = e.getKey().substring(0, 3) + "/" + e.getKey().substring(3, 6) + "/" + e.getKey().substring(6, 9);
            TicTacToeMatchState st = new TicTacToeMatchState(UUID.randomUUID(), p1, "X", turn == 'X', p2, "O", turn == 'O');
            st.loadFromTtcGameString(formatted);

            int bestVal = oracleValue(b, turn, memo);
            int chosen = TicTacToeAi.chooseCell(st, 3, rng);
            if (chosen < 0 || chosen >= 9 || b[chosen] != '-') {
                illegal++;
                continue;
            }
            b[chosen] = turn;
            int chosenVal = -oracleValue(b, turn == 'X' ? 'O' : 'X', memo);
            b[chosen] = '-';
            if (chosenVal < bestVal) {
                suboptimal++;
            }
        }

        assertEquals(0, illegal, "Expert must make zero illegal moves");
        assertEquals(0, suboptimal, "Expert made " + suboptimal + " outcome-suboptimal choices out of 4520");
    }

    @Test
    void t2TicTacToeDiagonalForkDefense() {
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        TicTacToeMatchState st = new TicTacToeMatchState(UUID.randomUUID(), p1, "X", false, p2, "O", true);
        st.loadFromTtcGameString("X--/-O-/--X");
        assertEquals(2, st.getTurn(), "O should be to move");

        int chosen = TicTacToeAi.chooseCell(st, 3, new Random(42L));
        assertTrue(chosen == 1 || chosen == 3 || chosen == 5 || chosen == 7,
                "Expert O must choose an edge {1,3,5,7} against opposite-corner fork, chose " + chosen);
    }

    @Test
    void t3ConnectFourStackedDiscsOrderDistinguished() {
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();

        ConnectFourMatchState seqA = new ConnectFourMatchState(UUID.randomUUID(), p1, "G", false, p2, "I", true);
        assertTrue(seqA.dropPiece(p1, 1, seqA.getRevision()).accepted());
        assertTrue(seqA.dropPiece(p2, 0, seqA.getRevision()).accepted());
        assertTrue(seqA.dropPiece(p1, 0, seqA.getRevision()).accepted());
        assertEquals("ig----/g-----/------/------/------/------/------", seqA.toTtcGameString());

        ConnectFourMatchState seqB = new ConnectFourMatchState(UUID.randomUUID(), p1, "G", false, p2, "I", true);
        assertTrue(seqB.dropPiece(p1, 0, seqB.getRevision()).accepted());
        assertTrue(seqB.dropPiece(p2, 0, seqB.getRevision()).accepted());
        assertTrue(seqB.dropPiece(p1, 1, seqB.getRevision()).accepted());
        assertEquals("gi----/g-----/------/------/------/------/------", seqB.toTtcGameString());
        assertNotEquals(seqA.toTtcGameString(), seqB.toTtcGameString());
    }

    @Test
    void t4ChessThreefoldRepetitionPreservedAcrossRestore() {
        UUID w = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        ChessMatchState match = new ChessMatchState(UUID.randomUUID(), w, "W", false, b, "B", true, ChessPosition.standard());
        for (int i = 0; i < 2; i++) {
            assertTrue(match.submitMove(w, Square.fromAlgebraic("g1"), Square.fromAlgebraic("f3"), null, match.getRevision()).accepted());
            assertTrue(match.submitMove(b, Square.fromAlgebraic("g8"), Square.fromAlgebraic("f6"), null, match.getRevision()).accepted());
            assertTrue(match.submitMove(w, Square.fromAlgebraic("f3"), Square.fromAlgebraic("g1"), null, match.getRevision()).accepted());
            assertTrue(match.submitMove(b, Square.fromAlgebraic("f6"), Square.fromAlgebraic("g8"), null, match.getRevision()).accepted());
        }
        assertTrue(match.canClaimThreefoldRepetition(), "Threefold should be claimable before restore");

        ChessMatchState restored = new ChessMatchState(match.getMatchId(), w, "W", false, b, "B", true,
                ChessPosition.fromFen(match.getPosition().toFen()));
        restored.restoreHistoryAndRepetition(
                match.getUciHistory(), match.getSanHistory(),
                match.getStatus(), match.getEndReason(), match.getWinnerId(),
                match.getLastFrom(), match.getLastTo(), match.getRevision());

        assertTrue(restored.canClaimThreefoldRepetition(),
                "Threefold repetition claim must remain true after restoreHistoryAndRepetition");
    }

    @Test
    void t5StandardPositionPerftDepth1To4() {
        ChessPosition start = ChessPosition.standard();
        assertEquals(20L, ChessMoveGenerator.perft(start, 1));
        assertEquals(400L, ChessMoveGenerator.perft(start, 2));
        assertEquals(8902L, ChessMoveGenerator.perft(start, 3));
        assertEquals(197281L, ChessMoveGenerator.perft(start, 4));
    }

    @Test
    void t6KiwipetePerftDepth1To4() {
        ChessPosition kiwipete = ChessPosition.fromFen(
                "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1");
        assertEquals(48L, ChessMoveGenerator.perft(kiwipete, 1));
        assertEquals(2039L, ChessMoveGenerator.perft(kiwipete, 2));
        assertEquals(97862L, ChessMoveGenerator.perft(kiwipete, 3));
        assertEquals(4085603L, ChessMoveGenerator.perft(kiwipete, 4));
    }
}
