package dev.otectus.mcaactivities.core.game.ttc;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Competent lookahead AI for Connect Four (plays immediate wins, blocks opponent wins, prefers center columns).
 */
public final class ConnectFourAi {
    private static final int[] COL_ORDER = {3, 2, 4, 1, 5, 0, 6};

    private ConnectFourAi() {}

    public static int chooseColumn(ConnectFourMatchState state, int skillLevel, Random rng) {
        List<Integer> legal = new ArrayList<>();
        for (int c : COL_ORDER) {
            if (state.canDropInColumn(c)) legal.add(c);
        }
        if (legal.isEmpty()) return -1;

        int[][] grid = state.gridCopy();
        int me = state.getTurn();
        int them = me == 1 ? 2 : 1;

        if (skillLevel <= 0 && rng != null && rng.nextDouble() < 0.35) {
            return legal.get(rng.nextInt(legal.size()));
        }

        // 1. Immediate winning column
        for (int c : legal) {
            if (wouldWin(grid, c, me)) return c;
        }
        // 2. Immediate block against opponent
        for (int c : legal) {
            if (wouldWin(grid, c, them)) return c;
        }

        // 3. Heuristic / shallow minimax score
        int bestCol = legal.get(0);
        int bestScore = Integer.MIN_VALUE;
        for (int c : legal) {
            int r = drop(grid, c, me);
            int score = scoreGrid(grid, me, them);
            if (skillLevel >= 2 && wouldCreateOpponentWinAbove(grid, c, them)) {
                score -= 500;
            }
            if (c == 3) score += 24;
            else if (c == 2 || c == 4) score += 12;
            grid[c][r] = 0;
            if (score > bestScore) {
                bestScore = score;
                bestCol = c;
            }
        }
        return bestCol;
    }

    private static int drop(int[][] grid, int col, int player) {
        for (int r = 0; r < ConnectFourMatchState.ROWS; r++) {
            if (grid[col][r] == 0) {
                grid[col][r] = player;
                return r;
            }
        }
        return -1;
    }

    private static boolean wouldWin(int[][] grid, int col, int player) {
        int r = drop(grid, col, player);
        if (r < 0) return false;
        boolean win = hasFour(grid, player);
        grid[col][r] = 0;
        return win;
    }

    private static boolean wouldCreateOpponentWinAbove(int[][] grid, int col, int opponent) {
        for (int r = 0; r < ConnectFourMatchState.ROWS; r++) {
            if (grid[col][r] == 0) {
                grid[col][r] = opponent;
                boolean win = hasFour(grid, opponent);
                grid[col][r] = 0;
                return win;
            }
        }
        return false;
    }

    private static boolean hasFour(int[][] grid, int player) {
        for (int c = 0; c < ConnectFourMatchState.COLS; c++) {
            for (int r = 0; r < ConnectFourMatchState.ROWS; r++) {
                if (grid[c][r] != player) continue;
                if (c + 3 < ConnectFourMatchState.COLS
                        && grid[c + 1][r] == player && grid[c + 2][r] == player && grid[c + 3][r] == player) return true;
                if (r + 3 < ConnectFourMatchState.ROWS
                        && grid[c][r + 1] == player && grid[c][r + 2] == player && grid[c][r + 3] == player) return true;
                if (c + 3 < ConnectFourMatchState.COLS && r + 3 < ConnectFourMatchState.ROWS
                        && grid[c + 1][r + 1] == player && grid[c + 2][r + 2] == player && grid[c + 3][r + 3] == player) return true;
                if (c + 3 < ConnectFourMatchState.COLS && r - 3 >= 0
                        && grid[c + 1][r - 1] == player && grid[c + 2][r - 2] == player && grid[c + 3][r - 3] == player) return true;
            }
        }
        return false;
    }

    private static int scoreGrid(int[][] grid, int me, int them) {
        int score = 0;
        for (int r = 0; r < ConnectFourMatchState.ROWS; r++) {
            if (grid[3][r] == me) score += 6;
        }
        return score;
    }
}
