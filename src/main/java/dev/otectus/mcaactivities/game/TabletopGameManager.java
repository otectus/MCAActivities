package dev.otectus.mcaactivities.game;

import dev.otectus.mcaactivities.activity.ActivityManager;
import dev.otectus.mcaactivities.activity.ActivityRegistryImpl;
import dev.otectus.mcaactivities.activity.ActivityServices;
import dev.otectus.mcaactivities.ai.ActivityNpcController;
import dev.otectus.mcaactivities.api.TabletopBoardBridge;
import dev.otectus.mcaactivities.block.entity.ChessboardBlockEntity;
import dev.otectus.mcaactivities.block.entity.GameTableBlockEntity;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.compat.tabletopcraft.TableTopCraftBoardBridge;
import dev.otectus.mcaactivities.compat.tabletopcraft.TableTopCraftGeometry;
import dev.otectus.mcaactivities.compat.tabletopcraft.TtcGuardRegistry;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.game.GameActionResult;
import dev.otectus.mcaactivities.core.game.GameEndReason;
import dev.otectus.mcaactivities.core.game.GameStatus;
import dev.otectus.mcaactivities.core.game.MatchHistoryBuffer;
import dev.otectus.mcaactivities.core.game.NpcGameProfile;
import dev.otectus.mcaactivities.core.game.StakesContract;
import dev.otectus.mcaactivities.core.game.TabletopGameId;
import dev.otectus.mcaactivities.core.game.chess.ChessMatchState;
import dev.otectus.mcaactivities.core.game.chess.ChessMove;
import dev.otectus.mcaactivities.core.game.chess.ChessMoveGenerator;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.chess.PieceColor;
import dev.otectus.mcaactivities.core.game.chess.PieceType;
import dev.otectus.mcaactivities.core.game.chess.Square;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessDifficulty;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessDrawPolicy;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessSearchEngine;
import dev.otectus.mcaactivities.core.game.dice.TavernDiceAi;
import dev.otectus.mcaactivities.core.game.dice.TavernDiceMatchState;
import dev.otectus.mcaactivities.core.game.ttc.ConnectFourAi;
import dev.otectus.mcaactivities.core.game.ttc.ConnectFourMatchState;
import dev.otectus.mcaactivities.core.game.ttc.TicTacToeAi;
import dev.otectus.mcaactivities.core.game.ttc.TicTacToeMatchState;
import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;
import dev.otectus.mcaactivities.core.lifecycle.ActivityInstanceState;
import dev.otectus.mcaactivities.core.lifecycle.ActivityParticipantRecord;
import dev.otectus.mcaactivities.core.lifecycle.InvitationEvaluator;
import dev.otectus.mcaactivities.core.lifecycle.LocationAnchorSnapshot;
import dev.otectus.mcaactivities.core.scheduling.PerformanceMetricsCollector;
import dev.otectus.mcaactivities.invitation.InvitationManager;
import dev.otectus.mcaactivities.location.LocationDiscoveryService;
import dev.otectus.mcaactivities.network.ActivitiesNetwork;
import dev.otectus.mcaactivities.network.packets.C2SBoardChallengePacket;
import dev.otectus.mcaactivities.network.packets.C2SChessActionPacket;
import dev.otectus.mcaactivities.network.packets.C2SDiceActionPacket;
import dev.otectus.mcaactivities.network.packets.C2STtcGameActionPacket;
import dev.otectus.mcaactivities.network.packets.S2CActivityHudSyncPacket;
import dev.otectus.mcaactivities.network.packets.S2CBoardReservationSyncPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenBoardChallengePacket;
import dev.otectus.mcaactivities.network.packets.S2COpenChessScreenPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenDiceScreenPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenTtcGameScreenPacket;
import dev.otectus.mcaactivities.persistence.ActivitiesSavedData;
import dev.otectus.mcaactivities.registry.ModBlocks;
import dev.otectus.mcaactivities.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unified server-authoritative coordinator for Chess, Connect Four, Tic-Tac-Toe, and Tavern Dice.
 *
 * <p>Owns:
 * <ul>
 *   <li>Atomic board/clock/actor ownership via {@link BoardReservationService}.</li>
 *   <li>Single transactional move pipeline across world clicks, optional GUI screens, and async AI.</li>
 *   <li>Dimension-accurate level resolution (supports {@code BlockPos.ZERO} and multi-dimension boards).</li>
 *   <li>Paired Table Top Craft chess clock millisecond countdown and recovery.</li>
 *   <li>Bounded priority off-thread AI worker pool ({@link AsyncGameWorker}) for Chess &amp; Connect Four.</li>
 *   <li>Centralized, deduplicated completion, progression, dialogue, rematch, and cleanup.</li>
 * </ul>
 */
public final class TabletopGameManager implements ActivityServices.GameStarter, TtcGuardRegistry.MutationGuard {
    private static final Logger LOG = LoggerFactory.getLogger("McaActivities/Games");
    private static final ResourceLocation CHESS_RL = new ResourceLocation(TabletopGameId.CHESS);
    private static final ResourceLocation C4_RL = new ResourceLocation(TabletopGameId.CONNECT_FOUR);
    private static final ResourceLocation TTT_RL = new ResourceLocation(TabletopGameId.TIC_TAC_TOE);
    private static final ResourceLocation DICE_RL = new ResourceLocation(TabletopGameId.TAVERN_DICE);
    private static final int MAX_REMATCH_CACHE = 32;
    private static final long REMATCH_WINDOW_TICKS = 6000L; // 5 minutes
    private static final long TERMINAL_HUD_TTL_TICKS = 600L; // 30 seconds or until walk-away (>24 blocks)

    private record TerminalHudTracker(UUID matchId, long expiresTick, String dimId, BlockPos anchorPos) {}

    public interface GameEventHook {
        void onGameStarted(ServerLevel level, UUID instanceId, ResourceLocation gameId, UUID matchId, List<UUID> players);
        void onGameCompleted(MinecraftServer server, UUID instanceId, ResourceLocation gameId, UUID matchId, String endReason, UUID winnerId);
    }

    private record PlayerSelection(UUID matchId, long revision, int sourceSquare) {}

    private record PendingAnimRuntime(
            UUID actorId,
            boolean actorIsHuman,
            int from,
            int to,
            char promotionChar,
            boolean capture,
            boolean enPassant,
            boolean checkmate,
            String expectedPostFen,
            long expectedRevision
    ) {}

    private record RematchContext(
            UUID finishedMatchId,
            String gameId,
            BoardReservationService.BoardKey boardKey,
            String bridgeId,
            String blockFingerprint,
            UUID seatOneId,
            String seatOneName,
            boolean seatOneNpc,
            UUID seatTwoId,
            String seatTwoName,
            boolean seatTwoNpc,
            String difficultyName,
            boolean practiceMatch,
            BoardReservationService.BoardKey clockKey,
            boolean whiteOnLeftClock,
            long initialClockMs,
            long expiresTick
    ) {}

    private final AsyncGameWorker aiWorker = new AsyncGameWorker();
    private final BoardReservationService reservations = new BoardReservationService();
    private final LocationDiscoveryService locations;
    private final ActivityManager activityManager;
    private final PerformanceMetricsCollector metrics;
    private final Random rng = new Random();

    private final Set<UUID> pendingAiSearches = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> matchCooldownUntilTick = new HashMap<>();
    private final Map<UUID, UUID> matchToActivity = new HashMap<>();
    private final Map<UUID, PlayerSelection> chessWorldSelections = new HashMap<>();
    private final Map<UUID, PendingAnimRuntime> pendingAnimations = new HashMap<>();
    private final Map<UUID, Long> lastClockSyncedSecKey = new HashMap<>();
    private final Map<UUID, Long> npcDialogueCooldownTick = new HashMap<>();
    private final Map<UUID, String> lastMismatchByMatch = new LinkedHashMap<>();
    private final Map<UUID, RematchContext> rematchContexts = new LinkedHashMap<>();
    private final Map<UUID, TerminalHudTracker> terminalRematchHuds = new HashMap<>();

    private StakesContract stakesContract = StakesContract.NO_OP;
    private volatile GameEventHook gameEventHook;
    private volatile ActivityRegistryImpl registry;
    private volatile InvitationManager invitations;
    private volatile ActivityServices.EcosystemView ecosystem;
    private volatile String lastMismatchSummary = "none";

    public TabletopGameManager(LocationDiscoveryService locations,
                               ActivityManager activityManager,
                               PerformanceMetricsCollector metrics) {
        this.locations = locations;
        this.activityManager = activityManager;
        this.metrics = metrics;
        this.locations.setReservations(reservations);
    }

    public void setDependencies(ActivityRegistryImpl registry, InvitationManager invitations) {
        setDependencies(registry, invitations, null);
    }

    public void setDependencies(ActivityRegistryImpl registry, InvitationManager invitations,
                                ActivityServices.EcosystemView ecosystem) {
        this.registry = registry;
        this.invitations = invitations;
        this.ecosystem = ecosystem;
    }

    @Override
    public Set<UUID> activeRematchMatchIds() {
        return Set.copyOf(rematchContexts.keySet());
    }

    public void setStakesContract(StakesContract contract) {
        this.stakesContract = contract == null ? StakesContract.NO_OP : contract;
    }

    public void setGameEventHook(GameEventHook hook) {
        this.gameEventHook = hook;
    }

    public BoardReservationService reservations() { return reservations; }
    public AsyncGameWorker aiWorker() { return aiWorker; }
    public String lastMismatchSummary() { return lastMismatchSummary; }
    public Optional<String> lastMismatchFor(UUID matchId) { return Optional.ofNullable(lastMismatchByMatch.get(matchId)); }

    public void onServerStarting() {
        int workers = safeConfigInt(() -> ActivitiesConfig.COMMON.gameAiWorkerThreads.get(), AsyncGameWorker.DEFAULT_WORKERS);
        int queueCap = safeConfigInt(() -> ActivitiesConfig.COMMON.gameAiQueueCapacity.get(), AsyncGameWorker.DEFAULT_QUEUE_CAPACITY);
        aiWorker.start(workers, queueCap);
        TtcGuardRegistry.setGuard(this);
    }

    public void onServerStarted(MinecraftServer server) {
        rebuildIndexesOnServerStart(server);
    }

    public void onServerStopping() {
        TtcGuardRegistry.clearGuard();
        aiWorker.shutdown();
        reservations.clear();
        pendingAiSearches.clear();
        matchCooldownUntilTick.clear();
        matchToActivity.clear();
        chessWorldSelections.clear();
        pendingAnimations.clear();
        lastClockSyncedSecKey.clear();
        npcDialogueCooldownTick.clear();
        rematchContexts.clear();
        terminalRematchHuds.clear();
    }

    // --- TtcGuardRegistry.MutationGuard (Server-Thread Mixin Authority) ---

    @Override
    public boolean shouldBlockNativeBoardMutation(Level level, BlockPos pos, Player actor, String route) {
        if (!(level instanceof ServerLevel sl) || pos == null) return false;
        BoardReservationService.BoardKey key = BoardReservationService.BoardKey.of(sl, pos);
        Optional<BoardReservationService.Reservation> boardRes = reservations.getByBoard(key);
        if (boardRes.isPresent()) {
            if (actor instanceof ServerPlayer sp) {
                sp.displayClientMessage(Component.translatable("msg.mcaactivities.board_managed_locked"), true);
                UUID mid = boardRes.get().matchId();
                if (mid != null) {
                    resyncMatchPassiveToPlayer(sl.getServer(), sp, mid);
                }
            }
            return true;
        }
        Optional<BoardReservationService.Reservation> clockRes = reservations.getByClock(key);
        if (clockRes.isPresent()) {
            if (actor instanceof ServerPlayer sp) {
                sp.displayClientMessage(Component.translatable("msg.mcaactivities.clock_managed_locked"), true);
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean shouldSuppressNativeClockTick(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel sl) || pos == null) return false;
        return reservations.isClockReserved(BoardReservationService.BoardKey.of(sl, pos));
    }

    // --- Startup Index Rebuild & Conservative Recovery ---

    private void rebuildIndexesOnServerStart(MinecraftServer server) {
        ActivitiesSavedData data = ActivitiesSavedData.get(server);
        reservations.clear();
        matchToActivity.clear();
        pendingAnimations.clear();
        chessWorldSelections.clear();
        long now = server.overworld().getGameTime();

        // Rebuild activity -> match reverse links first
        for (ActivityInstanceState act : data.activities().values()) {
            if (act.getGameMatchId() != null) {
                matchToActivity.put(act.getGameMatchId(), act.getInstanceId());
            }
        }
        for (var meta : data.matchMeta().values()) {
            if (meta.activityId != null && data.activities().containsKey(meta.activityId)) {
                matchToActivity.put(meta.matchId, meta.activityId);
            }
        }

        // Re-verify and reserve every non-terminal anchored match
        for (ChessMatchState m : new ArrayList<>(data.chessMatches().values())) {
            if (!m.getStatus().isTerminal()) {
                recoverAnchoredMatch(server, data, m.getMatchId(), TabletopGameId.CHESS,
                        List.of(m.getWhitePlayerId(), m.getBlackPlayerId()), m.getPosition().toFen(), now);
            }
        }
        for (ConnectFourMatchState c4 : new ArrayList<>(data.connectFourMatches().values())) {
            if (!c4.getStatus().isTerminal()) {
                recoverAnchoredMatch(server, data, c4.getMatchId(), TabletopGameId.CONNECT_FOUR,
                        List.of(c4.getPlayerOneId(), c4.getPlayerTwoId()), c4.toTtcGameString(), now);
            }
        }
        for (TicTacToeMatchState ttt : new ArrayList<>(data.ticTacToeMatches().values())) {
            if (!ttt.getStatus().isTerminal()) {
                recoverAnchoredMatch(server, data, ttt.getMatchId(), TabletopGameId.TIC_TAC_TOE,
                        List.of(ttt.getPlayerOneId(), ttt.getPlayerTwoId()), ttt.toTtcGameString(), now);
            }
        }
        for (TavernDiceMatchState d : new ArrayList<>(data.diceMatches().values())) {
            if (!d.getStatus().isTerminal()) {
                List<UUID> actors = d.getSeats().stream().map(TavernDiceMatchState.Seat::getParticipantId).toList();
                recoverAnchoredMatch(server, data, d.getMatchId(), TabletopGameId.TAVERN_DICE, actors, "", now);
            }
        }

        for (ServerLevel lvl : server.getAllLevels()) {
            broadcastReservations(lvl);
        }
        data.setDirty();
    }

    private void recoverAnchoredMatch(MinecraftServer server, ActivitiesSavedData data,
                                      UUID matchId, String gameId, List<UUID> actors,
                                      String logicalState, long now) {
        ActivitiesSavedData.PersistedBoardAnchor anchor = data.matchAnchors().get(matchId);
        ActivitiesSavedData.PersistedMatchMetadata meta = data.matchMeta()
                .computeIfAbsent(matchId, id -> new ActivitiesSavedData.PersistedMatchMetadata(id, gameId));
        if (meta.timeoutRemainingTicks <= 0L) {
            meta.timeoutRemainingTicks = safeConfigInt(() -> ActivitiesConfig.COMMON.gameTurnTimeoutTicks.get(), 6000);
        }
        if (anchor == null) return;

        ServerLevel level = resolveLevel(server, anchor.dimensionId());
        if (level == null) {
            abandonMatchInternal(server, matchId, "dimension_unavailable");
            return;
        }
        BlockPos pos = new BlockPos(anchor.x(), anchor.y(), anchor.z());
        BoardReservationService.BoardKey boardKey = BoardReservationService.BoardKey.of(anchor.dimensionId(), pos);
        BoardReservationService.BoardKey clockKey = meta.clockPaired
                ? new BoardReservationService.BoardKey(
                        meta.clockDim == null || meta.clockDim.isBlank() ? anchor.dimensionId() : meta.clockDim,
                        meta.clockX, meta.clockY, meta.clockZ)
                : null;

        // If the chunk is currently loaded, verify block identity & board state before resuming!
        if (level.isLoaded(pos)) {
            ResourceLocation gameRl = new ResourceLocation(gameId);
            TabletopBoardBridge bridge = findBridgeForBoard(level, pos, gameRl);
            boolean nativeBoard = isNativeBoardForGame(level, pos, gameId);
            if (bridge == null && !nativeBoard) {
                recordMismatch(matchId, "recovery_missing_board:" + boardKey.compactLabel());
                abandonMatchInternal(server, matchId, "board_missing_on_reload");
                return;
            }
            if (bridge != null) {
                String currentFp = bridge.boardFingerprint(level, pos).orElse("");
                if (!meta.blockFingerprint.isBlank() && !currentFp.equals(meta.blockFingerprint)) {
                    recordMismatch(matchId, "recovery_board_replaced:" + currentFp);
                    abandonMatchInternal(server, matchId, "board_replaced_on_reload");
                    return;
                }
                if (meta.blockFingerprint.isBlank()) {
                    meta.blockFingerprint = currentFp;
                }
                if (meta.bridgeId == null || meta.bridgeId.isBlank()) {
                    meta.bridgeId = bridge.bridgeId();
                }

                // Check physical board coherence (including interrupted chess animation pre/post state)
                Optional<String> physOpt = bridge.readBoardState(level, pos, gameRl);
                if (physOpt.isPresent() && !logicalState.isBlank()) {
                    String phys = physOpt.get();
                    if (meta.hasPendingAnim) {
                        if (boardStatesEquivalent(gameId, phys, meta.pendingAnimPostState)) {
                            meta.hasPendingAnim = false;
                            // Animation already completed on disk; advance logical match once if still at pre-state
                            if (TabletopGameId.CHESS.equals(gameId)) {
                                ChessMatchState cm = data.chessMatches().get(matchId);
                                if (cm != null && boardStatesEquivalent(gameId, cm.getPosition().toFen(), meta.pendingAnimPreState)) {
                                    PieceType promo = meta.pendingAnimPromo == '\0' ? null : PieceType.fromPromoChar(meta.pendingAnimPromo);
                                    cm.submitMove(cm.activePlayerId(), meta.pendingAnimFrom, meta.pendingAnimTo, promo, cm.getRevision());
                                }
                            }
                        } else if (boardStatesEquivalent(gameId, phys, meta.pendingAnimPreState)) {
                            meta.hasPendingAnim = false;
                            // Cleanly paused at pre-state; clear stale animation state safely
                            if (TabletopGameId.CHESS.equals(gameId)) {
                                ChessMatchState cm = data.chessMatches().get(matchId);
                                if (cm != null) {
                                    bridge.rebuildChessBoard(level, pos, cm.getPosition().toFen(),
                                            cm.hasWhiteCastled(), cm.hasBlackCastled());
                                }
                            }
                        } else {
                            // Unrecognized third state -> suspend for diagnosis, NEVER overwrite blindly!
                            meta.hasPendingAnim = false;
                            meta.paused = true;
                            meta.pauseExpiresTick = now + safeConfigInt(() -> ActivitiesConfig.COMMON.recoveryGraceTicks.get(), 1200);
                            recordMismatch(matchId, "recovery_ambiguous_anim_state");
                        }
                    } else if (!boardStatesEquivalent(gameId, phys, logicalState)) {
                        meta.paused = true;
                        meta.pauseExpiresTick = now + safeConfigInt(() -> ActivitiesConfig.COMMON.recoveryGraceTicks.get(), 1200);
                        recordMismatch(matchId, "recovery_state_diverged");
                    }
                }
            }
        } else {
            // Unloaded chunk: keep paused safely until natural load (never force-load!).
            meta.paused = true;
            meta.pauseExpiresTick = now + safeConfigInt(() -> ActivitiesConfig.COMMON.recoveryGraceTicks.get(), 1200);
        }

        UUID ownerId = meta.ownerId != null ? meta.ownerId : (meta.activityId != null ? meta.activityId : matchId);
        var outcome = reservations.reserve(
                boardKey, gameId,
                meta.bridgeId == null || meta.bridgeId.isBlank() ? "native" : meta.bridgeId,
                meta.blockFingerprint,
                meta.paused ? BoardReservationService.Kind.PAUSED_RECOVERY : BoardReservationService.Kind.ACTIVE_MATCH,
                ownerId, meta.activityId, matchId, actors, now,
                meta.paused ? meta.pauseExpiresTick : 0L,
                clockKey, meta.generation);
        if (!outcome.success()) {
            recordMismatch(matchId, "recovery_reservation_conflict:" + outcome.failureReason());
            abandonMatchInternal(server, matchId, "reservation_conflict_on_reload");
        } else {
            meta.generation = outcome.reservation().generation();
        }
    }

    // --- World-First Board Challenge Picker ---

    public void openBoardChallengeScreen(ServerPlayer player, BlockPos boardPos) {
        if (player == null || boardPos == null) return;
        ServerLevel level = player.serverLevel();
        if (!level.isLoaded(boardPos) || player.blockPosition().distSqr(boardPos) > 100.0) {
            player.displayClientMessage(Component.translatable("msg.mcaactivities.board_too_far"), true);
            return;
        }
        BoardReservationService.BoardKey key = BoardReservationService.BoardKey.of(level, boardPos);
        Optional<BoardReservationService.Reservation> existingRes = reservations.getByBoard(key);
        if (existingRes.isPresent()) {
            UUID mid = existingRes.get().matchId();
            if (mid != null) {
                openActiveBoardScreenForPlayer(player, mid);
                return;
            }
            player.displayClientMessage(Component.translatable("msg.mcaactivities.board_busy"), true);
            return;
        }

        Optional<String> gameOpt = detectAnyPlayableBoardGame(level, boardPos);
        if (gameOpt.isEmpty()) {
            player.displayClientMessage(Component.translatable("msg.mcaactivities.board_unsupported"), true);
            return;
        }
        String gameId = gameOpt.get();
        ResourceLocation gameRl = new ResourceLocation(gameId);
        TabletopBoardBridge bridge = findBridgeForBoard(level, boardPos, gameRl);
        if (bridge != null && !bridge.supportsManagedGame(gameRl)) {
            player.displayClientMessage(Component.translatable("msg.mcaactivities.ttc_game_disabled", gameRl.getPath()), true);
            return;
        }

        // Inspect existing physical board position (NEVER silently reset!)
        String boardStatus = "EMPTY";
        String setupNoteKey = "";
        if (bridge != null) {
            Optional<String> rawState = bridge.readBoardState(level, boardPos, gameRl);
            if (rawState.isPresent()) {
                String s = rawState.get();
                if (TabletopGameId.CHESS.equals(gameId)) {
                    if (!boardStatesEquivalent(gameId, s, ChessPosition.START_FEN)) {
                        ChessPosition.AdoptionValidation check = ChessPosition.validateForAdoption(s);
                        if (check.valid() && !check.alreadyTerminal()) {
                            boardStatus = "VALID_SETUP";
                            setupNoteKey = "gui.mcaactivities.challenge.setup_note_chess";
                        } else {
                            boardStatus = "INVALID_OR_TERMINAL";
                            setupNoteKey = check.alreadyTerminal()
                                    ? "gui.mcaactivities.challenge.setup_terminal"
                                    : "gui.mcaactivities.challenge.setup_invalid";
                        }
                    }
                } else if (TabletopGameId.CONNECT_FOUR.equals(gameId)) {
                    if (!ConnectFourMatchState.EMPTY_TTC_GAME.equals(s)) {
                        var check = ConnectFourMatchState.validateBoardSnapshot(s);
                        if (check.valid() && !check.alreadyTerminal()) {
                            boardStatus = "VALID_SETUP";
                            setupNoteKey = "gui.mcaactivities.challenge.setup_note_custom";
                        } else {
                            boardStatus = "INVALID_OR_TERMINAL";
                            setupNoteKey = check.alreadyTerminal()
                                    ? "gui.mcaactivities.challenge.setup_terminal"
                                    : "gui.mcaactivities.challenge.setup_invalid";
                        }
                    }
                } else if (TabletopGameId.TIC_TAC_TOE.equals(gameId)) {
                    if (!TicTacToeMatchState.EMPTY_TTC_GAME.equals(s)) {
                        var check = TicTacToeMatchState.validateBoardSnapshot(s);
                        if (check.valid() && !check.alreadyTerminal()) {
                            boardStatus = "VALID_SETUP";
                            setupNoteKey = "gui.mcaactivities.challenge.setup_note_custom";
                        } else {
                            boardStatus = "INVALID_OR_TERMINAL";
                            setupNoteKey = check.alreadyTerminal()
                                    ? "gui.mcaactivities.challenge.setup_terminal"
                                    : "gui.mcaactivities.challenge.setup_invalid";
                        }
                    }
                }
            }
        }

        // Gather eligible & ineligible nearby MCA villagers with distance, skill tier, and exact refusal reason
        ActivitiesSavedData data = ActivitiesSavedData.get(player.server);
        ActivityDefinitionSpec spec = registry == null ? null : registry.get(gameId).orElse(null);
        ChessDifficulty serverCap = safeDifficultyCap();
        ChessDifficulty fallbackDiff = defaultDifficultyForGame(gameId);
        List<LivingEntity> nearby = McaCompat.getNearbyVillageResidents(level, boardPos, 28.0);
        nearby.sort(Comparator.comparingDouble(e -> e.blockPosition().distSqr(boardPos)));

        List<S2COpenBoardChallengePacket.CandidateVillagerDto> villagerDtos = new ArrayList<>();
        for (LivingEntity npc : nearby) {
            int dist = (int) Math.round(Math.sqrt(npc.blockPosition().distSqr(boardPos)));
            NpcGameProfile prof = data.getOrCreateNpcGameProfile(npc.getUUID());
            ChessDifficulty skill = prof.resolveDifficulty(gameId, serverCap, null, false, fallbackDiff,
                    McaCompat.getPersonalityName(npc), McaCompat.getProfessionId(npc), McaCompat.getTraitIds(npc));

            boolean eligible = true;
            String reasonKey = "reason.mcaactivities.accepted";
            if (reservations.getByActor(npc.getUUID()).isPresent() || activityManager.isEntityInActivity(npc.getUUID())) {
                eligible = false;
                reasonKey = "reason.mcaactivities.existing_commitment";
            } else if (spec != null && invitations != null) {
                var ctx = invitations.buildEvaluationContext(level, npc, player, spec, true, false);
                var eval = InvitationEvaluator.evaluate(spec, ctx, registry.all());
                eligible = eval.decision() == InvitationEvaluator.Decision.ACCEPT;
                reasonKey = eval.reasonKey();
            }
            villagerDtos.add(new S2COpenBoardChallengePacket.CandidateVillagerDto(
                    npc.getUUID(), npc.getDisplayName().getString(), dist, skill.name(), eligible, reasonKey));
            if (villagerDtos.size() >= 16) break;
        }

        // Gather nearby clocks for Chess (never auto-claim a running clock!)
        List<S2COpenBoardChallengePacket.NearbyClockDto> clockDtos = new ArrayList<>();
        if (TabletopGameId.CHESS.equals(gameId) && safeConfigBool(() -> ActivitiesConfig.COMMON.enableManagedChessClocks.get(), true)) {
            Direction boardFacing = TableTopCraftBoardBridge.extractHorizontalFacing(level.getBlockState(boardPos));
            for (LocationDiscoveryService.ClockCandidate cand : locations.findNearbyClocks(level, boardPos, 3)) {
                BoardReservationService.BoardKey ck = BoardReservationService.BoardKey.of(level, cand.pos());
                boolean alreadyReserved = reservations.isClockReserved(ck);
                boolean running = cand.snapshot().isRunning() || alreadyReserved;
                Direction clockFacing = TableTopCraftBoardBridge.extractHorizontalFacing(level.getBlockState(cand.pos()));
                boolean whiteOnLeft = TableTopCraftGeometry.isWhiteOnLeftClockSide(boardFacing, clockFacing);
                String label = cand.pos().getX() + "," + cand.pos().getY() + "," + cand.pos().getZ();
                clockDtos.add(new S2COpenBoardChallengePacket.NearbyClockDto(
                        cand.pos(), label, cand.snapshot().leftTimeMs(), cand.snapshot().rightTimeMs(),
                        whiteOnLeft, running));
            }
        }

        String boardName = switch (gameId) {
            case TabletopGameId.CHESS -> "Chessboard";
            case TabletopGameId.CONNECT_FOUR -> "Connect Four";
            case TabletopGameId.TIC_TAC_TOE -> "Tic-Tac-Toe";
            default -> "Game Table";
        };
        boolean allowOverride = safeConfigBool(() -> ActivitiesConfig.COMMON.allowPlayerDifficultyOverride.get(), true);
        ActivitiesNetwork.sendToPlayer(player, new S2COpenBoardChallengePacket(
                boardPos, gameId, boardName, boardStatus, null, setupNoteKey,
                allowOverride, serverCap.name(), villagerDtos, clockDtos));
    }

    public void handleBoardChallenge(ServerPlayer player, C2SBoardChallengePacket pkt) {
        if (player == null || pkt == null) return;
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        if (!activityManager.getRateLimiter().tryConsume(player.getUUID(), now)) {
            player.displayClientMessage(Component.translatable("msg.mcaactivities.rate_limited"), true);
            return;
        }

        BlockPos boardPos = pkt.boardPos();
        if (!level.isLoaded(boardPos) || player.blockPosition().distSqr(boardPos) > 100.0) {
            player.displayClientMessage(Component.translatable("msg.mcaactivities.board_too_far"), true);
            return;
        }
        BoardReservationService.BoardKey boardKey = BoardReservationService.BoardKey.of(level, boardPos);

        if (pkt.mode() == C2SBoardChallengePacket.StartMode.RESUME) {
            reservations.getByBoard(boardKey).ifPresentOrElse(res -> {
                if (res.matchId() != null) {
                    openActiveBoardScreenForPlayer(player, res.matchId());
                }
            }, () -> player.displayClientMessage(Component.translatable("msg.mcaactivities.match_not_found"), true));
            return;
        }

        if (reservations.isBoardReserved(boardKey)) {
            player.displayClientMessage(Component.translatable("msg.mcaactivities.board_busy"), true);
            return;
        }

        Optional<String> detectedOpt = detectAnyPlayableBoardGame(level, boardPos);
        if (detectedOpt.isEmpty() || !detectedOpt.get().equals(pkt.gameId())) {
            player.displayClientMessage(Component.translatable("msg.mcaactivities.board_changed"), true);
            return;
        }
        String gameId = detectedOpt.get();
        ResourceLocation gameRl = new ResourceLocation(gameId);
        TabletopBoardBridge bridge = findBridgeForBoard(level, boardPos, gameRl);
        if (bridge != null && !bridge.supportsManagedGame(gameRl)) {
            player.displayClientMessage(Component.translatable("msg.mcaactivities.ttc_game_disabled", gameRl.getPath()), true);
            return;
        }

        boolean usePosition = pkt.mode() == C2SBoardChallengePacket.StartMode.USE_POSITION
                || pkt.mode() == C2SBoardChallengePacket.StartMode.PRACTICE_USE_POSITION;
        boolean resetBeforeStart = !usePosition;
        boolean practice = pkt.mode() == C2SBoardChallengePacket.StartMode.PRACTICE_RESET
                || pkt.mode() == C2SBoardChallengePacket.StartMode.PRACTICE_USE_POSITION;

        // Require explicit confirmation before replacing a non-empty physical board!
        if (resetBeforeStart && bridge != null) {
            Optional<String> currentState = bridge.readBoardState(level, boardPos, gameRl);
            if (currentState.isPresent() && !isStandardEmptyBoard(gameId, currentState.get()) && !pkt.resetConfirmed()) {
                player.displayClientMessage(Component.translatable("msg.mcaactivities.confirm_reset_required"), true);
                return;
            }
        }
        if (usePosition && bridge != null) {
            Optional<String> currentState = bridge.readBoardState(level, boardPos, gameRl);
            if (currentState.isEmpty() || !isValidAdoptableSetup(gameId, currentState.get())) {
                player.displayClientMessage(Component.translatable("msg.mcaactivities.invalid_board_setup"), true);
                return;
            }
        }

        // Validate optional paired chess clock (NEVER steal a running or reserved clock!)
        BlockPos validatedClockPos = null;
        if (pkt.pairClock() && TabletopGameId.CHESS.equals(gameId)
                && safeConfigBool(() -> ActivitiesConfig.COMMON.enableManagedChessClocks.get(), true)) {
            BlockPos cp = pkt.clockPos();
            if (cp == null || !level.isLoaded(cp) || cp.distSqr(boardPos) > 16.0
                    || bridge == null || !bridge.detectClock(level, cp)) {
                player.displayClientMessage(Component.translatable("msg.mcaactivities.clock_unavailable"), true);
                return;
            }
            BoardReservationService.BoardKey ck = BoardReservationService.BoardKey.of(level, cp);
            Optional<TabletopBoardBridge.ClockSnapshot> snap = bridge.readClock(level, cp);
            if (reservations.isClockReserved(ck) || snap.isEmpty() || snap.get().isRunning()) {
                player.displayClientMessage(Component.translatable("msg.mcaactivities.clock_running_or_busy"), true);
                return;
            }
            validatedClockPos = cp.immutable();
        }

        ActivityServices.TabletopMatchLaunchOptions options = new ActivityServices.TabletopMatchLaunchOptions(
                normalizeSidePreference(pkt.sidePreference()),
                pkt.difficultyOverride() == null ? "" : pkt.difficultyOverride(),
                usePosition,
                resetBeforeStart,
                practice,
                validatedClockPos != null,
                validatedClockPos
        );

        if (practice) {
            startPracticeMatchOnBoard(player, boardPos, gameId, options);
            return;
        }

        // Real villager challenge: recheck selected villager UUID, eligibility, and availability!
        Entity rawNpc = level.getEntity(pkt.targetVillagerId());
        if (!(rawNpc instanceof LivingEntity npc) || !npc.isAlive() || !McaCompat.isMcaVillager(npc)) {
            player.displayClientMessage(Component.translatable("msg.mcaactivities.no_nearby_npc"), true);
            return;
        }
        if (npc.blockPosition().distSqr(boardPos) > 40.0 * 40.0) {
            player.displayClientMessage(Component.translatable("msg.mcaactivities.villager_too_far"), true);
            return;
        }
        if (reservations.getByActor(npc.getUUID()).isPresent() || activityManager.isEntityInActivity(npc.getUUID())) {
            McaCompat.sayToPlayer(npc, player, Component.translatable("reason.mcaactivities.existing_commitment"));
            return;
        }
        if (registry == null || invitations == null) return;
        Optional<ActivityDefinitionSpec> specOpt = registry.get(gameId);
        if (specOpt.isEmpty() || !specOpt.get().enabled()) {
            player.displayClientMessage(Component.translatable("reason.mcaactivities.unavailable"), true);
            return;
        }
        ActivityDefinitionSpec spec = specOpt.get();
        var ctx = invitations.buildEvaluationContext(level, npc, player, spec, true, false);
        var eval = InvitationEvaluator.evaluate(spec, ctx, registry.all());
        if (eval.decision() != InvitationEvaluator.Decision.ACCEPT) {
            McaCompat.sayToPlayer(npc, player, Component.translatable(eval.reasonKey()));
            return;
        }

        List<LocationAnchorSnapshot.BlockCoord> approachSpots = locations.findTabletopApproachSpots(level, boardPos);
        if (approachSpots.isEmpty()) {
            approachSpots = locations.findNearbySeats(level, boardPos, 3);
        }
        String dim = level.dimension().location().toString();
        String settlementId = McaCompat.findNearestVillage(level, boardPos, 48).map(v -> "mca:" + v.id()).orElse("");
        LocationAnchorSnapshot anchor = new LocationAnchorSnapshot(
                dim, boardPos.getX(), boardPos.getY(), boardPos.getZ(),
                gameRl.getPath(), bridge != null ? bridge.bridgeId() : "native",
                approachSpots, spec.id(), settlementId);

        if (activityManager.isEntityInActivity(player.getUUID())) {
            activityManager.leaveOrWithdrawPlayer(player, "starting_new_activity");
        }
        McaCompat.sayToPlayer(npc, player, Component.translatable("reason.mcaactivities.accepted"));
        activityManager.startDirectTabletopActivity(level, spec, player, npc, anchor, options);
    }

    private void startPracticeMatchOnBoard(ServerPlayer player, BlockPos boardPos, String gameId,
                                           ActivityServices.TabletopMatchLaunchOptions options) {
        ServerLevel level = player.serverLevel();
        ResourceLocation gameRl = new ResourceLocation(gameId);
        TabletopBoardBridge bridge = findBridgeForBoard(level, boardPos, gameRl);
        UUID matchId = UUID.randomUUID();
        UUID practiceBotId = UUID.randomUUID();
        boolean playerFirst = resolveFirstSeat(options.sidePreference());

        UUID seat1Id = playerFirst ? player.getUUID() : practiceBotId;
        String seat1Name = playerFirst ? player.getName().getString() : "Practice Partner";
        boolean seat1Npc = !playerFirst;
        UUID seat2Id = playerFirst ? practiceBotId : player.getUUID();
        String seat2Name = playerFirst ? "Practice Partner" : player.getName().getString();
        boolean seat2Npc = playerFirst;

        Optional<UUID> created = createManagedMatch(level, matchId, null, gameId, boardPos, bridge,
                seat1Id, seat1Name, seat1Npc, seat2Id, seat2Name, seat2Npc, options, true);
        if (created.isEmpty()) {
            player.displayClientMessage(Component.translatable("msg.mcaactivities.match_start_failed"), true);
        } else {
            player.displayClientMessage(Component.translatable("msg.mcaactivities.practice_started"), true);
        }
    }

    // --- ActivityServices.GameStarter (Unified Match Launch) ---

    @Override
    public Optional<UUID> startMatchForActivity(ServerLevel level, ActivityDefinitionSpec spec,
                                                ActivityInstanceState instance, BlockPos boardPos) {
        return startMatchForActivity(level, spec, instance, boardPos, ActivityServices.TabletopMatchLaunchOptions.DEFAULT);
    }

    @Override
    public Optional<UUID> startMatchForActivity(ServerLevel level, ActivityDefinitionSpec spec,
                                                ActivityInstanceState instance, BlockPos boardPos,
                                                ActivityServices.TabletopMatchLaunchOptions options) {
        ActivityServices.TabletopMatchLaunchOptions opts = options == null
                ? ActivityServices.TabletopMatchLaunchOptions.DEFAULT : options;
        List<ActivityParticipantRecord> active = instance.getParticipants().values().stream()
                .filter(p -> p.getRole().countsTowardCapacity() && p.getState().isCommitted())
                .toList();
        if (active.size() < 2) return Optional.empty();

        String gameId = spec.tabletopGameId();
        UUID matchId = UUID.randomUUID();

        if (TabletopGameId.TAVERN_DICE.equals(gameId)) {
            return startTavernDiceForActivity(level, instance, active, boardPos, matchId);
        }

        // Resolve exact seats by accepted side preference (NEVER arbitrary collection order!)
        ActivityParticipantRecord organizer = active.stream()
                .filter(p -> p.getParticipantId().equals(instance.getOrganizerId()))
                .findFirst().orElse(active.get(0));
        ActivityParticipantRecord opponent = active.stream()
                .filter(p -> !p.getParticipantId().equals(organizer.getParticipantId()))
                .findFirst().orElse(active.get(1));
        boolean organizerFirst = resolveFirstSeat(opts.sidePreference());
        ActivityParticipantRecord seat1 = organizerFirst ? organizer : opponent;
        ActivityParticipantRecord seat2 = organizerFirst ? opponent : organizer;

        BlockPos effectivePos = instance.getLocation() != null
                ? new BlockPos(instance.getLocation().x(), instance.getLocation().y(), instance.getLocation().z())
                : boardPos;
        ResourceLocation gameRl = new ResourceLocation(gameId);
        TabletopBoardBridge bridge = effectivePos != null ? findBridgeForBoard(level, effectivePos, gameRl) : null;

        // If location snapshot claimed a TTC board, verify it is still present and operational!
        if (instance.getLocation() != null && "table_top_craft".equals(instance.getLocation().blockKind())
                && (bridge == null || !bridge.supportsManagedGame(gameRl))) {
            return Optional.empty();
        }

        return createManagedMatch(level, matchId, instance.getInstanceId(), gameId, effectivePos, bridge,
                seat1.getParticipantId(), seat1.getDisplayName(), seat1.isNpc(),
                seat2.getParticipantId(), seat2.getDisplayName(), seat2.isNpc(), opts, true);
    }

    private Optional<UUID> createManagedMatch(
            ServerLevel level,
            UUID matchId,
            UUID activityId,
            String gameId,
            BlockPos boardPos,
            TabletopBoardBridge bridge,
            UUID seat1Id, String seat1Name, boolean seat1Npc,
            UUID seat2Id, String seat2Name, boolean seat2Npc,
            ActivityServices.TabletopMatchLaunchOptions opts,
            boolean assembledNow) {

        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        ResourceLocation gameRl = new ResourceLocation(gameId);
        long now = level.getGameTime();
        String dim = level.dimension().location().toString();

        BoardReservationService.BoardKey boardKey = boardPos != null ? BoardReservationService.BoardKey.of(dim, boardPos) : null;
        BoardReservationService.BoardKey clockKey = (opts.pairClock() && opts.clockPos() != null && TabletopGameId.CHESS.equals(gameId))
                ? BoardReservationService.BoardKey.of(dim, opts.clockPos()) : null;
        String fingerprint = (boardPos != null && bridge != null)
                ? bridge.boardFingerprint(level, boardPos).orElse("")
                : (boardPos != null ? blockRegistryFingerprint(level, boardPos) : "");
        String bridgeId = bridge != null ? bridge.bridgeId() : "native";

        // 1. Resolve physical board setup BEFORE reserving or mutating!
        String adoptedState = null;
        boolean customSetup = false;
        if (opts.useExistingBoardPosition() && boardPos != null && bridge != null) {
            Optional<String> curOpt = bridge.readBoardState(level, boardPos, gameRl);
            if (curOpt.isEmpty() || !isValidAdoptableSetup(gameId, curOpt.get())) {
                return Optional.empty();
            }
            adoptedState = curOpt.get();
            customSetup = !isStandardEmptyBoard(gameId, adoptedState);
        }

        // 2. Reserve board + optional clock + both actors atomically!
        long generation = reservations.nextGeneration();
        if (boardKey != null) {
            var resOut = reservations.reserve(
                    boardKey, gameId, bridgeId, fingerprint,
                    BoardReservationService.Kind.ACTIVE_MATCH,
                    activityId != null ? activityId : matchId,
                    activityId, matchId,
                    List.of(seat1Id, seat2Id),
                    now, 0L, clockKey, generation);
            if (!resOut.success()) {
                LOG.debug("Board reservation rejected for {} at {}: {}", gameId, boardKey.compactLabel(), resOut.failureReason());
                return Optional.empty();
            }
            generation = resOut.reservation().generation();
        }

        // 3. Resolve NPC difficulty & style
        UUID npcId = seat1Npc ? seat1Id : (seat2Npc ? seat2Id : null);
        ChessDifficulty resolvedDiff = resolveDifficultyForNpc(level, data, npcId, gameId, opts.difficultyOverride());
        long styleSeed = computeStyleSeed(npcId, gameId, matchId);

        // 4. Construct authoritative game state & initialize physical board
        boolean practice = opts.practiceMatch() || customSetup;
        ActivitiesSavedData.PersistedMatchMetadata meta = new ActivitiesSavedData.PersistedMatchMetadata(matchId, gameId);
        meta.bridgeId = bridgeId;
        meta.blockFingerprint = fingerprint;
        meta.generation = generation;
        meta.activityId = activityId;
        meta.ownerId = activityId != null ? activityId : matchId;
        meta.difficultyName = resolvedDiff.name();
        meta.styleSeed = styleSeed;
        meta.practiceMatch = practice;
        meta.customSetup = customSetup;
        meta.assembled = assembledNow;
        meta.timeoutRemainingTicks = safeConfigInt(() -> ActivitiesConfig.COMMON.gameTurnTimeoutTicks.get(), 6000);

        // Paired clock initial read
        if (clockKey != null && bridge != null) {
            Optional<TabletopBoardBridge.ClockSnapshot> cSnap = bridge.readClock(level, opts.clockPos());
            if (cSnap.isEmpty() || cSnap.get().isRunning()) {
                if (boardKey != null) reservations.releaseBoard(boardKey);
                return Optional.empty();
            }
            Direction boardFacing = TableTopCraftBoardBridge.extractHorizontalFacing(level.getBlockState(boardPos));
            Direction clockFacing = TableTopCraftBoardBridge.extractHorizontalFacing(level.getBlockState(opts.clockPos()));
            boolean whiteOnLeft = TableTopCraftGeometry.isWhiteOnLeftClockSide(boardFacing, clockFacing);
            long leftMs = Math.max(10_000L, cSnap.get().leftTimeMs());
            long rightMs = Math.max(10_000L, cSnap.get().rightTimeMs());
            meta.clockPaired = true;
            meta.clockDim = dim;
            meta.clockX = opts.clockPos().getX();
            meta.clockY = opts.clockPos().getY();
            meta.clockZ = opts.clockPos().getZ();
            meta.whiteOnLeftClock = whiteOnLeft;
            meta.whiteClockMs = whiteOnLeft ? leftMs : rightMs;
            meta.blackClockMs = whiteOnLeft ? rightMs : leftMs;
        }

        if (TabletopGameId.CHESS.equals(gameId)) {
            ChessPosition startPos = adoptedState != null ? ChessPosition.fromFen(adoptedState) : ChessPosition.standard();
            ChessMatchState match = new ChessMatchState(
                    matchId, seat1Id, seat1Name, seat1Npc, seat2Id, seat2Name, seat2Npc, startPos);
            match.setCustomSetup(customSetup);
            match.setPracticeMatch(practice);
            data.chessMatches().put(matchId, match);
            if (boardPos != null) {
                data.matchAnchors().put(matchId, new ActivitiesSavedData.PersistedBoardAnchor(
                        dim, boardPos.getX(), boardPos.getY(), boardPos.getZ()));
                if (bridge != null && opts.resetBoardBeforeStart() && !customSetup) {
                    bridge.resetBoard(level, boardPos, CHESS_RL);
                }
                bindNativeBlockEntity(level, boardPos, matchId, startPos.toFen(), -1, -1);
            }
            data.matchMeta().put(matchId, meta);
            if (activityId != null) matchToActivity.put(matchId, activityId);
            if (meta.clockPaired) {
                syncPhysicalClockNow(level, meta, match.getPosition().sideToMove() == PieceColor.WHITE, true, false);
            }
            stakesContract.onMatchStarted(gameId, matchId);
            boolean openGui = shouldOpenScreenOnStart(bridge);
            broadcastChessUpdate(level, match, openGui);
            updateWorldTabletopHud(level, match, meta);
        } else if (TabletopGameId.CONNECT_FOUR.equals(gameId)) {
            ConnectFourMatchState match = new ConnectFourMatchState(
                    matchId, seat1Id, seat1Name, seat1Npc, seat2Id, seat2Name, seat2Npc);
            match.setPracticeMatch(practice);
            match.setCustomSetup(customSetup);
            if (adoptedState != null) {
                match.loadFromTtcColumns(adoptedState.split("/"));
            }
            data.connectFourMatches().put(matchId, match);
            if (boardPos != null) {
                data.matchAnchors().put(matchId, new ActivitiesSavedData.PersistedBoardAnchor(
                        dim, boardPos.getX(), boardPos.getY(), boardPos.getZ()));
                if (bridge != null && opts.resetBoardBeforeStart() && !customSetup) {
                    bridge.resetBoard(level, boardPos, C4_RL);
                }
            }
            data.matchMeta().put(matchId, meta);
            if (activityId != null) matchToActivity.put(matchId, activityId);
            stakesContract.onMatchStarted(gameId, matchId);
            boolean openGui = shouldOpenScreenOnStart(bridge);
            broadcastTtcUpdate(level, "connect_four", matchId, openGui);
            updateWorldC4Hud(level, match, meta);
        } else if (TabletopGameId.TIC_TAC_TOE.equals(gameId)) {
            TicTacToeMatchState match = new TicTacToeMatchState(
                    matchId, seat1Id, seat1Name, seat1Npc, seat2Id, seat2Name, seat2Npc);
            match.setPracticeMatch(practice);
            match.setCustomSetup(customSetup);
            if (adoptedState != null) {
                match.loadFromTtcGameString(adoptedState);
            }
            data.ticTacToeMatches().put(matchId, match);
            if (boardPos != null) {
                data.matchAnchors().put(matchId, new ActivitiesSavedData.PersistedBoardAnchor(
                        dim, boardPos.getX(), boardPos.getY(), boardPos.getZ()));
                if (bridge != null && opts.resetBoardBeforeStart() && !customSetup) {
                    bridge.resetBoard(level, boardPos, TTT_RL);
                }
            }
            data.matchMeta().put(matchId, meta);
            if (activityId != null) matchToActivity.put(matchId, activityId);
            stakesContract.onMatchStarted(gameId, matchId);
            boolean openGui = shouldOpenScreenOnStart(bridge);
            broadcastTtcUpdate(level, "tic_tac_toe", matchId, openGui);
            updateWorldTttHud(level, match, meta);
        } else {
            if (boardKey != null) reservations.releaseBoard(boardKey);
            return Optional.empty();
        }

        // Small initial breathing room so villager-first opens smoothly after arrival
        matchCooldownUntilTick.put(matchId, now + 18L);
        if (gameEventHook != null) {
            gameEventHook.onGameStarted(level, activityId != null ? activityId : matchId,
                    gameRl, matchId, List.of(seat1Id, seat2Id));
        }
        broadcastReservations(level);
        data.setDirty();
        return Optional.of(matchId);
    }

    private Optional<UUID> startTavernDiceForActivity(ServerLevel level, ActivityInstanceState instance,
                                                      List<ActivityParticipantRecord> active,
                                                      BlockPos boardPos, UUID matchId) {
        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        List<TavernDiceMatchState.Seat> seats = new ArrayList<>();
        for (ActivityParticipantRecord r : active) {
            seats.add(new TavernDiceMatchState.Seat(r.getParticipantId(), r.getDisplayName(), r.isNpc(), 0.5));
        }
        TavernDiceMatchState match = new TavernDiceMatchState(matchId, seats, new Random());
        data.diceMatches().put(matchId, match);
        ActivitiesSavedData.PersistedMatchMetadata meta = new ActivitiesSavedData.PersistedMatchMetadata(matchId, TabletopGameId.TAVERN_DICE);
        meta.activityId = instance.getInstanceId();
        meta.ownerId = instance.getInstanceId();
        meta.assembled = true;
        meta.timeoutRemainingTicks = safeConfigInt(() -> ActivitiesConfig.COMMON.gameTurnTimeoutTicks.get(), 6000);
        data.matchMeta().put(matchId, meta);
        if (boardPos != null) {
            data.matchAnchors().put(matchId, new ActivitiesSavedData.PersistedBoardAnchor(
                    level.dimension().location().toString(), boardPos.getX(), boardPos.getY(), boardPos.getZ()));
            bindNativeGameTable(level, boardPos, matchId);
        }
        matchToActivity.put(matchId, instance.getInstanceId());
        stakesContract.onMatchStarted(TabletopGameId.TAVERN_DICE, matchId);
        broadcastDiceUpdate(level, match);
        if (gameEventHook != null) {
            gameEventHook.onGameStarted(level, instance.getInstanceId(), DICE_RL, matchId,
                    active.stream().map(ActivityParticipantRecord::getParticipantId).toList());
        }
        data.setDirty();
        return Optional.of(matchId);
    }

    // --- Preserved Native Quick-Start Entry Points (Native Blocks & Dice Items) ---

    public UUID startQuickChessWithPlayer(ServerPlayer player, LivingEntity opponent, BlockPos boardPos) {
        ServerLevel level = player.serverLevel();
        ActivitiesSavedData data = ActivitiesSavedData.get(player.server);
        if (boardPos != null) {
            Optional<BoardReservationService.Reservation> existing = reservations.getByBoard(level, boardPos);
            if (existing.isPresent() && existing.get().matchId() != null) {
                ChessMatchState m = data.chessMatches().get(existing.get().matchId());
                if (m != null) {
                    if (!m.isParticipant(player.getUUID()) && safeConfigBool(() -> ActivitiesConfig.COMMON.enableSpectators.get(), true)) {
                        m.addSpectator(player.getUUID());
                    }
                    sendChessToPlayer(player, m, data.matchMeta().get(m.getMatchId()), true);
                    return m.getMatchId();
                }
            }
        }
        if (opponent != null && boardPos != null) {
            // Route real villager challenges on native chessboards cleanly through board challenge picker!
            openBoardChallengeScreen(player, boardPos);
            return new UUID(0L, 0L);
        }
        // Explicit solo practice when no villager is nearby
        UUID matchId = UUID.randomUUID();
        UUID botId = UUID.randomUUID();
        ActivityServices.TabletopMatchLaunchOptions opts = new ActivityServices.TabletopMatchLaunchOptions(
                "FIRST", "", false, true, true, false, null);
        createManagedMatch(level, matchId, null, TabletopGameId.CHESS, boardPos, null,
                player.getUUID(), player.getName().getString(), false,
                botId, "Practice Partner", true, opts, true);
        ChessMatchState created = data.chessMatches().get(matchId);
        if (created != null) {
            sendChessToPlayer(player, created, data.matchMeta().get(matchId), true);
        }
        return matchId;
    }

    public UUID startQuickDiceWithPlayer(ServerPlayer player, List<LivingEntity> nearbyNpcs, BlockPos tablePos) {
        if (!safeConfigBool(() -> ActivitiesConfig.COMMON.enableDiceGame.get(), true)) {
            player.displayClientMessage(Component.translatable("reason.mcaactivities.unavailable"), true);
            return new UUID(0L, 0L);
        }
        ServerLevel level = player.serverLevel();
        ActivitiesSavedData data = ActivitiesSavedData.get(player.server);
        if (tablePos != null) {
            String dim = level.dimension().location().toString();
            for (var e : data.matchAnchors().entrySet()) {
                var a = e.getValue();
                if (a.dimensionId().equals(dim) && a.x() == tablePos.getX() && a.y() == tablePos.getY() && a.z() == tablePos.getZ()) {
                    TavernDiceMatchState d = data.diceMatches().get(e.getKey());
                    if (d != null && !d.getStatus().isTerminal()) {
                        if (!d.isParticipant(player.getUUID()) && safeConfigBool(() -> ActivitiesConfig.COMMON.enableSpectators.get(), true)) {
                            d.addSpectator(player.getUUID());
                        }
                        sendDiceToPlayer(player, d);
                        return d.getMatchId();
                    }
                }
            }
            BoardReservationService.BoardKey tk = BoardReservationService.BoardKey.of(level, tablePos);
            if (reservations.isBoardReserved(tk)) {
                player.displayClientMessage(Component.translatable("msg.mcaactivities.board_busy"), true);
                return new UUID(0L, 0L);
            }
        }
        UUID matchId = UUID.randomUUID();
        List<TavernDiceMatchState.Seat> seats = new ArrayList<>();
        seats.add(new TavernDiceMatchState.Seat(player.getUUID(), player.getName().getString(), false, 0.5));
        int maxSeats = Math.max(2, Math.min(6, safeConfigInt(() -> ActivitiesConfig.COMMON.maxGroupSize.get(), 6)));
        for (LivingEntity npc : nearbyNpcs) {
            if (seats.size() >= maxSeats) break;
            if (ecosystem != null && !ecosystem.isNpcEligibleForActivity(level, npc, player)) continue;
            if (reservations.getByActor(npc.getUUID()).isPresent()) continue;
            seats.add(new TavernDiceMatchState.Seat(npc.getUUID(), npc.getDisplayName().getString(), true, 0.4 + rng.nextDouble() * 0.4));
        }
        boolean practice = seats.size() < 2;
        if (practice) {
            seats.add(new TavernDiceMatchState.Seat(UUID.randomUUID(), "Tavern Regular", true, 0.55));
        }
        if (tablePos != null) {
            BoardReservationService.BoardKey tk = BoardReservationService.BoardKey.of(level, tablePos);
            var resOut = reservations.reserve(
                    tk, TabletopGameId.TAVERN_DICE, "native", blockRegistryFingerprint(level, tablePos),
                    BoardReservationService.Kind.ACTIVE_MATCH, matchId, null, matchId,
                    seats.stream().map(TavernDiceMatchState.Seat::getParticipantId).toList(),
                    level.getGameTime(), 0L, null, reservations.nextGeneration());
            if (!resOut.success()) {
                player.displayClientMessage(Component.translatable("msg.mcaactivities.board_busy"), true);
                return new UUID(0L, 0L);
            }
        }
        TavernDiceMatchState match = new TavernDiceMatchState(matchId, seats, new Random());
        data.diceMatches().put(matchId, match);
        ActivitiesSavedData.PersistedMatchMetadata meta = new ActivitiesSavedData.PersistedMatchMetadata(matchId, TabletopGameId.TAVERN_DICE);
        meta.practiceMatch = practice;
        meta.assembled = true;
        meta.timeoutRemainingTicks = safeConfigInt(() -> ActivitiesConfig.COMMON.gameTurnTimeoutTicks.get(), 6000);
        data.matchMeta().put(matchId, meta);
        if (tablePos != null) {
            data.matchAnchors().put(matchId, new ActivitiesSavedData.PersistedBoardAnchor(
                    level.dimension().location().toString(), tablePos.getX(), tablePos.getY(), tablePos.getZ()));
            bindNativeGameTable(level, tablePos, matchId);
            broadcastReservations(level);
        }
        if (gameEventHook != null) {
            gameEventHook.onGameStarted(level, matchId, DICE_RL, matchId,
                    seats.stream().map(TavernDiceMatchState.Seat::getParticipantId).toList());
        }
        data.setDirty();
        sendDiceToPlayer(player, match);
        return matchId;
    }

    public UUID startQuickTtcWithPlayer(ServerPlayer player, LivingEntity opponent, BlockPos pos, String gameType) {
        if (pos != null && opponent != null) {
            openBoardChallengeScreen(player, pos);
            return new UUID(0L, 0L);
        }
        String gameId = "connect_four".equals(gameType) ? TabletopGameId.CONNECT_FOUR : TabletopGameId.TIC_TAC_TOE;
        UUID matchId = UUID.randomUUID();
        ActivityServices.TabletopMatchLaunchOptions opts = new ActivityServices.TabletopMatchLaunchOptions(
                "FIRST", "", false, true, true, false, null);
        createManagedMatch(player.serverLevel(), matchId, null, gameId, pos, null,
                player.getUUID(), player.getName().getString(), false,
                UUID.randomUUID(), "Practice Partner", true, opts, true);
        openActiveBoardScreenForPlayer(player, matchId);
        return matchId;
    }

    // --- Physical World Click Routing ---

    public InteractionResult handlePhysicalBoardClick(ServerPlayer player, BlockPos pos, Direction hitFace,
                                                      Vec3 hitLocation, BoardReservationService.Reservation res) {
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        if (!activityManager.getRateLimiter().tryConsume(player.getUUID(), now)) {
            return InteractionResult.CONSUME;
        }
        if (player.blockPosition().distSqr(pos) > 42.25) { // ~6.5 block interaction reach
            return InteractionResult.CONSUME;
        }
        UUID matchId = res.matchId();
        if (matchId == null) {
            player.displayClientMessage(Component.translatable("msg.mcaactivities.board_waiting_assembly"), true);
            return InteractionResult.SUCCESS;
        }
        ActivitiesSavedData data = ActivitiesSavedData.get(player.server);
        ActivitiesSavedData.PersistedMatchMetadata meta = data.matchMeta().get(matchId);
        if (meta != null && meta.paused) {
            if (meta.clockMissing) {
                player.displayClientMessage(Component.translatable("msg.mcaactivities.clock_missing_prompt"), true);
            } else {
                player.displayClientMessage(Component.translatable("msg.mcaactivities.match_paused"), true);
            }
            resyncMatchPassiveToPlayer(player.server, player, matchId);
            return InteractionResult.SUCCESS;
        }
        if (meta != null && !meta.assembled) {
            player.displayClientMessage(Component.translatable("msg.mcaactivities.board_waiting_assembly"), true);
            return InteractionResult.SUCCESS;
        }

        Direction facing = TableTopCraftBoardBridge.extractHorizontalFacing(level.getBlockState(pos));
        if (TabletopGameId.TIC_TAC_TOE.equals(res.gameId())) {
            TicTacToeMatchState m = data.ticTacToeMatches().get(matchId);
            if (m == null) return InteractionResult.SUCCESS;
            if (!m.isParticipant(player.getUUID())) {
                handleSpectatorClick(player, () -> {
                    m.addSpectator(player.getUUID());
                    sendTtcToPlayer(player, m, meta, false);
                });
                return InteractionResult.SUCCESS;
            }
            int cell = TableTopCraftGeometry.ticTacToeCellFromHit(pos, hitFace, hitLocation);
            if (cell < 0) return InteractionResult.SUCCESS;
            executeTicTacToeMove(level, player, m, cell, m.getRevision(), true);
            return InteractionResult.SUCCESS;
        }

        if (TabletopGameId.CONNECT_FOUR.equals(res.gameId())) {
            ConnectFourMatchState m = data.connectFourMatches().get(matchId);
            if (m == null) return InteractionResult.SUCCESS;
            if (!m.isParticipant(player.getUUID())) {
                handleSpectatorClick(player, () -> {
                    m.addSpectator(player.getUUID());
                    sendC4ToPlayer(player, m, meta, false);
                });
                return InteractionResult.SUCCESS;
            }
            int col = TableTopCraftGeometry.connectFourColumnFromHit(pos, facing, hitFace, hitLocation);
            if (col < 0) return InteractionResult.SUCCESS;
            executeConnectFourMove(level, player, m, col, m.getRevision(), true);
            return InteractionResult.SUCCESS;
        }

        if (TabletopGameId.CHESS.equals(res.gameId())) {
            ChessMatchState m = data.chessMatches().get(matchId);
            if (m == null) return InteractionResult.SUCCESS;
            if (!m.isParticipant(player.getUUID())) {
                handleSpectatorClick(player, () -> {
                    m.addSpectator(player.getUUID());
                    sendChessToPlayer(player, m, meta, false);
                });
                return InteractionResult.SUCCESS;
            }
            if (meta != null && meta.hasPendingHumanPromo) {
                sendChessToPlayer(player, m, meta, true);
                return InteractionResult.SUCCESS;
            }
            int sq = TableTopCraftGeometry.chessSquareFromHit(pos, facing, hitFace, hitLocation);
            if (sq < 0) return InteractionResult.SUCCESS;
            handleWorldChessSquareClick(level, player, m, meta, pos, sq);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.SUCCESS;
    }

    public InteractionResult handlePairedClockClick(ServerPlayer player, BlockPos clockPos,
                                                    BoardReservationService.Reservation res) {
        if (player == null || res == null) return InteractionResult.CONSUME;
        if (res.involvesActor(player.getUUID())) {
            player.displayClientMessage(Component.translatable("msg.mcaactivities.clock_auto_managed"), true);
        } else {
            player.displayClientMessage(Component.translatable("msg.mcaactivities.clock_managed_locked"), true);
        }
        return InteractionResult.SUCCESS;
    }

    /** Handles client-routed spectator click on a reserved board (MA-011). */
    public void handleClientSpectateBoard(ServerPlayer player, BlockPos pos) {
        if (player == null || pos == null) return;
        ServerLevel level = player.serverLevel();
        if (!level.isLoaded(pos) || player.blockPosition().distSqr(pos) > 42.25) return;
        BoardReservationService.BoardKey key = BoardReservationService.BoardKey.of(level, pos);
        reservations.getByBoard(key).ifPresent(res -> {
            UUID matchId = res.matchId();
            if (matchId == null) {
                player.displayClientMessage(Component.translatable("msg.mcaactivities.board_waiting_assembly"), true);
                return;
            }
            ActivitiesSavedData data = ActivitiesSavedData.get(player.server);
            ActivitiesSavedData.PersistedMatchMetadata meta = data.matchMeta().get(matchId);
            if (TabletopGameId.CHESS.equals(res.gameId())) {
                ChessMatchState m = data.chessMatches().get(matchId);
                if (m != null && !m.isParticipant(player.getUUID())) {
                    handleSpectatorClick(player, () -> {
                        m.addSpectator(player.getUUID());
                        sendChessToPlayer(player, m, meta, false);
                    });
                }
            } else if (TabletopGameId.CONNECT_FOUR.equals(res.gameId())) {
                ConnectFourMatchState m = data.connectFourMatches().get(matchId);
                if (m != null && !m.isParticipant(player.getUUID())) {
                    handleSpectatorClick(player, () -> {
                        m.addSpectator(player.getUUID());
                        sendC4ToPlayer(player, m, meta, false);
                    });
                }
            } else if (TabletopGameId.TIC_TAC_TOE.equals(res.gameId())) {
                TicTacToeMatchState m = data.ticTacToeMatches().get(matchId);
                if (m != null && !m.isParticipant(player.getUUID())) {
                    handleSpectatorClick(player, () -> {
                        m.addSpectator(player.getUUID());
                        sendTtcToPlayer(player, m, meta, false);
                    });
                }
            }
        });
    }

    /** Handles client-routed click on a paired chess clock (MA-011). */
    public void handleClientInspectClock(ServerPlayer player, BlockPos pos) {
        if (player == null || pos == null) return;
        ServerLevel level = player.serverLevel();
        if (!level.isLoaded(pos) || player.blockPosition().distSqr(pos) > 42.25) return;
        BoardReservationService.BoardKey key = BoardReservationService.BoardKey.of(level, pos);
        reservations.getByClock(key).ifPresent(res -> handlePairedClockClick(player, pos, res));
    }

    /** Re-sends passive snapshots of any active matches involving {@code sp} on login/reconnect (MA-011). */
    public void resyncActiveMatchesToPlayer(ServerPlayer sp) {
        if (sp == null) return;
        ActivitiesSavedData data = ActivitiesSavedData.get(sp.server);
        UUID pid = sp.getUUID();
        for (ChessMatchState m : data.chessMatches().values()) {
            if (!m.getStatus().isTerminal() && (m.isParticipant(pid) || m.getSpectators().contains(pid))) {
                sendChessToPlayer(sp, m, data.matchMeta().get(m.getMatchId()), false);
            }
        }
        for (ConnectFourMatchState m : data.connectFourMatches().values()) {
            if (!m.getStatus().isTerminal() && (m.isParticipant(pid) || m.getSpectators().contains(pid))) {
                sendC4ToPlayer(sp, m, data.matchMeta().get(m.getMatchId()), false);
            }
        }
        for (TicTacToeMatchState m : data.ticTacToeMatches().values()) {
            if (!m.getStatus().isTerminal() && (m.isParticipant(pid) || m.getSpectators().contains(pid))) {
                sendTtcToPlayer(sp, m, data.matchMeta().get(m.getMatchId()), false);
            }
        }
    }

    public void onPlayerLoggedOut(UUID playerId) {
        if (playerId == null) return;
        terminalRematchHuds.remove(playerId);
        chessWorldSelections.remove(playerId);
    }

    private void handleSpectatorClick(ServerPlayer player, Runnable passiveSync) {
        if (safeConfigBool(() -> ActivitiesConfig.COMMON.enableSpectators.get(), true)) {
            player.displayClientMessage(Component.translatable("game.mcaactivities.not_participant"), true);
            passiveSync.run();
        } else {
            player.displayClientMessage(Component.translatable("msg.mcaactivities.spectating_disabled"), true);
        }
    }

    private void handleWorldChessSquareClick(ServerLevel level, ServerPlayer player, ChessMatchState match,
                                             ActivitiesSavedData.PersistedMatchMetadata meta, BlockPos pos, int sq) {
        if (!Square.isValid(sq)) {
            player.displayClientMessage(Component.translatable("game.mcaactivities.illegal_move"), true);
            return;
        }
        if (match.getStatus().isTerminal()) {
            player.displayClientMessage(Component.translatable("game.mcaactivities.already_finished"), true);
            return;
        }
        if (meta != null && meta.hasPendingAnim) {
            player.displayClientMessage(Component.translatable("msg.mcaactivities.board_animating"), true);
            return;
        }
        if (!match.activePlayerId().equals(player.getUUID())) {
            player.displayClientMessage(Component.translatable("game.mcaactivities.not_your_turn"), true);
            return;
        }

        TabletopBoardBridge bridge = findBridgeForBoard(level, pos, CHESS_RL);
        PlayerSelection sel = chessWorldSelections.get(player.getUUID());
        if (sel != null && (!sel.matchId().equals(match.getMatchId()) || sel.revision() != match.getRevision())) {
            sel = null;
            chessWorldSelections.remove(player.getUUID());
        }

        // Check if clicking a legal destination from current selection
        if (sel != null) {
            if (sel.sourceSquare() == sq) {
                chessWorldSelections.remove(player.getUUID());
                if (bridge != null) bridge.applyChessSelectionHighlight(level, pos, -1);
                return;
            }
            List<ChessMove> fromMoves = ChessMoveGenerator.generateLegalMovesFrom(match.getPosition(), sel.sourceSquare());
            ChessMove chosen = null;
            boolean isPromo = false;
            for (ChessMove cand : fromMoves) {
                if (cand.to() == sq) {
                    if (cand.promotion() != null) {
                        isPromo = true;
                        chosen = cand;
                        break;
                    }
                    chosen = cand;
                    break;
                }
            }
            if (chosen != null) {
                chessWorldSelections.remove(player.getUUID());
                if (bridge != null) bridge.applyChessSelectionHighlight(level, pos, -1);
                if (isPromo) {
                    // Hold single pending promotion choice until resolved by player (world-first prompt)
                    if (meta != null) {
                        meta.hasPendingHumanPromo = true;
                        meta.pendingPromoFrom = chosen.from();
                        meta.pendingPromoTo = chosen.to();
                        ActivitiesSavedData.get(player.server).setDirty();
                    }
                    sendChessToPlayer(player, match, meta, true);
                    return;
                }
                executeChessMove(level, player, match, chosen.from(), chosen.to(), null, match.getRevision(), true);
                return;
            }
        }

        // Otherwise select an own piece with legal moves
        ChessPosition p = match.getPosition();
        int piece = p.pieceAt(sq);
        boolean owns = piece != ChessPosition.EMPTY
                && ((p.sideToMove() == PieceColor.WHITE && piece <= ChessPosition.WK)
                || (p.sideToMove() == PieceColor.BLACK && piece >= ChessPosition.BP));
        if (owns && !ChessMoveGenerator.generateLegalMovesFrom(p, sq).isEmpty()) {
            chessWorldSelections.put(player.getUUID(), new PlayerSelection(match.getMatchId(), match.getRevision(), sq));
            if (bridge != null) bridge.applyChessSelectionHighlight(level, pos, sq);
        } else {
            chessWorldSelections.remove(player.getUUID());
            if (bridge != null) bridge.applyChessSelectionHighlight(level, pos, -1);
            player.displayClientMessage(Component.translatable("game.mcaactivities.illegal_move"), true);
        }
    }

    // --- Main Server Tick (No Per-Tick Brute-Force Reconciliation!) ---

    public void tick(MinecraftServer server) {
        ActivitiesSavedData data = ActivitiesSavedData.get(server);
        long overworldTick = server.overworld().getGameTime();
        int defaultTimeout = safeConfigInt(() -> ActivitiesConfig.COMMON.gameTurnTimeoutTicks.get(), 6000);

        // Expire stale invitation/recovery reservations
        for (BoardReservationService.Reservation expired : reservations.expireStale(overworldTick)) {
            if (expired.matchId() != null) {
                abandonMatchInternal(server, expired.matchId(), "recovery_grace_expired");
            }
        }

        // Expire stale rematch contexts & clear terminal rematch HUDs on expiry or player walk-away (MA-015, MA-017)
        if (overworldTick % 20L == 0L) {
            rematchContexts.entrySet().removeIf(e -> overworldTick >= e.getValue().expiresTick());
            if (!terminalRematchHuds.isEmpty()) {
                S2CActivityHudSyncPacket clearPkt = new S2CActivityHudSyncPacket(false, "", "", "", "", 0, false, "");
                var it = terminalRematchHuds.entrySet().iterator();
                while (it.hasNext()) {
                    var entry = it.next();
                    TerminalHudTracker tracker = entry.getValue();
                    ServerPlayer sp = server.getPlayerList().getPlayer(entry.getKey());
                    if (sp == null) {
                        it.remove();
                        continue;
                    }
                    boolean expired = overworldTick >= tracker.expiresTick()
                            || !rematchContexts.containsKey(tracker.matchId());
                    boolean walkedAway = tracker.anchorPos() != null
                            && (!sp.serverLevel().dimension().location().toString().equals(tracker.dimId())
                            || sp.blockPosition().distSqr(tracker.anchorPos()) > 24.0 * 24.0);
                    if (expired || walkedAway) {
                        if (!activityManager.isEntityInActivity(sp.getUUID())) {
                            ActivitiesNetwork.sendToPlayer(sp, clearPkt);
                        }
                        it.remove();
                    }
                }
            }
        }

        // 1. Chess matches
        for (ChessMatchState match : new ArrayList<>(data.chessMatches().values())) {
            if (match.getStatus().isTerminal()) continue;
            tickChessMatch(server, data, match, overworldTick, defaultTimeout);
        }

        // 2. Connect Four matches
        for (ConnectFourMatchState c4 : new ArrayList<>(data.connectFourMatches().values())) {
            if (c4.getStatus().isTerminal()) continue;
            tickConnectFourMatch(server, data, c4, overworldTick, defaultTimeout);
        }

        // 3. Tic-Tac-Toe matches
        for (TicTacToeMatchState ttt : new ArrayList<>(data.ticTacToeMatches().values())) {
            if (ttt.getStatus().isTerminal()) continue;
            tickTicTacToeMatch(server, data, ttt, overworldTick, defaultTimeout);
        }

        // 4. Tavern Dice matches
        for (TavernDiceMatchState dice : new ArrayList<>(data.diceMatches().values())) {
            if (dice.getStatus().isTerminal()) continue;
            tickDiceMatch(server, data, dice, overworldTick, defaultTimeout);
        }
    }

    private void tickChessMatch(MinecraftServer server, ActivitiesSavedData data, ChessMatchState match,
                                long now, int defaultTimeout) {
        UUID matchId = match.getMatchId();
        ActivitiesSavedData.PersistedMatchMetadata meta = data.matchMeta()
                .computeIfAbsent(matchId, id -> new ActivitiesSavedData.PersistedMatchMetadata(id, TabletopGameId.CHESS));
        ServerLevel level = resolveMatchLevel(server, data, matchId);
        if (level == null) return;
        Optional<BlockPos> anchorPos = resolveAnchorPos(data, matchId);

        // Check chunk loaded state (never force-load!)
        if (anchorPos.isPresent() && !level.isLoaded(anchorPos.get())) {
            pauseMatchForUnload(server, data, matchId, meta, now);
            return;
        }
        if (meta.paused) {
            tryResumePausedMatch(level, data, matchId, TabletopGameId.CHESS, match.getPosition().toFen(), meta, now);
            return;
        }
        if (!meta.assembled) return;

        // 1. Check in-flight TTC piece animation completion
        if (meta.hasPendingAnim) {
            tickPendingChessAnimation(server, level, data, match, meta, anchorPos.orElse(null), now);
            return;
        }

        meta.activeTicksElapsed++;

        // 2. Staggered low-frequency board fingerprint verification (every 40 ticks, loaded boards only)
        if (anchorPos.isPresent() && ((now + Math.abs(matchId.hashCode())) % 40L == 0L)) {
            if (!verifyBoardFingerprintStillValid(level, anchorPos.get(), CHESS_RL, meta)) {
                abandonMatchInternal(server, matchId, "board_removed_or_replaced");
                return;
            }
        }

        // 3. Paired chess clock OR standard turn timeout
        if (meta.clockPaired && !meta.clockMissing && !meta.hasPendingHumanPromo) {
            if (tickPairedChessClock(server, level, data, match, meta, now)) {
                return; // Ended by flag fall or paused because clock went missing
            }
        } else if (!meta.clockPaired) {
            meta.timeoutRemainingTicks--;
            if (meta.timeoutRemainingTicks <= 0L) {
                match.abandon(GameEndReason.TIMEOUT);
                finalizeMatch(server, level, data, TabletopGameId.CHESS, matchId,
                        List.of(match.getWhiteName(), match.getBlackName()),
                        match.getWhiteName() + " (W) vs " + match.getBlackName() + " (B)",
                        GameEndReason.TIMEOUT, null, match.getSanHistory().size(), now);
                broadcastChessUpdate(level, match, false);
                return;
            }
        }

        // 4. Villager AI turn (only when position is stable and not animating)
        if (match.isNpcTurn() && !pendingAiSearches.contains(matchId)
                && matchCooldownUntilTick.getOrDefault(matchId, 0L) <= now) {
            launchNpcChessTurn(server, level, data, match, meta);
        }
    }

    private void tickPendingChessAnimation(MinecraftServer server, ServerLevel level, ActivitiesSavedData data,
                                            ChessMatchState match, ActivitiesSavedData.PersistedMatchMetadata meta,
                                            BlockPos pos, long now) {
        TabletopBoardBridge bridge = pos != null ? findBridgeForBoard(level, pos, CHESS_RL) : null;
        // Wait ONLY on doingAnimationTimer > 0 (ignore latched waitingForPromotion so promotions commit immediately, MA-012)
        boolean stillBusy = bridge != null && bridge.isBoardAnimationTimerActive(level, pos, CHESS_RL);
        long nowMs = System.currentTimeMillis();
        if (stillBusy && nowMs < meta.pendingAnimDeadlineMs + 1500L) {
            return; // Animation still smoothly playing in TTC
        }

        PendingAnimRuntime rt = pendingAnimations.remove(match.getMatchId());
        meta.hasPendingAnim = false;

        // If promotion was queued for this animated pawn landing, finalize the physical piece promotion now!
        if (bridge != null && pos != null && meta.pendingAnimPromo != '\0') {
            ServerPlayer humanActor = (rt != null && rt.actorIsHuman())
                    ? server.getPlayerList().getPlayer(rt.actorId()) : null;
            TabletopBoardBridge.MoveApplyResult promoRes = bridge.completePendingPromotion(
                    level, pos, meta.pendingAnimPromo, meta.pendingAnimPostState,
                    match.hasWhiteCastled(), match.hasBlackCastled(),
                    rt != null && rt.checkmate(), humanActor);
            if (!promoRes.applied()) {
                suspendForPhysicalMismatch(server, level, data, match.getMatchId(), meta,
                        "promo_finish_failed:" + promoRes.failureReason(), now);
                return;
            }
        }

        // Verify native post-state matches expected position
        if (bridge != null && pos != null) {
            Optional<String> readback = bridge.readBoardState(level, pos, CHESS_RL);
            if (readback.isEmpty() || !boardStatesEquivalent(TabletopGameId.CHESS, readback.get(), meta.pendingAnimPostState)) {
                suspendForPhysicalMismatch(server, level, data, match.getMatchId(), meta,
                        "anim_post_mismatch:" + readback.orElse("empty"), now);
                return;
            }
        }

        // Commit authoritative logical transition now that physical animation is verified!
        UUID actorId = rt != null ? rt.actorId() : match.activePlayerId();
        PieceType promo = meta.pendingAnimPromo == '\0' ? null : PieceType.fromPromoChar(meta.pendingAnimPromo);
        long expectedRev = rt != null ? rt.expectedRevision() : match.getRevision();
        GameActionResult committed = match.submitMove(actorId, meta.pendingAnimFrom, meta.pendingAnimTo, promo, expectedRev);
        if (!committed.accepted()) {
            suspendForPhysicalMismatch(server, level, data, match.getMatchId(), meta,
                    "anim_commit_rejected:" + committed.messageKey(), now);
            return;
        }
        onChessMoveCommitted(server, level, data, match, meta,
                meta.pendingAnimFrom, meta.pendingAnimTo, rt != null && rt.capture(), committed, now);
    }

    private boolean tickPairedChessClock(MinecraftServer server, ServerLevel level, ActivitiesSavedData data,
                                         ChessMatchState match, ActivitiesSavedData.PersistedMatchMetadata meta, long now) {
        BlockPos clockPos = new BlockPos(meta.clockX, meta.clockY, meta.clockZ);
        if (!level.isLoaded(clockPos)) {
            return false; // Wait cleanly if clock chunk is momentarily unloaded
        }
        TabletopBoardBridge bridge = findBridgeWithClock(level, clockPos);
        if (bridge == null) {
            // Clock was broken/removed: pause match and offer explicit untimed continuation or cancellation!
            meta.clockMissing = true;
            meta.paused = true;
            meta.pauseExpiresTick = now + safeConfigInt(() -> ActivitiesConfig.COMMON.recoveryGraceTicks.get(), 1200);
            reservations.getByMatch(match.getMatchId()).ifPresent(r -> reservations.detachClock(r.boardKey()));
            broadcastReservations(level);
            notifyMatchPlayers(server, match.getWhitePlayerId(), match.getBlackPlayerId(),
                    Component.translatable("msg.mcaactivities.clock_missing_prompt"));
            broadcastChessUpdate(level, match, false);
            data.setDirty();
            return true;
        }

        boolean whiteToMove = match.getPosition().sideToMove() == PieceColor.WHITE;
        if (whiteToMove) {
            meta.whiteClockMs = Math.max(0L, meta.whiteClockMs - 50L);
        } else {
            meta.blackClockMs = Math.max(0L, meta.blackClockMs - 50L);
        }

        long activeRemaining = whiteToMove ? meta.whiteClockMs : meta.blackClockMs;
        if (activeRemaining <= 0L) {
            // Authoritative flag fall (resolved once in server order)
            GameActionResult ff = match.flagFall(match.activePlayerId());
            syncPhysicalClockNow(level, meta, whiteToMove, false, true);
            if (ff.accepted()) {
                finalizeMatch(server, level, data, TabletopGameId.CHESS, match.getMatchId(),
                        List.of(match.getWhiteName(), match.getBlackName()),
                        match.getWhiteName() + " (W) vs " + match.getBlackName() + " (B)",
                        GameEndReason.FLAG_FALL, match.getWinnerId(), match.getSanHistory().size(), now);
                broadcastChessUpdate(level, match, false);
            }
            return true;
        }

        // Mirror to physical clock whenever displayed whole second or active side changes
        long secKey = ((meta.whiteClockMs / 1000L) << 33) ^ ((meta.blackClockMs / 1000L) << 1) ^ (whiteToMove ? 1L : 0L);
        Long prevKey = lastClockSyncedSecKey.get(match.getMatchId());
        if (prevKey == null || prevKey != secKey) {
            lastClockSyncedSecKey.put(match.getMatchId(), secKey);
            syncPhysicalClockNow(level, meta, whiteToMove, true, false);
            updateWorldTabletopHud(level, match, meta);
        }
        return false;
    }

    private void tickConnectFourMatch(MinecraftServer server, ActivitiesSavedData data, ConnectFourMatchState match,
                                      long now, int defaultTimeout) {
        UUID matchId = match.getMatchId();
        ActivitiesSavedData.PersistedMatchMetadata meta = data.matchMeta()
                .computeIfAbsent(matchId, id -> new ActivitiesSavedData.PersistedMatchMetadata(id, TabletopGameId.CONNECT_FOUR));
        ServerLevel level = resolveMatchLevel(server, data, matchId);
        if (level == null) return;
        Optional<BlockPos> anchorPos = resolveAnchorPos(data, matchId);

        if (anchorPos.isPresent() && !level.isLoaded(anchorPos.get())) {
            pauseMatchForUnload(server, data, matchId, meta, now);
            return;
        }
        if (meta.paused) {
            tryResumePausedMatch(level, data, matchId, TabletopGameId.CONNECT_FOUR, match.toTtcGameString(), meta, now);
            return;
        }
        if (!meta.assembled) return;
        meta.activeTicksElapsed++;

        if (anchorPos.isPresent() && ((now + Math.abs(matchId.hashCode())) % 40L == 0L)) {
            if (!verifyBoardFingerprintStillValid(level, anchorPos.get(), C4_RL, meta)) {
                abandonMatchInternal(server, matchId, "board_removed_or_replaced");
                return;
            }
        }

        meta.timeoutRemainingTicks--;
        if (meta.timeoutRemainingTicks <= 0L) {
            match.abandon(GameEndReason.TIMEOUT);
            finalizeMatch(server, level, data, TabletopGameId.CONNECT_FOUR, matchId,
                    List.of(match.getPlayerOneName(), match.getPlayerTwoName()),
                    match.getPlayerOneName() + " (Gold) vs " + match.getPlayerTwoName() + " (Iron)",
                    GameEndReason.TIMEOUT, null, match.getTotalPieces(), now);
            broadcastTtcUpdate(level, "connect_four", matchId, false);
            return;
        }

        if (match.isNpcTurn() && !pendingAiSearches.contains(matchId)
                && matchCooldownUntilTick.getOrDefault(matchId, 0L) <= now) {
            launchNpcConnectFourTurn(server, level, data, match, meta);
        }
    }

    private void tickTicTacToeMatch(MinecraftServer server, ActivitiesSavedData data, TicTacToeMatchState match,
                                    long now, int defaultTimeout) {
        UUID matchId = match.getMatchId();
        ActivitiesSavedData.PersistedMatchMetadata meta = data.matchMeta()
                .computeIfAbsent(matchId, id -> new ActivitiesSavedData.PersistedMatchMetadata(id, TabletopGameId.TIC_TAC_TOE));
        ServerLevel level = resolveMatchLevel(server, data, matchId);
        if (level == null) return;
        Optional<BlockPos> anchorPos = resolveAnchorPos(data, matchId);

        if (anchorPos.isPresent() && !level.isLoaded(anchorPos.get())) {
            pauseMatchForUnload(server, data, matchId, meta, now);
            return;
        }
        if (meta.paused) {
            tryResumePausedMatch(level, data, matchId, TabletopGameId.TIC_TAC_TOE, match.toTtcGameString(), meta, now);
            return;
        }
        if (!meta.assembled) return;
        meta.activeTicksElapsed++;

        if (anchorPos.isPresent() && ((now + Math.abs(matchId.hashCode())) % 40L == 0L)) {
            if (!verifyBoardFingerprintStillValid(level, anchorPos.get(), TTT_RL, meta)) {
                abandonMatchInternal(server, matchId, "board_removed_or_replaced");
                return;
            }
        }

        meta.timeoutRemainingTicks--;
        if (meta.timeoutRemainingTicks <= 0L) {
            match.abandon(GameEndReason.TIMEOUT);
            finalizeMatch(server, level, data, TabletopGameId.TIC_TAC_TOE, matchId,
                    List.of(match.getPlayerOneName(), match.getPlayerTwoName()),
                    match.getPlayerOneName() + " (X) vs " + match.getPlayerTwoName() + " (O)",
                    GameEndReason.TIMEOUT, null, match.getMoveCount(), now);
            broadcastTtcUpdate(level, "tic_tac_toe", matchId, false);
            return;
        }

        if (match.isNpcTurn() && matchCooldownUntilTick.getOrDefault(matchId, 0L) <= now) {
            UUID npcId = match.activePlayerId();
            ChessDifficulty diff = parseDifficulty(meta.difficultyName, defaultDifficultyForGame(TabletopGameId.TIC_TAC_TOE));
            NpcGameProfile.PlayStyle style = deriveNpcStyle(level, npcId, TabletopGameId.TIC_TAC_TOE);
            Random moveRng = new Random(meta.styleSeed ^ (match.getRevision() * 0x9E3779B97F4A7C15L));
            int cell = TicTacToeAi.chooseCell(match, diff, style, moveRng);
            if (cell >= 0) {
                playVillagerMoveChoreography(level, npcId, anchorPos.orElse(null));
                executeTicTacToeMove(level, null, match, cell, match.getRevision(), false);
            }
        }
    }

    private void tickDiceMatch(MinecraftServer server, ActivitiesSavedData data, TavernDiceMatchState dice,
                               long now, int defaultTimeout) {
        UUID matchId = dice.getMatchId();
        ActivitiesSavedData.PersistedMatchMetadata meta = data.matchMeta()
                .computeIfAbsent(matchId, id -> new ActivitiesSavedData.PersistedMatchMetadata(id, TabletopGameId.TAVERN_DICE));
        ServerLevel level = resolveMatchLevel(server, data, matchId);
        if (level == null) return;

        meta.activeTicksElapsed++;
        meta.timeoutRemainingTicks--;
        if (meta.timeoutRemainingTicks <= 0L) {
            dice.abandon(GameEndReason.TIMEOUT);
            finalizeMatch(server, level, data, TabletopGameId.TAVERN_DICE, matchId,
                    dice.getSeats().stream().map(TavernDiceMatchState.Seat::getDisplayName).toList(),
                    "Tavern Dice", GameEndReason.TIMEOUT, null, dice.getCurrentRound(), now);
            broadcastDiceUpdate(level, dice);
            return;
        }

        if (dice.getCurrentSeat().isNpc() && matchCooldownUntilTick.getOrDefault(matchId, 0L) <= now) {
            stepNpcDiceTurn(server, level, data, dice, meta, now);
        }
    }

    // --- Async Off-Thread AI Launches (Chess & Connect Four) ---

    private void launchNpcChessTurn(MinecraftServer server, ServerLevel level, ActivitiesSavedData data,
                                    ChessMatchState match, ActivitiesSavedData.PersistedMatchMetadata meta) {
        UUID matchId = match.getMatchId();
        UUID npcId = match.activePlayerId();
        long expectedRevision = match.getRevision();
        long expectedGen = meta.generation;
        long lifecycleToken = aiWorker.currentLifecycleToken();
        ChessPosition snapshot = match.getPosition();
        long[] repHistory = match.repetitionHistoryForSearch();
        ChessDifficulty diff = parseDifficulty(meta.difficultyName, defaultDifficultyForGame(TabletopGameId.CHESS));
        NpcGameProfile.PlayStyle style = deriveNpcStyle(level, npcId, TabletopGameId.CHESS);
        boolean playerMatch = !match.isWhiteNpc() || !match.isBlackNpc();

        int nodeCap = safeConfigInt(() -> ActivitiesConfig.COMMON.chessSearchNodeBudget.get(), 30000);
        long timeCap = safeConfigInt(() -> ActivitiesConfig.COMMON.chessSearchTimeBudgetMs.get(), 500);
        // Shorten search near flag fall so villagers play promptly under time pressure
        if (meta.clockPaired && !meta.clockMissing) {
            long remMs = snapshot.sideToMove() == PieceColor.WHITE ? meta.whiteClockMs : meta.blackClockMs;
            if (remMs < 15_000L) {
                timeCap = Math.min(timeCap, Math.max(80L, remMs / 25L));
            }
        }
        long seed = meta.styleSeed ^ (expectedRevision * 0x517CC1B727220A95L);

        pendingAiSearches.add(matchId);
        aiWorker.submitChess(matchId, snapshot, repHistory, diff, style, nodeCap, timeCap, seed, playerMatch)
                .whenComplete((result, err) -> server.execute(() -> {
                    pendingAiSearches.remove(matchId);
                    if (aiWorker.currentLifecycleToken() != lifecycleToken) return;
                    ActivitiesSavedData liveData = ActivitiesSavedData.get(server);
                    ChessMatchState live = liveData.chessMatches().get(matchId);
                    ActivitiesSavedData.PersistedMatchMetadata liveMeta = liveData.matchMeta().get(matchId);
                    if (live == null || liveMeta == null || live.getStatus().isTerminal() || liveMeta.paused
                            || liveMeta.hasPendingAnim || live.getRevision() != expectedRevision
                            || liveMeta.generation != expectedGen || !live.activePlayerId().equals(npcId)) {
                        return; // Stale callback cleanly discarded
                    }
                    ServerLevel liveLevel = resolveMatchLevel(server, liveData, matchId);
                    if (liveLevel == null) return;
                    Optional<BlockPos> anchorPos = resolveAnchorPos(liveData, matchId);
                    if (anchorPos.isPresent() && !liveLevel.isLoaded(anchorPos.get())) return;

                    if (err != null) {
                        // Bounded retry on queue saturation; never endless loop
                        matchCooldownUntilTick.put(matchId, liveLevel.getGameTime() + 15L);
                        return;
                    }
                    if (result == null || result.cancelled() || result.bestMove() == null) {
                        return;
                    }
                    metrics.recordChessSearch(result.elapsedMillis());

                    // Reasoned villager draw policy before committing move
                    if (live.getDrawOfferedBy() != null && !live.getDrawOfferedBy().equals(npcId)) {
                        if (ChessDrawPolicy.shouldAcceptDrawOffer(live, result.scoreCentipawns(), style)) {
                            GameActionResult accepted = live.offerOrAcceptDraw(npcId);
                            if (accepted.accepted()) {
                                finalizeMatch(server, liveLevel, liveData, TabletopGameId.CHESS, matchId,
                                        List.of(live.getWhiteName(), live.getBlackName()),
                                        live.getWhiteName() + " (W) vs " + live.getBlackName() + " (B)",
                                        live.getEndReason(), null, live.getSanHistory().size(), liveLevel.getGameTime());
                                broadcastChessUpdate(liveLevel, live, false);
                                return;
                            }
                        } else {
                            live.declinePendingDrawOffer();
                            sayVillagerLine(liveLevel, npcId, otherPlayerId(live, npcId), "dialogue.mcaactivities.chess.draw_declined", liveLevel.getGameTime());
                        }
                    }
                    if ((live.canClaimThreefoldRepetition() || live.canClaimFiftyMoveRule())
                            && ChessDrawPolicy.shouldClaimDraw(live, result.scoreCentipawns(), style)) {
                        GameActionResult claimed = live.claimDraw(npcId);
                        if (claimed.accepted()) {
                            finalizeMatch(server, liveLevel, liveData, TabletopGameId.CHESS, matchId,
                                    List.of(live.getWhiteName(), live.getBlackName()),
                                    live.getWhiteName() + " (W) vs " + live.getBlackName() + " (B)",
                                    live.getEndReason(), null, live.getSanHistory().size(), liveLevel.getGameTime());
                            broadcastChessUpdate(liveLevel, live, false);
                            return;
                        }
                    }

                    playVillagerMoveChoreography(liveLevel, npcId, anchorPos.orElse(null));
                    ChessMove move = result.bestMove();
                    executeChessMove(liveLevel, null, live, move.from(), move.to(), move.promotion(), expectedRevision, false);

                    // Reasoned draw offer (never spammed; cooldown enforced in ChessDrawPolicy)
                    if (!live.getStatus().isTerminal() && !liveMeta.hasPendingAnim && playerMatch
                            && ChessDrawPolicy.shouldOfferDraw(live, result.scoreCentipawns(), style)) {
                        live.offerOrAcceptDraw(npcId);
                        sayVillagerLine(liveLevel, npcId, otherPlayerId(live, npcId), "dialogue.mcaactivities.chess.draw_offer", liveLevel.getGameTime());
                        broadcastChessUpdate(liveLevel, live, false);
                    }
                }));
    }

    private void launchNpcConnectFourTurn(MinecraftServer server, ServerLevel level, ActivitiesSavedData data,
                                          ConnectFourMatchState match, ActivitiesSavedData.PersistedMatchMetadata meta) {
        UUID matchId = match.getMatchId();
        UUID npcId = match.activePlayerId();
        long expectedRevision = match.getRevision();
        long expectedGen = meta.generation;
        long lifecycleToken = aiWorker.currentLifecycleToken();
        ChessDifficulty diff = parseDifficulty(meta.difficultyName, defaultDifficultyForGame(TabletopGameId.CONNECT_FOUR));
        NpcGameProfile.PlayStyle style = deriveNpcStyle(level, npcId, TabletopGameId.CONNECT_FOUR);
        boolean playerMatch = !match.isPlayerOneNpc() || !match.isPlayerTwoNpc();

        int nodeCap = safeConfigInt(() -> ActivitiesConfig.COMMON.connectFourSearchNodeBudget.get(), ConnectFourAi.DEFAULT_NODE_BUDGET);
        long timeCap = safeConfigInt(() -> ActivitiesConfig.COMMON.connectFourSearchTimeBudgetMs.get(), (int) ConnectFourAi.DEFAULT_TIME_BUDGET_MS);
        long seed = meta.styleSeed ^ (expectedRevision * 0x9E3779B97F4A7C15L);

        pendingAiSearches.add(matchId);
        aiWorker.submitConnectFour(matchId, match, diff, style, nodeCap, timeCap, seed, playerMatch)
                .whenComplete((result, err) -> server.execute(() -> {
                    pendingAiSearches.remove(matchId);
                    if (aiWorker.currentLifecycleToken() != lifecycleToken) return;
                    ActivitiesSavedData liveData = ActivitiesSavedData.get(server);
                    ConnectFourMatchState live = liveData.connectFourMatches().get(matchId);
                    ActivitiesSavedData.PersistedMatchMetadata liveMeta = liveData.matchMeta().get(matchId);
                    if (live == null || liveMeta == null || live.getStatus().isTerminal() || liveMeta.paused
                            || live.getRevision() != expectedRevision || liveMeta.generation != expectedGen
                            || !live.activePlayerId().equals(npcId)) {
                        return;
                    }
                    ServerLevel liveLevel = resolveMatchLevel(server, liveData, matchId);
                    if (liveLevel == null) return;
                    Optional<BlockPos> anchorPos = resolveAnchorPos(liveData, matchId);
                    if (anchorPos.isPresent() && !liveLevel.isLoaded(anchorPos.get())) return;
                    if (err != null) {
                        matchCooldownUntilTick.put(matchId, liveLevel.getGameTime() + 15L);
                        return;
                    }
                    if (result == null || result.cancelled() || result.bestColumn() < 0) return;

                    playVillagerMoveChoreography(liveLevel, npcId, anchorPos.orElse(null));
                    executeConnectFourMove(liveLevel, null, live, result.bestColumn(), expectedRevision, false);
                }));
    }

    // --- Single Unified Transactional Move Execution ---

    private GameActionResult executeChessMove(ServerLevel level, ServerPlayer humanActor, ChessMatchState match,
                                              int from, int to, PieceType promo, long expectedRevision, boolean fromWorld) {
        MinecraftServer server = level.getServer();
        ActivitiesSavedData data = ActivitiesSavedData.get(server);
        UUID matchId = match.getMatchId();
        ActivitiesSavedData.PersistedMatchMetadata meta = data.matchMeta()
                .computeIfAbsent(matchId, id -> new ActivitiesSavedData.PersistedMatchMetadata(id, TabletopGameId.CHESS));

        if (match.getStatus().isTerminal()) {
            return GameActionResult.rejected("game.mcaactivities.already_finished", match.getRevision());
        }
        if (meta.paused || meta.hasPendingAnim) {
            return GameActionResult.rejected("msg.mcaactivities.board_animating", match.getRevision());
        }
        UUID actorId = humanActor != null ? humanActor.getUUID() : match.activePlayerId();
        if (!match.isParticipant(actorId)) {
            return GameActionResult.rejected("game.mcaactivities.not_participant", match.getRevision());
        }
        if (!match.activePlayerId().equals(actorId)) {
            return GameActionResult.rejected("game.mcaactivities.not_your_turn", match.getRevision());
        }
        if (match.getRevision() != expectedRevision) {
            return GameActionResult.rejected("game.mcaactivities.stale_revision", match.getRevision());
        }

        // Compute candidate transition on a copy first (never partially mutate!)
        ChessMatchState candidate = match.copy();
        ChessMove matchedMove = findLegalChessMove(candidate.getPosition(), from, to, promo);
        if (matchedMove == null) {
            return GameActionResult.rejected("game.mcaactivities.illegal_move", match.getRevision());
        }
        GameActionResult candRes = candidate.submitMove(actorId, from, to, matchedMove.promotion(), expectedRevision);
        if (!candRes.accepted()) {
            return candRes;
        }

        // Clear any pending human promotion prompt once resolved
        meta.hasPendingHumanPromo = false;
        meta.pendingPromoFrom = -1;
        meta.pendingPromoTo = -1;

        Optional<BlockPos> anchorPos = resolveAnchorPos(data, matchId);
        if (anchorPos.isPresent()) {
            BlockPos pos = anchorPos.get();
            if (!level.isLoaded(pos)) {
                return GameActionResult.rejected("msg.mcaactivities.board_unloaded", match.getRevision());
            }
            TabletopBoardBridge bridge = findBridgeForBoard(level, pos, CHESS_RL);
            if (bridge != null) {
                if (!verifyBoardFingerprintStillValid(level, pos, CHESS_RL, meta)) {
                    abandonMatchInternal(server, matchId, "board_removed_or_replaced");
                    return GameActionResult.rejected("msg.mcaactivities.board_changed", match.getRevision());
                }
                Optional<String> physPre = bridge.readBoardState(level, pos, CHESS_RL);
                if (physPre.isPresent() && !boardStatesEquivalent(TabletopGameId.CHESS, physPre.get(), match.getPosition().toFen())) {
                    suspendForPhysicalMismatch(server, level, data, matchId, meta, "chess_pre_state_mismatch", level.getGameTime());
                    return GameActionResult.rejected("msg.mcaactivities.board_sync_paused", match.getRevision());
                }

                char promoCh = matchedMove.promotion() == null ? '\0' : matchedMove.promotion().lowerChar();
                boolean isCheckmate = candidate.getEndReason() == GameEndReason.CHECKMATE;
                TabletopBoardBridge.MoveCommand cmd = new TabletopBoardBridge.MoveCommand(
                        CHESS_RL, matchedMove.from(), matchedMove.to(), promoCh,
                        matchedMove.capture(), matchedMove.enPassant(), isCheckmate, isCheckmate,
                        candidate.hasWhiteCastled(), candidate.hasBlackCastled(),
                        candidate.getPosition().toFen(), humanActor);

                TabletopBoardBridge.MoveApplyResult applied = bridge.applyTypedMove(level, pos, cmd);
                if (!applied.applied()) {
                    suspendForPhysicalMismatch(server, level, data, matchId, meta,
                            "chess_apply_failed:" + applied.failureReason(), level.getGameTime());
                    return GameActionResult.rejected("msg.mcaactivities.board_sync_paused", match.getRevision());
                }
                if (applied.pendingAnimation()) {
                    // Reserve pending transition, pause clock during animation, block further moves until verified!
                    aiWorker.cancelMatchSearch(matchId);
                    meta.hasPendingAnim = true;
                    meta.pendingAnimFrom = matchedMove.from();
                    meta.pendingAnimTo = matchedMove.to();
                    meta.pendingAnimPromo = promoCh;
                    meta.pendingAnimPreState = match.getPosition().toFen();
                    meta.pendingAnimPostState = candidate.getPosition().toFen();
                    meta.pendingAnimDeadlineMs = System.currentTimeMillis() + applied.animationDurationMs();
                    pendingAnimations.put(matchId, new PendingAnimRuntime(
                            actorId, humanActor != null, matchedMove.from(), matchedMove.to(), promoCh,
                            matchedMove.capture(), matchedMove.enPassant(), isCheckmate,
                            candidate.getPosition().toFen(), expectedRevision));
                    if (meta.clockPaired && !meta.clockMissing) {
                        syncPhysicalClockNow(level, meta, match.getPosition().sideToMove() == PieceColor.WHITE, false, false);
                    }
                    data.setDirty();
                    return GameActionResult.ok(match.getRevision(), false, GameEndReason.NONE, null);
                }
                // Immediate write verified on readback
                if (!applied.readbackState().isBlank()
                        && !boardStatesEquivalent(TabletopGameId.CHESS, applied.readbackState(), candidate.getPosition().toFen())) {
                    suspendForPhysicalMismatch(server, level, data, matchId, meta, "chess_immediate_readback_mismatch", level.getGameTime());
                    return GameActionResult.rejected("msg.mcaactivities.board_sync_paused", match.getRevision());
                }
            } else {
                bindNativeBlockEntity(level, pos, matchId, candidate.getPosition().toFen(), matchedMove.from(), matchedMove.to());
            }
        }

        // Commit authoritative state once
        GameActionResult committed = match.submitMove(actorId, matchedMove.from(), matchedMove.to(),
                matchedMove.promotion(), expectedRevision);
        if (committed.accepted()) {
            onChessMoveCommitted(server, level, data, match, meta,
                    matchedMove.from(), matchedMove.to(), matchedMove.capture(), committed, level.getGameTime());
        }
        return committed;
    }

    private void onChessMoveCommitted(MinecraftServer server, ServerLevel level, ActivitiesSavedData data,
                                      ChessMatchState match, ActivitiesSavedData.PersistedMatchMetadata meta,
                                      int from, int to, boolean capture, GameActionResult res, long now) {
        UUID matchId = match.getMatchId();
        aiWorker.cancelMatchSearch(matchId);
        meta.timeoutRemainingTicks = safeConfigInt(() -> ActivitiesConfig.COMMON.gameTurnTimeoutTicks.get(), 6000);
        long delay = 18L;
        if (meta.clockPaired && !meta.clockMissing) {
            boolean whiteNow = match.getPosition().sideToMove() == PieceColor.WHITE;
            long rem = whiteNow ? meta.whiteClockMs : meta.blackClockMs;
            if (rem < 15_000L) delay = 6L;
            syncPhysicalClockNow(level, meta, whiteNow, !res.gameEnded(), false);
        }
        matchCooldownUntilTick.put(matchId, now + delay);

        Optional<BlockPos> anchor = resolveAnchorPos(data, matchId);
        anchor.ifPresent(p -> bindNativeBlockEntity(level, p, matchId, match.getPosition().toFen(), from, to));
        playChessMoveFeedback(level, match, capture, res, now);

        if (res.gameEnded()) {
            finalizeMatch(server, level, data, TabletopGameId.CHESS, matchId,
                    List.of(match.getWhiteName(), match.getBlackName()),
                    match.getWhiteName() + " (W) vs " + match.getBlackName() + " (B)",
                    match.getEndReason(), match.getWinnerId(), match.getSanHistory().size(), now);
        }
        broadcastChessUpdate(level, match, false);
        updateWorldTabletopHud(level, match, meta);
        data.setDirty();
    }

    private GameActionResult executeConnectFourMove(ServerLevel level, ServerPlayer humanActor, ConnectFourMatchState match,
                                                    int col, long expectedRevision, boolean fromWorld) {
        MinecraftServer server = level.getServer();
        ActivitiesSavedData data = ActivitiesSavedData.get(server);
        UUID matchId = match.getMatchId();
        ActivitiesSavedData.PersistedMatchMetadata meta = data.matchMeta()
                .computeIfAbsent(matchId, id -> new ActivitiesSavedData.PersistedMatchMetadata(id, TabletopGameId.CONNECT_FOUR));

        if (match.getStatus().isTerminal()) {
            return GameActionResult.rejected("game.mcaactivities.already_finished", match.getRevision());
        }
        if (meta.paused) {
            return GameActionResult.rejected("msg.mcaactivities.match_paused", match.getRevision());
        }
        UUID actorId = humanActor != null ? humanActor.getUUID() : match.activePlayerId();
        if (!match.isParticipant(actorId)) {
            return GameActionResult.rejected("game.mcaactivities.not_participant", match.getRevision());
        }
        if (!match.activePlayerId().equals(actorId)) {
            return GameActionResult.rejected("game.mcaactivities.not_your_turn", match.getRevision());
        }
        if (match.getRevision() != expectedRevision) {
            return GameActionResult.rejected("game.mcaactivities.stale_revision", match.getRevision());
        }

        ConnectFourMatchState candidate = match.copy();
        GameActionResult candRes = candidate.dropPiece(actorId, col, expectedRevision);
        if (!candRes.accepted()) {
            if (humanActor != null) {
                humanActor.displayClientMessage(Component.translatable(candRes.messageKey()), true);
                sendC4ToPlayer(humanActor, match, meta, false);
            }
            return candRes;
        }

        Optional<BlockPos> anchorPos = resolveAnchorPos(data, matchId);
        if (anchorPos.isPresent()) {
            BlockPos pos = anchorPos.get();
            if (!level.isLoaded(pos)) {
                return GameActionResult.rejected("msg.mcaactivities.board_unloaded", match.getRevision());
            }
            TabletopBoardBridge bridge = findBridgeForBoard(level, pos, C4_RL);
            if (bridge != null) {
                if (!verifyBoardFingerprintStillValid(level, pos, C4_RL, meta)) {
                    abandonMatchInternal(server, matchId, "board_removed_or_replaced");
                    return GameActionResult.rejected("msg.mcaactivities.board_changed", match.getRevision());
                }
                Optional<String> physPre = bridge.readBoardState(level, pos, C4_RL);
                if (physPre.isPresent() && !physPre.get().equals(match.toTtcGameString())) {
                    suspendForPhysicalMismatch(server, level, data, matchId, meta, "c4_pre_state_mismatch", level.getGameTime());
                    return GameActionResult.rejected("msg.mcaactivities.board_sync_paused", match.getRevision());
                }
                boolean victory = candRes.gameEnded() && candidate.getWinnerId() != null;
                TabletopBoardBridge.MoveCommand cmd = new TabletopBoardBridge.MoveCommand(
                        C4_RL, col, candidate.getLastLandingRow(), '\0',
                        false, false, false, victory, false, false,
                        candidate.toTtcGameString(), humanActor);
                TabletopBoardBridge.MoveApplyResult applied = bridge.applyTypedMove(level, pos, cmd);
                if (!applied.applied()) {
                    suspendForPhysicalMismatch(server, level, data, matchId, meta,
                            "c4_apply_failed:" + applied.failureReason(), level.getGameTime());
                    return GameActionResult.rejected("msg.mcaactivities.board_sync_paused", match.getRevision());
                }
            }
        }

        GameActionResult committed = match.dropPiece(actorId, col, expectedRevision);
        if (committed.accepted()) {
            long now = level.getGameTime();
            aiWorker.cancelMatchSearch(matchId);
            meta.timeoutRemainingTicks = safeConfigInt(() -> ActivitiesConfig.COMMON.gameTurnTimeoutTicks.get(), 6000);
            matchCooldownUntilTick.put(matchId, now + 18L);
            playAnchoredSound(level, matchId, ModSounds.CHESS_MOVE.get());

            if (committed.gameEnded()) {
                finalizeMatch(server, level, data, TabletopGameId.CONNECT_FOUR, matchId,
                        List.of(match.getPlayerOneName(), match.getPlayerTwoName()),
                        match.getPlayerOneName() + " (Gold) vs " + match.getPlayerTwoName() + " (Iron)",
                        match.getEndReason(), match.getWinnerId(), match.getTotalPieces(), now);
            }
            broadcastTtcUpdate(level, "connect_four", matchId, false);
            updateWorldC4Hud(level, match, meta);
            data.setDirty();
        }
        return committed;
    }

    private GameActionResult executeTicTacToeMove(ServerLevel level, ServerPlayer humanActor, TicTacToeMatchState match,
                                                  int cell, long expectedRevision, boolean fromWorld) {
        MinecraftServer server = level.getServer();
        ActivitiesSavedData data = ActivitiesSavedData.get(server);
        UUID matchId = match.getMatchId();
        ActivitiesSavedData.PersistedMatchMetadata meta = data.matchMeta()
                .computeIfAbsent(matchId, id -> new ActivitiesSavedData.PersistedMatchMetadata(id, TabletopGameId.TIC_TAC_TOE));

        if (match.getStatus().isTerminal()) {
            return GameActionResult.rejected("game.mcaactivities.already_finished", match.getRevision());
        }
        if (meta.paused) {
            return GameActionResult.rejected("msg.mcaactivities.match_paused", match.getRevision());
        }
        UUID actorId = humanActor != null ? humanActor.getUUID() : match.activePlayerId();
        if (!match.isParticipant(actorId)) {
            return GameActionResult.rejected("game.mcaactivities.not_participant", match.getRevision());
        }
        if (!match.activePlayerId().equals(actorId)) {
            return GameActionResult.rejected("game.mcaactivities.not_your_turn", match.getRevision());
        }
        if (match.getRevision() != expectedRevision) {
            return GameActionResult.rejected("game.mcaactivities.stale_revision", match.getRevision());
        }

        TicTacToeMatchState candidate = match.copy();
        GameActionResult candRes = candidate.playCell(actorId, cell, expectedRevision);
        if (!candRes.accepted()) {
            if (humanActor != null) {
                humanActor.displayClientMessage(Component.translatable(candRes.messageKey()), true);
                sendTtcToPlayer(humanActor, match, meta, false);
            }
            return candRes;
        }

        Optional<BlockPos> anchorPos = resolveAnchorPos(data, matchId);
        if (anchorPos.isPresent()) {
            BlockPos pos = anchorPos.get();
            if (!level.isLoaded(pos)) {
                return GameActionResult.rejected("msg.mcaactivities.board_unloaded", match.getRevision());
            }
            TabletopBoardBridge bridge = findBridgeForBoard(level, pos, TTT_RL);
            if (bridge != null) {
                if (!verifyBoardFingerprintStillValid(level, pos, TTT_RL, meta)) {
                    abandonMatchInternal(server, matchId, "board_removed_or_replaced");
                    return GameActionResult.rejected("msg.mcaactivities.board_changed", match.getRevision());
                }
                Optional<String> physPre = bridge.readBoardState(level, pos, TTT_RL);
                if (physPre.isPresent() && !physPre.get().equals(match.toTtcGameString())) {
                    suspendForPhysicalMismatch(server, level, data, matchId, meta, "ttt_pre_state_mismatch", level.getGameTime());
                    return GameActionResult.rejected("msg.mcaactivities.board_sync_paused", match.getRevision());
                }
                boolean victory = candRes.gameEnded() && candidate.getWinnerId() != null;
                TabletopBoardBridge.MoveCommand cmd = new TabletopBoardBridge.MoveCommand(
                        TTT_RL, cell, -1, '\0',
                        false, false, false, victory, false, false,
                        candidate.toTtcGameString(), humanActor);
                TabletopBoardBridge.MoveApplyResult applied = bridge.applyTypedMove(level, pos, cmd);
                if (!applied.applied()) {
                    suspendForPhysicalMismatch(server, level, data, matchId, meta,
                            "ttt_apply_failed:" + applied.failureReason(), level.getGameTime());
                    return GameActionResult.rejected("msg.mcaactivities.board_sync_paused", match.getRevision());
                }
            }
        }

        GameActionResult committed = match.playCell(actorId, cell, expectedRevision);
        if (committed.accepted()) {
            long now = level.getGameTime();
            meta.timeoutRemainingTicks = safeConfigInt(() -> ActivitiesConfig.COMMON.gameTurnTimeoutTicks.get(), 6000);
            matchCooldownUntilTick.put(matchId, now + 16L);
            playAnchoredSound(level, matchId, ModSounds.CHESS_MOVE.get());

            if (committed.gameEnded()) {
                // Uses ACTUAL moveCount (never hardcoded 9!)
                finalizeMatch(server, level, data, TabletopGameId.TIC_TAC_TOE, matchId,
                        List.of(match.getPlayerOneName(), match.getPlayerTwoName()),
                        match.getPlayerOneName() + " (X) vs " + match.getPlayerTwoName() + " (O)",
                        match.getEndReason(), match.getWinnerId(), match.getMoveCount(), now);
            }
            broadcastTtcUpdate(level, "tic_tac_toe", matchId, false);
            updateWorldTttHud(level, match, meta);
            data.setDirty();
        }
        return committed;
    }

    // --- C2S Packet Handlers (Explicit Enum Dispatch — Zero Fallthrough!) ---

    public void handleChessPacket(ServerPlayer player, C2SChessActionPacket pkt) {
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        if (!activityManager.getRateLimiter().tryConsume(player.getUUID(), now)) return;

        ActivitiesSavedData data = ActivitiesSavedData.get(player.server);
        ChessMatchState match = data.chessMatches().get(pkt.matchId());
        if (match == null) {
            if (pkt.action() == C2SChessActionPacket.Action.REMATCH) {
                attemptRematchFromContext(player, pkt.matchId());
            }
            return;
        }
        ActivitiesSavedData.PersistedMatchMetadata meta = data.matchMeta().get(match.getMatchId());
        ServerLevel matchLevel = resolveMatchLevel(player.server, data, match.getMatchId());
        if (matchLevel == null) matchLevel = level;

        switch (pkt.action()) {
            case REMATCH -> {
                if (!match.getStatus().isTerminal() || !match.isParticipant(player.getUUID())) {
                    player.displayClientMessage(Component.translatable("game.mcaactivities.illegal_move"), true);
                    sendChessToPlayer(player, match, meta, false);
                    return;
                }
                attemptRematchFromContext(player, match.getMatchId());
            }
            case CONTINUE_UNTIMED -> {
                if (!match.isParticipant(player.getUUID()) || meta == null || !meta.clockMissing) return;
                meta.clockPaired = false;
                meta.clockMissing = false;
                meta.paused = false;
                meta.pauseExpiresTick = 0L;
                meta.timeoutRemainingTicks = safeConfigInt(() -> ActivitiesConfig.COMMON.gameTurnTimeoutTicks.get(), 6000);
                broadcastChessUpdate(matchLevel, match, false);
                updateWorldTabletopHud(matchLevel, match, meta);
                data.setDirty();
            }
            case SELECT_SQUARE -> {
                if (!Square.isValid(pkt.fromSquare())) {
                    player.displayClientMessage(Component.translatable("game.mcaactivities.illegal_move"), true);
                    return;
                }
                Optional<BlockPos> anchor = resolveAnchorPos(data, match.getMatchId());
                if (anchor.isPresent() && matchLevel.isLoaded(anchor.get())) {
                    handleWorldChessSquareClick(matchLevel, player, match, meta, anchor.get(), pkt.fromSquare());
                }
            }
            case MOVE -> {
                if (!Square.isValid(pkt.fromSquare()) || !Square.isValid(pkt.toSquare())
                        || !isValidPromotionChar(pkt.promotionChar())) {
                    player.displayClientMessage(Component.translatable("game.mcaactivities.illegal_move"), true);
                    sendChessToPlayer(player, match, meta, false);
                    return;
                }
                if (pkt.expectedRevision() <= 0L) {
                    player.displayClientMessage(Component.translatable("game.mcaactivities.stale_revision"), true);
                    sendChessToPlayer(player, match, meta, false);
                    return;
                }
                PieceType promo = pkt.promotionChar() == '\0' ? null : PieceType.fromPromoChar(pkt.promotionChar());
                GameActionResult res = executeChessMove(matchLevel, player, match,
                        pkt.fromSquare(), pkt.toSquare(), promo, pkt.expectedRevision(), false);
                if (!res.accepted()) {
                    player.displayClientMessage(Component.translatable(res.messageKey()), true);
                    sendChessToPlayer(player, match, meta, false);
                }
            }
            case OFFER_OR_ACCEPT_DRAW -> {
                if (!match.isParticipant(player.getUUID())) {
                    player.displayClientMessage(Component.translatable("game.mcaactivities.not_participant"), true);
                    return;
                }
                GameActionResult res = match.offerOrAcceptDraw(player.getUUID());
                if (res.accepted()) {
                    // Draw request NEVER resets move timeout/clock!
                    if (res.gameEnded()) {
                        finalizeMatch(player.server, matchLevel, data, TabletopGameId.CHESS, match.getMatchId(),
                                List.of(match.getWhiteName(), match.getBlackName()),
                                match.getWhiteName() + " (W) vs " + match.getBlackName() + " (B)",
                                match.getEndReason(), null, match.getSanHistory().size(), now);
                    }
                    broadcastChessUpdate(matchLevel, match, false);
                    data.setDirty();
                } else {
                    player.displayClientMessage(Component.translatable(res.messageKey()), true);
                    sendChessToPlayer(player, match, meta, false);
                }
            }
            case CLAIM_DRAW -> {
                if (!match.isParticipant(player.getUUID())) {
                    player.displayClientMessage(Component.translatable("game.mcaactivities.not_participant"), true);
                    return;
                }
                GameActionResult res = match.claimDraw(player.getUUID());
                if (res.accepted()) {
                    if (res.gameEnded()) {
                        finalizeMatch(player.server, matchLevel, data, TabletopGameId.CHESS, match.getMatchId(),
                                List.of(match.getWhiteName(), match.getBlackName()),
                                match.getWhiteName() + " (W) vs " + match.getBlackName() + " (B)",
                                match.getEndReason(), null, match.getSanHistory().size(), now);
                    }
                    broadcastChessUpdate(matchLevel, match, false);
                    data.setDirty();
                } else {
                    player.displayClientMessage(Component.translatable(res.messageKey()), true);
                    sendChessToPlayer(player, match, meta, false);
                }
            }
            case RESIGN -> {
                if (!match.isParticipant(player.getUUID())) {
                    player.displayClientMessage(Component.translatable("game.mcaactivities.not_participant"), true);
                    return;
                }
                GameActionResult res = match.resign(player.getUUID());
                if (res.accepted()) {
                    finalizeMatch(player.server, matchLevel, data, TabletopGameId.CHESS, match.getMatchId(),
                            List.of(match.getWhiteName(), match.getBlackName()),
                            match.getWhiteName() + " (W) vs " + match.getBlackName() + " (B)",
                            match.getEndReason(), match.getWinnerId(), match.getSanHistory().size(), now);
                    broadcastChessUpdate(matchLevel, match, false);
                    data.setDirty();
                } else {
                    player.displayClientMessage(Component.translatable(res.messageKey()), true);
                    sendChessToPlayer(player, match, meta, false);
                }
            }
        }
    }

    public void handleTtcPacket(ServerPlayer player, C2STtcGameActionPacket pkt) {
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        if (!activityManager.getRateLimiter().tryConsume(player.getUUID(), now)) return;
        ActivitiesSavedData data = ActivitiesSavedData.get(player.server);

        if ("connect_four".equals(pkt.gameType())) {
            ConnectFourMatchState m = data.connectFourMatches().get(pkt.matchId());
            if (m == null) {
                if (pkt.action() == C2STtcGameActionPacket.Action.REMATCH) {
                    attemptRematchFromContext(player, pkt.matchId());
                }
                return;
            }
            ServerLevel matchLevel = resolveMatchLevel(player.server, data, m.getMatchId());
            if (matchLevel == null) matchLevel = level;
            ActivitiesSavedData.PersistedMatchMetadata meta = data.matchMeta().get(m.getMatchId());

            switch (pkt.action()) {
                case REMATCH -> {
                    if (!m.getStatus().isTerminal() || !m.isParticipant(player.getUUID())) {
                        player.displayClientMessage(Component.translatable("game.mcaactivities.illegal_move"), true);
                        sendC4ToPlayer(player, m, meta, false);
                        return;
                    }
                    attemptRematchFromContext(player, m.getMatchId());
                }
                case RESIGN -> {
                    if (!m.isParticipant(player.getUUID())) {
                        player.displayClientMessage(Component.translatable("game.mcaactivities.not_participant"), true);
                        return;
                    }
                    GameActionResult res = m.resign(player.getUUID());
                    if (res.accepted()) {
                        finalizeMatch(player.server, matchLevel, data, TabletopGameId.CONNECT_FOUR, m.getMatchId(),
                                List.of(m.getPlayerOneName(), m.getPlayerTwoName()),
                                m.getPlayerOneName() + " (Gold) vs " + m.getPlayerTwoName() + " (Iron)",
                                m.getEndReason(), m.getWinnerId(), m.getTotalPieces(), now);
                        broadcastTtcUpdate(matchLevel, "connect_four", m.getMatchId(), false);
                        data.setDirty();
                    }
                }
                case PLAY -> {
                    if (pkt.cellOrColumn() < 0 || pkt.cellOrColumn() >= ConnectFourMatchState.COLS) {
                        player.displayClientMessage(Component.translatable("game.mcaactivities.illegal_move"), true);
                        sendC4ToPlayer(player, m, meta, false);
                        return;
                    }
                    if (pkt.expectedRevision() <= 0L) {
                        player.displayClientMessage(Component.translatable("game.mcaactivities.stale_revision"), true);
                        sendC4ToPlayer(player, m, meta, false);
                        return;
                    }
                    GameActionResult res = executeConnectFourMove(matchLevel, player, m,
                            pkt.cellOrColumn(), pkt.expectedRevision(), false);
                    if (!res.accepted()) {
                        player.displayClientMessage(Component.translatable(res.messageKey()), true);
                        sendC4ToPlayer(player, m, meta, false);
                    }
                }
            }
        } else if ("tic_tac_toe".equals(pkt.gameType())) {
            TicTacToeMatchState m = data.ticTacToeMatches().get(pkt.matchId());
            if (m == null) {
                if (pkt.action() == C2STtcGameActionPacket.Action.REMATCH) {
                    attemptRematchFromContext(player, pkt.matchId());
                }
                return;
            }
            ServerLevel matchLevel = resolveMatchLevel(player.server, data, m.getMatchId());
            if (matchLevel == null) matchLevel = level;
            ActivitiesSavedData.PersistedMatchMetadata meta = data.matchMeta().get(m.getMatchId());

            switch (pkt.action()) {
                case REMATCH -> {
                    if (!m.getStatus().isTerminal() || !m.isParticipant(player.getUUID())) {
                        player.displayClientMessage(Component.translatable("game.mcaactivities.illegal_move"), true);
                        sendTtcToPlayer(player, m, meta, false);
                        return;
                    }
                    attemptRematchFromContext(player, m.getMatchId());
                }
                case RESIGN -> {
                    if (!m.isParticipant(player.getUUID())) {
                        player.displayClientMessage(Component.translatable("game.mcaactivities.not_participant"), true);
                        return;
                    }
                    GameActionResult res = m.resign(player.getUUID());
                    if (res.accepted()) {
                        finalizeMatch(player.server, matchLevel, data, TabletopGameId.TIC_TAC_TOE, m.getMatchId(),
                                List.of(m.getPlayerOneName(), m.getPlayerTwoName()),
                                m.getPlayerOneName() + " (X) vs " + m.getPlayerTwoName() + " (O)",
                                m.getEndReason(), m.getWinnerId(), m.getMoveCount(), now);
                        broadcastTtcUpdate(matchLevel, "tic_tac_toe", m.getMatchId(), false);
                        data.setDirty();
                    }
                }
                case PLAY -> {
                    if (pkt.cellOrColumn() < 0 || pkt.cellOrColumn() >= 9) {
                        player.displayClientMessage(Component.translatable("game.mcaactivities.illegal_move"), true);
                        sendTtcToPlayer(player, m, meta, false);
                        return;
                    }
                    if (pkt.expectedRevision() <= 0L) {
                        player.displayClientMessage(Component.translatable("game.mcaactivities.stale_revision"), true);
                        sendTtcToPlayer(player, m, meta, false);
                        return;
                    }
                    GameActionResult res = executeTicTacToeMove(matchLevel, player, m,
                            pkt.cellOrColumn(), pkt.expectedRevision(), false);
                    if (!res.accepted()) {
                        player.displayClientMessage(Component.translatable(res.messageKey()), true);
                        sendTtcToPlayer(player, m, meta, false);
                    }
                }
            }
        }
    }

    public void handleDicePacket(ServerPlayer player, C2SDiceActionPacket pkt) {
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        if (!activityManager.getRateLimiter().tryConsume(player.getUUID(), now)) return;
        ActivitiesSavedData data = ActivitiesSavedData.get(player.server);
        TavernDiceMatchState dice = data.diceMatches().get(pkt.matchId());
        if (dice == null) return;
        ActivitiesSavedData.PersistedMatchMetadata meta = data.matchMeta().get(dice.getMatchId());

        if (pkt.action() == C2SDiceActionPacket.Action.REMATCH) {
            if (!dice.getStatus().isTerminal() || !dice.isParticipant(player.getUUID())) {
                player.displayClientMessage(Component.translatable("game.mcaactivities.illegal_move"), true);
                return;
            }
            UUID nextId = UUID.randomUUID();
            TavernDiceMatchState rematch = dice.createRematch(nextId, new Random());
            data.diceMatches().put(nextId, rematch);
            var anchor = data.matchAnchors().get(dice.getMatchId());
            if (anchor != null) data.matchAnchors().put(nextId, anchor);
            ActivitiesSavedData.PersistedMatchMetadata nextMeta = new ActivitiesSavedData.PersistedMatchMetadata(nextId, TabletopGameId.TAVERN_DICE);
            nextMeta.assembled = true;
            nextMeta.timeoutRemainingTicks = safeConfigInt(() -> ActivitiesConfig.COMMON.gameTurnTimeoutTicks.get(), 6000);
            data.matchMeta().put(nextId, nextMeta);
            broadcastDiceUpdate(level, rematch);
            data.setDirty();
            return;
        }

        if (pkt.action() != C2SDiceActionPacket.Action.RESIGN && pkt.expectedRevision() <= 0L) {
            player.displayClientMessage(Component.translatable("game.mcaactivities.stale_revision"), true);
            sendDiceToPlayer(player, dice);
            return;
        }
        GameActionResult res = switch (pkt.action()) {
            case ROLL -> dice.rollInitial(player.getUUID(), pkt.expectedRevision());
            case KEEP -> dice.keepRoll(player.getUUID(), pkt.expectedRevision());
            case REROLL_A -> dice.rerollDie(player.getUUID(), 0, pkt.expectedRevision());
            case REROLL_B -> dice.rerollDie(player.getUUID(), 1, pkt.expectedRevision());
            case RESIGN -> dice.resign(player.getUUID());
            default -> GameActionResult.rejected("game.mcaactivities.illegal_move", dice.getRevision());
        };

        if (res.accepted()) {
            if (meta != null) {
                meta.timeoutRemainingTicks = safeConfigInt(() -> ActivitiesConfig.COMMON.gameTurnTimeoutTicks.get(), 6000);
            }
            matchCooldownUntilTick.put(dice.getMatchId(), now + 22L);
            if (pkt.action() == C2SDiceActionPacket.Action.ROLL) {
                playAnchoredSound(level, dice.getMatchId(), ModSounds.DICE_ROLL.get());
            } else if (pkt.action() == C2SDiceActionPacket.Action.REROLL_A || pkt.action() == C2SDiceActionPacket.Action.REROLL_B) {
                playAnchoredSound(level, dice.getMatchId(), ModSounds.DICE_CUP_SHAKE.get());
            }
            if (res.gameEnded()) {
                finalizeMatch(player.server, level, data, TabletopGameId.TAVERN_DICE, dice.getMatchId(),
                        dice.getSeats().stream().map(TavernDiceMatchState.Seat::getDisplayName).toList(),
                        "Tavern Dice", dice.getEndReason(), dice.getWinnerId(), dice.getCurrentRound(), now);
            }
            broadcastDiceUpdate(level, dice);
            data.setDirty();
        } else {
            player.displayClientMessage(Component.translatable(res.messageKey()), true);
            sendDiceToPlayer(player, dice);
        }
    }

    // --- Quick World-First Controls (Optional Screen, Quick Rematch/Resign/Draw) ---

    public void openActiveBoardScreenForPlayer(ServerPlayer player, UUID preferredMatchId) {
        ActivitiesSavedData data = ActivitiesSavedData.get(player.server);
        UUID matchId = preferredMatchId;
        if (matchId == null || (matchId.getMostSignificantBits() == 0L && matchId.getLeastSignificantBits() == 0L)) {
            matchId = findMostRecentMatchForPlayer(data, player.getUUID()).orElse(null);
        }
        if (matchId == null) {
            player.displayClientMessage(Component.translatable("msg.mcaactivities.match_not_found"), true);
            return;
        }
        ActivitiesSavedData.PersistedMatchMetadata meta = data.matchMeta().get(matchId);
        ChessMatchState cm = data.chessMatches().get(matchId);
        if (cm != null) {
            sendChessToPlayer(player, cm, meta, true);
            return;
        }
        ConnectFourMatchState c4 = data.connectFourMatches().get(matchId);
        if (c4 != null) {
            sendC4ToPlayer(player, c4, meta, true);
            return;
        }
        TicTacToeMatchState ttt = data.ticTacToeMatches().get(matchId);
        if (ttt != null) {
            sendTtcToPlayer(player, ttt, meta, true);
            return;
        }
        TavernDiceMatchState dm = data.diceMatches().get(matchId);
        if (dm != null) {
            sendDiceToPlayer(player, dm);
        }
    }

    public void handleQuickControl(ServerPlayer player, UUID targetMatchId,
                                   dev.otectus.mcaactivities.network.packets.C2SActivityControlPacket.Action action) {
        ActivitiesSavedData data = ActivitiesSavedData.get(player.server);
        UUID mid = (targetMatchId != null && !(targetMatchId.getMostSignificantBits() == 0L && targetMatchId.getLeastSignificantBits() == 0L))
                ? targetMatchId : findMostRecentMatchForPlayer(data, player.getUUID()).orElse(null);
        if (mid == null) return;

        switch (action) {
            case OPEN_ACTIVE_BOARD_SCREEN -> openActiveBoardScreenForPlayer(player, mid);
            case QUICK_REMATCH -> attemptRematchFromContext(player, mid);
            case QUICK_RESIGN -> {
                if (data.chessMatches().containsKey(mid)) {
                    handleChessPacket(player, new C2SChessActionPacket(mid, C2SChessActionPacket.Action.RESIGN, -1, -1, '\0', 0L));
                } else if (data.connectFourMatches().containsKey(mid)) {
                    handleTtcPacket(player, new C2STtcGameActionPacket(mid, "connect_four", C2STtcGameActionPacket.Action.RESIGN, -1, 0L));
                } else if (data.ticTacToeMatches().containsKey(mid)) {
                    handleTtcPacket(player, new C2STtcGameActionPacket(mid, "tic_tac_toe", C2STtcGameActionPacket.Action.RESIGN, -1, 0L));
                }
            }
            case QUICK_DRAW_OFFER -> {
                if (data.chessMatches().containsKey(mid)) {
                    handleChessPacket(player, new C2SChessActionPacket(mid, C2SChessActionPacket.Action.OFFER_OR_ACCEPT_DRAW, -1, -1, '\0', 0L));
                }
            }
            case QUICK_DRAW_CLAIM -> {
                if (data.chessMatches().containsKey(mid)) {
                    handleChessPacket(player, new C2SChessActionPacket(mid, C2SChessActionPacket.Action.CLAIM_DRAW, -1, -1, '\0', 0L));
                }
            }
            case CONTINUE_UNTIMED_CLOCK -> {
                if (data.chessMatches().containsKey(mid)) {
                    handleChessPacket(player, new C2SChessActionPacket(mid, C2SChessActionPacket.Action.CONTINUE_UNTIMED, -1, -1, '\0', 0L));
                }
            }
            default -> {}
        }
    }

    // --- Revalidated Rematch (Sides Swapped, New Match ID, Starts Once) ---

    private void attemptRematchFromContext(ServerPlayer requester, UUID finishedMatchId) {
        RematchContext ctx = rematchContexts.get(finishedMatchId);
        if (ctx == null) {
            requester.displayClientMessage(Component.translatable("msg.mcaactivities.rematch_unavailable"), true);
            return;
        }
        if (!requester.getUUID().equals(ctx.seatOneId()) && !requester.getUUID().equals(ctx.seatTwoId())) {
            requester.displayClientMessage(Component.translatable("game.mcaactivities.not_participant"), true);
            return;
        }
        ServerLevel level = ctx.boardKey() != null
                ? resolveLevel(requester.server, ctx.boardKey().dimensionId())
                : requester.serverLevel();
        if (level == null) {
            requester.displayClientMessage(Component.translatable("msg.mcaactivities.rematch_unavailable"), true);
            return;
        }
        BlockPos boardPos = ctx.boardKey() != null ? ctx.boardKey().toBlockPos() : null;
        if (boardPos != null) {
            if (!level.isLoaded(boardPos) || reservations.isBoardReserved(ctx.boardKey())) {
                requester.displayClientMessage(Component.translatable("msg.mcaactivities.board_busy"), true);
                return;
            }
            TabletopBoardBridge bridge = findBridgeForBoard(level, boardPos, new ResourceLocation(ctx.gameId()));
            if (bridge != null) {
                String curFp = bridge.boardFingerprint(level, boardPos).orElse("");
                if (!ctx.blockFingerprint().isBlank() && !curFp.equals(ctx.blockFingerprint())) {
                    requester.displayClientMessage(Component.translatable("msg.mcaactivities.board_changed"), true);
                    return;
                }
            }
        }

        // Validate requester availability & proximity BEFORE removing rematch context (MA-022)
        if (!requester.isAlive() || requester.hurtTime > 0
                || activityManager.isEntityInActivity(requester.getUUID())
                || reservations.getByActor(requester.getUUID()).isPresent()) {
            requester.displayClientMessage(Component.translatable("reason.mcaactivities.existing_commitment"), true);
            return;
        }
        if (boardPos != null && (!requester.serverLevel().dimension().equals(level.dimension())
                || requester.blockPosition().distSqr(boardPos) > 24.0 * 24.0)) {
            requester.displayClientMessage(Component.translatable("msg.mcaactivities.board_too_far"), true);
            return;
        }

        // Revalidate opponent villager proximity, sleep, panic, chore, detention & socialize BEFORE removing context (MA-022)
        UUID oppId = requester.getUUID().equals(ctx.seatOneId()) ? ctx.seatTwoId() : ctx.seatOneId();
        boolean oppIsNpc = requester.getUUID().equals(ctx.seatOneId()) ? ctx.seatTwoNpc() : ctx.seatOneNpc();
        LivingEntity npcEntity = null;
        if (!ctx.practiceMatch() && oppIsNpc) {
            Entity e = level.getEntity(oppId);
            if (!(e instanceof LivingEntity le) || !le.isAlive()
                    || reservations.getByActor(oppId).isPresent()
                    || activityManager.isEntityInActivity(oppId)) {
                requester.displayClientMessage(Component.translatable("reason.mcaactivities.existing_commitment"), true);
                return;
            }
            if (le.isSleeping() || le.hurtTime > 0
                    || McaCompat.isPanickingOrGrieving(le)
                    || McaCompat.hasChoreOrFollowOrStay(le)
                    || ActivityNpcController.isPreemptedByHigherPriorityLease(le)
                    || (ecosystem != null && !ecosystem.isNpcEligibleForActivity(level, le, requester))) {
                requester.displayClientMessage(Component.translatable("reason.mcaactivities.existing_commitment"), true);
                return;
            }
            BlockPos refPos = boardPos != null ? boardPos : requester.blockPosition();
            if (le.blockPosition().distSqr(refPos) > 24.0 * 24.0) {
                requester.displayClientMessage(Component.translatable("msg.mcaactivities.villager_too_far"), true);
                return;
            }
            npcEntity = le;
        }

        // Remove rematch context atomically AFTER all eligibility guards pass so double-clicks cannot double-launch!
        rematchContexts.remove(finishedMatchId);
        terminalRematchHuds.remove(requester.getUUID());

        // Validate optional clock
        BlockPos clockPos = null;
        if (ctx.clockKey() != null) {
            BlockPos cp = ctx.clockKey().toBlockPos();
            if (level.isLoaded(cp) && !reservations.isClockReserved(ctx.clockKey()) && findBridgeWithClock(level, cp) != null) {
                clockPos = cp;
            }
        }

        // Swap sides! (Previous seat 2 goes first, previous seat 1 goes second)
        boolean requesterWasFirst = requester.getUUID().equals(ctx.seatOneId());
        String nextSidePref = requesterWasFirst ? "SECOND" : "FIRST";
        ActivityServices.TabletopMatchLaunchOptions opts = new ActivityServices.TabletopMatchLaunchOptions(
                nextSidePref, ctx.difficultyName(), false, true, ctx.practiceMatch(), clockPos != null, clockPos);

        if (!ctx.practiceMatch() && npcEntity != null && registry != null) {
            Optional<ActivityDefinitionSpec> specOpt = registry.get(ctx.gameId());
            if (specOpt.isPresent() && specOpt.get().enabled() && boardPos != null) {
                List<LocationAnchorSnapshot.BlockCoord> spots = locations.findTabletopApproachSpots(level, boardPos);
                LocationAnchorSnapshot anchor = new LocationAnchorSnapshot(
                        level.dimension().location().toString(), boardPos.getX(), boardPos.getY(), boardPos.getZ(),
                        new ResourceLocation(ctx.gameId()).getPath(), ctx.bridgeId(), spots, ctx.gameId(), "");
                sayVillagerLine(level, npcEntity.getUUID(), requester.getUUID(), "dialogue.mcaactivities.game.rematch_accept", level.getGameTime());
                activityManager.startDirectTabletopActivity(level, specOpt.get(), requester, npcEntity, anchor, opts);
                return;
            }
        }

        // Practice or non-activity rematch
        TabletopBoardBridge bridge = boardPos != null ? findBridgeForBoard(level, boardPos, new ResourceLocation(ctx.gameId())) : null;
        createManagedMatch(level, UUID.randomUUID(), null, ctx.gameId(), boardPos, bridge,
                ctx.seatTwoId(), ctx.seatTwoName(), ctx.seatTwoNpc(),
                ctx.seatOneId(), ctx.seatOneName(), ctx.seatOneNpc(), opts, true);
    }

    // --- Centralized Completion, Deduplication, Progression & Cleanup ---

    private void finalizeMatch(MinecraftServer server, ServerLevel level, ActivitiesSavedData data,
                               String gameId, UUID matchId, List<String> names, String sidesText,
                               GameEndReason endReason, UUID winnerId, int actualMoveCount, long now) {
        if (!data.markMatchSettled(matchId)) {
            return; // Strictly deduplicated!
        }
        aiWorker.cancelMatchSearch(matchId);
        pendingAnimations.remove(matchId);
        matchCooldownUntilTick.remove(matchId);
        lastClockSyncedSecKey.remove(matchId);
        chessWorldSelections.values().removeIf(s -> s.matchId().equals(matchId));

        ActivitiesSavedData.PersistedMatchMetadata meta = data.matchMeta().get(matchId);
        int elapsedTicks = meta != null ? meta.activeTicksElapsed : 0;
        boolean practice = meta != null && meta.practiceMatch;
        boolean customSetup = meta != null && meta.customSetup;
        if (meta != null) {
            meta.resultId = UUID.randomUUID();
            meta.settlementApplied = true;
            meta.hasPendingAnim = false;
            meta.hasPendingHumanPromo = false;
            if (meta.clockPaired && !meta.clockMissing) {
                // Freeze paired clock on finish
                syncPhysicalClockNow(level, meta, true, false, false);
            }
        }

        // Capture rematch context before releasing board reservation (final board stays visibly intact!)
        captureRematchContext(data, matchId, gameId, meta, now);

        // Record rich deduplicated journal match summary respecting config retention (MA-016)
        data.matchHistory().setMaxEntries(safeConfigInt(() -> ActivitiesConfig.COMMON.matchHistoryRetention.get(), 32));
        String outcomeText = formatOutcomeText(endReason, winnerId, data, matchId);
        data.matchHistory().record(new MatchHistoryBuffer.Summary(
                matchId, gameId, names, outcomeText, actualMoveCount, now, elapsedTicks, sidesText, endReason.name()));
        if (meta != null) meta.historyRecorded = true;

        // Update villager skill progression & rivalry (capped, no practice/custom/short-resign farming)
        updateNpcProgressionAndReaction(level, data, gameId, matchId, endReason, winnerId, actualMoveCount, practice, customSetup, now);

        stakesContract.onMatchSettled(gameId, matchId, winnerId, endReason.isDraw());

        // Release board & clock reservation cleanly (leaving physical final board visibly intact!)
        reservations.releaseByMatch(matchId);
        if (level != null) {
            broadcastReservations(level);
        }

        UUID actId = matchToActivity.remove(matchId);
        if (gameEventHook != null) {
            gameEventHook.onGameCompleted(server, actId != null ? actId : matchId,
                    new ResourceLocation(gameId), matchId, endReason.name(), winnerId);
        }
        if (actId != null) {
            // Complete linked activity ONCE (SocialConsequenceService handles hearts/mood/memories without double-paying!)
            if (endReason == GameEndReason.CANCELED || endReason == GameEndReason.TIMEOUT) {
                activityManager.interruptActivity(server, actId, endReason.name().toLowerCase());
            } else {
                activityManager.completeActivity(server, actId);
            }
        }
        data.pruneTerminalMatches(activeRematchMatchIds());
        data.setDirty();
    }

    private void captureRematchContext(ActivitiesSavedData data, UUID matchId, String gameId,
                                       ActivitiesSavedData.PersistedMatchMetadata meta, long now) {
        ActivitiesSavedData.PersistedBoardAnchor anchor = data.matchAnchors().get(matchId);
        BoardReservationService.BoardKey boardKey = anchor != null
                ? new BoardReservationService.BoardKey(anchor.dimensionId(), anchor.x(), anchor.y(), anchor.z()) : null;
        BoardReservationService.BoardKey clockKey = (meta != null && meta.clockPaired && !meta.clockMissing)
                ? new BoardReservationService.BoardKey(meta.clockDim, meta.clockX, meta.clockY, meta.clockZ) : null;

        UUID s1 = null, s2 = null;
        String n1 = "", n2 = "";
        boolean npc1 = false, npc2 = false;
        if (TabletopGameId.CHESS.equals(gameId)) {
            ChessMatchState m = data.chessMatches().get(matchId);
            if (m != null) {
                s1 = m.getWhitePlayerId(); n1 = m.getWhiteName(); npc1 = m.isWhiteNpc();
                s2 = m.getBlackPlayerId(); n2 = m.getBlackName(); npc2 = m.isBlackNpc();
            }
        } else if (TabletopGameId.CONNECT_FOUR.equals(gameId)) {
            ConnectFourMatchState m = data.connectFourMatches().get(matchId);
            if (m != null) {
                s1 = m.getPlayerOneId(); n1 = m.getPlayerOneName(); npc1 = m.isPlayerOneNpc();
                s2 = m.getPlayerTwoId(); n2 = m.getPlayerTwoName(); npc2 = m.isPlayerTwoNpc();
            }
        } else if (TabletopGameId.TIC_TAC_TOE.equals(gameId)) {
            TicTacToeMatchState m = data.ticTacToeMatches().get(matchId);
            if (m != null) {
                s1 = m.getPlayerOneId(); n1 = m.getPlayerOneName(); npc1 = m.isPlayerOneNpc();
                s2 = m.getPlayerTwoId(); n2 = m.getPlayerTwoName(); npc2 = m.isPlayerTwoNpc();
            }
        }
        if (s1 == null || s2 == null) return;
        while (rematchContexts.size() >= MAX_REMATCH_CACHE) {
            UUID oldest = rematchContexts.keySet().iterator().next();
            rematchContexts.remove(oldest);
        }
        rematchContexts.put(matchId, new RematchContext(
                matchId, gameId, boardKey,
                meta != null ? meta.bridgeId : "native",
                meta != null ? meta.blockFingerprint : "",
                s1, n1, npc1, s2, n2, npc2,
                meta != null ? meta.difficultyName : ChessDifficulty.CASUAL.name(),
                meta != null && meta.practiceMatch,
                clockKey, meta != null && meta.whiteOnLeftClock, 300_000L, now + REMATCH_WINDOW_TICKS));
    }

    private void updateNpcProgressionAndReaction(ServerLevel level, ActivitiesSavedData data, String gameId,
                                                 UUID matchId, GameEndReason reason, UUID winnerId,
                                                 int moveCount, boolean practice, boolean customSetup, long now) {
        if (level == null || reason == GameEndReason.CANCELED || reason == GameEndReason.TIMEOUT) return;
        UUID s1 = null, s2 = null;
        boolean npc1 = false, npc2 = false;
        if (TabletopGameId.CHESS.equals(gameId)) {
            ChessMatchState m = data.chessMatches().get(matchId);
            if (m != null) { s1 = m.getWhitePlayerId(); npc1 = m.isWhiteNpc(); s2 = m.getBlackPlayerId(); npc2 = m.isBlackNpc(); }
        } else if (TabletopGameId.CONNECT_FOUR.equals(gameId)) {
            ConnectFourMatchState m = data.connectFourMatches().get(matchId);
            if (m != null) { s1 = m.getPlayerOneId(); npc1 = m.isPlayerOneNpc(); s2 = m.getPlayerTwoId(); npc2 = m.isPlayerTwoNpc(); }
        } else if (TabletopGameId.TIC_TAC_TOE.equals(gameId)) {
            TicTacToeMatchState m = data.ticTacToeMatches().get(matchId);
            if (m != null) { s1 = m.getPlayerOneId(); npc1 = m.isPlayerOneNpc(); s2 = m.getPlayerTwoId(); npc2 = m.isPlayerTwoNpc(); }
        }
        if (s1 == null || s2 == null) return;

        boolean progEnabled = safeConfigBool(() -> ActivitiesConfig.COMMON.enableNpcGameProgression.get(), true);
        long worldDay = level.getDayTime() / 24000L;
        ChessDifficulty fallback = defaultDifficultyForGame(gameId);

        for (int seat = 0; seat < 2; seat++) {
            UUID npcId = seat == 0 ? (npc1 ? s1 : null) : (npc2 ? s2 : null);
            UUID oppId = seat == 0 ? s2 : s1;
            if (npcId == null) continue;
            int sign = winnerId == null ? 0 : (winnerId.equals(npcId) ? 1 : -1);
            Entity npcEnt = level.getEntity(npcId);
            String pers = npcEnt instanceof LivingEntity le ? McaCompat.getPersonalityName(le) : "";
            String profStr = npcEnt instanceof LivingEntity le ? McaCompat.getProfessionId(le) : "";
            Set<String> traits = npcEnt instanceof LivingEntity le ? McaCompat.getTraitIds(le) : Set.of();
            NpcGameProfile gp = data.getOrCreateNpcGameProfile(npcId);
            gp.recordMeaningfulCompletion(gameId, oppId, sign, moveCount, practice, customSetup,
                    progEnabled, worldDay, pers, profStr, traits, fallback);

            // Rate-limited villager reaction line to human opponent (only when true!)
            if (level.getServer().getPlayerList().getPlayer(oppId) != null) {
                String lineKey;
                if (sign == 0) {
                    lineKey = "dialogue.mcaactivities.game.end_draw";
                } else if (sign > 0) {
                    lineKey = "dialogue.mcaactivities.game.end_npc_win";
                } else {
                    NpcGameProfile.RivalryRecord riv = gp.getRivalry(oppId);
                    lineKey = (riv != null && riv.totalGames() >= 2)
                            ? "dialogue.mcaactivities.game.end_rival_rematch"
                            : "dialogue.mcaactivities.game.end_player_win";
                }
                sayVillagerLine(level, npcId, oppId, lineKey, now);
            }
        }
    }

    // --- Board Removal, Chunk Unload, Targeted Operator Recovery ---

    @Override
    public void onChunkUnloaded(ServerLevel level, int chunkX, int chunkZ) {
        if (level == null) return;
        String dim = level.dimension().location().toString();
        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        long now = level.getGameTime();
        for (BoardReservationService.Reservation res : reservations.allReservations()) {
            if (!res.boardKey().dimensionId().equals(dim)) continue;
            if ((res.boardKey().x() >> 4) != chunkX || (res.boardKey().z() >> 4) != chunkZ) continue;
            if (res.matchId() != null) {
                ActivitiesSavedData.PersistedMatchMetadata meta = data.matchMeta().get(res.matchId());
                if (meta != null) {
                    pauseMatchForUnload(level.getServer(), data, res.matchId(), meta, now);
                }
            }
        }
    }

    @Override
    public void onBoardBrokenOrRemoved(ServerLevel level, BlockPos pos, UUID matchId) {
        if (level == null || pos == null) return;
        BoardReservationService.BoardKey key = BoardReservationService.BoardKey.of(level, pos);

        // Case 1: Paired clock broken -> pause chess match and offer untimed continuation!
        Optional<BoardReservationService.Reservation> clockRes = reservations.getByClock(key);
        if (clockRes.isPresent() && clockRes.get().matchId() != null) {
            UUID mid = clockRes.get().matchId();
            ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
            ActivitiesSavedData.PersistedMatchMetadata meta = data.matchMeta().get(mid);
            if (meta != null) {
                meta.clockMissing = true;
                meta.paused = true;
                meta.pauseExpiresTick = level.getGameTime() + safeConfigInt(() -> ActivitiesConfig.COMMON.recoveryGraceTicks.get(), 1200);
                reservations.detachClock(clockRes.get().boardKey());
                broadcastReservations(level);
                ChessMatchState cm = data.chessMatches().get(mid);
                if (cm != null) {
                    notifyMatchPlayers(level.getServer(), cm.getWhitePlayerId(), cm.getBlackPlayerId(),
                            Component.translatable("msg.mcaactivities.clock_missing_prompt"));
                    broadcastChessUpdate(level, cm, false);
                }
                data.setDirty();
            }
        }

        // Case 2: Reserved board broken/exploded/pushed -> cancel ONLY that board's match!
        Set<UUID> affected = new HashSet<>();
        if (matchId != null) affected.add(matchId);
        reservations.getByBoard(key).map(BoardReservationService.Reservation::matchId).ifPresent(affected::add);
        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        String dim = level.dimension().location().toString();
        for (var e : data.matchAnchors().entrySet()) {
            var a = e.getValue();
            if (a.dimensionId().equals(dim) && a.x() == pos.getX() && a.y() == pos.getY() && a.z() == pos.getZ()) {
                affected.add(e.getKey());
            }
        }
        locations.invalidateCache();
        for (UUID id : affected) {
            abandonMatchInternal(level.getServer(), id, "board_removed");
        }
    }

    @Override
    public void abandonMatchForActivity(ServerLevel level, UUID matchId, String reason) {
        if (level == null || matchId == null) return;
        abandonMatchInternal(level.getServer(), matchId, reason);
    }

    /** Operator-only targeted recovery releasing ONLY the requested match without touching unrelated boards. */
    public boolean recoverSingleMatch(MinecraftServer server, UUID matchId) {
        ActivitiesSavedData data = ActivitiesSavedData.get(server);
        boolean found = data.chessMatches().containsKey(matchId)
                || data.connectFourMatches().containsKey(matchId)
                || data.ticTacToeMatches().containsKey(matchId)
                || data.diceMatches().containsKey(matchId)
                || reservations.getByMatch(matchId).isPresent();
        if (!found) return false;
        abandonMatchInternal(server, matchId, "operator_recovery");
        return true;
    }

    /** Operator-only targeted recovery releasing ONLY the board at (dim, pos) without resetting unrelated boards. */
    public boolean recoverSingleBoard(ServerLevel level, BlockPos pos) {
        BoardReservationService.BoardKey key = BoardReservationService.BoardKey.of(level, pos);
        Optional<BoardReservationService.Reservation> res = reservations.getByBoard(key);
        if (res.isEmpty()) return false;
        if (res.get().matchId() != null) {
            abandonMatchInternal(level.getServer(), res.get().matchId(), "operator_board_recovery");
        } else {
            reservations.releaseBoard(key);
            broadcastReservations(level);
        }
        return true;
    }

    private void abandonMatchInternal(MinecraftServer server, UUID matchId, String reason) {
        if (server == null || matchId == null) return;
        aiWorker.cancelMatchSearch(matchId);
        pendingAnimations.remove(matchId);
        matchCooldownUntilTick.remove(matchId);
        lastClockSyncedSecKey.remove(matchId);
        chessWorldSelections.values().removeIf(s -> s.matchId().equals(matchId));

        ActivitiesSavedData data = ActivitiesSavedData.get(server);
        ServerLevel level = resolveMatchLevel(server, data, matchId);
        long now = level != null ? level.getGameTime() : server.overworld().getGameTime();
        ActivitiesSavedData.PersistedMatchMetadata meta = data.matchMeta().get(matchId);
        if (meta != null && meta.clockPaired && !meta.clockMissing && level != null) {
            syncPhysicalClockNow(level, meta, true, false, false);
        }

        boolean endedSomething = false;
        ChessMatchState c = data.chessMatches().get(matchId);
        if (c != null && !c.getStatus().isTerminal()) {
            c.abandon(GameEndReason.CANCELED);
            if (level != null) broadcastChessUpdate(level, c, false);
            clearHudForPlayers(server, c.getWhitePlayerId(), c.getBlackPlayerId());
            endedSomething = true;
        }
        TavernDiceMatchState d = data.diceMatches().get(matchId);
        if (d != null && !d.getStatus().isTerminal()) {
            d.abandon(GameEndReason.CANCELED);
            if (level != null) broadcastDiceUpdate(level, d);
            endedSomething = true;
        }
        ConnectFourMatchState c4 = data.connectFourMatches().get(matchId);
        if (c4 != null && !c4.getStatus().isTerminal()) {
            c4.abandon(GameEndReason.CANCELED);
            if (level != null) broadcastTtcUpdate(level, "connect_four", matchId, false);
            clearHudForPlayers(server, c4.getPlayerOneId(), c4.getPlayerTwoId());
            endedSomething = true;
        }
        TicTacToeMatchState ttt = data.ticTacToeMatches().get(matchId);
        if (ttt != null && !ttt.getStatus().isTerminal()) {
            ttt.abandon(GameEndReason.CANCELED);
            if (level != null) broadcastTtcUpdate(level, "tic_tac_toe", matchId, false);
            clearHudForPlayers(server, ttt.getPlayerOneId(), ttt.getPlayerTwoId());
            endedSomething = true;
        }

        reservations.releaseByMatch(matchId);
        if (level != null) {
            broadcastReservations(level);
        }

        UUID actId = matchToActivity.remove(matchId);
        if (endedSomething && actId != null) {
            activityManager.cancelActivity(server, actId, reason == null ? "match_canceled" : reason);
        }
        data.pruneTerminalMatches(activeRematchMatchIds());
        data.setDirty();
    }

    // --- Pause / Recovery Helpers ---

    private void pauseMatchForUnload(MinecraftServer server, ActivitiesSavedData data, UUID matchId,
                                     ActivitiesSavedData.PersistedMatchMetadata meta, long now) {
        if (meta.paused) return;
        aiWorker.cancelMatchSearch(matchId);
        meta.paused = true;
        meta.pauseExpiresTick = now + safeConfigInt(() -> ActivitiesConfig.COMMON.recoveryGraceTicks.get(), 1200);
        reservations.getByMatch(matchId).ifPresent(r -> reservations.replaceReservation(
                r.boardKey(), r.generation(), BoardReservationService.Kind.PAUSED_RECOVERY,
                r.ownerId(), r.activityId(), r.matchId(), r.actorIds(), now, meta.pauseExpiresTick,
                r.pairedClockKey(), r.blockFingerprint(), false));
        data.setDirty();
    }

    private void tryResumePausedMatch(ServerLevel level, ActivitiesSavedData data, UUID matchId,
                                      String gameId, String logicalState,
                                      ActivitiesSavedData.PersistedMatchMetadata meta, long now) {
        if (meta.clockMissing) return; // Requires explicit player choice (Continue Untimed or Cancel)
        if (meta.pauseExpiresTick > 0L && now >= meta.pauseExpiresTick) {
            abandonMatchInternal(level.getServer(), matchId, "recovery_grace_expired");
            return;
        }
        if ((now % 20L) != 0L) return;
        Optional<BlockPos> posOpt = resolveAnchorPos(data, matchId);
        if (posOpt.isEmpty() || !level.isLoaded(posOpt.get())) return;
        BlockPos pos = posOpt.get();
        ResourceLocation gameRl = new ResourceLocation(gameId);
        if (!verifyBoardFingerprintStillValid(level, pos, gameRl, meta)) {
            abandonMatchInternal(level.getServer(), matchId, "board_replaced_while_paused");
            return;
        }
        TabletopBoardBridge bridge = findBridgeForBoard(level, pos, gameRl);
        if (bridge != null) {
            Optional<String> phys = bridge.readBoardState(level, pos, gameRl);
            if (phys.isPresent() && !boardStatesEquivalent(gameId, phys.get(), logicalState)) {
                // Restore verified state ONLY because ownership & fingerprint are proven!
                boolean restored = restorePhysicalBoardToVerifiedState(level, pos, bridge, data, gameId, matchId);
                if (!restored) return;
            }
        }
        meta.paused = false;
        meta.pauseExpiresTick = 0L;
        reservations.getByMatch(matchId).ifPresent(r -> reservations.replaceReservation(
                r.boardKey(), r.generation(), BoardReservationService.Kind.ACTIVE_MATCH,
                r.ownerId(), r.activityId(), r.matchId(), r.actorIds(), now, 0L,
                r.pairedClockKey(), r.blockFingerprint(), false));
        broadcastReservations(level);
        data.setDirty();
    }

    private boolean restorePhysicalBoardToVerifiedState(ServerLevel level, BlockPos pos, TabletopBoardBridge bridge,
                                                        ActivitiesSavedData data, String gameId, UUID matchId) {
        if (TabletopGameId.CHESS.equals(gameId)) {
            ChessMatchState cm = data.chessMatches().get(matchId);
            return cm != null && bridge.rebuildChessBoard(level, pos, cm.getPosition().toFen(),
                    cm.hasWhiteCastled(), cm.hasBlackCastled());
        }
        if (TabletopGameId.CONNECT_FOUR.equals(gameId)) {
            ConnectFourMatchState c4 = data.connectFourMatches().get(matchId);
            if (c4 == null) return false;
            if (bridge instanceof TableTopCraftBoardBridge ttc && !c4.getDropHistory().isEmpty() && !c4.isCustomSetup()) {
                return ttc.replayConnectFourDrops(level, pos, c4.getDropHistory(), c4.toTtcGameString());
            }
            return bridge.writeBoardState(level, pos, C4_RL, c4.toTtcGameString(), -1, -1, false);
        }
        if (TabletopGameId.TIC_TAC_TOE.equals(gameId)) {
            TicTacToeMatchState ttt = data.ticTacToeMatches().get(matchId);
            return ttt != null && bridge.writeBoardState(level, pos, TTT_RL, ttt.toTtcGameString(), -1, -1, false);
        }
        return false;
    }

    private void suspendForPhysicalMismatch(MinecraftServer server, ServerLevel level, ActivitiesSavedData data,
                                            UUID matchId, ActivitiesSavedData.PersistedMatchMetadata meta,
                                            String detail, long now) {
        aiWorker.cancelMatchSearch(matchId);
        recordMismatch(matchId, detail);
        meta.paused = true;
        meta.pauseExpiresTick = now + safeConfigInt(() -> ActivitiesConfig.COMMON.recoveryGraceTicks.get(), 1200);
        // Attempt safe recovery ONLY if ownership + block fingerprint are still proven
        Optional<BlockPos> posOpt = resolveAnchorPos(data, matchId);
        if (posOpt.isPresent() && level.isLoaded(posOpt.get())
                && verifyBoardFingerprintStillValid(level, posOpt.get(), new ResourceLocation(meta.gameId), meta)) {
            TabletopBoardBridge bridge = findBridgeForBoard(level, posOpt.get(), new ResourceLocation(meta.gameId));
            if (bridge != null && restorePhysicalBoardToVerifiedState(level, posOpt.get(), bridge, data, meta.gameId, matchId)) {
                meta.paused = false;
                meta.pauseExpiresTick = 0L;
            }
        }
        data.setDirty();
    }

    private void recordMismatch(UUID matchId, String detail) {
        lastMismatchSummary = matchId + ":" + detail;
        lastMismatchByMatch.put(matchId, detail);
        while (lastMismatchByMatch.size() > 32) {
            UUID oldest = lastMismatchByMatch.keySet().iterator().next();
            lastMismatchByMatch.remove(oldest);
        }
        LOG.warn("Tabletop match {} board sync note: {}", matchId, detail);
    }

    // --- Networking, Passive Updates & Compact World HUD ---

    public void broadcastReservations(ServerLevel level) {
        if (level == null) return;
        String dim = level.dimension().location().toString();
        var views = reservations.snapshotForDimension(dim);
        for (ServerPlayer sp : level.players()) {
            UUID pid = sp.getUUID();
            List<S2CBoardReservationSyncPacket.SpotDto> spots = views.stream()
                    .map(s -> new S2CBoardReservationSyncPacket.SpotDto(
                            s.pos(), s.isClock(), s.gameId(), s.matchId(), s.kind(), s.actorIds().contains(pid)))
                    .toList();
            ActivitiesNetwork.sendToPlayer(sp, new S2CBoardReservationSyncPacket(dim, spots));
        }
    }

    public void syncReservationsToPlayer(ServerPlayer player) {
        if (player == null) return;
        ServerLevel level = player.serverLevel();
        String dim = level.dimension().location().toString();
        UUID pid = player.getUUID();
        List<S2CBoardReservationSyncPacket.SpotDto> spots = reservations.snapshotForDimension(dim).stream()
                .map(s -> new S2CBoardReservationSyncPacket.SpotDto(
                        s.pos(), s.isClock(), s.gameId(), s.matchId(), s.kind(), s.actorIds().contains(pid)))
                .toList();
        ActivitiesNetwork.sendToPlayer(player, new S2CBoardReservationSyncPacket(dim, spots));
    }

    private void resyncMatchPassiveToPlayer(MinecraftServer server, ServerPlayer player, UUID matchId) {
        ActivitiesSavedData data = ActivitiesSavedData.get(server);
        ActivitiesSavedData.PersistedMatchMetadata meta = data.matchMeta().get(matchId);
        ChessMatchState cm = data.chessMatches().get(matchId);
        if (cm != null) { sendChessToPlayer(player, cm, meta, false); return; }
        ConnectFourMatchState c4 = data.connectFourMatches().get(matchId);
        if (c4 != null) { sendC4ToPlayer(player, c4, meta, false); return; }
        TicTacToeMatchState ttt = data.ticTacToeMatches().get(matchId);
        if (ttt != null) { sendTtcToPlayer(player, ttt, meta, false); }
    }

    private void broadcastChessUpdate(ServerLevel level, ChessMatchState match, boolean openScreen) {
        ActivitiesSavedData.PersistedMatchMetadata meta = ActivitiesSavedData.get(level.getServer()).matchMeta().get(match.getMatchId());
        for (ServerPlayer sp : level.getServer().getPlayerList().getPlayers()) {
            if (match.isParticipant(sp.getUUID()) || match.getSpectators().contains(sp.getUUID())) {
                sendChessToPlayer(sp, match, meta, openScreen);
            }
        }
    }

    public void sendChessToPlayer(ServerPlayer sp, ChessMatchState match,
                                  ActivitiesSavedData.PersistedMatchMetadata meta, boolean openScreen) {
        String side = sp.getUUID().equals(match.getWhitePlayerId()) ? "WHITE"
                : (sp.getUUID().equals(match.getBlackPlayerId()) ? "BLACK" : "SPECTATOR");
        String winnerName = match.getWinnerId() == null ? ""
                : (match.getWinnerId().equals(match.getWhitePlayerId()) ? match.getWhiteName() : match.getBlackName());
        boolean canClaim = match.isParticipant(sp.getUUID())
                && (match.canClaimThreefoldRepetition() || match.canClaimFiftyMoveRule());
        boolean oppOffered = match.getDrawOfferedBy() != null && !match.getDrawOfferedBy().equals(sp.getUUID());
        boolean clockPaired = meta != null && meta.clockPaired;
        long wMs = meta != null ? meta.whiteClockMs : 0L;
        long bMs = meta != null ? meta.blackClockMs : 0L;
        boolean clockRunning = clockPaired && !meta.paused && !meta.clockMissing && !match.getStatus().isTerminal();
        boolean clockMissing = meta != null && meta.clockMissing;
        String diff = meta != null ? meta.difficultyName : "";
        boolean practice = match.isPracticeMatch();
        boolean awaitingPromo = meta != null && meta.hasPendingHumanPromo && match.activePlayerId().equals(sp.getUUID());
        int pf = awaitingPromo ? meta.pendingPromoFrom : -1;
        int pt = awaitingPromo ? meta.pendingPromoTo : -1;

        ActivitiesNetwork.sendToPlayer(sp, new S2COpenChessScreenPacket(
                match.getMatchId(), match.getPosition().toFen(), match.getWhiteName(), match.getBlackName(),
                side, match.getStatus().name(), match.getEndReason().name(), winnerName,
                canClaim, oppOffered, match.getLastFrom(), match.getLastTo(), match.getRevision(),
                match.getSanHistory(), openScreen, clockPaired, wMs, bMs, clockRunning, clockMissing,
                diff, practice, awaitingPromo, pf, pt));
    }

    private void broadcastTtcUpdate(ServerLevel level, String type, UUID matchId, boolean openScreen) {
        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        ActivitiesSavedData.PersistedMatchMetadata meta = data.matchMeta().get(matchId);
        if ("connect_four".equals(type)) {
            ConnectFourMatchState m = data.connectFourMatches().get(matchId);
            if (m == null) return;
            for (ServerPlayer sp : level.getServer().getPlayerList().getPlayers()) {
                if (m.isParticipant(sp.getUUID()) || m.getSpectators().contains(sp.getUUID())) {
                    sendC4ToPlayer(sp, m, meta, openScreen);
                }
            }
        } else {
            TicTacToeMatchState m = data.ticTacToeMatches().get(matchId);
            if (m == null) return;
            for (ServerPlayer sp : level.getServer().getPlayerList().getPlayers()) {
                if (m.isParticipant(sp.getUUID()) || m.getSpectators().contains(sp.getUUID())) {
                    sendTtcToPlayer(sp, m, meta, openScreen);
                }
            }
        }
    }

    private void sendC4ToPlayer(ServerPlayer sp, ConnectFourMatchState m,
                                ActivitiesSavedData.PersistedMatchMetadata meta, boolean openScreen) {
        String winner = m.getWinnerId() == null ? ""
                : (m.getWinnerId().equals(m.getPlayerOneId()) ? m.getPlayerOneName() : m.getPlayerTwoName());
        List<int[]> winList = m.getWinningCells();
        int[] winCodes = new int[winList.size()];
        for (int i = 0; i < winList.size(); i++) {
            int[] pair = winList.get(i);
            winCodes[i] = pair[0] * ConnectFourMatchState.ROWS + pair[1];
        }
        ActivitiesNetwork.sendToPlayer(sp, new S2COpenTtcGameScreenPacket(
                "connect_four", m.getMatchId(), m.toTtcGameString(), m.getPlayerOneName(), m.getPlayerTwoName(),
                m.getTurn(), !m.isParticipant(sp.getUUID()), m.activePlayerId().equals(sp.getUUID()) && !m.getStatus().isTerminal(),
                m.getStatus().name(), m.getEndReason().name(), winner, m.getRevision(), openScreen,
                m.getTotalPieces(), meta != null ? meta.difficultyName : "", m.isPracticeMatch(), winCodes));
    }

    private void sendTtcToPlayer(ServerPlayer sp, TicTacToeMatchState m,
                                 ActivitiesSavedData.PersistedMatchMetadata meta, boolean openScreen) {
        String winner = m.getWinnerId() == null ? ""
                : (m.getWinnerId().equals(m.getPlayerOneId()) ? m.getPlayerOneName() : m.getPlayerTwoName());
        ActivitiesNetwork.sendToPlayer(sp, new S2COpenTtcGameScreenPacket(
                "tic_tac_toe", m.getMatchId(), m.toTtcGameString(), m.getPlayerOneName(), m.getPlayerTwoName(),
                m.getTurn(), !m.isParticipant(sp.getUUID()), m.activePlayerId().equals(sp.getUUID()) && !m.getStatus().isTerminal(),
                m.getStatus().name(), m.getEndReason().name(), winner, m.getRevision(), openScreen,
                m.getMoveCount(), meta != null ? meta.difficultyName : "", m.isPracticeMatch(), m.getWinningLine()));
    }

    private void broadcastDiceUpdate(ServerLevel level, TavernDiceMatchState match) {
        for (ServerPlayer sp : level.getServer().getPlayerList().getPlayers()) {
            if (match.isParticipant(sp.getUUID()) || match.getSpectators().contains(sp.getUUID())) {
                sendDiceToPlayer(sp, match);
            }
        }
    }

    public void sendDiceToPlayer(ServerPlayer sp, TavernDiceMatchState match) {
        List<S2COpenDiceScreenPacket.SeatDto> seats = match.getSeats().stream()
                .map(s -> new S2COpenDiceScreenPacket.SeatDto(
                        s.getParticipantId(), s.getDisplayName(), s.isNpc(), s.getCumulativeScore(), s.getRoundScores()))
                .toList();
        String winner = "";
        if (match.getWinnerId() != null) {
            winner = match.getSeats().stream().filter(s -> s.getParticipantId().equals(match.getWinnerId()))
                    .map(TavernDiceMatchState.Seat::getDisplayName).findFirst().orElse("");
        }
        boolean spec = !match.isParticipant(sp.getUUID());
        boolean yourTurn = !spec && match.getCurrentSeat().getParticipantId().equals(sp.getUUID()) && !match.getStatus().isTerminal();
        ActivitiesNetwork.sendToPlayer(sp, new S2COpenDiceScreenPacket(
                match.getMatchId(), match.getCurrentRound(), match.getCurrentSeatIndex(), match.getTurnPhase().name(),
                match.getCurrentDieA(), match.getCurrentDieB(), match.isRerolledThisTurn(), match.isTieBreakerActive(),
                spec, yourTurn, match.getStatus().name(), match.getEndReason().name(), winner, match.getRevision(), seats));
    }

    private void updateWorldTabletopHud(ServerLevel level, ChessMatchState match, ActivitiesSavedData.PersistedMatchMetadata meta) {
        long now = level.getServer().overworld().getGameTime();
        Optional<BlockPos> anchor = resolveAnchorPos(ActivitiesSavedData.get(level.getServer()), match.getMatchId());
        String dimId = level.dimension().location().toString();
        for (UUID pid : List.of(match.getWhitePlayerId(), match.getBlackPlayerId())) {
            ServerPlayer sp = level.getServer().getPlayerList().getPlayer(pid);
            if (sp == null) continue;
            boolean white = pid.equals(match.getWhitePlayerId());
            String opp = white ? match.getBlackName() : match.getWhiteName();
            String prompt;
            if (match.getStatus().isTerminal()) {
                String resultText = match.getWinnerId() == null
                        ? Component.translatable("gui.mcaactivities.hud.draw").getString()
                        : (match.getWinnerId().equals(pid)
                        ? Component.translatable("gui.mcaactivities.hud.you_won").getString()
                        : Component.translatable("gui.mcaactivities.hud.opponent_won", opp).getString());
                prompt = resultText + " — " + Component.translatable("gui.mcaactivities.hud.rematch_hint").getString();
                terminalRematchHuds.put(pid, new TerminalHudTracker(
                        match.getMatchId(), now + TERMINAL_HUD_TTL_TICKS, dimId, anchor.orElse(null)));
            } else {
                terminalRematchHuds.remove(pid);
                boolean myTurn = match.activePlayerId().equals(pid);
                String turnText = myTurn
                        ? Component.translatable("gui.mcaactivities.hud.your_turn").getString()
                        : Component.translatable("gui.mcaactivities.hud.opponent_thinking", opp).getString();
                String checkStr = match.getPosition().isInCheck(match.getPosition().sideToMove())
                        ? Component.translatable("gui.mcaactivities.hud.check_suffix").getString() : "";
                String clkStr = (meta != null && meta.clockPaired && !meta.clockMissing)
                        ? " | " + formatClockMs(white ? meta.whiteClockMs : meta.blackClockMs) : "";
                prompt = turnText + checkStr + clkStr + " | " + Component.translatable("gui.mcaactivities.hud.board_hint").getString();
            }
            ActivitiesNetwork.sendToPlayer(sp, new S2CActivityHudSyncPacket(
                    true, TabletopGameId.CHESS, "activity.mcaactivities.chess",
                    white ? "White" : "Black", "vs " + opp, 2, false, prompt));
        }
    }

    private void updateWorldC4Hud(ServerLevel level, ConnectFourMatchState match, ActivitiesSavedData.PersistedMatchMetadata meta) {
        long now = level.getServer().overworld().getGameTime();
        Optional<BlockPos> anchor = resolveAnchorPos(ActivitiesSavedData.get(level.getServer()), match.getMatchId());
        String dimId = level.dimension().location().toString();
        for (UUID pid : List.of(match.getPlayerOneId(), match.getPlayerTwoId())) {
            ServerPlayer sp = level.getServer().getPlayerList().getPlayer(pid);
            if (sp == null) continue;
            boolean p1 = pid.equals(match.getPlayerOneId());
            String opp = p1 ? match.getPlayerTwoName() : match.getPlayerOneName();
            String prompt;
            if (match.getStatus().isTerminal()) {
                String resultText = match.getWinnerId() == null
                        ? Component.translatable("gui.mcaactivities.hud.draw").getString()
                        : (match.getWinnerId().equals(pid)
                        ? Component.translatable("gui.mcaactivities.hud.you_won").getString()
                        : Component.translatable("gui.mcaactivities.hud.opponent_won", opp).getString());
                prompt = resultText + " — " + Component.translatable("gui.mcaactivities.hud.rematch_hint").getString();
                terminalRematchHuds.put(pid, new TerminalHudTracker(
                        match.getMatchId(), now + TERMINAL_HUD_TTL_TICKS, dimId, anchor.orElse(null)));
            } else {
                terminalRematchHuds.remove(pid);
                String turnText = match.activePlayerId().equals(pid)
                        ? Component.translatable("gui.mcaactivities.hud.your_drop").getString()
                        : Component.translatable("gui.mcaactivities.hud.opponent_thinking", opp).getString();
                prompt = turnText + " | " + Component.translatable("gui.mcaactivities.hud.board_hint").getString();
            }
            ActivitiesNetwork.sendToPlayer(sp, new S2CActivityHudSyncPacket(
                    true, TabletopGameId.CONNECT_FOUR, "activity.mcaactivities.connect_four",
                    p1 ? "Gold" : "Iron", "vs " + opp, 2, false, prompt));
        }
    }

    private void updateWorldTttHud(ServerLevel level, TicTacToeMatchState match, ActivitiesSavedData.PersistedMatchMetadata meta) {
        long now = level.getServer().overworld().getGameTime();
        Optional<BlockPos> anchor = resolveAnchorPos(ActivitiesSavedData.get(level.getServer()), match.getMatchId());
        String dimId = level.dimension().location().toString();
        for (UUID pid : List.of(match.getPlayerOneId(), match.getPlayerTwoId())) {
            ServerPlayer sp = level.getServer().getPlayerList().getPlayer(pid);
            if (sp == null) continue;
            boolean p1 = pid.equals(match.getPlayerOneId());
            String opp = p1 ? match.getPlayerTwoName() : match.getPlayerOneName();
            String prompt;
            if (match.getStatus().isTerminal()) {
                String resultText = match.getWinnerId() == null
                        ? Component.translatable("gui.mcaactivities.hud.draw").getString()
                        : (match.getWinnerId().equals(pid)
                        ? Component.translatable("gui.mcaactivities.hud.you_won").getString()
                        : Component.translatable("gui.mcaactivities.hud.opponent_won", opp).getString());
                prompt = resultText + " — " + Component.translatable("gui.mcaactivities.hud.rematch_hint").getString();
                terminalRematchHuds.put(pid, new TerminalHudTracker(
                        match.getMatchId(), now + TERMINAL_HUD_TTL_TICKS, dimId, anchor.orElse(null)));
            } else {
                terminalRematchHuds.remove(pid);
                String turnText = match.activePlayerId().equals(pid)
                        ? Component.translatable("gui.mcaactivities.hud.your_cell").getString()
                        : Component.translatable("gui.mcaactivities.hud.opponent_thinking", opp).getString();
                prompt = turnText + " | " + Component.translatable("gui.mcaactivities.hud.board_hint").getString();
            }
            ActivitiesNetwork.sendToPlayer(sp, new S2CActivityHudSyncPacket(
                    true, TabletopGameId.TIC_TAC_TOE, "activity.mcaactivities.tic_tac_toe",
                    p1 ? "X" : "O", "vs " + opp, 2, false, prompt));
        }
    }

    private static void clearHudForPlayers(MinecraftServer server, UUID a, UUID b) {
        S2CActivityHudSyncPacket clear = new S2CActivityHudSyncPacket(false, "", "", "", "", 0, false, "");
        for (UUID id : List.of(a, b)) {
            ServerPlayer sp = server.getPlayerList().getPlayer(id);
            if (sp != null) ActivitiesNetwork.sendToPlayer(sp, clear);
        }
    }

    // --- Miscellaneous Helpers ---

    private void stepNpcDiceTurn(MinecraftServer server, ServerLevel level, ActivitiesSavedData data,
                                 TavernDiceMatchState dice, ActivitiesSavedData.PersistedMatchMetadata meta, long now) {
        UUID npcId = dice.getCurrentSeat().getParticipantId();
        GameActionResult res;
        if (dice.getTurnPhase() == TavernDiceMatchState.TurnPhase.AWAITING_INITIAL_ROLL) {
            res = dice.rollInitial(npcId, dice.getRevision());
            if (res.accepted()) {
                playAnchoredSound(level, dice.getMatchId(), ModSounds.DICE_ROLL.get());
                matchCooldownUntilTick.put(dice.getMatchId(), now + 25L);
            }
        } else {
            TavernDiceAi.Decision d = TavernDiceAi.chooseAction(dice);
            res = switch (d) {
                case KEEP -> dice.keepRoll(npcId, dice.getRevision());
                case REROLL_DIE_A -> dice.rerollDie(npcId, 0, dice.getRevision());
                case REROLL_DIE_B -> dice.rerollDie(npcId, 1, dice.getRevision());
            };
            if (res.accepted()) {
                if (d != TavernDiceAi.Decision.KEEP) {
                    playAnchoredSound(level, dice.getMatchId(), ModSounds.DICE_CUP_SHAKE.get());
                }
                matchCooldownUntilTick.put(dice.getMatchId(), now + 22L);
            }
        }
        if (res.accepted()) {
            meta.timeoutRemainingTicks = safeConfigInt(() -> ActivitiesConfig.COMMON.gameTurnTimeoutTicks.get(), 6000);
            if (res.gameEnded()) {
                finalizeMatch(server, level, data, TabletopGameId.TAVERN_DICE, dice.getMatchId(),
                        dice.getSeats().stream().map(TavernDiceMatchState.Seat::getDisplayName).toList(),
                        "Tavern Dice", dice.getEndReason(), dice.getWinnerId(), dice.getCurrentRound(), now);
            }
            broadcastDiceUpdate(level, dice);
            data.setDirty();
        }
    }

    private void syncPhysicalClockNow(ServerLevel level, ActivitiesSavedData.PersistedMatchMetadata meta,
                                      boolean whiteToMove, boolean running, boolean flagFall) {
        if (level == null || meta == null || !meta.clockPaired) return;
        BlockPos cp = new BlockPos(meta.clockX, meta.clockY, meta.clockZ);
        if (!level.isLoaded(cp)) return;
        TabletopBoardBridge bridge = findBridgeWithClock(level, cp);
        if (bridge == null) return;
        long leftMs = meta.whiteOnLeftClock ? meta.whiteClockMs : meta.blackClockMs;
        long rightMs = meta.whiteOnLeftClock ? meta.blackClockMs : meta.whiteClockMs;
        String btn = (!running || flagFall) ? "NONE"
                : TableTopCraftGeometry.pressedButtonForRunningSide(whiteToMove, meta.whiteOnLeftClock);
        bridge.writeClock(level, cp, new TabletopBoardBridge.ClockSyncCommand(leftMs, rightMs, btn, flagFall));
    }

    private void playVillagerMoveChoreography(ServerLevel level, UUID npcId, BlockPos boardPos) {
        if (level == null || npcId == null) return;
        activityManager.playVillagerTabletopGesture(level, npcId, boardPos);
    }

    private void playChessMoveFeedback(ServerLevel level, ChessMatchState match, boolean capture, GameActionResult res, long now) {
        if (match.getPosition().isInCheck(match.getPosition().sideToMove())) {
            playAnchoredSound(level, match.getMatchId(), ModSounds.CHESS_CHECK.get());
            UUID npcId = match.isBlackNpc() ? match.getBlackPlayerId() : (match.isWhiteNpc() ? match.getWhitePlayerId() : null);
            if (npcId != null) {
                sayVillagerLine(level, npcId, otherPlayerId(match, npcId), "dialogue.mcaactivities.chess.check", now);
            }
        } else if (capture) {
            playAnchoredSound(level, match.getMatchId(), ModSounds.CHESS_CAPTURE.get());
            if (rng.nextDouble() < 0.30) {
                UUID npcId = match.isBlackNpc() ? match.getBlackPlayerId() : (match.isWhiteNpc() ? match.getWhitePlayerId() : null);
                if (npcId != null) {
                    sayVillagerLine(level, npcId, otherPlayerId(match, npcId), "dialogue.mcaactivities.chess.capture", now);
                }
            }
        } else {
            playAnchoredSound(level, match.getMatchId(), ModSounds.CHESS_MOVE.get());
        }
    }

    private void sayVillagerLine(ServerLevel level, UUID npcId, UUID playerId, String langKey, long now) {
        if (level == null || npcId == null || playerId == null) return;
        if (npcDialogueCooldownTick.getOrDefault(npcId, 0L) > now) return;
        Entity npc = level.getEntity(npcId);
        ServerPlayer sp = level.getServer().getPlayerList().getPlayer(playerId);
        if (npc != null && sp != null) {
            npcDialogueCooldownTick.put(npcId, now + 100L); // Rate-limited single channel (5s)
            McaCompat.sayToPlayer(npc, sp, Component.translatable(langKey));
        }
    }

    private void playAnchoredSound(ServerLevel level, UUID matchId, SoundEvent sound) {
        Optional<BlockPos> anchor = resolveAnchorPos(ActivitiesSavedData.get(level.getServer()), matchId);
        anchor.ifPresent(p -> {
            if (level.isLoaded(p)) {
                level.playSound(null, p, sound, SoundSource.BLOCKS, 0.7f, 1.0f);
            }
        });
    }

    private static void notifyMatchPlayers(MinecraftServer server, UUID a, UUID b, Component msg) {
        for (UUID id : List.of(a, b)) {
            ServerPlayer sp = server.getPlayerList().getPlayer(id);
            if (sp != null) sp.displayClientMessage(msg, true);
        }
    }

    private Optional<UUID> findMostRecentMatchForPlayer(ActivitiesSavedData data, UUID playerId) {
        UUID fallbackTerminal = null;
        for (ChessMatchState m : data.chessMatches().values()) {
            if (m.isParticipant(playerId) || m.getSpectators().contains(playerId)) {
                if (!m.getStatus().isTerminal()) return Optional.of(m.getMatchId());
                fallbackTerminal = m.getMatchId();
            }
        }
        for (ConnectFourMatchState m : data.connectFourMatches().values()) {
            if (m.isParticipant(playerId) || m.getSpectators().contains(playerId)) {
                if (!m.getStatus().isTerminal()) return Optional.of(m.getMatchId());
                fallbackTerminal = m.getMatchId();
            }
        }
        for (TicTacToeMatchState m : data.ticTacToeMatches().values()) {
            if (m.isParticipant(playerId) || m.getSpectators().contains(playerId)) {
                if (!m.getStatus().isTerminal()) return Optional.of(m.getMatchId());
                fallbackTerminal = m.getMatchId();
            }
        }
        for (TavernDiceMatchState m : data.diceMatches().values()) {
            if (m.isParticipant(playerId) || m.getSpectators().contains(playerId)) {
                if (!m.getStatus().isTerminal()) return Optional.of(m.getMatchId());
                fallbackTerminal = m.getMatchId();
            }
        }
        if (fallbackTerminal != null) return Optional.of(fallbackTerminal);
        for (var e : rematchContexts.entrySet()) {
            if (playerId.equals(e.getValue().seatOneId()) || playerId.equals(e.getValue().seatTwoId())) {
                return Optional.of(e.getKey());
            }
        }
        return Optional.empty();
    }

    public ChessDifficulty resolveDifficultyForNpc(ServerLevel level, ActivitiesSavedData data,
                                                   UUID npcId, String gameId, String overrideStr) {
        ChessDifficulty cap = safeDifficultyCap();
        ChessDifficulty fallback = defaultDifficultyForGame(gameId);
        boolean allowOverride = safeConfigBool(() -> ActivitiesConfig.COMMON.allowPlayerDifficultyOverride.get(), true);
        ChessDifficulty override = parseDifficultyOrNull(overrideStr);
        if (npcId == null) {
            return (allowOverride && override != null ? override : fallback).clampToCap(cap);
        }
        Entity ent = level.getEntity(npcId);
        String pers = ent instanceof LivingEntity le ? McaCompat.getPersonalityName(le) : "";
        String prof = ent instanceof LivingEntity le ? McaCompat.getProfessionId(le) : "";
        Set<String> traits = ent instanceof LivingEntity le ? McaCompat.getTraitIds(le) : Set.of();
        NpcGameProfile gp = data.getOrCreateNpcGameProfile(npcId);
        return gp.resolveDifficulty(gameId, cap, override, allowOverride, fallback, pers, prof, traits);
    }

    private NpcGameProfile.PlayStyle deriveNpcStyle(ServerLevel level, UUID npcId, String gameId) {
        Entity ent = npcId == null ? null : level.getEntity(npcId);
        String pers = ent instanceof LivingEntity le ? McaCompat.getPersonalityName(le) : "";
        String prof = ent instanceof LivingEntity le ? McaCompat.getProfessionId(le) : "";
        Set<String> traits = ent instanceof LivingEntity le ? McaCompat.getTraitIds(le) : Set.of();
        return NpcGameProfile.PlayStyle.derive(npcId, gameId, pers, prof, traits);
    }

    private Optional<String> detectAnyPlayableBoardGame(ServerLevel level, BlockPos pos) {
        for (TabletopBoardBridge bridge : locations.boardBridges()) {
            Optional<ResourceLocation> g = bridge.detectBoardGame(level, pos);
            if (g.isPresent()) return Optional.of(g.get().toString());
        }
        BlockState st = level.getBlockState(pos);
        if (st.is(ModBlocks.CHESSBOARD.get())) return Optional.of(TabletopGameId.CHESS);
        if (st.is(ModBlocks.GAME_TABLE.get())) return Optional.of(TabletopGameId.CONNECT_FOUR);
        return Optional.empty();
    }

    private TabletopBoardBridge findBridgeForBoard(ServerLevel level, BlockPos pos, ResourceLocation gameRl) {
        for (TabletopBoardBridge bridge : locations.boardBridges()) {
            Optional<ResourceLocation> g = bridge.detectBoardGame(level, pos);
            if (g.isPresent() && g.get().equals(gameRl)) return bridge;
        }
        return null;
    }

    private TabletopBoardBridge findBridgeWithClock(ServerLevel level, BlockPos pos) {
        for (TabletopBoardBridge bridge : locations.boardBridges()) {
            if (bridge.detectClock(level, pos)) return bridge;
        }
        return null;
    }

    private boolean verifyBoardFingerprintStillValid(ServerLevel level, BlockPos pos, ResourceLocation gameRl,
                                                     ActivitiesSavedData.PersistedMatchMetadata meta) {
        if (!level.isLoaded(pos)) return true;
        TabletopBoardBridge bridge = findBridgeForBoard(level, pos, gameRl);
        if ("table_top_craft".equals(meta.bridgeId)) {
            if (bridge == null) return false;
            String curFp = bridge.boardFingerprint(level, pos).orElse("");
            return meta.blockFingerprint.isBlank() || curFp.equals(meta.blockFingerprint);
        }
        return bridge != null || isNativeBoardForGame(level, pos, gameRl.toString());
    }

    private static boolean isNativeBoardForGame(ServerLevel level, BlockPos pos, String gameId) {
        BlockState st = level.getBlockState(pos);
        if (TabletopGameId.CHESS.equals(gameId)) return st.is(ModBlocks.CHESSBOARD.get());
        return st.is(ModBlocks.GAME_TABLE.get());
    }

    private static boolean shouldOpenScreenOnStart(TabletopBoardBridge bridge) {
        if (bridge == null) return true; // Native blocks use screen UI
        return !safeConfigBool(() -> ActivitiesConfig.COMMON.worldFirstTabletopMode.get(), true);
    }

    private boolean resolveFirstSeat(String pref) {
        if ("SECOND".equalsIgnoreCase(pref)) return false;
        if ("RANDOM".equalsIgnoreCase(pref)) return rng.nextBoolean();
        return true;
    }

    private static String normalizeSidePreference(String pref) {
        if ("SECOND".equalsIgnoreCase(pref)) return "SECOND";
        if ("RANDOM".equalsIgnoreCase(pref)) return "RANDOM";
        return "FIRST";
    }

    private static boolean isStandardEmptyBoard(String gameId, String state) {
        if (state == null || state.isBlank()) return true;
        if (TabletopGameId.CHESS.equals(gameId)) return boardStatesEquivalent(gameId, state, ChessPosition.START_FEN);
        if (TabletopGameId.CONNECT_FOUR.equals(gameId)) return ConnectFourMatchState.EMPTY_TTC_GAME.equals(state);
        if (TabletopGameId.TIC_TAC_TOE.equals(gameId)) return TicTacToeMatchState.EMPTY_TTC_GAME.equals(state);
        return true;
    }

    private static boolean isValidAdoptableSetup(String gameId, String state) {
        if (TabletopGameId.CHESS.equals(gameId)) {
            var v = ChessPosition.validateForAdoption(state);
            return v.valid() && !v.alreadyTerminal();
        }
        if (TabletopGameId.CONNECT_FOUR.equals(gameId)) {
            var v = ConnectFourMatchState.validateBoardSnapshot(state);
            return v.valid() && !v.alreadyTerminal();
        }
        if (TabletopGameId.TIC_TAC_TOE.equals(gameId)) {
            var v = TicTacToeMatchState.validateBoardSnapshot(state);
            return v.valid() && !v.alreadyTerminal();
        }
        return false;
    }

    public static boolean boardStatesEquivalent(String gameId, String a, String b) {
        if (a == null || b == null) return false;
        if (TabletopGameId.CHESS.equals(gameId)) {
            String[] pa = a.trim().split("\\s+");
            String[] pb = b.trim().split("\\s+");
            return pa.length >= 2 && pb.length >= 2 && pa[0].equals(pb[0]) && pa[1].equals(pb[1]);
        }
        return a.trim().equals(b.trim());
    }

    private static ChessMove findLegalChessMove(ChessPosition pos, int from, int to, PieceType promo) {
        for (ChessMove m : ChessMoveGenerator.generateLegalMovesFrom(pos, from)) {
            if (m.to() != to) continue;
            if (m.promotion() == null && promo == null) return m;
            if (m.promotion() != null && (m.promotion() == promo || (promo == null && m.promotion() == PieceType.QUEEN))) {
                return m;
            }
        }
        return null;
    }

    private static ServerLevel resolveMatchLevel(MinecraftServer server, ActivitiesSavedData data, UUID matchId) {
        if (server == null) return null;
        ActivitiesSavedData.PersistedBoardAnchor anchor = data.matchAnchors().get(matchId);
        if (anchor == null) return server.overworld();
        return resolveLevel(server, anchor.dimensionId());
    }

    public static boolean isValidPromotionChar(char ch) {
        return ch == '\0' || ch == 'q' || ch == 'r' || ch == 'b' || ch == 'n'
                || ch == 'Q' || ch == 'R' || ch == 'B' || ch == 'N';
    }

    private static ServerLevel resolveLevel(MinecraftServer server, String dimId) {
        if (server == null) return null;
        if (dimId == null || dimId.isBlank()) return server.overworld();
        ResourceLocation rl = ResourceLocation.tryParse(dimId);
        if (rl == null) return null;
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, rl));
    }

    private static Optional<BlockPos> resolveAnchorPos(ActivitiesSavedData data, UUID matchId) {
        ActivitiesSavedData.PersistedBoardAnchor a = data.matchAnchors().get(matchId);
        return a == null ? Optional.empty() : Optional.of(new BlockPos(a.x(), a.y(), a.z()));
    }

    private static UUID otherPlayerId(ChessMatchState match, UUID id) {
        return id.equals(match.getWhitePlayerId()) ? match.getBlackPlayerId() : match.getWhitePlayerId();
    }

    private static String formatOutcomeText(GameEndReason reason, UUID winnerId, ActivitiesSavedData data, UUID matchId) {
        if (winnerId != null) {
            String name = resolveParticipantName(data, matchId, winnerId);
            return name + " won (" + reason.name().toLowerCase() + ")";
        }
        return reason.isDraw() ? "Draw (" + reason.name().toLowerCase() + ")" : reason.name();
    }

    private static String resolveParticipantName(ActivitiesSavedData data, UUID matchId, UUID participantId) {
        ChessMatchState c = data.chessMatches().get(matchId);
        if (c != null) return participantId.equals(c.getWhitePlayerId()) ? c.getWhiteName() : c.getBlackName();
        ConnectFourMatchState c4 = data.connectFourMatches().get(matchId);
        if (c4 != null) return participantId.equals(c4.getPlayerOneId()) ? c4.getPlayerOneName() : c4.getPlayerTwoName();
        TicTacToeMatchState ttt = data.ticTacToeMatches().get(matchId);
        if (ttt != null) return participantId.equals(ttt.getPlayerOneId()) ? ttt.getPlayerOneName() : ttt.getPlayerTwoName();
        TavernDiceMatchState d = data.diceMatches().get(matchId);
        if (d != null) {
            return d.getSeats().stream().filter(s -> s.getParticipantId().equals(participantId))
                    .map(TavernDiceMatchState.Seat::getDisplayName).findFirst().orElse("Player");
        }
        return "Player";
    }

    private static String formatClockMs(long ms) {
        long sec = Math.max(0L, (ms + 999L) / 1000L);
        return String.format("%d:%02d", sec / 60L, sec % 60L);
    }

    private static String blockRegistryFingerprint(ServerLevel level, BlockPos pos) {
        BlockState st = level.getBlockState(pos);
        ResourceLocation key = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(st.getBlock());
        return (key == null ? st.getBlock().getDescriptionId() : key.toString()) + "|"
                + TableTopCraftBoardBridge.extractHorizontalFacing(st).getName();
    }

    private static long computeStyleSeed(UUID npcId, String gameId, UUID matchId) {
        long h = matchId.getMostSignificantBits() ^ matchId.getLeastSignificantBits();
        if (npcId != null) h ^= npcId.getMostSignificantBits() * 31L;
        if (gameId != null) h ^= gameId.hashCode() * 0x9E3779B97F4A7C15L;
        return h;
    }

    private static ChessDifficulty defaultDifficultyForGame(String gameId) {
        try {
            if (TabletopGameId.CONNECT_FOUR.equals(gameId)) return ActivitiesConfig.COMMON.defaultConnectFourDifficulty.get();
            if (TabletopGameId.TIC_TAC_TOE.equals(gameId)) return ActivitiesConfig.COMMON.defaultTicTacToeDifficulty.get();
            return ActivitiesConfig.COMMON.defaultChessDifficulty.get();
        } catch (IllegalStateException ignored) {
            return ChessDifficulty.CASUAL;
        }
    }

    private static ChessDifficulty safeDifficultyCap() {
        try {
            return ActivitiesConfig.COMMON.maxGameDifficultyCap.get();
        } catch (IllegalStateException ignored) {
            return ChessDifficulty.EXPERT;
        }
    }

    private static ChessDifficulty parseDifficulty(String raw, ChessDifficulty fallback) {
        ChessDifficulty d = parseDifficultyOrNull(raw);
        return d == null ? fallback : d;
    }

    private static ChessDifficulty parseDifficultyOrNull(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return ChessDifficulty.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static int safeConfigInt(java.util.function.IntSupplier sup, int fallback) {
        try { return sup.getAsInt(); } catch (IllegalStateException ignored) { return fallback; }
    }

    private static boolean safeConfigBool(java.util.function.BooleanSupplier sup, boolean fallback) {
        try { return sup.getAsBoolean(); } catch (IllegalStateException ignored) { return fallback; }
    }

    private static void bindNativeBlockEntity(ServerLevel level, BlockPos pos, UUID matchId, String fen, int from, int to) {
        if (pos != null && level.isLoaded(pos) && level.getBlockEntity(pos) instanceof ChessboardBlockEntity cbe) {
            cbe.setActiveMatch(matchId, fen, from, to);
        }
    }

    private static void bindNativeGameTable(ServerLevel level, BlockPos pos, UUID matchId) {
        if (pos != null && level.isLoaded(pos) && level.getBlockEntity(pos) instanceof GameTableBlockEntity gte) {
            gte.setActiveMatchId(matchId);
        }
    }
}
