package dev.otectus.mcaactivities.core;

import dev.otectus.mcaactivities.core.game.chess.ChessMatchState;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessDifficulty;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessSearchEngine;
import dev.otectus.mcaactivities.core.game.dice.TavernDiceAi;
import dev.otectus.mcaactivities.core.game.dice.TavernDiceMatchState;
import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;
import dev.otectus.mcaactivities.core.lifecycle.ActivityCategoryId;
import dev.otectus.mcaactivities.core.lifecycle.AgeEligibility;
import dev.otectus.mcaactivities.core.lifecycle.NpcPreferenceProfile;
import dev.otectus.mcaactivities.core.lifecycle.ParticipantMode;
import dev.otectus.mcaactivities.core.lifecycle.PersistencePolicy;
import dev.otectus.mcaactivities.core.lifecycle.PreferenceAxis;
import dev.otectus.mcaactivities.core.lifecycle.RelationshipRequirement;
import dev.otectus.mcaactivities.core.lifecycle.TimeOfDayWindow;
import dev.otectus.mcaactivities.core.lifecycle.WeatherRequirement;
import dev.otectus.mcaactivities.core.scheduling.BoundedWorkQueue;
import dev.otectus.mcaactivities.core.scheduling.OffscreenAbstractSimulator;
import dev.otectus.mcaactivities.core.scheduling.PerformanceMetricsCollector;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reproducible performance benchmark across 10 settlements (500 NPCs), 20 Chess AI searches, and 20 Dice games.
 */
class PerformanceBenchmarkTest {

    @Test
    void multiSettlementAndTabletopWorkloadStaysWithinTickBudgets() {
        PerformanceMetricsCollector metrics = new PerformanceMetricsCollector();
        Random rng = new Random(20261213L);

        ActivityDefinitionSpec gatheringSpec = new ActivityDefinitionSpec(
                "mcaactivities:campfire_gathering",
                Set.of(ActivityCategoryId.GROUP_GATHERINGS),
                "a", "b", 2, 6,
                Set.of(ParticipantMode.NPC_AUTONOMOUS),
                AgeEligibility.ADULTS_AND_TEENS,
                RelationshipRequirement.CASUAL,
                List.of("campfire"), List.of(),
                WeatherRequirement.NOT_THUNDERING,
                Set.of(TimeOfDayWindow.EVENING),
                200, 1800, 6000, 400, true,
                PersistencePolicy.TERMINATE_CLEANLY, false,
                0.7, List.of(PreferenceAxis.SOCIAL_GATHERINGS, PreferenceAxis.STORYTELLING),
                0.6, 0.5, "", Set.of(), 1, true
        );

        // 10 settlements x 50 NPCs = 500 NPC preference profiles
        List<NpcPreferenceProfile> profiles = new ArrayList<>(500);
        for (int i = 0; i < 500; i++) {
            profiles.add(NpcPreferenceProfile.createSeeded(
                    UUID.nameUUIDFromBytes(("npc-" + i).getBytes()),
                    i % 2 == 0 ? "extroverted" : "introverted",
                    i % 3 == 0 ? "farmer" : "librarian",
                    Set.of(), Set.of(), ""));
        }

        // Simulate 200 scheduler ticks draining a bounded work queue across settlements
        BoundedWorkQueue<Runnable> queue = new BoundedWorkQueue<>(256);
        long simStart = System.nanoTime();
        for (int tick = 0; tick < 200; tick++) {
            long t0 = System.nanoTime();
            int settlement = tick % 10;
            int idxA = settlement * 50 + (tick % 25);
            int idxB = settlement * 50 + 25 + (tick % 25);
            final int aIdx = idxA;
            final int bIdx = idxB;
            final long day = tick / 20L;
            queue.offer(() -> OffscreenAbstractSimulator.simulatePair(
                    profiles.get(aIdx).getNpcId(), profiles.get(bIdx).getNpcId(),
                    profiles.get(aIdx), profiles.get(bIdx), List.of(gatheringSpec), day, rng));
            long s0 = System.nanoTime();
            queue.drainUpTo(4, Runnable::run);
            metrics.recordSchedulerRun(System.nanoTime() - s0);
            metrics.recordServerTick(System.nanoTime() - t0);
        }
        long simElapsedMs = (System.nanoTime() - simStart) / 1_000_000L;

        // Benchmark 20 Casual/Skilled Chess AI searches (off-server-thread workload)
        ChessPosition midgame = ChessPosition.fromFen(
                "r1bq1rk1/ppp2ppp/2np1n2/2b1p3/2B1P3/2NP1N2/PPP2PPP/R1BQ1RK1 w - - 4 7");
        ChessSearchEngine engine = new ChessSearchEngine();
        for (int i = 0; i < 20; i++) {
            ChessSearchEngine.SearchResult res = engine.search(
                    midgame, i % 2 == 0 ? ChessDifficulty.CASUAL : ChessDifficulty.SKILLED,
                    0, 400, rng, new AtomicBoolean(false));
            metrics.recordChessSearch(res.elapsedMillis());
        }

        // Benchmark 20 full 3-round Tavern Dice matches
        long diceStart = System.nanoTime();
        for (int i = 0; i < 20; i++) {
            UUID a = UUID.randomUUID();
            UUID b = UUID.randomUUID();
            TavernDiceMatchState dice = new TavernDiceMatchState(UUID.randomUUID(), List.of(
                    new TavernDiceMatchState.Seat(a, "A", true, 0.4),
                    new TavernDiceMatchState.Seat(b, "B", true, 0.7)
            ), rng);
            while (!dice.getStatus().isTerminal()) {
                UUID actor = dice.getCurrentSeat().getParticipantId();
                dice.rollInitial(actor, dice.getRevision());
                switch (TavernDiceAi.chooseAction(dice)) {
                    case KEEP -> dice.keepRoll(actor, dice.getRevision());
                    case REROLL_DIE_A -> dice.rerollDie(actor, 0, dice.getRevision());
                    case REROLL_DIE_B -> dice.rerollDie(actor, 1, dice.getRevision());
                }
            }
        }
        long diceElapsedMs = (System.nanoTime() - diceStart) / 1_000_000L;

        System.out.printf("BENCHMARK_SUMMARY totalSimMs=%d avgTickUs=%.2f maxTickUs=%.2f avgSchedUs=%.2f avgChessMs=%.2f maxChessMs=%d dice20MatchesMs=%d%n",
                simElapsedMs,
                metrics.averageTickMicros(),
                metrics.maxTickMicros(),
                metrics.averageSchedulerMicros(),
                metrics.averageChessSearchMillis(),
                metrics.getMaxChessSearchMillis(),
                diceElapsedMs);

        // Generous upper-bound sanity assertions even on busy CI
        assertTrue(metrics.averageTickMicros() < 5_000.0, "Average tick overhead should stay well under 5ms");
        assertTrue(metrics.averageChessSearchMillis() < 500.0, "Bounded chess search should average < 500ms");
        assertTrue(diceElapsedMs < 2_000L, "20 full dice games should take < 2s");
    }
}
