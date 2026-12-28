package dev.otectus.mcaactivities;

import dev.otectus.mcaactivities.activity.ActivityManager;
import dev.otectus.mcaactivities.activity.ActivityRegistryImpl;
import dev.otectus.mcaactivities.activity.ActivityServices;
import dev.otectus.mcaactivities.activity.BuiltInActivities;
import dev.otectus.mcaactivities.ai.ActivityNpcController;
import dev.otectus.mcaactivities.ai.overhaul.VillagerOverhaulManager;
import dev.otectus.mcaactivities.api.McaActivitiesApi;
import dev.otectus.mcaactivities.api.event.ActivityEvents;
import dev.otectus.mcaactivities.autonomy.AutonomousRecreationScheduler;
import dev.otectus.mcaactivities.block.ServerInteractionRouter;
import dev.otectus.mcaactivities.block.entity.ActivityMarkerBlockEntity;
import dev.otectus.mcaactivities.compat.CompatHub;
import dev.otectus.mcaactivities.compat.IntegrationStatusRegistry;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.compat.tabletopcraft.TableTopCraftBoardBridge;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.datapack.DialogueSelector;
import dev.otectus.mcaactivities.core.datapack.SchemaValidator;
import dev.otectus.mcaactivities.core.datapack.StoryEntry;
import dev.otectus.mcaactivities.core.game.TabletopGameId;
import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;
import dev.otectus.mcaactivities.core.lifecycle.ActivityInstanceState;
import dev.otectus.mcaactivities.core.lifecycle.LocationAnchorSnapshot;
import dev.otectus.mcaactivities.core.scheduling.PerformanceMetricsCollector;
import dev.otectus.mcaactivities.datapack.ActivitiesDataReloadListener;
import dev.otectus.mcaactivities.game.TabletopGameManager;
import dev.otectus.mcaactivities.invitation.InvitationManager;
import dev.otectus.mcaactivities.location.LocationDiscoveryService;
import dev.otectus.mcaactivities.location.SeatingService;
import dev.otectus.mcaactivities.network.ServerPacketRouter;
import dev.otectus.mcaactivities.network.packets.C2SActivityControlPacket;
import dev.otectus.mcaactivities.network.packets.C2SChessActionPacket;
import dev.otectus.mcaactivities.network.packets.C2SDiceActionPacket;
import dev.otectus.mcaactivities.network.packets.C2SInvitationActionPacket;
import dev.otectus.mcaactivities.network.packets.C2STtcGameActionPacket;
import dev.otectus.mcaactivities.persistence.ActivitiesSavedData;
import dev.otectus.mcaactivities.preference.PreferenceManager;
import dev.otectus.mcaactivities.social.ActivityEventDispatcher;
import dev.otectus.mcaactivities.social.ApiBackendImpl;
import dev.otectus.mcaactivities.social.SocialConsequenceService;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Central server runtime coordinator wiring registries, AI, tabletop games, social consequences,
 * datapack reload handling, packet handlers, public API backend, and companion bridges.
 */
public final class ActivitiesRuntime implements
        ServerInteractionRouter.Handler,
        ServerPacketRouter.Handler,
        ActivityServices.EcosystemView {

    private final PerformanceMetricsCollector metrics = new PerformanceMetricsCollector();
    private final ActivityRegistryImpl registry = new ActivityRegistryImpl();
    private final LocationDiscoveryService locations = new LocationDiscoveryService(metrics);
    private final SeatingService seating = new SeatingService();
    private final PreferenceManager preferences = new PreferenceManager();
    private final InvitationManager invitations = new InvitationManager(registry, locations, preferences);
    private final ActivityNpcController npcController = new ActivityNpcController(seating);
    private final ActivityManager activityManager = new ActivityManager(
            registry, locations, seating, preferences, invitations, npcController, metrics);
    private final AutonomousRecreationScheduler autonomy = new AutonomousRecreationScheduler(
            registry, activityManager, locations, preferences, metrics);
    private final TabletopGameManager tabletopGames = new TabletopGameManager(locations, activityManager, metrics);
    private final TableTopCraftBoardBridge ttcBridge = new TableTopCraftBoardBridge();

    private final ActivityEventDispatcher eventDispatcher = new ActivityEventDispatcher();
    private final ApiBackendImpl apiBackend = new ApiBackendImpl(
            registry, locations, seating, preferences, invitations, activityManager);
    private final SocialConsequenceService socialConsequences = new SocialConsequenceService(
            eventDispatcher, preferences, apiBackend);

    private final IntegrationStatusRegistry integrationStatuses = new IntegrationStatusRegistry();
    private final CompatHub compatHub = new CompatHub(integrationStatuses, ttcBridge);
    private final VillagerOverhaulManager villagerOverhaul = new VillagerOverhaulManager(compatHub, activityManager);
    private final ActivitiesDataReloadListener reloadListener;

    private MinecraftServer currentServer;
    private boolean integrationsInitialized = false;

    public ActivitiesRuntime() {
        BuiltInActivities.registerDefaults(registry);
        locations.registerBoardBridge(ttcBridge);

        this.reloadListener = new ActivitiesDataReloadListener(registry, this::handleDefinitionReloadImpact);
        this.villagerOverhaul.logistics().setSortingRulesSupplier(reloadListener::sortingRules);
        this.reloadListener.setOnSortingReloaded(villagerOverhaul.logistics()::invalidateClassifierCaches);

        npcController.setEcosystem(this);
        preferences.setProfessionDefaultsLookup(reloadListener::professionDefaultsFor);
        activityManager.setHooks(socialConsequences, tabletopGames, this);
        tabletopGames.setDependencies(registry, invitations, this);
        autonomy.setEcosystem(this);

        tabletopGames.setGameEventHook(new TabletopGameManager.GameEventHook() {
            @Override
            public void onGameStarted(ServerLevel level, UUID instanceId, ResourceLocation gameId,
                                      UUID matchId, List<UUID> players) {
                eventDispatcher.publish("game_start:" + matchId,
                        new ActivityEvents.GameStartedEvent(
                                ActivityEventDispatcher.newEventId(), instanceId, "mcaactivities",
                                level.getGameTime(), instanceId, gameId, matchId, gameId, players));
            }

            @Override
            public void onGameCompleted(MinecraftServer server, UUID instanceId, ResourceLocation gameId,
                                        UUID matchId, String endReason, UUID winnerId) {
                long gt = server.overworld().getGameTime();
                eventDispatcher.publish("game_end:" + matchId,
                        new ActivityEvents.GameCompletedEvent(
                                ActivityEventDispatcher.newEventId(), instanceId, "mcaactivities",
                                gt, instanceId, gameId, matchId, gameId, endReason, winnerId));
            }
        });
    }

    public void installCommonHooks() {
        McaActivitiesApi.installBackend(apiBackend);
        ServerInteractionRouter.setHandler(this);
        ServerPacketRouter.setHandler(this);
    }

    public void ensureIntegrationsInitialized() {
        if (integrationsInitialized) return;
        integrationsInitialized = true;
        compatHub.init(locations, invitations, this::onCrimeWitnessedNearPlayer);
        socialConsequences.setSocialHook(compatHub);
        preferences.setContextSupplement(compatHub);
    }

    public void onServerStarting(MinecraftServer server) {
        this.currentServer = server;
        ensureIntegrationsInitialized();
        if (ttcBridge.isModInstalled() && ttcBridge.isConfigEnabled()
                && dev.otectus.mcaactivities.compat.tabletopcraft.TableTopCraftBinding.live().status()
                        == dev.otectus.mcaactivities.compat.tabletopcraft.TableTopCraftBinding.Status.BOUND
                && dev.otectus.mcaactivities.compat.tabletopcraft.TtcGuardRegistry.appliedMixins().isEmpty()) {
            McaActivitiesMod.LOGGER.warn(
                    "[MCA: Activities] Table Top Craft is bound ({}) but 0/9 TTC guard mixins reported applied; managed TTC boards will stay fail-safe.",
                    ttcBridge.diagnosticSummary());
        }
        tabletopGames.onServerStarting();
    }

    public void onServerStarted(MinecraftServer server) {
        this.currentServer = server;
        activityManager.onServerStarted(server);
        tabletopGames.onServerStarted(server);
        villagerOverhaul.onServerStarted();
    }

    public void onServerStopping(MinecraftServer server) {
        villagerOverhaul.onServerStopping();
        tabletopGames.onServerStopping();
        activityManager.onServerStopping(server);
        eventDispatcher.clear();
        locations.invalidateCache();
        if (this.currentServer == server) {
            this.currentServer = null;
        }
    }

    public void tick(MinecraftServer server) {
        long t0 = System.nanoTime();
        villagerOverhaul.tick(server);
        activityManager.tick(server);
        autonomy.tick(server);
        tabletopGames.tick(server);
        metrics.recordServerTick(System.nanoTime() - t0);
    }

    private void handleDefinitionReloadImpact(Map<String, SchemaValidator.ReloadImpact> impacts) {
        MinecraftServer srv = this.currentServer;
        if (srv == null) return;
        for (ActivityInstanceState inst : List.copyOf(activityManager.activeInstances(srv))) {
            SchemaValidator.ReloadImpact impact = impacts.get(inst.getDefinitionId());
            if (impact == SchemaValidator.ReloadImpact.INCOMPATIBLE_CANCEL) {
                activityManager.cancelActivity(srv, inst.getInstanceId(), "definition_reloaded");
            }
        }
    }

    private void onCrimeWitnessedNearPlayer(ServerPlayer witnessOrigin) {
        if (witnessOrigin == null || witnessOrigin.getServer() == null) return;
        ServerLevel level = witnessOrigin.serverLevel();
        for (ActivityInstanceState inst : List.copyOf(activityManager.activeInstances(witnessOrigin.getServer()))) {
            LocationAnchorSnapshot loc = inst.getLocation();
            if (loc != null && loc.dimensionId().equals(level.dimension().location().toString())) {
                double distSq = witnessOrigin.blockPosition().distSqr(new BlockPos(loc.x(), loc.y(), loc.z()));
                if (distSq <= 24.0 * 24.0) {
                    activityManager.interruptActivity(witnessOrigin.getServer(), inst.getInstanceId(), "crime_incident_nearby");
                }
            }
        }
    }

    // --- Accessors for commands, events, and tests ---
    public PerformanceMetricsCollector metrics() { return metrics; }
    public ActivityRegistryImpl registry() { return registry; }
    public LocationDiscoveryService locations() { return locations; }
    public SeatingService seating() { return seating; }
    public PreferenceManager preferences() { return preferences; }
    public InvitationManager invitations() { return invitations; }
    public ActivityNpcController npcController() { return npcController; }
    public ActivityManager activityManager() { return activityManager; }
    public AutonomousRecreationScheduler autonomy() { return autonomy; }
    public TabletopGameManager tabletopGames() { return tabletopGames; }
    public TableTopCraftBoardBridge ttcBridge() { return ttcBridge; }
    public IntegrationStatusRegistry integrationStatuses() { return integrationStatuses; }
    public ActivitiesDataReloadListener reloadListener() { return reloadListener; }
    public ApiBackendImpl apiBackend() { return apiBackend; }
    public CompatHub compatHub() { return compatHub; }
    public VillagerOverhaulManager villagerOverhaul() { return villagerOverhaul; }

    // --- ServerInteractionRouter.Handler ---
    @Override
    public void onChessboardUse(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        List<LivingEntity> nearby = McaCompat.getNearbyVillageResidents(level, pos, 12.0).stream()
                .filter(npc -> isNpcEligibleForActivity(level, npc, player))
                .toList();
        LivingEntity opponent = nearby.isEmpty() ? null : nearby.get(0);
        tabletopGames.startQuickChessWithPlayer(player, opponent, pos);
    }

    @Override
    public void onGameTableUse(ServerPlayer player, BlockPos pos, boolean sneaking) {
        ServerLevel level = player.serverLevel();
        List<LivingEntity> nearby = McaCompat.getNearbyVillageResidents(level, pos, 12.0).stream()
                .filter(npc -> isNpcEligibleForActivity(level, npc, player))
                .toList();
        if (sneaking) {
            LivingEntity opponent = nearby.isEmpty() ? null : nearby.get(0);
            tabletopGames.startQuickTtcWithPlayer(player, opponent, pos, "connect_four");
        } else {
            tabletopGames.startQuickDiceWithPlayer(player, nearby, pos);
        }
    }

    @Override
    public void onPicnicBlanketUse(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        List<LivingEntity> nearby = McaCompat.getNearbyVillageResidents(level, pos, 12.0).stream()
                .filter(npc -> isNpcEligibleForActivity(level, npc, player))
                .toList();
        if (nearby.isEmpty()) {
            seating.sitAt(level, player, pos, player.getYRot());
            player.displayClientMessage(Component.translatable("msg.mcaactivities.no_nearby_npc"), true);
            return;
        }
        LivingEntity npc = nearby.get(0);
        Optional<ActivityDefinitionSpec> picnic = registry.get("mcaactivities:picnic");
        if (picnic.isPresent() && picnic.get().enabled()) {
            LocationAnchorSnapshot anchor = new LocationAnchorSnapshot(
                    level.dimension().location().toString(), pos.getX(), pos.getY(), pos.getZ(),
                    "picnic_spot", "mcaactivities:picnic_blanket",
                    List.of(new LocationAnchorSnapshot.BlockCoord(pos.getX(), pos.getY(), pos.getZ(), 0.0f)),
                    "Picnic Blanket", "");
            activityManager.startDirectActivity(level, picnic.get(), List.of(player, npc), anchor, false);
            seating.sitAt(level, player, pos, player.getYRot());
        }
    }

    @Override
    public void onActivityMarkerUse(ServerPlayer player, BlockPos pos, boolean sneaking) {
        ServerLevel level = player.serverLevel();
        if (level.getBlockEntity(pos) instanceof ActivityMarkerBlockEntity be) {
            String nextType = be.cycleType();
            String key = markerKey(level, pos);
            ActivitiesSavedData data = ActivitiesSavedData.get(player.server);
            data.markers().put(key, new ActivitiesSavedData.PersistedMarker(
                    level.dimension().location().toString(), pos.getX(), pos.getY(), pos.getZ(),
                    nextType, be.getLabel(), be.getRadius()));
            data.setDirty();
            locations.invalidateCache();
            player.displayClientMessage(Component.translatable("msg.mcaactivities.marker_cycled", nextType), true);
        }
    }

    public static String markerKey(ServerLevel level, BlockPos pos) {
        return ActivitiesSavedData.markerKey(level.dimension().location().toString(), pos.getX(), pos.getY(), pos.getZ());
    }

    @Override
    public void onBoardRemoved(ServerLevel level, BlockPos pos, UUID matchId) {
        tabletopGames.onBoardBrokenOrRemoved(level, pos, matchId);
    }

    @Override
    public void onMarkerRemoved(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) return;
        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        if (data.markers().remove(markerKey(level, pos)) != null) {
            data.setDirty();
            locations.invalidateCache();
        }
    }

    @Override
    public void onPicnicBlanketRemoved(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) return;
        String dim = level.dimension().location().toString();
        for (ActivityInstanceState inst : List.copyOf(activityManager.activeInstances(level.getServer()))) {
            LocationAnchorSnapshot loc = inst.getLocation();
            if (loc != null && dim.equals(loc.dimensionId())
                    && loc.x() == pos.getX() && loc.y() == pos.getY() && loc.z() == pos.getZ()
                    && "mcaactivities:picnic".equals(inst.getDefinitionId())) {
                activityManager.interruptActivity(level.getServer(), inst.getInstanceId(), "location_removed");
            }
        }
    }

    @Override
    public void onDiceItemUse(ServerPlayer player, InteractionHand hand, boolean cupVariant) {
        ServerLevel level = player.serverLevel();
        List<LivingEntity> nearby = McaCompat.getNearbyVillageResidents(level, player.blockPosition(), 10.0).stream()
                .filter(npc -> isNpcEligibleForActivity(level, npc, player))
                .toList();
        tabletopGames.startQuickDiceWithPlayer(player, nearby, null);
    }

    @Override
    public void onJournalUse(ServerPlayer player) {
        activityManager.openJournalScreenForPlayer(player);
    }

    // --- ServerPacketRouter.Handler ---
    @Override
    public void handleChessAction(ServerPlayer player, C2SChessActionPacket pkt) {
        tabletopGames.handleChessPacket(player, pkt);
    }

    @Override
    public void handleDiceAction(ServerPlayer player, C2SDiceActionPacket pkt) {
        tabletopGames.handleDicePacket(player, pkt);
    }

    @Override
    public void handleTtcGameAction(ServerPlayer player, C2STtcGameActionPacket pkt) {
        tabletopGames.handleTtcPacket(player, pkt);
    }

    @Override
    public void handleInvitationAction(ServerPlayer player, C2SInvitationActionPacket pkt) {
        ServerLevel level = player.serverLevel();
        if (!activityManager.getRateLimiter().tryConsume(player.getUUID(), level.getGameTime())) {
            player.displayClientMessage(Component.translatable("msg.mcaactivities.rate_limited"), true);
            return;
        }
        switch (pkt.action()) {
            case SEND -> activityManager.proposePlayerInvite(
                    player, pkt.targetNpcId(), pkt.activityId(), pkt.usePlayerLocation(),
                    pkt.extraParticipants(), pkt.sidePreference(), pkt.difficultyOverride());
            case ACCEPT -> {
                if (invitations.acceptInvitation(level, pkt.invitationId(), player.getUUID())) {
                    var inv = ActivitiesSavedData.get(player.server).invitations().get(pkt.invitationId());
                    if (inv != null) {
                        if (inv.isImmediate() || level.getGameTime() >= inv.getScheduledTick()) {
                            activityManager.launchFromInvitation(player.server, inv);
                        } else {
                            player.displayClientMessage(Component.translatable("msg.mcaactivities.invite_scheduled"), true);
                        }
                    }
                }
            }
            case DECLINE -> invitations.declineInvitation(level, pkt.invitationId(), player.getUUID());
            case POSTPONE -> invitations.postponeInvitation(level, pkt.invitationId(), player.getUUID(), pkt.postponeTicks());
            case CANCEL -> invitations.cancelInvitation(level, pkt.invitationId(), player.getUUID());
        }
    }

    @Override
    public void handleActivityControl(ServerPlayer player, C2SActivityControlPacket pkt) {
        switch (pkt.action()) {
            case LEAVE_CURRENT, STOP_CURRENT -> activityManager.leaveOrWithdrawPlayer(player, "player_left");
            case REQUEST_JOURNAL -> activityManager.openJournalScreenForPlayer(player);
            case OPEN_SELECTION_FOR_NPC -> {
                Entity ent = player.serverLevel().getEntity(pkt.targetUuid());
                if (ent instanceof LivingEntity le && McaCompat.isMcaVillager(le)
                        && player.distanceToSqr(le) <= 12.0 * 12.0
                        && isNpcEligibleForActivity(player.serverLevel(), le, player)) {
                    activityManager.openSelectionScreenForNpc(player, le);
                } else {
                    player.displayClientMessage(Component.translatable("msg.mcaactivities.no_nearby_npc"), true);
                }
            }
            case SHARE_MEAL_OFFER -> activityManager.offerMealFood(player);
            case JOIN_NEAREST -> {
                if (!activityManager.tryJoinNearbyAutonomousActivity(player)) {
                    player.displayClientMessage(Component.translatable("msg.mcaactivities.no_nearby_npc"), true);
                }
            }
            case OPEN_BOARD_CHALLENGE -> {
                if (pkt.hasBlockPos()) {
                    tabletopGames.openBoardChallengeScreen(player, pkt.blockPos());
                }
            }
            case SPECTATE_BOARD -> {
                if (pkt.hasBlockPos()) {
                    tabletopGames.handleClientSpectateBoard(player, pkt.blockPos());
                }
            }
            case INSPECT_CLOCK -> {
                if (pkt.hasBlockPos()) {
                    tabletopGames.handleClientInspectClock(player, pkt.blockPos());
                }
            }
            case OPEN_ACTIVE_BOARD_SCREEN, QUICK_REMATCH, QUICK_RESIGN,
                    QUICK_DRAW_OFFER, QUICK_DRAW_CLAIM, CONTINUE_UNTIMED_CLOCK ->
                    tabletopGames.handleQuickControl(player, pkt.targetUuid(), pkt.action());
        }
    }

    @Override
    public void handleBoardChallenge(ServerPlayer player, dev.otectus.mcaactivities.network.packets.C2SBoardChallengePacket pkt) {
        tabletopGames.handleBoardChallenge(player, pkt);
    }

    // --- ActivityServices.EcosystemView ---
    @Override
    public boolean isInActiveConversation(UUID entityId) {
        return compatHub.isInActiveConversation(entityId);
    }

    @Override
    public boolean isInDangerOrRestrained(ServerLevel level, UUID entityId) {
        if (compatHub.isRestrainedOrDetained(level, entityId)) {
            return true;
        }
        Entity ent = level.getEntity(entityId);
        if (ent instanceof LivingEntity le) {
            if (!le.isAlive() || le.hurtTime > 0) return true;
            return !level.getEntitiesOfClass(Monster.class, new AABB(le.blockPosition()).inflate(8.0)).isEmpty();
        }
        return false;
    }

    @Override
    public boolean isBusyInExternalSystem(ServerLevel level, LivingEntity npc) {
        return externalBusyReason(level, npc).isPresent();
    }

    @Override
    public Optional<String> externalBusyReason(ServerLevel level, LivingEntity npc) {
        for (McaActivitiesApi.EligibilityPredicate pred : apiBackend.eligibilityPredicates()) {
            try {
                // Check generic predicate hook with placeholder id
                Optional<String> denied = pred.denyReason(level, npc, new ResourceLocation(McaActivitiesMod.MOD_ID, "any"));
                if (denied.isPresent()) return denied;
            } catch (Throwable ignored) {
            }
        }
        for (McaActivitiesApi.ExternalScheduleProvider sp : apiBackend.scheduleProviders()) {
            try {
                Optional<String> busy = sp.currentBusyReason(level, npc);
                if (busy.isPresent()) return busy;
            } catch (Throwable ignored) {
            }
        }
        if (compatHub.isBusyInTownstead(npc)) {
            return Optional.of("reason.mcaactivities.busy_working");
        }
        return Optional.empty();
    }

    @Override
    public boolean isSettlementInCrisis(ServerLevel level, BlockPos pos) {
        return compatHub.isSettlementInCrisis(level, pos);
    }

    @Override
    public List<StoryEntry> getStories() {
        return reloadListener.stories();
    }

    @Override
    public DialogueSelector getDialogueSelector() {
        return reloadListener.dialogueSelector();
    }

    @Override
    public boolean hasHistoricalMemory(ServerLevel level, UUID npcId, UUID playerId) {
        return compatHub.hasHistoricalMemory(level, npcId, playerId);
    }

    @Override
    public void registerActivityQuestHook(MinecraftServer server, ServerPlayer player, ResourceLocation activityId, UUID npcId) {
        compatHub.notifyQuestConversationHook(player, activityId, npcId);
    }

    @Override
    public boolean isQuestIntegrationActive() {
        return compatHub.isQuestIntegrationActive();
    }

    @Override
    public boolean maySocialize(LivingEntity npc, ServerPlayer player) {
        return compatHub.maySocialize(npc, player);
    }

    @Override
    public boolean isNpcEligibleForActivity(ServerLevel level, LivingEntity npc, ServerPlayer player) {
        if (level == null || npc == null || !npc.isAlive() || npc.isRemoved() || npc.isSleeping() || npc.hurtTime > 0) {
            return false;
        }
        if (!McaCompat.isMcaVillager(npc) || McaCompat.isHostileMobCompatProxy(npc)) {
            return false;
        }
        if (activityManager.isEntityInActivity(npc.getUUID())) {
            return false;
        }
        if (McaCompat.isPanickingOrGrieving(npc) || McaCompat.hasChoreOrFollowOrStay(npc)
                || ActivityNpcController.isPreemptedByHigherPriorityLease(npc)) {
            return false;
        }
        if (isInDangerOrRestrained(level, npc.getUUID()) || isBusyInExternalSystem(level, npc)) {
            return false;
        }
        if (!villagerOverhaul.permitsRecreation(npc)) {
            return false;
        }
        return maySocialize(npc, player);
    }
}
