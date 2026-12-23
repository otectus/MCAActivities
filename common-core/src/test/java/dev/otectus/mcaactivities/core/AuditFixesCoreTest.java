package dev.otectus.mcaactivities.core;

import dev.otectus.mcaactivities.core.datapack.DialogueSelector;
import dev.otectus.mcaactivities.core.game.MatchHistoryBuffer;
import dev.otectus.mcaactivities.core.game.NpcGameProfile;
import dev.otectus.mcaactivities.core.game.TabletopGameId;
import dev.otectus.mcaactivities.core.game.chess.ChessMatchState;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessDifficulty;
import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;
import dev.otectus.mcaactivities.core.lifecycle.ActivityInstanceState;
import dev.otectus.mcaactivities.core.lifecycle.ActivityParticipantRecord;
import dev.otectus.mcaactivities.core.lifecycle.AgeEligibility;
import dev.otectus.mcaactivities.core.lifecycle.GroupParticipationRules;
import dev.otectus.mcaactivities.core.lifecycle.NpcPreferenceProfile;
import dev.otectus.mcaactivities.core.lifecycle.ParticipantMode;
import dev.otectus.mcaactivities.core.lifecycle.ParticipantRole;
import dev.otectus.mcaactivities.core.lifecycle.ParticipantState;
import dev.otectus.mcaactivities.core.lifecycle.PersistencePolicy;
import dev.otectus.mcaactivities.core.lifecycle.PersonalityNormalizer;
import dev.otectus.mcaactivities.core.lifecycle.PreferenceAxis;
import dev.otectus.mcaactivities.core.lifecycle.RelationshipRequirement;
import dev.otectus.mcaactivities.core.lifecycle.TimeOfDayWindow;
import dev.otectus.mcaactivities.core.lifecycle.WeatherRequirement;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Shared pure-Java regression tests covering MA-002, MA-004, MA-005, MA-016, MA-021, and XM-005
 * across both Forge 1.20.1 and NeoForge 1.21.1.
 */
class AuditFixesCoreTest {

    @Test
    void normalizesAllMca776And785PersonalitiesAndLegacyAliases() {
        List<String> upstreamNamespaced = List.of(
                "mca:athletic", "mca:confident", "mca:crabby", "mca:flirty",
                "mca:friendly", "mca:gloomy", "mca:greedy", "mca:introverted",
                "mca:jolly", "mca:odd", "mca:peppy", "mca:relaxed",
                "mca:sensitive", "mca:stubborn", "mca:upbeat", "mca:weak"
        );
        for (String raw : upstreamNamespaced) {
            String norm = PersonalityNormalizer.normalize(raw);
            assertFalse(norm.contains(":"), "Namespace must be stripped: " + raw);
            assertEquals(raw.substring(4), norm);
        }

        // Legacy aliases from pre-7.7 / datapacks map onto canonical MCA personality ids
        assertEquals("crabby", PersonalityNormalizer.normalize("grumpy"));
        assertEquals("crabby", PersonalityNormalizer.normalize("mca:GRUMPY"));
        assertEquals("introverted", PersonalityNormalizer.normalize("shy"));
        assertEquals("relaxed", PersonalityNormalizer.normalize("lazy"));
        assertEquals("upbeat", PersonalityNormalizer.normalize("witty"));
        assertEquals("", PersonalityNormalizer.normalize(null));
        assertEquals("", PersonalityNormalizer.normalize("  "));

        // Namespaced MCA personalities must match preference & chess playstyles identically to bare ids
        UUID id = UUID.fromString("12345678-1234-1234-1234-1234567890ab");
        NpcPreferenceProfile namespacedProf = NpcPreferenceProfile.createSeeded(
                id, "mca:friendly", "minecraft:librarian", Set.of(), Set.of(), "", Map.of());
        NpcPreferenceProfile bareProf = NpcPreferenceProfile.createSeeded(
                id, "friendly", "minecraft:librarian", Set.of(), Set.of(), "", Map.of());
        assertEquals(bareProf.getBaselineView(), namespacedProf.getBaselineView());
        assertEquals(4, namespacedProf.getPreferredGroupSize(),
                "mca:friendly must match social personality group");

        NpcPreferenceProfile flirtyProf = NpcPreferenceProfile.createSeeded(
                id, "mca:flirty", "", Set.of(), Set.of(), "", Map.of());
        NpcPreferenceProfile neutralProf = NpcPreferenceProfile.createSeeded(
                id, "unknown_neutral", "", Set.of(), Set.of(), "", Map.of());
        assertTrue(flirtyProf.getBaselineView().get(PreferenceAxis.SOCIAL_GATHERINGS)
                        > neutralProf.getBaselineView().get(PreferenceAxis.SOCIAL_GATHERINGS),
                "mca:flirty must receive social preference boost");

        NpcGameProfile.PlayStyle confidentNamespaced = NpcGameProfile.PlayStyle.derive(
                id, TabletopGameId.CHESS, "mca:confident", "", Set.of());
        NpcGameProfile.PlayStyle confidentBare = NpcGameProfile.PlayStyle.derive(
                id, TabletopGameId.CHESS, "confident", "", Set.of());
        NpcGameProfile.PlayStyle introvertedNamespaced = NpcGameProfile.PlayStyle.derive(
                id, TabletopGameId.CHESS, "mca:introverted", "", Set.of());
        NpcGameProfile.PlayStyle shyAlias = NpcGameProfile.PlayStyle.derive(
                id, TabletopGameId.CHESS, "shy", "", Set.of());
        NpcGameProfile.PlayStyle crabbyNamespaced = NpcGameProfile.PlayStyle.derive(
                id, TabletopGameId.CHESS, "mca:crabby", "", Set.of());
        NpcGameProfile.PlayStyle grumpyAlias = NpcGameProfile.PlayStyle.derive(
                id, TabletopGameId.CHESS, "grumpy", "", Set.of());

        assertEquals(confidentBare, confidentNamespaced);
        assertEquals(introvertedNamespaced, shyAlias);
        assertEquals(crabbyNamespaced, grumpyAlias);
        assertTrue(confidentNamespaced.aggression() > introvertedNamespaced.aggression(),
                "mca:confident should play more aggressively than mca:introverted");
        assertTrue(introvertedNamespaced.patience() > confidentNamespaced.patience(),
                "mca:introverted should play more patiently than mca:confident");

        assertEquals(
                NpcGameProfile.seedBaseTier(id, TabletopGameId.CHESS, "confident", "minecraft:librarian", Set.of(), ChessDifficulty.CASUAL),
                NpcGameProfile.seedBaseTier(id, TabletopGameId.CHESS, "mca:confident", "minecraft:librarian", Set.of(), ChessDifficulty.CASUAL));
    }

    @Test
    void professionDefaultsDatapackOverridesApplyToSeededPreferences() {
        UUID id = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
        NpcPreferenceProfile without = NpcPreferenceProfile.createSeeded(
                id, "mca:relaxed", "minecraft:farmer", Set.of(), Set.of(), "", Map.of());
        NpcPreferenceProfile withOverrides = NpcPreferenceProfile.createSeeded(
                id, "mca:relaxed", "minecraft:farmer", Set.of(), Set.of(), "",
                Map.of(PreferenceAxis.CHESS, 0.95, PreferenceAxis.READING, 0.95));
        assertTrue(withOverrides.getBaselineView().get(PreferenceAxis.CHESS)
                > without.getBaselineView().get(PreferenceAxis.CHESS));
        assertTrue(withOverrides.getBaselineView().get(PreferenceAxis.READING)
                > without.getBaselineView().get(PreferenceAxis.READING));
    }

    @Test
    void chessPositionAndMatchStateRejectOutOfBoundsSquaresSafely() {
        ChessPosition pos = ChessPosition.standard();
        assertEquals(ChessPosition.EMPTY, pos.pieceAt(-1));
        assertEquals(ChessPosition.EMPTY, pos.pieceAt(64));
        assertEquals(ChessPosition.EMPTY, pos.pieceAt(Integer.MIN_VALUE));
        assertEquals(ChessPosition.EMPTY, pos.pieceAt(Integer.MAX_VALUE));

        UUID w = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        ChessMatchState state = new ChessMatchState(UUID.randomUUID(), w, "W", false, b, "B", true, pos);
        assertFalse(state.submitMove(w, -1, 36, null, state.getRevision()).accepted());
        assertFalse(state.submitMove(w, 52, 64, null, state.getRevision()).accepted());
        assertFalse(state.submitMove(w, 999, -5, null, state.getRevision()).accepted());
    }

    @Test
    void dialogueSelectorMatchesActivePrefixAndNormalizedPersonalityFilter() {
        DialogueSelector selector = new DialogueSelector();
        selector.register(new DialogueSelector.DialogueCandidate(
                "dialogue.test.fishing.jolly", "fishing", "jolly", "", true, 10));
        selector.register(new DialogueSelector.DialogueCandidate(
                "dialogue.test.fishing.grumpy", "fishing", "grumpy", "", true, 10));

        assertEquals("dialogue.test.fishing.jolly",
                selector.pick("active_fishing", "mca:jolly", "friend", true, new Random(1L)).orElse(""));
        assertEquals("dialogue.test.fishing.jolly",
                selector.pick("fishing", "mca:jolly", "friend", true, new Random(1L)).orElse(""));
        assertEquals("dialogue.test.fishing.grumpy",
                selector.pick("active_fishing", "mca:crabby", "friend", true, new Random(1L)).orElse(""));
        assertTrue(selector.pick("unknown_situation", "mca:sensitive", "friend", true, new Random(1L)).isEmpty());
    }

    @Test
    void matchHistoryRetentionAndGlobalMaxGroupSizeEnforceBounds() {
        MatchHistoryBuffer buf = new MatchHistoryBuffer(10);
        for (int i = 0; i < 10; i++) {
            buf.record(new MatchHistoryBuffer.Summary(UUID.randomUUID(), "mcaactivities:chess",
                    List.of("A", "B"), "A won", 20, i));
        }
        assertEquals(10, buf.snapshot().size());
        buf.setMaxEntries(3);
        assertEquals(3, buf.snapshot().size());
        buf.record(new MatchHistoryBuffer.Summary(UUID.randomUUID(), "mcaactivities:chess",
                List.of("A", "B"), "B won", 15, 99));
        assertEquals(3, buf.snapshot().size());

        ActivityDefinitionSpec spec = new ActivityDefinitionSpec(
                "mcaactivities:campfire_stories", Set.of("mcaactivities:everyday_social"),
                "title", "desc", 2, 6, Set.of(ParticipantMode.PLAYER_AND_NPC),
                AgeEligibility.ANY, RelationshipRequirement.CASUAL,
                List.of("campfire"), List.of(), WeatherRequirement.ANY, Set.of(TimeOfDayWindow.ANY),
                200, 1200, 3600, 1200, true, PersistencePolicy.TERMINATE_CLEANLY, false,
                1.0, List.of("social"), 1.0, 0.5, "", Set.of(), 1, true);
        UUID host = UUID.randomUUID();
        ActivityInstanceState state = new ActivityInstanceState(
                UUID.randomUUID(), spec.id(), host, false, PersistencePolicy.TERMINATE_CLEANLY, 0L);
        state.putParticipant(new ActivityParticipantRecord(host, false, "Host",
                ParticipantRole.HOST, ParticipantState.ACTIVE, 0L));
        state.putParticipant(new ActivityParticipantRecord(UUID.randomUUID(), true, "Npc1",
                ParticipantRole.PARTICIPANT, ParticipantState.ACTIVE, 0L));

        // Spec allows 6, but globalMaxGroupSize=2 must deny a 3rd participant
        assertTrue(GroupParticipationRules.canJoin(spec, state, ParticipantRole.PARTICIPANT, 6));
        assertFalse(GroupParticipationRules.canJoin(spec, state, ParticipantRole.PARTICIPANT, 2));
        // Spectators remain allowed even when participant cap is reached
        assertTrue(GroupParticipationRules.canJoin(spec, state, ParticipantRole.SPECTATOR, 2));
    }
}
