package dev.otectus.mcaactivities.core.game.ttc;

import dev.otectus.mcaactivities.core.game.GameActionResult;
import dev.otectus.mcaactivities.core.game.GameEndReason;
import dev.otectus.mcaactivities.core.game.GameStatus;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Server-authoritative Tic-Tac-Toe match matching Table Top Craft's "---/---/---" format.
 * Player 1 ('X') moves first; Player 2 ('O') moves second.
 */
public final class TicTacToeMatchState {
    public static final String EMPTY_TTC_GAME = "---/---/---";
    public static final int[][] WIN_LINES = {
            {0, 1, 2}, {3, 4, 5}, {6, 7, 8},
            {0, 3, 6}, {1, 4, 7}, {2, 5, 8},
            {0, 4, 8}, {2, 4, 6}
    };

    public record SnapshotValidation(
            boolean valid,
            int countX,
            int countO,
            int nextTurn,
            boolean alreadyTerminal,
            char winnerMark,
            int[] winningLine,
            String reasonKey
    ) {}

    private final UUID matchId;
    private final UUID playerOneId;
    private final UUID playerTwoId;
    private final String playerOneName;
    private final String playerTwoName;
    private final boolean playerOneNpc;
    private final boolean playerTwoNpc;
    private final Set<UUID> spectators = new LinkedHashSet<>();

    private final char[] board = new char[9];
    private final List<Integer> moveHistory = new ArrayList<>();
    private String initialBoard = EMPTY_TTC_GAME;
    private int turn = 1; // 1 = 'X', 2 = 'O'
    private int moveCount = 0;
    private int lastCell = -1;
    private int[] winningLine = new int[0];
    private GameStatus status = GameStatus.ACTIVE;
    private GameEndReason endReason = GameEndReason.NONE;
    private UUID winnerId;
    private long revision = 1L;
    private boolean customSetup = false;
    private boolean practiceMatch = false;

    public TicTacToeMatchState(UUID matchId, UUID playerOneId, String playerOneName, boolean playerOneNpc,
                               UUID playerTwoId, String playerTwoName, boolean playerTwoNpc) {
        this.matchId = matchId;
        this.playerOneId = playerOneId;
        this.playerOneName = playerOneName == null ? "Player X" : playerOneName;
        this.playerOneNpc = playerOneNpc;
        this.playerTwoId = playerTwoId;
        this.playerTwoName = playerTwoName == null ? "Player O" : playerTwoName;
        this.playerTwoNpc = playerTwoNpc;
        Arrays.fill(this.board, '-');
    }

    public UUID getMatchId() { return matchId; }
    public UUID getPlayerOneId() { return playerOneId; }
    public UUID getPlayerTwoId() { return playerTwoId; }
    public String getPlayerOneName() { return playerOneName; }
    public String getPlayerTwoName() { return playerTwoName; }
    public boolean isPlayerOneNpc() { return playerOneNpc; }
    public boolean isPlayerTwoNpc() { return playerTwoNpc; }
    public Set<UUID> getSpectators() { return Set.copyOf(spectators); }
    public int getTurn() { return turn; }
    public int getMoveCount() { return moveCount; }
    public int getLastCell() { return lastCell; }
    public int[] getWinningLine() { return Arrays.copyOf(winningLine, winningLine.length); }
    public String getInitialBoard() { return initialBoard; }
    public List<Integer> getMoveHistory() { return Collections.unmodifiableList(moveHistory); }
    public GameStatus getStatus() { return status; }
    public GameEndReason getEndReason() { return endReason; }
    public UUID getWinnerId() { return winnerId; }
    public long getRevision() { return revision; }
    public boolean isCustomSetup() { return customSetup; }
    public boolean isPracticeMatch() { return practiceMatch; }

    public void setCustomSetup(boolean customSetup) { this.customSetup = customSetup; }
    public void setPracticeMatch(boolean practiceMatch) { this.practiceMatch = practiceMatch; }

    public char cell(int index) {
        return board[index];
    }

    public char[] boardCopy() {
        return Arrays.copyOf(board, 9);
    }

    public UUID activePlayerId() {
        return turn == 1 ? playerOneId : playerTwoId;
    }

    public boolean isNpcTurn() {
        return turn == 1 ? playerOneNpc : playerTwoNpc;
    }

    public boolean isParticipant(UUID id) {
        return id != null && (id.equals(playerOneId) || id.equals(playerTwoId));
    }

    public void addSpectator(UUID id) {
        if (id != null && !isParticipant(id)) spectators.add(id);
    }

    public void removeSpectator(UUID id) {
        spectators.remove(id);
    }

    public TicTacToeMatchState copy() {
        TicTacToeMatchState c = new TicTacToeMatchState(matchId, playerOneId, playerOneName, playerOneNpc,
                playerTwoId, playerTwoName, playerTwoNpc);
        System.arraycopy(this.board, 0, c.board, 0, 9);
        c.moveHistory.addAll(this.moveHistory);
        c.initialBoard = this.initialBoard;
        c.turn = this.turn;
        c.moveCount = this.moveCount;
        c.lastCell = this.lastCell;
        c.winningLine = Arrays.copyOf(this.winningLine, this.winningLine.length);
        c.status = this.status;
        c.endReason = this.endReason;
        c.winnerId = this.winnerId;
        c.revision = this.revision;
        c.customSetup = this.customSetup;
        c.practiceMatch = this.practiceMatch;
        c.spectators.addAll(this.spectators);
        return c;
    }

    public GameActionResult playCell(UUID actorId, int cell, long expectedRevision) {
        if (status.isTerminal()) {
            return GameActionResult.rejected("game.mcaactivities.already_finished", revision);
        }
        if (expectedRevision > 0 && expectedRevision != revision) {
            return GameActionResult.rejected("game.mcaactivities.stale_revision", revision);
        }
        if (actorId == null || !activePlayerId().equals(actorId)) {
            return GameActionResult.rejected("game.mcaactivities.not_your_turn", revision);
        }
        if (cell < 0 || cell >= 9 || board[cell] != '-') {
            return GameActionResult.rejected("game.mcaactivities.illegal_move", revision);
        }
        char mark = turn == 1 ? 'X' : 'O';
        board[cell] = mark;
        moveHistory.add(cell);
        moveCount++;
        lastCell = cell;
        revision++;

        int[] line = findWinLine(board, mark);
        if (line.length == 3) {
            winningLine = line;
            status = GameStatus.COMPLETED;
            endReason = GameEndReason.THREE_IN_ROW;
            winnerId = actorId;
            return GameActionResult.ok(revision, true, endReason, winnerId);
        }
        if (isFull()) {
            winningLine = new int[0];
            status = GameStatus.COMPLETED;
            endReason = GameEndReason.BOARD_FULL;
            winnerId = null;
            return GameActionResult.ok(revision, true, endReason, null);
        }
        turn = (turn == 1) ? 2 : 1;
        return GameActionResult.ok(revision, false, GameEndReason.NONE, null);
    }

    public GameActionResult resign(UUID actorId) {
        if (status.isTerminal()) {
            return GameActionResult.rejected("game.mcaactivities.already_finished", revision);
        }
        if (!isParticipant(actorId)) {
            return GameActionResult.rejected("game.mcaactivities.not_participant", revision);
        }
        status = GameStatus.COMPLETED;
        endReason = GameEndReason.RESIGNATION;
        winnerId = actorId.equals(playerOneId) ? playerTwoId : playerOneId;
        revision++;
        return GameActionResult.ok(revision, true, endReason, winnerId);
    }

    public void abandon(GameEndReason reason) {
        if (!status.isTerminal()) {
            status = GameStatus.ABANDONED;
            endReason = reason == null ? GameEndReason.CANCELED : reason;
            winnerId = null;
            revision++;
        }
    }

    public TicTacToeMatchState createRematch(UUID newMatchId, boolean swapColors) {
        TicTacToeMatchState next = swapColors
                ? new TicTacToeMatchState(newMatchId, playerTwoId, playerTwoName, playerTwoNpc,
                        playerOneId, playerOneName, playerOneNpc)
                : new TicTacToeMatchState(newMatchId, playerOneId, playerOneName, playerOneNpc,
                        playerTwoId, playerTwoName, playerTwoNpc);
        next.setPracticeMatch(this.practiceMatch);
        return next;
    }

    public String toTtcGameString() {
        return "" + board[0] + board[1] + board[2] + "/"
                + board[3] + board[4] + board[5] + "/"
                + board[6] + board[7] + board[8];
    }

    public static boolean isValidTtcGameString(String raw) {
        if (raw == null || raw.length() != 11) return false;
        if (raw.charAt(3) != '/' || raw.charAt(7) != '/') return false;
        String stripped = raw.replace("/", "");
        for (int i = 0; i < 9; i++) {
            char c = stripped.charAt(i);
            if (c != '-' && c != 'X' && c != 'O') return false;
        }
        return true;
    }

    public static SnapshotValidation validateBoardSnapshot(String raw) {
        if (!isValidTtcGameString(raw)) {
            return new SnapshotValidation(false, 0, 0, 1, false, '-', new int[0], "game.mcaactivities.invalid_board");
        }
        char[] cells = raw.replace("/", "").toCharArray();
        int xs = 0;
        int os = 0;
        for (char c : cells) {
            if (c == 'X') xs++;
            else if (c == 'O') os++;
        }
        if (xs < os || xs > os + 1) {
            return new SnapshotValidation(false, xs, os, 1, false, '-', new int[0], "game.mcaactivities.invalid_turn_parity");
        }
        int[] xWin = findWinLine(cells, 'X');
        int[] oWin = findWinLine(cells, 'O');
        if (xWin.length == 3 && oWin.length == 3) {
            return new SnapshotValidation(false, xs, os, 1, true, '-', new int[0], "game.mcaactivities.invalid_both_won");
        }
        if (xWin.length == 3 && xs != os + 1) {
            return new SnapshotValidation(false, xs, os, 2, true, 'X', xWin, "game.mcaactivities.invalid_continued_after_win");
        }
        if (oWin.length == 3 && xs != os) {
            return new SnapshotValidation(false, xs, os, 1, true, 'O', oWin, "game.mcaactivities.invalid_continued_after_win");
        }
        int nextTurn = (xs == os) ? 1 : 2;
        if (xWin.length == 3) {
            return new SnapshotValidation(true, xs, os, nextTurn, true, 'X', xWin, "");
        }
        if (oWin.length == 3) {
            return new SnapshotValidation(true, xs, os, nextTurn, true, 'O', oWin, "");
        }
        boolean full = (xs + os) == 9;
        return new SnapshotValidation(true, xs, os, nextTurn, full, '-', new int[0], "");
    }

    public void loadFromTtcGameString(String raw) {
        String safe = isValidTtcGameString(raw) ? raw : EMPTY_TTC_GAME;
        String clean = safe.replace("/", "");
        int xs = 0;
        int os = 0;
        for (int i = 0; i < 9; i++) {
            char c = clean.charAt(i);
            if (c != 'X' && c != 'O') c = '-';
            board[i] = c;
            if (c == 'X') xs++;
            else if (c == 'O') os++;
        }
        this.initialBoard = safe;
        this.moveHistory.clear();
        this.moveCount = xs + os;
        this.turn = (xs == os) ? 1 : 2;
        int[] xWin = findWinLine(board, 'X');
        int[] oWin = findWinLine(board, 'O');
        if (xWin.length == 3) {
            this.winningLine = xWin;
        } else if (oWin.length == 3) {
            this.winningLine = oWin;
        } else {
            this.winningLine = new int[0];
        }
    }

    public void restoreMatchProgress(GameStatus status, GameEndReason endReason, UUID winnerId,
                                     int lastCell, long revision) {
        restoreMatchProgress(status, endReason, winnerId, lastCell, revision, this.initialBoard, List.of());
    }

    public void restoreMatchProgress(GameStatus status, GameEndReason endReason, UUID winnerId,
                                     int lastCell, long revision, String savedInitialBoard,
                                     List<Integer> savedMoveHistory) {
        if (isValidTtcGameString(savedInitialBoard)) {
            this.initialBoard = savedInitialBoard;
        }
        this.moveHistory.clear();
        if (savedMoveHistory != null) {
            for (Integer cell : savedMoveHistory) {
                if (cell != null && cell >= 0 && cell < 9) {
                    this.moveHistory.add(cell);
                }
            }
        }
        int placed = 0;
        for (char c : board) if (c == 'X' || c == 'O') placed++;
        this.moveCount = Math.max(placed, this.moveHistory.size());
        this.status = status == null ? GameStatus.ACTIVE : status;
        this.endReason = endReason == null ? GameEndReason.NONE : endReason;
        this.winnerId = winnerId;
        this.lastCell = lastCell;
        this.revision = Math.max(1L, revision);
    }

    public static int[] findWinLine(char[] b, char mark) {
        for (int[] line : WIN_LINES) {
            if (b[line[0]] == mark && b[line[1]] == mark && b[line[2]] == mark) {
                return line;
            }
        }
        return new int[0];
    }

    private boolean isFull() {
        for (char c : board) {
            if (c == '-') return false;
        }
        return true;
    }
}
