package dev.otectus.mcaactivities.autonomy;

import dev.otectus.mcaactivities.ai.ActivityNpcController;
import dev.otectus.mcaactivities.activity.ActivityManager;
import dev.otectus.mcaactivities.activity.ActivityRegistryImpl;
import dev.otectus.mcaactivities.activity.ActivityServices;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;
import dev.otectus.mcaactivities.core.lifecycle.ActivityInstanceState;
import dev.otectus.mcaactivities.core.lifecycle.GroupParticipationRules;
import dev.otectus.mcaactivities.core.lifecycle.LocationAnchorSnapshot;
import dev.otectus.mcaactivities.core.lifecycle.NpcPreferenceProfile;
import dev.otectus.mcaactivities.core.lifecycle.ParticipantMode;
import dev.otectus.mcaactivities.core.scheduling.OffscreenAbstractSimulator;
import dev.otectus.mcaactivities.core.scheduling.PerformanceMetricsCollector;
import dev.otectus.mcaactivities.location.LocationDiscoveryService;
import dev.otectus.mcaactivities.persistence.ActivitiesSavedData;
import dev.otectus.mcaactivities.preference.PreferenceManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * Bounded, low-overhead scheduler enabling NPCs to socialize and play games independently
 * of the player without interfering with work, sleep, combat, or settlement crises.
 */
public final class AutonomousRecreationScheduler {
    private final ActivityRegistryImpl registry;
    private final ActivityManager activityManager;
    private final LocationDiscoveryService locations;
    private final PreferenceManager preferences;
    private final PerformanceMetricsCollector metrics;
    private final Random rng = new Random();
    private ActivityServices.EcosystemView ecosystem;

    public AutonomousRecreationScheduler(ActivityRegistryImpl registry,
                                         ActivityManager activityManager,
                                         LocationDiscoveryService locations,
                                         PreferenceManager preferences,
                                         PerformanceMetricsCollector metrics) {
        this.registry = registry;
        this.activityManager = activityManager;
        this.locations = locations;
        this.preferences = preferences;
        this.metrics = metrics;
    }

    public void setEcosystem(ActivityServices.EcosystemView ecosystem) {
        this.ecosystem = ecosystem;
    }

    public void tick(MinecraftServer server) {
        if (!ActivitiesConfig.COMMON.enableAutonomousNpcRecreation.get()) return;
        ServerLevel overworld = server.overworld();
        long now = overworld.getGameTime();
        long interval = ActivitiesConfig.COMMON.schedulerIntervalTicks.get();
        if (now % interval != 0L) return;

        long t0 = System.nanoTime();
        ActivitiesSavedData data = ActivitiesSavedData.get(server);
        if (data.activities().size() >= ActivitiesConfig.COMMON.maxConcurrentActivities.get()) {
            metrics.recordSchedulerRun(System.nanoTime() - t0);
            return;
        }

        // Schedule across ALL loaded dimensions with players or loaded dimension-scoped markers (MA-009)
        boolean scheduledAny = false;
        for (ServerLevel level : server.getAllLevels()) {
            long dayTime = level.getDayTime() % 24000L;
            if (dayTime >= 15500L && dayTime <= 22800L) {
                continue;
            }
            String dimId = level.dimension().location().toString();
            List<BlockPos> anchors = new ArrayList<>();
            for (var p : level.players()) {
                anchors.add(p.blockPosition());
            }
            if (anchors.isEmpty() && !data.markers().isEmpty()) {
                for (var marker : data.markers().values()) {
                    if (!dimId.equals(marker.dimensionId())) continue;
                    BlockPos mp = new BlockPos(marker.x(), marker.y(), marker.z());
                    if (level.isLoaded(mp)) {
                        anchors.add(mp);
                        break;
                    }
                }
            }
            for (BlockPos anchor : anchors) {
                if (tryScheduleAroundAnchor(level, anchor, now)) {
                    scheduledAny = true;
                    break; // One new autonomous gathering per staggered interval keeps load silky smooth
                }
            }
            if (scheduledAny) break;
        }

        // Optional lightweight abstract off-screen social updates (zero chunk loading, zero fake items)
        if (ActivitiesConfig.COMMON.enableOffscreenAbstractSimulation.get() && now % (interval * 5L) == 0L) {
            runOffscreenAbstractTick(overworld, data, now);
        }

        metrics.recordSchedulerRun(System.nanoTime() - t0);
    }

    private boolean tryScheduleAroundAnchor(ServerLevel level, BlockPos anchor, long now) {
        if (ecosystem != null && ecosystem.isSettlementInCrisis(level, anchor)) {
            return false;
        }
        List<LivingEntity> nearby = McaCompat.getNearbyVillageResidents(level, anchor, 40.0);
        if (nearby.size() < 2) return false;

        String settlementId = McaCompat.findNearestVillage(level, anchor, 48).map(v -> "mca:" + v.id()).orElse("local");
        int activeInSettlement = 0;
        int activeAutoNpcs = 0;
        for (ActivityInstanceState act : activityManager.activeInstances(level.getServer())) {
            if (act.getLocation() != null && settlementId.equals(act.getLocation().settlementId())) {
                activeInSettlement++;
                if (act.isAutonomous()) {
                    activeAutoNpcs += act.activeNpcIds().size();
                }
            }
        }
        if (!GroupParticipationRules.allowsAutonomousSettlementActivity(
                activeInSettlement,
                ActivitiesConfig.COMMON.maxActivitiesPerSettlement.get(),
                activeAutoNpcs,
                nearby.size(),
                ActivitiesConfig.COMMON.maxAutonomousPopulationFraction.get())) {
            return false;
        }

        List<LivingEntity> freeNpcs = new ArrayList<>();
        for (LivingEntity npc : nearby) {
            if (isAutonomousCandidate(level, npc)) {
                freeNpcs.add(npc);
            }
        }
        if (freeNpcs.size() < 2) return false;

        LivingEntity organizer = freeNpcs.get(rng.nextInt(freeNpcs.size()));
        NpcPreferenceProfile orgProf = preferences.getOrCreate(level, organizer);
        List<ActivityDefinitionSpec> eligible = new ArrayList<>();
        for (ActivityDefinitionSpec spec : registry.all()) {
            if (!spec.enabled() || !spec.autonomousEligible() || !spec.supportsMode(ParticipantMode.NPC_AUTONOMOUS)) continue;
            if (spec.supportsTabletopGame() && !ActivitiesConfig.COMMON.enableAutonomousNpcGames.get()) continue;
            if (!spec.isPreferredTime(level.getDayTime())) continue;
            boolean sheltered = !level.canSeeSky(organizer.blockPosition().above());
            if (!spec.weatherRequirement().matches(level.isRaining(), level.isThundering(), sheltered)) continue;
            if (orgProf.scoreActivity(spec) >= 0.48) eligible.add(spec);
        }
        if (eligible.isEmpty()) return false;

        ActivityDefinitionSpec chosen = eligible.get(rng.nextInt(eligible.size()));
        Optional<LocationAnchorSnapshot> locOpt = locations.findBestLocation(
                level, organizer.blockPosition(), chosen.preferredLocationTypes(), 0);
        if (locOpt.isEmpty()) return false;

        // Autonomous villager-vs-villager tabletop games ONLY use idle, empty boards at allowed venues!
        if (chosen.supportsTabletopGame() && !dev.otectus.mcaactivities.core.game.TabletopGameId.TAVERN_DICE.equals(chosen.tabletopGameId())) {
            BlockPos boardPos = new BlockPos(locOpt.get().x(), locOpt.get().y(), locOpt.get().z());
            if (!locations.isAllowedAutonomousBoardVenue(level, boardPos)) {
                return false;
            }
            net.minecraft.resources.ResourceLocation gameRl = net.minecraft.resources.ResourceLocation.parse(chosen.tabletopGameId());
            for (var bridge : locations.boardBridges()) {
                var detected = bridge.detectBoardGame(level, boardPos);
                if (detected.isPresent() && detected.get().equals(gameRl)) {
                    Optional<String> stateOpt = bridge.readBoardState(level, boardPos, gameRl);
                    if (stateOpt.isPresent() && !isIdleEmptyAutonomousBoard(chosen.tabletopGameId(), stateOpt.get())) {
                        return false; // Never claim a decorative/unfinished/custom board!
                    }
                    break;
                }
            }
        }

        List<LivingEntity> group = new ArrayList<>();
        group.add(organizer);
        int effectiveMax = Math.max(chosen.minParticipants(),
                Math.min(chosen.maxParticipants(), ActivitiesConfig.COMMON.maxGroupSize.get()));
        int desiredSize = Math.min(effectiveMax, Math.max(chosen.minParticipants(), orgProf.getPreferredGroupSize()));
        // Prefer villagers with varied interests/skills for tabletop games
        List<LivingEntity> orderedCandidates = new ArrayList<>(freeNpcs);
        if (chosen.supportsTabletopGame()) {
            orderedCandidates.sort((a, b) -> {
                double sa = preferences.getOrCreate(level, a).scoreActivity(chosen);
                double sb = preferences.getOrCreate(level, b).scoreActivity(chosen);
                return Double.compare(sb, sa);
            });
        }
        for (LivingEntity cand : orderedCandidates) {
            if (group.size() >= desiredSize) break;
            if (cand.getUUID().equals(organizer.getUUID())) continue;
            if (!chosen.ageEligibility().isEligible(McaCompat.getAgeGroup(cand))) continue;
            if (chosen.id().equals("mcaactivities:family_gathering")
                    && !McaCompat.areFamily(level, organizer.getUUID(), cand.getUUID())) continue;
            group.add(cand);
        }
        if (group.size() < chosen.minParticipants()) return false;

        return activityManager.startDirectActivity(level, chosen, group, locOpt.get(), true).isPresent();
    }

    private static boolean isIdleEmptyAutonomousBoard(String gameId, String state) {
        if (state == null || state.isBlank()) return true;
        if (dev.otectus.mcaactivities.core.game.TabletopGameId.CHESS.equals(gameId)) {
            return dev.otectus.mcaactivities.game.TabletopGameManager.boardStatesEquivalent(
                    gameId, state, dev.otectus.mcaactivities.core.game.chess.ChessPosition.START_FEN);
        }
        if (dev.otectus.mcaactivities.core.game.TabletopGameId.CONNECT_FOUR.equals(gameId)) {
            return dev.otectus.mcaactivities.core.game.ttc.ConnectFourMatchState.EMPTY_TTC_GAME.equals(state);
        }
        if (dev.otectus.mcaactivities.core.game.TabletopGameId.TIC_TAC_TOE.equals(gameId)) {
            return dev.otectus.mcaactivities.core.game.ttc.TicTacToeMatchState.EMPTY_TTC_GAME.equals(state);
        }
        return true;
    }

    private boolean isAutonomousCandidate(ServerLevel level, LivingEntity npc) {
        if (!npc.isAlive() || npc.hurtTime > 0 || npc.isSleeping()) return false;
        if (activityManager.isEntityInActivity(npc.getUUID())) return false;
        if (ActivityNpcController.isPreemptedByHigherPriorityLease(npc)) return false;
        if (McaCompat.isPanickingOrGrieving(npc) || McaCompat.hasChoreOrFollowOrStay(npc)
                || McaCompat.isInteractingWithAnyPlayer(npc) || ActivityNpcController.isHeadedHome(npc)) {
            return false;
        }
        var overhaul = dev.otectus.mcaactivities.ai.overhaul.VillagerOverhaulManager.active();
        if (overhaul != null && !overhaul.permitsRecreation(npc)) {
            return false;
        }
        if (ecosystem != null && (ecosystem.isInActiveConversation(npc.getUUID())
                || ecosystem.isInDangerOrRestrained(level, npc.getUUID())
                || ecosystem.isBusyInExternalSystem(level, npc)
                || !ecosystem.maySocialize(npc, null))) {
            return false;
        }
        return level.getEntitiesOfClass(Monster.class, new AABB(npc.blockPosition()).inflate(10.0)).isEmpty();
    }

    private void runOffscreenAbstractTick(ServerLevel level, ActivitiesSavedData data, long now) {
        List<UUID> loadedOrKnown = new ArrayList<>(data.preferences().keySet());
        if (loadedOrKnown.size() < 2) return;
        UUID a = loadedOrKnown.get(rng.nextInt(loadedOrKnown.size()));
        UUID b = loadedOrKnown.get(rng.nextInt(loadedOrKnown.size()));
        if (a.equals(b) || level.getEntity(a) != null || level.getEntity(b) != null) {
            return; // Only unloaded pairs run abstract social updates
        }
        NpcPreferenceProfile profA = data.preferences().get(a);
        NpcPreferenceProfile profB = data.preferences().get(b);
        var out = OffscreenAbstractSimulator.simulatePair(a, b, profA, profB, registry.all(), now / 24000L, rng);
        if (out != null) {
            data.setDirty();
        }
    }
}
