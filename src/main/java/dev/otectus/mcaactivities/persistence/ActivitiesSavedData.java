package dev.otectus.mcaactivities.persistence;

import dev.otectus.mcaactivities.core.game.GameEndReason;
import dev.otectus.mcaactivities.core.game.GameStatus;
import dev.otectus.mcaactivities.core.game.MatchHistoryBuffer;
import dev.otectus.mcaactivities.core.game.NpcGameProfile;
import dev.otectus.mcaactivities.core.game.TabletopGameId;
import dev.otectus.mcaactivities.core.game.chess.ChessMatchState;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessDifficulty;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
 * Overworld-scoped persistent storage for MCA: Activities (Schema v2 with conservative 0.1.0 migration).
 * Enforces schema versioning, bounded caches, durable match metadata/deduplication, and safe recovery.
 */
public final class ActivitiesSavedData extends SavedData {
    private static final Logger LOG = LoggerFactory.getLogger("McaActivities/SavedData");
    public static final String DATA_NAME = "mcaactivities_world_data";
    public static final int SCHEMA_VERSION = 2;
    private static final int MAX_APPLIED_CONSEQUENCES = 512;
    private static final int MAX_SETTLED_MATCHES = 512;
    private static final int MAX_EXPERIENCES = 256;
    private static final int MAX_TERMINAL_MATCH_RETENTION = 24;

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

    /**
     * Durable runtime metadata per tabletop match (Schema v2): board ownership fingerprint/generation,
     * linked activity, difficulty/style/seed, pending animations/promotions, paired chess clock state,
     * pause/timeout remaining, and completion/reward deduplication markers.
     */
    public static final class PersistedMatchMetadata {
        public UUID matchId;
        public String gameId = "";
        public String bridgeId = "";
        public String blockFingerprint = "";
        public long generation = 1L;
        public UUID activityId;
        public UUID ownerId;
        public String difficultyName = ChessDifficulty.CASUAL.name();
        public long styleSeed = 0L;
        public boolean practiceMatch = false;
        public boolean customSetup = false;
        public boolean assembled = false;
        public boolean paused = false;
        public long pauseExpiresTick = 0L;
        public long timeoutRemainingTicks = 6000L;
        public int activeTicksElapsed = 0;

        // Pending timed animation (e.g. TTC chess piece animation in flight across restart)
        public boolean hasPendingAnim = false;
        public int pendingAnimFrom = -1;
        public int pendingAnimTo = -1;
        public char pendingAnimPromo = '\0';
        public String pendingAnimPreState = "";
        public String pendingAnimPostState = "";
        public long pendingAnimDeadlineMs = 0L;

        // Pending human promotion choice (in-world or GUI)
        public boolean hasPendingHumanPromo = false;
        public int pendingPromoFrom = -1;
        public int pendingPromoTo = -1;

        // Optional paired chess clock
        public boolean clockPaired = false;
        public String clockDim = "";
        public int clockX = 0;
        public int clockY = 0;
        public int clockZ = 0;
        public boolean whiteOnLeftClock = true;
        public long whiteClockMs = 0L;
        public long blackClockMs = 0L;
        public boolean clockMissing = false;

        // Durable completion / reward deduplication
        public UUID resultId;
        public boolean settlementApplied = false;
        public boolean historyRecorded = false;

        public PersistedMatchMetadata(UUID matchId, String gameId) {
            this.matchId = matchId;
            this.gameId = gameId == null ? "" : gameId;
        }
    }

    private final Map<UUID, NpcPreferenceProfile> preferences = new LinkedHashMap<>();
    private final Map<UUID, NpcGameProfile> npcGameProfiles = new LinkedHashMap<>();
    private final Map<UUID, InvitationRecord> invitations = new LinkedHashMap<>();
    private final Map<UUID, ActivityInstanceState> activities = new LinkedHashMap<>();
    private final Map<UUID, ChessMatchState> chessMatches = new LinkedHashMap<>();
    private final Map<UUID, TavernDiceMatchState> diceMatches = new LinkedHashMap<>();
    private final Map<UUID, ConnectFourMatchState> connectFourMatches = new LinkedHashMap<>();
    private final Map<UUID, TicTacToeMatchState> ticTacToeMatches = new LinkedHashMap<>();
    private final Map<UUID, PersistedBoardAnchor> matchAnchors = new LinkedHashMap<>();
    private final Map<UUID, PersistedMatchMetadata> matchMeta = new LinkedHashMap<>();
    private final Map<String, Integer> pairDailyCounts = new HashMap<>();
    private final Map<String, Long> pairCooldowns = new HashMap<>();
    private final Map<UUID, Long> npcInviteCooldowns = new HashMap<>();
    private final Map<UUID, long[]> npcFishingWindow = new HashMap<>(); // [hourBucket, count]
    private final Deque<UUID> appliedConsequences = new ArrayDeque<>();
    private final Set<UUID> appliedConsequenceSet = new LinkedHashSet<>();
    private final Deque<UUID> settledMatches = new ArrayDeque<>();
    private final Set<UUID> settledMatchSet = new LinkedHashSet<>();
    private final List<StandaloneExperienceRecord> experiences = new ArrayList<>();
    private final MatchHistoryBuffer matchHistory = new MatchHistoryBuffer(64);
    private final Map<String, PersistedMarker> markers = new LinkedHashMap<>();
    private final List<String> loadDiagnostics = new ArrayList<>();
    private int loadedSchemaVersion = SCHEMA_VERSION;

    public static ActivitiesSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(ActivitiesSavedData::new, ActivitiesSavedData::load),
                DATA_NAME);
    }

    public Map<UUID, NpcPreferenceProfile> preferences() { return preferences; }
    public Map<UUID, NpcGameProfile> npcGameProfiles() { return npcGameProfiles; }
    public Map<UUID, InvitationRecord> invitations() { return invitations; }
    public Map<UUID, ActivityInstanceState> activities() { return activities; }
    public Map<UUID, ChessMatchState> chessMatches() { return chessMatches; }
    public Map<UUID, TavernDiceMatchState> diceMatches() { return diceMatches; }
    public Map<UUID, ConnectFourMatchState> connectFourMatches() { return connectFourMatches; }
    public Map<UUID, TicTacToeMatchState> ticTacToeMatches() { return ticTacToeMatches; }
    public Map<UUID, PersistedBoardAnchor> matchAnchors() { return matchAnchors; }
    public Map<UUID, PersistedMatchMetadata> matchMeta() { return matchMeta; }
    public Map<String, Integer> pairDailyCounts() { return pairDailyCounts; }
    public Map<String, Long> pairCooldowns() { return pairCooldowns; }
    public Map<UUID, Long> npcInviteCooldowns() { return npcInviteCooldowns; }
    public Map<UUID, long[]> npcFishingWindow() { return npcFishingWindow; }
    public List<StandaloneExperienceRecord> experiences() { return experiences; }
    public MatchHistoryBuffer matchHistory() { return matchHistory; }
    public Map<String, PersistedMarker> markers() { return markers; }
    public List<String> loadDiagnostics() { return loadDiagnostics; }
    public int loadedSchemaVersion() { return loadedSchemaVersion; }

    public NpcGameProfile getOrCreateNpcGameProfile(UUID npcId) {
        return npcGameProfiles.computeIfAbsent(npcId, NpcGameProfile::new);
    }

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

    public boolean isMatchSettled(UUID matchId) {
        return matchId != null && settledMatchSet.contains(matchId);
    }

    public boolean markMatchSettled(UUID matchId) {
        if (matchId == null || settledMatchSet.contains(matchId)) {
            return false;
        }
        while (settledMatches.size() >= MAX_SETTLED_MATCHES) {
            UUID oldest = settledMatches.removeFirst();
            settledMatchSet.remove(oldest);
        }
        settledMatches.addLast(matchId);
        settledMatchSet.add(matchId);
        setDirty();
        return true;
    }

    public void pruneTerminalMatches() {
        pruneTerminalMatches(Set.of());
    }

    public void pruneTerminalMatches(Set<UUID> keepMatchIds) {
        Set<UUID> keep = keepMatchIds == null ? Set.of() : keepMatchIds;
        pruneMap(chessMatches, m -> m.getStatus().isTerminal(), keep);
        pruneMap(diceMatches, d -> d.getStatus().isTerminal(), keep);
        pruneMap(connectFourMatches, c -> c.getStatus().isTerminal(), keep);
        pruneMap(ticTacToeMatches, t -> t.getStatus().isTerminal(), keep);
        matchAnchors.keySet().removeIf(id -> !hasAnyMatch(id));
        matchMeta.keySet().removeIf(id -> !hasAnyMatch(id));
    }

    private boolean hasAnyMatch(UUID id) {
        return chessMatches.containsKey(id) || diceMatches.containsKey(id)
                || connectFourMatches.containsKey(id) || ticTacToeMatches.containsKey(id);
    }

    private <T> void pruneMap(Map<UUID, T> map, java.util.function.Predicate<T> isTerminal, Set<UUID> keep) {
        List<UUID> removable = new ArrayList<>();
        List<UUID> retainedTerminal = new ArrayList<>();
        for (var e : map.entrySet()) {
            if (isTerminal.test(e.getValue())) {
                if (keep.contains(e.getKey())) {
                    retainedTerminal.add(e.getKey());
                } else {
                    removable.add(e.getKey());
                }
            }
        }
        // Evict all terminal matches no longer needed for rematch (MA-017)
        for (UUID id : removable) {
            map.remove(id);
            matchAnchors.remove(id);
            matchMeta.remove(id);
        }
        // Still enforce hard cap on kept terminal matches
        int overflow = retainedTerminal.size() - MAX_TERMINAL_MATCH_RETENTION;
        for (int i = 0; i < overflow; i++) {
            UUID id = retainedTerminal.get(i);
            map.remove(id);
            matchAnchors.remove(id);
            matchMeta.remove(id);
        }
    }

    public void addExperience(StandaloneExperienceRecord rec) {
        if (rec == null) return;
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
        pruneExpired(currentDay, currentTick, Set.of());
    }

    public void pruneExpired(long currentDay, long currentTick, Set<UUID> activeRematchIds) {
        String dayPrefix = currentDay + ":";
        String prevPrefix = Math.max(0L, currentDay - 1L) + ":";
        String daySuffix = ":d" + currentDay;
        String prevSuffix = ":d" + Math.max(0L, currentDay - 1L);
        pairDailyCounts.keySet().removeIf(k -> !k.startsWith(dayPrefix) && !k.startsWith(prevPrefix)
                && !k.endsWith(daySuffix) && !k.endsWith(prevSuffix));
        pairCooldowns.entrySet().removeIf(e -> e.getValue() <= currentTick);
        npcInviteCooldowns.entrySet().removeIf(e -> e.getValue() <= currentTick);
        long currentHourBucket = currentTick / 72000L;
        npcFishingWindow.entrySet().removeIf(e -> e.getValue() == null || e.getValue().length < 2
                || e.getValue()[0] < currentHourBucket);
        pruneTerminalMatches(activeRematchIds);
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        return save(root);
    }

    public CompoundTag save(CompoundTag root) {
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

        ListTag gameProfList = new ListTag();
        for (NpcGameProfile gp : npcGameProfiles.values()) {
            CompoundTag gpt = new CompoundTag();
            gpt.putUUID("NpcId", gp.getNpcId());
            ListTag gamesTag = new ListTag();
            for (var e : gp.gamesView().entrySet()) {
                CompoundTag gt = new CompoundTag();
                gt.putString("GameId", e.getKey());
                gt.putString("BaseTier", e.getValue().baseTier().name());
                gt.putInt("Xp", e.getValue().experience());
                gt.putInt("Played", e.getValue().gamesPlayed());
                gt.putInt("Wins", e.getValue().wins());
                gt.putInt("Draws", e.getValue().draws());
                gt.putInt("Losses", e.getValue().losses());
                gamesTag.add(gt);
            }
            gpt.put("Games", gamesTag);
            ListTag rivTag = new ListTag();
            for (var e : gp.rivalriesView().entrySet()) {
                CompoundTag rt = new CompoundTag();
                rt.putUUID("OppId", e.getKey());
                rt.putInt("NpcWins", e.getValue().npcWins());
                rt.putInt("OppWins", e.getValue().opponentWins());
                rt.putInt("Draws", e.getValue().draws());
                rt.putString("LastGame", e.getValue().lastGameId());
                rt.putString("LastOutcome", e.getValue().lastOutcome());
                rt.putLong("LastDay", e.getValue().lastWorldDay());
                rt.putInt("DayCount", e.getValue().rewardedGamesOnDay());
                rivTag.add(rt);
            }
            gpt.put("Rivalries", rivTag);
            gameProfList.add(gpt);
        }
        root.put("NpcGameProfiles", gameProfList);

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
                if (pr.getRole() == ParticipantRole.SPECTATOR) continue; // Keep spectators transient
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
            ct.putString("InitialFen", m.getInitialFen());
            ct.putBoolean("HistoryComplete", m.isHistoryComplete());
            ct.putBoolean("CustomSetup", m.isCustomSetup());
            ct.putBoolean("Practice", m.isPracticeMatch());
            ct.putBoolean("WhiteCastled", m.hasWhiteCastled());
            ct.putBoolean("BlackCastled", m.hasBlackCastled());
            ct.putString("Status", m.getStatus().name());
            ct.putString("EndReason", m.getEndReason().name());
            if (m.getWinnerId() != null) ct.putUUID("WinnerId", m.getWinnerId());
            if (m.getDrawOfferedBy() != null) ct.putUUID("DrawOfferBy", m.getDrawOfferedBy());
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
            if (c4.getStatus().isTerminal()) continue;
            CompoundTag t = new CompoundTag();
            t.putUUID("MatchId", c4.getMatchId());
            t.putUUID("P1Id", c4.getPlayerOneId());
            t.putString("P1Name", c4.getPlayerOneName());
            t.putBoolean("P1Npc", c4.isPlayerOneNpc());
            t.putUUID("P2Id", c4.getPlayerTwoId());
            t.putString("P2Name", c4.getPlayerTwoName());
            t.putBoolean("P2Npc", c4.isPlayerTwoNpc());
            t.putString("Board", c4.toTtcGameString());
            t.putString("InitialBoard", c4.getInitialBoard());
            t.putBoolean("CustomSetup", c4.isCustomSetup());
            t.putBoolean("Practice", c4.isPracticeMatch());
            t.putString("Status", c4.getStatus().name());
            t.putString("EndReason", c4.getEndReason().name());
            if (c4.getWinnerId() != null) t.putUUID("WinnerId", c4.getWinnerId());
            t.putInt("LastCol", c4.getLastColumn());
            t.putInt("LastRow", c4.getLastLandingRow());
            t.putLong("Revision", c4.getRevision());
            ListTag drops = new ListTag();
            for (int col : c4.getDropHistory()) drops.add(IntTag.valueOf(col));
            t.put("DropHistory", drops);
            PersistedBoardAnchor anchor = matchAnchors.get(c4.getMatchId());
            if (anchor != null) t.put("Anchor", writeAnchor(anchor));
            c4List.add(t);
        }
        root.put("ConnectFourMatches", c4List);

        ListTag tttList = new ListTag();
        for (TicTacToeMatchState ttt : ticTacToeMatches.values()) {
            if (ttt.getStatus().isTerminal()) continue;
            CompoundTag t = new CompoundTag();
            t.putUUID("MatchId", ttt.getMatchId());
            t.putUUID("P1Id", ttt.getPlayerOneId());
            t.putString("P1Name", ttt.getPlayerOneName());
            t.putBoolean("P1Npc", ttt.isPlayerOneNpc());
            t.putUUID("P2Id", ttt.getPlayerTwoId());
            t.putString("P2Name", ttt.getPlayerTwoName());
            t.putBoolean("P2Npc", ttt.isPlayerTwoNpc());
            t.putString("Board", ttt.toTtcGameString());
            t.putString("InitialBoard", ttt.getInitialBoard());
            t.putBoolean("CustomSetup", ttt.isCustomSetup());
            t.putBoolean("Practice", ttt.isPracticeMatch());
            t.putString("Status", ttt.getStatus().name());
            t.putString("EndReason", ttt.getEndReason().name());
            if (ttt.getWinnerId() != null) t.putUUID("WinnerId", ttt.getWinnerId());
            t.putInt("LastCell", ttt.getLastCell());
            t.putInt("MoveCount", ttt.getMoveCount());
            t.putLong("Revision", ttt.getRevision());
            ListTag moves = new ListTag();
            for (int c : ttt.getMoveHistory()) moves.add(IntTag.valueOf(c));
            t.put("MoveHistory", moves);
            PersistedBoardAnchor anchor = matchAnchors.get(ttt.getMatchId());
            if (anchor != null) t.put("Anchor", writeAnchor(anchor));
            tttList.add(t);
        }
        root.put("TicTacToeMatches", tttList);

        ListTag metaList = new ListTag();
        for (PersistedMatchMetadata meta : matchMeta.values()) {
            if (meta == null || meta.matchId == null || !hasAnyMatch(meta.matchId)) continue;
            metaList.add(writeMatchMeta(meta));
        }
        root.put("MatchMeta", metaList);

        CompoundTag dailyTag = new CompoundTag();
        pairDailyCounts.forEach(dailyTag::putInt);
        root.put("PairDailyCounts", dailyTag);

        CompoundTag coolTag = new CompoundTag();
        pairCooldowns.forEach(coolTag::putLong);
        root.put("PairCooldowns", coolTag);

        CompoundTag npcInviteCoolTag = new CompoundTag();
        npcInviteCooldowns.forEach((uid, until) -> npcInviteCoolTag.putLong(uid.toString(), until));
        root.put("NpcInviteCooldowns", npcInviteCoolTag);

        ListTag fishWindowList = new ListTag();
        for (var e : npcFishingWindow.entrySet()) {
            long[] bucket = e.getValue();
            if (bucket == null || bucket.length < 2) continue;
            CompoundTag ft = new CompoundTag();
            ft.putUUID("NpcId", e.getKey());
            ft.putLong("HourBucket", bucket[0]);
            ft.putLong("Count", bucket[1]);
            fishWindowList.add(ft);
        }
        root.put("NpcFishingWindow", fishWindowList);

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

        ListTag settledList = new ListTag();
        for (UUID id : settledMatches) settledList.add(StringTag.valueOf(id.toString()));
        root.put("SettledMatches", settledList);

        ListTag histList = new ListTag();
        for (MatchHistoryBuffer.Summary s : matchHistory.snapshot()) {
            CompoundTag ht = new CompoundTag();
            ht.putUUID("MatchId", s.matchId());
            ht.putString("GameId", s.gameId());
            ht.put("Names", writeStringList(s.participantNames()));
            ht.putString("OutcomeText", s.outcomeText());
            ht.putInt("MovesOrRounds", s.totalMovesOrRounds());
            ht.putLong("CompletedTick", s.completedTick());
            ht.putLong("ElapsedTicks", s.elapsedActiveTicks());
            ht.putString("SidesText", s.sidesText());
            ht.putString("EndReason", s.endReason());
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

    public static ActivitiesSavedData load(CompoundTag root, HolderLookup.Provider registries) {
        return load(root);
    }

    public static ActivitiesSavedData load(CompoundTag root) {
        ActivitiesSavedData data = new ActivitiesSavedData();
        data.loadedSchemaVersion = root.contains("SchemaVersion", Tag.TAG_INT) ? root.getInt("SchemaVersion") : 1;

        ListTag prefList = root.getList("NpcPreferences", Tag.TAG_COMPOUND);
        for (int i = 0; i < prefList.size(); i++) {
            try {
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
            } catch (Exception ex) {
                data.loadDiagnostics.add("Skipped corrupt NpcPreference[" + i + "]: " + ex.getMessage());
            }
        }

        ListTag gameProfList = root.getList("NpcGameProfiles", Tag.TAG_COMPOUND);
        for (int i = 0; i < gameProfList.size(); i++) {
            try {
                CompoundTag gpt = gameProfList.getCompound(i);
                if (!gpt.hasUUID("NpcId")) continue;
                NpcGameProfile gp = new NpcGameProfile(gpt.getUUID("NpcId"));
                ListTag gamesTag = gpt.getList("Games", Tag.TAG_COMPOUND);
                for (int j = 0; j < gamesTag.size(); j++) {
                    CompoundTag gt = gamesTag.getCompound(j);
                    String gid = gt.getString("GameId");
                    if (gid.isBlank()) continue;
                    ChessDifficulty tier = parseDifficulty(gt.getString("BaseTier"), ChessDifficulty.CASUAL);
                    NpcGameProfile.GameRecord rec = new NpcGameProfile.GameRecord(tier);
                    rec.restore(tier, gt.getInt("Xp"), gt.getInt("Played"), gt.getInt("Wins"), gt.getInt("Draws"), gt.getInt("Losses"));
                    gp.putGameRecord(gid, rec);
                }
                ListTag rivTag = gpt.getList("Rivalries", Tag.TAG_COMPOUND);
                for (int j = 0; j < rivTag.size(); j++) {
                    CompoundTag rt = rivTag.getCompound(j);
                    if (!rt.hasUUID("OppId")) continue;
                    var riv = gp.getOrCreateRivalry(rt.getUUID("OppId"));
                    if (riv != null) {
                        riv.restore(rt.getInt("NpcWins"), rt.getInt("OppWins"), rt.getInt("Draws"),
                                rt.getString("LastGame"), rt.getString("LastOutcome"),
                                rt.getLong("LastDay"), rt.getInt("DayCount"));
                    }
                }
                data.npcGameProfiles.put(gp.getNpcId(), gp);
            } catch (Exception ex) {
                data.loadDiagnostics.add("Skipped corrupt NpcGameProfile[" + i + "]: " + ex.getMessage());
            }
        }

        ListTag invList = root.getList("Invitations", Tag.TAG_COMPOUND);
        for (int i = 0; i < invList.size(); i++) {
            try {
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
            } catch (Exception ex) {
                data.loadDiagnostics.add("Skipped corrupt Invitation[" + i + "]: " + ex.getMessage());
            }
        }

        Map<UUID, UUID> matchToActivityFromAct = new HashMap<>();
        ListTag actList = root.getList("Activities", Tag.TAG_COMPOUND);
        for (int i = 0; i < actList.size(); i++) {
            try {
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
                if (at.hasUUID("GameMatchId")) {
                    UUID gmid = at.getUUID("GameMatchId");
                    act.setGameMatchId(gmid);
                    matchToActivityFromAct.put(gmid, act.getInstanceId());
                }
                if (at.contains("Location", Tag.TAG_COMPOUND)) act.setLocation(readLocation(at.getCompound("Location")));
                ListTag partList = at.getList("Participants", Tag.TAG_COMPOUND);
                for (int j = 0; j < partList.size(); j++) {
                    CompoundTag prt = partList.getCompound(j);
                    if (!prt.hasUUID("Id")) continue;
                    ParticipantRole role = ParticipantRole.valueOf(prt.getString("Role"));
                    if (role == ParticipantRole.SPECTATOR) continue; // Keep spectators transient
                    ActivityParticipantRecord pr = new ActivityParticipantRecord(
                            prt.getUUID("Id"), prt.getBoolean("Npc"), prt.getString("Name"),
                            role, ParticipantState.valueOf(prt.getString("State")),
                            prt.getLong("JoinedTick"));
                    pr.setActiveTicks(prt.getInt("ActiveTicks"));
                    pr.addContribution(prt.getDouble("Contribution"));
                    act.putParticipant(pr);
                }
                if (policy == PersistencePolicy.RESUME && act.getLifecycleState() != ActivityLifecycleState.CLOSED) {
                    data.activities.put(act.getInstanceId(), act);
                }
            } catch (Exception ex) {
                data.loadDiagnostics.add("Skipped corrupt Activity[" + i + "]: " + ex.getMessage());
            }
        }

        // Load MatchMeta first so migrated matches can attach to it
        ListTag metaList = root.getList("MatchMeta", Tag.TAG_COMPOUND);
        for (int i = 0; i < metaList.size(); i++) {
            try {
                PersistedMatchMetadata meta = readMatchMeta(metaList.getCompound(i));
                if (meta != null && meta.matchId != null) {
                    data.matchMeta.put(meta.matchId, meta);
                }
            } catch (Exception ex) {
                data.loadDiagnostics.add("Skipped corrupt MatchMeta[" + i + "]: " + ex.getMessage());
            }
        }

        ListTag chessList = root.getList("ChessMatches", Tag.TAG_COMPOUND);
        for (int i = 0; i < chessList.size(); i++) {
            try {
                CompoundTag ct = chessList.getCompound(i);
                if (!ct.hasUUID("MatchId") || !ct.hasUUID("WhiteId") || !ct.hasUUID("BlackId")) continue;
                String fen = ct.getString("Fen");
                ChessPosition.AdoptionValidation check = ChessPosition.validateForAdoption(fen);
                if (!check.valid() && !ct.getString("Status").equals(GameStatus.COMPLETED.name())) {
                    data.loadDiagnostics.add("Rejected invalid chess FEN for match " + ct.getUUID("MatchId") + ": " + check.errorKey());
                    continue;
                }
                ChessPosition pos = ChessPosition.fromFen(fen);
                String initialFen = ct.contains("InitialFen", Tag.TAG_STRING) && !ct.getString("InitialFen").isBlank()
                        ? ct.getString("InitialFen")
                        : ChessPosition.START_FEN;
                String whiteName = ct.getString("WhiteName");
                String blackName = ct.getString("BlackName");
                boolean syntheticPractice = ct.contains("Practice")
                        ? ct.getBoolean("Practice")
                        : isLegacyPracticeName(whiteName, blackName);
                boolean customSetup = ct.contains("CustomSetup")
                        ? ct.getBoolean("CustomSetup")
                        : !ChessPosition.START_FEN.equals(initialFen);

                ChessMatchState m = new ChessMatchState(
                        ct.getUUID("MatchId"),
                        ct.getUUID("WhiteId"), whiteName, ct.getBoolean("WhiteNpc"),
                        ct.getUUID("BlackId"), blackName, ct.getBoolean("BlackNpc"),
                        pos);
                m.setCustomSetup(customSetup);
                m.setPracticeMatch(syntheticPractice);
                m.restoreHistoryAndRepetition(
                        initialFen,
                        readStringList(ct.getList("UciHistory", Tag.TAG_STRING)),
                        readStringList(ct.getList("SanHistory", Tag.TAG_STRING)),
                        GameStatus.valueOf(ct.getString("Status")),
                        GameEndReason.valueOf(ct.getString("EndReason")),
                        ct.hasUUID("WinnerId") ? ct.getUUID("WinnerId") : null,
                        ct.getInt("LastFrom"), ct.getInt("LastTo"), ct.getLong("Revision"),
                        ct.hasUUID("DrawOfferBy") ? ct.getUUID("DrawOfferBy") : null);
                if (ct.contains("WhiteCastled") || ct.contains("BlackCastled")) {
                    m.setCastledFlags(ct.getBoolean("WhiteCastled"), ct.getBoolean("BlackCastled"));
                }
                if (!m.getStatus().isTerminal()) {
                    data.chessMatches.put(m.getMatchId(), m);
                    if (ct.contains("Anchor", Tag.TAG_COMPOUND)) {
                        data.matchAnchors.put(m.getMatchId(), readAnchor(ct.getCompound("Anchor")));
                    }
                    ensureMigratedMeta(data, m.getMatchId(), TabletopGameId.CHESS, matchToActivityFromAct,
                            syntheticPractice, customSetup);
                }
            } catch (Exception ex) {
                data.loadDiagnostics.add("Isolated corrupt ChessMatch[" + i + "]: " + ex.getMessage());
            }
        }

        ListTag diceList = root.getList("DiceMatches", Tag.TAG_COMPOUND);
        for (int i = 0; i < diceList.size(); i++) {
            try {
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
                    GameStatus st = dt.contains("Status") ? GameStatus.valueOf(dt.getString("Status")) : GameStatus.ACTIVE;
                    GameEndReason er = dt.contains("EndReason") ? GameEndReason.valueOf(dt.getString("EndReason")) : GameEndReason.NONE;
                    TavernDiceMatchState.TurnPhase phase = dt.contains("TurnPhase")
                            ? TavernDiceMatchState.TurnPhase.valueOf(dt.getString("TurnPhase"))
                            : TavernDiceMatchState.TurnPhase.AWAITING_INITIAL_ROLL;
                    d.restoreMatchProgress(st, er, dt.hasUUID("WinnerId") ? dt.getUUID("WinnerId") : null,
                            dt.getInt("Round"), dt.getInt("SeatIndex"), phase,
                            dt.getInt("DieA"), dt.getInt("DieB"),
                            dt.getBoolean("Rerolled"), dt.getBoolean("TieBreaker"), dt.getLong("Revision"));
                    if (!d.getStatus().isTerminal()) {
                        data.diceMatches.put(d.getMatchId(), d);
                        if (dt.contains("Anchor", Tag.TAG_COMPOUND)) {
                            data.matchAnchors.put(d.getMatchId(), readAnchor(dt.getCompound("Anchor")));
                        }
                        ensureMigratedMeta(data, d.getMatchId(), TabletopGameId.TAVERN_DICE, matchToActivityFromAct, false, false);
                    }
                }
            } catch (Exception ex) {
                data.loadDiagnostics.add("Isolated corrupt DiceMatch[" + i + "]: " + ex.getMessage());
            }
        }

        ListTag c4List = root.getList("ConnectFourMatches", Tag.TAG_COMPOUND);
        for (int i = 0; i < c4List.size(); i++) {
            try {
                CompoundTag ct = c4List.getCompound(i);
                if (!ct.hasUUID("MatchId") || !ct.hasUUID("P1Id") || !ct.hasUUID("P2Id")) continue;
                String boardStr = ct.getString("Board");
                var validation = ConnectFourMatchState.validateBoardSnapshot(boardStr);
                if (!validation.valid()) {
                    data.loadDiagnostics.add("Rejected invalid ConnectFour board for match " + ct.getUUID("MatchId") + ": " + validation.reasonKey());
                    continue;
                }
                String p1Name = ct.getString("P1Name");
                String p2Name = ct.getString("P2Name");
                boolean syntheticPractice = ct.contains("Practice")
                        ? ct.getBoolean("Practice")
                        : isLegacyPracticeName(p1Name, p2Name);
                boolean customSetup = ct.getBoolean("CustomSetup");

                ConnectFourMatchState c4 = new ConnectFourMatchState(
                        ct.getUUID("MatchId"),
                        ct.getUUID("P1Id"), p1Name, ct.getBoolean("P1Npc"),
                        ct.getUUID("P2Id"), p2Name, ct.getBoolean("P2Npc"));
                c4.setPracticeMatch(syntheticPractice);
                c4.setCustomSetup(customSetup);
                String savedInitBoard = ct.contains("InitialBoard", Tag.TAG_STRING)
                        ? ct.getString("InitialBoard") : ConnectFourMatchState.EMPTY_TTC_GAME;
                List<Integer> drops = readIntList(ct.getList("DropHistory", Tag.TAG_INT));
                if (!drops.isEmpty() && !customSetup) {
                    if (!c4.replayDropsFromEmpty(drops) || !c4.toTtcGameString().equals(boardStr)) {
                        c4.loadFromTtcColumns(boardStr.split("/"));
                    }
                } else {
                    c4.loadFromTtcColumns(boardStr.split("/"));
                }
                c4.restoreMatchProgress(
                        ct.contains("Status") ? GameStatus.valueOf(ct.getString("Status")) : GameStatus.ACTIVE,
                        ct.contains("EndReason") ? GameEndReason.valueOf(ct.getString("EndReason")) : GameEndReason.NONE,
                        ct.hasUUID("WinnerId") ? ct.getUUID("WinnerId") : null,
                        ct.contains("LastCol") ? ct.getInt("LastCol") : -1,
                        ct.contains("LastRow") ? ct.getInt("LastRow") : -1,
                        ct.getLong("Revision"),
                        savedInitBoard,
                        drops);
                if (!c4.getStatus().isTerminal()) {
                    data.connectFourMatches.put(c4.getMatchId(), c4);
                    if (ct.contains("Anchor", Tag.TAG_COMPOUND)) {
                        data.matchAnchors.put(c4.getMatchId(), readAnchor(ct.getCompound("Anchor")));
                    }
                    ensureMigratedMeta(data, c4.getMatchId(), TabletopGameId.CONNECT_FOUR, matchToActivityFromAct,
                            syntheticPractice, customSetup);
                }
            } catch (Exception ex) {
                data.loadDiagnostics.add("Isolated corrupt ConnectFourMatch[" + i + "]: " + ex.getMessage());
            }
        }

        ListTag tttList = root.getList("TicTacToeMatches", Tag.TAG_COMPOUND);
        for (int i = 0; i < tttList.size(); i++) {
            try {
                CompoundTag tt = tttList.getCompound(i);
                if (!tt.hasUUID("MatchId") || !tt.hasUUID("P1Id") || !tt.hasUUID("P2Id")) continue;
                String boardStr = tt.getString("Board");
                var validation = TicTacToeMatchState.validateBoardSnapshot(boardStr);
                if (!validation.valid()) {
                    data.loadDiagnostics.add("Rejected invalid TicTacToe board for match " + tt.getUUID("MatchId") + ": " + validation.reasonKey());
                    continue;
                }
                String p1Name = tt.getString("P1Name");
                String p2Name = tt.getString("P2Name");
                boolean syntheticPractice = tt.contains("Practice")
                        ? tt.getBoolean("Practice")
                        : isLegacyPracticeName(p1Name, p2Name);
                boolean customSetup = tt.getBoolean("CustomSetup");

                TicTacToeMatchState ttt = new TicTacToeMatchState(
                        tt.getUUID("MatchId"),
                        tt.getUUID("P1Id"), p1Name, tt.getBoolean("P1Npc"),
                        tt.getUUID("P2Id"), p2Name, tt.getBoolean("P2Npc"));
                ttt.setPracticeMatch(syntheticPractice);
                ttt.setCustomSetup(customSetup);
                String savedInitBoard = tt.contains("InitialBoard", Tag.TAG_STRING)
                        ? tt.getString("InitialBoard") : TicTacToeMatchState.EMPTY_TTC_GAME;
                ttt.loadFromTtcGameString(boardStr);
                List<Integer> moves = readIntList(tt.getList("MoveHistory", Tag.TAG_INT));
                ttt.restoreMatchProgress(
                        tt.contains("Status") ? GameStatus.valueOf(tt.getString("Status")) : GameStatus.ACTIVE,
                        tt.contains("EndReason") ? GameEndReason.valueOf(tt.getString("EndReason")) : GameEndReason.NONE,
                        tt.hasUUID("WinnerId") ? tt.getUUID("WinnerId") : null,
                        tt.contains("LastCell") ? tt.getInt("LastCell") : -1,
                        tt.getLong("Revision"),
                        savedInitBoard,
                        moves);
                if (!ttt.getStatus().isTerminal()) {
                    data.ticTacToeMatches.put(ttt.getMatchId(), ttt);
                    if (tt.contains("Anchor", Tag.TAG_COMPOUND)) {
                        data.matchAnchors.put(ttt.getMatchId(), readAnchor(tt.getCompound("Anchor")));
                    }
                    ensureMigratedMeta(data, ttt.getMatchId(), TabletopGameId.TIC_TAC_TOE, matchToActivityFromAct,
                            syntheticPractice, customSetup);
                }
            } catch (Exception ex) {
                data.loadDiagnostics.add("Isolated corrupt TicTacToeMatch[" + i + "]: " + ex.getMessage());
            }
        }

        CompoundTag dailyTag = root.getCompound("PairDailyCounts");
        for (String k : dailyTag.getAllKeys()) data.pairDailyCounts.put(k, dailyTag.getInt(k));

        CompoundTag coolTag = root.getCompound("PairCooldowns");
        for (String k : coolTag.getAllKeys()) data.pairCooldowns.put(k, coolTag.getLong(k));

        CompoundTag npcInviteCoolTag = root.getCompound("NpcInviteCooldowns");
        for (String k : npcInviteCoolTag.getAllKeys()) {
            try {
                data.npcInviteCooldowns.put(UUID.fromString(k), npcInviteCoolTag.getLong(k));
            } catch (IllegalArgumentException ignored) {
            }
        }

        ListTag fishWindowList = root.getList("NpcFishingWindow", Tag.TAG_COMPOUND);
        for (int i = 0; i < fishWindowList.size(); i++) {
            CompoundTag ft = fishWindowList.getCompound(i);
            if (!ft.hasUUID("NpcId")) continue;
            data.npcFishingWindow.put(ft.getUUID("NpcId"), new long[]{ft.getLong("HourBucket"), ft.getLong("Count")});
        }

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

        ListTag settledList = root.getList("SettledMatches", Tag.TAG_STRING);
        for (int i = 0; i < settledList.size(); i++) {
            try {
                UUID id = UUID.fromString(settledList.getString(i));
                data.settledMatches.addLast(id);
                data.settledMatchSet.add(id);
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
                    ht.getString("OutcomeText"), ht.getInt("MovesOrRounds"), ht.getLong("CompletedTick"),
                    ht.getLong("ElapsedTicks"), ht.getString("SidesText"), ht.getString("EndReason")));
        }

        ListTag markerList = root.getList("Markers", Tag.TAG_COMPOUND);
        for (int i = 0; i < markerList.size(); i++) {
            CompoundTag mt = markerList.getCompound(i);
            PersistedMarker pm = new PersistedMarker(
                    mt.getString("Dim"), mt.getInt("X"), mt.getInt("Y"), mt.getInt("Z"),
                    mt.getString("Type"), mt.getString("Label"), mt.getInt("Radius"));
            data.markers.put(markerKey(pm.dimensionId(), pm.x(), pm.y(), pm.z()), pm);
        }

        if (!data.loadDiagnostics.isEmpty()) {
            LOG.warn("ActivitiesSavedData loaded schema v{} with {} diagnostic note(s): {}",
                    data.loadedSchemaVersion, data.loadDiagnostics.size(), data.loadDiagnostics);
        }
        return data;
    }

    private static void ensureMigratedMeta(ActivitiesSavedData data, UUID matchId, String gameId,
                                           Map<UUID, UUID> matchToActivity, boolean practice, boolean customSetup) {
        PersistedMatchMetadata meta = data.matchMeta.computeIfAbsent(matchId,
                id -> new PersistedMatchMetadata(id, gameId));
        if (meta.gameId == null || meta.gameId.isBlank()) meta.gameId = gameId;
        if (meta.activityId == null && matchToActivity.containsKey(matchId)) {
            meta.activityId = matchToActivity.get(matchId);
        }
        if (practice) meta.practiceMatch = true;
        if (customSetup) meta.customSetup = true;
    }

    private static boolean isLegacyPracticeName(String a, String b) {
        return "Practice Partner".equalsIgnoreCase(a) || "Practice Partner".equalsIgnoreCase(b)
                || "Challenger".equalsIgnoreCase(a) || "Challenger".equalsIgnoreCase(b);
    }

    private static ChessDifficulty parseDifficulty(String raw, ChessDifficulty fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return ChessDifficulty.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }

    private static CompoundTag writeMatchMeta(PersistedMatchMetadata m) {
        CompoundTag t = new CompoundTag();
        t.putUUID("MatchId", m.matchId);
        t.putString("GameId", m.gameId == null ? "" : m.gameId);
        t.putString("BridgeId", m.bridgeId == null ? "" : m.bridgeId);
        t.putString("Fingerprint", m.blockFingerprint == null ? "" : m.blockFingerprint);
        t.putLong("Generation", m.generation);
        if (m.activityId != null) t.putUUID("ActivityId", m.activityId);
        if (m.ownerId != null) t.putUUID("OwnerId", m.ownerId);
        t.putString("Difficulty", m.difficultyName == null ? ChessDifficulty.CASUAL.name() : m.difficultyName);
        t.putLong("StyleSeed", m.styleSeed);
        t.putBoolean("Practice", m.practiceMatch);
        t.putBoolean("CustomSetup", m.customSetup);
        t.putBoolean("Assembled", m.assembled);
        t.putBoolean("Paused", m.paused);
        t.putLong("PauseExpires", m.pauseExpiresTick);
        t.putLong("TimeoutRem", m.timeoutRemainingTicks);
        t.putInt("ActiveTicks", m.activeTicksElapsed);
        t.putBoolean("HasPendingAnim", m.hasPendingAnim);
        if (m.hasPendingAnim) {
            t.putInt("AnimFrom", m.pendingAnimFrom);
            t.putInt("AnimTo", m.pendingAnimTo);
            t.putInt("AnimPromo", m.pendingAnimPromo);
            t.putString("AnimPre", m.pendingAnimPreState == null ? "" : m.pendingAnimPreState);
            t.putString("AnimPost", m.pendingAnimPostState == null ? "" : m.pendingAnimPostState);
            t.putLong("AnimDeadline", m.pendingAnimDeadlineMs);
        }
        t.putBoolean("HasPendingPromo", m.hasPendingHumanPromo);
        if (m.hasPendingHumanPromo) {
            t.putInt("PromoFrom", m.pendingPromoFrom);
            t.putInt("PromoTo", m.pendingPromoTo);
        }
        t.putBoolean("ClockPaired", m.clockPaired);
        if (m.clockPaired) {
            t.putString("ClockDim", m.clockDim == null ? "" : m.clockDim);
            t.putInt("ClockX", m.clockX);
            t.putInt("ClockY", m.clockY);
            t.putInt("ClockZ", m.clockZ);
            t.putBoolean("WhiteOnLeft", m.whiteOnLeftClock);
            t.putLong("WhiteClockMs", m.whiteClockMs);
            t.putLong("BlackClockMs", m.blackClockMs);
            t.putBoolean("ClockMissing", m.clockMissing);
        }
        if (m.resultId != null) t.putUUID("ResultId", m.resultId);
        t.putBoolean("Settled", m.settlementApplied);
        t.putBoolean("HistoryRec", m.historyRecorded);
        return t;
    }

    private static PersistedMatchMetadata readMatchMeta(CompoundTag t) {
        if (!t.hasUUID("MatchId")) return null;
        PersistedMatchMetadata m = new PersistedMatchMetadata(t.getUUID("MatchId"), t.getString("GameId"));
        m.bridgeId = t.getString("BridgeId");
        m.blockFingerprint = t.getString("Fingerprint");
        m.generation = Math.max(1L, t.getLong("Generation"));
        if (t.hasUUID("ActivityId")) m.activityId = t.getUUID("ActivityId");
        if (t.hasUUID("OwnerId")) m.ownerId = t.getUUID("OwnerId");
        m.difficultyName = t.getString("Difficulty");
        m.styleSeed = t.getLong("StyleSeed");
        m.practiceMatch = t.getBoolean("Practice");
        m.customSetup = t.getBoolean("CustomSetup");
        m.assembled = t.getBoolean("Assembled");
        m.paused = t.getBoolean("Paused");
        m.pauseExpiresTick = t.getLong("PauseExpires");
        m.timeoutRemainingTicks = t.contains("TimeoutRem") ? t.getLong("TimeoutRem") : 6000L;
        m.activeTicksElapsed = t.getInt("ActiveTicks");
        m.hasPendingAnim = t.getBoolean("HasPendingAnim");
        if (m.hasPendingAnim) {
            m.pendingAnimFrom = t.getInt("AnimFrom");
            m.pendingAnimTo = t.getInt("AnimTo");
            m.pendingAnimPromo = (char) t.getInt("AnimPromo");
            m.pendingAnimPreState = t.getString("AnimPre");
            m.pendingAnimPostState = t.getString("AnimPost");
            m.pendingAnimDeadlineMs = t.getLong("AnimDeadline");
        }
        m.hasPendingHumanPromo = t.getBoolean("HasPendingPromo");
        if (m.hasPendingHumanPromo) {
            m.pendingPromoFrom = t.getInt("PromoFrom");
            m.pendingPromoTo = t.getInt("PromoTo");
        }
        m.clockPaired = t.getBoolean("ClockPaired");
        if (m.clockPaired) {
            m.clockDim = t.getString("ClockDim");
            m.clockX = t.getInt("ClockX");
            m.clockY = t.getInt("ClockY");
            m.clockZ = t.getInt("ClockZ");
            m.whiteOnLeftClock = t.getBoolean("WhiteOnLeft");
            m.whiteClockMs = t.getLong("WhiteClockMs");
            m.blackClockMs = t.getLong("BlackClockMs");
            m.clockMissing = t.getBoolean("ClockMissing");
        }
        if (t.hasUUID("ResultId")) m.resultId = t.getUUID("ResultId");
        m.settlementApplied = t.getBoolean("Settled");
        m.historyRecorded = t.getBoolean("HistoryRec");
        return m;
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

    private static List<Integer> readIntList(ListTag list) {
        List<Integer> out = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) out.add(list.getInt(i));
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
