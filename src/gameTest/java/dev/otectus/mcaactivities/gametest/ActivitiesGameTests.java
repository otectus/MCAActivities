package dev.otectus.mcaactivities.gametest;

import dev.otectus.mcaactivities.ActivitiesRuntime;
import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.api.McaActivitiesApi;
import dev.otectus.mcaactivities.block.entity.ChessboardBlockEntity;
import dev.otectus.mcaactivities.compat.IntegrationStatusRegistry;
import dev.otectus.mcaactivities.core.game.GameActionResult;
import dev.otectus.mcaactivities.core.game.GameStatus;
import dev.otectus.mcaactivities.core.game.TabletopGameId;
import dev.otectus.mcaactivities.core.game.chess.ChessMatchState;
import dev.otectus.mcaactivities.core.game.chess.Square;
import dev.otectus.mcaactivities.core.game.dice.TavernDiceMatchState;
import dev.otectus.mcaactivities.core.game.ttc.ConnectFourMatchState;
import dev.otectus.mcaactivities.core.game.ttc.TicTacToeMatchState;
import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;
import dev.otectus.mcaactivities.core.lifecycle.ActivityInstanceState;
import dev.otectus.mcaactivities.core.lifecycle.ActivityLifecycleState;
import dev.otectus.mcaactivities.core.lifecycle.LocationAnchorSnapshot;
import dev.otectus.mcaactivities.game.BoardReservationService;
import dev.otectus.mcaactivities.invitation.InvitationManager;
import dev.otectus.mcaactivities.persistence.ActivitiesSavedData;
import dev.otectus.mcaactivities.registry.ModBlocks;
import dev.otectus.mcaactivities.registry.ModEntities;
import dev.otectus.mcaactivities.registry.ModItems;
import dev.otectus.mcaactivities.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

@GameTestHolder(McaActivitiesMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ActivitiesGameTests {
    private static ResourceLocation id(String path) {
        return new ResourceLocation(McaActivitiesMod.MOD_ID, path);
    }

    private static void check(boolean condition, String msg) {
        if (!condition) {
            throw new GameTestAssertException(msg);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void blocksItemsRecipesAndDatapacksLoaded(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ActivitiesRuntime runtime = McaActivitiesMod.runtime();
        check(runtime != null, "ActivitiesRuntime was not initialized");

        check(BuiltInRegistries.BLOCK.getKey(ModBlocks.CHESSBOARD.get()).equals(id("chessboard")), "chessboard block missing");
        check(BuiltInRegistries.BLOCK.getKey(ModBlocks.GAME_TABLE.get()).equals(id("game_table")), "game_table block missing");
        check(BuiltInRegistries.BLOCK.getKey(ModBlocks.PICNIC_BLANKET.get()).equals(id("picnic_blanket")), "picnic_blanket block missing");
        check(BuiltInRegistries.BLOCK.getKey(ModBlocks.ACTIVITY_MARKER.get()).equals(id("activity_marker")), "activity_marker block missing");

        check(BuiltInRegistries.ITEM.getKey(ModItems.DICE_SET.get()).equals(id("dice_set")), "dice_set item missing");
        check(BuiltInRegistries.ITEM.getKey(ModItems.DICE_CUP.get()).equals(id("dice_cup")), "dice_cup item missing");
        check(BuiltInRegistries.ITEM.getKey(ModItems.ACTIVITY_JOURNAL.get()).equals(id("activity_journal")), "activity_journal item missing");
        check(BuiltInRegistries.ENTITY_TYPE.getKey(ModEntities.SEAT.get()).equals(id("seat")), "seat entity missing");
        check(BuiltInRegistries.SOUND_EVENT.getKey(ModSounds.CHESS_MOVE.get()).equals(id("chess_move")), "chess_move sound missing");

        for (String recipe : List.of("chessboard", "game_table", "picnic_blanket", "dice_set", "dice_cup", "activity_journal")) {
            check(level.getRecipeManager().byKey(id(recipe)).isPresent(), "Missing recipe: mcaactivities:" + recipe);
        }

        check(runtime.registry().all().size() >= 15, "Expected >= 15 built-in activities, got " + runtime.registry().all().size());
        check(runtime.registry().get("mcaactivities:chess").isPresent(), "Missing mcaactivities:chess");
        check(runtime.registry().get("mcaactivities:tavern_dice").isPresent(), "Missing mcaactivities:tavern_dice");
        check(runtime.registry().get("mcaactivities:campfire_gathering").isPresent(), "Missing mcaactivities:campfire_gathering");
        check(!runtime.reloadListener().stories().isEmpty(), "Built-in storytelling data failed to load");
        ItemStack rod = new ItemStack(Items.FISHING_ROD);
        check(rod.is(InvitationManager.fishingEquipmentTag()), "mcaactivities:fishing_equipment tag failed to load minecraft:fishing_rod");
        check(InvitationManager.isFishingEquipment(rod), "InvitationManager failed to recognize fishing rod");
        check(!InvitationManager.isFishingEquipment(new ItemStack(Items.STICK)), "Non-rod item falsely treated as fishing equipment");
        h.succeed();
    }

    /** MCA's Go Home gives a villager one walk target; getting up from a seat must not cost it that. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void standingUpKeepsTheWalkTarget(GameTestHelper h) {
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                h.setBlock(x, 1, z, Blocks.STONE);
            }
        }
        var seating = McaActivitiesMod.runtime().seating();
        Villager villager = h.spawn(EntityType.VILLAGER, new BlockPos(0, 2, 0));
        h.runAfterDelay(10, () -> {
            check(seating.sitAt(h.getLevel(), villager, h.absolutePos(new BlockPos(0, 2, 0)), 0f), "The villager did not sit down");
        });
        h.runAfterDelay(30, () -> {
            check(villager.isPassenger(), "The villager left its seat by itself");
            seating.standUp(villager);
            villager.getBrain().setMemory(MemoryModuleType.WALK_TARGET,
                    new WalkTarget(h.absolutePos(new BlockPos(2, 2, 2)), 0.5f, 0));
        });
        h.runAfterDelay(32, () -> {
            check(villager.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET), "Standing up lost the walk target");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void chessboardBlockEntityAndMatchLifecycle(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        ActivitiesRuntime runtime = McaActivitiesMod.runtime();

        BlockPos floorRel = new BlockPos(1, 1, 1);
        BlockPos boardRel = new BlockPos(1, 2, 1);
        h.setBlock(floorRel, Blocks.OAK_PLANKS);
        h.setBlock(boardRel, ModBlocks.CHESSBOARD.get());

        BlockPos boardAbs = h.absolutePos(boardRel);
        BlockEntity be = level.getBlockEntity(boardAbs);
        check(be instanceof ChessboardBlockEntity, "ChessboardBlockEntity missing after placement");
        ChessboardBlockEntity cbe = (ChessboardBlockEntity) be;

        Villager npcOne = EntityType.VILLAGER.create(level);
        Villager npcTwo = EntityType.VILLAGER.create(level);
        check(npcOne != null && npcTwo != null, "Failed to create test villagers");
        BlockPos standA = h.absolutePos(new BlockPos(2, 2, 1));
        BlockPos standB = h.absolutePos(new BlockPos(0, 2, 1));
        npcOne.moveTo(standA.getX() + 0.5, standA.getY(), standA.getZ() + 0.5, 0f, 0f);
        npcTwo.moveTo(standB.getX() + 0.5, standB.getY(), standB.getZ() + 0.5, 0f, 0f);
        level.addFreshEntity(npcOne);
        level.addFreshEntity(npcTwo);

        ActivityDefinitionSpec chessSpec = runtime.registry().get("mcaactivities:chess").orElseThrow();
        LocationAnchorSnapshot anchor = new LocationAnchorSnapshot(
                level.dimension().location().toString(), boardAbs.getX(), boardAbs.getY(), boardAbs.getZ(),
                "chessboard", "mcaactivities:chessboard",
                List.of(new LocationAnchorSnapshot.BlockCoord(boardAbs.getX(), boardAbs.getY(), boardAbs.getZ(), 0f)),
                "Chessboard", "");

        ActivityInstanceState inst = runtime.activityManager()
                .startDirectActivity(level, chessSpec, List.of(npcOne, npcTwo), anchor, true)
                .orElseThrow(() -> new GameTestAssertException("Failed to start direct chess activity"));

        Optional<UUID> matchIdOpt = runtime.tabletopGames().startMatchForActivity(level, chessSpec, inst, boardAbs);
        check(matchIdOpt.isPresent(), "TabletopGameManager failed to bind chess match");
        UUID matchId = matchIdOpt.get();
        check(matchId.equals(cbe.getActiveMatchId()), "ChessboardBlockEntity did not bind active matchId");

        ChessMatchState match = ActivitiesSavedData.get(server).chessMatches().get(matchId);
        check(match != null && match.getStatus() == GameStatus.ACTIVE, "Chess match state missing or inactive");

        GameActionResult illegal = match.submitMove(
                match.activePlayerId(), Square.fromAlgebraic("e2"), Square.fromAlgebraic("e5"), null, match.getRevision());
        check(!illegal.accepted(), "Illegal 3-rank pawn move should have been rejected");

        GameActionResult legal = match.submitMove(
                match.activePlayerId(), Square.fromAlgebraic("e2"), Square.fromAlgebraic("e4"), null, match.getRevision());
        check(legal.accepted(), "Legal e2->e4 opening move rejected: " + legal.messageKey());

        h.setBlock(boardRel, Blocks.AIR);
        runtime.tabletopGames().onBoardBrokenOrRemoved(level, boardAbs, matchId);
        check(match.getStatus().isTerminal(), "Removing chessboard must abandon active chess match cleanly");

        runtime.activityManager().cancelActivity(server, inst.getInstanceId(), "test_cleanup");
        npcOne.discard();
        npcTwo.discard();
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void tavernDiceMatchAndMultiplayerAuthority(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        UUID seatA = UUID.randomUUID();
        UUID seatB = UUID.randomUUID();
        UUID matchId = UUID.randomUUID();

        TavernDiceMatchState match = new TavernDiceMatchState(
                matchId,
                List.of(
                        new TavernDiceMatchState.Seat(seatA, "Alice", false, 0.4),
                        new TavernDiceMatchState.Seat(seatB, "Bob", true, 0.5)
                ),
                new Random(42L));
        data.diceMatches().put(matchId, match);

        check(!match.rollInitial(seatB, match.getRevision()).accepted(), "Out-of-turn initial roll must be rejected");

        for (int round = 1; round <= TavernDiceMatchState.STANDARD_ROUNDS; round++) {
            for (UUID expected : List.of(seatA, seatB)) {
                if (match.getStatus().isTerminal()) break;
                check(match.getCurrentSeat().getParticipantId().equals(expected), "Unexpected active seat order in round " + round);
                GameActionResult rolled = match.rollInitial(expected, match.getRevision());
                check(rolled.accepted(), "Initial roll failed: " + rolled.messageKey());
                GameActionResult locked = match.rerollDie(expected, 0, match.getRevision());
                check(locked.accepted(), "Single die reroll failed: " + locked.messageKey());
            }
        }
        check(match.getCurrentRound() > TavernDiceMatchState.STANDARD_ROUNDS || match.getStatus().isTerminal(),
                "Tavern Dice match failed to advance across 3 rounds");
        if (!match.getStatus().isTerminal()) {
            // Equal-score tie-breaker resolution check: resolve up to completion.
            for (int step = 0; step < 20 && !match.getStatus().isTerminal(); step++) {
                UUID cur = match.getCurrentSeat().getParticipantId();
                match.rollInitial(cur, match.getRevision());
                match.keepRoll(cur, match.getRevision());
            }
        }
        check(match.getStatus() == GameStatus.COMPLETED, "Tavern Dice failed to complete: " + match.getStatus());
        data.diceMatches().remove(matchId);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void activityLifecycleLocationDiscoveryAndEmergencyInterrupt(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        ActivitiesRuntime runtime = McaActivitiesMod.runtime();

        BlockPos campRel = new BlockPos(3, 2, 3);
        BlockPos picnicRel = new BlockPos(5, 2, 3);
        h.setBlock(new BlockPos(3, 1, 3), Blocks.GRASS_BLOCK);
        h.setBlock(new BlockPos(5, 1, 3), Blocks.GRASS_BLOCK);
        h.setBlock(campRel, Blocks.CAMPFIRE);
        h.setBlock(picnicRel, ModBlocks.PICNIC_BLANKET.get());

        BlockPos campAbs = h.absolutePos(campRel);
        runtime.locations().invalidateCache();
        List<LocationAnchorSnapshot> found = runtime.locations()
                .discoverLocations(level, campAbs, List.of("campfire", "picnic"), 16);
        check(found.stream().anyMatch(l -> "campfire".equals(l.locationType())), "Failed to discover placed campfire");
        check(found.stream().anyMatch(l -> "picnic".equals(l.locationType())), "Failed to discover placed picnic blanket");

        Villager v1 = EntityType.VILLAGER.create(level);
        Villager v2 = EntityType.VILLAGER.create(level);
        check(v1 != null && v2 != null, "Failed to create test villagers");
        v1.moveTo(campAbs.getX() + 1.5, campAbs.getY(), campAbs.getZ() + 0.5, 0f, 0f);
        v2.moveTo(campAbs.getX() - 0.5, campAbs.getY(), campAbs.getZ() + 0.5, 0f, 0f);
        level.addFreshEntity(v1);
        level.addFreshEntity(v2);

        ActivityDefinitionSpec campSpec = runtime.registry().get("mcaactivities:campfire_gathering").orElseThrow();
        LocationAnchorSnapshot anchor = found.stream().filter(l -> "campfire".equals(l.locationType())).findFirst().orElseThrow();
        ActivityInstanceState inst = runtime.activityManager()
                .startDirectActivity(level, campSpec, List.of(v1, v2), anchor, true)
                .orElseThrow(() -> new GameTestAssertException("Failed to start campfire gathering"));

        check(inst.getLifecycleState() == ActivityLifecycleState.ACTIVE
                        || inst.getLifecycleState() == ActivityLifecycleState.TRAVELING
                        || inst.getLifecycleState() == ActivityLifecycleState.PREPARING,
                "Unexpected initial lifecycle state: " + inst.getLifecycleState());
        check(runtime.activityManager().isEntityInActivity(v1.getUUID()), "Villager 1 should be tracked in activity");

        runtime.activityManager().interruptActivity(server, inst.getInstanceId(), "hostile_threat");
        runtime.tick(server);

        check(!runtime.activityManager().isEntityInActivity(v1.getUUID()), "Villager 1 not released after interrupt");
        check(!runtime.activityManager().isEntityInActivity(v2.getUUID()), "Villager 2 not released after interrupt");
        check(!runtime.npcController().isManagingNpc(v1.getUUID()), "Villager 1 still held by NPC controller");
        check(ActivitiesSavedData.get(server).activities().get(inst.getInstanceId()) == null,
                "Closed activity instance lingered in SavedData");

        v1.discard();
        v2.discard();
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void standaloneQuarantineAndApiAvailability(GameTestHelper h) {
        ActivitiesRuntime runtime = McaActivitiesMod.runtime();
        check(McaActivitiesApi.isAvailable(), "Public McaActivitiesApi should be installed on server startup");
        check(McaActivitiesApi.API_VERSION == 1, "Unexpected API version " + McaActivitiesApi.API_VERSION);
        check(McaActivitiesApi.get().registeredActivities().size() >= 15, "API activity listing incomplete");

        Map<String, IntegrationStatusRegistry.Entry> statuses = runtime.integrationStatuses().all();
        for (String optId : List.of("mcaquests", "mcareputation", "mcacrime", "mcakingdoms", "townstead", "mcaconversations", "table_top_craft")) {
            IntegrationStatusRegistry.Entry entry = statuses.get(optId);
            check(entry != null, "Missing integration status entry for " + optId);
            check(entry.status() == IntegrationStatusRegistry.Status.NOT_INSTALLED
                            || entry.status() == IntegrationStatusRegistry.Status.UNAVAILABLE_API
                            || entry.status() == IntegrationStatusRegistry.Status.DISABLED_BY_CONFIG,
                    "Unexpected standalone status for " + optId + ": " + entry.status());
        }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void boardReservationOriginAndDimensionIsolation(GameTestHelper h) {
        BoardReservationService svc = McaActivitiesMod.runtime().tabletopGames().reservations();
        BoardReservationService.BoardKey overworldOrigin = BoardReservationService.BoardKey.of("minecraft:overworld", BlockPos.ZERO);
        BoardReservationService.BoardKey netherOrigin = BoardReservationService.BoardKey.of("minecraft:the_nether", BlockPos.ZERO);
        UUID ownerA = UUID.randomUUID();
        UUID oppA = UUID.randomUUID();
        UUID matchA = UUID.randomUUID();
        UUID ownerB = UUID.randomUUID();
        UUID oppB = UUID.randomUUID();
        UUID matchB = UUID.randomUUID();

        try {
            var resA = svc.reserve(overworldOrigin, TabletopGameId.CHESS, "native", "test:board",
                    BoardReservationService.Kind.ACTIVE_MATCH, ownerA, null, matchA,
                    java.util.Set.of(ownerA, oppA), h.getLevel().getGameTime(), 0L, null, 0L);
            check(resA.success(), "Failed to reserve BlockPos.ZERO in overworld");

            // Same dimension + BlockPos.ZERO must reject a second claimant
            var dup = svc.reserve(overworldOrigin, TabletopGameId.CHESS, "native", "test:board",
                    BoardReservationService.Kind.ACTIVE_MATCH, ownerB, null, UUID.randomUUID(),
                    java.util.Set.of(ownerB, oppB), h.getLevel().getGameTime(), 0L, null, 0L);
            check(!dup.success(), "Duplicate reservation on reserved BlockPos.ZERO should have been rejected");

            // Exact same BlockPos.ZERO in another dimension must succeed independently
            var resB = svc.reserve(netherOrigin, TabletopGameId.CONNECT_FOUR, "native", "test:board",
                    BoardReservationService.Kind.ACTIVE_MATCH, ownerB, null, matchB,
                    java.util.Set.of(ownerB, oppB), h.getLevel().getGameTime(), 0L, null, 0L);
            check(resB.success(), "Dimension twin at BlockPos.ZERO in Nether must reserve independently");
            check(svc.getByBoard(overworldOrigin).map(r -> r.matchId().equals(matchA)).orElse(false),
                    "Overworld reservation lost after Nether reservation");
            check(svc.getByBoard(netherOrigin).map(r -> r.matchId().equals(matchB)).orElse(false),
                    "Nether reservation lookup failed");
        } finally {
            svc.releaseByMatch(matchA);
            svc.releaseByMatch(matchB);
        }
        check(!svc.isBoardReserved(overworldOrigin), "Overworld BlockPos.ZERO reservation leaked after release");
        check(!svc.isBoardReserved(netherOrigin), "Nether BlockPos.ZERO reservation leaked after release");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void connectFourAndTicTacToeLifecycleCompletionAndCleanup(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        ActivitiesRuntime runtime = McaActivitiesMod.runtime();
        ActivitiesSavedData data = ActivitiesSavedData.get(server);

        BlockPos c4Rel = new BlockPos(2, 2, 2);
        BlockPos tttRel = new BlockPos(4, 2, 2);
        h.setBlock(new BlockPos(2, 1, 2), Blocks.OAK_PLANKS);
        h.setBlock(new BlockPos(4, 1, 2), Blocks.OAK_PLANKS);
        h.setBlock(c4Rel, ModBlocks.GAME_TABLE.get());
        h.setBlock(tttRel, ModBlocks.GAME_TABLE.get());
        BlockPos c4Abs = h.absolutePos(c4Rel);
        BlockPos tttAbs = h.absolutePos(tttRel);

        Villager npcOne = EntityType.VILLAGER.create(level);
        Villager npcTwo = EntityType.VILLAGER.create(level);
        check(npcOne != null && npcTwo != null, "Failed to create test villagers");
        npcOne.moveTo(c4Abs.getX() + 1.5, c4Abs.getY(), c4Abs.getZ() + 0.5, 0f, 0f);
        npcTwo.moveTo(c4Abs.getX() - 0.5, c4Abs.getY(), c4Abs.getZ() + 0.5, 0f, 0f);
        level.addFreshEntity(npcOne);
        level.addFreshEntity(npcTwo);

        // 1. Connect Four stacked-disc order [1, 0, 0] and clean board-break release
        ActivityDefinitionSpec c4Spec = runtime.registry().get("mcaactivities:connect_four").orElseThrow();
        LocationAnchorSnapshot c4Anchor = new LocationAnchorSnapshot(
                level.dimension().location().toString(), c4Abs.getX(), c4Abs.getY(), c4Abs.getZ(),
                "connect_four", "mcaactivities:game_table", List.of(), "Game Table", "");
        ActivityInstanceState c4Inst = runtime.activityManager()
                .startDirectActivity(level, c4Spec, List.of(npcOne, npcTwo), c4Anchor, true)
                .orElseThrow(() -> new GameTestAssertException("Failed to start Connect Four activity"));
        UUID c4MatchId = runtime.tabletopGames().startMatchForActivity(level, c4Spec, c4Inst, c4Abs)
                .orElseThrow(() -> new GameTestAssertException("Failed to start Connect Four match"));
        ConnectFourMatchState c4 = data.connectFourMatches().get(c4MatchId);
        check(c4 != null && c4.getStatus() == GameStatus.ACTIVE, "Connect Four match inactive");

        UUID p1 = c4.getPlayerOneId();
        UUID p2 = c4.getPlayerTwoId();
        UUID outsider = UUID.randomUUID();
        c4.addSpectator(outsider);
        check(!c4.dropPiece(outsider, 3, c4.getRevision()).accepted(), "Spectator must not drop pieces");
        check(c4.dropPiece(p1, 1, c4.getRevision()).accepted(), "Drop 1 failed");
        check(c4.dropPiece(p2, 0, c4.getRevision()).accepted(), "Drop 2 failed");
        check(c4.dropPiece(p1, 0, c4.getRevision()).accepted(), "Drop 3 failed");
        check("ig----/g-----/------/------/------/------/------".equals(c4.toTtcGameString()),
                "T3 stacked disc order mismatch: " + c4.toTtcGameString());

        h.setBlock(c4Rel, Blocks.AIR);
        runtime.tabletopGames().onBoardBrokenOrRemoved(level, c4Abs, c4MatchId);
        check(c4.getStatus().isTerminal(), "Breaking Connect Four board must terminate match");
        check(!runtime.tabletopGames().reservations().isBoardReserved(BoardReservationService.BoardKey.of(level, c4Abs)),
                "Board reservation must be released after Connect Four board break");
        runtime.activityManager().cancelActivity(server, c4Inst.getInstanceId(), "test_cleanup");

        // 2. Tic-Tac-Toe 5-move victory records exact moveCount == 5 (not 9)
        ActivityDefinitionSpec tttSpec = runtime.registry().get("mcaactivities:tic_tac_toe").orElseThrow();
        LocationAnchorSnapshot tttAnchor = new LocationAnchorSnapshot(
                level.dimension().location().toString(), tttAbs.getX(), tttAbs.getY(), tttAbs.getZ(),
                "tic_tac_toe", "mcaactivities:game_table", List.of(), "Game Table", "");
        ActivityInstanceState tttInst = runtime.activityManager()
                .startDirectActivity(level, tttSpec, List.of(npcOne, npcTwo), tttAnchor, true)
                .orElseThrow(() -> new GameTestAssertException("Failed to start Tic-Tac-Toe activity"));
        UUID tttMatchId = runtime.tabletopGames().startMatchForActivity(level, tttSpec, tttInst, tttAbs)
                .orElseThrow(() -> new GameTestAssertException("Failed to start Tic-Tac-Toe match"));
        TicTacToeMatchState ttt = data.ticTacToeMatches().get(tttMatchId);
        check(ttt != null && ttt.getStatus() == GameStatus.ACTIVE, "Tic-Tac-Toe match inactive");

        UUID xId = ttt.getPlayerOneId();
        UUID oId = ttt.getPlayerTwoId();
        check(ttt.playCell(xId, 0, ttt.getRevision()).accepted(), "TTT move 1 failed");
        check(ttt.playCell(oId, 3, ttt.getRevision()).accepted(), "TTT move 2 failed");
        check(ttt.playCell(xId, 1, ttt.getRevision()).accepted(), "TTT move 3 failed");
        check(ttt.playCell(oId, 4, ttt.getRevision()).accepted(), "TTT move 4 failed");
        check(ttt.playCell(xId, 2, ttt.getRevision()).accepted(), "TTT move 5 winning move failed");
        check(ttt.getStatus() == GameStatus.COMPLETED, "TTT should be COMPLETED on top row");
        check(xId.equals(ttt.getWinnerId()), "TTT winner mismatch");
        check(ttt.getMoveCount() == 5, "Expected exact moveCount=5, got " + ttt.getMoveCount());

        runtime.tabletopGames().recoverSingleMatch(server, tttMatchId);
        check(!runtime.tabletopGames().reservations().isBoardReserved(BoardReservationService.BoardKey.of(level, tttAbs)),
                "Operator targeted recovery must release Tic-Tac-Toe reservation");
        runtime.activityManager().cancelActivity(server, tttInst.getInstanceId(), "test_cleanup");
        npcOne.discard();
        npcTwo.discard();
        h.succeed();
    }
}
