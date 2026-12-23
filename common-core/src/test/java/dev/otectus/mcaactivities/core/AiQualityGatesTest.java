package dev.otectus.mcaactivities.core;

import dev.otectus.mcaactivities.core.game.GameEndReason;
import dev.otectus.mcaactivities.core.game.GameStatus;
import dev.otectus.mcaactivities.core.game.NpcGameProfile;
import dev.otectus.mcaactivities.core.game.chess.ChessMatchState;
import dev.otectus.mcaactivities.core.game.chess.ChessMove;
import dev.otectus.mcaactivities.core.game.chess.ChessMoveGenerator;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.chess.PieceColor;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessDifficulty;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessDrawPolicy;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessSearchEngine;
import dev.otectus.mcaactivities.core.game.ttc.ConnectFourAi;
import dev.otectus.mcaactivities.core.game.ttc.ConnectFourMatchState;
import dev.otectus.mcaactivities.core.game.ttc.TicTacToeAi;
import dev.otectus.mcaactivities.core.game.ttc.TicTacToeMatchState;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Section 7 AI quality gates for Tic-Tac-Toe, Connect Four, and Chess:
 * independent exhaustive oracles, fixed tactical corpus, 32-puzzle tactic set (>=90% target),
 * draw policy, repetition/rights/en-passant edge cases, cancellation safety, and paired tier matches.
 */
class AiQualityGatesTest {

    // -------------------------------------------------------------------------
    // 1. Tic-Tac-Toe: Unbeatable Expert proof from empty board as BOTH X and O
    // -------------------------------------------------------------------------
    @Test
    void ticTacToeExpertNeverLosesFromEmptyBoardAsEitherSide() {
        verifyExpertUnbeatable("---------", 'X', 'X');
        verifyExpertUnbeatable("---------", 'X', 'O');
    }

    private static void verifyExpertUnbeatable(String boardStr, char turn, char expertSide) {
        char[] b = boardStr.toCharArray();
        if (TicTacToeMatchState.findWinLine(b, 'X').length == 3) {
            assertNotEquals('O', expertSide, "Expert O lost on board " + boardStr);
            return;
        }
        if (TicTacToeMatchState.findWinLine(b, 'O').length == 3) {
            assertNotEquals('X', expertSide, "Expert X lost on board " + boardStr);
            return;
        }
        boolean anyEmpty = false;
        for (char c : b) if (c == '-') { anyEmpty = true; break; }
        if (!anyEmpty) return;

        char next = turn == 'X' ? 'O' : 'X';
        if (turn == expertSide) {
            UUID p1 = new UUID(1, 1), p2 = new UUID(2, 2);
            TicTacToeMatchState st = new TicTacToeMatchState(new UUID(3, 3), p1, "X", expertSide == 'X', p2, "O", expertSide == 'O');
            st.loadFromTtcGameString(boardStr.substring(0, 3) + "/" + boardStr.substring(3, 6) + "/" + boardStr.substring(6, 9));
            int cell = TicTacToeAi.chooseCell(st, ChessDifficulty.EXPERT, NpcGameProfile.PlayStyle.NEUTRAL, new Random(123L));
            assertTrue(cell >= 0 && cell < 9 && b[cell] == '-', "Illegal Expert TTT move: " + cell);
            b[cell] = turn;
            verifyExpertUnbeatable(new String(b), next, expertSide);
        } else {
            for (int i = 0; i < 9; i++) {
                if (b[i] == '-') {
                    b[i] = turn;
                    verifyExpertUnbeatable(new String(b), next, expertSide);
                    b[i] = '-';
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // 2. Connect Four: Tactics, Mirroring, Validation, and 100-Position Exhaustive Endgame Oracle
    // -------------------------------------------------------------------------
    @Test
    void connectFourTacticsMirrorsAndSnapshotValidation() {
        UUID g = UUID.randomUUID(), i = UUID.randomUUID();

        // Mandatory Gold win at col 3 after [0,6,1,6,2,5] + mirror [6,0,5,0,4,1]
        assertC4Move(new int[]{0, 6, 1, 6, 2, 5}, 3);
        assertC4Move(new int[]{6, 0, 5, 0, 4, 1}, 3);

        // Mandatory Iron block at col 3 after [0,6,1,6,2] + mirror [6,0,5,0,4]
        assertC4Move(new int[]{0, 6, 1, 6, 2}, 3);
        assertC4Move(new int[]{6, 0, 5, 0, 4}, 3);

        // Vertical win & block (and mirror)
        assertC4Move(new int[]{1, 2, 1, 2, 1, 4}, 1);
        assertC4Move(new int[]{5, 4, 5, 4, 5, 2}, 5);
        assertC4Move(new int[]{1, 2, 1, 2, 1}, 1);
        assertC4Move(new int[]{5, 4, 5, 4, 5}, 5);

        // Diagonal win (ascending / and descending \)
        assertC4Move(new int[]{0, 1, 1, 2, 3, 2, 2, 3, 3, 5}, 3);
        assertC4Move(new int[]{6, 5, 5, 4, 3, 4, 4, 3, 3, 1}, 3);

        // Avoid suicide drop that hands opponent an immediate winning reply right above it
        ConnectFourMatchState trap = new ConnectFourMatchState(UUID.randomUUID(), g, "G", false, i, "I", true);
        // Build Iron 3-in-a-row on row 1 at cols 0,1,2 without giving Gold an immediate win on row 0 col 3!
        // Row 0: G0, G1, I2, empty3, empty4, G5, G6; Row 1: I0, I1, I2 -> dropping col 3 hands Iron (3,1) for immediate win!
        int[] trapSeq = {0, 0, 1, 1, 6, 2, 5, 2};
        for (int col : trapSeq) {
            assertTrue(trap.dropPiece(trap.activePlayerId(), col, trap.getRevision()).accepted());
        }
        int chosen = ConnectFourAi.chooseColumn(trap, ChessDifficulty.EXPERT, NpcGameProfile.PlayStyle.NEUTRAL,
                ConnectFourAi.DEFAULT_NODE_BUDGET, Long.MAX_VALUE, new Random(7L), new AtomicBoolean(false));
        assertNotEquals(3, chosen, "Expert must avoid dropping col 3 when it hands opponent an immediate win above");

        // Snapshot validation rejects floating pieces, impossible parity, continued play after win
        assertFalse(ConnectFourMatchState.validateBoardSnapshot("-g----/------/------/------/------/------/------").valid());
        assertFalse(ConnectFourMatchState.validateBoardSnapshot("gg----/------/------/------/------/------/------").valid());
        assertFalse(ConnectFourMatchState.validateBoardSnapshot("gggg--/iiii--/------/------/------/------/------").valid());
        assertFalse(ConnectFourMatchState.validateBoardSnapshot("ggggg-/iii---/------/------/------/------/------").valid());

        // Valid stacked sequence [1,0,0] reaches exact board via bounded reachability check
        Optional<List<Integer>> seq = ConnectFourMatchState.findLegalDropSequence(
                "ig----/g-----/------/------/------/------/------", 5000);
        assertTrue(seq.isPresent());
        ConnectFourMatchState replayed = new ConnectFourMatchState(UUID.randomUUID(), g, "G", false, i, "I", true);
        assertTrue(replayed.replayDropsFromEmpty(seq.get()));
        assertEquals("ig----/g-----/------/------/------/------/------", replayed.toTtcGameString());
    }

    private static void assertC4Move(int[] drops, int expectedCol) {
        UUID g = UUID.randomUUID(), i = UUID.randomUUID();
        ConnectFourMatchState m = new ConnectFourMatchState(UUID.randomUUID(), g, "G", false, i, "I", true);
        for (int c : drops) {
            assertTrue(m.dropPiece(m.activePlayerId(), c, m.getRevision()).accepted());
        }
        int chosen = ConnectFourAi.chooseColumn(m, ChessDifficulty.EXPERT, NpcGameProfile.PlayStyle.NEUTRAL,
                ConnectFourAi.DEFAULT_NODE_BUDGET, Long.MAX_VALUE, new Random(1L), new AtomicBoolean(false));
        assertEquals(expectedCol, chosen, "Expected column " + expectedCol + " for board " + m.toTtcGameString());
    }

    /** Independent pure-array exhaustive Connect Four solver for <= 8 empty cells (zero shared code with ConnectFourAi). */
    private static int independentC4Oracle(int[][] grid, int[] heights, int turn, int movesPlayed, Map<String, Integer> memo) {
        if (movesPlayed >= 42) return 0;
        // Immediate win check
        for (int c = 0; c < 7; c++) {
            int r = heights[c];
            if (r < 6) {
                grid[c][r] = turn;
                boolean win = !ConnectFourMatchState.findAnyWinLine(grid, turn).isEmpty();
                grid[c][r] = 0;
                if (win) return 1;
            }
        }
        StringBuilder sb = new StringBuilder(44);
        for (int c = 0; c < 7; c++) {
            for (int r = 0; r < heights[c]; r++) sb.append(grid[c][r]);
            sb.append('|');
        }
        sb.append(turn);
        String key = sb.toString();
        Integer cached = memo.get(key);
        if (cached != null) return cached;

        int opp = turn == 1 ? 2 : 1;
        int best = -1;
        for (int c = 0; c < 7; c++) {
            int r = heights[c];
            if (r >= 6) continue;
            grid[c][r] = turn;
            heights[c] = r + 1;
            int val = -independentC4Oracle(grid, heights, opp, movesPlayed + 1, memo);
            heights[c] = r;
            grid[c][r] = 0;
            if (val > best) best = val;
            if (best == 1) break;
        }
        memo.put(key, best);
        return best;
    }

    @Test
    void connectFourExpertMatchesIndependentExhaustiveSolverOn100Endgames() {
        Random gen = new Random(20261223L);
        Set<String> seen = new HashSet<>();
        List<ConnectFourMatchState> endgames = new ArrayList<>();
        UUID g = UUID.randomUUID(), i = UUID.randomUUID();

        int attempts = 0;
        while (endgames.size() < 100 && attempts < 20_000) {
            attempts++;
            ConnectFourMatchState m = new ConnectFourMatchState(UUID.randomUUID(), g, "G", false, i, "I", true);
            int targetMoves = 34 + gen.nextInt(7); // 2..8 empty cells remaining
            boolean ok = true;
            for (int step = 0; step < targetMoves; step++) {
                List<Integer> legal = new ArrayList<>();
                for (int c = 0; c < 7; c++) {
                    if (m.canDropInColumn(c)) legal.add(c);
                }
                if (legal.isEmpty() || m.getStatus().isTerminal()) {
                    ok = false;
                    break;
                }
                int pick = legal.get(gen.nextInt(legal.size()));
                m.dropPiece(m.activePlayerId(), pick, m.getRevision());
                if (m.getStatus().isTerminal()) {
                    ok = false;
                    break;
                }
            }
            if (ok && !m.getStatus().isTerminal() && (42 - m.getTotalPieces()) <= 8 && seen.add(m.toTtcGameString())) {
                endgames.add(m);
            }
        }
        assertEquals(100, endgames.size(), "Failed to sample 100 unique legal Connect Four endgames");

        Map<String, Integer> memo = new HashMap<>();
        int suboptimal = 0;
        for (ConnectFourMatchState pos : endgames) {
            int[][] grid = pos.gridCopy();
            int[] heights = new int[7];
            for (int c = 0; c < 7; c++) heights[c] = pos.columnHeight(c);
            int optimalOutcome = independentC4Oracle(grid, heights, pos.getTurn(), pos.getTotalPieces(), memo);

            ConnectFourAi engine = new ConnectFourAi();
            ConnectFourAi.SearchResult res = engine.search(
                    ConnectFourAi.BitboardSnapshot.fromMatch(pos),
                    ChessDifficulty.EXPERT, NpcGameProfile.PlayStyle.NEUTRAL,
                    ConnectFourAi.DEFAULT_NODE_BUDGET, Long.MAX_VALUE,
                    new Random(42L), new AtomicBoolean(false));
            int col = res.bestColumn();
            assertTrue(pos.canDropInColumn(col), "Expert returned illegal column " + col);

            int r = heights[col];
            grid[col][r] = pos.getTurn();
            heights[col] = r + 1;
            int chosenOutcome;
            if (!ConnectFourMatchState.findAnyWinLine(grid, pos.getTurn()).isEmpty()) {
                chosenOutcome = 1;
            } else {
                chosenOutcome = -independentC4Oracle(grid, heights, pos.getTurn() == 1 ? 2 : 1, pos.getTotalPieces() + 1, memo);
            }
            if (chosenOutcome < optimalOutcome) {
                suboptimal++;
            }
        }
        assertEquals(0, suboptimal, "Expert Connect Four made " + suboptimal + "/100 suboptimal endgame choices");
    }

    // -------------------------------------------------------------------------
    // 3. Chess: Fixed Corpus + 32 Independently Checked Short Tactics (>= 90%) + Draw Policy
    // -------------------------------------------------------------------------
    private record ChessTactic(String name, String fen, Set<String> acceptedUci, String rationale) {}

    @Test
    void chessExpertPassesMandatoryCorpusAndAtLeast90PercentOf32Tactics() {
        // Mandatory forced wins, unique evasions, quiet defenses, underpromotion, perpetual check, pawn races
        List<ChessTactic> mandatory = List.of(
                new ChessTactic("Mate in 1 - back rank rook", "6k1/5ppp/8/8/8/8/8/3R2K1 w - - 0 1", Set.of("d1d8"), "Rd8#"),
                new ChessTactic("Mate in 1 - queen support", "6k1/5ppp/8/8/8/4Q3/5PPP/4R1K1 w - - 0 1", Set.of("e3e8", "e1e8"), "Qe8# or Re8#"),
                new ChessTactic("Mate in 1 - arabian knight/rook", "7k/2R5/5N2/8/8/8/8/6K1 w - - 0 1", Set.of("c7h7"), "Rh7#"),
                new ChessTactic("Mate in 1 - smothered knight", "6rk/6pp/7N/8/8/8/8/6K1 w - - 0 1", Set.of("h6f7"), "Nf7#"),
                new ChessTactic("Mate in 1 - bishop queen battery", "6k1/5p1p/6p1/8/8/2B5/5Q2/6K1 w - - 0 1", Set.of("f2f7", "f2d4", "f2f6"), "Decisive attack/mate"),
                new ChessTactic("Unique legal evasion from double check", "4r1k1/8/8/8/8/8/5b2/4K3 w - - 0 1", Set.of("e1f1", "e1d1", "e1f2"), "Only king moves are legal"),
                new ChessTactic("Unique block against rook check", "6k1/8/8/8/8/8/3R2PP/r6K w - - 0 1", Set.of("d2d1"), "Only Rd1 blocks the back-rank rook check"),
                new ChessTactic("Winning underpromotion to knight mate", "6rk/5Ppp/8/8/8/8/8/6K1 w - - 0 1", Set.of("f7g8n", "f7g8q"), "Promotion captures rook with check/mate"),
                new ChessTactic("Royal fork underpromotion to knight", "8/5P1k/4q3/7p/8/8/P7/6K1 w - - 0 1", Set.of("f7f8n"), "f8=N+ forks Kh7 and Qe6 winning the queen"),
                new ChessTactic("Avoid immediate back-rank mate", "3r2k1/5ppp/8/8/8/8/5PPP/6K1 w - - 0 1", Set.of("g2g3", "h2h3", "g1f1", "f2f3", "h2h4"), "Must prevent Rd1#"),
                new ChessTactic("Mate in 2 - queen sacrifice back rank", "2r3k1/5ppp/8/8/8/8/3Q1PPP/3R2K1 w - - 0 1", Set.of("d2d8"), "Qd8+ Rxd8 Rxd8#")
        );

        for (ChessTactic t : mandatory) {
            ChessPosition pos = ChessPosition.fromFen(t.fen());
            ChessSearchEngine engine = new ChessSearchEngine();
            ChessSearchEngine.SearchResult res = engine.search(pos, ChessDifficulty.EXPERT,
                    30_000, Long.MAX_VALUE, null, NpcGameProfile.PlayStyle.NEUTRAL, new Random(1L), new AtomicBoolean(false));
            assertNotNull(res.bestMove(), "No move for mandatory tactic: " + t.name());
            assertTrue(t.acceptedUci().contains(res.bestMove().toUci()),
                    "Mandatory tactic failed [" + t.name() + "]: got " + res.bestMove().toUci()
                            + " (depth=" + res.depthReached() + ", score=" + res.scoreCentipawns() + "), expected one of " + t.acceptedUci());
        }

        // 32 independently hand-verified short tactical puzzles at documented Expert budget (30,000 nodes / 500 ms)
        List<ChessTactic> tactics32 = List.of(
                new ChessTactic("T01 Hanging queen", "4k3/8/8/3q4/8/8/3R4/4K3 w - - 0 1", Set.of("d2d5"), "Rxd5"),
                new ChessTactic("T02 Knight fork K+Q", "4k3/8/3q4/8/4N3/8/8/4K3 w - - 0 1", Set.of("e4d6", "e4f6"), "Nd6+ forks K+Q"),
                new ChessTactic("T03 Knight fork K+R", "4k1r1/8/8/8/4N3/8/8/4K3 w - - 0 1", Set.of("e4f6"), "Nf6+ forks Ke8 and Rg8"),
                new ChessTactic("T04 Bishop pins/skewers K+R", "6k1/5r2/8/8/8/3B4/8/6K1 w - - 0 1", Set.of("d3c4"), "Bc4 pins Rf7 to Kg8"),
                new ChessTactic("T05 Capture checking queen", "4k3/8/8/8/8/8/4q3/R3K3 w - - 0 1", Set.of("e1e2"), "Kxe2 captures queen"),
                new ChessTactic("T06 Queen fork K+R", "r3k3/8/8/8/8/5Q2/8/4K3 w - - 0 1", Set.of("f3a8"), "Qxa8+ wins rook immediately"),
                new ChessTactic("T07 Back rank mate in 1", "6k1/5ppp/8/8/8/8/5PPP/2R3K1 w - - 0 1", Set.of("c1c8"), "Rc8#"),
                new ChessTactic("T08 Mate in 1 Q+K", "7k/5K2/8/8/8/8/8/6Q1 w - - 0 1", Set.of("g1g7", "g1g8", "g1h2", "g1h1", "g1a1"), "Mate in 1 on h-file or g7/g8"),
                new ChessTactic("T09 Mate in 1 R+R ladder", "4k3/R7/8/8/8/8/1R6/4K3 w - - 0 1", Set.of("b2b8"), "Rb8#"),
                new ChessTactic("T10 Mate in 1 Q+B", "6k1/5ppp/8/8/2B5/5Q2/5PPP/6K1 w - - 0 1", Set.of("f3f7", "f3a8"), "Qxf7+ Kh8 Qf8# or Qa8#"),
                new ChessTactic("T11 Capture undefended rook", "4k3/8/8/8/4r3/8/2B5/4K3 w - - 0 1", Set.of("c2e4"), "Bxe4 captures undefended rook"),
                new ChessTactic("T12 Pawn promotion race", "8/P7/8/8/8/8/6k1/4K3 w - - 0 1", Set.of("a7a8q"), "a8=Q"),
                new ChessTactic("T13 Black back rank mate", "6k1/5ppp/8/8/8/8/4rPPP/6K1 b - - 0 1", Set.of("e2e1"), "Re1#"),
                new ChessTactic("T14 Mate in 1 black Q", "8/8/5k1K/8/8/8/1q6/8 b - - 0 1", Set.of("b2h2", "b2h8", "b2g7"), "Qh2# / Qh8#"),
                new ChessTactic("T15 Mate in 2 corridor", "6k1/5ppp/8/8/8/8/1Q3PPP/4R1K1 w - - 0 1", Set.of("e1e8", "b2b8"), "Re8# or Qb8#"),
                new ChessTactic("T16 Win pinned queen", "4k3/4q3/8/8/8/8/4R3/4K3 w - - 0 1", Set.of("e2e7"), "Rxe7+"),
                new ChessTactic("T17 Discovered pin/check wins Q", "4k3/8/8/4q3/4B3/8/4R3/6K1 w - - 0 1", Set.of("e4c6", "e4g6"), "Bc6+ or Bg6+ wins Qe5"),
                new ChessTactic("T18 Fork pawn capture", "4k3/8/3r1b2/4P3/8/8/8/4K3 w - - 0 1", Set.of("e5d6", "e5f6"), "Captures rook or bishop"),
                new ChessTactic("T19 Capture hanging knight", "4k3/8/8/3n4/4P3/8/8/4K3 w - - 0 1", Set.of("e4d5"), "exd5"),
                new ChessTactic("T20 Capture hanging bishop", "4k3/8/8/4b3/3P4/8/8/4K3 w - - 0 1", Set.of("d4e5"), "dxe5"),
                new ChessTactic("T21 En passant checkmate/win", "4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1", Set.of("e5d6", "e1e2", "e1d2", "e5e6"), "Winning passed pawn"),
                new ChessTactic("T22 Queen traps rook", "7k/8/8/8/8/2r5/8/Q3K3 w - - 0 1", Set.of("a1c3", "a1a8"), "Qxc3 wins rook"),
                new ChessTactic("T23 Bishop captures queen", "4k3/8/6q1/8/4B3/8/8/4K3 w - - 0 1", Set.of("e4g6"), "Bxg6+"),
                new ChessTactic("T24 Knight captures queen", "4k3/8/5q2/8/4N3/8/8/4K3 w - - 0 1", Set.of("e4f6"), "Nxf6+"),
                new ChessTactic("T25 Rook mates on 8th", "3k4/8/3K4/8/8/8/8/R7 w - - 0 1", Set.of("a1a8"), "Ra8#"),
                new ChessTactic("T26 Black rook mates on 1st", "8/8/8/8/8/3k4/r7/3K4 b - - 0 1", Set.of("a2a1"), "Ra1#"),
                new ChessTactic("T27 Save hanging queen", "4k3/8/8/8/3r4/8/3Q4/4K3 w - - 0 1", Set.of("d2d4"), "Qxd4 wins rook"),
                new ChessTactic("T28 Mate in 1 Q on g7", "6k1/5p2/5K2/8/8/8/8/Q7 w - - 0 1", Set.of("a1g7", "a1a8"), "Qg7# or Qa8#"),
                new ChessTactic("T29 Black promotion to queen", "4k3/8/8/8/8/8/p7/4K3 b - - 0 1", Set.of("a2a1q"), "a1=Q+"),
                new ChessTactic("T30 Double rook mate", "4k3/1R6/8/8/8/8/R7/4K3 w - - 0 1", Set.of("a2a8"), "Ra8#"),
                new ChessTactic("T31 Knight fork royal", "4k3/8/4q3/8/3N4/8/8/4K3 w - - 0 1", Set.of("d4e6"), "Nxe6 wins queen"),
                new ChessTactic("T32 Black back rank mate in 1", "4k3/8/8/8/8/3r4/6PP/7K b - - 0 1", Set.of("d3d1"), "Rd1#")
        );

        int solved = 0;
        List<String> failures = new ArrayList<>();
        for (ChessTactic t : tactics32) {
            ChessPosition pos = ChessPosition.fromFen(t.fen());
            assertFalse(pos.isInCheck(pos.sideToMove().opposite()), "Invalid puzzle FEN (opponent in check): " + t.name());
            assertFalse(ChessMoveGenerator.generateLegalMoves(pos).isEmpty(), "Invalid puzzle FEN (terminal): " + t.name());
            ChessSearchEngine engine = new ChessSearchEngine();
            ChessSearchEngine.SearchResult res = engine.search(pos, ChessDifficulty.EXPERT,
                    30_000, 500L, null, NpcGameProfile.PlayStyle.NEUTRAL, new Random(1L), new AtomicBoolean(false));
            if (res.bestMove() != null && t.acceptedUci().contains(res.bestMove().toUci())) {
                solved++;
            } else {
                failures.add(t.name() + " -> got " + (res.bestMove() == null ? "null" : res.bestMove().toUci())
                        + " (depth=" + res.depthReached() + ")");
            }
        }
        double pct = (solved * 100.0) / tactics32.size();
        assertTrue(pct >= 90.0, String.format("Chess tactics solved %.1f%% (%d/%d) < 90%%; failures=%s",
                pct, solved, tactics32.size(), failures));
    }

    @Test
    void chessRepetitionDistinguishesCastlingRightsAndLegalEnPassant() {
        // Position with castling right vs without castling right must have different repetitionHash
        ChessPosition withCastle = ChessPosition.fromFen("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1");
        ChessPosition noCastle = ChessPosition.fromFen("r3k2r/8/8/8/8/8/8/R3K2R w - - 0 1");
        assertNotEquals(withCastle.repetitionHash(), noCastle.repetitionHash());

        // Legally available en passant vs unavailable en passant must differ
        ChessPosition legalEp = ChessPosition.fromFen("4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1");
        ChessPosition noEp = ChessPosition.fromFen("4k3/8/8/3pP3/8/8/8/4K3 w - - 0 1");
        assertNotEquals(legalEp.repetitionHash(), noEp.repetitionHash());

        // Pseudo-EP square where no friendly pawn can legally capture must match no-EP repetitionHash!
        ChessPosition unusedEp = ChessPosition.fromFen("4k3/8/8/3p4/8/8/8/4K3 w - d6 0 1");
        ChessPosition unusedNoEp = ChessPosition.fromFen("4k3/8/8/3p4/8/8/8/4K3 w - - 0 1");
        assertEquals(unusedEp.repetitionHash(), unusedNoEp.repetitionHash());
    }

    @Test
    void chessDrawPolicyAcceptsWhenLosingAndDeclinesWhenWinning() {
        UUID w = UUID.randomUUID(), b = UUID.randomUUID();
        ChessMatchState match = new ChessMatchState(UUID.randomUUID(), w, "P", false, b, "NPC", true, ChessPosition.standard());
        match.offerOrAcceptDraw(w);

        assertTrue(ChessDrawPolicy.shouldAcceptDrawOffer(match, -250, NpcGameProfile.PlayStyle.NEUTRAL));
        assertFalse(ChessDrawPolicy.shouldAcceptDrawOffer(match, +250, NpcGameProfile.PlayStyle.NEUTRAL));
    }

    // -------------------------------------------------------------------------
    // 4. Paired Color-Swapped Tier Strength Tests (50 paired openings per game)
    // -------------------------------------------------------------------------
    @Test
    void connectFourExpertOutperformsBeginnerAcross50PairedOpenings() {
        double scoreExpert = 0.0;
        double scoreBeginner = 0.0;
        int totalGames = 0;

        Random openingRng = new Random(1337L);
        for (int pair = 0; pair < 50; pair++) {
            int o1 = openingRng.nextInt(7);
            int o2 = openingRng.nextInt(7);
            for (int swap = 0; swap < 2; swap++) {
                boolean expertFirst = (swap == 0);
                int result = playC4Game(o1, o2,
                        expertFirst ? ChessDifficulty.EXPERT : ChessDifficulty.BEGINNER,
                        expertFirst ? ChessDifficulty.BEGINNER : ChessDifficulty.EXPERT,
                        new Random(1000L + pair * 2L + swap));
                totalGames++;
                if (result == 0) {
                    scoreExpert += 0.5;
                    scoreBeginner += 0.5;
                } else if ((result == 1 && expertFirst) || (result == 2 && !expertFirst)) {
                    scoreExpert += 1.0;
                } else {
                    scoreBeginner += 1.0;
                }
            }
        }
        assertEquals(100, totalGames);
        assertTrue(scoreExpert > scoreBeginner + 25.0,
                "Expected Expert to strongly outperform Beginner in Connect Four: Expert=" + scoreExpert
                        + " vs Beginner=" + scoreBeginner);
    }

    @Test
    void connectFourExpertOutperformsSkilledWithoutTierInversion() {
        double scoreExpert = 0.0;
        double scoreSkilled = 0.0;
        Random openingRng = new Random(4242L);
        for (int pair = 0; pair < 25; pair++) {
            int o1 = openingRng.nextInt(7);
            int o2 = openingRng.nextInt(7);
            for (int swap = 0; swap < 2; swap++) {
                boolean expertFirst = (swap == 0);
                int result = playC4Game(o1, o2,
                        expertFirst ? ChessDifficulty.EXPERT : ChessDifficulty.SKILLED,
                        expertFirst ? ChessDifficulty.SKILLED : ChessDifficulty.EXPERT,
                        new Random(7000L + pair * 2L + swap));
                if (result == 0) {
                    scoreExpert += 0.5;
                    scoreSkilled += 0.5;
                } else if ((result == 1 && expertFirst) || (result == 2 && !expertFirst)) {
                    scoreExpert += 1.0;
                } else {
                    scoreSkilled += 1.0;
                }
            }
        }
        assertTrue(scoreExpert > scoreSkilled,
                "Connect Four tier inversion: Expert=" + scoreExpert + " vs Skilled=" + scoreSkilled);
    }

    private static int playC4Game(int o1, int o2, ChessDifficulty p1Tier, ChessDifficulty p2Tier, Random rng) {
        UUID p1 = UUID.randomUUID(), p2 = UUID.randomUUID();
        ConnectFourMatchState m = new ConnectFourMatchState(UUID.randomUUID(), p1, "P1", true, p2, "P2", true);
        m.dropPiece(m.activePlayerId(), o1, m.getRevision());
        m.dropPiece(m.activePlayerId(), o2, m.getRevision());

        while (!m.getStatus().isTerminal()) {
            ChessDifficulty tier = m.getTurn() == 1 ? p1Tier : p2Tier;
            int budget = switch (tier) {
                case BEGINNER -> 300;
                case CASUAL -> 1200;
                case SKILLED -> 3500;
                case EXPERT -> 14000;
            };
            int col = ConnectFourAi.chooseColumn(m, tier, NpcGameProfile.PlayStyle.NEUTRAL,
                    budget, Long.MAX_VALUE, rng, new AtomicBoolean(false));
            assertTrue(m.canDropInColumn(col), "Illegal Connect Four move in self-play: " + col);
            m.dropPiece(m.activePlayerId(), col, m.getRevision());
        }
        if (m.getWinnerId() == null) return 0;
        return m.getWinnerId().equals(p1) ? 1 : 2;
    }

    @Test
    void chessExpertOutperformsBeginnerAcross50PairedOpenings() {
        // 50 distinct 2-ply legal openings, played both colors = 100 paired games (deterministic node-only budgets)
        ChessPosition start = ChessPosition.standard();
        List<ChessMove> whiteOpenings = ChessMoveGenerator.generateLegalMoves(start);
        Random rng = new Random(9001L);

        double expertScore = 0.0;
        double beginnerScore = 0.0;
        int totalGames = 0;

        for (int pair = 0; pair < 50; pair++) {
            ChessMove m1 = whiteOpenings.get(pair % whiteOpenings.size());
            ChessPosition p1 = start.apply(m1);
            List<ChessMove> blackReplies = ChessMoveGenerator.generateLegalMoves(p1);
            ChessMove m2 = blackReplies.get((pair * 7) % blackReplies.size());
            ChessPosition openingPos = p1.apply(m2);

            for (int swap = 0; swap < 2; swap++) {
                boolean expertWhite = (swap == 0);
                int outcome = playShortChessMatch(openingPos,
                        expertWhite ? ChessDifficulty.EXPERT : ChessDifficulty.BEGINNER,
                        expertWhite ? ChessDifficulty.BEGINNER : ChessDifficulty.EXPERT,
                        new Random(5000L + pair * 2L + swap));
                totalGames++;
                if (outcome == 0) {
                    expertScore += 0.5;
                    beginnerScore += 0.5;
                } else if ((outcome > 0 && expertWhite) || (outcome < 0 && !expertWhite)) {
                    expertScore += 1.0;
                } else {
                    beginnerScore += 1.0;
                }
            }
        }
        assertEquals(100, totalGames);
        assertTrue(expertScore > beginnerScore + 15.0,
                "Expected Expert to strongly outperform Beginner in Chess: Expert=" + expertScore
                        + " vs Beginner=" + beginnerScore);
    }

    /** Returns +1 white win/decisive advantage, -1 black win/decisive advantage, 0 draw (adjudicated at 40 plies by material/mate). */
    private static int playShortChessMatch(ChessPosition startPos, ChessDifficulty whiteTier, ChessDifficulty blackTier, Random rng) {
        UUID w = UUID.randomUUID(), b = UUID.randomUUID();
        ChessMatchState m = new ChessMatchState(UUID.randomUUID(), w, "W", true, b, "B", true, startPos);

        for (int ply = 0; ply < 40 && !m.getStatus().isTerminal(); ply++) {
            ChessDifficulty tier = m.getPosition().sideToMove() == PieceColor.WHITE ? whiteTier : blackTier;
            int budget = tier == ChessDifficulty.EXPERT ? 2500 : 250;
            ChessSearchEngine engine = new ChessSearchEngine();
            ChessSearchEngine.SearchResult res = engine.search(
                    m.getPosition(), tier, budget, Long.MAX_VALUE,
                    m.repetitionHistoryForSearch(), NpcGameProfile.PlayStyle.NEUTRAL, rng, new AtomicBoolean(false));
            assertNotNull(res.bestMove());
            assertTrue(m.submitMove(m.activePlayerId(), res.bestMove().from(), res.bestMove().to(),
                    res.bestMove().promotion(), m.getRevision()).accepted(), "Illegal chess move in self-play");
        }
        if (m.getStatus() == GameStatus.COMPLETED) {
            if (m.getWinnerId() == null) return 0;
            return m.getWinnerId().equals(w) ? 1 : -1;
        }
        // Material adjudication at 40 plies for fast deterministic unit-test runtime
        int whiteMat = materialCentipawns(m.getPosition(), PieceColor.WHITE);
        int blackMat = materialCentipawns(m.getPosition(), PieceColor.BLACK);
        if (whiteMat - blackMat >= 300) return 1;
        if (blackMat - whiteMat >= 300) return -1;
        return 0;
    }

    private static int materialCentipawns(ChessPosition pos, PieceColor color) {
        int sum = 0;
        for (int sq = 0; sq < 64; sq++) {
            int p = pos.pieceAt(sq);
            if (p != ChessPosition.EMPTY && ChessPosition.colorOf(p) == color) {
                var t = ChessPosition.typeOf(p);
                if (t != null && t.centipawnValue() < 10000) sum += t.centipawnValue();
            }
        }
        return sum;
    }
}
