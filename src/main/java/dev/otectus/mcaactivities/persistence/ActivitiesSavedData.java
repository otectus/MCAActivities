package dev.otectus.mcaactivities.persistence;

import dev.otectus.mcaactivities.core.game.GameEndReason;
import dev.otectus.mcaactivities.core.game.GameStatus;
import dev.otectus.mcaactivities.core.game.MatchHistoryBuffer;
import dev.otectus.mcaactivities.core.game.chess.ChessMatchState;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.dice.TavernDiceMatchState;
import dev.otectus.mcaactivities.core.game.ttc.ConnectFourMatchState;
import dev.otectus.mcaactivities.core.game.ttc.TicTacToeMatchState;
import dev.otectus.mcaactivities.core.lifecycle.ActivityInstanceState;
import dev.otectus.mcaactivities.core.lifecycle.ActivityLifecycleState;
import dev.otectus.mcaactivities.core.lifecycle.ActivityOutcome;
import dev.otectus.mcaactivities.core.lifecycle.ActivityParticipantRecord;
import dev.otectus.mcaactivities.core.lifecycle.InvitationRecord;
import dev.otectus.mcaactivities.core.lifecycle.InvitationState;
import dev.otectus.mcaactivities.core.lifecycle.LocationAnchorSnapshot;
import dev.otectus.mcaactivities.core.lifecycle.NpcPreferenceProfile;
import dev.otectus.mcaactivities.core.lifecycle.ParticipantRole;
import dev.otectus.mcaactivities.core.lifecycle.ParticipantState;
import dev.otectus.mcaactivities.core.lifecycle.PersistencePolicy;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Overworld-scoped persistent storage for MCA: Activities.
 * Enforces schema versioning, bounded caches, and safe recovery across restarts.
 */
public final class ActivitiesSavedData extends SavedData {
    public static final String DATA_NAME = "mcaactivities_world_data";
    public static final int SCHEMA_VERSION = 1;
    private static final int MAX_APPLIED_CONSEQUENCES = 512;
    private static final int MAX_EXPERIENCES = 256;

    public record StandaloneExperienceRecord(
            UUID id,
            String activityId,
            List<UUID> participants,
            String summaryKey,
            double significance,
            long worldDay,
            long gameTime,
            int occurrences
    ) {
        public StandaloneExperienceRecord {
            participants = List.copyOf(participants);
        }
    }

    public record PersistedBoardAnchor(String dimensionId, int x, int y, int z) {}

    public record PersistedMarker(String dimensionId, int x, int y, int z, String locationType, String label, int radius) {}

    private final Map<UUID, NpcPreferenceProfile> preferences = new LinkedHashMap<>();
    private final Map<UUID, InvitationRecord> invitations = new LinkedHashMap<>();
    private final Map<UUID, ActivityInstanceState> activities = new LinkedHashMap<>();
    private final Map<UUID, ChessMatchState> chessMatches = new LinkedHashMap<>();
    private final Map<UUID, TavernDiceMatchState> diceMatches = new LinkedHashMap<>();
    private final Map<UUID, ConnectFourMatchState> connectFourMatches = new LinkedHashMap<>();
    private final Map<UUID, TicTacToeMatchState> ticTacToeMatches = new LinkedHashMap<>();
    private final Map<UUID, PersistedBoardAnchor> matchAnchors = new LinkedHashMap<>();
    private final Map<String, Integer> pairDailyCounts = new HashMap<>();
    private final Map<String, Long> pairCooldowns = new HashMap<>();
    private final Map<UUID, Long> npcInviteCooldowns = new HashMap<>();
    private final Map<UUID, long[]> npcFishingWindow = new HashMap<>(); // [hourBucket, count]
    private final Deque<UUID> appliedConsequences = new ArrayDeque<>();
    private final Set<UUID> appliedConsequenceSet = new LinkedHashSet<>();
    private final List<StandaloneExperienceRecord> experiences = new ArrayList<>();
    private final MatchHistoryBuffer matchHistory = new MatchHistoryBuffer(64);
    private final Map<String, PersistedMarker> markers = new LinkedHashMap<>();

    public static ActivitiesSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(ActivitiesSavedData::new, ActivitiesSavedData::load),
                DATA_NAME);
    }

    public Map<UUID, NpcPreferenceProfile> preferences() { return preferences; }
    public Map<UUID, InvitationRecord> invitations() { return invitations; }
    public Map<UUID, ActivityInstanceState> activities() { return activities; }
    public Map<UUID, ChessMatchState> chessMatches() { return chessMatches; }
    public Map<UUID, TavernDiceMatchState> diceMatches() { return diceMatches; }
    public Map<UUID, ConnectFourMatchState> connectFourMatches() { return connectFourMatches; }
    public Map<UUID, TicTacToeMatchState> ticTacToeMatches() { return ticTacToeMatches; }
    public Map<UUID, PersistedBoardAnchor> matchAnchors() { return matchAnchors; }
    public Map<String, Integer> pairDailyCounts() { return pairDailyCounts; }
    public Map<String, Long> pairCooldowns() { return pairCooldowns; }
    public Map<UUID, Long> npcInviteCooldowns() { return npcInviteCooldowns; }
    public Map<UUID, long[]> npcFishingWindow() { return npcFishingWindow; }
    public List<StandaloneExperienceRecord> experiences() { return experiences; }
    public MatchHistoryBuffer matchHistory() { return matchHistory; }
    public Map<String, PersistedMarker> markers() { return markers; }

    public boolean isConsequenceApplied(UUID id) {
        return id != null && appliedConsequenceSet.contains(id);
    }

    public boolean markConsequenceApplied(UUID id) {
        if (id == null || appliedConsequenceSet.contains(id)) {
            return false;
        }
        while (appliedConsequences.size() >= MAX_APPLIED_CONSEQUENCES) {
            UUID oldest = appliedConsequences.removeFirst();
            appliedConsequenceSet.remove(oldest);
        }
        appliedConsequences.addLast(id);
        appliedConsequenceSet.add(id);
        setDirty();
        return true;
    }

    public void addExperience(StandaloneExperienceRecord rec) {
        if (rec == null) return;
        // Consolidate recurring activity memories between the same participants.
        for (int i = 0; i < experiences.size(); i++) {
            StandaloneExperienceRecord existing = experiences.get(i);
            if (existing.activityId().equals(rec.activityId())
                    && existing.participants().equals(rec.participants())) {
                StandaloneExperienceRecord merged = new StandaloneExperienceRecord(
                        existing.id(), existing.activityId(), existing.participants(),
                        rec.summaryKey(), Math.max(existing.significance(), rec.significance()),
                        rec.worldDay(), rec.gameTime(), existing.occurrences() + 1);
                experiences.set(i, merged);
                setDirty();
                return;
            }
        }
        while (experiences.size() >= MAX_EXPERIENCES) {
            experiences.remove(0);
        }
        experiences.add(rec);
        setDirty();
    }

    public void pruneExpired(long currentDay, long currentTick) {
        String dayPrefix = currentDay + ":";
        String prevPrefix = Math.max(0L, currentDay - 1L) + ":";
        pairDailyCounts.keySet().removeIf(k -> !k.startsWith(dayPrefix) && !k.startsWith(prevPrefix));
        pairCooldowns.entrySet().removeIf(e -> e.getValue() <= currentTick);
        npcInviteCooldowns.entrySet().removeIf(e -> e.getValue() <= currentTick);
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        root.putInt("SchemaVersion", SCHEMA_VERSION);

        ListTag prefList = new ListTag();
        for (NpcPreferenceProfile p : preferences.values()) {
            CompoundTag pt = new CompoundTag();
            pt.putUUID("NpcId", p.getNpcId());
            pt.putInt("GroupSize", p.getPreferredGroupSize());
            CompoundTag base = new CompoundTag();
            p.getBaselineView().forEach(base::putDouble);
            pt.put("Baseline", base);
            CompoundTag drift = new CompoundTag();
            p.getDriftView().forEach(drift::putDouble);
            pt.put("Drift", drift);
            CompoundTag counts = new CompoundTag();
            p.getActivityCountsView().forEach(counts::putInt);
            pt.put("Counts", counts);
            ListTag discList = new ListTag();
            for (var entry : p.getDiscoveredInterestsView().entrySet()) {
                CompoundTag dt = new CompoundTag();
                dt.putUUID("PlayerId", entry.getKey());
                ListTag axes = new ListTag();
                for (String ax : entry.getValue()) axes.add(StringTag.valueOf(ax));
                dt.put("Axes", axes);
                discList.add(dt);
            }
            pt.put("Discovered", discList);
            prefList.add(pt);
        }
        root.put("NpcPreferences", prefList);

        ListTag invList = new ListTag();
        for (InvitationRecord inv : invitations.values()) {
            if (!inv.getState().isOpen()) continue;
            CompoundTag it = new CompoundTag();
            it.putUUID("Id", inv.getInvitationId());
            it.putString("ActivityId", inv.getActivityId());
            it.putUUID("SenderId", inv.getSenderId());
            it.putBoolean("SenderIsNpc", inv.isSenderIsNpc());
            it.putString("SenderName", inv.getSenderName());
            it.putLong("CreatedTick", inv.getCreatedTick());
            it.putLong("ScheduledTick", inv.getScheduledTick());
            it.putLong("ExpiresTick", inv.getExpiresTick());
            it.putBoolean("Immediate", inv.isImmediate());
            it.putBoolean("ReminderSent", inv.isReminderSent());
            it.putString("State", inv.getState().name());
            it.putString("AltActivityId", inv.getAlternativeActivityId());
            it.putString("ReasonKey", inv.getResponseReasonKey());
            it.putString("OwnerMod", inv.getOwnerModId());
            it.put("Invited", writeUuidList(inv.getInvitedIds()));
            it.put("Accepted", writeUuidList(inv.getAcceptedIds()));
            it.put("Declined", writeUuidList(inv.getDeclinedIds()));
            if (inv.getProposedLocation() != null) {
                it.put("Location", writeLocation(inv.getProposedLocation()));
            }
            invList.add(it);
        }
        root.put("Invitations", invList);

        ListTag actList = new ListTag();
        for (ActivityInstanceState act : activities.values()) {
            if (act.getLifecycleState() == ActivityLifecycleState.CLOSED) continue;
            CompoundTag at = new CompoundTag();
            at.putUUID("Id", act.getInstanceId());
            at.putString("DefinitionId", act.getDefinitionId());
            at.putUUID("OrganizerId", act.getOrganizerId());
            at.putBoolean("Autonomous", act.isAutonomous());
            at.putString("PersistencePolicy", act.getPersistencePolicy().name());
            at.putString("LifecycleState", act.getLifecycleState().name());
            at.putString("Outcome", act.getOutcome().name());
            at.putString("InterruptReason", act.getInterruptionReason());
            at.putLong("CreatedTick", act.getCreatedTick());
            at.putLong("ScheduledTick", act.getScheduledStartTick());
            at.putLong("StartedTick", act.getStartedTick());
            at.putLong("LastActiveTick", act.getLastActiveTick());
            at.putBoolean("ConsequencesApplied", act.isConsequencesApplied());
            at.putLong("Revision", act.getRevision());
            if (act.getGameMatchId() != null) at.putUUID("GameMatchId", act.getGameMatchId());
            if (act.getLocation() != null) at.put("Location", writeLocation(act.getLocation()));
            ListTag partList = new ListTag();
            for (ActivityParticipantRecord pr : act.getParticipants().values()) {
                CompoundTag prt = new CompoundTag();
                prt.putUUID("Id", pr.getParticipantId());
                prt.putBoolean("Npc", pr.isNpc());
                prt.putString("Name", pr.getDisplayName());
                prt.putString("Role", pr.getRole().name());
                prt.putString("State", pr.getState().name());
                prt.putLong("JoinedTick", pr.getJoinedTick());
                prt.putInt("ActiveTicks", pr.getActiveTicks());
                prt.putDouble("Contribution", pr.getContribution());
                partList.add(prt);
            }
            at.put("Participants", partList);
            actList.add(at);
        }
        root.put("Activities", actList);

        ListTag chessList = new ListTag();
        for (ChessMatchState m : chessMatches.values()) {
            if (m.getStatus().isTerminal()) continue;
            CompoundTag ct = new CompoundTag();
            ct.putUUID("MatchId", m.getMatchId());
            ct.putUUID("WhiteId", m.getWhitePlayerId());
            ct.putString("WhiteName", m.getWhiteName());
            ct.putBoolean("WhiteNpc", m.isWhiteNpc());
            ct.putUUID("BlackId", m.getBlackPlayerId());
            ct.putString("BlackName", m.getBlackName());
            ct.putBoolean("BlackNpc", m.isBlackNpc());
            ct.putString("Fen", m.getPosition().toFen());
            ct.putString("Status", m.getStatus().name());
            ct.putString("EndReason", m.getEndReason().name());
            if (m.getWinnerId() != null) ct.putUUID("WinnerId", m.getWinnerId());
            ct.putInt("LastFrom", m.getLastFrom());
            ct.putInt("LastTo", m.getLastTo());
            ct.putLong("Revision", m.getRevision());
            ct.put("UciHistory", writeStringList(m.getUciHistory()));
            ct.put("SanHistory", writeStringList(m.getSanHistory()));
            PersistedBoardAnchor anchor = matchAnchors.get(m.getMatchId());
            if (anchor != null) ct.put("Anchor", writeAnchor(anchor));
            chessList.add(ct);
        }
        root.put("ChessMatches", chessList);

        ListTag diceList = new ListTag();
        for (TavernDiceMatchState d : diceMatches.values()) {
            if (d.getStatus().isTerminal()) continue;
            CompoundTag dt = new CompoundTag();
            dt.putUUID("MatchId", d.getMatchId());
            dt.putString("Status", d.getStatus().name());
            dt.putString("EndReason", d.getEndReason().name());
            if (d.getWinnerId() != null) dt.putUUID("WinnerId", d.getWinnerId());
            dt.putInt("Round", d.getCurrentRound());
            dt.putInt("SeatIndex", d.getCurrentSeatIndex());
            dt.putString("TurnPhase", d.getTurnPhase().name());
            dt.putInt("DieA", d.getCurrentDieA());
            dt.putInt("DieB", d.getCurrentDieB());
            dt.putBoolean("Rerolled", d.isRerolledThisTurn());
            dt.putBoolean("TieBreaker", d.isTieBreakerActive());
            dt.putLong("Revision", d.getRevision());
            ListTag seatList = new ListTag();
            for (TavernDiceMatchState.Seat s : d.getSeats()) {
                CompoundTag st = new CompoundTag();
                st.putUUID("Id", s.getParticipantId());
                st.putString("Name", s.getDisplayName());
                st.putBoolean("Npc", s.isNpc());
                st.putDouble("Risk", s.getRiskTolerance());
                st.putInt("Score", s.getCumulativeScore());
                st.putBoolean("ActiveTie", s.isActiveInTieBreaker());
                ListTag rs = new ListTag();
                for (int val : s.getRoundScores()) rs.add(IntTag.valueOf(val));
                st.put("RoundScores", rs);
                seatList.add(st);
            }
            dt.put("Seats", seatList);
            PersistedBoardAnchor anchor = matchAnchors.get(d.getMatchId());
            if (anchor != null) dt.put("Anchor", writeAnchor(anchor));
            diceList.add(dt);
        }
        root.put("DiceMatches", diceList);

        ListTag c4List = new ListTag();
        for (ConnectFourMatchState c4 : connectFourMatches.values()) {
            CompoundTag t = new CompoundTag();
            t.putUUID("MatchId", c4.getMatchId());
            t.putUUID("P1Id", c4.getPlayerOneId());
            t.putString("P1Name", c4.getPlayerOneName());
            t.putBoolean("P1Npc", c4.isPlayerOneNpc());
            t.putUUID("P2Id", c4.getPlayerTwoId());
            t.putString("P2Name", c4.getPlayerTwoName());
            t.putBoolean("P2Npc", c4.isPlayerTwoNpc());
            t.putString("Board", c4.toTtcGameString());
            t.putString("Status", c4.getStatus().name());
            t.putString("EndReason", c4.getEndReason().name());
            if (c4.getWinnerId() != null) t.putUUID("WinnerId", c4.getWinnerId());
            t.putInt("LastCol", c4.getLastColumn());
            t.putLong("Revision", c4.getRevision());
            PersistedBoardAnchor anchor = matchAnchors.get(c4.getMatchId());
            if (anchor != null) t.put("Anchor", writeAnchor(anchor));
            c4List.add(t);
        }
        root.put("ConnectFourMatches", c4List);

        ListTag tttList = new ListTag();
        for (TicTacToeMatchState ttt : ticTacToeMatches.values()) {
            CompoundTag t = new CompoundTag();
            t.putUUID("MatchId", ttt.getMatchId());
            t.putUUID("P1Id", ttt.getPlayerOneId());
            t.putString("P1Name", ttt.getPlayerOneName());
            t.putBoolean("P1Npc", ttt.isPlayerOneNpc());
            t.putUUID("P2Id", ttt.getPlayerTwoId());
            t.putString("P2Name", ttt.getPlayerTwoName());
            t.putBoolean("P2Npc", ttt.isPlayerTwoNpc());
            t.putString("Board", ttt.toTtcGameString());
            t.putString("Status", ttt.getStatus().name());
            t.putString("EndReason", ttt.getEndReason().name());
            if (ttt.getWinnerId() != null) t.putUUID("WinnerId", ttt.getWinnerId());
            t.putInt("LastCell", ttt.getLastCell());
            t.putLong("Revision", ttt.getRevision());
            PersistedBoardAnchor anchor = matchAnchors.get(ttt.getMatchId());
            if (anchor != null) t.put("Anchor", writeAnchor(anchor));
            tttList.add(t);
        }
        root.put("TicTacToeMatches", tttList);

        CompoundTag dailyTag = new CompoundTag();
        pairDailyCounts.forEach(dailyTag::putInt);
        root.put("PairDailyCounts", dailyTag);

        CompoundTag coolTag = new CompoundTag();
        pairCooldowns.forEach(coolTag::putLong);
        root.put("PairCooldowns", coolTag);

        ListTag expList = new ListTag();
        for (StandaloneExperienceRecord e : experiences) {
            CompoundTag et = new CompoundTag();
            et.putUUID("Id", e.id());
            et.putString("ActivityId", e.activityId());
            et.put("Participants", writeUuidList(e.participants()));
            et.putString("SummaryKey", e.summaryKey());
            et.putDouble("Significance", e.significance());
            et.putLong("WorldDay", e.worldDay());
            et.putLong("GameTime", e.gameTime());
            et.putInt("Occurrences", e.occurrences());
            expList.add(et);
        }
        root.put("Experiences", expList);

        ListTag appliedList = new ListTag();
        for (UUID id : appliedConsequences) appliedList.add(StringTag.valueOf(id.toString()));
        root.put("AppliedConsequences", appliedList);

        ListTag histList = new ListTag();
        for (MatchHistoryBuffer.Summary s : matchHistory.snapshot()) {
            CompoundTag ht = new CompoundTag();
            ht.putUUID("MatchId", s.matchId());
            ht.putString("GameId", s.gameId());
            ht.put("Names", writeStringList(s.participantNames()));
            ht.putString("OutcomeText", s.outcomeText());
            ht.putInt("MovesOrRounds", s.totalMovesOrRounds());
            ht.putLong("CompletedTick", s.completedTick());
            histList.add(ht);
        }
        root.put("MatchHistory", histList);

        ListTag markerList = new ListTag();
        for (PersistedMarker m : markers.values()) {
            CompoundTag mt = new CompoundTag();
            mt.putString("Dim", m.dimensionId());
            mt.putInt("X", m.x());
            mt.putInt("Y", m.y());
            mt.putInt("Z", m.z());
            mt.putString("Type", m.locationType());
            mt.putString("Label", m.label());
            mt.putInt("Radius", m.radius());
            markerList.add(mt);
        }
        root.put("Markers", markerList);

        return root;
    }

    public static ActivitiesSavedData load(CompoundTag root) {
        return load(root, null);
    }

    public static ActivitiesSavedData load(CompoundTag root, HolderLookup.Provider registries) {
        ActivitiesSavedData data = new ActivitiesSavedData();

        ListTag prefList = root.getList("NpcPreferences", Tag.TAG_COMPOUND);
        for (int i = 0; i < prefList.size(); i++) {
            CompoundTag pt = prefList.getCompound(i);
            if (!pt.hasUUID("NpcId")) continue;
            NpcPreferenceProfile p = new NpcPreferenceProfile(pt.getUUID("NpcId"));
            p.setPreferredGroupSize(pt.getInt("GroupSize"));
            CompoundTag base = pt.getCompound("Baseline");
            for (String k : base.getAllKeys()) p.putBaseline(k, base.getDouble(k));
            CompoundTag drift = pt.getCompound("Drift");
            for (String k : drift.getAllKeys()) p.putDrift(k, drift.getDouble(k));
            CompoundTag counts = pt.getCompound("Counts");
            for (String k : counts.getAllKeys()) p.putActivityCount(k, counts.getInt(k));
            ListTag disc = pt.getList("Discovered", Tag.TAG_COMPOUND);
            for (int j = 0; j < disc.size(); j++) {
                CompoundTag dt = disc.getCompound(j);
                if (!dt.hasUUID("PlayerId")) continue;
                UUID pid = dt.getUUID("PlayerId");
                ListTag axes = dt.getList("Axes", Tag.TAG_STRING);
                for (int k = 0; k < axes.size(); k++) p.markInterestDiscovered(pid, axes.getString(k));
            }
            data.preferences.put(p.getNpcId(), p);
        }

        ListTag invList = root.getList("Invitations", Tag.TAG_COMPOUND);
        for (int i = 0; i < invList.size(); i++) {
            CompoundTag it = invList.getCompound(i);
            if (!it.hasUUID("Id") || !it.hasUUID("SenderId")) continue;
            InvitationRecord inv = new InvitationRecord(
                    it.getUUID("Id"), it.getString("ActivityId"), it.getUUID("SenderId"),
                    it.getBoolean("SenderIsNpc"), it.getString("SenderName"),
                    it.getLong("CreatedTick"), it.getLong("ScheduledTick"),
                    it.getLong("ExpiresTick"), it.getBoolean("Immediate"));
            inv.setReminderSent(it.getBoolean("ReminderSent"));
            try {
                inv.setState(InvitationState.valueOf(it.getString("State")));
            } catch (IllegalArgumentException ignored) {
                inv.setState(InvitationState.CANCELED);
            }
            inv.setAlternativeActivityId(it.getString("AltActivityId"));
            inv.setResponseReasonKey(it.getString("ReasonKey"));
            inv.setOwnerModId(it.getString("OwnerMod"));
            inv.getInvitedIds().addAll(readUuidList(it.getList("Invited", Tag.TAG_STRING)));
            inv.getAcceptedIds().addAll(readUuidList(it.getList("Accepted", Tag.TAG_STRING)));
            inv.getDeclinedIds().addAll(readUuidList(it.getList("Declined", Tag.TAG_STRING)));
            if (it.contains("Location", Tag.TAG_COMPOUND)) {
                inv.setProposedLocation(readLocation(it.getCompound("Location")));
            }
            if (inv.getState().isOpen()) {
                data.invitations.put(inv.getInvitationId(), inv);
            }
        }

        ListTag actList = root.getList("Activities", Tag.TAG_COMPOUND);
        for (int i = 0; i < actList.size(); i++) {
            CompoundTag at = actList.getCompound(i);
            if (!at.hasUUID("Id") || !at.hasUUID("OrganizerId")) continue;
            PersistencePolicy policy;
            try {
                policy = PersistencePolicy.valueOf(at.getString("PersistencePolicy"));
            } catch (IllegalArgumentException ignored) {
                policy = PersistencePolicy.TERMINATE_CLEANLY;
            }
            ActivityInstanceState act = new ActivityInstanceState(
                    at.getUUID("Id"), at.getString("DefinitionId"), at.getUUID("OrganizerId"),
                    at.getBoolean("Autonomous"), policy, at.getLong("CreatedTick"));
            try {
                act.setLifecycleState(ActivityLifecycleState.valueOf(at.getString("LifecycleState")));
            } catch (IllegalArgumentException ignored) {
                act.setLifecycleState(ActivityLifecycleState.CLOSED);
            }
            try {
                act.setOutcome(ActivityOutcome.valueOf(at.getString("Outcome")));
            } catch (IllegalArgumentException ignored) {
            }
            act.setInterruptionReason(at.getString("InterruptReason"));
            act.setScheduledStartTick(at.getLong("ScheduledTick"));
            act.setStartedTick(at.getLong("StartedTick"));
            act.setLastActiveTick(at.getLong("LastActiveTick"));
            if (at.getBoolean("ConsequencesApplied")) act.markConsequencesApplied();
            if (at.hasUUID("GameMatchId")) act.setGameMatchId(at.getUUID("GameMatchId"));
            if (at.contains("Location", Tag.TAG_COMPOUND)) act.setLocation(readLocation(at.getCompound("Location")));
            ListTag partList = at.getList("Participants", Tag.TAG_COMPOUND);
            for (int j = 0; j < partList.size(); j++) {
                CompoundTag prt = partList.getCompound(j);
                if (!prt.hasUUID("Id")) continue;
                ActivityParticipantRecord pr = new ActivityParticipantRecord(
                        prt.getUUID("Id"), prt.getBoolean("Npc"), prt.getString("Name"),
                        ParticipantRole.valueOf(prt.getString("Role")),
                        ParticipantState.valueOf(prt.getString("State")),
                        prt.getLong("JoinedTick"));
                pr.setActiveTicks(prt.getInt("ActiveTicks"));
                pr.addContribution(prt.getDouble("Contribution"));
                act.putParticipant(pr);
            }
            if (policy == PersistencePolicy.RESUME && act.getLifecycleState() != ActivityLifecycleState.CLOSED) {
                data.activities.put(act.getInstanceId(), act);
            }
        }

        ListTag chessList = root.getList("ChessMatches", Tag.TAG_COMPOUND);
        for (int i = 0; i < chessList.size(); i++) {
            CompoundTag ct = chessList.getCompound(i);
            if (!ct.hasUUID("MatchId") || !ct.hasUUID("WhiteId") || !ct.hasUUID("BlackId")) continue;
            try {
                ChessPosition pos = ChessPosition.fromFen(ct.getString("Fen"));
                ChessMatchState m = new ChessMatchState(
                        ct.getUUID("MatchId"),
                        ct.getUUID("WhiteId"), ct.getString("WhiteName"), ct.getBoolean("WhiteNpc"),
                        ct.getUUID("BlackId"), ct.getString("BlackName"), ct.getBoolean("BlackNpc"),
                        pos);
                m.restoreHistoryAndRepetition(
                        readStringList(ct.getList("UciHistory", Tag.TAG_STRING)),
                        readStringList(ct.getList("SanHistory", Tag.TAG_STRING)),
                        GameStatus.valueOf(ct.getString("Status")),
                        GameEndReason.valueOf(ct.getString("EndReason")),
                        ct.hasUUID("WinnerId") ? ct.getUUID("WinnerId") : null,
                        ct.getInt("LastFrom"), ct.getInt("LastTo"), ct.getLong("Revision"));
                if (!m.getStatus().isTerminal()) {
                    data.chessMatches.put(m.getMatchId(), m);
                    if (ct.contains("Anchor", Tag.TAG_COMPOUND)) {
                        data.matchAnchors.put(m.getMatchId(), readAnchor(ct.getCompound("Anchor")));
                    }
                }
            } catch (Exception ignored) {
            }
        }

        ListTag diceList = root.getList("DiceMatches", Tag.TAG_COMPOUND);
        for (int i = 0; i < diceList.size(); i++) {
            CompoundTag dt = diceList.getCompound(i);
            if (!dt.hasUUID("MatchId")) continue;
            ListTag seatList = dt.getList("Seats", Tag.TAG_COMPOUND);
            List<TavernDiceMatchState.Seat> seats = new ArrayList<>();
            for (int j = 0; j < seatList.size(); j++) {
                CompoundTag st = seatList.getCompound(j);
                if (!st.hasUUID("Id")) continue;
                TavernDiceMatchState.Seat seat = new TavernDiceMatchState.Seat(
                        st.getUUID("Id"), st.getString("Name"), st.getBoolean("Npc"), st.getDouble("Risk"));
                ListTag rs = st.getList("RoundScores", Tag.TAG_INT);
                List<Integer> scores = new ArrayList<>(rs.size());
                for (int k = 0; k < rs.size(); k++) scores.add(rs.getInt(k));
                seat.restoreScores(st.getInt("Score"), scores, !st.contains("ActiveTie") || st.getBoolean("ActiveTie"));
                seats.add(seat);
            }
            if (seats.size() >= 2 && seats.size() <= 6) {
                TavernDiceMatchState d = new TavernDiceMatchState(dt.getUUID("MatchId"), seats, new Random());
                try {
                    GameStatus st = dt.contains("Status") ? GameStatus.valueOf(dt.getString("Status")) : GameStatus.ACTIVE;
                    GameEndReason er = dt.contains("EndReason") ? GameEndReason.valueOf(dt.getString("EndReason")) : GameEndReason.NONE;
                    TavernDiceMatchState.TurnPhase phase = dt.contains("TurnPhase")
                            ? TavernDiceMatchState.TurnPhase.valueOf(dt.getString("TurnPhase"))
                            : TavernDiceMatchState.TurnPhase.AWAITING_INITIAL_ROLL;
                    d.restoreMatchProgress(st, er, dt.hasUUID("WinnerId") ? dt.getUUID("WinnerId") : null,
                            dt.getInt("Round"), dt.getInt("SeatIndex"), phase,
                            dt.getInt("DieA"), dt.getInt("DieB"),
                            dt.getBoolean("Rerolled"), dt.getBoolean("TieBreaker"), dt.getLong("Revision"));
                } catch (IllegalArgumentException ignored) {
                }
                if (!d.getStatus().isTerminal()) {
                    data.diceMatches.put(d.getMatchId(), d);
                    if (dt.contains("Anchor", Tag.TAG_COMPOUND)) {
                        data.matchAnchors.put(d.getMatchId(), readAnchor(dt.getCompound("Anchor")));
                    }
                }
            }
        }

        ListTag c4List = root.getList("ConnectFourMatches", Tag.TAG_COMPOUND);
        for (int i = 0; i < c4List.size(); i++) {
            CompoundTag ct = c4List.getCompound(i);
            if (!ct.hasUUID("MatchId") || !ct.hasUUID("P1Id") || !ct.hasUUID("P2Id")) continue;
            try {
                ConnectFourMatchState c4 = new ConnectFourMatchState(
                        ct.getUUID("MatchId"),
                        ct.getUUID("P1Id"), ct.getString("P1Name"), ct.getBoolean("P1Npc"),
                        ct.getUUID("P2Id"), ct.getString("P2Name"), ct.getBoolean("P2Npc"));
                String boardStr = ct.getString("Board");
                if (ConnectFourMatchState.isValidTtcGameString(boardStr)) {
                    c4.loadFromTtcColumns(boardStr.split("/"));
                }
                c4.restoreMatchProgress(
                        ct.contains("Status") ? GameStatus.valueOf(ct.getString("Status")) : GameStatus.ACTIVE,
                        ct.contains("EndReason") ? GameEndReason.valueOf(ct.getString("EndReason")) : GameEndReason.NONE,
                        ct.hasUUID("WinnerId") ? ct.getUUID("WinnerId") : null,
                        ct.contains("LastCol") ? ct.getInt("LastCol") : -1,
                        ct.getLong("Revision"));
                if (!c4.getStatus().isTerminal()) {
                    data.connectFourMatches.put(c4.getMatchId(), c4);
                    if (ct.contains("Anchor", Tag.TAG_COMPOUND)) {
                        data.matchAnchors.put(c4.getMatchId(), readAnchor(ct.getCompound("Anchor")));
                    }
                }
            } catch (Exception ignored) {
            }
        }

        ListTag tttList = root.getList("TicTacToeMatches", Tag.TAG_COMPOUND);
        for (int i = 0; i < tttList.size(); i++) {
            CompoundTag tt = tttList.getCompound(i);
            if (!tt.hasUUID("MatchId") || !tt.hasUUID("P1Id") || !tt.hasUUID("P2Id")) continue;
            try {
                TicTacToeMatchState ttt = new TicTacToeMatchState(
                        tt.getUUID("MatchId"),
                        tt.getUUID("P1Id"), tt.getString("P1Name"), tt.getBoolean("P1Npc"),
                        tt.getUUID("P2Id"), tt.getString("P2Name"), tt.getBoolean("P2Npc"));
                String boardStr = tt.getString("Board");
                if (TicTacToeMatchState.isValidTtcGameString(boardStr)) {
                    ttt.loadFromTtcGameString(boardStr);
                }
                ttt.restoreMatchProgress(
                        tt.contains("Status") ? GameStatus.valueOf(tt.getString("Status")) : GameStatus.ACTIVE,
                        tt.contains("EndReason") ? GameEndReason.valueOf(tt.getString("EndReason")) : GameEndReason.NONE,
                        tt.hasUUID("WinnerId") ? tt.getUUID("WinnerId") : null,
                        tt.contains("LastCell") ? tt.getInt("LastCell") : -1,
                        tt.getLong("Revision"));
                if (!ttt.getStatus().isTerminal()) {
                    data.ticTacToeMatches.put(ttt.getMatchId(), ttt);
                    if (tt.contains("Anchor", Tag.TAG_COMPOUND)) {
                        data.matchAnchors.put(ttt.getMatchId(), readAnchor(tt.getCompound("Anchor")));
                    }
                }
            } catch (Exception ignored) {
            }
        }

        CompoundTag dailyTag = root.getCompound("PairDailyCounts");
        for (String k : dailyTag.getAllKeys()) data.pairDailyCounts.put(k, dailyTag.getInt(k));

        CompoundTag coolTag = root.getCompound("PairCooldowns");
        for (String k : coolTag.getAllKeys()) data.pairCooldowns.put(k, coolTag.getLong(k));

        ListTag expList = root.getList("Experiences", Tag.TAG_COMPOUND);
        for (int i = 0; i < expList.size(); i++) {
            CompoundTag et = expList.getCompound(i);
            if (!et.hasUUID("Id")) continue;
            data.experiences.add(new StandaloneExperienceRecord(
                    et.getUUID("Id"), et.getString("ActivityId"),
                    readUuidList(et.getList("Participants", Tag.TAG_STRING)),
                    et.getString("SummaryKey"), et.getDouble("Significance"),
                    et.getLong("WorldDay"), et.getLong("GameTime"), Math.max(1, et.getInt("Occurrences"))));
        }

        ListTag appliedList = root.getList("AppliedConsequences", Tag.TAG_STRING);
        for (int i = 0; i < appliedList.size(); i++) {
            try {
                UUID id = UUID.fromString(appliedList.getString(i));
                data.appliedConsequences.addLast(id);
                data.appliedConsequenceSet.add(id);
            } catch (IllegalArgumentException ignored) {
            }
        }

        ListTag histList = root.getList("MatchHistory", Tag.TAG_COMPOUND);
        for (int i = 0; i < histList.size(); i++) {
            CompoundTag ht = histList.getCompound(i);
            if (!ht.hasUUID("MatchId")) continue;
            data.matchHistory.record(new MatchHistoryBuffer.Summary(
                    ht.getUUID("MatchId"), ht.getString("GameId"),
                    readStringList(ht.getList("Names", Tag.TAG_STRING)),
                    ht.getString("OutcomeText"), ht.getInt("MovesOrRounds"), ht.getLong("CompletedTick")));
        }

        ListTag markerList = root.getList("Markers", Tag.TAG_COMPOUND);
        for (int i = 0; i < markerList.size(); i++) {
            CompoundTag mt = markerList.getCompound(i);
            PersistedMarker pm = new PersistedMarker(
                    mt.getString("Dim"), mt.getInt("X"), mt.getInt("Y"), mt.getInt("Z"),
                    mt.getString("Type"), mt.getString("Label"), mt.getInt("Radius"));
            data.markers.put(markerKey(pm.dimensionId(), pm.x(), pm.y(), pm.z()), pm);
        }

        return data;
    }

    public static String markerKey(String dim, int x, int y, int z) {
        return dim + "@" + x + "," + y + "," + z;
    }

    private static ListTag writeUuidList(java.util.Collection<UUID> ids) {
        ListTag list = new ListTag();
        for (UUID id : ids) list.add(StringTag.valueOf(id.toString()));
        return list;
    }

    private static List<UUID> readUuidList(ListTag list) {
        List<UUID> out = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            try {
                out.add(UUID.fromString(list.getString(i)));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return out;
    }

    private static ListTag writeStringList(List<String> items) {
        ListTag list = new ListTag();
        for (String s : items) list.add(StringTag.valueOf(s));
        return list;
    }

    private static List<String> readStringList(ListTag list) {
        List<String> out = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) out.add(list.getString(i));
        return out;
    }

    private static CompoundTag writeLocation(LocationAnchorSnapshot loc) {
        CompoundTag tag = new CompoundTag();
        tag.putString("Dim", loc.dimensionId());
        tag.putInt("X", loc.x());
        tag.putInt("Y", loc.y());
        tag.putInt("Z", loc.z());
        tag.putString("Type", loc.locationType());
        tag.putString("Block", loc.blockKind());
        tag.putString("Name", loc.displayName());
        tag.putString("Settlement", loc.settlementId());
        return tag;
    }

    private static LocationAnchorSnapshot readLocation(CompoundTag tag) {
        return new LocationAnchorSnapshot(
                tag.getString("Dim"), tag.getInt("X"), tag.getInt("Y"), tag.getInt("Z"),
                tag.getString("Type"), tag.getString("Block"), List.of(),
                tag.getString("Name"), tag.getString("Settlement"));
    }

    private static CompoundTag writeAnchor(PersistedBoardAnchor anchor) {
        CompoundTag tag = new CompoundTag();
        tag.putString("Dim", anchor.dimensionId());
        tag.putInt("X", anchor.x());
        tag.putInt("Y", anchor.y());
        tag.putInt("Z", anchor.z());
        return tag;
    }

    private static PersistedBoardAnchor readAnchor(CompoundTag tag) {
        return new PersistedBoardAnchor(tag.getString("Dim"), tag.getInt("X"), tag.getInt("Y"), tag.getInt("Z"));
    }
}
