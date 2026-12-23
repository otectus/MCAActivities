package dev.otectus.mcaactivities.core.game.ttc;

import dev.otectus.mcaactivities.core.game.NpcGameProfile;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessDifficulty;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Iterative-deepening alpha-beta negamax Connect Four engine using a 7-bit-per-column bitboard
 * with top sentinel bits (zero cross-column wrap), mirrored canonical transposition keys,
 * gravity-aware threat evaluation, and exact late-endgame solving.
 */
public final class ConnectFourAi {
    public static final int DEFAULT_NODE_BUDGET = 100_000;
    public static final long DEFAULT_TIME_BUDGET_MS = 250L;

    private static final int COLS = 7;
    private static final int ROWS = 6;
    private static final int H1 = ROWS + 1; // 7 bits per column (bit 6 is always-0 sentinel)
    private static final int[] COL_ORDER = {3, 2, 4, 1, 5, 0, 6};

    private static final long BOTTOM_MASK = 0x000040810204081L; // bits 0, 7, 14, 21, 28, 35, 42
    private static final long BOARD_MASK = BOTTOM_MASK * ((1L << ROWS) - 1); // all 42 playable bits
    private static final long[] COL_BOTTOM = new long[COLS];
    private static final long[] COL_TOP = new long[COLS];
    private static final long[] COL_MASK = new long[COLS];

    static {
        for (int c = 0; c < COLS; c++) {
            COL_BOTTOM[c] = 1L << (c * H1);
            COL_TOP[c] = 1L << (c * H1 + (ROWS - 1));
            COL_MASK[c] = ((1L << ROWS) - 1) << (c * H1);
        }
    }

    private static final int INF = 1_000_000;
    private static final int WIN_SCORE = 100_000;
    private static final int TT_SIZE = 1 << 16; // 65,536 entries
    private static final int TT_MASK = TT_SIZE - 1;

    private static final int FLAG_EXACT = 0;
    private static final int FLAG_LOWER = 1;
    private static final int FLAG_UPPER = 2;

    public record SearchResult(
            int bestColumn,
            int score,
            int depthReached,
            int nodesVisited,
            long elapsedMillis,
            boolean cancelled,
            boolean solvedExact
    ) {}

    public record BitboardSnapshot(long currentPos, long mask, int movesPlayed, int sideToMove) {
        public static BitboardSnapshot fromMatch(ConnectFourMatchState state) {
            return fromGrid(state.gridCopy(), state.getTurn());
        }

        public static BitboardSnapshot fromGrid(int[][] grid, int sideToMove) {
            long cur = 0L;
            long mask = 0L;
            int moves = 0;
            for (int c = 0; c < COLS; c++) {
                for (int r = 0; r < ROWS; r++) {
                    int v = grid[c][r];
                    if (v != 0) {
                        long bit = 1L << (c * H1 + r);
                        mask |= bit;
                        if (v == sideToMove) cur |= bit;
                        moves++;
                    }
                }
            }
            return new BitboardSnapshot(cur, mask, moves, sideToMove);
        }
    }

    // Instance search workspace (zero shared mutable state across threads!)
    private final long[] ttKey = new long[TT_SIZE];
    private final int[] ttScore = new int[TT_SIZE];
    private final byte[] ttDepth = new byte[TT_SIZE];
    private final byte[] ttFlag = new byte[TT_SIZE];
    private final byte[] ttBestCol = new byte[TT_SIZE];

    private int nodes;
    private int nodeBudget;
    private long deadlineNanos;
    private boolean aborted;
    private AtomicBoolean externalCancel;
    private NpcGameProfile.PlayStyle style = NpcGameProfile.PlayStyle.NEUTRAL;

    public ConnectFourAi() {}

    public static int chooseColumn(ConnectFourMatchState state, int skillLevel, Random rng) {
        return chooseColumn(state, ChessDifficulty.fromSkillLevel(skillLevel), NpcGameProfile.PlayStyle.NEUTRAL,
                DEFAULT_NODE_BUDGET, DEFAULT_TIME_BUDGET_MS, rng, null);
    }

    public static int chooseColumn(ConnectFourMatchState state, ChessDifficulty tier,
                                   NpcGameProfile.PlayStyle style, int nodeBudget, long timeBudgetMs,
                                   Random rng, AtomicBoolean cancelFlag) {
        if (state == null || state.getStatus().isTerminal()) return -1;
        BitboardSnapshot snap = BitboardSnapshot.fromMatch(state);
        ConnectFourAi engine = new ConnectFourAi();
        SearchResult res = engine.search(snap, tier, style, nodeBudget, timeBudgetMs, rng, cancelFlag);
        return res.bestColumn();
    }

    public SearchResult search(BitboardSnapshot snap, ChessDifficulty tier, NpcGameProfile.PlayStyle playStyle,
                               int maxNodesCap, long maxTimeMsCap, Random rng, AtomicBoolean cancelFlag) {
        long startNanos = System.nanoTime();
        ChessDifficulty effective = tier == null ? ChessDifficulty.CASUAL : tier;
        this.style = playStyle == null ? NpcGameProfile.PlayStyle.NEUTRAL : playStyle;
        this.externalCancel = cancelFlag;
        this.nodes = 0;
        this.aborted = false;

        int capNodes = maxNodesCap > 0 ? maxNodesCap : DEFAULT_NODE_BUDGET;
        long capMs = maxTimeMsCap > 0 ? maxTimeMsCap : DEFAULT_TIME_BUDGET_MS;

        int tierNodes;
        long tierMs;
        int maxDepth;
        switch (effective) {
            case BEGINNER -> { tierNodes = Math.min(capNodes, 1200); tierMs = Math.min(capMs, 60L); maxDepth = 2; }
            case CASUAL -> { tierNodes = Math.min(capNodes, 8000); tierMs = Math.min(capMs, 120L); maxDepth = 4; }
            case SKILLED -> { tierNodes = Math.min(capNodes, 35000); tierMs = Math.min(capMs, 190L); maxDepth = 7; }
            case EXPERT -> { tierNodes = capNodes; tierMs = capMs; maxDepth = 42 - snap.movesPlayed(); }
            default -> { tierNodes = capNodes; tierMs = capMs; maxDepth = 6; }
        }
        this.nodeBudget = Math.max(64, tierNodes);
        this.deadlineNanos = capMs == Long.MAX_VALUE ? Long.MAX_VALUE : (startNanos + tierMs * 1_000_000L);

        long cur = snap.currentPos();
        long mask = snap.mask();
        int movesPlayed = snap.movesPlayed();
        int remaining = 42 - movesPlayed;

        List<Integer> legal = new ArrayList<>(COLS);
        for (int c : COL_ORDER) {
            if (canPlay(mask, c)) legal.add(c);
        }
        if (legal.isEmpty() || hasFour(cur) || hasFour(cur ^ mask)) {
            return new SearchResult(-1, 0, 0, 0, 0L, isExternalCancelled(), true);
        }

        // 1. Immediate winning column (all tiers see 1-move wins)
        for (int c : legal) {
            if (isWinningMove(cur, mask, c)) {
                long ms = (System.nanoTime() - startNanos) / 1_000_000L;
                return new SearchResult(c, WIN_SCORE - 1, 1, 1, ms, isExternalCancelled(), true);
            }
        }

        // 2. Immediate forced blocks (if opponent wins next move)
        long opp = cur ^ mask;
        List<Integer> forcedBlocks = new ArrayList<>();
        for (int c : legal) {
            if (isWinningMove(opp, mask, c)) {
                forcedBlocks.add(c);
            }
        }
        if (forcedBlocks.size() == 1 && (effective != ChessDifficulty.BEGINNER || rng == null || rng.nextDouble() < 0.72)) {
            long ms = (System.nanoTime() - startNanos) / 1_000_000L;
            return new SearchResult(forcedBlocks.get(0), 0, 1, 1, ms, isExternalCancelled(), false);
        }

        // Tactical fallback (safe non-suicide centermost move)
        int bestCol = pickSafeTacticalFallback(cur, mask, legal);
        int bestScore = 0;
        int depthReached = 0;
        boolean solvedExact = false;

        if (isExternalCancelled()) {
            long ms = (System.nanoTime() - startNanos) / 1_000_000L;
            return new SearchResult(bestCol, 0, 0, 0, ms, true, false);
        }

        // Beginner occasional measured error (still plays immediate wins, handled above)
        if (effective == ChessDifficulty.BEGINNER && rng != null && rng.nextDouble() < 0.30) {
            int pick = legal.get(rng.nextInt(legal.size()));
            long ms = (System.nanoTime() - startNanos) / 1_000_000L;
            return new SearchResult(pick, 0, 1, 1, ms, isExternalCancelled(), false);
        }

        int[] lastRootScores = new int[COLS];
        boolean[] lastRootScored = new boolean[COLS];

        boolean fullRootWindow = (effective == ChessDifficulty.CASUAL);
        int depthCap = Math.min(maxDepth, remaining);
        for (int depth = 1; depth <= depthCap; depth++) {
            int[] ordered = orderMoves(cur, mask, bestCol);
            int iterBestCol = -1;
            int iterBestScore = -INF;
            int alpha = -INF;
            int beta = INF;
            int[] iterScores = new int[COLS];
            boolean[] iterScored = new boolean[COLS];

            for (int i = 0; i < ordered.length; i++) {
                int c = ordered[i];
                if (c < 0) break;
                if (shouldStop()) {
                    aborted = true;
                    break;
                }
                long nextMask = mask | ((mask + COL_BOTTOM[c]) & COL_MASK[c]);
                long nextCur = cur ^ mask; // opponent becomes side-to-move
                int childAlpha = fullRootWindow ? -INF : -beta;
                int childBeta = fullRootWindow ? INF : -alpha;
                int score = -negamax(nextCur, nextMask, movesPlayed + 1, depth - 1, childAlpha, childBeta, 1);
                if (aborted) break;

                iterScores[c] = score;
                iterScored[c] = true;
                if (score > iterBestScore) {
                    iterBestScore = score;
                    iterBestCol = c;
                }
                if (score > alpha) alpha = score;
            }

            if (aborted) break;

            if (iterBestCol >= 0) {
                bestCol = iterBestCol;
                bestScore = iterBestScore;
                depthReached = depth;
                System.arraycopy(iterScores, 0, lastRootScores, 0, COLS);
                System.arraycopy(iterScored, 0, lastRootScored, 0, COLS);
            }
            if (depth >= remaining || Math.abs(bestScore) >= WIN_SCORE - 64) {
                solvedExact = true;
                break;
            }
        }

        // Controlled lower-tier variety only (EXPERT and SKILLED strictly play the PV bestCol
        // and never randomize over alpha-beta fail-low bounds).
        if (effective == ChessDifficulty.CASUAL && rng != null
                && Math.abs(bestScore) < WIN_SCORE - 100 && rng.nextDouble() < 0.16) {
            List<Integer> near = new ArrayList<>();
            for (int c : legal) {
                if (lastRootScored[c] && lastRootScores[c] >= bestScore - 45) near.add(c);
            }
            if (near.size() > 1) {
                bestCol = near.get(rng.nextInt(near.size()));
            }
        }

        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
        return new SearchResult(bestCol, bestScore, depthReached, nodes, elapsedMs, isExternalCancelled(), solvedExact);
    }

    private int negamax(long cur, long mask, int movesPlayed, int depth, int alpha, int beta, int ply) {
        if (shouldStop()) {
            aborted = true;
            return 0;
        }
        nodes++;

        if (movesPlayed >= 42) {
            return 0;
        }

        // Check immediate winning move (exact 1-ply terminal)
        long winningMoves = computeWinningSpots(cur, mask) & possibleMovesMask(mask);
        if (winningMoves != 0L) {
            return WIN_SCORE - ply - 1;
        }

        // Upper bound pruning by earliest possible win
        int maxPossible = WIN_SCORE - ply - 2;
        if (beta > maxPossible) {
            beta = maxPossible;
            if (alpha >= beta) return beta;
        }

        // Mirror-canonical TT probe
        long key = cur + mask;
        long mKey = mirror(cur) + mirror(mask);
        boolean mirrored = mKey < key;
        long canonKey = mirrored ? mKey : key;
        int ttIdx = (int) ((canonKey ^ (canonKey >>> 23) ^ (canonKey >>> 41)) & TT_MASK);

        int ttMove = -1;
        int origAlpha = alpha;
        if (ttKey[ttIdx] == canonKey && ttKey[ttIdx] != 0L) {
            int storedCol = ttBestCol[ttIdx];
            if (storedCol >= 0 && storedCol < COLS) {
                ttMove = mirrored ? (COLS - 1 - storedCol) : storedCol;
            }
            int storedDepth = ttDepth[ttIdx] & 0xFF;
            if (storedDepth >= depth) {
                int s = unnormalizeMate(ttScore[ttIdx], ply);
                byte flag = ttFlag[ttIdx];
                if (flag == FLAG_EXACT) return s;
                if (flag == FLAG_LOWER && s > alpha) alpha = s;
                else if (flag == FLAG_UPPER && s < beta) beta = s;
                if (alpha >= beta) return s;
            }
        }

        // Forced-block / non-losing move analysis
        long opp = cur ^ mask;
        long possible = possibleMovesMask(mask);
        long oppWinSpots = computeWinningSpots(opp, mask);
        long forced = possible & oppWinSpots;
        if (forced != 0L) {
            // If opponent has 2+ immediate winning spots, we lose next turn
            if ((forced & (forced - 1L)) != 0L) {
                return -(WIN_SCORE - ply - 2);
            }
            // Exactly one forced block: search only that column (and don't drop depth if opponent forced us)
            int col = bitToCol(forced);
            long nextMask = mask | forced;
            int score = -negamax(opp, nextMask, movesPlayed + 1, Math.max(0, depth - 1), -beta, -alpha, ply + 1);
            if (!aborted) {
                storeTt(ttIdx, canonKey, depth, normalizeMate(score, ply),
                        (byte) (score <= origAlpha ? FLAG_UPPER : (score >= beta ? FLAG_LOWER : FLAG_EXACT)),
                        mirrored ? (COLS - 1 - col) : col);
            }
            return score;
        }

        if (depth <= 0) {
            return evaluate(cur, mask, oppWinSpots);
        }

        // Avoid moves that directly hand the opponent a winning spot right above our drop, unless all moves do
        long safeMoves = possible & ~(oppWinSpots >>> 1);
        if (safeMoves == 0L) {
            return -(WIN_SCORE - ply - 2);
        }

        int[] ordered = orderMovesFromMask(cur, mask, safeMoves, ttMove);
        int best = -INF;
        int bestCol = ordered[0];

        for (int i = 0; i < ordered.length; i++) {
            int c = ordered[i];
            if (c < 0) break;
            long moveBit = (mask + COL_BOTTOM[c]) & COL_MASK[c];
            int score = -negamax(opp, mask | moveBit, movesPlayed + 1, depth - 1, -beta, -alpha, ply + 1);
            if (aborted) return 0;
            if (score > best) {
                best = score;
                bestCol = c;
            }
            if (score > alpha) alpha = score;
            if (alpha >= beta) break;
        }

        byte flag = (byte) (best <= origAlpha ? FLAG_UPPER : (best >= beta ? FLAG_LOWER : FLAG_EXACT));
        storeTt(ttIdx, canonKey, depth, normalizeMate(best, ply), flag, mirrored ? (COLS - 1 - bestCol) : bestCol);
        return best;
    }

    private void storeTt(int idx, long key, int depth, int score, byte flag, int col) {
        if (ttKey[idx] == 0L || (ttDepth[idx] & 0xFF) <= depth) {
            ttKey[idx] = key;
            ttDepth[idx] = (byte) Math.min(127, depth);
            ttScore[idx] = score;
            ttFlag[idx] = flag;
            ttBestCol[idx] = (byte) col;
        }
    }

    private static int normalizeMate(int score, int ply) {
        if (score >= WIN_SCORE - 128) return score + ply;
        if (score <= -(WIN_SCORE - 128)) return score - ply;
        return score;
    }

    private static int unnormalizeMate(int score, int ply) {
        if (score >= WIN_SCORE - 128) return score - ply;
        if (score <= -(WIN_SCORE - 128)) return score + ply;
        return score;
    }

    /** Gravity-aware bitboard evaluation from side-to-move's perspective. */
    private int evaluate(long cur, long mask, long oppWinSpots) {
        long opp = cur ^ mask;
        long myWinSpots = computeWinningSpots(cur, mask);
        long possible = possibleMovesMask(mask);

        int myThreats = Long.bitCount(myWinSpots);
        int oppThreats = Long.bitCount(oppWinSpots);

        // Immediate playable threats & stacked vertical double threats (unstoppable!)
        int myPlayable = Long.bitCount(myWinSpots & possible);
        int oppPlayable = Long.bitCount(oppWinSpots & possible);
        int myStacked = Long.bitCount(myWinSpots & (myWinSpots >>> 1));
        int oppStacked = Long.bitCount(oppWinSpots & (oppWinSpots >>> 1));

        // Center column & inner-column control
        int center = Long.bitCount(cur & COL_MASK[3]) - Long.bitCount(opp & COL_MASK[3]);
        int inner = Long.bitCount(cur & (COL_MASK[2] | COL_MASK[4]))
                - Long.bitCount(opp & (COL_MASK[2] | COL_MASK[4]));

        int aggBonus = (int) Math.round((style.aggression() - 0.5) * 6.0);
        int score = (myThreats - oppThreats) * (28 + aggBonus)
                + (myPlayable - oppPlayable) * 36
                + (myStacked - oppStacked) * 80
                + center * 14
                + inner * 6;
        return score;
    }

    private int[] orderMoves(long cur, long mask, int pvCol) {
        return orderMovesFromMask(cur, mask, possibleMovesMask(mask), pvCol);
    }

    private int[] orderMovesFromMask(long cur, long mask, long moveMask, int ttCol) {
        int[] cols = new int[COLS];
        int[] scores = new int[COLS];
        int count = 0;
        for (int c : COL_ORDER) {
            long bit = (mask + COL_BOTTOM[c]) & COL_MASK[c];
            if ((moveMask & bit) == 0L) continue;
            int sc = (c == ttCol) ? 100_000 : 0;
            // Threat count created by playing column c
            long nextCur = cur | bit;
            sc += Long.bitCount(computeWinningSpots(nextCur, mask | bit)) * 12;
            sc += (3 - Math.abs(c - 3)) * 4;
            cols[count] = c;
            scores[count] = sc;
            count++;
        }
        // Small insertion sort (<= 7 elements, zero allocations)
        for (int i = 1; i < count; i++) {
            int kCol = cols[i];
            int kSc = scores[i];
            int j = i - 1;
            while (j >= 0 && scores[j] < kSc) {
                cols[j + 1] = cols[j];
                scores[j + 1] = scores[j];
                j--;
            }
            cols[j + 1] = kCol;
            scores[j + 1] = kSc;
        }
        for (int i = count; i < COLS; i++) cols[i] = -1;
        return cols;
    }

    private static int pickSafeTacticalFallback(long cur, long mask, List<Integer> legal) {
        long opp = cur ^ mask;
        long oppWins = computeWinningSpots(opp, mask);
        for (int c : legal) {
            long bit = (mask + COL_BOTTOM[c]) & COL_MASK[c];
            if ((oppWins & (bit << 1)) == 0L) {
                return c;
            }
        }
        return legal.get(0);
    }

    private boolean shouldStop() {
        if (aborted || isExternalCancelled()) return true;
        if (nodes >= nodeBudget) return true;
        return (nodes & 255) == 0 && System.nanoTime() >= deadlineNanos;
    }

    private boolean isExternalCancelled() {
        return externalCancel != null && externalCancel.get();
    }

    public static boolean canPlay(long mask, int col) {
        return col >= 0 && col < COLS && (mask & COL_TOP[col]) == 0L;
    }

    public static boolean isWinningMove(long cur, long mask, int col) {
        if (!canPlay(mask, col)) return false;
        long moveBit = (mask + COL_BOTTOM[col]) & COL_MASK[col];
        return hasFour(cur | moveBit);
    }

    public static long possibleMovesMask(long mask) {
        return (mask + BOTTOM_MASK) & BOARD_MASK;
    }

    /** Exact bitboard 4-in-a-row check with zero cross-column wrap (sentinel bit 6 per column is always 0). */
    public static boolean hasFour(long pos) {
        long m = pos & (pos >>> 7);
        if ((m & (m >>> 14)) != 0L) return true;
        m = pos & (pos >>> 6);
        if ((m & (m >>> 12)) != 0L) return true;
        m = pos & (pos >>> 8);
        if ((m & (m >>> 16)) != 0L) return true;
        m = pos & (pos >>> 1);
        return (m & (m >>> 2)) != 0L;
    }

    /** Bitmask of all empty cells on the board where placing a disc for `pos` completes 4-in-a-row. */
    public static long computeWinningSpots(long pos, long mask) {
        // Vertical (only upward from 3 stacked discs)
        long r = (pos << 1) & (pos << 2) & (pos << 3);

        // Horizontal (shift 7)
        long p = (pos << 7) & (pos << 14);
        r |= p & (pos << 21);
        r |= p & (pos >>> 7);
        p = (pos >>> 7) & (pos >>> 14);
        r |= p & (pos << 7);
        r |= p & (pos >>> 21);

        // Diagonal 1 (shift 6)
        p = (pos << 6) & (pos << 12);
        r |= p & (pos << 18);
        r |= p & (pos >>> 6);
        p = (pos >>> 6) & (pos >>> 12);
        r |= p & (pos << 6);
        r |= p & (pos >>> 18);

        // Diagonal 2 (shift 8)
        p = (pos << 8) & (pos << 16);
        r |= p & (pos << 24);
        r |= p & (pos >>> 8);
        p = (pos >>> 8) & (pos >>> 16);
        r |= p & (pos << 8);
        r |= p & (pos >>> 24);

        return r & (BOARD_MASK ^ mask);
    }

    /** Reverses the 7 7-bit column lanes for horizontal mirror symmetry. */
    public static long mirror(long bits) {
        long out = 0L;
        for (int c = 0; c < COLS; c++) {
            long colBits = (bits >>> (c * H1)) & 0x7FL;
            out |= colBits << ((COLS - 1 - c) * H1);
        }
        return out;
    }

    private static int bitToCol(long singleBit) {
        int idx = Long.numberOfTrailingZeros(singleBit);
        return idx / H1;
    }
}
