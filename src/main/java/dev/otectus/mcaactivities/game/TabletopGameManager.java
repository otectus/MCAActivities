package dev.otectus.mcaactivities.game;

import dev.otectus.mcaactivities.activity.ActivityManager;
import dev.otectus.mcaactivities.activity.ActivityServices;
import dev.otectus.mcaactivities.api.TabletopBoardBridge;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.compat.tabletopcraft.TableTopCraftBoardBridge;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.game.GameActionResult;
import dev.otectus.mcaactivities.core.game.GameEndReason;
import dev.otectus.mcaactivities.core.game.GameStatus;
import dev.otectus.mcaactivities.core.game.MatchHistoryBuffer;
import dev.otectus.mcaactivities.core.game.StakesContract;
import dev.otectus.mcaactivities.core.game.TabletopGameId;
import dev.otectus.mcaactivities.core.game.chess.ChessMatchState;
import dev.otectus.mcaactivities.core.game.chess.ChessMove;
import dev.otectus.mcaactivities.core.game.chess.ChessMoveGenerator;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.chess.PieceColor;
import dev.otectus.mcaactivities.core.game.chess.PieceType;
import dev.otectus.mcaactivities.core.game.chess.ai.ChessDifficulty;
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
import dev.otectus.mcaactivities.core.scheduling.PerformanceMetricsCollector;
import dev.otectus.mcaactivities.location.LocationDiscoveryService;
import dev.otectus.mcaactivities.network.ActivitiesNetwork;
import dev.otectus.mcaactivities.network.packets.C2SChessActionPacket;
import dev.otectus.mcaactivities.network.packets.C2SDiceActionPacket;
import dev.otectus.mcaactivities.network.packets.C2STtcGameActionPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenChessScreenPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenDiceScreenPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenTtcGameScreenPacket;
import dev.otectus.mcaactivities.persistence.ActivitiesSavedData;
import dev.otectus.mcaactivities.block.entity.ChessboardBlockEntity;
import dev.otectus.mcaactivities.block.entity.GameTableBlockEntity;
import dev.otectus.mcaactivities.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-authoritative manager for all tabletop games (Chess, Tavern Dice, Connect Four, Tic-Tac-Toe).
 * Supports physical Table Top Craft 3D sync, native board sync, async Chess AI, and spectators.
 */
public final class TabletopGameManager implements ActivityServices.GameStarter {
    private static final ResourceLocation CHESS_RL = ResourceLocation.parse(TabletopGameId.CHESS);
    private static final ResourceLocation C4_RL = ResourceLocation.parse(TabletopGameId.CONNECT_FOUR);
    private static final ResourceLocation TTT_RL = ResourceLocation.parse(TabletopGameId.TIC_TAC_TOE);

    private final AsyncChessWorker chessWorker = new AsyncChessWorker();
    private final LocationDiscoveryService locations;
    private final ActivityManager activityManager;
    private final PerformanceMetricsCollector metrics;
    private final Random rng = new Random();
    private final Set<UUID> pendingChessAi = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> matchCooldownUntilTick = new HashMap<>();
    private final Map<UUID, Long> matchLastTurnTick = new HashMap<>();
    private final Map<UUID, UUID> matchToActivity = new HashMap<>();
    public interface GameEventHook {
        void onGameStarted(ServerLevel level, UUID instanceId, ResourceLocation gameId, UUID matchId, List<UUID> players);
        void onGameCompleted(MinecraftServer server, UUID instanceId, ResourceLocation gameId, UUID matchId, String endReason, UUID winnerId);
    }

    private StakesContract stakesContract = StakesContract.NO_OP;
    private volatile GameEventHook gameEventHook;

    public TabletopGameManager(LocationDiscoveryService locations,
                               ActivityManager activityManager,
                               PerformanceMetricsCollector metrics) {
        this.locations = locations;
        this.activityManager = activityManager;
        this.metrics = metrics;
    }

    public void setStakesContract(StakesContract contract) {
        this.stakesContract = contract == null ? StakesContract.NO_OP : contract;
    }

    public void setGameEventHook(GameEventHook hook) {
        this.gameEventHook = hook;
    }

    public void onServerStarting() {
        chessWorker.start();
    }

    public void onServerStopping() {
        chessWorker.shutdown();
        pendingChessAi.clear();
        matchCooldownUntilTick.clear();
        matchLastTurnTick.clear();
        matchToActivity.clear();
    }

    @Override
    public Optional<UUID> startMatchForActivity(ServerLevel level, ActivityDefinitionSpec spec,
                                                ActivityInstanceState instance, BlockPos boardPos) {
        List<ActivityParticipantRecord> active = instance.getParticipants().values().stream()
                .filter(p -> p.getRole().countsTowardCapacity() && p.getState().isCommitted())
                .toList();
        if (active.size() < 2) return Optional.empty();

        UUID matchId = UUID.randomUUID();
        String gameId = spec.tabletopGameId();
        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        if (boardPos != null && !boardPos.equals(BlockPos.ZERO)) {
            data.matchAnchors().put(matchId, new ActivitiesSavedData.PersistedBoardAnchor(
                    level.dimension().location().toString(), boardPos.getX(), boardPos.getY(), boardPos.getZ()));
        }
        matchToActivity.put(matchId, instance.getInstanceId());
        matchLastTurnTick.put(matchId, level.getGameTime());

        if (TabletopGameId.CHESS.equals(gameId)) {
            ActivityParticipantRecord p1 = active.get(0);
            ActivityParticipantRecord p2 = active.get(1);
            ChessMatchState match = new ChessMatchState(
                    matchId, p1.getParticipantId(), p1.getDisplayName(), p1.isNpc(),
                    p2.getParticipantId(), p2.getDisplayName(), p2.isNpc(), ChessPosition.standard());
            data.chessMatches().put(matchId, match);
            syncPhysicalBoard(level, matchId, CHESS_RL, match.getPosition().toFen(), -1, -1, false);
            bindNativeBlockEntity(level, boardPos, matchId, match.getPosition().toFen(), -1, -1);
            stakesContract.onMatchStarted(gameId, matchId);
            broadcastChessUpdate(level, match);
        } else if (TabletopGameId.TAVERN_DICE.equals(gameId)) {
            List<TavernDiceMatchState.Seat> seats = new ArrayList<>();
            for (ActivityParticipantRecord r : active) {
                seats.add(new TavernDiceMatchState.Seat(r.getParticipantId(), r.getDisplayName(), r.isNpc(), 0.5));
            }
            TavernDiceMatchState match = new TavernDiceMatchState(matchId, seats, new Random());
            data.diceMatches().put(matchId, match);
            bindNativeGameTable(level, boardPos, matchId);
            stakesContract.onMatchStarted(gameId, matchId);
            broadcastDiceUpdate(level, match);
        } else if (TabletopGameId.CONNECT_FOUR.equals(gameId)) {
            ActivityParticipantRecord p1 = active.get(0);
            ActivityParticipantRecord p2 = active.get(1);
            ConnectFourMatchState match = new ConnectFourMatchState(
                    matchId, p1.getParticipantId(), p1.getDisplayName(), p1.isNpc(),
                    p2.getParticipantId(), p2.getDisplayName(), p2.isNpc());
            data.connectFourMatches().put(matchId, match);
            syncPhysicalBoard(level, matchId, C4_RL, match.toTtcGameString(), -1, -1, false);
            stakesContract.onMatchStarted(gameId, matchId);
            broadcastTtcUpdate(level, "connect_four", matchId);
        } else if (TabletopGameId.TIC_TAC_TOE.equals(gameId)) {
            ActivityParticipantRecord p1 = active.get(0);
            ActivityParticipantRecord p2 = active.get(1);
            TicTacToeMatchState match = new TicTacToeMatchState(
                    matchId, p1.getParticipantId(), p1.getDisplayName(), p1.isNpc(),
                    p2.getParticipantId(), p2.getDisplayName(), p2.isNpc());
            data.ticTacToeMatches().put(matchId, match);
            syncPhysicalBoard(level, matchId, TTT_RL, match.toTtcGameString(), -1, -1, false);
            stakesContract.onMatchStarted(gameId, matchId);
            broadcastTtcUpdate(level, "tic_tac_toe", matchId);
        } else {
            return Optional.empty();
        }
        if (gameEventHook != null) {
            gameEventHook.onGameStarted(level, instance.getInstanceId(), ResourceLocation.parse(gameId), matchId,
                    active.stream().map(ActivityParticipantRecord::getParticipantId).toList());
        }
        data.setDirty();
        return Optional.of(matchId);
    }

    public UUID startQuickChessWithPlayer(ServerPlayer player, LivingEntity opponent, BlockPos boardPos) {
        ServerLevel level = player.serverLevel();
        ActivitiesSavedData data = ActivitiesSavedData.get(player.server);
        if (boardPos != null) {
            Optional<UUID> existing = findActiveMatchAtPos(data, level.dimension().location().toString(), boardPos);
            if (existing.isPresent()) {
                ChessMatchState m = data.chessMatches().get(existing.get());
                if (m != null) {
                    if (!m.isParticipant(player.getUUID()) && ActivitiesConfig.COMMON.enableSpectators.get()) {
                        m.addSpectator(player.getUUID());
                    }
                    sendChessToPlayer(player, m);
                    return m.getMatchId();
                }
            }
        }

        UUID matchId = UUID.randomUUID();
        boolean npcOpp = opponent != null;
        UUID oppId = npcOpp ? opponent.getUUID() : UUID.randomUUID();
        String oppName = npcOpp ? opponent.getDisplayName().getString() : "Practice Partner";
        ChessMatchState match = new ChessMatchState(
                matchId, player.getUUID(), player.getName().getString(), false,
                oppId, oppName, true, ChessPosition.standard());
        data.chessMatches().put(matchId, match);
        if (boardPos != null) {
            data.matchAnchors().put(matchId, new ActivitiesSavedData.PersistedBoardAnchor(
                    level.dimension().location().toString(), boardPos.getX(), boardPos.getY(), boardPos.getZ()));
            syncPhysicalBoard(level, matchId, CHESS_RL, match.getPosition().toFen(), -1, -1, false);
            bindNativeBlockEntity(level, boardPos, matchId, match.getPosition().toFen(), -1, -1);
        }
        matchLastTurnTick.put(matchId, level.getGameTime());
        if (gameEventHook != null) {
            gameEventHook.onGameStarted(level, matchId, CHESS_RL, matchId, List.of(player.getUUID(), oppId));
        }
        data.setDirty();
        sendChessToPlayer(player, match);
        return matchId;
    }

    public UUID startQuickDiceWithPlayer(ServerPlayer player, List<LivingEntity> nearbyNpcs, BlockPos tablePos) {
        ServerLevel level = player.serverLevel();
        ActivitiesSavedData data = ActivitiesSavedData.get(player.server);
        if (tablePos != null) {
            Optional<UUID> existing = findActiveMatchAtPos(data, level.dimension().location().toString(), tablePos);
            if (existing.isPresent()) {
                TavernDiceMatchState d = data.diceMatches().get(existing.get());
                if (d != null) {
                    if (!d.isParticipant(player.getUUID()) && ActivitiesConfig.COMMON.enableSpectators.get()) {
                        d.addSpectator(player.getUUID());
                    }
                    sendDiceToPlayer(player, d);
                    return d.getMatchId();
                }
            }
        }
        UUID matchId = UUID.randomUUID();
        List<TavernDiceMatchState.Seat> seats = new ArrayList<>();
        seats.add(new TavernDiceMatchState.Seat(player.getUUID(), player.getName().getString(), false, 0.5));
        for (LivingEntity npc : nearbyNpcs) {
            if (seats.size() >= 4) break;
            seats.add(new TavernDiceMatchState.Seat(npc.getUUID(), npc.getDisplayName().getString(), true, 0.4 + rng.nextDouble() * 0.4));
        }
        if (seats.size() < 2) {
            seats.add(new TavernDiceMatchState.Seat(UUID.randomUUID(), "Tavern Regular", true, 0.55));
        }
        TavernDiceMatchState match = new TavernDiceMatchState(matchId, seats, new Random());
        data.diceMatches().put(matchId, match);
        if (tablePos != null) {
            data.matchAnchors().put(matchId, new ActivitiesSavedData.PersistedBoardAnchor(
                    level.dimension().location().toString(), tablePos.getX(), tablePos.getY(), tablePos.getZ()));
            bindNativeGameTable(level, tablePos, matchId);
        }
        matchLastTurnTick.put(matchId, level.getGameTime());
        if (gameEventHook != null) {
            gameEventHook.onGameStarted(level, matchId, ResourceLocation.parse(TabletopGameId.TAVERN_DICE), matchId,
                    seats.stream().map(TavernDiceMatchState.Seat::getParticipantId).toList());
        }
        data.setDirty();
        sendDiceToPlayer(player, match);
        return matchId;
    }

    public UUID startQuickTtcWithPlayer(ServerPlayer player, LivingEntity opponent, BlockPos pos, String gameType) {
        ServerLevel level = player.serverLevel();
        ActivitiesSavedData data = ActivitiesSavedData.get(player.server);
        UUID matchId = UUID.randomUUID();
        UUID oppId = opponent != null ? opponent.getUUID() : UUID.randomUUID();
        String oppName = opponent != null ? opponent.getDisplayName().getString() : "Challenger";
        if ("connect_four".equals(gameType)) {
            ConnectFourMatchState m = new ConnectFourMatchState(
                    matchId, player.getUUID(), player.getName().getString(), false, oppId, oppName, true);
            data.connectFourMatches().put(matchId, m);
            if (pos != null) {
                data.matchAnchors().put(matchId, new ActivitiesSavedData.PersistedBoardAnchor(
                        level.dimension().location().toString(), pos.getX(), pos.getY(), pos.getZ()));
                syncPhysicalBoard(level, matchId, C4_RL, m.toTtcGameString(), -1, -1, false);
            }
            sendTtcToPlayer(player, "connect_four", m.getMatchId(), m.toTtcGameString(), m.getPlayerOneName(), m.getPlayerTwoName(),
                    m.getTurn(), false, m.activePlayerId().equals(player.getUUID()), m.getStatus().name(), m.getEndReason().name(), "", m.getRevision());
        } else {
            TicTacToeMatchState m = new TicTacToeMatchState(
                    matchId, player.getUUID(), player.getName().getString(), false, oppId, oppName, true);
            data.ticTacToeMatches().put(matchId, m);
            if (pos != null) {
                data.matchAnchors().put(matchId, new ActivitiesSavedData.PersistedBoardAnchor(
                        level.dimension().location().toString(), pos.getX(), pos.getY(), pos.getZ()));
                syncPhysicalBoard(level, matchId, TTT_RL, m.toTtcGameString(), -1, -1, false);
            }
            sendTtcToPlayer(player, "tic_tac_toe", m.getMatchId(), m.toTtcGameString(), m.getPlayerOneName(), m.getPlayerTwoName(),
                    m.getTurn(), false, m.activePlayerId().equals(player.getUUID()), m.getStatus().name(), m.getEndReason().name(), "", m.getRevision());
        }
        matchLastTurnTick.put(matchId, level.getGameTime());
        if (gameEventHook != null) {
            gameEventHook.onGameStarted(level, matchId, "connect_four".equals(gameType) ? C4_RL : TTT_RL,
                    matchId, List.of(player.getUUID(), oppId));
        }
        data.setDirty();
        return matchId;
    }

    public void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        long now = level.getGameTime();
        ActivitiesSavedData data = ActivitiesSavedData.get(server);
        int timeoutTicks = ActivitiesConfig.COMMON.gameTurnTimeoutTicks.get();

        // 1. Chess matches: TTC 3D board sync, timeouts, async NPC AI
        for (ChessMatchState match : new ArrayList<>(data.chessMatches().values())) {
            if (match.getStatus().isTerminal()) continue;
            reconcilePhysicalChessBoard(server, data, match);

            long lastTurn = matchLastTurnTick.getOrDefault(match.getMatchId(), now);
            if (now - lastTurn > timeoutTicks) {
                match.abandon(GameEndReason.TIMEOUT);
                onMatchEnded(server, TabletopGameId.CHESS, match.getMatchId(),
                        List.of(match.getWhiteName(), match.getBlackName()), "Timeout", match.getSanHistory().size(), now);
                broadcastChessUpdate(level, match);
                continue;
            }

            if (match.isNpcTurn() && !pendingChessAi.contains(match.getMatchId())
                    && matchCooldownUntilTick.getOrDefault(match.getMatchId(), 0L) <= now) {
                launchNpcChessSearch(server, match);
            }
        }

        // 2. Dice matches: NPC turn pacing & timeouts
        for (TavernDiceMatchState dice : new ArrayList<>(data.diceMatches().values())) {
            if (dice.getStatus().isTerminal()) continue;
            long lastTurn = matchLastTurnTick.getOrDefault(dice.getMatchId(), now);
            if (now - lastTurn > timeoutTicks) {
                dice.abandon(GameEndReason.TIMEOUT);
                onMatchEnded(server, TabletopGameId.TAVERN_DICE, dice.getMatchId(),
                        dice.getSeats().stream().map(TavernDiceMatchState.Seat::getDisplayName).toList(),
                        "Timeout", dice.getCurrentRound(), now);
                broadcastDiceUpdate(level, dice);
                continue;
            }
            if (dice.getCurrentSeat().isNpc() && matchCooldownUntilTick.getOrDefault(dice.getMatchId(), 0L) <= now) {
                stepNpcDiceTurn(server, level, dice, now);
            }
        }

        // 3. Connect Four & Tic-Tac-Toe: TTC 3D sync + NPC turns
        for (ConnectFourMatchState c4 : new ArrayList<>(data.connectFourMatches().values())) {
            if (c4.getStatus().isTerminal()) continue;
            reconcilePhysicalC4Board(server, data, c4);
            if (c4.isNpcTurn() && matchCooldownUntilTick.getOrDefault(c4.getMatchId(), 0L) <= now) {
                int col = ConnectFourAi.chooseColumn(c4, 2, rng);
                if (col >= 0) {
                    GameActionResult res = c4.dropPiece(c4.activePlayerId(), col, c4.getRevision());
                    if (res.accepted()) {
                        matchLastTurnTick.put(c4.getMatchId(), now);
                        matchCooldownUntilTick.put(c4.getMatchId(), now + 24L);
                        syncPhysicalBoard(level, c4.getMatchId(), C4_RL, c4.toTtcGameString(), col, -1, false);
                        if (res.gameEnded()) {
                            onMatchEnded(server, TabletopGameId.CONNECT_FOUR, c4.getMatchId(),
                                    List.of(c4.getPlayerOneName(), c4.getPlayerTwoName()),
                                    c4.getEndReason().name(), c4.getTotalPieces(), now);
                        }
                        broadcastTtcUpdate(level, "connect_four", c4.getMatchId());
                    }
                }
            }
        }

        for (TicTacToeMatchState ttt : new ArrayList<>(data.ticTacToeMatches().values())) {
            if (ttt.getStatus().isTerminal()) continue;
            reconcilePhysicalTttBoard(server, data, ttt);
            if (ttt.isNpcTurn() && matchCooldownUntilTick.getOrDefault(ttt.getMatchId(), 0L) <= now) {
                int cell = TicTacToeAi.chooseCell(ttt, 2, rng);
                if (cell >= 0) {
                    GameActionResult res = ttt.playCell(ttt.activePlayerId(), cell, ttt.getRevision());
                    if (res.accepted()) {
                        matchLastTurnTick.put(ttt.getMatchId(), now);
                        matchCooldownUntilTick.put(ttt.getMatchId(), now + 24L);
                        syncPhysicalBoard(level, ttt.getMatchId(), TTT_RL, ttt.toTtcGameString(), cell, -1, false);
                        if (res.gameEnded()) {
                            onMatchEnded(server, TabletopGameId.TIC_TAC_TOE, ttt.getMatchId(),
                                    List.of(ttt.getPlayerOneName(), ttt.getPlayerTwoName()),
                                    ttt.getEndReason().name(), 9, now);
                        }
                        broadcastTtcUpdate(level, "tic_tac_toe", ttt.getMatchId());
                    }
                }
            }
        }
    }

    private void launchNpcChessSearch(MinecraftServer server, ChessMatchState match) {
        UUID matchId = match.getMatchId();
        long expectedRevision = match.getRevision();
        ChessPosition snapshot = match.getPosition();
        ChessDifficulty diff = ActivitiesConfig.COMMON.defaultChessDifficulty.get();
        int nodeBudget = ActivitiesConfig.COMMON.chessSearchNodeBudget.get();
        long timeBudget = ActivitiesConfig.COMMON.chessSearchTimeBudgetMs.get();

        pendingChessAi.add(matchId);
        chessWorker.submit(matchId, snapshot, diff, nodeBudget, timeBudget)
                .whenComplete((result, err) -> server.execute(() -> {
                    pendingChessAi.remove(matchId);
                    if (err != null || result == null || result.bestMove() == null || result.cancelled()) {
                        return;
                    }
                    metrics.recordChessSearch(result.elapsedMillis());
                    ActivitiesSavedData data = ActivitiesSavedData.get(server);
                    ChessMatchState live = data.chessMatches().get(matchId);
                    if (live == null || live.getStatus().isTerminal() || live.getRevision() != expectedRevision) {
                        return; // Stale result discarded safely!
                    }
                    UUID npcId = live.activePlayerId();
                    ChessMove move = result.bestMove();
                    GameActionResult res = live.submitMove(npcId, move.from(), move.to(), move.promotion(), expectedRevision);
                    if (res.accepted()) {
                        ServerLevel overworld = server.overworld();
                        long now = overworld.getGameTime();
                        matchLastTurnTick.put(matchId, now);
                        matchCooldownUntilTick.put(matchId, now + 24L);
                        syncPhysicalBoard(overworld, matchId, CHESS_RL, live.getPosition().toFen(), move.from(), move.to(), move.capture());
                        playChessMoveFeedback(overworld, live, move, res);
                        if (res.gameEnded()) {
                            onMatchEnded(server, TabletopGameId.CHESS, matchId,
                                    List.of(live.getWhiteName(), live.getBlackName()),
                                    live.getEndReason().name(), live.getSanHistory().size(), now);
                        }
                        broadcastChessUpdate(overworld, live);
                        data.setDirty();
                    }
                }));
    }

    private void stepNpcDiceTurn(MinecraftServer server, ServerLevel level, TavernDiceMatchState dice, long now) {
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
            matchLastTurnTick.put(dice.getMatchId(), now);
            if (res.gameEnded()) {
                onMatchEnded(server, TabletopGameId.TAVERN_DICE, dice.getMatchId(),
                        dice.getSeats().stream().map(TavernDiceMatchState.Seat::getDisplayName).toList(),
                        dice.getEndReason().name(), dice.getCurrentRound(), now);
            }
            broadcastDiceUpdate(level, dice);
            ActivitiesSavedData.get(server).setDirty();
        }
    }

    public void handleChessPacket(ServerPlayer player, C2SChessActionPacket pkt) {
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        if (!activityManager.getRateLimiter().tryConsume(player.getUUID(), now)) return;

        ActivitiesSavedData data = ActivitiesSavedData.get(player.server);
        ChessMatchState match = data.chessMatches().get(pkt.matchId());
        if (match == null) return;

        if (pkt.action() == C2SChessActionPacket.Action.REMATCH) {
            if (!match.getStatus().isTerminal() || !match.isParticipant(player.getUUID())) return;
            UUID nextId = UUID.randomUUID();
            ChessMatchState rematch = match.createRematch(nextId, true);
            data.chessMatches().put(nextId, rematch);
            var anchor = data.matchAnchors().get(match.getMatchId());
            if (anchor != null) data.matchAnchors().put(nextId, anchor);
            matchLastTurnTick.put(nextId, now);
            syncPhysicalBoard(level, nextId, CHESS_RL, rematch.getPosition().toFen(), -1, -1, false);
            broadcastChessUpdate(level, rematch);
            data.setDirty();
            return;
        }

        GameActionResult res = switch (pkt.action()) {
            case MOVE -> {
                PieceType promo = pkt.promotionChar() == '\0' ? null : PieceType.fromPromoChar(pkt.promotionChar());
                yield match.submitMove(player.getUUID(), pkt.fromSquare(), pkt.toSquare(), promo, pkt.expectedRevision());
            }
            case OFFER_OR_ACCEPT_DRAW -> match.offerOrAcceptDraw(player.getUUID());
            case CLAIM_DRAW -> match.claimDraw(player.getUUID());
            case RESIGN -> match.resign(player.getUUID());
            default -> GameActionResult.rejected("game.mcaactivities.illegal_move", match.getRevision());
        };

        if (res.accepted()) {
            chessWorker.cancelMatchSearch(match.getMatchId());
            matchLastTurnTick.put(match.getMatchId(), now);
            matchCooldownUntilTick.put(match.getMatchId(), now + 26L);
            syncPhysicalBoard(level, match.getMatchId(), CHESS_RL, match.getPosition().toFen(),
                    match.getLastFrom(), match.getLastTo(), false);
            if (pkt.action() == C2SChessActionPacket.Action.MOVE) {
                playChessMoveFeedback(level, match, null, res);
            }
            if (res.gameEnded()) {
                onMatchEnded(player.server, TabletopGameId.CHESS, match.getMatchId(),
                        List.of(match.getWhiteName(), match.getBlackName()),
                        match.getEndReason().name(), match.getSanHistory().size(), now);
            }
            broadcastChessUpdate(level, match);
            data.setDirty();
        } else {
            player.displayClientMessage(Component.translatable(res.messageKey()), true);
            sendChessToPlayer(player, match);
        }
    }

    public void handleDicePacket(ServerPlayer player, C2SDiceActionPacket pkt) {
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        if (!activityManager.getRateLimiter().tryConsume(player.getUUID(), now)) return;
        ActivitiesSavedData data = ActivitiesSavedData.get(player.server);
        TavernDiceMatchState dice = data.diceMatches().get(pkt.matchId());
        if (dice == null) return;

        if (pkt.action() == C2SDiceActionPacket.Action.REMATCH) {
            if (!dice.getStatus().isTerminal() || !dice.isParticipant(player.getUUID())) return;
            UUID nextId = UUID.randomUUID();
            TavernDiceMatchState rematch = dice.createRematch(nextId, new Random());
            data.diceMatches().put(nextId, rematch);
            var anchor = data.matchAnchors().get(dice.getMatchId());
            if (anchor != null) data.matchAnchors().put(nextId, anchor);
            matchLastTurnTick.put(nextId, now);
            broadcastDiceUpdate(level, rematch);
            data.setDirty();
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
            matchLastTurnTick.put(dice.getMatchId(), now);
            matchCooldownUntilTick.put(dice.getMatchId(), now + 22L);
            if (pkt.action() == C2SDiceActionPacket.Action.ROLL) {
                playAnchoredSound(level, dice.getMatchId(), ModSounds.DICE_ROLL.get());
            } else if (pkt.action() == C2SDiceActionPacket.Action.REROLL_A || pkt.action() == C2SDiceActionPacket.Action.REROLL_B) {
                playAnchoredSound(level, dice.getMatchId(), ModSounds.DICE_CUP_SHAKE.get());
            }
            if (res.gameEnded()) {
                onMatchEnded(player.server, TabletopGameId.TAVERN_DICE, dice.getMatchId(),
                        dice.getSeats().stream().map(TavernDiceMatchState.Seat::getDisplayName).toList(),
                        dice.getEndReason().name(), dice.getCurrentRound(), now);
            }
            broadcastDiceUpdate(level, dice);
            data.setDirty();
        } else {
            player.displayClientMessage(Component.translatable(res.messageKey()), true);
            sendDiceToPlayer(player, dice);
        }
    }

    public void handleTtcPacket(ServerPlayer player, C2STtcGameActionPacket pkt) {
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        if (!activityManager.getRateLimiter().tryConsume(player.getUUID(), now)) return;
        ActivitiesSavedData data = ActivitiesSavedData.get(player.server);

        if ("connect_four".equals(pkt.gameType())) {
            ConnectFourMatchState m = data.connectFourMatches().get(pkt.matchId());
            if (m == null) return;
            if (pkt.action() == C2STtcGameActionPacket.Action.REMATCH && m.getStatus().isTerminal()) {
                UUID nextId = UUID.randomUUID();
                ConnectFourMatchState rematch = m.createRematch(nextId, true);
                data.connectFourMatches().put(nextId, rematch);
                var anchor = data.matchAnchors().get(m.getMatchId());
                if (anchor != null) data.matchAnchors().put(nextId, anchor);
                syncPhysicalBoard(level, nextId, C4_RL, rematch.toTtcGameString(), -1, -1, false);
                broadcastTtcUpdate(level, "connect_four", nextId);
                return;
            }
            GameActionResult res = pkt.action() == C2STtcGameActionPacket.Action.RESIGN
                    ? m.resign(player.getUUID())
                    : m.dropPiece(player.getUUID(), pkt.cellOrColumn(), pkt.expectedRevision());
            if (res.accepted()) {
                matchLastTurnTick.put(m.getMatchId(), now);
                matchCooldownUntilTick.put(m.getMatchId(), now + 24L);
                syncPhysicalBoard(level, m.getMatchId(), C4_RL, m.toTtcGameString(), pkt.cellOrColumn(), -1, false);
                if (res.gameEnded()) {
                    onMatchEnded(player.server, TabletopGameId.CONNECT_FOUR, m.getMatchId(),
                            List.of(m.getPlayerOneName(), m.getPlayerTwoName()),
                            m.getEndReason().name(), m.getTotalPieces(), now);
                }
                broadcastTtcUpdate(level, "connect_four", m.getMatchId());
                data.setDirty();
            }
        } else if ("tic_tac_toe".equals(pkt.gameType())) {
            TicTacToeMatchState m = data.ticTacToeMatches().get(pkt.matchId());
            if (m == null) return;
            if (pkt.action() == C2STtcGameActionPacket.Action.REMATCH && m.getStatus().isTerminal()) {
                UUID nextId = UUID.randomUUID();
                TicTacToeMatchState rematch = m.createRematch(nextId, true);
                data.ticTacToeMatches().put(nextId, rematch);
                var anchor = data.matchAnchors().get(m.getMatchId());
                if (anchor != null) data.matchAnchors().put(nextId, anchor);
                syncPhysicalBoard(level, nextId, TTT_RL, rematch.toTtcGameString(), -1, -1, false);
                broadcastTtcUpdate(level, "tic_tac_toe", nextId);
                return;
            }
            GameActionResult res = pkt.action() == C2STtcGameActionPacket.Action.RESIGN
                    ? m.resign(player.getUUID())
                    : m.playCell(player.getUUID(), pkt.cellOrColumn(), pkt.expectedRevision());
            if (res.accepted()) {
                matchLastTurnTick.put(m.getMatchId(), now);
                matchCooldownUntilTick.put(m.getMatchId(), now + 24L);
                syncPhysicalBoard(level, m.getMatchId(), TTT_RL, m.toTtcGameString(), pkt.cellOrColumn(), -1, false);
                if (res.gameEnded()) {
                    onMatchEnded(player.server, TabletopGameId.TIC_TAC_TOE, m.getMatchId(),
                            List.of(m.getPlayerOneName(), m.getPlayerTwoName()),
                            m.getEndReason().name(), 9, now);
                }
                broadcastTtcUpdate(level, "tic_tac_toe", m.getMatchId());
                data.setDirty();
            }
        }
    }

    @Override
    public void onBoardBrokenOrRemoved(ServerLevel level, BlockPos pos, UUID matchId) {
        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        String dim = level.dimension().location().toString();
        Set<UUID> affected = new HashSet<>();
        if (matchId != null) affected.add(matchId);
        for (var e : data.matchAnchors().entrySet()) {
            var a = e.getValue();
            if (a.dimensionId().equals(dim) && a.x() == pos.getX() && a.y() == pos.getY() && a.z() == pos.getZ()) {
                affected.add(e.getKey());
            }
        }
        for (UUID id : affected) {
            abandonMatchForActivity(level, id, "board_removed");
        }
    }

    @Override
    public void abandonMatchForActivity(ServerLevel level, UUID matchId, String reason) {
        if (matchId == null) return;
        chessWorker.cancelMatchSearch(matchId);
        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        ChessMatchState c = data.chessMatches().get(matchId);
        if (c != null && !c.getStatus().isTerminal()) {
            c.abandon(GameEndReason.CANCELED);
            broadcastChessUpdate(level, c);
        }
        TavernDiceMatchState d = data.diceMatches().get(matchId);
        if (d != null && !d.getStatus().isTerminal()) {
            d.abandon(GameEndReason.CANCELED);
            broadcastDiceUpdate(level, d);
        }
        ConnectFourMatchState c4 = data.connectFourMatches().get(matchId);
        if (c4 != null && !c4.getStatus().isTerminal()) {
            c4.abandon(GameEndReason.CANCELED);
        }
        TicTacToeMatchState ttt = data.ticTacToeMatches().get(matchId);
        if (ttt != null && !ttt.getStatus().isTerminal()) {
            ttt.abandon(GameEndReason.CANCELED);
        }
        data.setDirty();
    }

    private void reconcilePhysicalChessBoard(MinecraftServer server, ActivitiesSavedData data, ChessMatchState match) {
        var anchor = data.matchAnchors().get(match.getMatchId());
        if (anchor == null) return;
        ServerLevel level = server.overworld();
        BlockPos pos = new BlockPos(anchor.x(), anchor.y(), anchor.z());
        if (!level.isLoaded(pos)) return;

        for (TabletopBoardBridge bridge : locations.boardBridges()) {
            if (bridge instanceof TableTopCraftBoardBridge ttc && ttc.isBoardAnimationOrPromoBusy(level, pos)) {
                return;
            }
            Optional<String> physicalOpt = bridge.readBoardState(level, pos, CHESS_RL);
            if (physicalOpt.isEmpty()) continue;
            String physicalFen = physicalOpt.get();
            String authPlacements = fenBoardTurnKey(match.getPosition().toFen());
            String physPlacements = fenBoardTurnKey(physicalFen);
            if (authPlacements.equals(physPlacements)) return;

            // Check if a legal move from current position by a human participant produced this board
            if (!match.isNpcTurn()) {
                for (ChessMove legal : ChessMoveGenerator.generateLegalMoves(match.getPosition())) {
                    ChessPosition next = match.getPosition().apply(legal);
                    if (fenBoardTurnKey(next.toFen()).equals(physPlacements)) {
                        GameActionResult res = match.submitMove(
                                match.activePlayerId(), legal.from(), legal.to(), legal.promotion(), match.getRevision());
                        if (res.accepted()) {
                            long now = level.getGameTime();
                            matchLastTurnTick.put(match.getMatchId(), now);
                            matchCooldownUntilTick.put(match.getMatchId(), now + 26L);
                            playChessMoveFeedback(level, match, legal, res);
                            if (res.gameEnded()) {
                                onMatchEnded(server, TabletopGameId.CHESS, match.getMatchId(),
                                        List.of(match.getWhiteName(), match.getBlackName()),
                                        match.getEndReason().name(), match.getSanHistory().size(), now);
                            }
                            broadcastChessUpdate(level, match);
                            data.setDirty();
                            return;
                        }
                    }
                }
            }
            // Illegal/unauthorized 3D edit -> anti-tamper revert back to authoritative FEN!
            bridge.writeBoardState(level, pos, CHESS_RL, match.getPosition().toFen(), -1, -1, false);
            return;
        }
    }

    private void reconcilePhysicalC4Board(MinecraftServer server, ActivitiesSavedData data, ConnectFourMatchState match) {
        var anchor = data.matchAnchors().get(match.getMatchId());
        if (anchor == null) return;
        ServerLevel level = server.overworld();
        BlockPos pos = new BlockPos(anchor.x(), anchor.y(), anchor.z());
        if (!level.isLoaded(pos)) return;
        for (TabletopBoardBridge bridge : locations.boardBridges()) {
            Optional<String> physOpt = bridge.readBoardState(level, pos, C4_RL);
            if (physOpt.isEmpty()) continue;
            if (physOpt.get().equals(match.toTtcGameString())) return;
            if (!match.isNpcTurn()) {
                for (int c = 0; c < ConnectFourMatchState.COLS; c++) {
                    if (!match.canDropInColumn(c)) continue;
                    ConnectFourMatchState probe = new ConnectFourMatchState(match.getMatchId(),
                            match.getPlayerOneId(), match.getPlayerOneName(), match.isPlayerOneNpc(),
                            match.getPlayerTwoId(), match.getPlayerTwoName(), match.isPlayerTwoNpc());
                    probe.loadFromTtcColumns(match.toTtcGameString().split("/"));
                    probe.dropPiece(probe.activePlayerId(), c, probe.getRevision());
                    if (probe.toTtcGameString().equals(physOpt.get())) {
                        GameActionResult res = match.dropPiece(match.activePlayerId(), c, match.getRevision());
                        if (res.accepted()) {
                            matchLastTurnTick.put(match.getMatchId(), level.getGameTime());
                            matchCooldownUntilTick.put(match.getMatchId(), level.getGameTime() + 24L);
                            broadcastTtcUpdate(level, "connect_four", match.getMatchId());
                            return;
                        }
                    }
                }
            }
            bridge.writeBoardState(level, pos, C4_RL, match.toTtcGameString(), -1, -1, false);
            return;
        }
    }

    private void reconcilePhysicalTttBoard(MinecraftServer server, ActivitiesSavedData data, TicTacToeMatchState match) {
        var anchor = data.matchAnchors().get(match.getMatchId());
        if (anchor == null) return;
        ServerLevel level = server.overworld();
        BlockPos pos = new BlockPos(anchor.x(), anchor.y(), anchor.z());
        if (!level.isLoaded(pos)) return;
        for (TabletopBoardBridge bridge : locations.boardBridges()) {
            Optional<String> physOpt = bridge.readBoardState(level, pos, TTT_RL);
            if (physOpt.isEmpty()) continue;
            if (physOpt.get().equals(match.toTtcGameString())) return;
            if (!match.isNpcTurn()) {
                for (int cell = 0; cell < 9; cell++) {
                    if (match.cell(cell) != '-') continue;
                    TicTacToeMatchState probe = new TicTacToeMatchState(match.getMatchId(),
                            match.getPlayerOneId(), match.getPlayerOneName(), match.isPlayerOneNpc(),
                            match.getPlayerTwoId(), match.getPlayerTwoName(), match.isPlayerTwoNpc());
                    probe.loadFromTtcGameString(match.toTtcGameString());
                    probe.playCell(probe.activePlayerId(), cell, probe.getRevision());
                    if (probe.toTtcGameString().equals(physOpt.get())) {
                        GameActionResult res = match.playCell(match.activePlayerId(), cell, match.getRevision());
                        if (res.accepted()) {
                            matchLastTurnTick.put(match.getMatchId(), level.getGameTime());
                            matchCooldownUntilTick.put(match.getMatchId(), level.getGameTime() + 24L);
                            broadcastTtcUpdate(level, "tic_tac_toe", match.getMatchId());
                            return;
                        }
                    }
                }
            }
            bridge.writeBoardState(level, pos, TTT_RL, match.toTtcGameString(), -1, -1, false);
            return;
        }
    }

    private void syncPhysicalBoard(ServerLevel level, UUID matchId, ResourceLocation gameId,
                                   String state, int fromIdx, int toIdx, boolean capture) {
        var anchor = ActivitiesSavedData.get(level.getServer()).matchAnchors().get(matchId);
        if (anchor == null) return;
        BlockPos pos = new BlockPos(anchor.x(), anchor.y(), anchor.z());
        if (!level.isLoaded(pos)) return;
        for (TabletopBoardBridge bridge : locations.boardBridges()) {
            if (bridge.detectBoardGame(level, pos).isPresent()) {
                bridge.writeBoardState(level, pos, gameId, state, fromIdx, toIdx, capture);
                break;
            }
        }
        if (CHESS_RL.equals(gameId) && level.getBlockEntity(pos) instanceof ChessboardBlockEntity cbe) {
            cbe.setActiveMatch(matchId, state, fromIdx, toIdx);
        }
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

    private void onMatchEnded(MinecraftServer server, String gameId, UUID matchId,
                              List<String> names, String outcomeText, int count, long now) {
        ActivitiesSavedData data = ActivitiesSavedData.get(server);
        data.matchHistory().record(new MatchHistoryBuffer.Summary(matchId, gameId, names, outcomeText, count, now));
        UUID winnerId = resolveWinner(data, matchId);
        stakesContract.onMatchSettled(gameId, matchId, winnerId, outcomeText.contains("DRAW"));
        UUID actId = matchToActivity.remove(matchId);
        if (gameEventHook != null) {
            gameEventHook.onGameCompleted(server, actId != null ? actId : matchId,
                    ResourceLocation.parse(gameId), matchId, outcomeText, winnerId);
        }
        if (actId != null) {
            activityManager.completeActivity(server, actId);
        }
        data.setDirty();
    }

    private static UUID resolveWinner(ActivitiesSavedData data, UUID matchId) {
        var c = data.chessMatches().get(matchId);
        if (c != null) return c.getWinnerId();
        var d = data.diceMatches().get(matchId);
        if (d != null) return d.getWinnerId();
        var c4 = data.connectFourMatches().get(matchId);
        if (c4 != null) return c4.getWinnerId();
        var ttt = data.ticTacToeMatches().get(matchId);
        return ttt != null ? ttt.getWinnerId() : null;
    }

    private void playChessMoveFeedback(ServerLevel level, ChessMatchState match, ChessMove move, GameActionResult res) {
        if (match.getPosition().isInCheck(match.getPosition().sideToMove())) {
            playAnchoredSound(level, match.getMatchId(), ModSounds.CHESS_CHECK.get());
        } else if (move != null && move.capture()) {
            playAnchoredSound(level, match.getMatchId(), ModSounds.CHESS_CAPTURE.get());
        } else {
            playAnchoredSound(level, match.getMatchId(), ModSounds.CHESS_MOVE.get());
        }
        // Restrained NPC reactions
        if (res.gameEnded()) {
            String key = res.winnerId() == null ? "dialogue.mcaactivities.chess.end_draw"
                    : (res.winnerId().equals(match.getWhitePlayerId()) ? (match.isWhiteNpc() ? "dialogue.mcaactivities.chess.end_win" : "dialogue.mcaactivities.chess.end_loss")
                    : (match.isBlackNpc() ? "dialogue.mcaactivities.chess.end_win" : "dialogue.mcaactivities.chess.end_loss"));
            sayFromNpcOpponent(level, match, key);
        } else if (match.getPosition().isInCheck(match.getPosition().sideToMove())) {
            sayFromNpcOpponent(level, match, "dialogue.mcaactivities.chess.check");
        } else if (move != null && move.capture() && rng.nextDouble() < 0.35) {
            sayFromNpcOpponent(level, match, "dialogue.mcaactivities.chess.capture");
        }
    }

    private void sayFromNpcOpponent(ServerLevel level, ChessMatchState match, String key) {
        UUID npcId = match.isBlackNpc() ? match.getBlackPlayerId() : (match.isWhiteNpc() ? match.getWhitePlayerId() : null);
        UUID plId = !match.isWhiteNpc() ? match.getWhitePlayerId() : (!match.isBlackNpc() ? match.getBlackPlayerId() : null);
        if (npcId == null || plId == null) return;
        Entity npc = level.getEntity(npcId);
        Entity pl = level.getEntity(plId);
        if (npc != null && pl instanceof ServerPlayer sp) {
            McaCompat.sayToPlayer(npc, sp, Component.translatable(key));
        }
    }

    private void playAnchoredSound(ServerLevel level, UUID matchId, net.minecraft.sounds.SoundEvent sound) {
        var anchor = ActivitiesSavedData.get(level.getServer()).matchAnchors().get(matchId);
        if (anchor != null) {
            BlockPos p = new BlockPos(anchor.x(), anchor.y(), anchor.z());
            level.playSound(null, p, sound, SoundSource.BLOCKS, 0.7f, 1.0f);
        }
    }

    private void broadcastChessUpdate(ServerLevel level, ChessMatchState match) {
        for (ServerPlayer sp : level.getServer().getPlayerList().getPlayers()) {
            if (match.isParticipant(sp.getUUID()) || match.getSpectators().contains(sp.getUUID())) {
                sendChessToPlayer(sp, match);
            }
        }
    }

    public void sendChessToPlayer(ServerPlayer sp, ChessMatchState match) {
        String side = sp.getUUID().equals(match.getWhitePlayerId()) ? "WHITE"
                : (sp.getUUID().equals(match.getBlackPlayerId()) ? "BLACK" : "SPECTATOR");
        String winnerName = match.getWinnerId() == null ? ""
                : (match.getWinnerId().equals(match.getWhitePlayerId()) ? match.getWhiteName() : match.getBlackName());
        boolean canClaim = match.isParticipant(sp.getUUID())
                && (match.canClaimThreefoldRepetition() || match.canClaimFiftyMoveRule());
        boolean oppOffered = match.getDrawOfferedBy() != null && !match.getDrawOfferedBy().equals(sp.getUUID());
        ActivitiesNetwork.sendToPlayer(sp, new S2COpenChessScreenPacket(
                match.getMatchId(), match.getPosition().toFen(), match.getWhiteName(), match.getBlackName(),
                side, match.getStatus().name(), match.getEndReason().name(), winnerName,
                canClaim, oppOffered, match.getLastFrom(), match.getLastTo(), match.getRevision(),
                match.getSanHistory()));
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

    private void broadcastTtcUpdate(ServerLevel level, String type, UUID matchId) {
        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        if ("connect_four".equals(type)) {
            ConnectFourMatchState m = data.connectFourMatches().get(matchId);
            if (m == null) return;
            String winner = m.getWinnerId() == null ? "" : (m.getWinnerId().equals(m.getPlayerOneId()) ? m.getPlayerOneName() : m.getPlayerTwoName());
            for (ServerPlayer sp : level.getServer().getPlayerList().getPlayers()) {
                if (m.isParticipant(sp.getUUID()) || m.getSpectators().contains(sp.getUUID())) {
                    sendTtcToPlayer(sp, type, matchId, m.toTtcGameString(), m.getPlayerOneName(), m.getPlayerTwoName(),
                            m.getTurn(), !m.isParticipant(sp.getUUID()), m.activePlayerId().equals(sp.getUUID()),
                            m.getStatus().name(), m.getEndReason().name(), winner, m.getRevision());
                }
            }
        } else {
            TicTacToeMatchState m = data.ticTacToeMatches().get(matchId);
            if (m == null) return;
            String winner = m.getWinnerId() == null ? "" : (m.getWinnerId().equals(m.getPlayerOneId()) ? m.getPlayerOneName() : m.getPlayerTwoName());
            for (ServerPlayer sp : level.getServer().getPlayerList().getPlayers()) {
                if (m.isParticipant(sp.getUUID()) || m.getSpectators().contains(sp.getUUID())) {
                    sendTtcToPlayer(sp, type, matchId, m.toTtcGameString(), m.getPlayerOneName(), m.getPlayerTwoName(),
                            m.getTurn(), !m.isParticipant(sp.getUUID()), m.activePlayerId().equals(sp.getUUID()),
                            m.getStatus().name(), m.getEndReason().name(), winner, m.getRevision());
                }
            }
        }
    }

    private void sendTtcToPlayer(ServerPlayer sp, String type, UUID matchId, String state, String p1, String p2,
                                 int turn, boolean spec, boolean yourTurn, String status, String reason, String winner, long rev) {
        ActivitiesNetwork.sendToPlayer(sp, new S2COpenTtcGameScreenPacket(
                type, matchId, state, p1, p2, turn, spec, yourTurn, status, reason, winner, rev));
    }

    private static Optional<UUID> findActiveMatchAtPos(ActivitiesSavedData data, String dim, BlockPos pos) {
        for (var e : data.matchAnchors().entrySet()) {
            var a = e.getValue();
            if (a.dimensionId().equals(dim) && a.x() == pos.getX() && a.y() == pos.getY() && a.z() == pos.getZ()) {
                UUID id = e.getKey();
                if (data.chessMatches().containsKey(id) && !data.chessMatches().get(id).getStatus().isTerminal()) return Optional.of(id);
                if (data.diceMatches().containsKey(id) && !data.diceMatches().get(id).getStatus().isTerminal()) return Optional.of(id);
            }
        }
        return Optional.empty();
    }

    private static String fenBoardTurnKey(String fen) {
        String[] parts = fen.split("\\s+");
        return parts.length >= 2 ? parts[0] + " " + parts[1] : fen;
    }
}
