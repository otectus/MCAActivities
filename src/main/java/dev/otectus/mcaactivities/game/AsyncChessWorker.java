package dev.otectus.mcaactivities.game;

import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessDifficulty;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessSearchEngine;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Compatibility facade delegating chess AI searches to {@link AsyncGameWorker}.
 */
public final class AsyncChessWorker {
    private final AsyncGameWorker delegate;

    public AsyncChessWorker() {
        this(new AsyncGameWorker());
    }

    public AsyncChessWorker(AsyncGameWorker delegate) {
        this.delegate = delegate;
    }

    public void start() {
        delegate.start();
    }

    public void shutdown() {
        delegate.shutdown();
    }

    public void cancelMatchSearch(UUID matchId) {
        delegate.cancelMatchSearch(matchId);
    }

    public CompletableFuture<ChessSearchEngine.SearchResult> submit(
            UUID matchId, ChessPosition immutableSnapshot, ChessDifficulty difficulty,
            int nodeBudget, long timeBudgetMs) {
        return delegate.submitChess(matchId, immutableSnapshot, new long[0], difficulty, null,
                nodeBudget, timeBudgetMs, matchId.getMostSignificantBits() ^ System.nanoTime(), true);
    }
}
