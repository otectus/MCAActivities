package dev.otectus.mcaactivities.core.game.ttc;

import dev.otectus.mcaactivities.core.game.NpcGameProfile;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessDifficulty;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Exact precomputed minimax oracle for Tic-Tac-Toe with 4 calibrated skill tiers.
 * Keyed by board state (base-3 encoded 0..19682) and side-to-move for O(1) constant-time lookups.
 * Expert plays with zero outcome-suboptimal choices across all 4,520 reachable nonterminal states,
 * preferring fastest wins and slowest forced losses.
 */
public final class TicTacToeAi {
    private static final int[][] WIN_LINES = TicTacToeMatchState.WIN_LINES;
    private static final int STATE_SPACE = 19683; // 3^9

    // Encoded score for (state * 2 + turnIdx): >0 win in (100-score) plies, 0 draw, <0 loss in (100+score) plies.
    private static final int UNSET = Integer.MIN_VALUE;
    private static final int[] MINIMAX_TABLE = new int[STATE_SPACE * 2];

    static {
        java.util.Arrays.fill(MINIMAX_TABLE, UNSET);
        char[] empty = {'-', '-', '-', '-', '-', '-', '-', '-', '-'};
        solve(empty, 'X');
        // Also populate all reachable O-to-move positions (solve recurses through both sides from empty,
        // and we populate any arbitrary legal state lazily via evaluateState).
    }

    private TicTacToeAi() {}

    public record MoveEvaluation(int cell, int minimaxScore, int outcomeSign) {}

    public static int chooseCell(TicTacToeMatchState state, int skillLevel, Random rng) {
        return chooseCell(state, ChessDifficulty.fromSkillLevel(skillLevel), NpcGameProfile.PlayStyle.NEUTRAL, rng);
    }

    public static int chooseCell(TicTacToeMatchState state, ChessDifficulty tier,
                                 NpcGameProfile.PlayStyle style, Random rng) {
        if (state == null || state.getStatus().isTerminal()) return -1;
        char[] board = state.boardCopy();
        char me = state.getTurn() == 1 ? 'X' : 'O';
        char them = me == 'X' ? 'O' : 'X';
        if (hasWin(board, 'X') || hasWin(board, 'O')) return -1;

        List<MoveEvaluation> evals = evaluateLegalMoves(board, me);
        if (evals.isEmpty()) return -1;

        ChessDifficulty effectiveTier = tier == null ? ChessDifficulty.CASUAL : tier;
        NpcGameProfile.PlayStyle ps = style == null ? NpcGameProfile.PlayStyle.NEUTRAL : style;

        int bestScore = Integer.MIN_VALUE;
        int bestOutcome = -2;
        for (MoveEvaluation e : evals) {
            if (e.minimaxScore > bestScore) bestScore = e.minimaxScore;
            if (e.outcomeSign > bestOutcome) bestOutcome = e.outcomeSign;
        }

        // Immediate 1-move win: even Beginner recognizes immediate wins (per brief tier table).
        List<MoveEvaluation> immediateWins = new ArrayList<>();
        for (MoveEvaluation e : evals) {
            if (e.minimaxScore >= 99) immediateWins.add(e);
        }
        if (!immediateWins.isEmpty()) {
            return pickStyled(immediateWins, ps, rng);
        }

        if (effectiveTier == ChessDifficulty.EXPERT) {
            // Strictly fastest win / optimal draw / longest forced defense. Zero outcome-suboptimal choices.
            List<MoveEvaluation> optimal = new ArrayList<>();
            for (MoveEvaluation e : evals) {
                if (e.minimaxScore == bestScore) optimal.add(e);
            }
            return pickStyled(optimal, ps, rng);
        }

        if (effectiveTier == ChessDifficulty.SKILLED) {
            // Solves forks and favors optimal moves; ties broken among equal-outcome optimal moves.
            List<MoveEvaluation> optimalOutcome = new ArrayList<>();
            for (MoveEvaluation e : evals) {
                if (e.outcomeSign == bestOutcome) optimalOutcome.add(e);
            }
            // Prefer exact fastest-win / best minimax score 90% of the time, else any equal-outcome optimal move.
            if (rng == null || rng.nextDouble() < 0.90) {
                List<MoveEvaluation> bestExact = new ArrayList<>();
                for (MoveEvaluation e : optimalOutcome) {
                    if (e.minimaxScore == bestScore) bestExact.add(e);
                }
                return pickStyled(bestExact, ps, rng);
            }
            return pickStyled(optimalOutcome, ps, rng);
        }

        // Check immediate block against opponent's 1-move win
        List<MoveEvaluation> immediateBlocks = new ArrayList<>();
        for (MoveEvaluation e : evals) {
            board[e.cell] = them;
            boolean oppWins = hasWin(board, them);
            board[e.cell] = '-';
            if (oppWins) immediateBlocks.add(e);
        }

        if (effectiveTier == ChessDifficulty.CASUAL) {
            // Always block immediate 1-move threats
            if (!immediateBlocks.isEmpty()) {
                return pickStyled(immediateBlocks, ps, rng);
            }
            // Usually plays an optimal move, occasionally chooses a second-best threatening move (may fall for a fork).
            List<MoveEvaluation> bestOutcomeMoves = new ArrayList<>();
            for (MoveEvaluation e : evals) {
                if (e.outcomeSign == bestOutcome) bestOutcomeMoves.add(e);
            }
            if (rng != null && evals.size() > bestOutcomeMoves.size() && rng.nextDouble() < 0.25) {
                List<MoveEvaluation> nonOptimal = new ArrayList<>();
                for (MoveEvaluation e : evals) {
                    if (e.outcomeSign < bestOutcome) nonOptimal.add(e);
                }
                if (!nonOptimal.isEmpty()) {
                    return pickStyled(nonOptimal, ps, rng);
                }
            }
            return pickStyled(bestOutcomeMoves, ps, rng);
        }

        // BEGINNER: recognizes wins (handled above), sometimes misses defensive blocks/forks.
        if (!immediateBlocks.isEmpty() && (rng == null || rng.nextDouble() < 0.55)) {
            return pickStyled(immediateBlocks, ps, rng);
        }
        if (rng != null && rng.nextDouble() < 0.50) {
            return evals.get(rng.nextInt(evals.size())).cell;
        }
        List<MoveEvaluation> bestOutcomeMoves = new ArrayList<>();
        for (MoveEvaluation e : evals) {
            if (e.outcomeSign == bestOutcome) bestOutcomeMoves.add(e);
        }
        return pickStyled(bestOutcomeMoves, ps, rng);
    }

    public static List<MoveEvaluation> evaluateLegalMoves(char[] board, char sideToMove) {
        List<MoveEvaluation> out = new ArrayList<>();
        char opp = sideToMove == 'X' ? 'O' : 'X';
        for (int i = 0; i < 9; i++) {
            if (board[i] != '-') continue;
            board[i] = sideToMove;
            int score;
            if (hasWin(board, sideToMove)) {
                score = 99; // Win in 1 ply
            } else if (isFull(board)) {
                score = 0;
            } else {
                int child = evaluateState(board, opp);
                if (child > 0) score = -(child - 1);
                else if (child < 0) score = -(child + 1);
                else score = 0;
            }
            board[i] = '-';
            int sign = Integer.compare(score, 0);
            out.add(new MoveEvaluation(i, score, sign));
        }
        return out;
    }

    /** Exact minimax value from sideToMove's perspective (>0 win, 0 draw, <0 loss). */
    public static int evaluateState(char[] board, char sideToMove) {
        int key = encode(board, sideToMove);
        int cached = MINIMAX_TABLE[key];
        if (cached != UNSET) return cached;
        return solve(board.clone(), sideToMove);
    }

    private static int solve(char[] board, char turn) {
        int key = encode(board, turn);
        int cached = MINIMAX_TABLE[key];
        if (cached != UNSET) return cached;

        char opp = turn == 'X' ? 'O' : 'X';
        if (hasWin(board, opp)) {
            MINIMAX_TABLE[key] = -100;
            return -100;
        }
        if (hasWin(board, turn)) {
            MINIMAX_TABLE[key] = 100;
            return 100;
        }
        if (isFull(board)) {
            MINIMAX_TABLE[key] = 0;
            return 0;
        }

        int best = -1000;
        for (int i = 0; i < 9; i++) {
            if (board[i] == '-') {
                board[i] = turn;
                int child = solve(board, opp);
                board[i] = '-';
                int val;
                if (child > 0) val = -(child - 1);
                else if (child < 0) val = -(child + 1);
                else val = 0;
                if (val > best) best = val;
            }
        }
        MINIMAX_TABLE[key] = best;
        return best;
    }

    private static int encode(char[] board, char turn) {
        int code = 0;
        for (int i = 0; i < 9; i++) {
            int digit = board[i] == 'X' ? 1 : (board[i] == 'O' ? 2 : 0);
            code = code * 3 + digit;
        }
        return (code << 1) | (turn == 'X' ? 0 : 1);
    }

    private static int pickStyled(List<MoveEvaluation> candidates, NpcGameProfile.PlayStyle style, Random rng) {
        if (candidates.size() == 1) return candidates.get(0).cell;
        // Aggressive players lean slightly toward corners; patient players lean toward center/edges;
        // always strictly within the already-filtered equal-tier candidate set.
        if (rng != null && rng.nextDouble() < 0.35) {
            return candidates.get(rng.nextInt(candidates.size())).cell;
        }
        int bestIdx = 0;
        double bestWeight = -1e9;
        for (int i = 0; i < candidates.size(); i++) {
            int c = candidates.get(i).cell;
            double w = 0.0;
            if (c == 4) w += 0.4 + style.patience() * 0.4;
            else if (c == 0 || c == 2 || c == 6 || c == 8) w += 0.25 + style.aggression() * 0.45;
            else w += 0.2 + style.patience() * 0.25;
            if (rng != null) w += rng.nextDouble() * 0.15;
            if (w > bestWeight) {
                bestWeight = w;
                bestIdx = i;
            }
        }
        return candidates.get(bestIdx).cell;
    }

    private static boolean hasWin(char[] b, char mark) {
        for (int[] line : WIN_LINES) {
            if (b[line[0]] == mark && b[line[1]] == mark && b[line[2]] == mark) return true;
        }
        return false;
    }

    private static boolean isFull(char[] b) {
        for (char c : b) if (c == '-') return false;
        return true;
    }
}
