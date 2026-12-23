package dev.otectus.mcaactivities.core.game.ttc;

import dev.otectus.mcaactivities.core.game.GameActionResult;
import dev.otectus.mcaactivities.core.game.GameEndReason;
import dev.otectus.mcaactivities.core.game.GameStatus;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Server-authoritative Connect Four match compatible with Table Top Craft's 7x6 column format.
 * Player 1 ('g' / Gold) moves first; Player 2 ('i' / Iron) moves second.
 * Persists exact ordered drop history and landing rows so board sync never scrambles stacked discs.
 */
public final class ConnectFourMatchState {
    public static final int COLS = 7;
    public static final int ROWS = 6;
    public static final String EMPTY_TTC_GAME = "------/------/------/------/------/------/------";

    public record SnapshotValidation(
            boolean valid,
            int goldCount,
            int ironCount,
            int nextTurn,
            boolean alreadyTerminal,
            int winnerPlayer, // 0 none, 1 gold, 2 iron
            List<int[]> winningCells,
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

    // [col][row], row 0 is bottom, row 5 is top. 0=empty, 1=player1 ('g'), 2=player2 ('i').
    private final int[][] grid = new int[COLS][ROWS];
    private final List<Integer> dropHistory = new ArrayList<>();
    private String initialBoard = EMPTY_TTC_GAME;
    private int turn = 1;
    private int totalPieces = 0;
    private int lastColumn = -1;
    private int lastLandingRow = -1;
    private List<int[]> winningCells = List.of();
    private GameStatus status = GameStatus.ACTIVE;
    private GameEndReason endReason = GameEndReason.NONE;
    private UUID winnerId;
    private long revision = 1L;
    private boolean customSetup = false;
    private boolean practiceMatch = false;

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
    public int getLastLandingRow() { return lastLandingRow; }
    public int getLastAnimationIndex() {
        return (lastColumn >= 0 && lastLandingRow >= 0) ? (lastColumn * ROWS + lastLandingRow) : -1;
    }
    public List<Integer> getDropHistory() { return Collections.unmodifiableList(dropHistory); }
    public String getInitialBoard() { return initialBoard; }
    public List<int[]> getWinningCells() { return winningCells; }
    public GameStatus getStatus() { return status; }
    public GameEndReason getEndReason() { return endReason; }
    public UUID getWinnerId() { return winnerId; }
    public long getRevision() { return revision; }
    public boolean isCustomSetup() { return customSetup; }
    public boolean isPracticeMatch() { return practiceMatch; }

    public void setCustomSetup(boolean customSetup) { this.customSetup = customSetup; }
    public void setPracticeMatch(boolean practiceMatch) { this.practiceMatch = practiceMatch; }

    public int cell(int col, int row) {
        return grid[col][row];
    }

    public int columnHeight(int col) {
        if (col < 0 || col >= COLS) return ROWS;
        int h = 0;
        while (h < ROWS && grid[col][h] != 0) h++;
        return h;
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

    public boolean canDropInColumn(int col) {
        return col >= 0 && col < COLS && grid[col][ROWS - 1] == 0;
    }

    public ConnectFourMatchState copy() {
        ConnectFourMatchState c = new ConnectFourMatchState(matchId, playerOneId, playerOneName, playerOneNpc,
                playerTwoId, playerTwoName, playerTwoNpc);
        for (int col = 0; col < COLS; col++) {
            System.arraycopy(this.grid[col], 0, c.grid[col], 0, ROWS);
        }
        c.dropHistory.addAll(this.dropHistory);
        c.initialBoard = this.initialBoard;
        c.turn = this.turn;
        c.totalPieces = this.totalPieces;
        c.lastColumn = this.lastColumn;
        c.lastLandingRow = this.lastLandingRow;
        c.winningCells = this.winningCells;
        c.status = this.status;
        c.endReason = this.endReason;
        c.winnerId = this.winnerId;
        c.revision = this.revision;
        c.customSetup = this.customSetup;
        c.practiceMatch = this.practiceMatch;
        c.spectators.addAll(this.spectators);
        return c;
    }

    public GameActionResult dropPiece(UUID actorId, int col, long expectedRevision) {
        if (status.isTerminal()) {
            return GameActionResult.rejected("game.mcaactivities.already_finished", revision);
        }
        if (expectedRevision > 0 && expectedRevision != revision) {
            return GameActionResult.rejected("game.mcaactivities.stale_revision", revision);
        }
        if (actorId == null || !activePlayerId().equals(actorId)) {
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
        lastLandingRow = placedRow;
        dropHistory.add(col);
        revision++;

        // Always detect winning 4-in-a-row BEFORE checking board full (handles last-cell victory!).
        List<int[]> winLine = findWinLineFrom(grid, col, placedRow, turn);
        if (winLine.size() >= 4) {
            winningCells = List.copyOf(winLine);
            status = GameStatus.COMPLETED;
            endReason = GameEndReason.FOUR_IN_ROW;
            winnerId = actorId;
            return GameActionResult.ok(revision, true, endReason, winnerId);
        }
        if (totalPieces >= COLS * ROWS) {
            winningCells = List.of();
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
        ConnectFourMatchState next = swapColors
                ? new ConnectFourMatchState(newMatchId, playerTwoId, playerTwoName, playerTwoNpc,
                        playerOneId, playerOneName, playerOneNpc)
                : new ConnectFourMatchState(newMatchId, playerOneId, playerOneName, playerOneNpc,
                        playerTwoId, playerTwoName, playerTwoNpc);
        next.setPracticeMatch(this.practiceMatch);
        return next;
    }

    /** Serializes into Table Top Craft's 7-column string (`------/------/...`). */
    public String toTtcGameString() {
        StringBuilder sb = new StringBuilder(48);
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
        String[] cols = raw.split("/", -1);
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

    /**
     * Strictly validates a physical Connect Four board snapshot against gravity, parity, and terminal legality.
     */
    public static SnapshotValidation validateBoardSnapshot(String raw) {
        if (!isValidTtcGameString(raw)) {
            return new SnapshotValidation(false, 0, 0, 1, false, 0, List.of(), "game.mcaactivities.invalid_board");
        }
        String[] cols = raw.split("/", -1);
        int[][] g = new int[COLS][ROWS];
        int gold = 0;
        int iron = 0;
        for (int c = 0; c < COLS; c++) {
            boolean seenEmpty = false;
            for (int r = 0; r < ROWS; r++) {
                char ch = cols[c].charAt(r);
                if (ch == '-') {
                    seenEmpty = true;
                } else {
                    if (seenEmpty) {
                        return new SnapshotValidation(false, gold, iron, 1, false, 0, List.of(), "game.mcaactivities.invalid_floating_piece");
                    }
                    if (ch == 'g') {
                        g[c][r] = 1;
                        gold++;
                    } else {
                        g[c][r] = 2;
                        iron++;
                    }
                }
            }
        }
        if (gold < iron || gold > iron + 1) {
            return new SnapshotValidation(false, gold, iron, 1, false, 0, List.of(), "game.mcaactivities.invalid_turn_parity");
        }
        List<int[]> goldWin = findAnyWinLine(g, 1);
        List<int[]> ironWin = findAnyWinLine(g, 2);
        if (!goldWin.isEmpty() && !ironWin.isEmpty()) {
            return new SnapshotValidation(false, gold, iron, 1, true, 0, List.of(), "game.mcaactivities.invalid_both_won");
        }
        int nextTurn = (gold == iron) ? 1 : 2;
        if (!goldWin.isEmpty()) {
            if (gold != iron + 1 || !hasValidLastWinningMove(g, 1)) {
                return new SnapshotValidation(false, gold, iron, nextTurn, true, 1, goldWin, "game.mcaactivities.invalid_continued_after_win");
            }
            return new SnapshotValidation(true, gold, iron, nextTurn, true, 1, goldWin, "");
        }
        if (!ironWin.isEmpty()) {
            if (gold != iron || !hasValidLastWinningMove(g, 2)) {
                return new SnapshotValidation(false, gold, iron, nextTurn, true, 2, ironWin, "game.mcaactivities.invalid_continued_after_win");
            }
            return new SnapshotValidation(true, gold, iron, nextTurn, true, 2, ironWin, "");
        }
        boolean full = (gold + iron) >= COLS * ROWS;
        return new SnapshotValidation(true, gold, iron, nextTurn, full, 0, List.of(), "");
    }

    /**
     * Checks that at least one top-of-column piece belonging to the winner could have been the final move
     * that transitioned a non-winning board into this winning board.
     */
    private static boolean hasValidLastWinningMove(int[][] g, int winner) {
        for (int c = 0; c < COLS; c++) {
            int top = -1;
            for (int r = ROWS - 1; r >= 0; r--) {
                if (g[c][r] != 0) {
                    top = r;
                    break;
                }
            }
            if (top >= 0 && g[c][top] == winner) {
                g[c][top] = 0;
                boolean stillWins = !findAnyWinLine(g, winner).isEmpty();
                g[c][top] = winner;
                if (!stillWins) return true;
            }
        }
        return false;
    }

    /**
     * Bounded reverse-DFS reachability search proving a legal alternating drop sequence exists for an imported board.
     * Never invents an arbitrary color interleave; returns empty if unreachable or search exceeds maxNodes.
     */
    public static Optional<List<Integer>> findLegalDropSequence(String targetBoard, int maxNodes) {
        SnapshotValidation val = validateBoardSnapshot(targetBoard);
        if (!val.valid()) return Optional.empty();
        if (val.goldCount() + val.ironCount() == 0) return Optional.of(List.of());

        String[] cols = targetBoard.split("/", -1);
        int[][] g = new int[COLS][ROWS];
        int[] heights = new int[COLS];
        for (int c = 0; c < COLS; c++) {
            for (int r = 0; r < ROWS; r++) {
                char ch = cols[c].charAt(r);
                if (ch == 'g') {
                    g[c][r] = 1;
                    heights[c]++;
                } else if (ch == 'i') {
                    g[c][r] = 2;
                    heights[c]++;
                }
            }
        }
        int total = val.goldCount() + val.ironCount();
        int[] reversedDrops = new int[total];
        int[] budget = {Math.max(1, maxNodes)};
        Set<Long> dead = new HashSet<>();
        if (searchReverseSequence(g, heights, total, reversedDrops, 0, budget, dead)) {
            List<Integer> forward = new ArrayList<>(total);
            for (int i = total - 1; i >= 0; i--) {
                forward.add(reversedDrops[i]);
            }
            return Optional.of(forward);
        }
        return Optional.empty();
    }

    private static boolean searchReverseSequence(int[][] g, int[] heights, int remaining,
                                                 int[] reversedOut, int depth, int[] budget, Set<Long> dead) {
        if (remaining == 0) return true;
        if (budget[0] <= 0) return false;
        budget[0]--;

        long stateKey = 0L;
        for (int c = 0; c < COLS; c++) {
            stateKey = (stateKey << 3) | heights[c];
        }
        if (dead.contains(stateKey)) return false;

        int lastMover = (remaining % 2 == 1) ? 1 : 2;
        for (int c = 0; c < COLS; c++) {
            int h = heights[c];
            if (h <= 0 || g[c][h - 1] != lastMover) continue;
            g[c][h - 1] = 0;
            heights[c] = h - 1;
            // After undoing the move, neither side may have already won earlier in the game!
            boolean legalPredecessor = findAnyWinLine(g, 1).isEmpty() && findAnyWinLine(g, 2).isEmpty();
            if (legalPredecessor) {
                reversedOut[depth] = c;
                if (searchReverseSequence(g, heights, remaining - 1, reversedOut, depth + 1, budget, dead)) {
                    g[c][h - 1] = lastMover;
                    heights[c] = h;
                    return true;
                }
            }
            g[c][h - 1] = lastMover;
            heights[c] = h;
        }
        dead.add(stateKey);
        return false;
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
        this.initialBoard = toTtcGameString();
        this.dropHistory.clear();
        List<int[]> gw = findAnyWinLine(grid, 1);
        List<int[]> iw = findAnyWinLine(grid, 2);
        this.winningCells = !gw.isEmpty() ? gw : (!iw.isEmpty() ? iw : List.of());
    }

    public boolean replayDropsFromEmpty(List<Integer> drops) {
        for (int c = 0; c < COLS; c++) Arrays.fill(grid[c], 0);
        dropHistory.clear();
        totalPieces = 0;
        turn = 1;
        lastColumn = -1;
        lastLandingRow = -1;
        winningCells = List.of();
        status = GameStatus.ACTIVE;
        endReason = GameEndReason.NONE;
        winnerId = null;
        initialBoard = EMPTY_TTC_GAME;

        if (drops == null) return true;
        for (int col : drops) {
            if (status.isTerminal() || !canDropInColumn(col)) {
                return false;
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
            lastLandingRow = placedRow;
            dropHistory.add(col);
            List<int[]> winLine = findWinLineFrom(grid, col, placedRow, turn);
            if (winLine.size() >= 4) {
                winningCells = List.copyOf(winLine);
                status = GameStatus.COMPLETED;
                endReason = GameEndReason.FOUR_IN_ROW;
                winnerId = activePlayerId();
            } else if (totalPieces >= COLS * ROWS) {
                status = GameStatus.COMPLETED;
                endReason = GameEndReason.BOARD_FULL;
                winnerId = null;
            } else {
                turn = (turn == 1) ? 2 : 1;
            }
        }
        return true;
    }

    public void restoreMatchProgress(GameStatus status, GameEndReason endReason, UUID winnerId,
                                     int lastColumn, long revision) {
        restoreMatchProgress(status, endReason, winnerId, lastColumn, -1, revision, this.initialBoard, List.of());
    }

    public void restoreMatchProgress(GameStatus status, GameEndReason endReason, UUID winnerId,
                                     int lastColumn, int lastLandingRow, long revision,
                                     String savedInitialBoard, List<Integer> savedDrops) {
        if (isValidTtcGameString(savedInitialBoard)) {
            this.initialBoard = savedInitialBoard;
        }
        if (savedDrops != null && !savedDrops.isEmpty()) {
            this.dropHistory.clear();
            for (Integer c : savedDrops) {
                if (c != null && c >= 0 && c < COLS) this.dropHistory.add(c);
            }
        }
        this.status = status == null ? GameStatus.ACTIVE : status;
        this.endReason = endReason == null ? GameEndReason.NONE : endReason;
        this.winnerId = winnerId;
        this.lastColumn = lastColumn;
        this.lastLandingRow = lastLandingRow;
        this.revision = Math.max(1L, revision);
    }

    public static List<int[]> findAnyWinLine(int[][] g, int player) {
        for (int c = 0; c < COLS; c++) {
            for (int r = 0; r < ROWS; r++) {
                if (g[c][r] == player) {
                    List<int[]> line = findWinLineFrom(g, c, r, player);
                    if (line.size() >= 4) return line;
                }
            }
        }
        return List.of();
    }

    private static List<int[]> findWinLineFrom(int[][] g, int col, int row, int player) {
        int[][] dirs = {{1, 0}, {0, 1}, {1, 1}, {1, -1}};
        for (int[] d : dirs) {
            List<int[]> line = new ArrayList<>();
            line.add(new int[]{col, row});
            collectRay(g, col, row, d[0], d[1], player, line);
            collectRay(g, col, row, -d[0], -d[1], player, line);
            if (line.size() >= 4) return line;
        }
        return List.of();
    }

    private static void collectRay(int[][] g, int col, int row, int dc, int dr, int player, List<int[]> out) {
        int c = col + dc;
        int r = row + dr;
        while (c >= 0 && c < COLS && r >= 0 && r < ROWS && g[c][r] == player) {
            out.add(new int[]{c, r});
            c += dc;
            r += dr;
        }
    }

    public int[][] gridCopy() {
        int[][] copy = new int[COLS][ROWS];
        for (int c = 0; c < COLS; c++) copy[c] = Arrays.copyOf(grid[c], ROWS);
        return copy;
    }
}
