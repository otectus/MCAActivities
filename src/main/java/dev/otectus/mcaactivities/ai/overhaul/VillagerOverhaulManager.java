package dev.otectus.mcaactivities.ai.overhaul;

import dev.otectus.mcaactivities.activity.ActivityManager;
import dev.otectus.mcaactivities.ai.ActivityNpcController;
import dev.otectus.mcaactivities.compat.CompatHub;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.compat.townstead.TownsteadDeepBridge;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.autonomy.SettlementShortagePlanner;
import dev.otectus.mcaactivities.core.autonomy.StayAndFollowPolicy;
import dev.otectus.mcaactivities.core.autonomy.VillagerPriorityArbiter;
import dev.otectus.mcaactivities.core.autonomy.VillagerPriorityTier;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central server-authoritative coordinator for the MCA: Activities Villager AI &amp; Self-Sufficiency Overhaul.
 *
 * <p>Orchestrates staggered, bounded evaluation of:
 * <ul>
 *   <li>Unified priority arbitration with actual tier-based dispatch ({@link VillagerPriorityArbiter})</li>
 *   <li>Advanced pathfinding, doors, stuck/water/hole/crowd recovery ({@link VillagerNavigationController})</li>
 *   <li>Autonomous survival &amp; Townstead integration ({@link VillagerSurvivalController}, {@link SettlementSurvivalCoordinator})</li>
 *   <li>Context-aware Stay, Follow, Home, Night, and Weather behaviors ({@link VillagerContextBehaviorController})</li>
 * </ul>
 */
public final class VillagerOverhaulManager {
    /** Opt-in entity tag allowing vanilla villagers in standalone GameTests to exercise the full overhaul pipeline. */
    public static final String ENHANCED_TEST_TAG = "mcaactivities:enhanced_ai";

    private static volatile VillagerOverhaulManager activeInstance;

    private static final class LevelRosterCache {
        long lastRefreshTick = Long.MIN_VALUE;
        final List<UUID> villagerIds = new ArrayList<>();
    }

    private final CompatHub compatHub;
    private final ActivityManager activityManager;
    private final VillagerNavigationController navigation = new VillagerNavigationController();
    private final SettlementSurvivalCoordinator settlements = new SettlementSurvivalCoordinator();
    private final VillagerSurvivalController survival = new VillagerSurvivalController();
    private final VillagerContextBehaviorController contextBehavior = new VillagerContextBehaviorController();
    private final VillagerLogisticsController logistics = new VillagerLogisticsController();
    private final Map<UUID, VillagerPriorityArbiter> arbiters = new ConcurrentHashMap<>();
    private final Map<ResourceKey<Level>, LevelRosterCache> rosterCaches = new ConcurrentHashMap<>();

    private long totalTrackedTicks;

    public VillagerOverhaulManager(CompatHub compatHub, ActivityManager activityManager) {
        this.compatHub = compatHub;
        this.activityManager = activityManager;
    }

    public static VillagerOverhaulManager active() {
        return activeInstance;
    }

    public VillagerNavigationController navigation() { return navigation; }
    public SettlementSurvivalCoordinator settlements() { return settlements; }
    public VillagerSurvivalController survival() { return survival; }
    public VillagerContextBehaviorController contextBehavior() { return contextBehavior; }
    public VillagerLogisticsController logistics() { return logistics; }
    public CompatHub compatHub() { return compatHub; }

    public void onServerStarted() {
        activeInstance = this;
        TownsteadDeepBridge.ensureWorldSourcesRegistered();
    }

    public void onServerStopping() {
        if (activeInstance == this) {
            activeInstance = null;
        }
        navigation.clearAll();
        settlements.clearAll();
        survival.clearAll();
        contextBehavior.clearAll();
        logistics.clearAll();
        arbiters.clear();
        rosterCaches.clear();
    }

    public void onEntityRemovedOrDied(UUID mobId) {
        if (mobId == null) return;
        arbiters.remove(mobId);
        navigation.releaseMob(mobId);
        settlements.releaseMob(mobId);
        survival.releaseMob(mobId);
        contextBehavior.releaseMob(mobId);
        logistics.releaseMob(mobId);
    }

    public void onBlockChanged(ServerLevel level, BlockPos pos) {
        navigation.onWorldBlockChanged(pos);
        settlements.markDirtyNear(level, pos);
    }

    public static boolean isEnhancedVillager(Entity entity) {
        if (!(entity instanceof Mob mob) || !mob.isAlive()) return false;
        if (McaCompat.isMcaVillager(mob)) return true;
        return mob.getTags().contains(ENHANCED_TEST_TAG);
    }

    public boolean permitsRecreation(LivingEntity npc) {
        if (npc == null) return false;
        if (npc instanceof Mob mob && VillagerContextBehaviorController.isStayActive(mob)) {
            return false;
        }
        if (TownsteadDeepBridge.isActivelyConsuming(npc)) {
            return false;
        }
        TownsteadDeepBridge.DeepNeedsView needs = TownsteadDeepBridge.readNeeds(npc);
        if (needs.available() && (needs.isCriticalSurvival() || needs.isProactiveSurvival())) {
            return false;
        }
        VillagerPriorityArbiter arb = arbiters.get(npc.getUUID());
        return arb == null || arb.currentTier().permitsAutonomousRecreation();
    }

    public void tick(MinecraftServer server) {
        if (server == null || !ActivitiesConfig.COMMON.enableVillagerAiOverhaul.get()) return;
        long now = server.overworld().getGameTime();
        totalTrackedTicks++;

        if (now % 100L == 0L) {
            navigation.pruneExpired(now);
            logistics.pruneExpired(now);
        }

        int scanRange = ActivitiesConfig.COMMON.overhaulActiveRadius.get();
        for (ServerLevel level : server.getAllLevels()) {
            List<Mob> candidates = collectEnhancedVillagersCached(level, scanRange, now);
            for (Mob mob : candidates) {
                tickSingleVillager(level, mob, now);
            }
        }
    }

    /**
     * Directly ticks one enhanced villager (also callable deterministically from GameTests).
     */
    public void tickSingleVillager(ServerLevel level, Mob mob, long now) {
        if (level == null || mob == null || !mob.isAlive() || mob.isRemoved()) return;

        int phase = Math.floorMod(mob.getId(), 5);
        boolean runNavCadence = (now % 5L) == phase;
        boolean runSurvivalCadence = (now % 20L) == Math.floorMod(mob.getId(), 20);
        if (!runNavCadence && !runSurvivalCadence) {
            return;
        }

        // Configure navigation capabilities once on join and refresh lazily every 200 ticks
        VillagerNavigationController.NavState navState = navigation.stateOf(mob.getUUID());
        if (navState.lastNavConfiguredTick == Long.MIN_VALUE || now - navState.lastNavConfiguredTick >= 200L) {
            ensureNavigationConfigured(mob);
            navState.lastNavConfiguredTick = now;
        }

        boolean stayActive = VillagerContextBehaviorController.isStayActive(mob);
        boolean detainedOrLease = compatHub.isRestrainedOrDetained(level, mob.getUUID())
                || ActivityNpcController.isPreemptedByHigherPriorityLease(mob);
        boolean inConversation = compatHub.isInActiveConversation(mob.getUUID())
                || McaCompat.isInteractingWithAnyPlayer(mob);
        Optional<ServerPlayer> followedPlayer = contextBehavior.getFollowedPlayer(level, mob);
        boolean inCombatOrPanic = mob.hurtTime > 0 || mob.getTarget() != null || McaCompat.isPanickingOrGrieving(mob);
        boolean imminentDanger = mob.isOnFire() || mob.isInLava()
                || (mob.isInWater() && !mob.canBreatheUnderwater() && mob.getAirSupply() <= 60);
        boolean consumingInTownstead = TownsteadDeepBridge.isActivelyConsuming(mob);

        TownsteadDeepBridge.DeepNeedsView needs = runSurvivalCadence
                ? survival.observeAndSanitizeNeeds(level, mob)
                : TownsteadDeepBridge.DeepNeedsView.UNAVAILABLE;

        if (runSurvivalCadence) {
            navState.lastExternallyControlled = needs.externallyControlledByTownstead();
            navState.lastCollapsed = needs.collapsed();
        }
        boolean externallyControlled = detainedOrLease || navState.lastExternallyControlled;
        boolean nocturnal = false;
        boolean severeWeatherOutdoors = false;
        boolean inActivity = activityManager != null && activityManager.isEntityInActivity(mob.getUUID());
        boolean duskOrNight = false;
        boolean fatigueRest = false;

        if (runSurvivalCadence) {
            boolean tsNocturnal = compatHub.isTownsteadNocturnal(mob);
            boolean tsSenior = compatHub.isTownsteadSenior(mob);
            String tsActivity = compatHub.townsteadScheduleActivity(mob);
            if (needs.available() && (tsNocturnal || tsSenior || !tsActivity.isEmpty())) {
                needs = new TownsteadDeepBridge.DeepNeedsView(
                        needs.available(), needs.hunger(), needs.saturation(),
                        needs.thirst(), needs.quenched(), needs.thirstSimulated(),
                        needs.fatigue(), needs.energy(), needs.collapsed(),
                        tsNocturnal, tsSenior, tsActivity, needs.externallyControlledByTownstead());
            }
            nocturnal = VillagerContextBehaviorController.isNocturnalOrNightDuty(mob, needs);
            severeWeatherOutdoors = level.isThundering() && level.canSeeSky(mob.blockPosition().above());
            double homeDist = McaCompat.getHomePos(mob)
                    .map(h -> Math.sqrt(mob.blockPosition().distSqr(h)))
                    .orElse(24.0);
            duskOrNight = !nocturnal && StayAndFollowPolicy.isWithinDuskOrNightRecallWindow(
                    Math.floorMod(level.getDayTime(), 24000L), homeDist);
            fatigueRest = needs.available() && (needs.fatigue() >= 12 || needs.collapsed());
        }

        // Arbitrate tier cleanly on survival cadence OR on hard interrupts (prevents 4Hz switch inflation)
        VillagerPriorityArbiter arbiter = arbiters.computeIfAbsent(mob.getUUID(), k -> new VillagerPriorityArbiter());
        VillagerPriorityTier tier;
        if (runSurvivalCadence || imminentDanger || externallyControlled || inCombatOrPanic
                || stayActive || followedPlayer.isPresent() || inConversation || arbiter.committedSinceTick() == Long.MIN_VALUE) {
            VillagerPriorityArbiter.Context ctx = new VillagerPriorityArbiter.Context(
                    imminentDanger,
                    externallyControlled,
                    inCombatOrPanic,
                    stayActive,
                    followedPlayer.isPresent() || inConversation,
                    needs.isCriticalSurvival(),
                    severeWeatherOutdoors && !nocturnal,
                    needs.isProactiveSurvival(),
                    survival.stateOf(mob.getUUID()).currentDuty != SettlementShortagePlanner.Duty.NONE,
                    duskOrNight || fatigueRest,
                    nocturnal,
                    "WORK".equalsIgnoreCase(needs.scheduleActivity()),
                    false,
                    !inActivity && logistics.hasActiveLogisticsWork(mob),
                    inActivity
            );
            tier = arbiter.arbitrate(ctx, now).tier();
        } else {
            tier = arbiter.currentTier();
        }

        // Distinguish genuine stuckness from intentional stationary behaviors
        boolean intentionallyStationary = mob.isSleeping()
                || mob.isPassenger()
                || stayActive
                || inConversation
                || consumingInTownstead
                || navState.lastCollapsed
                || (inActivity && mob.getNavigation().isDone());

        // 1. Authoritative Stay: strictly overrides autonomous scheduling, home-seeking, and wandering
        if (tier == VillagerPriorityTier.AUTHORITATIVE_STAY) {
            logistics.onVillagerInterrupted(mob.getUUID());
            if (runSurvivalCadence) {
                contextBehavior.tickAuthoritativeStay(level, mob, needs, survival, compatHub);
            } else {
                Optional<BlockPos> stayAnchor = VillagerContextBehaviorController.getPersistedStayAnchor(mob, level);
                boolean returningToPost = stayAnchor.isPresent()
                        && mob.blockPosition().distSqr(stayAnchor.get()) > 2.25 * 2.25;
                if (!returningToPost) {
                    mob.getNavigation().stop();
                    mob.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                }
            }
            return;
        }

        // 2. Navigation, doors, stuck/water/hole/crowd recovery (4 Hz)
        if (runNavCadence) {
            navigation.tickNavigation(level, mob, tier,
                    otherId -> {
                        VillagerPriorityArbiter oa = arbiters.get(otherId);
                        return oa != null ? oa.currentTier() : VillagerPriorityTier.IDLE;
                    },
                    intentionallyStationary, false, externallyControlled, compatHub, 5);
        }

        // 3. Responsive Follow (4 Hz when following a player) + safe in-place snacking when near player
        if (followedPlayer.isPresent() && !externallyControlled && runNavCadence) {
            logistics.onVillagerInterrupted(mob.getUUID());
            ServerPlayer leader = followedPlayer.get();
            boolean nearHostile = !level.getEntitiesOfClass(Monster.class,
                    new AABB(mob.blockPosition()).inflate(6.0), Monster::isAlive).isEmpty();
            contextBehavior.tickResponsiveFollow(level, mob, leader,
                    externallyControlled, inCombatOrPanic || nearHostile, compatHub, 5);
            if (runSurvivalCadence && leader.serverLevel() == level && mob.distanceToSqr(leader) <= 25.0) {
                survival.tryInventoryOnlySelfCare(level, mob, needs);
            }
            return;
        }

        // 4. Tier-dispatched Survival, Shelter, Home/Nighttime & Settlement Coordination (1 Hz staggered)
        if (!runSurvivalCadence) {
            return;
        }
        if (externallyControlled || inCombatOrPanic || inConversation || consumingInTownstead
                || tier == VillagerPriorityTier.IMMINENT_ENVIRONMENTAL_DANGER) {
            logistics.onVillagerInterrupted(mob.getUUID());
            return;
        }

        settlements.ensureFreshVillageBootstrapped(level, mob);
        SettlementSurvivalCoordinator.SettlementCache cache = settlements.getOrScan(level, mob.blockPosition(), compatHub);

        switch (tier) {
            case CRITICAL_SURVIVAL -> {
                logistics.onVillagerInterrupted(mob.getUUID());
                if (survival.tickPersonalSurvival(level, mob, needs, cache, navigation, compatHub)) return;
                if (contextBehavior.tickHomeNightAndWeather(level, mob, needs, cache, navigation, compatHub)) return;
            }
            case EMERGENCY_SHELTER -> {
                logistics.onVillagerInterrupted(mob.getUUID());
                if (contextBehavior.tickEmergencyShelter(level, mob, needs, cache, navigation, compatHub)) return;
                // Only eat/drink from inventory inside shelter; never march back out into lightning for mild hunger
                survival.tryInventoryOnlySelfCare(level, mob, needs);
            }
            case PROACTIVE_SURVIVAL -> {
                logistics.onVillagerInterrupted(mob.getUUID());
                if (survival.tickPersonalSurvival(level, mob, needs, cache, navigation, compatHub)) return;
                if (contextBehavior.tickHomeNightAndWeather(level, mob, needs, cache, navigation, compatHub)) return;
            }
            case SCHEDULED_REST_OR_RETURN_HOME -> {
                logistics.onVillagerInterrupted(mob.getUUID());
                if (contextBehavior.tickHomeNightAndWeather(level, mob, needs, cache, navigation, compatHub)) return;
                survival.tryInventoryOnlySelfCare(level, mob, needs);
            }
            case SETTLEMENT_SHORTAGE_DUTY -> {
                logistics.onVillagerInterrupted(mob.getUUID());
                if (!inActivity && survival.tickSettlementDuty(level, mob, cache, navigation, compatHub, nocturnal)) return;
                if (contextBehavior.tickHomeNightAndWeather(level, mob, needs, cache, navigation, compatHub)) return;
            }
            case SETTLEMENT_MAINTENANCE -> {
                if (!inActivity && logistics.tickLogistics(level, mob, cache, navigation, compatHub, nocturnal)) return;
                if (survival.tickPersonalSurvival(level, mob, needs, cache, navigation, compatHub)) return;
                if (contextBehavior.tickHomeNightAndWeather(level, mob, needs, cache, navigation, compatHub)) return;
            }
            default -> {
                // PROFESSION_WORK, CAREGIVING, SOCIAL_AND_RECREATION, IDLE:
                // Allow native MCA/Townstead work & activities, while still responding to settlement shortages and tidying when free
                if (survival.tickPersonalSurvival(level, mob, needs, cache, navigation, compatHub)) return;
                if (contextBehavior.tickHomeNightAndWeather(level, mob, needs, cache, navigation, compatHub)) return;
                if (!inActivity && survival.tickSettlementDuty(level, mob, cache, navigation, compatHub, nocturnal)) return;
                if (!inActivity && tier != VillagerPriorityTier.PROFESSION_WORK
                        && tier != VillagerPriorityTier.SOCIAL_AND_RECREATION) {
                    logistics.tickLogistics(level, mob, cache, navigation, compatHub, nocturnal);
                }
            }
        }
    }

    private static void ensureNavigationConfigured(Mob mob) {
        if (mob.getNavigation() instanceof GroundPathNavigation gpn) {
            if (!gpn.canOpenDoors()) {
                gpn.setCanOpenDoors(true);
            }
            gpn.setCanPassDoors(true);
            gpn.setCanFloat(true);
        }
        if (ActivitiesConfig.COMMON.enableEnhancedPathfinding.get()) {
            mob.setPathfindingMalus(BlockPathTypes.WATER, 16.0F);
            mob.setPathfindingMalus(BlockPathTypes.WATER_BORDER, 8.0F);
            mob.setPathfindingMalus(BlockPathTypes.DANGER_FIRE, 16.0F);
            mob.setPathfindingMalus(BlockPathTypes.DAMAGE_FIRE, -1.0F);
            mob.setPathfindingMalus(BlockPathTypes.DANGER_OTHER, 16.0F);
            mob.setPathfindingMalus(BlockPathTypes.DAMAGE_OTHER, -1.0F);
            mob.setPathfindingMalus(BlockPathTypes.DANGER_POWDER_SNOW, 16.0F);
            mob.setPathfindingMalus(BlockPathTypes.POWDER_SNOW, -1.0F);
            mob.setPathfindingMalus(BlockPathTypes.LAVA, -1.0F);
            mob.setPathfindingMalus(BlockPathTypes.DOOR_WOOD_CLOSED, 0.0F);
        }
        double minRange = ActivitiesConfig.COMMON.enhancedFollowRange.get();
        AttributeInstance followAttr = mob.getAttribute(Attributes.FOLLOW_RANGE);
        if (followAttr != null && followAttr.getBaseValue() < minRange) {
            followAttr.setBaseValue(minRange);
        }
    }

    /**
     * Caches active enhanced villager UUIDs per level for 20 ticks to eliminate 20 Hz full-radius AABB scans.
     */
    private List<Mob> collectEnhancedVillagersCached(ServerLevel level, int scanRange, long now) {
        LevelRosterCache rc = rosterCaches.computeIfAbsent(level.dimension(), k -> new LevelRosterCache());
        if (rc.lastRefreshTick == Long.MIN_VALUE || now - rc.lastRefreshTick >= 20L) {
            rc.lastRefreshTick = now;
            rc.villagerIds.clear();
            List<ServerPlayer> players = level.players();
            if (players.isEmpty()) {
                for (Entity e : level.getAllEntities()) {
                    if (isEnhancedVillager(e) && rc.villagerIds.size() < 64) {
                        rc.villagerIds.add(e.getUUID());
                    }
                }
            } else {
                Set<UUID> seen = new HashSet<>();
                for (ServerPlayer player : players) {
                    AABB box = new AABB(player.blockPosition()).inflate(scanRange, 32.0, scanRange);
                    for (Mob m : level.getEntitiesOfClass(Mob.class, box, VillagerOverhaulManager::isEnhancedVillager)) {
                        if (seen.add(m.getUUID())) {
                            rc.villagerIds.add(m.getUUID());
                        }
                    }
                }
            }
        }
        List<Mob> result = new ArrayList<>(rc.villagerIds.size());
        for (UUID id : rc.villagerIds) {
            Entity e = level.getEntity(id);
            if (e instanceof Mob m && m.isAlive() && !m.isRemoved()) {
                result.add(m);
            }
        }
        return result;
    }

    public String diagnoseNpc(ServerLevel level, Mob mob) {
        if (mob == null) return "Invalid entity";
        VillagerPriorityArbiter arb = arbiters.get(mob.getUUID());
        VillagerNavigationController.NavState navSt = navigation.stateOf(mob.getUUID());
        VillagerSurvivalController.SurvivalState survSt = survival.stateOf(mob.getUUID());
        VillagerContextBehaviorController.ContextState ctxSt = contextBehavior.stateOf(mob.getUUID());
        VillagerLogisticsController.LogisticsState logSt = logistics.stateOf(mob.getUUID());
        TownsteadDeepBridge.DeepNeedsView needs = TownsteadDeepBridge.readNeeds(mob);

        return String.format(
                "NPC %s | enhanced=%s tier=%s stay=%s consuming=%s | needs=[ts=%s hunger=%d thirst=%d(sim=%s) fatigue=%d collapsed=%s] "
                        + "| nav=[stuck=%dt noProg=%dt water=%dt hole=%dt unreach=%d last=%s] "
                        + "| surv=[duty=%s last=%s] | ctx=[last=%s] | logistics=[phase=%s last=%s]",
                mob.getDisplayName().getString(),
                isEnhancedVillager(mob),
                arb != null ? arb.currentTier() : "UNTRACKED",
                VillagerContextBehaviorController.isStayActive(mob),
                TownsteadDeepBridge.isActivelyConsuming(mob),
                needs.available(), needs.hunger(), needs.thirst(), needs.thirstSimulated(), needs.fatigue(), needs.collapsed(),
                navSt.stuck.stuckTicks(), navSt.stuck.noGoalProgressTicks(), navSt.water.waterTicks(), navSt.hole.trappedTicks(),
                navSt.unreachable.size(), navSt.lastRecoveryEvent,
                survSt.currentDuty, survSt.lastSurvivalAction,
                ctxSt.lastContextAction,
                logSt.phase, logSt.lastAction
        );
    }

    public String statusSummary() {
        return String.format(
                "AI Overhaul [tracked=%d settlements=%d claims=%d] | nav=[stuckRec=%d abandons=%d waterRescues=%d holeEscapes=%d crowdYields=%d] "
                        + "| survival=[meals=%d drinks=%d waterSrc=%d crops=%d cooked=%d deposits=%d shares=%d timeSkipFixes=%d] "
                        + "| ctx=[stayHolds=%d followTps=%d duskRecalls=%d bedRec=%d shelters=%d] "
                        + "| logistics=[collected=%d stored=%d composted=%d disposed=%d yielded=%d]",
                arbiters.size(),
                settlements.allCaches().size(),
                navigation.crowdCoordinator().activeClaimCount(),
                navigation.totalStuckRecoveries(),
                navigation.totalTargetAbandons(),
                navigation.totalWaterRescues(),
                navigation.totalHoleEscapes(),
                navigation.totalCrowdYields(),
                survival.mealsConsumed(),
                survival.drinksConsumed(),
                survival.waterSourceDrinks(),
                survival.cropsHarvested(),
                survival.itemsCookedOrPurified(),
                survival.surplusDeposits(),
                survival.cooperativeShares(),
                survival.timeSkipReconciliations(),
                contextBehavior.stayHolds(),
                contextBehavior.followTeleports(),
                contextBehavior.duskRecalls(),
                contextBehavior.bedRecoveries(),
                contextBehavior.shelterSeeks(),
                logistics.itemsCollected(),
                logistics.itemsStored(),
                logistics.itemsComposted(),
                logistics.itemsDisposed(),
                logistics.yieldedToPlayers()
        );
    }
}
