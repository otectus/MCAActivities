package dev.otectus.mcaactivities.game;

import dev.otectus.mcaactivities.core.game.NpcGameProfile;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessDifficulty;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessSearchEngine;
import dev.otectus.mcaactivities.core.game.ttc.ConnectFourAi;
import dev.otectus.mcaactivities.core.game.ttc.ConnectFourMatchState;

import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Bounded, priority-scheduled off-thread AI worker pool for Chess and Connect Four.
 *
 * <p>Invariants:
 * <ul>
 *   <li>Bounded worker threads (default 2, daemon, low priority) and bounded queue (default 16).</li>
 *   <li>Player-involved matches get strictly higher priority than autonomous NPC-vs-NPC matches,
 *       with FIFO sequence ordering within the same priority class for fairness.</li>
 *   <li>At most one pending/running job per match ID: submitting a newer job cancels and replaces
 *       any older job for that match cleanly.</li>
 *   <li>Never runs searches on the server tick thread (no {@code CallerRunsPolicy}); on queue
 *       saturation returns a failed/saturated future so the coordinator can retry with backoff or
 *       use a safe tactical fallback.</li>
 *   <li>Bound to a server lifecycle token so shutdown/world-change immediately drains and invalidates
 *       every in-flight task.</li>
 * </ul>
 */
public final class AsyncGameWorker {
    public static final int DEFAULT_WORKERS = 2;
    public static final int DEFAULT_QUEUE_CAPACITY = 16;

    public record Diagnostics(
            int workerThreads,
            int activeCount,
            int queueSize,
            int queueCapacity,
            long submittedCount,
            long completedCount,
            long cancelledCount,
            long rejectedCount,
            long failedCount,
            long lastElapsedMs,
            int lastDepth,
            long lastNodes
    ) {}

    private static final class PrioritizedJob implements Runnable, Comparable<PrioritizedJob> {
        final UUID matchId;
        final boolean playerMatch;
        final long seq;
        final long lifecycleToken;
        final AtomicBoolean cancelFlag;
        final Runnable body;

        PrioritizedJob(UUID matchId, boolean playerMatch, long seq, long lifecycleToken,
                       AtomicBoolean cancelFlag, Runnable body) {
            this.matchId = matchId;
            this.playerMatch = playerMatch;
            this.seq = seq;
            this.lifecycleToken = lifecycleToken;
            this.cancelFlag = cancelFlag;
            this.body = body;
        }

        @Override
        public int compareTo(PrioritizedJob o) {
            if (this.playerMatch != o.playerMatch) {
                return this.playerMatch ? -1 : 1;
            }
            return Long.compare(this.seq, o.seq);
        }

        @Override
        public void run() {
            body.run();
        }
    }

    private record ActiveHandle(AtomicBoolean cancelFlag, CompletableFuture<?> future) {}

    private ThreadPoolExecutor executor;
    private int configuredWorkers = DEFAULT_WORKERS;
    private int configuredQueueCapacity = DEFAULT_QUEUE_CAPACITY;

    private final AtomicLong lifecycleToken = new AtomicLong(1L);
    private final AtomicLong sequence = new AtomicLong(0L);
    private final AtomicInteger queuedCounter = new AtomicInteger(0);
    private final Map<UUID, ActiveHandle> activeTokens = new ConcurrentHashMap<>();

    private final AtomicLong submittedCount = new AtomicLong();
    private final AtomicLong completedCount = new AtomicLong();
    private final AtomicLong cancelledCount = new AtomicLong();
    private final AtomicLong rejectedCount = new AtomicLong();
    private final AtomicLong failedCount = new AtomicLong();
    private volatile long lastElapsedMs;
    private volatile int lastDepth;
    private volatile long lastNodes;

    public synchronized void start() {
        start(configuredWorkers, configuredQueueCapacity);
    }

    public synchronized void start(int workers, int queueCapacity) {
        int safeWorkers = Math.max(1, Math.min(8, workers));
        int safeCap = Math.max(4, Math.min(128, queueCapacity));
        if (executor != null && !executor.isShutdown()
                && safeWorkers == configuredWorkers && safeCap == configuredQueueCapacity) {
            return;
        }
        shutdown();
        configuredWorkers = safeWorkers;
        configuredQueueCapacity = safeCap;
        lifecycleToken.incrementAndGet();
        AtomicInteger threadNum = new AtomicInteger(1);
        ThreadFactory factory = r -> {
            Thread t = new Thread(r, "mcaactivities-game-ai-" + threadNum.getAndIncrement());
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY + 1);
            return t;
        };
        PriorityBlockingQueue<Runnable> queue = new PriorityBlockingQueue<>(safeCap);
        executor = new ThreadPoolExecutor(safeWorkers, safeWorkers, 30L, TimeUnit.SECONDS, queue, factory);
        executor.allowCoreThreadTimeOut(true);
    }

    public synchronized void shutdown() {
        lifecycleToken.incrementAndGet();
        for (ActiveHandle handle : activeTokens.values()) {
            if (handle.cancelFlag().compareAndSet(false, true)) {
                cancelledCount.incrementAndGet();
            }
            handle.future().cancel(false);
        }
        activeTokens.clear();
        queuedCounter.set(0);
        if (executor != null) {
            executor.shutdownNow();
            try {
                executor.awaitTermination(500L, TimeUnit.MILLISECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            executor = null;
        }
    }

    public long currentLifecycleToken() {
        return lifecycleToken.get();
    }

    public boolean cancelMatchSearch(UUID matchId) {
        if (matchId == null) return false;
        ActiveHandle prev = activeTokens.remove(matchId);
        if (prev != null) {
            prev.future().cancel(false);
            if (prev.cancelFlag().compareAndSet(false, true)) {
                cancelledCount.incrementAndGet();
                return true;
            }
        }
        return false;
    }

    public boolean hasActiveSearch(UUID matchId) {
        ActiveHandle handle = activeTokens.get(matchId);
        return handle != null && !handle.cancelFlag().get();
    }

    public CompletableFuture<ChessSearchEngine.SearchResult> submitChess(
            UUID matchId,
            ChessPosition immutableSnapshot,
            long[] reversibleHistory,
            ChessDifficulty difficulty,
            NpcGameProfile.PlayStyle style,
            int nodeBudget,
            long timeBudgetMs,
            long seed,
            boolean playerMatch) {
        Objects.requireNonNull(matchId, "matchId");
        Objects.requireNonNull(immutableSnapshot, "immutableSnapshot");
        final long[] historyCopy = reversibleHistory == null ? new long[0] : reversibleHistory.clone();
        final ChessDifficulty safeDiff = difficulty == null ? ChessDifficulty.CASUAL : difficulty;

        return submitTask(matchId, playerMatch, (cancel, token) -> {
            ChessSearchEngine engine = new ChessSearchEngine();
            ChessSearchEngine.SearchResult result = engine.search(
                    immutableSnapshot, safeDiff, nodeBudget, timeBudgetMs,
                    historyCopy, style, new Random(seed), cancel);
            lastElapsedMs = result.elapsedMillis();
            lastDepth = result.depthReached();
            lastNodes = result.nodesVisited();
            return result;
        });
    }

    public CompletableFuture<ConnectFourAi.SearchResult> submitConnectFour(
            UUID matchId,
            ConnectFourMatchState immutableCopy,
            ChessDifficulty difficulty,
            NpcGameProfile.PlayStyle style,
            int nodeBudget,
            long timeBudgetMs,
            long seed,
            boolean playerMatch) {
        Objects.requireNonNull(matchId, "matchId");
        Objects.requireNonNull(immutableCopy, "immutableCopy");
        final ConnectFourAi.BitboardSnapshot snapshot = ConnectFourAi.BitboardSnapshot.fromMatch(immutableCopy);
        final ChessDifficulty safeDiff = difficulty == null ? ChessDifficulty.CASUAL : difficulty;

        return submitTask(matchId, playerMatch, (cancel, token) -> {
            ConnectFourAi engine = new ConnectFourAi();
            ConnectFourAi.SearchResult result = engine.search(
                    snapshot, safeDiff, style, nodeBudget, timeBudgetMs, new Random(seed), cancel);
            lastElapsedMs = result.elapsedMillis();
            lastDepth = result.depthReached();
            lastNodes = result.nodesVisited();
            return result;
        });
    }

    @FunctionalInterface
    private interface SearchWork<T> {
        T run(AtomicBoolean cancelFlag, long lifecycleToken);
    }

    private <T> CompletableFuture<T> submitTask(UUID matchId, boolean playerMatch, SearchWork<T> work) {
        ThreadPoolExecutor exec;
        long token;
        synchronized (this) {
            if (executor == null || executor.isShutdown()) {
                start();
            }
            exec = executor;
            token = lifecycleToken.get();
        }
        // Coalesce: cancel any existing work for this match before enqueuing a new one.
        cancelMatchSearch(matchId);

        int queuedNow = queuedCounter.incrementAndGet();
        if (queuedNow > configuredQueueCapacity + configuredWorkers) {
            queuedCounter.decrementAndGet();
            rejectedCount.incrementAndGet();
            CompletableFuture<T> saturated = new CompletableFuture<>();
            saturated.completeExceptionally(new RejectedExecutionException("AI worker queue saturated"));
            return saturated;
        }

        AtomicBoolean cancel = new AtomicBoolean(false);
        CompletableFuture<T> future = new CompletableFuture<>();
        ActiveHandle handle = new ActiveHandle(cancel, future);
        activeTokens.put(matchId, handle);
        submittedCount.incrementAndGet();

        PrioritizedJob job = new PrioritizedJob(matchId, playerMatch, sequence.incrementAndGet(), token, cancel, () -> {
            try {
                if (cancel.get() || lifecycleToken.get() != token) {
                    future.cancel(false);
                    return;
                }
                T result = work.run(cancel, token);
                if (cancel.get() || lifecycleToken.get() != token) {
                    future.cancel(false);
                    return;
                }
                completedCount.incrementAndGet();
                future.complete(result);
            } catch (Throwable t) {
                failedCount.incrementAndGet();
                future.completeExceptionally(t);
            } finally {
                queuedCounter.decrementAndGet();
                activeTokens.remove(matchId, handle);
            }
        });

        try {
            exec.execute(job);
        } catch (RejectedExecutionException ex) {
            queuedCounter.decrementAndGet();
            activeTokens.remove(matchId, handle);
            rejectedCount.incrementAndGet();
            future.completeExceptionally(ex);
        }
        return future;
    }

    public Diagnostics diagnostics() {
        ThreadPoolExecutor exec = executor;
        return new Diagnostics(
                configuredWorkers,
                exec == null ? 0 : exec.getActiveCount(),
                exec == null ? 0 : exec.getQueue().size(),
                configuredQueueCapacity,
                submittedCount.get(),
                completedCount.get(),
                cancelledCount.get(),
                rejectedCount.get(),
                failedCount.get(),
                lastElapsedMs,
                lastDepth,
                lastNodes
        );
    }
}
