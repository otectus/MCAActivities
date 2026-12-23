package dev.otectus.mcaactivities.persistence;

import dev.otectus.mcaactivities.core.game.GameStatus;
import dev.otectus.mcaactivities.core.game.NpcGameProfile;
import dev.otectus.mcaactivities.core.game.TabletopGameId;
import dev.otectus.mcaactivities.core.game.chess.ChessMatchState;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.chess.Square;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessDifficulty;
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
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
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

        CompoundTag savedTag = src.save(new CompoundTag());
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

    @Test
    void schemaV2RoundTripsMetadataProfilesClockPendingStatesT3T4AndTransientSpectators() {
        ActivitiesSavedData src = new ActivitiesSavedData();
        UUID playerId = UUID.randomUUID();
        UUID npcId = UUID.randomUUID();
        UUID spectatorId = UUID.randomUUID();

        // NpcGameProfile with XP + rivalry memory
        NpcGameProfile prof = src.getOrCreateNpcGameProfile(npcId);
        prof.recordMeaningfulCompletion(TabletopGameId.CHESS, playerId, 1, 12, false, false, true, 5L,
                "confident", "librarian", java.util.Set.of(), ChessDifficulty.CASUAL);
        prof.recordMeaningfulCompletion(TabletopGameId.CONNECT_FOUR, playerId, -1, 10, false, false, true, 5L,
                "confident", "librarian", java.util.Set.of(), ChessDifficulty.CASUAL);

        // Activity with active seats + transient spectator (spectator MUST NOT persist)
        UUID actId = UUID.randomUUID();
        UUID chessId = UUID.randomUUID();
        ActivityInstanceState act = new ActivityInstanceState(actId, "mcaactivities:chess",
                playerId, false, PersistencePolicy.RESUME, 100L);
        act.setLifecycleState(ActivityLifecycleState.ACTIVE);
        act.setGameMatchId(chessId);
        act.putParticipant(new ActivityParticipantRecord(playerId, false, "Alex",
                ParticipantRole.HOST, ParticipantState.ACTIVE, 100L));
        act.putParticipant(new ActivityParticipantRecord(npcId, true, "Elena",
                ParticipantRole.PARTICIPANT, ParticipantState.ACTIVE, 100L));
        act.putParticipant(new ActivityParticipantRecord(spectatorId, false, "Watcher",
                ParticipantRole.SPECTATOR, ParticipantState.ACTIVE, 105L));
        src.activities().put(actId, act);

        // T4 Chess repetition state (g1f3 g8f6 f3g1 f6g8 x2) + pending animation + paired clock metadata
        ChessMatchState chess = new ChessMatchState(chessId, playerId, "Alex", false,
                npcId, "Elena", true, ChessPosition.standard());
        int[][] repMoves = {
                {Square.fromAlgebraic("g1"), Square.fromAlgebraic("f3")},
                {Square.fromAlgebraic("g8"), Square.fromAlgebraic("f6")},
                {Square.fromAlgebraic("f3"), Square.fromAlgebraic("g1")},
                {Square.fromAlgebraic("f6"), Square.fromAlgebraic("g8")},
                {Square.fromAlgebraic("g1"), Square.fromAlgebraic("f3")},
                {Square.fromAlgebraic("g8"), Square.fromAlgebraic("f6")},
                {Square.fromAlgebraic("f3"), Square.fromAlgebraic("g1")},
                {Square.fromAlgebraic("f6"), Square.fromAlgebraic("g8")}
        };
        for (int[] mv : repMoves) {
            assertTrue(chess.submitMove(chess.activePlayerId(), mv[0], mv[1], null, chess.getRevision()).accepted());
        }
        assertTrue(chess.canClaimThreefoldRepetition(), "Pre-save threefold must be claimable");
        src.chessMatches().put(chessId, chess);
        src.matchAnchors().put(chessId, new ActivitiesSavedData.PersistedBoardAnchor("minecraft:the_nether", 0, 0, 0));

        ActivitiesSavedData.PersistedMatchMetadata meta = new ActivitiesSavedData.PersistedMatchMetadata(chessId, TabletopGameId.CHESS);
        meta.bridgeId = "table_top_craft";
        meta.blockFingerprint = "table_top_craft:oak_chess";
        meta.generation = 7L;
        meta.activityId = actId;
        meta.ownerId = playerId;
        meta.difficultyName = ChessDifficulty.SKILLED.name();
        meta.styleSeed = 123456L;
        meta.assembled = true;
        meta.timeoutRemainingTicks = 4200L;
        meta.hasPendingAnim = true;
        meta.pendingAnimFrom = 52;
        meta.pendingAnimTo = 36;
        meta.pendingAnimPreState = ChessPosition.START_FEN;
        meta.pendingAnimPostState = chess.getPosition().toFen();
        meta.hasPendingHumanPromo = true;
        meta.pendingPromoFrom = 8;
        meta.pendingPromoTo = 0;
        meta.clockPaired = true;
        meta.clockDim = "minecraft:the_nether";
        meta.clockX = 1;
        meta.clockY = 0;
        meta.clockZ = 0;
        meta.whiteOnLeftClock = false;
        meta.whiteClockMs = 287_500L;
        meta.blackClockMs = 299_100L;
        meta.resultId = UUID.randomUUID();
        src.matchMeta().put(chessId, meta);

        // T3 Connect Four stacked discs [1, 0, 0] -> ig----/g-----/...
        UUID c4Id = UUID.randomUUID();
        ConnectFourMatchState c4 = new ConnectFourMatchState(c4Id, playerId, "Alex", false, npcId, "Elena", true);
        assertTrue(c4.dropPiece(playerId, 1, c4.getRevision()).accepted());
        assertTrue(c4.dropPiece(npcId, 0, c4.getRevision()).accepted());
        assertTrue(c4.dropPiece(playerId, 0, c4.getRevision()).accepted());
        assertEquals("ig----/g-----/------/------/------/------/------", c4.toTtcGameString());
        src.connectFourMatches().put(c4Id, c4);

        // Tic-Tac-Toe moveCount & history
        UUID tttId = UUID.randomUUID();
        TicTacToeMatchState ttt = new TicTacToeMatchState(tttId, playerId, "Alex", false, npcId, "Elena", true);
        assertTrue(ttt.playCell(playerId, 0, ttt.getRevision()).accepted());
        assertTrue(ttt.playCell(npcId, 4, ttt.getRevision()).accepted());
        assertTrue(ttt.playCell(playerId, 8, ttt.getRevision()).accepted());
        src.ticTacToeMatches().put(tttId, ttt);

        UUID settledId = UUID.randomUUID();
        assertTrue(src.markMatchSettled(settledId));

        CompoundTag saved = src.save(new CompoundTag());
        assertEquals(ActivitiesSavedData.SCHEMA_VERSION, saved.getInt("SchemaVersion"));

        ActivitiesSavedData loaded = ActivitiesSavedData.load(saved);
        assertEquals(ActivitiesSavedData.SCHEMA_VERSION, loaded.loadedSchemaVersion());
        assertTrue(loaded.loadDiagnostics().isEmpty(), "Expected zero load diagnostics: " + loaded.loadDiagnostics());

        // T4 survives save/load!
        ChessMatchState loadedChess = loaded.chessMatches().get(chessId);
        assertNotNull(loadedChess);
        assertTrue(loadedChess.canClaimThreefoldRepetition(), "T4: Threefold repetition claim must survive save/load");
        assertEquals("minecraft:the_nether", loaded.matchAnchors().get(chessId).dimensionId());
        assertEquals(0, loaded.matchAnchors().get(chessId).x());

        // PersistedMatchMetadata round-trip
        ActivitiesSavedData.PersistedMatchMetadata loadedMeta = loaded.matchMeta().get(chessId);
        assertNotNull(loadedMeta);
        assertEquals("table_top_craft", loadedMeta.bridgeId);
        assertEquals("table_top_craft:oak_chess", loadedMeta.blockFingerprint);
        assertEquals(7L, loadedMeta.generation);
        assertEquals(actId, loadedMeta.activityId);
        assertEquals(ChessDifficulty.SKILLED.name(), loadedMeta.difficultyName);
        assertTrue(loadedMeta.hasPendingAnim);
        assertEquals(52, loadedMeta.pendingAnimFrom);
        assertEquals(36, loadedMeta.pendingAnimTo);
        assertTrue(loadedMeta.hasPendingHumanPromo);
        assertTrue(loadedMeta.clockPaired);
        assertFalse(loadedMeta.whiteOnLeftClock);
        assertEquals(287_500L, loadedMeta.whiteClockMs);
        assertEquals(299_100L, loadedMeta.blackClockMs);
        assertEquals(meta.resultId, loadedMeta.resultId);

        // T3 ordered drop history survives save/load!
        ConnectFourMatchState loadedC4 = loaded.connectFourMatches().get(c4Id);
        assertNotNull(loadedC4);
        assertEquals("ig----/g-----/------/------/------/------/------", loadedC4.toTtcGameString());
        assertEquals(List.of(1, 0, 0), loadedC4.getDropHistory());

        // TTT exact moveCount & history
        TicTacToeMatchState loadedTtt = loaded.ticTacToeMatches().get(tttId);
        assertNotNull(loadedTtt);
        assertEquals(3, loadedTtt.getMoveCount());
        assertEquals(List.of(0, 4, 8), loadedTtt.getMoveHistory());

        // Spectator remained transient
        ActivityInstanceState loadedAct = loaded.activities().get(actId);
        assertNotNull(loadedAct);
        assertNull(loadedAct.getParticipants().get(spectatorId), "Spectators must stay transient across restarts");
        assertEquals(2, loadedAct.getParticipants().size());

        // NpcGameProfile & settlement dedup persisted
        NpcGameProfile loadedProf = loaded.npcGameProfiles().get(npcId);
        assertNotNull(loadedProf);
        assertEquals(1, loadedProf.gamesView().get(TabletopGameId.CHESS).wins());
        assertEquals(1, loadedProf.getOrCreateRivalry(playerId).npcWins());
        assertEquals(1, loadedProf.getOrCreateRivalry(playerId).opponentWins());
        assertTrue(loaded.isMatchSettled(settledId));
    }

    @Test
    void migratesV010SaveConservativelyAndIsolatesCorruptEntries() {
        CompoundTag v1 = new CompoundTag();
        // Intentionally omit SchemaVersion (defaults to 1) and MatchMeta
        UUID playerId = UUID.randomUUID();
        UUID npcId = UUID.randomUUID();
        UUID actId = UUID.randomUUID();
        UUID healthyChessId = UUID.randomUUID();
        UUID practiceChessId = UUID.randomUUID();
        UUID corruptChessId = UUID.randomUUID();
        UUID corruptC4Id = UUID.randomUUID();

        // Surviving activity carrying GameMatchId link for healthyChessId
        ListTag acts = new ListTag();
        CompoundTag at = new CompoundTag();
        at.putUUID("Id", actId);
        at.putString("DefinitionId", "mcaactivities:chess");
        at.putUUID("OrganizerId", playerId);
        at.putBoolean("Autonomous", false);
        at.putString("PersistencePolicy", PersistencePolicy.RESUME.name());
        at.putString("LifecycleState", ActivityLifecycleState.ACTIVE.name());
        at.putString("Outcome", "NONE");
        at.putUUID("GameMatchId", healthyChessId);
        acts.add(at);
        v1.put("Activities", acts);

        ListTag chessList = new ListTag();
        // 1. Healthy legacy chess match
        CompoundTag c1 = new CompoundTag();
        c1.putUUID("MatchId", healthyChessId);
        c1.putUUID("WhiteId", playerId);
        c1.putString("WhiteName", "Alex");
        c1.putBoolean("WhiteNpc", false);
        c1.putUUID("BlackId", npcId);
        c1.putString("BlackName", "Elena");
        c1.putBoolean("BlackNpc", true);
        c1.putString("Fen", ChessPosition.START_FEN);
        c1.putString("Status", GameStatus.ACTIVE.name());
        c1.putString("EndReason", "NONE");
        c1.putInt("LastFrom", -1);
        c1.putInt("LastTo", -1);
        c1.putLong("Revision", 1L);
        c1.put("UciHistory", new ListTag());
        c1.put("SanHistory", new ListTag());
        chessList.add(c1);

        // 2. Legacy synthetic "Practice Partner" match — must be flagged practiceMatch, never treated as real villager
        CompoundTag c2 = new CompoundTag();
        c2.putUUID("MatchId", practiceChessId);
        c2.putUUID("WhiteId", playerId);
        c2.putString("WhiteName", "Alex");
        c2.putBoolean("WhiteNpc", false);
        c2.putUUID("BlackId", UUID.randomUUID());
        c2.putString("BlackName", "Practice Partner");
        c2.putBoolean("BlackNpc", true);
        c2.putString("Fen", ChessPosition.START_FEN);
        c2.putString("Status", GameStatus.ACTIVE.name());
        c2.putString("EndReason", "NONE");
        c2.putInt("LastFrom", -1);
        c2.putInt("LastTo", -1);
        c2.putLong("Revision", 1L);
        c2.put("UciHistory", new ListTag());
        c2.put("SanHistory", new ListTag());
        chessList.add(c2);

        // 3. Corrupt chess match (missing kings / malformed FEN) — must be isolated
        CompoundTag c3 = new CompoundTag();
        c3.putUUID("MatchId", corruptChessId);
        c3.putUUID("WhiteId", playerId);
        c3.putString("WhiteName", "Alex");
        c3.putBoolean("WhiteNpc", false);
        c3.putUUID("BlackId", npcId);
        c3.putString("BlackName", "Elena");
        c3.putBoolean("BlackNpc", true);
        c3.putString("Fen", "8/8/8/8/8/8/8/8 w - - 0 1");
        c3.putString("Status", GameStatus.ACTIVE.name());
        c3.putString("EndReason", "NONE");
        c3.put("UciHistory", new ListTag());
        c3.put("SanHistory", new ListTag());
        chessList.add(c3);
        v1.put("ChessMatches", chessList);

        // 4. Corrupt Connect Four match (floating piece above empty cell) — must be isolated
        ListTag c4List = new ListTag();
        CompoundTag badC4 = new CompoundTag();
        badC4.putUUID("MatchId", corruptC4Id);
        badC4.putUUID("P1Id", playerId);
        badC4.putString("P1Name", "Alex");
        badC4.putBoolean("P1Npc", false);
        badC4.putUUID("P2Id", npcId);
        badC4.putString("P2Name", "Elena");
        badC4.putBoolean("P2Npc", true);
        badC4.putString("Board", "-g----/------/------/------/------/------/------");
        badC4.putString("Status", GameStatus.ACTIVE.name());
        badC4.putString("EndReason", "NONE");
        c4List.add(badC4);
        v1.put("ConnectFourMatches", c4List);

        ActivitiesSavedData loaded = ActivitiesSavedData.load(v1);
        assertEquals(1, loaded.loadedSchemaVersion());
        // Healthy & practice matches survived; corrupt ones were rejected and logged
        assertNotNull(loaded.chessMatches().get(healthyChessId));
        assertNotNull(loaded.chessMatches().get(practiceChessId));
        assertNull(loaded.chessMatches().get(corruptChessId));
        assertNull(loaded.connectFourMatches().get(corruptC4Id));
        assertTrue(loaded.loadDiagnostics().size() >= 2,
                "Corrupt records must produce load diagnostics: " + loaded.loadDiagnostics());

        // Activity <-> Match reverse link rebuilt from surviving activity's GameMatchId
        ActivitiesSavedData.PersistedMatchMetadata healthyMeta = loaded.matchMeta().get(healthyChessId);
        assertNotNull(healthyMeta);
        assertEquals(actId, healthyMeta.activityId);
        assertFalse(healthyMeta.practiceMatch);

        // Legacy synthetic "Practice Partner" explicitly marked practiceMatch
        assertTrue(loaded.chessMatches().get(practiceChessId).isPracticeMatch());
        assertTrue(loaded.matchMeta().get(practiceChessId).practiceMatch);
    }

    @Test
    void persistsNpcInviteCooldownsFishingWindowsAndPrunesExpiredTerminalMatches() {
        ActivitiesSavedData src = new ActivitiesSavedData();
        UUID npcId = UUID.randomUUID();
        UUID p1 = UUID.randomUUID();
        UUID npc2 = UUID.randomUUID();

        src.npcInviteCooldowns().put(npcId, 12000L);
        src.npcFishingWindow().put(npcId, new long[]{50L, 2L});
        src.npcFishingWindow().put(npc2, new long[]{10L, 4L}); // stale hour bucket

        // Terminal match NOT protected by rematch -> should be evicted by pruneExpired
        UUID finishedEvictId = UUID.randomUUID();
        TicTacToeMatchState finishedEvict = new TicTacToeMatchState(finishedEvictId, p1, "A", false, npcId, "B", true);
        finishedEvict.abandon(dev.otectus.mcaactivities.core.game.GameEndReason.RESIGNATION);
        src.ticTacToeMatches().put(finishedEvictId, finishedEvict);

        // Terminal match still in rematch window -> should survive pruneExpired
        UUID finishedKeepId = UUID.randomUUID();
        TicTacToeMatchState finishedKeep = new TicTacToeMatchState(finishedKeepId, p1, "A", false, npc2, "C", true);
        finishedKeep.abandon(dev.otectus.mcaactivities.core.game.GameEndReason.RESIGNATION);
        src.ticTacToeMatches().put(finishedKeepId, finishedKeep);

        // Active match -> always survives pruneExpired
        UUID activeId = UUID.randomUUID();
        TicTacToeMatchState active = new TicTacToeMatchState(activeId, p1, "A", false, npc2, "C", true);
        src.ticTacToeMatches().put(activeId, active);

        CompoundTag saved = src.save(new CompoundTag());
        ActivitiesSavedData loaded = ActivitiesSavedData.load(saved);
        assertEquals(12000L, loaded.npcInviteCooldowns().get(npcId));
        assertNotNull(loaded.npcFishingWindow().get(npcId));
        assertEquals(50L, loaded.npcFishingWindow().get(npcId)[0]);
        assertEquals(2L, loaded.npcFishingWindow().get(npcId)[1]);
        // Terminal TTT matches are skipped during save, so only active survives save/load
        assertNull(loaded.ticTacToeMatches().get(finishedEvictId));
        assertNotNull(loaded.ticTacToeMatches().get(activeId));

        // Runtime pruneExpired cleans stale cooldowns, old fishing buckets, and unprotected terminal matches
        // currentTick = 50L * 72000L + 100L -> hourBucket = 50L, so bucket 10L is stale while 50L is current
        src.pruneExpired(10L, 50L * 72000L + 100L, java.util.Set.of(finishedKeepId));
        assertFalse(src.npcInviteCooldowns().containsKey(npcId), "Expired NPC invite cooldown should be pruned");
        assertTrue(src.npcFishingWindow().containsKey(npcId), "Current hour fishing window should remain");
        assertFalse(src.npcFishingWindow().containsKey(npc2), "Stale hour fishing window should be pruned");
        assertNull(src.ticTacToeMatches().get(finishedEvictId), "Unprotected terminal match should be evicted");
        assertNotNull(src.ticTacToeMatches().get(finishedKeepId), "Active rematch terminal match must be retained");
        assertNotNull(src.ticTacToeMatches().get(activeId), "Active match must be retained");
    }
}
