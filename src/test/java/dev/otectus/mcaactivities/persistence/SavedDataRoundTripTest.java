package dev.otectus.mcaactivities.persistence;

import dev.otectus.mcaactivities.core.game.GameStatus;
import dev.otectus.mcaactivities.core.game.chess.ChessMatchState;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.dice.TavernDiceMatchState;
import dev.otectus.mcaactivities.core.game.ttc.ConnectFourMatchState;
import dev.otectus.mcaactivities.core.game.ttc.TicTacToeMatchState;
import dev.otectus.mcaactivities.core.lifecycle.ActivityInstanceState;
import dev.otectus.mcaactivities.core.lifecycle.ActivityLifecycleMachine;
import dev.otectus.mcaactivities.core.lifecycle.ActivityLifecycleState;
import dev.otectus.mcaactivities.core.lifecycle.ActivityParticipantRecord;
import dev.otectus.mcaactivities.core.lifecycle.InvitationRecord;
import dev.otectus.mcaactivities.core.lifecycle.InvitationState;
import dev.otectus.mcaactivities.core.lifecycle.LocationAnchorSnapshot;
import dev.otectus.mcaactivities.core.lifecycle.NpcPreferenceProfile;
import dev.otectus.mcaactivities.core.lifecycle.ParticipantRole;
import dev.otectus.mcaactivities.core.lifecycle.ParticipantState;
import dev.otectus.mcaactivities.core.lifecycle.PersistencePolicy;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies full CompoundTag round-trip fidelity for preferences, invitations, activities,
 * tabletop matches, markers, and consequence deduplication.
 */
class SavedDataRoundTripTest {
    @Test
    void worldDataRoundTripsCleanly() {
        ActivitiesSavedData src = new ActivitiesSavedData();

        UUID npcId = UUID.randomUUID();
        UUID playerId = UUID.randomUUID();
        NpcPreferenceProfile pref = new NpcPreferenceProfile(npcId);
        pref.putBaseline("chess", 0.85);
        pref.putDrift("chess", 0.12);
        pref.markInterestDiscovered(playerId, "chess");
        pref.putActivityCount("mcaactivities:chess", 2);
        src.preferences().put(npcId, pref);

        UUID invId = UUID.randomUUID();
        InvitationRecord inv = new InvitationRecord(invId, "mcaactivities:fishing_together",
                playerId, false, "Alex", 100L, 500L, 12500L, false);
        inv.getInvitedIds().add(npcId);
        inv.setState(InvitationState.ACCEPTED);
        inv.setProposedLocation(new LocationAnchorSnapshot("minecraft:overworld", 10, 64, 20,
                "riverbank", "vanilla", List.of(), "Riverbank", ""));
        src.invitations().put(invId, inv);

        UUID actId = UUID.randomUUID();
        ActivityInstanceState act = new ActivityInstanceState(actId, "mcaactivities:chess",
                playerId, false, PersistencePolicy.RESUME, 200L);
        act.setLifecycleState(ActivityLifecycleState.ACTIVE);
        act.setLocation(inv.getProposedLocation());
        act.putParticipant(new ActivityParticipantRecord(playerId, false, "Alex",
                ParticipantRole.HOST, ParticipantState.ACTIVE, 200L));
        act.putParticipant(new ActivityParticipantRecord(npcId, true, "Villager",
                ParticipantRole.PARTICIPANT, ParticipantState.ACTIVE, 200L));
        src.activities().put(actId, act);

        UUID chessId = UUID.randomUUID();
        ChessMatchState chess = new ChessMatchState(chessId, playerId, "Alex", false,
                npcId, "Villager", true, ChessPosition.standard());
        assertTrue(chess.submitMove(playerId, 52, 36, null, chess.getRevision()).accepted()); // e2-e4
        src.chessMatches().put(chessId, chess);

        UUID diceId = UUID.randomUUID();
        TavernDiceMatchState dice = new TavernDiceMatchState(diceId, List.of(
                new TavernDiceMatchState.Seat(playerId, "Alex", false, 0.5),
                new TavernDiceMatchState.Seat(npcId, "Villager", true, 0.5)), new Random(7L));
        assertTrue(dice.rollInitial(playerId, dice.getRevision()).accepted());
        src.diceMatches().put(diceId, dice);

        UUID c4Id = UUID.randomUUID();
        ConnectFourMatchState c4 = new ConnectFourMatchState(c4Id, playerId, "Alex", false, npcId, "Villager", true);
        assertTrue(c4.dropPiece(playerId, 3, c4.getRevision()).accepted());
        src.connectFourMatches().put(c4Id, c4);

        UUID tttId = UUID.randomUUID();
        TicTacToeMatchState ttt = new TicTacToeMatchState(tttId, playerId, "Alex", false, npcId, "Villager", true);
        assertTrue(ttt.playCell(playerId, 4, ttt.getRevision()).accepted());
        src.ticTacToeMatches().put(tttId, ttt);

        String mKey = ActivitiesSavedData.markerKey("minecraft:overworld", 5, 64, 5);
        src.markers().put(mKey,
                new ActivitiesSavedData.PersistedMarker("minecraft:overworld", 5, 64, 5, "tavern", "Golden Tankard", 10));
        assertTrue(src.markConsequenceApplied(actId));
        assertFalse(src.markConsequenceApplied(actId));

        CompoundTag savedTag = src.save(new CompoundTag(), null);
        ActivitiesSavedData loaded = ActivitiesSavedData.load(savedTag);

        assertEquals(0.85, loaded.preferences().get(npcId).getBaselineView().get("chess"), 1e-6);
        assertEquals(InvitationState.ACCEPTED, loaded.invitations().get(invId).getState());
        assertEquals(ActivityLifecycleState.ACTIVE, loaded.activities().get(actId).getLifecycleState());
        assertEquals(GameStatus.ACTIVE, loaded.chessMatches().get(chessId).getStatus());
        assertEquals(List.of("e4"), loaded.chessMatches().get(chessId).getSanHistory());
        assertEquals(dice.getCurrentDieA(), loaded.diceMatches().get(diceId).getCurrentDieA());
        assertEquals(1, loaded.connectFourMatches().get(c4Id).cell(3, 0));
        assertEquals('X', loaded.ticTacToeMatches().get(tttId).cell(4));
        assertFalse(loaded.markConsequenceApplied(actId));
        assertEquals("tavern", loaded.markers().get(mKey).locationType());

        // Recovery policy checks
        assertEquals(ActivityLifecycleMachine.RecoveryDecision.RESUME,
                ActivityLifecycleMachine.evaluateRecovery(loaded.activities().get(actId), true, true, true));
        assertEquals(ActivityLifecycleMachine.RecoveryDecision.CANCEL_MISSING_DEFINITION,
                ActivityLifecycleMachine.evaluateRecovery(loaded.activities().get(actId), false, true, true));
    }
}
