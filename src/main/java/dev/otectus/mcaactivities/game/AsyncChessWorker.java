package dev.otectus.mcaactivities.game;

import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessDifficulty;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessSearchEngine;

import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Bounded off-thread chess AI worker pool.
 * Operates exclusively on immutable ChessPosition snapshots and cancels stale work safely.
 */
public final class AsyncChessWorker {
    private ExecutorService executor;
    private final Map<UUID, AtomicBoolean> activeTokens = new ConcurrentHashMap<>();

    public synchronized void start() {
        if (executor == null || executor.isShutdown()) {
            executor = Executors.newFixedThreadPool(2, r -> {
                Thread t = new Thread(r, "mcaactivities-chess-ai");
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY + 1);
                return t;
            });
        }
    }

    public synchronized void shutdown() {
        for (AtomicBoolean flag : activeTokens.values()) {
            flag.set(true);
        }
        activeTokens.clear();
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    public void cancelMatchSearch(UUID matchId) {
        AtomicBoolean prev = activeTokens.remove(matchId);
        if (prev != null) prev.set(true);
    }

    public CompletableFuture<ChessSearchEngine.SearchResult> submit(
            UUID matchId, ChessPosition immutableSnapshot, ChessDifficulty difficulty,
            int nodeBudget, long timeBudgetMs) {
        start();
        cancelMatchSearch(matchId);
        AtomicBoolean cancel = new AtomicBoolean(false);
        activeTokens.put(matchId, cancel);

        return CompletableFuture.supplyAsync(() -> {
            try {
                ChessSearchEngine engine = new ChessSearchEngine();
                return engine.search(immutableSnapshot, difficulty, nodeBudget, timeBudgetMs, new Random(), cancel);
            } finally {
                activeTokens.remove(matchId, cancel);
            }
        }, executor);
    }
}
