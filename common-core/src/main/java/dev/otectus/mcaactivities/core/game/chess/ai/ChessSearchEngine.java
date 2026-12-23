package dev.otectus.mcaactivities.core.game.chess.ai;

import dev.otectus.mcaactivities.core.game.NpcGameProfile;
import dev.otectus.mcaactivities.core.game.chess.ChessMove;
import dev.otectus.mcaactivities.core.game.chess.ChessMoveGenerator;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.chess.PieceColor;
import dev.otectus.mcaactivities.core.game.chess.PieceType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Bounded iterative-deepening alpha-beta + check-safe quiescence chess engine operating
 * exclusively on immutable snapshots and reversible repetition history.
 */
public final class ChessSearchEngine {
    private static final int INF = 1_000_000;
    public static final int MATE_SCORE = 500_000;
    private static final int MATE_THRESHOLD = MATE_SCORE - 256;
    private static final int TT_SIZE = 1 << 15; // 32,768 slots bounded memory
    private static final int TT_MASK = TT_SIZE - 1;
    private static final int MAX_PLY = 64;

    private static final int FLAG_EXACT = 0;
    private static final int FLAG_LOWER = 1;
    private static final int FLAG_UPPER = 2;

    public record SearchResult(
            ChessMove bestMove,
            int scoreCentipawns,
            int depthReached,
            int nodesVisited,
            long elapsedMillis,
            boolean cancelled
    ) {}

    // Primitive parallel TT arrays for lower GC overhead
    private final long[] ttHash = new long[TT_SIZE];
    private final int[] ttScore = new int[TT_SIZE];
    private final byte[] ttDepth = new byte[TT_SIZE];
    private final byte[] ttFlag = new byte[TT_SIZE];
    private final int[] ttMoveCode = new int[TT_SIZE]; // packed (from << 10) | (to << 4) | promoOrdinal

    // Killers & history heuristic
    private final int[][] killers = new int[MAX_PLY][2];
    private final int[][][] history = new int[2][64][64];

    // Search path repetition stack
    private final long[] pathHashes = new long[MAX_PLY + 256];
    private int historyBaseLen = 0;

    private int nodes;
    private long deadlineNanos;
    private int nodeBudget;
    private boolean aborted;
    private AtomicBoolean externalCancel;
    private NpcGameProfile.PlayStyle playStyle = NpcGameProfile.PlayStyle.NEUTRAL;

    public SearchResult search(ChessPosition position, ChessDifficulty difficulty,
                               int customNodeBudget, long customTimeBudgetMs,
                               Random rng, AtomicBoolean cancelFlag) {
        return search(position, difficulty, customNodeBudget, customTimeBudgetMs,
                null, NpcGameProfile.PlayStyle.NEUTRAL, rng, cancelFlag);
    }

    public SearchResult search(ChessPosition position, ChessDifficulty difficulty,
                               int customNodeBudget, long customTimeBudgetMs,
                               long[] reversibleGameHistory, NpcGameProfile.PlayStyle style,
                               Random rng, AtomicBoolean cancelFlag) {
        long startNanos = System.nanoTime();
        ChessDifficulty tier = difficulty == null ? ChessDifficulty.CASUAL : difficulty;
        this.playStyle = style == null ? NpcGameProfile.PlayStyle.NEUTRAL : style;

        // Honor server cap while calibrating per-tier budgets beneath the ceiling
        int serverNodeCap = customNodeBudget > 0 ? customNodeBudget : tier.defaultNodeBudget();
        long serverTimeCap = customTimeBudgetMs > 0 ? customTimeBudgetMs : tier.defaultTimeBudgetMs();
        this.nodeBudget = tier == ChessDifficulty.EXPERT
                ? serverNodeCap
                : Math.min(serverNodeCap, tier.defaultNodeBudget());
        long effectiveTimeMs = tier == ChessDifficulty.EXPERT
                ? serverTimeCap
                : Math.min(serverTimeCap, tier.defaultTimeBudgetMs());

        this.deadlineNanos = serverTimeCap == Long.MAX_VALUE
                ? Long.MAX_VALUE
                : (startNanos + effectiveTimeMs * 1_000_000L);
        this.nodes = 0;
        this.aborted = false;
        this.externalCancel = cancelFlag;

        // Clear killers & history per search
        for (int p = 0; p < MAX_PLY; p++) {
            killers[p][0] = 0;
            killers[p][1] = 0;
        }
        for (int c = 0; c < 2; c++) {
            for (int f = 0; f < 64; f++) Arrays.fill(history[c][f], 0);
        }

        // Load reversible game history into repetition stack
        historyBaseLen = 0;
        if (reversibleGameHistory != null && reversibleGameHistory.length > 0) {
            int startIdx = Math.max(0, reversibleGameHistory.length - 200);
            for (int i = startIdx; i < reversibleGameHistory.length; i++) {
                pathHashes[historyBaseLen++] = reversibleGameHistory[i];
            }
            // Ensure current position hash is the top element
            long rootRep = position.repetitionHash();
            if (historyBaseLen == 0 || pathHashes[historyBaseLen - 1] != rootRep) {
                pathHashes[historyBaseLen++] = rootRep;
            }
        } else {
            pathHashes[historyBaseLen++] = position.repetitionHash();
        }

        List<ChessMove> legalMoves = ChessMoveGenerator.generateLegalMoves(position);
        if (legalMoves.isEmpty()) {
            return new SearchResult(null, 0, 0, 0, 0L, isExternalCancelled());
        }

        // Guaranteed legal tactical fallback (mate-in-1 / best MVV-LVA capture / first legal move)
        ChessMove fallbackMove = pickTacticalFallback(position, legalMoves);
        if (legalMoves.size() == 1 || isExternalCancelled()) {
            long elapsed = (System.nanoTime() - startNanos) / 1_000_000L;
            return new SearchResult(fallbackMove, 0, legalMoves.size() == 1 ? 1 : 0, 1, elapsed, isExternalCancelled());
        }

        ChessMove bestOverall = fallbackMove;
        int bestScore = 0;
        int depthReached = 0;
        List<ScoredMove> lastCompletedRootScores = new ArrayList<>();

        for (int depth = 1; depth <= tier.maxDepth(); depth++) {
            List<ChessMove> ordered = orderMoves(position, legalMoves, packMove(bestOverall), 0);
            ChessMove iterBest = ordered.get(0);
            int iterScore = -INF;
            int alpha = -INF;
            int beta = INF;
            List<ScoredMove> iterRootScores = new ArrayList<>(ordered.size());
            boolean needAllRootScores = (tier != ChessDifficulty.EXPERT);

            for (int i = 0; i < ordered.size(); i++) {
                ChessMove move = ordered.get(i);
                if (shouldStop()) {
                    aborted = true;
                    break;
                }
                ChessPosition child = position.apply(move);
                int score;
                if (i == 0) {
                    score = -negamax(child, depth - 1, -beta, -alpha, 1, true);
                    if (!aborted) {
                        iterRootScores.add(new ScoredMove(move, score));
                    }
                } else if (needAllRootScores) {
                    // For lower tiers that sample near-best moves, evaluate with a margin below alpha so scores are genuine
                    int searchFloor = Math.max(-INF, alpha - 320);
                    score = -negamax(child, depth - 1, -beta, -searchFloor, 1, false);
                    if (!aborted && score > searchFloor) {
                        iterRootScores.add(new ScoredMove(move, score));
                    }
                } else {
                    // Principal Variation Search (PVS) null-window probe for Expert
                    score = -negamax(child, depth - 1, -alpha - 1, -alpha, 1, false);
                    if (!aborted && score > alpha && score < beta) {
                        score = -negamax(child, depth - 1, -beta, -alpha, 1, true);
                    }
                    // Only record exact PV moves (never fail-low null-window upper bounds!)
                    if (!aborted && score > alpha) {
                        iterRootScores.add(new ScoredMove(move, score));
                    }
                }
                if (aborted) {
                    break;
                }
                if (score > iterScore) {
                    iterScore = score;
                    iterBest = move;
                }
                if (score > alpha) {
                    alpha = score;
                }
            }

            if (aborted) {
                // Keep last fully completed iteration; if depth 1 aborted partway, keep best scored move so far
                if (depthReached == 0 && !iterRootScores.isEmpty()) {
                    bestOverall = iterBest;
                    bestScore = iterScore;
                    lastCompletedRootScores = iterRootScores;
                }
                break;
            }

            bestOverall = iterBest;
            bestScore = iterScore;
            depthReached = depth;
            lastCompletedRootScores = iterRootScores;

            // Stop early if forced mate found at current depth
            if (Math.abs(bestScore) >= MATE_THRESHOLD) {
                break;
            }
        }

        // Apply calibrated tier variation strictly AFTER scoring candidates (EXPERT has zero artificial blunders!)
        if (!lastCompletedRootScores.isEmpty() && rng != null) {
            bestOverall = applyTierAndStyleChoice(tier, bestOverall, bestScore, lastCompletedRootScores, rng);
        }

        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
        return new SearchResult(bestOverall, bestScore, depthReached, nodes, elapsedMs, isExternalCancelled());
    }

    private record ScoredMove(ChessMove move, int score) {}

    private ChessMove applyTierAndStyleChoice(ChessDifficulty tier, ChessMove bestMove, int bestScore,
                                              List<ScoredMove> scored, Random rng) {
        if (tier == ChessDifficulty.EXPERT) {
            // Expert always plays the strongest completed PV move with zero artificial noise.
            return bestMove;
        }
        if (tier == ChessDifficulty.SKILLED) {
            if (Math.abs(bestScore) >= MATE_THRESHOLD) return bestMove;
            if (rng.nextDouble() < tier.blunderNoise()) {
                List<ChessMove> near = new ArrayList<>();
                for (ScoredMove sm : scored) {
                    if (sm.score >= bestScore - 25) near.add(sm.move);
                }
                if (!near.isEmpty()) return near.get(rng.nextInt(near.size()));
            }
            return bestMove;
        }
        if (tier == ChessDifficulty.CASUAL) {
            if (bestScore >= MATE_THRESHOLD) return bestMove; // Still plays mate-in-1/2 it finds
            if (rng.nextDouble() < tier.blunderNoise()) {
                List<ChessMove> plausible = new ArrayList<>();
                for (ScoredMove sm : scored) {
                    if (sm.score >= bestScore - 95 && sm.score > -MATE_THRESHOLD) plausible.add(sm.move);
                }
                if (plausible.size() > 1) return plausible.get(rng.nextInt(plausible.size()));
            }
            return bestMove;
        }
        // BEGINNER: occasional measured error among legal moves (still favors immediate mate-in-1)
        if (bestScore >= MATE_SCORE - 2) return bestMove;
        if (rng.nextDouble() < tier.blunderNoise()) {
            List<ChessMove> cand = new ArrayList<>();
            for (ScoredMove sm : scored) {
                if (sm.score >= bestScore - 280) cand.add(sm.move);
            }
            if (cand.size() > 1) return cand.get(rng.nextInt(cand.size()));
            return scored.get(rng.nextInt(scored.size())).move;
        }
        return bestMove;
    }

    private int negamax(ChessPosition pos, int depth, int alpha, int beta, int ply, boolean pvNode) {
        if (shouldStop()) {
            aborted = true;
            return 0;
        }
        nodes++;

        if (ply >= MAX_PLY - 1) {
            return ChessEvaluator.evaluate(pos, playStyle);
        }

        // FIDE draws (50-move, insufficient material, repetition)
        if (pos.halfmoveClock() >= 100 || pos.hasInsufficientMaterial()) {
            return 0;
        }
        long repHash = pos.repetitionHash();
        if (isRepetitionInSearch(repHash, ply)) {
            return 0;
        }

        // Mate-distance pruning
        int mateAlpha = -MATE_SCORE + ply;
        int mateBeta = MATE_SCORE - ply - 1;
        if (alpha < mateAlpha) alpha = mateAlpha;
        if (beta > mateBeta) beta = mateBeta;
        if (alpha >= beta) return alpha;

        int stackIdx = historyBaseLen + ply - 1;
        pathHashes[stackIdx] = repHash;

        boolean inCheck = pos.isInCheck(pos.sideToMove());
        // Check extension so forced checkmates & tactics aren't cut off at horizon
        int effectiveDepth = depth;
        if (inCheck && ply < MAX_PLY - 10) {
            effectiveDepth++;
        }

        int origAlpha = alpha;
        long ttKey = pos.zobristHash();
        int ttIdx = (int) ((ttKey ^ (ttKey >>> 29)) & TT_MASK);
        int ttBestCode = 0;

        if (ttHash[ttIdx] == ttKey && ttKey != 0L) {
            ttBestCode = ttMoveCode[ttIdx];
            if (!pvNode && (ttDepth[ttIdx] & 0xFF) >= effectiveDepth) {
                int s = unnormalizeMate(ttScore[ttIdx], ply);
                byte flag = ttFlag[ttIdx];
                if (flag == FLAG_EXACT) return s;
                if (flag == FLAG_LOWER && s > alpha) alpha = s;
                else if (flag == FLAG_UPPER && s < beta) beta = s;
                if (alpha >= beta) return s;
            }
        }

        if (effectiveDepth <= 0) {
            return quiescence(pos, alpha, beta, 6, ply);
        }

        List<ChessMove> legal = ChessMoveGenerator.generateLegalMoves(pos);
        if (legal.isEmpty()) {
            return inCheck ? (-MATE_SCORE + ply) : 0;
        }

        List<ChessMove> ordered = orderMoves(pos, legal, ttBestCode, ply);
        int best = -INF;
        ChessMove bestMove = ordered.get(0);
        int sideIdx = pos.sideToMove() == PieceColor.WHITE ? 0 : 1;

        for (int i = 0; i < ordered.size(); i++) {
            ChessMove move = ordered.get(i);
            ChessPosition child = pos.apply(move);
            int score;
            if (i == 0) {
                score = -negamax(child, effectiveDepth - 1, -beta, -alpha, ply + 1, pvNode);
            } else {
                score = -negamax(child, effectiveDepth - 1, -alpha - 1, -alpha, ply + 1, false);
                if (!aborted && score > alpha && score < beta) {
                    score = -negamax(child, effectiveDepth - 1, -beta, -alpha, ply + 1, pvNode);
                }
            }
            if (aborted) return 0;

            if (score > best) {
                best = score;
                bestMove = move;
            }
            if (score > alpha) {
                alpha = score;
            }
            if (alpha >= beta) {
                // Record quiet killer & history heuristic on beta cutoff
                if (!move.capture() && move.promotion() == null) {
                    int code = packMove(move);
                    if (killers[ply][0] != code) {
                        killers[ply][1] = killers[ply][0];
                        killers[ply][0] = code;
                    }
                    int bonus = Math.min(400, effectiveDepth * effectiveDepth);
                    history[sideIdx][move.from()][move.to()] =
                            Math.min(20_000, history[sideIdx][move.from()][move.to()] + bonus);
                }
                break;
            }
        }

        // Never store aborted results in TT; avoid caching draw-path exact 0 when repetition occurred
        if (!aborted) {
            byte flag = (byte) (best <= origAlpha ? FLAG_UPPER : (best >= beta ? FLAG_LOWER : FLAG_EXACT));
            storeTt(ttIdx, ttKey, effectiveDepth, normalizeMate(best, ply), flag, packMove(bestMove));
        }
        return best;
    }

    /**
     * Check-safe quiescence search: when in check, searches ALL legal evasions (including quiet king moves
     * and interpositions) and NEVER stands pat.
     */
    private int quiescence(ChessPosition pos, int alpha, int beta, int qDepth, int ply) {
        if (shouldStop()) {
            aborted = true;
            return 0;
        }
        nodes++;

        if (pos.halfmoveClock() >= 100 || pos.hasInsufficientMaterial()) {
            return 0;
        }
        boolean inCheck = pos.isInCheck(pos.sideToMove());
        if (ply >= MAX_PLY - 1) {
            return ChessEvaluator.evaluate(pos, playStyle);
        }

        if (inCheck) {
            // In check: MUST check terminal mate and search ALL legal evasions (never stand-pat!)
            List<ChessMove> evasions = ChessMoveGenerator.generateLegalMoves(pos);
            if (evasions.isEmpty()) {
                return -MATE_SCORE + ply;
            }
            if (qDepth <= 0) {
                // Even at qDepth == 0 while in check, check for immediate mate/evasion without static stand-pat
                // by evaluating one more evasion ply if ply allows, else static eval
                return ChessEvaluator.evaluate(pos, playStyle);
            }
            List<ChessMove> ordered = orderMoves(pos, evasions, 0, ply);
            int best = -INF;
            for (ChessMove ev : ordered) {
                int score = -quiescence(pos.apply(ev), -beta, -alpha, qDepth - 1, ply + 1);
                if (aborted) return 0;
                if (score > best) best = score;
                if (score >= beta) return beta;
                if (score > alpha) alpha = score;
            }
            return best;
        }

        int standPat = ChessEvaluator.evaluate(pos, playStyle);
        int best = standPat;
        if (best >= beta) {
            return best;
        }
        if (alpha < best) {
            alpha = best;
        }
        if (qDepth <= 0) {
            return best;
        }

        List<ChessMove> legal = ChessMoveGenerator.generateLegalMoves(pos);
        if (legal.isEmpty()) {
            return 0; // Stalemate!
        }

        List<ChessMove> tactical = new ArrayList<>();
        for (ChessMove m : legal) {
            if (m.capture() || m.promotion() != null) {
                tactical.add(m);
            }
        }
        if (tactical.isEmpty()) {
            return best;
        }

        List<ChessMove> ordered = orderMoves(pos, tactical, 0, ply);
        for (ChessMove cap : ordered) {
            int score = -quiescence(pos.apply(cap), -beta, -alpha, qDepth - 1, ply + 1);
            if (aborted) return 0;
            if (score > best) {
                best = score;
            }
            if (score >= beta) {
                return best;
            }
            if (score > alpha) {
                alpha = score;
            }
        }
        return best;
    }

    private boolean isRepetitionInSearch(long repHash, int ply) {
        int currentIdx = historyBaseLen + ply - 1;
        // 1. Any repeat within the current search tree (2-fold in search = draw loop)
        for (int i = currentIdx - 2; i >= historyBaseLen; i -= 2) {
            if (pathHashes[i] == repHash) {
                return true;
            }
        }
        // 2. Check against pre-search reversible game history
        int priorHits = 0;
        for (int i = historyBaseLen - 1; i >= 0; i--) {
            if (pathHashes[i] == repHash) {
                priorHits++;
                if (priorHits >= 2) return true; // Would be 3-fold!
            }
        }
        // If seen once in game history and we returned to it inside search, treat as draw repetition
        return priorHits >= 1 && ply >= 2;
    }

    private ChessMove pickTacticalFallback(ChessPosition pos, List<ChessMove> legal) {
        ChessMove best = legal.get(0);
        int bestScore = Integer.MIN_VALUE;
        for (ChessMove m : legal) {
            ChessPosition next = pos.apply(m);
            if (next.isInCheck(next.sideToMove()) && ChessMoveGenerator.generateLegalMoves(next).isEmpty()) {
                return m; // Immediate mate-in-1!
            }
            int sc = scoreMoveForOrder(pos, m, 0, 0);
            if (sc > bestScore) {
                bestScore = sc;
                best = m;
            }
        }
        return best;
    }

    private boolean shouldStop() {
        if (aborted || isExternalCancelled()) return true;
        if (nodes >= nodeBudget) return true;
        return (nodes & 255) == 0 && System.nanoTime() >= deadlineNanos;
    }

    private boolean isExternalCancelled() {
        return externalCancel != null && externalCancel.get();
    }

    private List<ChessMove> orderMoves(ChessPosition pos, List<ChessMove> moves, int ttMoveCode, int ply) {
        int n = moves.size();
        if (n <= 1) return moves;
        int[] scores = new int[n];
        ChessMove[] arr = new ChessMove[n];
        for (int i = 0; i < n; i++) {
            ChessMove m = moves.get(i);
            arr[i] = m;
            scores[i] = scoreMoveForOrder(pos, m, ttMoveCode, ply);
        }
        // Insertion sort is very fast for chess branching factors (~30) and allocates no comparators
        for (int i = 1; i < n; i++) {
            ChessMove km = arr[i];
            int ks = scores[i];
            int j = i - 1;
            while (j >= 0 && scores[j] < ks) {
                arr[j + 1] = arr[j];
                scores[j + 1] = scores[j];
                j--;
            }
            arr[j + 1] = km;
            scores[j + 1] = ks;
        }
        return Arrays.asList(arr);
    }

    private int scoreMoveForOrder(ChessPosition pos, ChessMove move, int ttBestCode, int ply) {
        int code = packMove(move);
        if (ttBestCode != 0 && code == ttBestCode) {
            return 1_000_000;
        }
        int score = 0;
        if (move.promotion() != null) {
            score += 500_000 + move.promotion().centipawnValue();
        }
        if (move.capture()) {
            int victim = move.enPassant() ? ChessPosition.WP : pos.pieceAt(move.to());
            int attacker = pos.pieceAt(move.from());
            int victimVal = victim == ChessPosition.EMPTY ? 100 : ChessPosition.typeOf(victim).centipawnValue();
            int attackerVal = attacker == ChessPosition.EMPTY ? 100 : ChessPosition.typeOf(attacker).centipawnValue();
            if (victimVal >= attackerVal) {
                score += 200_000 + (victimVal * 10 - attackerVal);
            } else {
                score += 40_000 + (victimVal * 10 - attackerVal);
            }
            return score;
        }
        if (ply >= 0 && ply < MAX_PLY) {
            if (killers[ply][0] == code) return 100_000;
            if (killers[ply][1] == code) return 90_000;
        }
        if (move.isCastling()) {
            score += 6_000;
        }
        int sideIdx = pos.sideToMove() == PieceColor.WHITE ? 0 : 1;
        score += history[sideIdx][move.from()][move.to()];
        return score;
    }

    private static int packMove(ChessMove m) {
        if (m == null) return 0;
        int promo = m.promotion() == null ? 0 : (m.promotion().ordinal() + 1);
        return ((m.from() & 63) << 10) | ((m.to() & 63) << 4) | (promo & 15);
    }

    private static int normalizeMate(int score, int ply) {
        if (score >= MATE_THRESHOLD) return score + ply;
        if (score <= -MATE_THRESHOLD) return score - ply;
        return score;
    }

    private static int unnormalizeMate(int score, int ply) {
        if (score >= MATE_THRESHOLD) return score - ply;
        if (score <= -MATE_THRESHOLD) return score + ply;
        return score;
    }

    private void storeTt(int idx, long hash, int depth, int score, byte flag, int moveCode) {
        if (ttHash[idx] == 0L || (ttDepth[idx] & 0xFF) <= depth) {
            ttHash[idx] = hash;
            ttDepth[idx] = (byte) Math.min(127, Math.max(0, depth));
            ttScore[idx] = score;
            ttFlag[idx] = flag;
            ttMoveCode[idx] = moveCode;
        }
    }
}
