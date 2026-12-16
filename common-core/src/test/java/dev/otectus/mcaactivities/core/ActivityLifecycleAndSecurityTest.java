package dev.otectus.mcaactivities.core;

import dev.otectus.mcaactivities.core.datapack.DialogueSelector;
import dev.otectus.mcaactivities.core.datapack.SchemaValidator;
import dev.otectus.mcaactivities.core.game.TabletopGameId;
import dev.otectus.mcaactivities.core.lifecycle.*;
import dev.otectus.mcaactivities.core.scheduling.BoundedWorkQueue;
import dev.otectus.mcaactivities.core.scheduling.OffscreenAbstractSimulator;
import dev.otectus.mcaactivities.core.scheduling.PerPlayerRateLimiter;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ActivityLifecycleAndSecurityTest {

    private static ActivityDefinitionSpec chessSpec() {
        return new ActivityDefinitionSpec(
                "mcaactivities:chess",
                Set.of(ActivityCategoryId.TABLETOP_GAMES, ActivityCategoryId.INDOOR_RECREATION),
                "activity.mcaactivities.chess",
                "activity.mcaactivities.chess.desc",
                2, 2,
                Set.of(ParticipantMode.PLAYER_AND_NPC, ParticipantMode.MULTI_PLAYER, ParticipantMode.NPC_AUTONOMOUS),
                AgeEligibility.ADULTS_AND_TEENS,
                RelationshipRequirement.CASUAL,
                List.of("chessboard", "tavern", "home"),
                List.of(),
                WeatherRequirement.SHELTERED_OR_CLEAR,
                Set.of(TimeOfDayWindow.ANY),
                200, 2400, 12000, 600, true,
                PersistencePolicy.RESUME, true,
                0.6, List.of(PreferenceAxis.CHESS, PreferenceAxis.COMPETITIVE_GAMES),
                0.8, 0.65, TabletopGameId.CHESS, Set.of(), 1, true
        );
    }

    @Test
    void lifecycleTransitionsIdempotenceAndRecoveryPolicies() {
        ActivityDefinitionSpec spec = chessSpec();
        UUID org = UUID.randomUUID();
        UUID npc = UUID.randomUUID();
        ActivityInstanceState state = new ActivityInstanceState(
                UUID.randomUUID(), spec.id(), org, false, spec.persistencePolicy(), 100L);
        state.putParticipant(new ActivityParticipantRecord(org, false, "Player", ParticipantRole.ORGANIZER, ParticipantState.ACCEPTED, 100L));
        state.putParticipant(new ActivityParticipantRecord(npc, true, "Villager", ParticipantRole.PARTICIPANT, ParticipantState.ACCEPTED, 100L));

        ActivityLifecycleMachine.transition(state, ActivityLifecycleState.INVITED, 100L);
        ActivityLifecycleMachine.transition(state, ActivityLifecycleState.ACCEPTED, 105L);
        ActivityLifecycleMachine.transition(state, ActivityLifecycleState.LOCATION_SELECTED, 110L);
        ActivityLifecycleMachine.transition(state, ActivityLifecycleState.PREPARING, 115L);
        ActivityLifecycleMachine.transition(state, ActivityLifecycleState.TRAVELING, 120L);
        ActivityLifecycleMachine.transition(state, ActivityLifecycleState.INITIATING, 200L);
        ActivityLifecycleMachine.transition(state, ActivityLifecycleState.ACTIVE, 210L);
        assertEquals(ActivityLifecycleState.ACTIVE, state.getLifecycleState());

        // Recovery on valid chess match -> RESUME
        assertEquals(ActivityLifecycleMachine.RecoveryDecision.RESUME,
                ActivityLifecycleMachine.evaluateRecovery(state, true, true, true));

        // Finish & idempotent consequence marking
        assertTrue(ActivityLifecycleMachine.finish(state, ActivityOutcome.COMPLETED, "", 1000L));
        assertTrue(ActivityLifecycleMachine.markConsequencesAppliedIdempotent(state, 1000L));
        assertFalse(ActivityLifecycleMachine.markConsequencesAppliedIdempotent(state, 1001L));
        ActivityLifecycleMachine.close(state, 1002L);
        assertEquals(ActivityLifecycleState.CLOSED, state.getLifecycleState());

        // Casual walk with TERMINATE_CLEANLY should never trap NPCs across server restarts
        ActivityInstanceState walk = new ActivityInstanceState(
                UUID.randomUUID(), "mcaactivities:take_walk", org, false, PersistencePolicy.TERMINATE_CLEANLY, 100L);
        walk.setLifecycleState(ActivityLifecycleState.ACTIVE);
        assertEquals(ActivityLifecycleMachine.RecoveryDecision.TERMINATE_CLEANLY,
                ActivityLifecycleMachine.evaluateRecovery(walk, true, true, true));
    }

    @Test
    void antiSpamDiminishingReturnsAndPreferenceBounds() {
        ActivityDefinitionSpec spec = chessSpec();
        UUID npcId = UUID.randomUUID();
        NpcPreferenceProfile profile = NpcPreferenceProfile.createSeeded(
                npcId, "introverted", "librarian", Set.of(), Set.of("games"), "");

        // Too short duration yields ZERO relationship farming gain
        SocialConsequenceCalculator.SocialDelta spam = SocialConsequenceCalculator.compute(
                new SocialConsequenceCalculator.OutcomeInput(spec, ActivityOutcome.WITHDRAWN, 10, 0, 20, profile, true, false, false));
        assertEquals(0, spam.mcaHeartDelta());
        assertEquals(0, spam.conversationsFamiliarityDelta());

        // Meaningful completion #1 vs #4 (capped!)
        SocialConsequenceCalculator.SocialDelta first = SocialConsequenceCalculator.compute(
                new SocialConsequenceCalculator.OutcomeInput(spec, ActivityOutcome.COMPLETED, 2400, 0, 20, profile, true, false, true));
        SocialConsequenceCalculator.SocialDelta fourth = SocialConsequenceCalculator.compute(
                new SocialConsequenceCalculator.OutcomeInput(spec, ActivityOutcome.COMPLETED, 2400, 3, 20, profile, true, false, true));
        assertTrue(first.mcaHeartDelta() > 0);
        assertTrue(first.qualifiesForMemory());
        assertEquals(0, fourth.mcaHeartDelta());
        assertFalse(fourth.qualifiesForMemory());

        // Preference drift stays strictly bounded even after 100 positive experiences
        for (int i = 0; i < 100; i++) {
            profile.recordPositiveExperience(spec.id(), spec.preferenceAxes(), 1.0);
        }
        assertTrue(profile.weight(PreferenceAxis.CHESS) <= NpcPreferenceProfile.MAX_WEIGHT);
        assertTrue(Math.abs(profile.getDriftView().getOrDefault(PreferenceAxis.CHESS, 0.0)) <= NpcPreferenceProfile.MAX_DRIFT + 1e-9);
    }

    @Test
    void invitationEvaluationAndSchemaAndLimiters() {
        ActivityDefinitionSpec chess = chessSpec();
        NpcPreferenceProfile profile = NpcPreferenceProfile.createSeeded(UUID.randomUUID(), "extroverted", "farmer", Set.of(), Set.of(), "");

        InvitationEvaluator.EvaluationContext working = new InvitationEvaluator.EvaluationContext(
                "adult", 30, false, false, false, true, false, false, false, false,
                true, true, true, false, 3000L, profile);
        InvitationEvaluator.EvaluationResult res = InvitationEvaluator.evaluate(chess, working, List.of(chess));
        assertEquals(InvitationEvaluator.Decision.SUGGEST_LATER_TIME, res.decision());
        assertEquals("reason.mcaactivities.busy_working", res.reasonKey());

        assertTrue(SchemaValidator.validateDefinition(chess, Set.copyOf(ActivityCategoryId.BUILTIN_CATEGORIES), Set.of(TabletopGameId.CHESS)).isValid());

        PerPlayerRateLimiter limiter = new PerPlayerRateLimiter(2.0, 0.1);
        UUID p = UUID.randomUUID();
        assertTrue(limiter.tryConsume(p, 10L));
        assertTrue(limiter.tryConsume(p, 10L));
        assertFalse(limiter.tryConsume(p, 10L));
        assertTrue(limiter.tryConsume(p, 25L));

        BoundedWorkQueue<String> queue = new BoundedWorkQueue<>(2);
        assertTrue(queue.offer("a"));
        assertTrue(queue.offer("b"));
        assertFalse(queue.offer("c"));
        assertEquals(1L, queue.getDroppedCount());

        // Offscreen abstract simulator strictly marks abstract and never pretends to craft items
        NpcPreferenceProfile profB = NpcPreferenceProfile.createSeeded(UUID.randomUUID(), "friendly", "librarian", Set.of(), Set.of(), "");
        OffscreenAbstractSimulator.AbstractSocialOutcome out = OffscreenAbstractSimulator.simulatePair(
                profile.getNpcId(), profB.getNpcId(), profile, profB, List.of(chess), 5L, new Random(7L));
        assertNotNull(out);
        assertTrue(out.strictlyAbstract());

        DialogueSelector sel = new DialogueSelector();
        sel.register(new DialogueSelector.DialogueCandidate("dialogue.quiet", "active", "introverted", "friend", true, 5));
        assertEquals("dialogue.quiet", sel.pick("active", "introverted", "friend", true, new Random(1L)).orElseThrow());
    }
}
