package dev.otectus.mcaactivities.ai.overhaul;

import dev.otectus.mcaactivities.compat.CompatHub;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.compat.townstead.TownsteadDeepBridge;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.autonomy.StayAndFollowPolicy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Context-aware behavioral controller governing:
 * <ul>
 *   <li><b>Authoritative Stay</b>: persists exact anchor across world reloads &amp; chunk transitions,
 *       prevents autonomous scheduling/home-seeking/recovery from overriding Stay, and allows stationary self-care.</li>
 *   <li><b>Responsive Follow</b>: brisk follow pathing and pet-like safe catch-up teleport when separated or obstructed.</li>
 *   <li><b>Emergency Shelter, Home &amp; Nighttime</b>: thunderstorm shelter seeking (preferring own indoor home),
 *       distance-scaled dusk recall, bed validation/recovery/borrowing with accurate home re-claiming, and
 *       congestion-spread indoor shelter fallback respecting nocturnal/night-duty villagers.</li>
 * </ul>
 */
public final class VillagerContextBehaviorController {
    public static final String NBT_STAY_ACTIVE = "mcaactivities:stay_active";
    public static final String NBT_STAY_X = "mcaactivities:stay_x";
    public static final String NBT_STAY_Y = "mcaactivities:stay_y";
    public static final String NBT_STAY_Z = "mcaactivities:stay_z";
    public static final String NBT_STAY_DIM = "mcaactivities:stay_dim";

    private static final ResourceLocation MCA_STAYING_MEMORY_ID = new ResourceLocation("mca", "staying");
    private static final ResourceLocation MCA_FOLLOWING_MEMORY_ID = new ResourceLocation("mca", "player_following");

    private static volatile boolean mcaMemoriesResolved;
    private static volatile MemoryModuleType<?> mcaStayingMemory;
    private static volatile MemoryModuleType<?> mcaFollowingMemory;

    public static final class ContextState {
        public int followObstructedTicks;
        public long lastFollowTeleportTick = Long.MIN_VALUE;
        public UUID lastFollowedPlayerId;
        public String lastContextAction = "none";
    }

    private final Map<UUID, ContextState> states = new ConcurrentHashMap<>();
    private final AtomicInteger stayHolds = new AtomicInteger();
    private final AtomicInteger followTeleports = new AtomicInteger();
    private final AtomicInteger duskRecalls = new AtomicInteger();
    private final AtomicInteger bedRecoveries = new AtomicInteger();
    private final AtomicInteger shelterSeeks = new AtomicInteger();

    public ContextState stateOf(UUID id) {
        return states.computeIfAbsent(id, k -> new ContextState());
    }

    public int stayHolds() { return stayHolds.get(); }
    public int followTeleports() { return followTeleports.get(); }
    public int duskRecalls() { return duskRecalls.get(); }
    public int bedRecoveries() { return bedRecoveries.get(); }
    public int shelterSeeks() { return shelterSeeks.get(); }

    public void releaseMob(UUID id) {
        if (id != null) states.remove(id);
    }

    public void clearAll() {
        states.clear();
    }

    public static boolean isStayActive(Mob mob) {
        if (mob == null) return false;
        String moveState = McaCompat.getMoveStateName(mob);
        if ("STAY".equalsIgnoreCase(moveState)) {
            return true;
        }
        if ("MOVE".equalsIgnoreCase(moveState) || "FOLLOW".equalsIgnoreCase(moveState)) {
            clearPersistedStayAnchor(mob);
            return false;
        }
        resolveMcaMemories();
        if (mcaStayingMemory != null && mob.getBrain().hasMemoryValue(mcaStayingMemory)) {
            return true;
        }
        return mob.getPersistentData().getBoolean(NBT_STAY_ACTIVE);
    }

    public static void setPersistedStayAnchor(Mob mob, ServerLevel level, BlockPos anchor) {
        if (mob == null || level == null || anchor == null) return;
        CompoundTag data = mob.getPersistentData();
        data.putBoolean(NBT_STAY_ACTIVE, true);
        data.putInt(NBT_STAY_X, anchor.getX());
        data.putInt(NBT_STAY_Y, anchor.getY());
        data.putInt(NBT_STAY_Z, anchor.getZ());
        data.putString(NBT_STAY_DIM, level.dimension().location().toString());
    }

    public static void clearPersistedStayAnchor(Mob mob) {
        if (mob == null) return;
        CompoundTag data = mob.getPersistentData();
        data.remove(NBT_STAY_ACTIVE);
        data.remove(NBT_STAY_X);
        data.remove(NBT_STAY_Y);
        data.remove(NBT_STAY_Z);
        data.remove(NBT_STAY_DIM);
    }

    public static Optional<BlockPos> getPersistedStayAnchor(Mob mob, ServerLevel level) {
        if (mob == null || level == null) return Optional.empty();
        CompoundTag data = mob.getPersistentData();
        if (!data.getBoolean(NBT_STAY_ACTIVE)) return Optional.empty();
        String dim = data.getString(NBT_STAY_DIM);
        if (!dim.isEmpty() && !dim.equals(level.dimension().location().toString())) {
            return Optional.empty();
        }
        return Optional.of(new BlockPos(data.getInt(NBT_STAY_X), data.getInt(NBT_STAY_Y), data.getInt(NBT_STAY_Z)));
    }

    public void tickAuthoritativeStay(ServerLevel level,
                                      Mob mob,
                                      TownsteadDeepBridge.DeepNeedsView needs,
                                      VillagerSurvivalController survival,
                                      CompatHub compatHub) {
        if (!ActivitiesConfig.COMMON.enableAuthoritativeStay.get()) return;
        ContextState st = stateOf(mob.getUUID());

        BlockPos anchor = getPersistedStayAnchor(mob, level).orElse(null);
        if (anchor == null) {
            anchor = mob.blockPosition();
            setPersistedStayAnchor(mob, level, anchor);
        }

        double dist = Math.sqrt(mob.blockPosition().distSqr(anchor));
        boolean hasNeed = needs.available()
                ? needs.isProactiveSurvival()
                : (mob.getHealth() < mob.getMaxHealth() - 1.0f);

        StayAndFollowPolicy.StayAction action = StayAndFollowPolicy.evaluateStay(dist, hasNeed, true);

        switch (action) {
            case RETURN_TO_ANCHOR -> {
                mob.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                if (dist > 6.0 && SafePositionValidator.isSafeStandingPos(level, mob, anchor, compatHub)) {
                    mob.teleportTo(anchor.getX() + 0.5, anchor.getY(), anchor.getZ() + 0.5);
                    mob.getNavigation().stop();
                } else if (mob.getNavigation().isDone()) {
                    mob.getNavigation().moveTo(anchor.getX() + 0.5, anchor.getY(), anchor.getZ() + 0.5, 0.55);
                }
                st.lastContextAction = "stay_return_post";
            }
            case STATIONARY_SELF_CARE -> {
                mob.getNavigation().stop();
                mob.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                survival.handleStationarySelfCare(level, mob, needs, compatHub);
                st.lastContextAction = "stay_self_care";
            }
            case HOLD_POSITION -> {
                mob.getNavigation().stop();
                mob.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                st.lastContextAction = "stay_hold";
            }
        }
        stayHolds.incrementAndGet();
    }

    /**
     * Resolves the player a villager is actively following, respecting multiplayer player identity.
     */
    public Optional<ServerPlayer> getFollowedPlayer(ServerLevel level, Mob mob) {
        if (level == null || mob == null) return Optional.empty();
        ContextState st = stateOf(mob.getUUID());
        resolveMcaMemories();
        if (mcaFollowingMemory != null) {
            Optional<?> mem = mob.getBrain().getMemory(mcaFollowingMemory);
            if (mem.isPresent() && mem.get() instanceof ServerPlayer sp && sp.isAlive()) {
                st.lastFollowedPlayerId = sp.getUUID();
                return Optional.of(sp);
            }
            if (mem.isPresent() && mem.get() instanceof Player p && p.isAlive()) {
                ServerPlayer sp = level.getServer().getPlayerList().getPlayer(p.getUUID());
                if (sp != null) {
                    st.lastFollowedPlayerId = sp.getUUID();
                    return Optional.of(sp);
                }
            }
        }
        if ("FOLLOW".equalsIgnoreCase(McaCompat.getMoveStateName(mob))) {
            if (st.lastFollowedPlayerId != null) {
                ServerPlayer remembered = level.getServer().getPlayerList().getPlayer(st.lastFollowedPlayerId);
                if (remembered != null && remembered.isAlive()) {
                    return Optional.of(remembered);
                }
            }
            // Only use nearest-player fallback in single-player worlds so multiplayer followers are never hijacked
            if (level.players().size() == 1) {
                ServerPlayer sole = level.players().get(0);
                if (sole.isAlive() && sole.distanceToSqr(mob) <= 48.0 * 48.0) {
                    st.lastFollowedPlayerId = sole.getUUID();
                    return Optional.of(sole);
                }
            }
        } else {
            st.lastFollowedPlayerId = null;
        }
        return Optional.empty();
    }

    public boolean tickResponsiveFollow(ServerLevel level,
                                        Mob mob,
                                        ServerPlayer leader,
                                        boolean detainedOrConfined,
                                        boolean inCombat,
                                        CompatHub compatHub,
                                        int dtTicks) {
        if (!ActivitiesConfig.COMMON.enableEnhancedFollow.get() || leader == null) return false;
        long now = level.getGameTime();
        ContextState st = stateOf(mob.getUUID());

        boolean sameDim = leader.serverLevel() == level;
        double dist = sameDim ? mob.distanceTo(leader) : Double.MAX_VALUE;
        boolean moving = mob.getDeltaMovement().horizontalDistanceSqr() > 0.006;
        if (dist > 4.0 && !moving) {
            st.followObstructedTicks += Math.max(1, dtTicks);
        } else {
            st.followObstructedTicks = 0;
        }

        Optional<BlockPos> safeNearLeader = sameDim
                ? SafePositionValidator.findNearestSafePos(level, mob, leader.blockPosition(), 3, 2, null, false, compatHub)
                : Optional.empty();

        long sinceTp = st.lastFollowTeleportTick == Long.MIN_VALUE
                ? Long.MAX_VALUE : Math.max(0L, now - st.lastFollowTeleportTick);

        StayAndFollowPolicy.FollowAction action = StayAndFollowPolicy.evaluateFollow(
                sameDim,
                leader.isAlive() && leader.onGround() && !leader.isSpectator(),
                isStayActive(mob),
                detainedOrConfined,
                inCombat,
                safeNearLeader.isPresent(),
                dist,
                st.followObstructedTicks,
                sinceTp);

        switch (action) {
            case SAFE_CATCH_UP_TELEPORT -> {
                BlockPos dst = safeNearLeader.orElseThrow();
                mob.teleportTo(dst.getX() + 0.5, dst.getY(), dst.getZ() + 0.5);
                mob.getNavigation().stop();
                mob.getLookControl().setLookAt(leader, 30.0f, 30.0f);
                st.lastFollowTeleportTick = now;
                st.followObstructedTicks = 0;
                st.lastContextAction = "follow_catchup_tp@" + dst.toShortString();
                followTeleports.incrementAndGet();
                return true;
            }
            case BRISK_FOLLOW -> {
                if (mob.getNavigation().isDone() || now % 15L == 0L) {
                    mob.getNavigation().moveTo(leader, 0.85);
                }
                st.lastContextAction = "follow_brisk";
                return true;
            }
            case WALK_FOLLOW -> {
                if (mob.getNavigation().isDone() || now % 20L == 0L) {
                    mob.getNavigation().moveTo(leader, 0.68);
                }
                st.lastContextAction = "follow_walk";
                return true;
            }
            case IDLE_NEAR_PLAYER -> {
                mob.getLookControl().setLookAt(leader, 20.0f, 20.0f);
                st.lastContextAction = "follow_near";
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    public static boolean isNocturnalOrNightDuty(Mob mob, TownsteadDeepBridge.DeepNeedsView needs) {
        if (needs != null && needs.nocturnal()) return true;
        String prof = McaCompat.getProfessionId(mob).toLowerCase(Locale.ROOT);
        return prof.contains("guard") || prof.contains("archer") || prof.contains("sentry");
    }

    /**
     * Seeks indoor shelter during thunderstorms, preferring the villager's own indoor home before
     * spreading across shared village shelters.
     */
    public boolean tickEmergencyShelter(ServerLevel level,
                                        Mob mob,
                                        TownsteadDeepBridge.DeepNeedsView needs,
                                        SettlementSurvivalCoordinator.SettlementCache cache,
                                        VillagerNavigationController nav,
                                        CompatHub compatHub) {
        if (!ActivitiesConfig.COMMON.enableHomeAndShelterRecovery.get() || mob.isSleeping()) return false;
        if (isNocturnalOrNightDuty(mob, needs)) return false;
        if (!level.isThundering() || !level.canSeeSky(mob.blockPosition().above())) return false;

        long now = level.getGameTime();
        ContextState st = stateOf(mob.getUUID());

        // 1. Prefer the villager's own indoor home bed/room first
        Optional<BlockPos> homeOpt = getValidHomeMemoryPos(level, mob);
        if (homeOpt.isPresent()) {
            BlockPos homePos = homeOpt.get();
            if (!nav.isTargetTemporarilyUnreachable(level, mob, homePos, now)
                    && (!level.isLoaded(homePos) || SafePositionValidator.hasSolidRoofOverhead(level, homePos))) {
                if (mob.blockPosition().distSqr(homePos) > 4.0) {
                    if (nav.navigateIfNeeded(level, mob, homePos, homePos, "storm_home",
                            "home:" + homePos.asLong(), 2, 0.72, 2, now, 160L)) {
                        st.lastContextAction = "seek_storm_home";
                        shelterSeeks.incrementAndGet();
                        return true;
                    }
                } else {
                    return false;
                }
            }
        }

        // 2. Otherwise spread across accessible village indoor shelter spots
        if (cache != null && !cache.shelterSpots.isEmpty()) {
            BlockPos shelter = findBestAvailableShelter(level, mob, cache, nav, now);
            if (shelter != null && mob.blockPosition().distSqr(shelter) > 4.0) {
                if (nav.navigateIfNeeded(level, mob, shelter, shelter, "shelter",
                        "shelter:" + shelter.asLong(), 2, 0.72, 1, now, 160L)) {
                    st.lastContextAction = "seek_storm_shelter";
                    shelterSeeks.incrementAndGet();
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Handles distance-scaled dusk return home, broken/occupied/unreachable bed recovery/borrowing,
     * and nighttime indoor shelter fallback.
     */
    public boolean tickHomeNightAndWeather(ServerLevel level,
                                           Mob mob,
                                           TownsteadDeepBridge.DeepNeedsView needs,
                                           SettlementSurvivalCoordinator.SettlementCache cache,
                                           VillagerNavigationController nav,
                                           CompatHub compatHub) {
        if (!ActivitiesConfig.COMMON.enableHomeAndShelterRecovery.get()) return false;
        if (mob.isSleeping()) return false;

        if (tickEmergencyShelter(level, mob, needs, cache, nav, compatHub)) {
            return true;
        }

        long now = level.getGameTime();
        long dayTime = Math.floorMod(level.getDayTime(), 24000L);
        boolean nocturnal = isNocturnalOrNightDuty(mob, needs);
        ContextState st = stateOf(mob.getUUID());

        boolean fatigueNeedsBed = needs.available() && (needs.fatigue() >= 12 || needs.collapsed());
        Optional<BlockPos> homeOpt = getValidHomeMemoryPos(level, mob);
        double distToHome = homeOpt.map(h -> Math.sqrt(mob.blockPosition().distSqr(h))).orElse(0.0);
        boolean duskOrNight = !nocturnal && StayAndFollowPolicy.isWithinDuskOrNightRecallWindow(dayTime, distToHome);

        if (!duskOrNight && !fatigueNeedsBed) {
            return false;
        }

        boolean hasValidHome = false;
        if (homeOpt.isPresent()) {
            BlockPos homePos = homeOpt.get();
            boolean bedValid = isBedAvailableFor(level, mob, homePos, compatHub);
            boolean unreachable = nav.isTargetTemporarilyUnreachable(level, mob, homePos, now);
            if (bedValid && !unreachable) {
                hasValidHome = true;
                if (distToHome > 3.5) {
                    float speed = fatigueNeedsBed || dayTime >= 12500L ? 0.68f : 0.58f;
                    if (nav.navigateIfNeeded(level, mob, homePos, homePos, "home",
                            "bed:" + homePos.asLong(), 1, speed, 2, now, 200L)) {
                        st.lastContextAction = "dusk_return_home";
                        duskRecalls.incrementAndGet();
                        return true;
                    }
                } else {
                    return false;
                }
            } else if (level.isLoaded(homePos) && !(level.getBlockState(homePos).getBlock() instanceof BedBlock)) {
                mob.getBrain().eraseMemory(MemoryModuleType.HOME);
                McaCompat.trySeekHome(mob);
            }
        } else {
            McaCompat.trySeekHome(mob);
        }

        // Bed recovery / borrowing an unoccupied accessible non-private village bed
        if (cache != null && !cache.availableBeds.isEmpty()) {
            BlockPos altBed = findBestAvailableBed(level, mob, cache, nav, compatHub, now);
            if (altBed != null) {
                if (mob.blockPosition().distSqr(altBed) <= 4.0) {
                    if (!hasValidHome && TownsteadDeepBridge.mayClaimHome(level, mob, altBed)) {
                        mob.getBrain().setMemory(MemoryModuleType.HOME, GlobalPos.of(level.dimension(), altBed));
                    }
                    if (!mob.isSleeping() && (dayTime >= 12541L || fatigueNeedsBed)
                            && SafePositionValidator.hasClearLineOfTravel(level, mob.blockPosition(), altBed, compatHub)) {
                        BlockState bedState = level.getBlockState(altBed);
                        if (bedState.getBlock() instanceof BedBlock && !bedState.getValue(BedBlock.OCCUPIED)) {
                            mob.startSleeping(altBed);
                        }
                    }
                    st.lastContextAction = "bed_recovery@" + altBed.toShortString();
                    bedRecoveries.incrementAndGet();
                    return true;
                } else if (nav.navigateIfNeeded(level, mob, altBed, altBed, "bed",
                        "bed:" + altBed.asLong(), 1, 0.65, 1, now, 300L)) {
                    st.lastContextAction = "bed_recovery@" + altBed.toShortString();
                    bedRecoveries.incrementAndGet();
                    return true;
                }
            }
        }

        // Fallback: seek safe indoor shelter when no bed is available or reachable
        if (cache != null && !cache.shelterSpots.isEmpty() && level.canSeeSky(mob.blockPosition().above())) {
            BlockPos shelter = findBestAvailableShelter(level, mob, cache, nav, now);
            if (shelter != null && mob.blockPosition().distSqr(shelter) > 4.0) {
                if (nav.navigateIfNeeded(level, mob, shelter, shelter, "shelter",
                        "shelter:" + shelter.asLong(), 2, 0.65, 1, now, 160L)) {
                    st.lastContextAction = "night_shelter_fallback";
                    shelterSeeks.incrementAndGet();
                    return true;
                }
            }
        }

        return false;
    }

    private static Optional<BlockPos> getValidHomeMemoryPos(ServerLevel level, Mob mob) {
        Optional<GlobalPos> mem = mob.getBrain().getMemory(MemoryModuleType.HOME);
        if (mem.isPresent() && level.dimension().equals(mem.get().dimension())) {
            return Optional.of(mem.get().pos());
        }
        return McaCompat.getHomePos(mob);
    }

    private static boolean isBedAvailableFor(ServerLevel level, Mob mob, BlockPos bedPos, CompatHub compatHub) {
        if (!level.isLoaded(bedPos)) return true;
        BlockState state = level.getBlockState(bedPos);
        if (!(state.getBlock() instanceof BedBlock)) return false;
        if (state.getValue(BedBlock.OCCUPIED)) return false;
        return LockAndAccessGuard.maySleepAt(level, mob, bedPos, compatHub);
    }

    private static BlockPos findBestAvailableBed(ServerLevel level, Mob mob,
                                                 SettlementSurvivalCoordinator.SettlementCache cache,
                                                 VillagerNavigationController nav,
                                                 CompatHub compatHub, long now) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos bedPos : cache.availableBeds) {
            if (!isBedAvailableFor(level, mob, bedPos, compatHub)) continue;
            if (nav.isTargetTemporarilyUnreachable(level, mob, bedPos, now)) continue;
            if (nav.crowdCoordinator().isClaimedByOther("bed:" + bedPos.asLong(), mob.getUUID(), now)) continue;
            double d = bedPos.distSqr(mob.blockPosition());
            if (d < bestDist) {
                bestDist = d;
                best = bedPos;
            }
        }
        return best;
    }

    private static BlockPos findBestAvailableShelter(ServerLevel level, Mob mob,
                                                     SettlementSurvivalCoordinator.SettlementCache cache,
                                                     VillagerNavigationController nav, long now) {
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (BlockPos pos : cache.shelterSpots) {
            if (!level.isLoaded(pos)) continue;
            if (nav.isTargetTemporarilyUnreachable(level, mob, pos, now)) continue;
            int others = nav.crowdCoordinator().countOtherClaimants("shelter:" + pos.asLong(), mob.getUUID(), now);
            if (others >= 2) continue;
            double score = pos.distSqr(mob.blockPosition()) + others * 64.0;
            if (score < bestScore) {
                bestScore = score;
                best = pos;
            }
        }
        return best;
    }

    private static void resolveMcaMemories() {
        if (mcaMemoriesResolved) return;
        mcaMemoriesResolved = true;
        try {
            mcaStayingMemory = BuiltInRegistries.MEMORY_MODULE_TYPE.getOptional(MCA_STAYING_MEMORY_ID).orElse(null);
            mcaFollowingMemory = BuiltInRegistries.MEMORY_MODULE_TYPE.getOptional(MCA_FOLLOWING_MEMORY_ID).orElse(null);
        } catch (Throwable ignored) {
        }
    }
}
