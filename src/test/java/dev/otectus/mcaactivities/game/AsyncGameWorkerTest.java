package dev.otectus.mcaactivities.game;

import dev.otectus.mcaactivities.core.game.NpcGameProfile;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessDifficulty;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessSearchEngine;
import dev.otectus.mcaactivities.core.game.ttc.ConnectFourAi;
import dev.otectus.mcaactivities.core.game.ttc.ConnectFourMatchState;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies bounded worker pool invariants: player-over-autonomous priority, single-job-per-match
 * coalescing, queue saturation rejection (never CallerRunsPolicy), and clean lifecycle shutdown.
 */
class AsyncGameWorkerTest {

    @Test
    void executesChessAndConnectFourOffCallerThread() throws Exception {
        AsyncGameWorker worker = new AsyncGameWorker();
        worker.start(2, 8);
        try {
            Thread caller = Thread.currentThread();
            AtomicReference<String> workerThreadName = new AtomicReference<>();

            UUID chessId = UUID.randomUUID();
            ChessSearchEngine.SearchResult chessRes = worker.submitChess(
                    chessId, ChessPosition.standard(), new long[0],
                    ChessDifficulty.BEGINNER, NpcGameProfile.PlayStyle.NEUTRAL,
                    1500, 300L, 42L, true
            ).whenComplete((r, ex) -> workerThreadName.set(Thread.currentThread().getName()))
             .get(5, TimeUnit.SECONDS);

            assertNotNull(chessRes);
            assertNotNull(chessRes.bestMove());
            assertNotEquals(caller.getName(), workerThreadName.get());
            assertTrue(workerThreadName.get().startsWith("mcaactivities-game-ai-"));

            UUID c4Id = UUID.randomUUID();
            ConnectFourMatchState c4 = new ConnectFourMatchState(c4Id,
                    UUID.randomUUID(), "A", false, UUID.randomUUID(), "B", true);
            ConnectFourAi.SearchResult c4Res = worker.submitConnectFour(
                    c4Id, c4, ChessDifficulty.CASUAL, NpcGameProfile.PlayStyle.NEUTRAL,
                    5000, 200L, 99L, true
            ).get(5, TimeUnit.SECONDS);

            assertNotNull(c4Res);
            assertTrue(c4Res.bestColumn() >= 0 && c4Res.bestColumn() < 7);
            assertTrue(worker.diagnostics().completedCount() >= 2L);
        } finally {
            worker.shutdown();
        }
    }

    @Test
    void coalescesSameMatchAndRejectsOnQueueSaturationWithoutCallerRuns() throws Exception {
        AsyncGameWorker worker = new AsyncGameWorker();
        worker.start(1, 4); // max 1 worker + 4 queued = 5 total before rejection
        try {
            // Submit a heavy job for matchA then immediately supersede it with a fast one for matchA
            UUID matchA = UUID.randomUUID();
            CompletableFuture<ChessSearchEngine.SearchResult> stale = worker.submitChess(
                    matchA, ChessPosition.standard(), new long[0],
                    ChessDifficulty.EXPERT, NpcGameProfile.PlayStyle.NEUTRAL,
                    200_000, 2000L, 1L, false);
            CompletableFuture<ChessSearchEngine.SearchResult> fresh = worker.submitChess(
                    matchA, ChessPosition.standard(), new long[0],
                    ChessDifficulty.BEGINNER, NpcGameProfile.PlayStyle.NEUTRAL,
                    500, 200L, 2L, true);

            // Fresh job finishes cleanly; stale job is cancelled or ignored
            ChessSearchEngine.SearchResult freshRes = fresh.get(5, TimeUnit.SECONDS);
            assertNotNull(freshRes.bestMove());
            assertTrue(worker.diagnostics().cancelledCount() >= 1L, "Superseding same matchId must cancel previous search");
            assertTrue(stale.isCancelled() || stale.isDone());

            // Saturate queue beyond capacity (1 worker + 4 cap = 5) and confirm immediate async failure (no CallerRuns)
            List<CompletableFuture<ChessSearchEngine.SearchResult>> futures = new ArrayList<>();
            long startMs = System.currentTimeMillis();
            for (int i = 0; i < 16; i++) {
                futures.add(worker.submitChess(
                        UUID.randomUUID(), ChessPosition.standard(), new long[0],
                        ChessDifficulty.EXPERT, NpcGameProfile.PlayStyle.NEUTRAL,
                        50_000, 400L, i, false));
            }
            long submitElapsedMs = System.currentTimeMillis() - startMs;
            assertTrue(submitElapsedMs < 250L,
                    "Queue saturation must reject immediately rather than blocking caller thread (took " + submitElapsedMs + "ms)");
            assertTrue(worker.diagnostics().rejectedCount() > 0L, "Expected rejectedCount > 0 on queue saturation");

            boolean sawSaturationRejection = futures.stream().anyMatch(CompletableFuture::isCompletedExceptionally);
            assertTrue(sawSaturationRejection, "Saturated submissions must complete exceptionally");
        } finally {
            worker.shutdown();
        }
    }

    @Test
    void prioritizesPlayerMatchAheadOfQueuedAutonomousMatchesAndDrainsOnShutdown() throws Exception {
        AsyncGameWorker worker = new AsyncGameWorker();
        worker.start(1, 16);
        try {
            long tokenBefore = worker.currentLifecycleToken();
            List<String> completionOrder = Collections.synchronizedList(new ArrayList<>());
            CountDownLatch allDone = new CountDownLatch(4);

            // Occupy the single worker with an initial autonomous task
            worker.submitChess(UUID.randomUUID(), ChessPosition.standard(), new long[0],
                    ChessDifficulty.CASUAL, NpcGameProfile.PlayStyle.NEUTRAL, 25_000, 250L, 10L, false)
                    .whenComplete((r, ex) -> {
                        completionOrder.add("blocker");
                        allDone.countDown();
                    });

            // Enqueue two autonomous tasks behind it, then one player task
            worker.submitChess(UUID.randomUUID(), ChessPosition.standard(), new long[0],
                    ChessDifficulty.BEGINNER, NpcGameProfile.PlayStyle.NEUTRAL, 1000, 150L, 11L, false)
                    .whenComplete((r, ex) -> {
                        completionOrder.add("auto1");
                        allDone.countDown();
                    });
            worker.submitChess(UUID.randomUUID(), ChessPosition.standard(), new long[0],
                    ChessDifficulty.BEGINNER, NpcGameProfile.PlayStyle.NEUTRAL, 1000, 150L, 12L, false)
                    .whenComplete((r, ex) -> {
                        completionOrder.add("auto2");
                        allDone.countDown();
                    });
            worker.submitChess(UUID.randomUUID(), ChessPosition.standard(), new long[0],
                    ChessDifficulty.BEGINNER, NpcGameProfile.PlayStyle.NEUTRAL, 1000, 150L, 13L, true)
                    .whenComplete((r, ex) -> {
                        completionOrder.add("player");
                        allDone.countDown();
                    });

            assertTrue(allDone.await(10, TimeUnit.SECONDS), "All 4 jobs should complete");
            int playerIdx = completionOrder.indexOf("player");
            int auto2Idx = completionOrder.indexOf("auto2");
            assertTrue(playerIdx >= 0 && auto2Idx >= 0, "Expected both player and auto2 in order: " + completionOrder);
            assertTrue(playerIdx < auto2Idx,
                    "Player match should run ahead of queued autonomous match: " + completionOrder);

            // Shutdown advances lifecycle token and cancels in-flight work cleanly
            CompletableFuture<ChessSearchEngine.SearchResult> inFlight = worker.submitChess(
                    UUID.randomUUID(), ChessPosition.standard(), new long[0],
                    ChessDifficulty.EXPERT, NpcGameProfile.PlayStyle.NEUTRAL, 200_000, 2000L, 20L, false);
            worker.shutdown();
            assertTrue(worker.currentLifecycleToken() > tokenBefore, "Shutdown must advance lifecycle token");
            try {
                inFlight.get(2, TimeUnit.SECONDS);
            } catch (Exception expected) {
                // cancellation/interruption is valid on shutdown
            }
            assertEquals(0, worker.diagnostics().activeCount());
        } finally {
            worker.shutdown();
        }
    }
}
