package dev.otectus.mcaactivities.core;

import dev.otectus.mcaactivities.core.game.GameActionResult;
import dev.otectus.mcaactivities.core.game.GameEndReason;
import dev.otectus.mcaactivities.core.game.GameStatus;
import dev.otectus.mcaactivities.core.game.dice.TavernDiceAi;
import dev.otectus.mcaactivities.core.game.dice.TavernDiceMatchState;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TavernDiceTest {

    @Test
    void fullThreeRoundMatchWithRerollsAndSecurityGuards() {
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        UUID p3 = UUID.randomUUID();
        UUID spectator = UUID.randomUUID();
        TavernDiceMatchState match = new TavernDiceMatchState(UUID.randomUUID(), List.of(
                new TavernDiceMatchState.Seat(p1, "Player", false, 0.5),
                new TavernDiceMatchState.Seat(p2, "Villager A", true, 0.3),
                new TavernDiceMatchState.Seat(p3, "Villager B", true, 0.8)
        ), new Random(12345L));
        match.addSpectator(spectator);

        // Spectator cannot roll
        assertFalse(match.rollInitial(spectator, match.getRevision()).accepted());
        // Cannot keep before rolling
        assertFalse(match.keepRoll(p1, match.getRevision()).accepted());

        while (!match.getStatus().isTerminal()) {
            UUID active = match.getCurrentSeat().getParticipantId();
            GameActionResult rolled = match.rollInitial(active, match.getRevision());
            assertTrue(rolled.accepted());
            // Cannot roll twice without settling
            assertFalse(match.rollInitial(active, match.getRevision()).accepted());
            // Invalid die index rejected
            assertFalse(match.rerollDie(active, 5, match.getRevision()).accepted());

            TavernDiceAi.Decision d = TavernDiceAi.chooseAction(match);
            GameActionResult settled = switch (d) {
                case KEEP -> match.keepRoll(active, match.getRevision());
                case REROLL_DIE_A -> match.rerollDie(active, 0, match.getRevision());
                case REROLL_DIE_B -> match.rerollDie(active, 1, match.getRevision());
            };
            assertTrue(settled.accepted());
        }

        assertEquals(GameStatus.COMPLETED, match.getStatus());
        assertTrue(match.getEndReason() == GameEndReason.HIGH_SCORE || match.getEndReason() == GameEndReason.DRAW_AGREEMENT);
        for (TavernDiceMatchState.Seat seat : match.getSeats()) {
            assertTrue(seat.getRoundScores().size() >= TavernDiceMatchState.STANDARD_ROUNDS);
            assertEquals(seat.getRoundScores().stream().mapToInt(Integer::intValue).sum(), seat.getCumulativeScore());
        }
    }

    @Test
    void tieBreakerResolvesTiedLeaders() {
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        // Constant 0-offset RNG rolls 1+1=2 for every die -> forces tie after round 3 -> tiebreaker up to cap
        Random rigged = new Random(0L) {
            @Override
            public int nextInt(int bound) {
                return 0;
            }
        };
        TavernDiceMatchState match = new TavernDiceMatchState(UUID.randomUUID(), List.of(
                new TavernDiceMatchState.Seat(p1, "A", false, 0.5),
                new TavernDiceMatchState.Seat(p2, "B", true, 0.5)
        ), rigged);

        for (int round = 1; round <= 3; round++) {
            assertTrue(match.rollInitial(p1, match.getRevision()).accepted());
            assertTrue(match.keepRoll(p1, match.getRevision()).accepted());
            assertTrue(match.rollInitial(p2, match.getRevision()).accepted());
            assertTrue(match.keepRoll(p2, match.getRevision()).accepted());
        }
        assertTrue(match.isTieBreakerActive());
        assertEquals(GameStatus.ACTIVE, match.getStatus());
        assertEquals(4, match.getCurrentRound());
    }
}
