package dev.otectus.mcaactivities.activity;

import dev.otectus.mcaactivities.ai.ActivityNpcController;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.datapack.StoryEntry;
import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;
import dev.otectus.mcaactivities.core.lifecycle.ActivityInstanceState;
import dev.otectus.mcaactivities.core.lifecycle.ActivityLifecycleMachine;
import dev.otectus.mcaactivities.core.lifecycle.ActivityLifecycleState;
import dev.otectus.mcaactivities.core.lifecycle.ActivityOutcome;
import dev.otectus.mcaactivities.core.lifecycle.ActivityParticipantRecord;
import dev.otectus.mcaactivities.core.lifecycle.GroupParticipationRules;
import dev.otectus.mcaactivities.core.lifecycle.InvitationEvaluator;
import dev.otectus.mcaactivities.core.lifecycle.InvitationRecord;
import dev.otectus.mcaactivities.core.lifecycle.InvitationState;
import dev.otectus.mcaactivities.core.lifecycle.LocationAnchorSnapshot;
import dev.otectus.mcaactivities.core.lifecycle.NpcPreferenceProfile;
import dev.otectus.mcaactivities.core.lifecycle.ParticipantRole;
import dev.otectus.mcaactivities.core.lifecycle.ParticipantState;
import dev.otectus.mcaactivities.core.scheduling.BoundedWorkQueue;
import dev.otectus.mcaactivities.core.scheduling.PerPlayerRateLimiter;
import dev.otectus.mcaactivities.core.scheduling.PerformanceMetricsCollector;
import dev.otectus.mcaactivities.invitation.InvitationManager;
import dev.otectus.mcaactivities.location.LocationDiscoveryService;
import dev.otectus.mcaactivities.location.SeatingService;
import dev.otectus.mcaactivities.network.ActivitiesNetwork;
import dev.otectus.mcaactivities.network.packets.S2CActivityHudSyncPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenActivitySelectionPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenJournalPacket;
import dev.otectus.mcaactivities.persistence.ActivitiesSavedData;
import dev.otectus.mcaactivities.preference.PreferenceManager;
import dev.otectus.mcaactivities.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * Server-authoritative coordinator for all activity lifecycles, participant states,
 * 11 social/recreational activity behaviors, and safe recovery/cleanup.
 */
public final class ActivityManager {
    private final ActivityRegistryImpl registry;
    private final LocationDiscoveryService locations;
    private final SeatingService seating;
    private final PreferenceManager preferences;
    private final InvitationManager invitations;
    private final ActivityNpcController npcController;
    private final PerformanceMetricsCollector metrics;
    private final PerPlayerRateLimiter rateLimiter = new PerPlayerRateLimiter(8.0, 0.25);
    private final BoundedWorkQueue<Runnable> workQueue = new BoundedWorkQueue<>(128);
    private final Map<UUID, UUID> entityToActivity = new LinkedHashMap<>();
    private final Map<UUID, ActivityServices.TabletopMatchLaunchOptions> pendingTabletopOptions = new LinkedHashMap<>();
    private final Map<UUID, Long> awayGraceStartTick = new LinkedHashMap<>();
    private final Random rng = new Random();

    private ActivityServices.ConsequenceSink consequenceSink;
    private ActivityServices.GameStarter gameStarter;
    private ActivityServices.EcosystemView ecosystem;

    public ActivityManager(ActivityRegistryImpl registry,
                           LocationDiscoveryService locations,
                           SeatingService seating,
                           PreferenceManager preferences,
                           InvitationManager invitations,
                           ActivityNpcController npcController,
                           PerformanceMetricsCollector metrics) {
        this.registry = registry;
        this.locations = locations;
        this.seating = seating;
        this.preferences = preferences;
        this.invitations = invitations;
        this.npcController = npcController;
        this.metrics = metrics;
    }

    public void setHooks(ActivityServices.ConsequenceSink consequenceSink,
                         ActivityServices.GameStarter gameStarter,
                         ActivityServices.EcosystemView ecosystem) {
        this.consequenceSink = consequenceSink;
        this.gameStarter = gameStarter;
        this.ecosystem = ecosystem;
        this.invitations.setHooks(ecosystem, consequenceSink);
    }

    public boolean isEntityInActivity(UUID entityId) {
        return entityId != null && entityToActivity.containsKey(entityId);
    }

    public boolean isEntityInMealActivity(MinecraftServer server, UUID entityId) {
        return getActivityForEntity(server, entityId)
                .map(inst -> isMealActivityId(inst.getDefinitionId()))
                .orElse(false);
    }

    private static boolean isMealActivityId(String definitionId) {
        return "mcaactivities:share_meal".equals(definitionId)
                || "mcaactivities:picnic".equals(definitionId)
                || "mcaactivities:tavern_gathering".equals(definitionId)
                || "mcaactivities:family_gathering".equals(definitionId)
                || "mcaactivities:campfire_gathering".equals(definitionId);
    }

    public Optional<ActivityInstanceState> getActivityForEntity(MinecraftServer server, UUID entityId) {
        UUID instId = entityToActivity.get(entityId);
        if (instId == null || server == null) return Optional.empty();
        return Optional.ofNullable(ActivitiesSavedData.get(server).activities().get(instId));
    }

    public Collection<ActivityInstanceState> activeInstances(MinecraftServer server) {
        if (server == null) return List.of();
        return ActivitiesSavedData.get(server).activities().values().stream()
                .filter(a -> !a.getLifecycleState().isTerminal())
                .toList();
    }

    public BoundedWorkQueue<Runnable> getWorkQueue() { return workQueue; }
    public PerPlayerRateLimiter getRateLimiter() { return rateLimiter; }

    public void onServerStarted(MinecraftServer server) {
        ActivitiesSavedData data = ActivitiesSavedData.get(server);
        data.matchHistory().setMaxEntries(ActivitiesConfig.COMMON.matchHistoryRetention.get());
        entityToActivity.clear();
        locations.clearOccupied();
        seating.cleanupAll(server);

        List<UUID> toDrop = new ArrayList<>();
        for (ActivityInstanceState act : data.activities().values()) {
            Optional<ActivityDefinitionSpec> specOpt = registry.get(act.getDefinitionId());
            ServerLevel actLevel = resolveLevel(server, act.getLocation());
            boolean locValid = act.getLocation() != null && actLevel != null;
            boolean minP = specOpt.map(s -> act.countActiveOrCommittedNonSpectators() >= s.minParticipants()).orElse(false);
            ActivityLifecycleMachine.RecoveryDecision decision = ActivityLifecycleMachine.evaluateRecovery(
                    act, specOpt.isPresent(), locValid, minP);

            if (decision == ActivityLifecycleMachine.RecoveryDecision.RESUME) {
                for (ActivityParticipantRecord pr : act.getParticipants().values()) {
                    if (pr.getState().isCommitted()) {
                        entityToActivity.put(pr.getParticipantId(), act.getInstanceId());
                    }
                }
                if (act.getLocation() != null && actLevel != null) {
                    locations.markOccupied(actLevel, new BlockPos(act.getLocation().x(), act.getLocation().y(), act.getLocation().z()));
                }
            } else {
                ActivityLifecycleMachine.close(act, server.overworld().getGameTime());
                toDrop.add(act.getInstanceId());
            }
        }
        toDrop.forEach(data.activities()::remove);

        long now = server.overworld().getGameTime();
        data.invitations().entrySet().removeIf(e -> !e.getValue().getState().isOpen() || e.getValue().getExpiresTick() <= now);
        data.setDirty();
    }

    public void onServerStopping(MinecraftServer server) {
        npcController.releaseAll(server);
        seating.cleanupAll(server);
        entityToActivity.clear();
        pendingTabletopOptions.clear();
        awayGraceStartTick.clear();
        locations.clearOccupied();
        workQueue.clear();
        rateLimiter.clear();
    }

    public void playVillagerTabletopGesture(ServerLevel level, UUID npcId, BlockPos boardPos) {
        npcController.playTabletopGesture(level, npcId, boardPos);
    }

    public void tick(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        long now = overworld.getGameTime();

        workQueue.drainUpTo(ActivitiesConfig.COMMON.eventQueueBudgetPerTick.get(), Runnable::run);

        ActivitiesSavedData data = ActivitiesSavedData.get(server);
        if (now % 1200L == 0L) {
            data.matchHistory().setMaxEntries(ActivitiesConfig.COMMON.matchHistoryRetention.get());
            data.pruneExpired(overworld.getDayTime() / 24000L, now,
                    gameStarter != null ? gameStarter.activeRematchMatchIds() : java.util.Set.of());
        }

        // Convert accepted invitations whose scheduled time has arrived into live instances
        List<InvitationRecord> readyInvites = new ArrayList<>();
        for (InvitationRecord inv : data.invitations().values()) {
            if (inv.getState() == InvitationState.ACCEPTED && now >= inv.getScheduledTick()) {
                readyInvites.add(inv);
            }
        }
        for (InvitationRecord inv : readyInvites) {
            launchFromInvitation(server, inv);
        }

        invitations.tickExpirationsAndReminders(overworld);
        List<ActivityInstanceState> allActs = List.copyOf(data.activities().values());
        for (ServerLevel lvl : server.getAllLevels()) {
            if (!lvl.players().isEmpty()) {
                invitations.tickNpcInitiatedInvitations(lvl, this::isEntityInActivity, allActs);
            }
        }

        // Tick all live activities
        List<ActivityInstanceState> live = new ArrayList<>(data.activities().values());
        for (ActivityInstanceState act : live) {
            if (act.getLifecycleState() == ActivityLifecycleState.CLOSED) continue;
            tickInstance(server, act, now);
        }
    }

    public void openSelectionScreenForNpc(ServerPlayer player, LivingEntity npc) {
        if (player == null || npc == null || !(player.level() instanceof ServerLevel level)) return;
        if (!McaCompat.isMcaVillager(npc)) return;

        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        NpcPreferenceProfile profile = preferences.getOrCreate(level, npc);
        dev.otectus.mcaactivities.core.game.NpcGameProfile gameProf = data.getOrCreateNpcGameProfile(npc.getUUID());
        dev.otectus.mcaactivities.core.game.chess.ai.ChessDifficulty cap = ActivitiesConfig.COMMON.maxGameDifficultyCap.get();
        boolean allowDiffOverride = ActivitiesConfig.COMMON.allowPlayerDifficultyOverride.get();
        String personality = McaCompat.getPersonalityName(npc);
        String profession = McaCompat.getProfessionId(npc);

        List<S2COpenActivitySelectionPacket.OptionDto> options = new ArrayList<>();
        for (ActivityDefinitionSpec spec : registry.all()) {
            if (!spec.enabled()) continue;
            Optional<LocationAnchorSnapshot> loc = locations.findBestLocation(level, npc.blockPosition(), spec.preferredLocationTypes(), 0);
            InvitationEvaluator.EvaluationContext ctx = invitations.buildEvaluationContext(
                    level, npc, player, spec, loc.isPresent(), isEntityInActivity(npc.getUUID()));
            InvitationEvaluator.EvaluationResult eval = InvitationEvaluator.evaluate(spec, ctx, registry.all());
            boolean ok = eval.decision() == InvitationEvaluator.Decision.ACCEPT;
            boolean later = eval.decision() == InvitationEvaluator.Decision.SUGGEST_LATER_TIME;
            String locSummary = loc.map(LocationAnchorSnapshot::displayName).orElse("No nearby spot");
            boolean isTabletop = spec.supportsTabletopGame()
                    && !dev.otectus.mcaactivities.core.game.TabletopGameId.TAVERN_DICE.equals(spec.tabletopGameId());
            String skillLabel = "";
            if (isTabletop) {
                dev.otectus.mcaactivities.core.game.chess.ai.ChessDifficulty fallback =
                        dev.otectus.mcaactivities.core.game.TabletopGameId.CONNECT_FOUR.equals(spec.tabletopGameId())
                                ? ActivitiesConfig.COMMON.defaultConnectFourDifficulty.get()
                                : (dev.otectus.mcaactivities.core.game.TabletopGameId.TIC_TAC_TOE.equals(spec.tabletopGameId())
                                ? ActivitiesConfig.COMMON.defaultTicTacToeDifficulty.get()
                                : ActivitiesConfig.COMMON.defaultChessDifficulty.get());
                skillLabel = gameProf.resolveDifficulty(spec.tabletopGameId(), cap, null, false,
                        fallback, personality, profession, McaCompat.getTraitIds(npc)).name();
            }
            options.add(new S2COpenActivitySelectionPacket.OptionDto(
                    spec.id(), spec.titleKey(), spec.descriptionKey(),
                    ok, later, eval.reasonKey(), locSummary, spec.maxParticipants() > 2,
                    isTabletop, skillLabel));
        }

        List<S2COpenActivitySelectionPacket.NearbyNpcDto> nearby = new ArrayList<>();
        for (LivingEntity other : McaCompat.getNearbyVillageResidents(level, npc.blockPosition(), 16.0)) {
            if (!other.getUUID().equals(npc.getUUID()) && !isEntityInActivity(other.getUUID())) {
                nearby.add(new S2COpenActivitySelectionPacket.NearbyNpcDto(other.getUUID(), other.getDisplayName().getString()));
                if (nearby.size() >= 6) break;
            }
        }

        List<String> discovered = new ArrayList<>(profile.getDiscoveredInterests(player.getUUID()));
        ActivitiesNetwork.sendToPlayer(player, new S2COpenActivitySelectionPacket(
                npc.getUUID(), npc.getDisplayName().getString(), personality,
                discovered, options, nearby, allowDiffOverride, cap.name()));
    }

    public void openJournalScreenForPlayer(ServerPlayer player) {
        if (player == null) return;
        ActivitiesSavedData data = ActivitiesSavedData.get(player.server);

        List<S2COpenJournalPacket.InvitationDto> invDtos = new ArrayList<>();
        for (InvitationRecord inv : data.invitations().values()) {
            if (!inv.getState().isOpen()) continue;
            if (inv.getSenderId().equals(player.getUUID()) || inv.getInvitedIds().contains(player.getUUID())) {
                String title = registry.get(inv.getActivityId()).map(ActivityDefinitionSpec::titleKey).orElse(inv.getActivityId());
                String locName = inv.getProposedLocation() != null ? inv.getProposedLocation().displayName() : "Nearby";
                invDtos.add(new S2COpenJournalPacket.InvitationDto(
                        inv.getInvitationId(), inv.getActivityId(), title, inv.getSenderName(),
                        inv.isSenderIsNpc(), inv.getState().name(), inv.getScheduledTick(), locName, inv.isImmediate()));
            }
        }

        List<S2COpenJournalPacket.ExperienceDto> expDtos = new ArrayList<>();
        for (ActivitiesSavedData.StandaloneExperienceRecord e : data.experiences()) {
            if (e.participants().contains(player.getUUID())) {
                expDtos.add(new S2COpenJournalPacket.ExperienceDto(e.activityId(), e.summaryKey(), e.occurrences(), e.worldDay()));
            }
        }

        List<S2COpenJournalPacket.MatchSummaryDto> matchDtos = data.matchHistory().snapshot().stream()
                .map(s -> new S2COpenJournalPacket.MatchSummaryDto(
                        s.gameId(), String.join(" vs ", s.participantNames()), s.outcomeText(), s.totalMovesOrRounds(),
                        s.sidesText(), (int) Math.max(0L, s.elapsedActiveTicks() / 20L), s.endReason()))
                .toList();

        List<S2COpenJournalPacket.InterestDto> interestDtos = new ArrayList<>();
        for (NpcPreferenceProfile prof : data.preferences().values()) {
            var disc = prof.getDiscoveredInterests(player.getUUID());
            if (disc.isEmpty()) continue;
            Entity npc = player.serverLevel().getEntity(prof.getNpcId());
            String name = npc != null ? npc.getDisplayName().getString() : prof.getNpcId().toString().substring(0, 8);
            for (String ax : disc) {
                interestDtos.add(new S2COpenJournalPacket.InterestDto(name, ax, prof.qualitativeAffinityKey(ax)));
            }
        }

        ActivitiesNetwork.sendToPlayer(player, new S2COpenJournalPacket(invDtos, expDtos, matchDtos, interestDtos));
    }

    public boolean proposePlayerInvite(ServerPlayer player, UUID targetNpcId, String activityId,
                                       boolean usePlayerLoc, List<UUID> extraGuestIds) {
        return proposePlayerInvite(player, targetNpcId, activityId, usePlayerLoc, extraGuestIds, "FIRST", "");
    }

    public boolean proposePlayerInvite(ServerPlayer player, UUID targetNpcId, String activityId,
                                       boolean usePlayerLoc, List<UUID> extraGuestIds,
                                       String sidePreference, String difficultyOverride) {
        ServerLevel level = player.serverLevel();
        if (!rateLimiter.tryConsume(player.getUUID(), level.getGameTime())) {
            player.sendSystemMessage(Component.translatable("msg.mcaactivities.rate_limited"));
            return false;
        }
        if (isEntityInActivity(player.getUUID())) {
            leaveOrWithdrawPlayer(player, "starting_new_activity");
        }
        Optional<ActivityDefinitionSpec> specOpt = registry.get(activityId);
        if (specOpt.isEmpty() || !specOpt.get().enabled()) return false;
        ActivityDefinitionSpec spec = specOpt.get();

        Entity rawNpc = level.getEntity(targetNpcId);
        if (!(rawNpc instanceof LivingEntity npc) || !McaCompat.isMcaVillager(npc)
                || player.distanceToSqr(npc) > 12.0 * 12.0) {
            player.sendSystemMessage(Component.translatable("msg.mcaactivities.no_nearby_npc"));
            return false;
        }

        InvitationEvaluator.EvaluationResult eval = invitations.evaluatePlayerInvite(
                level, player, npc, spec, usePlayerLoc, isEntityInActivity(npc.getUUID()));
        if (eval.decision() != InvitationEvaluator.Decision.ACCEPT) {
            if (eval.suggestedAlternativeActivityId().isPresent()) {
                String altTitle = registry.get(eval.suggestedAlternativeActivityId().get())
                        .map(s -> Component.translatable(s.titleKey()).getString())
                        .orElse(eval.suggestedAlternativeActivityId().get());
                McaCompat.sayToPlayer(npc, player, Component.translatable(eval.reasonKey(), altTitle));
            } else {
                McaCompat.sayToPlayer(npc, player, Component.translatable(eval.reasonKey()));
            }
            return false;
        }

        LocationAnchorSnapshot loc = usePlayerLoc
                ? new LocationAnchorSnapshot(level.dimension().location().toString(),
                        player.blockPosition().getX(), player.blockPosition().getY(), player.blockPosition().getZ(),
                        "player_proposed", "player", locations.findNearbySeats(level, player.blockPosition(), 3),
                        "Right Here", "")
                : locations.findBestLocation(level, npc.blockPosition(), spec.preferredLocationTypes(), 0)
                        .orElse(new LocationAnchorSnapshot(level.dimension().location().toString(),
                                player.blockPosition().getX(), player.blockPosition().getY(), player.blockPosition().getZ(),
                                "nearby", "vanilla", List.of(), "Nearby", ""));

        List<UUID> guests = new ArrayList<>();
        guests.add(npc.getUUID());
        int effectiveMax = Math.max(spec.minParticipants(),
                Math.min(spec.maxParticipants(), ActivitiesConfig.COMMON.maxGroupSize.get()));
        if (extraGuestIds != null) {
            for (UUID g : extraGuestIds) {
                if (guests.size() + 1 >= effectiveMax) break;
                Entity ge = level.getEntity(g);
                if (ge instanceof LivingEntity gle && McaCompat.isMcaVillager(gle)
                        && !isEntityInActivity(g)
                        && player.distanceToSqr(gle) <= 16.0 * 16.0
                        && (ecosystem == null || ecosystem.isNpcEligibleForActivity(level, gle, player))) {
                    guests.add(g);
                }
            }
        }

        InvitationRecord inv = invitations.createScheduledOrAcceptedInvitation(
                level, player.getUUID(), false, player.getName().getString(), guests, spec.id(), loc, 0L, true);
        inv.getAcceptedIds().addAll(guests);
        inv.setState(InvitationState.ACCEPTED);
        McaCompat.sayToPlayer(npc, player, Component.translatable("reason.mcaactivities.accepted"));
        Optional<ActivityInstanceState> launched = launchFromInvitation(player.server, inv);
        if (launched.isPresent() && spec.supportsTabletopGame()) {
            pendingTabletopOptions.put(launched.get().getInstanceId(),
                    new ActivityServices.TabletopMatchLaunchOptions(
                            sidePreference == null || sidePreference.isBlank() ? "FIRST" : sidePreference,
                            difficultyOverride == null ? "" : difficultyOverride,
                            false, true, false, false, null));
        }
        return launched.isPresent();
    }

    public Optional<ActivityInstanceState> startDirectTabletopActivity(
            ServerLevel level,
            ActivityDefinitionSpec spec,
            ServerPlayer player,
            LivingEntity npc,
            LocationAnchorSnapshot location,
            ActivityServices.TabletopMatchLaunchOptions options) {
        Optional<ActivityInstanceState> started = startDirectActivity(level, spec, List.of(player, npc), location, false);
        if (started.isPresent() && options != null) {
            pendingTabletopOptions.put(started.get().getInstanceId(), options);
        }
        return started;
    }

    public Optional<ActivityInstanceState> launchFromInvitation(MinecraftServer server, InvitationRecord inv) {
        Optional<ActivityDefinitionSpec> specOpt = registry.get(inv.getActivityId());
        if (specOpt.isEmpty() || !specOpt.get().enabled()) {
            inv.setState(InvitationState.CANCELED);
            return Optional.empty();
        }
        ActivityDefinitionSpec spec = specOpt.get();
        ActivitiesSavedData data = ActivitiesSavedData.get(server);
        if (data.activities().size() >= ActivitiesConfig.COMMON.maxConcurrentActivities.get()) {
            inv.setState(InvitationState.CANCELED);
            return Optional.empty();
        }

        ServerLevel level = resolveLevel(server, inv.getProposedLocation());
        if (level == null) {
            inv.setState(InvitationState.CANCELED);
            return Optional.empty();
        }

        long now = level.getGameTime();
        ActivityInstanceState inst = new ActivityInstanceState(
                UUID.randomUUID(), spec.id(), inv.getSenderId(), false, spec.persistencePolicy(), now);
        inst.setLocation(inv.getProposedLocation());

        int maxGroup = ActivitiesConfig.COMMON.maxGroupSize.get();
        for (UUID uid : inv.getAcceptedIds()) {
            if (isEntityInActivity(uid)) continue;
            Entity e = findEntityAcrossLevels(server, uid);
            if (!(e instanceof LivingEntity le) || !le.isAlive()) continue;
            boolean npc = !(e instanceof ServerPlayer);
            ParticipantRole role = uid.equals(inv.getSenderId()) ? ParticipantRole.ORGANIZER : ParticipantRole.PARTICIPANT;
            if (!GroupParticipationRules.canJoin(spec, inst, role, maxGroup)) continue;
            inst.putParticipant(new ActivityParticipantRecord(uid, npc, le.getDisplayName().getString(),
                    role, ParticipantState.ACCEPTED, now));
        }

        if (inst.countActiveOrCommittedNonSpectators() < spec.minParticipants()) {
            inv.setState(InvitationState.CANCELED);
            return Optional.empty();
        }

        inv.setState(InvitationState.CONSUMED);
        startInstanceInternal(level, spec, inst, now);
        return Optional.of(inst);
    }

    public Optional<ActivityInstanceState> startDirectActivity(ServerLevel level, ActivityDefinitionSpec spec,
                                                               List<LivingEntity> participants,
                                                               LocationAnchorSnapshot location,
                                                               boolean autonomous) {
        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        if (data.activities().size() >= ActivitiesConfig.COMMON.maxConcurrentActivities.get()) {
            return Optional.empty();
        }
        int effectiveMax = Math.max(spec.minParticipants(),
                Math.min(spec.maxParticipants(), ActivitiesConfig.COMMON.maxGroupSize.get()));
        if (participants.size() < spec.minParticipants() || participants.size() > effectiveMax) {
            return Optional.empty();
        }
        for (LivingEntity le : participants) {
            if (isEntityInActivity(le.getUUID()) || !le.isAlive()) return Optional.empty();
        }

        long now = level.getGameTime();
        LivingEntity org = participants.get(0);
        ActivityInstanceState inst = new ActivityInstanceState(
                UUID.randomUUID(), spec.id(), org.getUUID(), autonomous, spec.persistencePolicy(), now);
        inst.setLocation(location);
        for (int i = 0; i < participants.size(); i++) {
            LivingEntity le = participants.get(i);
            boolean npc = !(le instanceof ServerPlayer);
            ParticipantRole role = i == 0 ? ParticipantRole.ORGANIZER : ParticipantRole.PARTICIPANT;
            inst.putParticipant(new ActivityParticipantRecord(le.getUUID(), npc, le.getDisplayName().getString(),
                    role, ParticipantState.ACCEPTED, now));
        }
        startInstanceInternal(level, spec, inst, now);
        return Optional.of(inst);
    }

    private void startInstanceInternal(ServerLevel level, ActivityDefinitionSpec spec,
                                       ActivityInstanceState inst, long now) {
        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        ActivityLifecycleMachine.transition(inst, ActivityLifecycleState.LOCATION_SELECTED, now);
        ActivityLifecycleMachine.transition(inst, ActivityLifecycleState.PREPARING, now);

        LocationAnchorSnapshot loc = inst.getLocation();
        if (loc != null) {
            locations.markOccupied(level, new BlockPos(loc.x(), loc.y(), loc.z()));
        }

        boolean shouldSit = requiresSeating(spec);
        int seatIdx = 0;
        for (ActivityParticipantRecord pr : inst.getParticipants().values()) {
            entityToActivity.put(pr.getParticipantId(), inst.getInstanceId());
            if (pr.isNpc() && loc != null) {
                BlockPos target = new BlockPos(loc.x(), loc.y(), loc.z());
                float yaw = 0f;
                if (!loc.seatCoords().isEmpty()) {
                    // For tabletop games where the player stands on side 0, seat the villager across on side 1!
                    int pickIdx = (spec.supportsTabletopGame() && loc.seatCoords().size() >= 2 && !inst.isAutonomous())
                            ? 1 : (seatIdx % loc.seatCoords().size());
                    var sc = loc.seatCoords().get(pickIdx);
                    target = new BlockPos(sc.x(), sc.y(), sc.z());
                    yaw = sc.yaw();
                    pr.setAssignedSeatIndex(pickIdx);
                    seatIdx++;
                }
                boolean sitAtTarget = shouldSit && LocationDiscoveryService.isSeatableBlock(level.getBlockState(target));
                npcController.assignNpc(level, pr.getParticipantId(), inst.getInstanceId(), target, sitAtTarget, yaw);
            } else if (!pr.isNpc()) {
                // For tabletop games, require the player to actually be present near the board before first turn/clock starts.
                if (spec.supportsTabletopGame() && loc != null) {
                    Entity pe = level.getEntity(pr.getParticipantId());
                    BlockPos focal = new BlockPos(loc.x(), loc.y(), loc.z());
                    if (pe != null && pe.blockPosition().distSqr(focal) <= 36.0) {
                        pr.setState(ParticipantState.ARRIVED);
                    }
                } else {
                    pr.setState(ParticipantState.ARRIVED);
                }
            }
        }

        ActivityLifecycleMachine.transition(inst, ActivityLifecycleState.TRAVELING, now);
        data.activities().put(inst.getInstanceId(), inst);
        data.setDirty();

        if (consequenceSink != null) {
            consequenceSink.onActivityProposed(level, inst.getInstanceId(), spec.id(), inst.getOrganizerId());
        }
    }

    private void tickInstance(MinecraftServer server, ActivityInstanceState inst, long now) {
        Optional<ActivityDefinitionSpec> specOpt = registry.get(inst.getDefinitionId());
        if (specOpt.isEmpty() || !specOpt.get().enabled()) {
            interruptActivity(server, inst.getInstanceId(), "definition_unavailable");
            return;
        }
        ActivityDefinitionSpec spec = specOpt.get();
        ServerLevel level = resolveLevel(server, inst.getLocation());
        if (level == null) {
            interruptActivity(server, inst.getInstanceId(), "dimension_unavailable");
            return;
        }

        if (inst.getLifecycleState() == ActivityLifecycleState.TRAVELING) {
            // Tick NPC navigation toward location
            BlockPos focal = inst.getLocation() != null
                    ? new BlockPos(inst.getLocation().x(), inst.getLocation().y(), inst.getLocation().z())
                    : BlockPos.ZERO;
            for (ActivityParticipantRecord pr : new ArrayList<>(inst.getParticipants().values())) {
                if (pr.isNpc() && pr.getState().isCommitted()) {
                    ParticipantState beforeState = pr.getState();
                    String err = npcController.tickParticipant(level, inst, pr.getParticipantId(), 0.68, focal,
                            isAttended(level, pr.getParticipantId()));
                    if (err != null) {
                        if ("location_unreachable".equals(err)) {
                            for (UUID pid : inst.activePlayerIds()) {
                                if (level.getEntity(pid) instanceof ServerPlayer sp) {
                                    sp.displayClientMessage(Component.translatable("msg.mcaactivities.villager_path_blocked", pr.getDisplayName()), true);
                                }
                            }
                        }
                        withdrawParticipant(server, inst.getInstanceId(), pr.getParticipantId(), err);
                    } else if (beforeState != ParticipantState.ARRIVED && pr.getState() == ParticipantState.ARRIVED) {
                        if (spec.supportsTabletopGame()) {
                            Entity npcEnt = level.getEntity(pr.getParticipantId());
                            for (UUID pid : inst.activePlayerIds()) {
                                if (npcEnt != null && level.getEntity(pid) instanceof ServerPlayer sp) {
                                    McaCompat.sayToPlayer(npcEnt, sp, Component.translatable("dialogue.mcaactivities.game.arrived"));
                                }
                            }
                        }
                        if (consequenceSink != null) {
                            consequenceSink.onParticipantArrived(level, inst, pr.getParticipantId());
                        }
                    }
                } else if (!pr.isNpc()) {
                    Entity pe = level.getEntity(pr.getParticipantId());
                    double arrivalRadiusSq = spec.supportsTabletopGame() ? 36.0 : 100.0;
                    if (!(pe instanceof ServerPlayer sp) || !sp.isAlive()) {
                        withdrawParticipant(server, inst.getInstanceId(), pr.getParticipantId(), "player_unavailable");
                    } else if (sp.blockPosition().distSqr(focal) <= arrivalRadiusSq) {
                        pr.setState(ParticipantState.ARRIVED);
                    }
                }
            }

            if (inst.getLifecycleState() == ActivityLifecycleState.CLOSED) return;
            boolean ready = spec.supportsTabletopGame()
                    ? inst.countArrivedOrActiveNonSpectators() >= spec.minParticipants()
                    : (GroupParticipationRules.canStartWithArrivals(spec, inst)
                    || (now - inst.getCreatedTick() > 400L && inst.countArrivedOrActiveNonSpectators() >= spec.minParticipants()));
            if (ready) {
                initiateActivePhase(level, spec, inst, now);
            } else if (now - inst.getCreatedTick() > 1200L) {
                interruptActivity(server, inst.getInstanceId(), "assembly_timeout");
            }
        } else if (inst.getLifecycleState() == ActivityLifecycleState.ACTIVE) {
            tickActivePhase(server, level, spec, inst, now);
        }
    }

    private void initiateActivePhase(ServerLevel level, ActivityDefinitionSpec spec,
                                     ActivityInstanceState inst, long now) {
        ActivityLifecycleMachine.transition(inst, ActivityLifecycleState.INITIATING, now);
        ActivityLifecycleMachine.transition(inst, ActivityLifecycleState.ACTIVE, now);

        for (ActivityParticipantRecord pr : inst.getParticipants().values()) {
            if (pr.getState().isCommitted()) {
                pr.setState(ParticipantState.ACTIVE);
            }
            if (pr.isNpc()) {
                if (spec.id().equals("mcaactivities:fishing_together")) {
                    Entity npcEntity = level.getEntity(pr.getParticipantId());
                    if (!(npcEntity instanceof LivingEntity le && InvitationManager.isFishingEquipment(le.getMainHandItem()))) {
                        npcController.equipTemporaryProp(level, pr.getParticipantId(), new ItemStack(Items.FISHING_ROD));
                    }
                } else if (spec.id().equals("mcaactivities:share_meal") || spec.id().equals("mcaactivities:picnic")) {
                    npcController.equipTemporaryProp(level, pr.getParticipantId(), new ItemStack(Items.BREAD));
                }
            }
        }

        // Launch tabletop match if this activity wraps a tabletop game — handle failed creation explicitly!
        if (spec.supportsTabletopGame() && gameStarter != null && inst.getGameMatchId() == null) {
            BlockPos boardPos = inst.getLocation() != null
                    ? new BlockPos(inst.getLocation().x(), inst.getLocation().y(), inst.getLocation().z())
                    : null;
            ActivityServices.TabletopMatchLaunchOptions opts = pendingTabletopOptions.remove(inst.getInstanceId());
            Optional<UUID> startedMatch = gameStarter.startMatchForActivity(level, spec, inst, boardPos, opts);
            if (startedMatch.isEmpty()) {
                for (UUID pid : inst.activePlayerIds()) {
                    if (level.getEntity(pid) instanceof ServerPlayer sp) {
                        sp.displayClientMessage(Component.translatable("msg.mcaactivities.match_start_failed"), true);
                    }
                }
                cancelActivity(level.getServer(), inst.getInstanceId(), "match_start_failed");
                return;
            }
            inst.setGameMatchId(startedMatch.get());
        }

        // Notify nearby players gently
        for (UUID pid : inst.activePlayerIds()) {
            Entity e = level.getEntity(pid);
            if (e instanceof ServerPlayer sp) {
                String locName = inst.getLocation() != null ? inst.getLocation().displayName() : "Nearby";
                sp.displayClientMessage(Component.translatable("msg.mcaactivities.activity_started",
                        Component.translatable(spec.titleKey()), locName), true);
            }
        }
        if (consequenceSink != null) consequenceSink.onActivityStarted(level, inst);
        ActivitiesSavedData.get(level.getServer()).setDirty();
    }

    private void tickActivePhase(MinecraftServer server, ServerLevel level, ActivityDefinitionSpec spec,
                                 ActivityInstanceState inst, long now) {
        LocationAnchorSnapshot loc = inst.getLocation();
        BlockPos anchor = loc != null ? new BlockPos(loc.x(), loc.y(), loc.z()) : BlockPos.ZERO;

        if (!level.isLoaded(anchor)) {
            interruptActivity(server, inst.getInstanceId(), "chunk_unloaded");
            return;
        }
        if (!LocationDiscoveryService.isSafeSpot(level, anchor)) {
            interruptActivity(server, inst.getInstanceId(), "location_unsafe");
            return;
        }

        // Dynamic walk waypoint updates for take_a_walk
        if (spec.id().equals("mcaactivities:take_a_walk") && now % 160L == 0L) {
            advanceWalkWaypoints(level, inst, anchor);
        }

        // Tick participants & emergency checks
        for (ActivityParticipantRecord pr : new ArrayList<>(inst.getParticipants().values())) {
            if (!pr.getState().isCommitted()) continue;
            pr.addActiveTicks(1);
            if (pr.isNpc()) {
                double speed = spec.id().equals("mcaactivities:take_a_walk") ? 0.55 : 0.65;
                String err = npcController.tickParticipant(level, inst, pr.getParticipantId(), speed, anchor,
                        isAttended(level, pr.getParticipantId()));
                if (err != null) {
                    withdrawParticipant(server, inst.getInstanceId(), pr.getParticipantId(), err);
                }
            } else {
                Entity pe = level.getEntity(pr.getParticipantId());
                if (!(pe instanceof ServerPlayer sp) || !sp.isAlive() || sp.hurtTime > 0) {
                    awayGraceStartTick.remove(pr.getParticipantId());
                    withdrawParticipant(server, inst.getInstanceId(), pr.getParticipantId(), "player_left_or_hurt");
                } else if (!spec.id().equals("mcaactivities:take_a_walk")) {
                    double maxDistSq = spec.supportsTabletopGame() ? 256.0 : 1024.0;
                    if (sp.blockPosition().distSqr(anchor) > maxDistSq) {
                        long awaySince = awayGraceStartTick.computeIfAbsent(pr.getParticipantId(), k -> now);
                        long grace = spec.supportsTabletopGame()
                                ? Math.min(400L, ActivitiesConfig.COMMON.recoveryGraceTicks.get())
                                : 40L;
                        if (now - awaySince >= grace) {
                            awayGraceStartTick.remove(pr.getParticipantId());
                            withdrawParticipant(server, inst.getInstanceId(), pr.getParticipantId(), "player_walked_away");
                        }
                    } else {
                        awayGraceStartTick.remove(pr.getParticipantId());
                    }
                }
            }
        }
        if (inst.getLifecycleState() == ActivityLifecycleState.CLOSED) return;

        // Ambient activity-specific flavor every 100-240 ticks
        if (now % 200L == 0L) {
            tickActivityBehavior(level, spec, inst, anchor, now);
        }

        // Restrained HUD sync every 20 ticks for players
        if (now % 20L == 0L) {
            syncHudToPlayers(level, spec, inst);
        }

        // Natural completion when non-tabletop expected duration ends
        if (!spec.supportsTabletopGame() && inst.getStartedTick() >= 0L
                && now - inst.getStartedTick() >= spec.expectedDurationTicks()) {
            completeActivity(server, inst.getInstanceId());
        } else if (inst.getStartedTick() >= 0L && now - inst.getStartedTick() >= spec.maxDurationTicks()) {
            completeActivity(server, inst.getInstanceId());
        }
    }

    private void tickActivityBehavior(ServerLevel level, ActivityDefinitionSpec spec,
                                      ActivityInstanceState inst, BlockPos anchor, long now) {
        String id = spec.id();
        boolean quiet = id.equals("mcaactivities:quiet_companionship") || id.equals("mcaactivities:scenic_relaxation");

        if (id.equals("mcaactivities:fishing_together")) {
            tickNpcRecreationalFishing(level, inst, anchor, now);
        } else if (id.equals("mcaactivities:storytelling") || id.equals("mcaactivities:campfire_gathering")) {
            if (rng.nextDouble() < 0.55) {
                deliverStorySnippet(level, inst);
            }
        }

        if (!quiet && rng.nextDouble() < 0.35 && ecosystem != null) {
            List<UUID> npcs = inst.activeNpcIds();
            List<UUID> players = inst.activePlayerIds();
            if (!npcs.isEmpty() && !players.isEmpty()) {
                Entity npc = level.getEntity(npcs.get(rng.nextInt(npcs.size())));
                Entity pl = level.getEntity(players.get(0));
                if (npc != null && pl instanceof ServerPlayer sp) {
                    String situation = switch (id) {
                        case "mcaactivities:fishing_together" -> "fishing";
                        case "mcaactivities:share_meal", "mcaactivities:picnic" -> "meal";
                        case "mcaactivities:take_a_walk" -> "walk";
                        case "mcaactivities:tavern_gathering" -> "tavern";
                        default -> "quiet";
                    };
                    String personality = McaCompat.getPersonalityName(npc);
                    String relBand = computeRelationshipBand(level, npc, sp);
                    Optional<String> lineKey = ecosystem.getDialogueSelector().pick(situation, personality, relBand, false, rng);
                    if (lineKey.isPresent()) {
                        McaCompat.sayToPlayer(npc, sp, Component.translatable(lineKey.get()));
                    }
                }
            }
        }
    }

    private static String computeRelationshipBand(ServerLevel level, Entity npc, ServerPlayer player) {
        if (McaCompat.isRomanticOrSpouse(npc, player)) return "romantic";
        if (McaCompat.areFamily(level, npc.getUUID(), player.getUUID())) return "family";
        if (McaCompat.getHearts(npc, player) >= 40) return "friend";
        return "acquaintance";
    }

    private void advanceWalkWaypoints(ServerLevel level, ActivityInstanceState inst, BlockPos origin) {
        List<UUID> players = inst.activePlayerIds();
        BlockPos anchor = origin;
        if (!players.isEmpty()) {
            Entity pe = level.getEntity(players.get(0));
            if (pe != null) anchor = pe.blockPosition();
        } else {
            double angle = (inst.getProgress().getOrDefault("walk_step", 0.0) + 1.0) * 1.1;
            inst.getProgress().put("walk_step", angle);
            int dx = (int) Math.round(Math.cos(angle) * 8.0);
            int dz = (int) Math.round(Math.sin(angle) * 8.0);
            BlockPos cand = origin.offset(dx, 0, dz);
            if (level.isLoaded(cand) && LocationDiscoveryService.isSafeSpot(level, cand)) {
                anchor = cand;
            }
        }
        for (UUID npcId : inst.activeNpcIds()) {
            npcController.updateTargetPos(npcId, anchor, false, 0f);
        }
    }

    private void tickNpcRecreationalFishing(ServerLevel level, ActivityInstanceState inst, BlockPos anchor, long now) {
        if (!ActivitiesConfig.COMMON.enableNpcRecreationalFishingDrops.get()) return;
        int capPerHour = ActivitiesConfig.COMMON.maxNpcFishingCatchesPerHour.get();
        if (capPerHour <= 0) return;

        long hourBucket = now / 72000L;
        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        for (UUID npcId : inst.activeNpcIds()) {
            if (rng.nextDouble() > 0.25) continue;
            long[] bucket = data.npcFishingWindow().computeIfAbsent(npcId, k -> new long[]{hourBucket, 0L});
            if (bucket[0] != hourBucket) {
                bucket[0] = hourBucket;
                bucket[1] = 0L;
            }
            if (bucket[1] >= capPerHour) continue;

            Entity e = level.getEntity(npcId);
            if (!(e instanceof LivingEntity le)) continue;
            LootTable table = level.getServer().reloadableRegistries()
                    .getLootTable(ResourceKey.create(Registries.LOOT_TABLE,
                            ResourceLocation.fromNamespaceAndPath("mcaactivities", "gameplay/npc_recreational_fishing")));
            LootParams params = new LootParams.Builder(level)
                    .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(anchor))
                    .withParameter(LootContextParams.TOOL, new ItemStack(Items.FISHING_ROD))
                    .create(LootContextParamSets.FISHING);
            List<ItemStack> drops = table.getRandomItems(params);
            for (ItemStack drop : drops) {
                if (!drop.isEmpty()) {
                    level.addFreshEntity(new ItemEntity(level, le.getX(), le.getY() + 0.5, le.getZ(), drop));
                }
            }
            bucket[1]++;
            data.setDirty();
            for (UUID pid : inst.activePlayerIds()) {
                if (level.getEntity(pid) instanceof ServerPlayer sp) {
                    sp.displayClientMessage(Component.translatable("msg.mcaactivities.fishing_caught", le.getDisplayName()), true);
                }
            }
        }
    }

    private void deliverStorySnippet(ServerLevel level, ActivityInstanceState inst) {
        if (ecosystem == null) return;
        List<StoryEntry> stories = ecosystem.getStories();
        if (stories.isEmpty()) return;
        List<UUID> npcs = inst.activeNpcIds();
        List<UUID> players = inst.activePlayerIds();
        if (npcs.isEmpty() || players.isEmpty()) return;

        Entity speaker = level.getEntity(npcs.get(rng.nextInt(npcs.size())));
        Entity listener = level.getEntity(players.get(0));
        if (speaker == null || !(listener instanceof ServerPlayer sp)) return;

        // Only recall real verified history if an actual experience exists! Never fabricate!
        if (ecosystem.hasHistoricalMemory(level, speaker.getUUID(), sp.getUUID()) && rng.nextDouble() < 0.3) {
            String locName = inst.getLocation() != null ? inst.getLocation().displayName() : "this village";
            McaCompat.sayToPlayer(speaker, sp, Component.translatable("story.mcaactivities.historical.shared_evening", locName));
            return;
        }
        StoryEntry entry = stories.get(rng.nextInt(stories.size()));
        if (!entry.lineKeys().isEmpty()) {
            String key = entry.lineKeys().get(rng.nextInt(entry.lineKeys().size()));
            McaCompat.sayToPlayer(speaker, sp, Component.translatable(key));
        }
    }

    /**
     * Server-authoritative transactional 1-food offering for Share a Meal / Picnic.
     * Prevents item duplication and clearly distinguishes offered food from held items.
     */
    public boolean offerMealFood(ServerPlayer player) {
        Optional<ActivityInstanceState> opt = getActivityForEntity(player.server, player.getUUID());
        if (opt.isEmpty()) return false;
        ActivityInstanceState inst = opt.get();
        if (!isMealActivityId(inst.getDefinitionId())) {
            return false;
        }

        ItemStack held = player.getMainHandItem();
        if (held.isEmpty() || !held.has(net.minecraft.core.component.DataComponents.FOOD)) return false;
        List<UUID> npcs = inst.activeNpcIds();
        if (npcs.isEmpty()) return false;

        ServerLevel level = player.serverLevel();
        Entity target = level.getEntity(npcs.get(0));
        if (!(target instanceof LivingEntity npc) || !npc.isAlive()) return false;

        ItemStack offered = held.copyWithCount(1);
        if (!player.getAbilities().instabuild) {
            held.shrink(1);
        }

        level.playSound(null, npc.blockPosition(), SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL, 0.8f, 1.0f);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, npc.getX(), npc.getY() + 1.5, npc.getZ(), 5, 0.3, 0.3, 0.3, 0.02);
        ActivityParticipantRecord pr = inst.getParticipant(player.getUUID());
        if (pr != null) pr.addContribution(1.0);
        McaCompat.sayToPlayer(npc, player, Component.translatable("dialogue.mcaactivities.active.meal.1"));
        player.displayClientMessage(Component.translatable("msg.mcaactivities.meal_offered",
                offered.getHoverName(), npc.getDisplayName()), true);
        return true;
    }

    public void onPlayerFished(ServerPlayer player) {
        getActivityForEntity(player.server, player.getUUID()).ifPresent(inst -> {
            if (inst.getDefinitionId().equals("mcaactivities:fishing_together")) {
                ActivityParticipantRecord pr = inst.getParticipant(player.getUUID());
                if (pr != null) pr.addContribution(1.0);
            }
        });
    }

    public boolean tryJoinNearbyAutonomousActivity(ServerPlayer player) {
        if (isEntityInActivity(player.getUUID())) return false;
        ServerLevel level = player.serverLevel();
        for (ActivityInstanceState inst : activeInstances(player.server)) {
            if (inst.getLocation() == null || !inst.getLocation().dimensionId().equals(level.dimension().location().toString())) {
                continue;
            }
            BlockPos anchor = new BlockPos(inst.getLocation().x(), inst.getLocation().y(), inst.getLocation().z());
            if (player.blockPosition().distSqr(anchor) > 100.0) continue;
            Optional<ActivityDefinitionSpec> specOpt = registry.get(inst.getDefinitionId());
            if (specOpt.isEmpty()) continue;
            ActivityDefinitionSpec spec = specOpt.get();
            if (!GroupParticipationRules.canJoin(spec, inst, ParticipantRole.PARTICIPANT,
                    ActivitiesConfig.COMMON.maxGroupSize.get())) continue;

            inst.putParticipant(new ActivityParticipantRecord(
                    player.getUUID(), false, player.getName().getString(),
                    ParticipantRole.PARTICIPANT, ParticipantState.ACTIVE, level.getGameTime()));
            entityToActivity.put(player.getUUID(), inst.getInstanceId());
            if (consequenceSink != null) {
                consequenceSink.onParticipantJoined(level, inst, player.getUUID(), false);
            }
            syncHudToPlayers(level, spec, inst);
            return true;
        }
        return false;
    }

    public void leaveOrWithdrawPlayer(ServerPlayer player, String reason) {
        Optional<ActivityInstanceState> opt = getActivityForEntity(player.server, player.getUUID());
        if (opt.isEmpty()) return;
        withdrawParticipant(player.server, opt.get().getInstanceId(), player.getUUID(), reason);
        ActivitiesNetwork.sendToPlayer(player, new S2CActivityHudSyncPacket(false, "", "", "", "", 0, false, ""));
    }

    public void withdrawParticipant(MinecraftServer server, UUID instanceId, UUID participantId, String reason) {
        ActivitiesSavedData data = ActivitiesSavedData.get(server);
        ActivityInstanceState inst = data.activities().get(instanceId);
        if (inst == null || inst.getLifecycleState() == ActivityLifecycleState.CLOSED) return;

        ServerLevel level = resolveLevel(server, inst.getLocation());
        ActivityParticipantRecord pr = inst.getParticipant(participantId);
        if (pr != null) {
            pr.setState(ParticipantState.WITHDRAWN);
        }
        entityToActivity.remove(participantId);
        if (level != null) {
            if (pr != null && pr.isNpc()) {
                npcController.releaseNpc(level, participantId);
            } else if (level.getEntity(participantId) instanceof ServerPlayer sp) {
                seating.standUp(sp);
                ActivitiesNetwork.sendToPlayer(sp, new S2CActivityHudSyncPacket(false, "", "", "", "", 0, false, ""));
            }
            if (consequenceSink != null) {
                consequenceSink.onParticipantWithdrew(level, inst, participantId, reason);
            }
        }

        Optional<ActivityDefinitionSpec> specOpt = registry.get(inst.getDefinitionId());
        boolean survives = specOpt.map(s -> GroupParticipationRules.survivesDeparture(s, inst)).orElse(false);
        if (!survives) {
            if ("hostile_threat_nearby".equals(reason) || "emergency_condition".equals(reason)) {
                interruptActivity(server, instanceId, reason);
            } else {
                finishAndClose(server, inst, ActivityOutcome.WITHDRAWN, reason);
            }
        } else {
            data.setDirty();
        }
    }

    public void completeActivity(MinecraftServer server, UUID instanceId) {
        ActivitiesSavedData data = ActivitiesSavedData.get(server);
        ActivityInstanceState inst = data.activities().get(instanceId);
        if (inst == null) return;
        finishAndClose(server, inst, ActivityOutcome.COMPLETED, "");
    }

    public void interruptActivity(MinecraftServer server, UUID instanceId, String reason) {
        ActivitiesSavedData data = ActivitiesSavedData.get(server);
        ActivityInstanceState inst = data.activities().get(instanceId);
        if (inst == null) return;
        finishAndClose(server, inst, ActivityOutcome.INTERRUPTED, reason);
    }

    public void cancelActivity(MinecraftServer server, UUID instanceId, String reason) {
        ActivitiesSavedData data = ActivitiesSavedData.get(server);
        ActivityInstanceState inst = data.activities().get(instanceId);
        if (inst == null) return;
        finishAndClose(server, inst, ActivityOutcome.CANCELED, reason);
    }

    private void finishAndClose(MinecraftServer server, ActivityInstanceState inst,
                                ActivityOutcome outcome, String reason) {
        if (inst.getLifecycleState() == ActivityLifecycleState.CLOSED) return;
        ServerLevel level = resolveLevel(server, inst.getLocation());
        long now = level != null ? level.getGameTime() : 0L;

        ActivityLifecycleMachine.finish(inst, outcome, reason, now);

        if (level != null) {
            Optional<ActivityDefinitionSpec> specOpt = registry.get(inst.getDefinitionId());
            if (specOpt.isPresent() && consequenceSink != null
                    && ActivityLifecycleMachine.markConsequencesAppliedIdempotent(inst, now)) {
                consequenceSink.applyOutcomeConsequences(level, specOpt.get(), inst);
            }
            if (inst.getGameMatchId() != null && gameStarter != null && outcome != ActivityOutcome.COMPLETED) {
                gameStarter.abandonMatchForActivity(level, inst.getGameMatchId(), reason);
            }
            for (ActivityParticipantRecord pr : inst.getParticipants().values()) {
                entityToActivity.remove(pr.getParticipantId());
                if (pr.isNpc()) {
                    npcController.releaseNpc(level, pr.getParticipantId());
                } else if (level.getEntity(pr.getParticipantId()) instanceof ServerPlayer sp) {
                    seating.standUp(sp);
                    ActivitiesNetwork.sendToPlayer(sp, new S2CActivityHudSyncPacket(false, "", "", "", "", 0, false, ""));
                    if (outcome == ActivityOutcome.COMPLETED && specOpt.isPresent()) {
                        sp.displayClientMessage(Component.translatable("msg.mcaactivities.activity_completed",
                                Component.translatable(specOpt.get().titleKey())), true);
                    } else if (outcome == ActivityOutcome.INTERRUPTED && specOpt.isPresent()) {
                        sp.displayClientMessage(Component.translatable("msg.mcaactivities.activity_interrupted",
                                Component.translatable(specOpt.get().titleKey()), reason), true);
                    }
                }
            }
            if (outcome == ActivityOutcome.CANCELED && consequenceSink != null) {
                consequenceSink.onActivityCanceled(level, inst, reason);
            }
        }

        if (inst.getLocation() != null) {
            BlockPos anchorPos = new BlockPos(inst.getLocation().x(), inst.getLocation().y(), inst.getLocation().z());
            if (level != null) locations.releaseOccupied(level, anchorPos);
            else locations.releaseOccupied(anchorPos);
        }
        pendingTabletopOptions.remove(inst.getInstanceId());
        for (UUID pid : inst.getParticipants().keySet()) {
            awayGraceStartTick.remove(pid);
        }
        ActivityLifecycleMachine.close(inst, now);
        ActivitiesSavedData data = ActivitiesSavedData.get(server);
        data.activities().remove(inst.getInstanceId());
        data.setDirty();
    }

    private void syncHudToPlayers(ServerLevel level, ActivityDefinitionSpec spec, ActivityInstanceState inst) {
        boolean quiet = spec.id().equals("mcaactivities:quiet_companionship")
                || spec.id().equals("mcaactivities:scenic_relaxation")
                || spec.id().equals("mcaactivities:sit_together");
        String locName = inst.getLocation() != null ? inst.getLocation().displayName() : "Nearby";
        int count = inst.countArrivedOrActiveNonSpectators();
        for (UUID pid : inst.activePlayerIds()) {
            if (level.getEntity(pid) instanceof ServerPlayer sp) {
                ActivitiesNetwork.sendToPlayer(sp, new S2CActivityHudSyncPacket(
                        true, spec.id(), spec.titleKey(), inst.getLifecycleState().name(),
                        locName, count, quiet, ""));
            }
        }
    }

    private boolean isAttended(ServerLevel level, UUID npcId) {
        return McaCompat.isInteractingWithAnyPlayer(level.getEntity(npcId))
                || (ecosystem != null && ecosystem.isInActiveConversation(npcId));
    }

    private static boolean requiresSeating(ActivityDefinitionSpec spec) {
        return spec.id().equals("mcaactivities:sit_together")
                || spec.id().equals("mcaactivities:share_meal")
                || spec.id().equals("mcaactivities:quiet_companionship")
                || spec.id().equals("mcaactivities:picnic")
                || spec.id().equals("mcaactivities:campfire_gathering")
                || spec.id().equals("mcaactivities:tavern_gathering")
                || spec.id().equals("mcaactivities:storytelling")
                || spec.id().equals("mcaactivities:family_gathering")
                || spec.supportsTabletopGame();
    }

    public static ServerLevel resolveLevel(MinecraftServer server, LocationAnchorSnapshot loc) {
        if (server == null) return null;
        if (loc == null || loc.dimensionId() == null || loc.dimensionId().isBlank()) return server.overworld();
        ResourceLocation rl = ResourceLocation.tryParse(loc.dimensionId());
        if (rl == null) return null;
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, rl));
    }

    private static Entity findEntityAcrossLevels(MinecraftServer server, UUID id) {
        for (ServerLevel lvl : server.getAllLevels()) {
            Entity e = lvl.getEntity(id);
            if (e != null) return e;
        }
        return null;
    }
}
