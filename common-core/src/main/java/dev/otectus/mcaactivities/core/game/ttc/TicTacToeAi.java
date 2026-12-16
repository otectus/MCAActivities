package dev.otectus.mcaactivities.core.game.ttc;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Minimax / casual AI for Tic-Tac-Toe.
 */
public final class TicTacToeAi {
    private static final int[][] WIN_LINES = {
            {0, 1, 2}, {3, 4, 5}, {6, 7, 8},
            {0, 3, 6}, {1, 4, 7}, {2, 5, 8},
            {0, 4, 8}, {2, 4, 6}
    };

    private TicTacToeAi() {}

    public static int chooseCell(TicTacToeMatchState state, int skillLevel, Random rng) {
        char[] board = state.boardCopy();
        List<Integer> open = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            if (board[i] == '-') open.add(i);
        }
        if (open.isEmpty()) return -1;

        if (skillLevel <= 0 && rng != null && rng.nextDouble() < 0.45) {
            return open.get(rng.nextInt(open.size()));
        }

        char me = state.getTurn() == 1 ? 'X' : 'O';
        char them = me == 'X' ? 'O' : 'X';

        for (int c : open) {
            board[c] = me;
            boolean win = hasWin(board, me);
            board[c] = '-';
            if (win) return c;
        }
        for (int c : open) {
            board[c] = them;
            boolean block = hasWin(board, them);
            board[c] = '-';
            if (block) return c;
        }
        if (board[4] == '-') return 4;
        for (int corner : new int[]{0, 2, 6, 8}) {
            if (board[corner] == '-') return corner;
        }
        return open.get(0);
    }

    private static boolean hasWin(char[] b, char mark) {
        for (int[] line : WIN_LINES) {
            if (b[line[0]] == mark && b[line[1]] == mark && b[line[2]] == mark) return true;
        }
        return false;
    }
}
