package dev.otectus.mcaactivities.core.game.chess.ai;

import dev.otectus.mcaactivities.core.game.chess.ChessMove;
import dev.otectus.mcaactivities.core.game.chess.ChessMoveGenerator;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.chess.PieceType;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Bounded iterative-deepening alpha-beta + quiescence search operating exclusively on immutable snapshots.
 */
public final class ChessSearchEngine {
    private static final int INF = 1_000_000;
    private static final int MATE_SCORE = 500_000;
    private static final int TT_SIZE = 1 << 14; // 16,384 slots bounded memory (~512 KB)

    public record SearchResult(
            ChessMove bestMove,
            int scoreCentipawns,
            int depthReached,
            int nodesVisited,
            long elapsedMillis,
            boolean cancelled
    ) {}

    private static final class TtEntry {
        long hash;
        int depth;
        int score;
        int flag; // 0 = exact, 1 = lowerbound, 2 = upperbound
        String bestUci;
    }

    private final TtEntry[] tt = new TtEntry[TT_SIZE];
    private int nodes;
    private long deadlineNanos;
    private int nodeBudget;
    private boolean aborted;
    private AtomicBoolean externalCancel;

    public SearchResult search(ChessPosition position, ChessDifficulty difficulty,
                               int customNodeBudget, long customTimeBudgetMs,
                               Random rng, AtomicBoolean cancelFlag) {
        long startNanos = System.nanoTime();
        long timeBudgetMs = customTimeBudgetMs > 0 ? customTimeBudgetMs : difficulty.defaultTimeBudgetMs();
        this.nodeBudget = customNodeBudget > 0 ? customNodeBudget : difficulty.defaultNodeBudget();
        this.deadlineNanos = startNanos + timeBudgetMs * 1_000_000L;
        this.nodes = 0;
        this.aborted = false;
        this.externalCancel = cancelFlag;

        List<ChessMove> legalMoves = ChessMoveGenerator.generateLegalMoves(position);
        if (legalMoves.isEmpty()) {
            return new SearchResult(null, 0, 0, 0, 0L, false);
        }

        ChessMove bestOverall = legalMoves.get(0);
        int bestScore = 0;
        int depthReached = 0;

        if (difficulty == ChessDifficulty.BEGINNER && rng != null && rng.nextDouble() < difficulty.blunderNoise()) {
            ChessMove pick = legalMoves.get(rng.nextInt(legalMoves.size()));
            long elapsed = (System.nanoTime() - startNanos) / 1_000_000L;
            return new SearchResult(pick, 0, 1, 1, elapsed, isExternalCancelled());
        }

        for (int depth = 1; depth <= difficulty.maxDepth(); depth++) {
            List<ChessMove> ordered = orderMoves(position, legalMoves, bestOverall);
            ChessMove iterBest = ordered.get(0);
            int iterScore = -INF;
            int alpha = -INF;
            int beta = INF;

            for (ChessMove move : ordered) {
                if (shouldStop()) {
                    aborted = true;
                    break;
                }
                int score = -negamax(position.apply(move), depth - 1, -beta, -alpha, 1);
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
                break;
            }
            bestOverall = iterBest;
            bestScore = iterScore;
            depthReached = depth;
            if (Math.abs(bestScore) >= MATE_SCORE - 50) {
                break;
            }
        }

        // Casual difficulty can occasionally pick a reasonable non-blunder top-3 candidate for human feel.
        if (difficulty == ChessDifficulty.CASUAL && rng != null && legalMoves.size() > 1
                && Math.abs(bestScore) < MATE_SCORE - 100
                && rng.nextDouble() < difficulty.blunderNoise()) {
            List<ChessMove> ordered = orderMoves(position, legalMoves, bestOverall);
            int cap = Math.min(3, ordered.size());
            bestOverall = ordered.get(rng.nextInt(cap));
        }

        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
        return new SearchResult(bestOverall, bestScore, depthReached, nodes, elapsedMs, isExternalCancelled());
    }

    private int negamax(ChessPosition pos, int depth, int alpha, int beta, int ply) {
        if (shouldStop()) {
            aborted = true;
            return 0;
        }
        nodes++;
        if (pos.halfmoveClock() >= 100 || pos.hasInsufficientMaterial()) {
            return 0;
        }

        int origAlpha = alpha;
        TtEntry cached = probeTt(pos.zobristHash());
        String ttBestUci = null;
        if (cached != null) {
            ttBestUci = cached.bestUci;
            if (cached.depth >= depth) {
                if (cached.flag == 0) return cached.score;
                if (cached.flag == 1 && cached.score > alpha) alpha = cached.score;
                else if (cached.flag == 2 && cached.score < beta) beta = cached.score;
                if (alpha >= beta) return cached.score;
            }
        }

        if (depth <= 0) {
            return quiescence(pos, alpha, beta, 4, ply);
        }

        List<ChessMove> legal = ChessMoveGenerator.generateLegalMoves(pos);
        if (legal.isEmpty()) {
            if (pos.isInCheck(pos.sideToMove())) {
                return -MATE_SCORE + ply;
            }
            return 0;
        }

        List<ChessMove> ordered = orderMovesWithUci(pos, legal, ttBestUci);
        int best = -INF;
        ChessMove bestMove = ordered.get(0);

        for (ChessMove move : ordered) {
            int score = -negamax(pos.apply(move), depth - 1, -beta, -alpha, ply + 1);
            if (aborted) return 0;
            if (score > best) {
                best = score;
                bestMove = move;
            }
            if (score > alpha) {
                alpha = score;
            }
            if (alpha >= beta) {
                break;
            }
        }

        int flag = best <= origAlpha ? 2 : (best >= beta ? 1 : 0);
        storeTt(pos.zobristHash(), depth, best, flag, bestMove.toUci());
        return best;
    }

    private int quiescence(ChessPosition pos, int alpha, int beta, int qDepth, int ply) {
        if (shouldStop()) {
            aborted = true;
            return 0;
        }
        nodes++;
        List<ChessMove> legal = ChessMoveGenerator.generateLegalMoves(pos);
        if (legal.isEmpty()) {
            return pos.isInCheck(pos.sideToMove()) ? (-MATE_SCORE + ply) : 0;
        }
        int standPat = ChessEvaluator.evaluate(pos);
        if (qDepth <= 0) {
            return standPat;
        }
        if (standPat >= beta) {
            return beta;
        }
        if (alpha < standPat) {
            alpha = standPat;
        }

        List<ChessMove> captures = new ArrayList<>();
        for (ChessMove m : legal) {
            if (m.capture() || m.promotion() != null) {
                captures.add(m);
            }
        }
        List<ChessMove> ordered = orderMoves(pos, captures, null);
        for (ChessMove cap : ordered) {
            int score = -quiescence(pos.apply(cap), -beta, -alpha, qDepth - 1, ply + 1);
            if (aborted) return 0;
            if (score >= beta) {
                return beta;
            }
            if (score > alpha) {
                alpha = score;
            }
        }
        return alpha;
    }

    private boolean shouldStop() {
        if (aborted || isExternalCancelled()) return true;
        if (nodes >= nodeBudget) return true;
        return (nodes & 255) == 0 && System.nanoTime() >= deadlineNanos;
    }

    private boolean isExternalCancelled() {
        return externalCancel != null && externalCancel.get();
    }

    private List<ChessMove> orderMoves(ChessPosition pos, List<ChessMove> moves, ChessMove pvMove) {
        String pvUci = pvMove == null ? null : pvMove.toUci();
        return orderMovesWithUci(pos, moves, pvUci);
    }

    private List<ChessMove> orderMovesWithUci(ChessPosition pos, List<ChessMove> moves, String pvUci) {
        List<ChessMove> sorted = new ArrayList<>(moves);
        sorted.sort((a, b) -> Integer.compare(scoreMoveForOrder(pos, b, pvUci), scoreMoveForOrder(pos, a, pvUci)));
        return sorted;
    }

    private static int scoreMoveForOrder(ChessPosition pos, ChessMove move, String pvUci) {
        if (pvUci != null && pvUci.equals(move.toUci())) {
            return 100_000;
        }
        int score = 0;
        if (move.capture()) {
            int victim = pos.pieceAt(move.to());
            int attacker = pos.pieceAt(move.from());
            int victimVal = victim == ChessPosition.EMPTY ? 100 : ChessPosition.typeOf(victim).centipawnValue();
            int attackerVal = attacker == ChessPosition.EMPTY ? 100 : ChessPosition.typeOf(attacker).centipawnValue();
            score += 10_000 + (victimVal * 10 - attackerVal);
        }
        if (move.promotion() != null) {
            score += 5_000 + move.promotion().centipawnValue();
        }
        if (move.isCastling()) {
            score += 500;
        }
        PieceType movedType = ChessPosition.typeOf(pos.pieceAt(move.from()));
        if (movedType == PieceType.PAWN) {
            score += 20;
        }
        return score;
    }

    private TtEntry probeTt(long hash) {
        TtEntry e = tt[(int) (hash & (TT_SIZE - 1))];
        return (e != null && e.hash == hash) ? e : null;
    }

    private void storeTt(long hash, int depth, int score, int flag, String bestUci) {
        int idx = (int) (hash & (TT_SIZE - 1));
        TtEntry e = tt[idx];
        if (e == null || e.depth <= depth) {
            TtEntry fresh = new TtEntry();
            fresh.hash = hash;
            fresh.depth = depth;
            fresh.score = score;
            fresh.flag = flag;
            fresh.bestUci = bestUci;
            tt[idx] = fresh;
        }
    }
}
