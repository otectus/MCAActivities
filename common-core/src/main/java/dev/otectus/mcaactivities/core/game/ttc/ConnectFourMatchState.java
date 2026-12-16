package dev.otectus.mcaactivities.core.game.ttc;

import dev.otectus.mcaactivities.core.game.GameActionResult;
import dev.otectus.mcaactivities.core.game.GameEndReason;
import dev.otectus.mcaactivities.core.game.GameStatus;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Server-authoritative Connect Four match compatible with Table Top Craft's 7x6 column format.
 * Player 1 ('g' / Gold) moves first; Player 2 ('i' / Iron) moves second.
 */
public final class ConnectFourMatchState {
    public static final int COLS = 7;
    public static final int ROWS = 6;
    public static final String EMPTY_TTC_GAME = "------/------/------/------/------/------/------";

    private final UUID matchId;
    private final UUID playerOneId;
    private final UUID playerTwoId;
    private final String playerOneName;
    private final String playerTwoName;
    private final boolean playerOneNpc;
    private final boolean playerTwoNpc;
    private final Set<UUID> spectators = new LinkedHashSet<>();

    // [col][row], row 0 is bottom, row 5 is top. 0=empty, 1=player1 ('g'), 2=player2 ('i').
    private final int[][] grid = new int[COLS][ROWS];
    private int turn = 1;
    private int totalPieces = 0;
    private int lastColumn = -1;
    private GameStatus status = GameStatus.ACTIVE;
    private GameEndReason endReason = GameEndReason.NONE;
    private UUID winnerId;
    private long revision = 1L;

    public ConnectFourMatchState(UUID matchId, UUID playerOneId, String playerOneName, boolean playerOneNpc,
                                 UUID playerTwoId, String playerTwoName, boolean playerTwoNpc) {
        this.matchId = matchId;
        this.playerOneId = playerOneId;
        this.playerOneName = playerOneName == null ? "Gold" : playerOneName;
        this.playerOneNpc = playerOneNpc;
        this.playerTwoId = playerTwoId;
        this.playerTwoName = playerTwoName == null ? "Iron" : playerTwoName;
        this.playerTwoNpc = playerTwoNpc;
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
    public int getTotalPieces() { return totalPieces; }
    public int getLastColumn() { return lastColumn; }
    public GameStatus getStatus() { return status; }
    public GameEndReason getEndReason() { return endReason; }
    public UUID getWinnerId() { return winnerId; }
    public long getRevision() { return revision; }

    public int cell(int col, int row) {
        return grid[col][row];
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

    public boolean canDropInColumn(int col) {
        return col >= 0 && col < COLS && grid[col][ROWS - 1] == 0;
    }

    public GameActionResult dropPiece(UUID actorId, int col, long expectedRevision) {
        if (status.isTerminal()) {
            return GameActionResult.rejected("game.mcaactivities.already_finished", revision);
        }
        if (expectedRevision > 0 && expectedRevision != revision) {
            return GameActionResult.rejected("game.mcaactivities.stale_revision", revision);
        }
        if (!activePlayerId().equals(actorId)) {
            return GameActionResult.rejected("game.mcaactivities.not_your_turn", revision);
        }
        if (!canDropInColumn(col)) {
            return GameActionResult.rejected("game.mcaactivities.illegal_move", revision);
        }
        int placedRow = -1;
        for (int r = 0; r < ROWS; r++) {
            if (grid[col][r] == 0) {
                grid[col][r] = turn;
                placedRow = r;
                break;
            }
        }
        totalPieces++;
        lastColumn = col;
        revision++;

        if (checkWinFrom(col, placedRow, turn)) {
            status = GameStatus.COMPLETED;
            endReason = GameEndReason.FOUR_IN_ROW;
            winnerId = actorId;
            return GameActionResult.ok(revision, true, endReason, winnerId);
        }
        if (totalPieces >= COLS * ROWS) {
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

    public ConnectFourMatchState createRematch(UUID newMatchId, boolean swapColors) {
        if (swapColors) {
            return new ConnectFourMatchState(newMatchId, playerTwoId, playerTwoName, playerTwoNpc,
                    playerOneId, playerOneName, playerOneNpc);
        }
        return new ConnectFourMatchState(newMatchId, playerOneId, playerOneName, playerOneNpc,
                playerTwoId, playerTwoName, playerTwoNpc);
    }

    /** Serializes into Table Top Craft's 7-column string (`------/------/...`). */
    public String toTtcGameString() {
        StringBuilder sb = new StringBuilder();
        for (int c = 0; c < COLS; c++) {
            if (c > 0) sb.append('/');
            for (int r = 0; r < ROWS; r++) {
                int v = grid[c][r];
                sb.append(v == 1 ? 'g' : (v == 2 ? 'i' : '-'));
            }
        }
        return sb.toString();
    }

    public static boolean isValidTtcGameString(String raw) {
        if (raw == null) return false;
        String[] cols = raw.split("/");
        if (cols.length != COLS) return false;
        for (String col : cols) {
            if (col.length() != ROWS) return false;
            for (int r = 0; r < ROWS; r++) {
                char ch = col.charAt(r);
                if (ch != '-' && ch != 'g' && ch != 'i') return false;
            }
        }
        return true;
    }

    public void loadFromTtcColumns(String[] columns) {
        for (int c = 0; c < COLS; c++) Arrays.fill(grid[c], 0);
        totalPieces = 0;
        for (int c = 0; c < COLS && columns != null && c < columns.length; c++) {
            String col = columns[c];
            for (int r = 0; r < ROWS && r < col.length(); r++) {
                char ch = col.charAt(r);
                if (ch == 'g') {
                    grid[c][r] = 1;
                    totalPieces++;
                } else if (ch == 'i') {
                    grid[c][r] = 2;
                    totalPieces++;
                }
            }
        }
        turn = (totalPieces % 2 == 0) ? 1 : 2;
    }

    public void restoreMatchProgress(GameStatus status, GameEndReason endReason, UUID winnerId,
                                     int lastColumn, long revision) {
        this.status = status == null ? GameStatus.ACTIVE : status;
        this.endReason = endReason == null ? GameEndReason.NONE : endReason;
        this.winnerId = winnerId;
        this.lastColumn = lastColumn;
        this.revision = Math.max(1L, revision);
    }

    private boolean checkWinFrom(int col, int row, int player) {
        int[][] dirs = {{1, 0}, {0, 1}, {1, 1}, {1, -1}};
        for (int[] d : dirs) {
            int count = 1 + countRay(col, row, d[0], d[1], player) + countRay(col, row, -d[0], -d[1], player);
            if (count >= 4) return true;
        }
        return false;
    }

    private int countRay(int col, int row, int dc, int dr, int player) {
        int c = col + dc;
        int r = row + dr;
        int count = 0;
        while (c >= 0 && c < COLS && r >= 0 && r < ROWS && grid[c][r] == player) {
            count++;
            c += dc;
            r += dr;
        }
        return count;
    }

    public int[][] gridCopy() {
        int[][] copy = new int[COLS][ROWS];
        for (int c = 0; c < COLS; c++) copy[c] = Arrays.copyOf(grid[c], ROWS);
        return copy;
    }
}
