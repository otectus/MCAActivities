package dev.otectus.mcaactivities.security;

import dev.otectus.mcaactivities.core.game.GameActionResult;
import dev.otectus.mcaactivities.core.game.chess.ChessMatchState;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.dice.TavernDiceMatchState;
import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;
import dev.otectus.mcaactivities.core.lifecycle.ActivityOutcome;
import dev.otectus.mcaactivities.core.lifecycle.AgeEligibility;
import dev.otectus.mcaactivities.core.lifecycle.NpcPreferenceProfile;
import dev.otectus.mcaactivities.core.lifecycle.ParticipantMode;
import dev.otectus.mcaactivities.core.lifecycle.PersistencePolicy;
import dev.otectus.mcaactivities.core.lifecycle.RelationshipRequirement;
import dev.otectus.mcaactivities.core.lifecycle.SocialConsequenceCalculator;
import dev.otectus.mcaactivities.core.lifecycle.TimeOfDayWindow;
import dev.otectus.mcaactivities.core.lifecycle.WeatherRequirement;
import dev.otectus.mcaactivities.core.scheduling.PerPlayerRateLimiter;
import dev.otectus.mcaactivities.persistence.ActivitiesSavedData;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Security, anti-exploit, and server-authority regression tests.
 */
class SecurityValidationTest {
    @Test
    void rejectsRateLimitedSpam() {
        PerPlayerRateLimiter limiter = new PerPlayerRateLimiter(4, 20L);
        UUID player = UUID.randomUUID();
        assertTrue(limiter.tryConsume(player, 100L));
        assertTrue(limiter.tryConsume(player, 100L));
        assertTrue(limiter.tryConsume(player, 100L));
        assertTrue(limiter.tryConsume(player, 100L));
        assertFalse(limiter.tryConsume(player, 100L));
        assertTrue(limiter.tryConsume(player, 121L));
    }

    @Test
    void rejectsSpectatorAndStaleRevisionMutations() {
        UUID w = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID spec = UUID.randomUUID();
        ChessMatchState chess = new ChessMatchState(UUID.randomUUID(), w, "White", false, b, "Black", false, ChessPosition.standard());
        chess.addSpectator(spec);

        GameActionResult specMove = chess.submitMove(spec, 52, 36, null, chess.getRevision());
        assertFalse(specMove.accepted());

        GameActionResult outOfTurn = chess.submitMove(b, 12, 28, null, chess.getRevision());
        assertFalse(outOfTurn.accepted());

        GameActionResult stale = chess.submitMove(w, 52, 36, null, 999L);
        assertFalse(stale.accepted());

        TavernDiceMatchState dice = new TavernDiceMatchState(UUID.randomUUID(), List.of(
                new TavernDiceMatchState.Seat(w, "White", false, 0.5),
                new TavernDiceMatchState.Seat(b, "Black", false, 0.5)), new Random(1L));
        dice.addSpectator(spec);
        assertFalse(dice.rollInitial(spec, dice.getRevision()).accepted());
        assertFalse(dice.rollInitial(b, dice.getRevision()).accepted());
    }

    @Test
    void preventsRelationshipSpamAndDuplicateConsequences() {
        ActivitiesSavedData data = new ActivitiesSavedData();
        UUID id = UUID.randomUUID();
        assertTrue(data.markConsequenceApplied(id));
        assertFalse(data.markConsequenceApplied(id));

        ActivityDefinitionSpec spec = new ActivityDefinitionSpec(
                "mcaactivities:fishing_together", Set.of("mcaactivities:outdoor_recreation"),
                "title", "desc", 2, 4, Set.of(ParticipantMode.PLAYER_AND_NPC),
                AgeEligibility.ADULTS_AND_TEENS, RelationshipRequirement.CASUAL,
                List.of("riverbank"), List.of(), WeatherRequirement.ANY, Set.of(TimeOfDayWindow.ANY),
                200, 1200, 3600, 1200, true, PersistencePolicy.TERMINATE_CLEANLY, false,
                1.0, List.of("fishing"), 1.0, 0.65, "", Set.of(), 1, true);
        NpcPreferenceProfile prof = new NpcPreferenceProfile(UUID.randomUUID());

        var zeroDaySpam = SocialConsequenceCalculator.compute(
                new SocialConsequenceCalculator.OutcomeInput(spec, ActivityOutcome.WITHDRAWN, 20, 0, 0, prof, true, false, false));
        assertEquals(0, zeroDaySpam.mcaHeartDelta());

        var capped = SocialConsequenceCalculator.compute(
                new SocialConsequenceCalculator.OutcomeInput(spec, ActivityOutcome.COMPLETED, 1200, 3, 20, prof, true, false, false));
        assertEquals(0, capped.mcaHeartDelta());
        assertFalse(capped.qualifiesForMemory());
    }
}
