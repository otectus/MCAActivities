package dev.otectus.mcaactivities.ai;

import dev.otectus.mcaactivities.activity.ActivityServices;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.core.lifecycle.ActivityInstanceState;
import dev.otectus.mcaactivities.core.lifecycle.ActivityLifecycleState;
import dev.otectus.mcaactivities.core.lifecycle.LocationAnchorSnapshot;
import dev.otectus.mcaactivities.core.lifecycle.ParticipantState;
import dev.otectus.mcaactivities.location.LocationDiscoveryService;
import dev.otectus.mcaactivities.location.SeatingService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bounded, interrupt-safe AI coordinator for active NPC activity participants.
 * Never teleports villagers, never permanently overrides MCA AI goals, yields immediately
 * to higher-priority custody/duty/escort leases (XM-007), publishes {@value #ACTIVE_MARKER_KEY},
 * staggers monster scans (MA-017), and cleans up seats/props on every exit path.
 */
public final class ActivityNpcController {
    /** Shared persistent-data lease marker published while an NPC is actively participating (XM-007). */
    public static final String ACTIVE_MARKER_KEY = "mcaactivities:active";
    public static final String CRIME_DETAINED_KEY = "mcacrime:detained";
    public static final String KINGDOMS_DUTY_KEY = "mcakingdoms:duty";
    public static final String QUESTS_ESCORT_KEY = "mcaquests:escort";

    private static final class NpcBinding {
        final UUID instanceId;
        final BlockPos targetPos;
        boolean shouldSit;
        final float facingYaw;
        final PlayerOrderWatch orders;
        /** Set once the activity hands out waypoints: only then does an active participant keep walking. */
        final boolean walking;
        int stuckTicks;
        double lastDistSq = Double.MAX_VALUE;
        TemporaryPropHandle propHandle;

        NpcBinding(UUID instanceId, BlockPos targetPos, boolean shouldSit, float facingYaw) {
            this(instanceId, targetPos, shouldSit, facingYaw, new PlayerOrderWatch(), false);
        }

        NpcBinding(UUID instanceId, BlockPos targetPos, boolean shouldSit, float facingYaw,
                   PlayerOrderWatch orders, boolean walking) {
            this.instanceId = instanceId;
            this.targetPos = targetPos;
            this.shouldSit = shouldSit;
            this.facingYaw = facingYaw;
            this.orders = orders;
            this.walking = walking;
        }
    }

    private final SeatingService seatingService;
    private final Map<UUID, NpcBinding> activeBindings = new ConcurrentHashMap<>();
    private volatile ActivityServices.EcosystemView ecosystem;

    public ActivityNpcController(SeatingService seatingService) {
        this.seatingService = seatingService;
    }

    public void setEcosystem(ActivityServices.EcosystemView ecosystem) {
        this.ecosystem = ecosystem;
    }

    public boolean isManagingNpc(UUID npcId) {
        return npcId != null && activeBindings.containsKey(npcId);
    }

    public void assignNpc(UUID npcId, UUID instanceId, BlockPos targetPos, boolean shouldSit, float facingYaw) {
        activeBindings.put(npcId, new NpcBinding(instanceId, targetPos, shouldSit, facingYaw));
    }

    public void assignNpc(ServerLevel level, UUID npcId, UUID instanceId, BlockPos targetPos, boolean shouldSit, float facingYaw) {
        activeBindings.put(npcId, new NpcBinding(instanceId, targetPos, shouldSit, facingYaw));
        if (level != null && npcId != null) {
            Entity e = level.getEntity(npcId);
            if (e instanceof LivingEntity le) {
                setActiveMarker(le, true);
            }
        }
    }

    public static void setActiveMarker(LivingEntity entity, boolean active) {
        if (entity == null) return;
        CompoundTag persistent = entity.getPersistentData();
        if (active) {
            persistent.putBoolean(ACTIVE_MARKER_KEY, true);
        } else {
            persistent.remove(ACTIVE_MARKER_KEY);
        }
    }

    /**
     * Checks the 5-tier ecosystem lease hierarchy (XM-007):
     * Custody/Detention (MCACrime) > Military Duty (MCAKingdoms) > Quest Escort (MCAQuests) > Activities.
     */
    public static boolean isPreemptedByHigherPriorityLease(LivingEntity entity) {
        if (entity == null) return false;
        CompoundTag persistent = entity.getPersistentData();
        if (persistent.getBoolean(CRIME_DETAINED_KEY) || entity.getTags().contains(CRIME_DETAINED_KEY)) {
            return true;
        }
        if (persistent.getBoolean(KINGDOMS_DUTY_KEY) || persistent.contains(KINGDOMS_DUTY_KEY)
                || entity.getTags().contains(KINGDOMS_DUTY_KEY)) {
            return true;
        }
        return persistent.getBoolean(QUESTS_ESCORT_KEY) || entity.getTags().contains(QUESTS_ESCORT_KEY);
    }

    /**
     * Performs a natural board-interaction gesture (glance at board + main-hand reach/swing)
     * without moving or mutating the villager's actual inventory items.
     */
    public void playTabletopGesture(ServerLevel level, UUID npcId, BlockPos boardPos) {
        if (level == null || npcId == null) return;
        Entity e = level.getEntity(npcId);
        if (!(e instanceof LivingEntity le) || !le.isAlive()) return;
        if (le instanceof Mob mob && boardPos != null) {
            mob.getLookControl().setLookAt(boardPos.getX() + 0.5, boardPos.getY() + 0.85, boardPos.getZ() + 0.5);
        }
        le.swing(InteractionHand.MAIN_HAND);
    }

    public void equipTemporaryProp(ServerLevel level, UUID npcId, ItemStack stack) {
        NpcBinding binding = activeBindings.get(npcId);
        if (binding == null) return;
        Entity e = level.getEntity(npcId);
        if (e instanceof LivingEntity le && le.isAlive()) {
            if (binding.propHandle == null) {
                binding.propHandle = new TemporaryPropHandle(InteractionHand.MAIN_HAND, le.getMainHandItem());
            }
            binding.propHandle.apply(le, stack);
        }
    }

    public void releaseNpc(ServerLevel level, UUID npcId) {
        NpcBinding binding = activeBindings.remove(npcId);
        if (level == null || npcId == null) return;
        Entity e = level.getEntity(npcId);
        if (e instanceof LivingEntity le) {
            setActiveMarker(le, false);
            seatingService.standUp(le);
            if (binding != null && binding.propHandle != null) {
                binding.propHandle.restore(le);
            } else {
                TemporaryPropHandle.restoreFromPersistentData(le);
            }
            // MCA sends a villager home with a single walk target; stopping now would make the brain drop it.
            if (le instanceof Mob mob && !isHeadedHome(mob)) {
                mob.getNavigation().stop();
                mob.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            }
        }
    }

    public void releaseAll(MinecraftServer server) {
        List<UUID> ids = new ArrayList<>(activeBindings.keySet());
        for (UUID id : ids) {
            if (server != null) {
                for (ServerLevel level : server.getAllLevels()) {
                    if (level.getEntity(id) != null) {
                        releaseNpc(level, id);
                        break;
                    }
                }
            }
            activeBindings.remove(id);
        }
        seatingService.cleanupAll(server);
    }

    /**
     * Checks arrival, leisurely navigation, sitting (with graceful standing fallback if a seat
     * disappears), facing, external preemption, and emergency hazards.
     * Returns an interrupt reason if the activity must immediately terminate.
     */
    public String tickParticipant(ServerLevel level, ActivityInstanceState instance, UUID npcId,
                                  double walkSpeed, BlockPos lookTarget, boolean attended) {
        Entity raw = level.getEntity(npcId);
        if (!(raw instanceof Mob mob) || !mob.isAlive() || mob.isRemoved()) {
            return "participant_missing";
        }
        setActiveMarker(mob, true);

        if (isPreemptedByHigherPriorityLease(mob)) {
            return "external_preemption";
        }
        if (dev.otectus.mcaactivities.ai.overhaul.VillagerContextBehaviorController.isStayActive(mob)) {
            return "player_order";
        }
        if (mob.hurtTime > 0 || mob.isSleeping() || McaCompat.isPanickingOrGrieving(mob)) {
            return "emergency_condition";
        }

        // Stagger expensive AABB monster scan & external detention check to 2 Hz per NPC (MA-017, MA-010)
        if (((level.getGameTime() + mob.getId()) % 10L) == 0L) {
            ActivityServices.EcosystemView eco = this.ecosystem;
            if (eco != null && eco.isInDangerOrRestrained(level, npcId)) {
                return "emergency_condition";
            }
            List<Monster> threats = level.getEntitiesOfClass(Monster.class,
                    new AABB(mob.blockPosition()).inflate(8.0),
                    m -> m.isAlive() && (m.getTarget() == mob || m.distanceToSqr(mob) < 25.0));
            if (!threats.isEmpty()) {
                return "hostile_threat_nearby";
            }
        }

        NpcBinding binding = activeBindings.get(npcId);
        if (binding == null) {
            LocationAnchorSnapshot loc = instance.getLocation();
            BlockPos dest = loc != null ? new BlockPos(loc.x(), loc.y(), loc.z()) : mob.blockPosition();
            binding = new NpcBinding(instance.getInstanceId(), dest, false, mob.getYRot());
            activeBindings.put(npcId, binding);
        }

        if (binding.orders.orderGiven(McaCompat.hasChoreOrFollowOrStay(mob), attended, isHeadedHome(mob))) {
            return "player_order";
        }

        if (!level.isLoaded(binding.targetPos)) {
            return "location_unloaded";
        }

        var record = instance.getParticipant(npcId);
        if (record == null) return null;

        double distSq = mob.blockPosition().distSqr(binding.targetPos);
        if (instance.getLifecycleState() == ActivityLifecycleState.TRAVELING) {
            if (attended) {
                mob.getNavigation().stop();
                mob.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            } else if (distSq <= 6.25) {
                mob.getNavigation().stop();
                mob.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                record.setState(ParticipantState.ARRIVED);
                binding.stuckTicks = 0;
                if (lookTarget != null) {
                    mob.getLookControl().setLookAt(lookTarget.getX() + 0.5, lookTarget.getY() + 0.9, lookTarget.getZ() + 0.5);
                }
            } else {
                if (mob.getNavigation().isDone() || (level.getGameTime() % 20L == 0L)) {
                    walkToTarget(mob, binding, walkSpeed);
                }
                if (Math.abs(distSq - binding.lastDistSq) < 0.15) {
                    binding.stuckTicks++;
                    if (binding.stuckTicks > 240) {
                        return "location_unreachable";
                    }
                } else {
                    binding.stuckTicks = 0;
                }
                binding.lastDistSq = distSq;
            }
        } else if (instance.getLifecycleState() == ActivityLifecycleState.ACTIVE) {
            record.setState(ParticipantState.ACTIVE);
            // Withdraw if non-walking NPC drifted far from the activity anchor (MA-010)
            if (!binding.walking && distSq > 32.0 * 32.0) {
                return "participant_drifted";
            }
            if (binding.shouldSit) {
                boolean seatStillValid = LocationDiscoveryService.isSeatableBlock(level.getBlockState(binding.targetPos));
                if (!seatStillValid) {
                    // Seat disappeared: gracefully stand at the board instead of aborting or floating.
                    if (mob.isPassenger()) {
                        seatingService.standUp(mob);
                    }
                    binding.shouldSit = false;
                } else if (!mob.isPassenger()) {
                    if (!seatingService.sitAt(level, mob, binding.targetPos, binding.facingYaw)) {
                        binding.shouldSit = false;
                    }
                }
            }
            if (binding.walking) {
                if (attended) {
                    mob.getNavigation().stop();
                    mob.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                } else if (distSq > 6.25 && (mob.getNavigation().isDone() || level.getGameTime() % 20L == 0L)) {
                    walkToTarget(mob, binding, walkSpeed);
                }
            } else if (!mob.isPassenger() && !attended) {
                // Harmonize brain WALK_TARGET during unseated active activities so StrollAroundPoi doesn't yank NPC away
                if (distSq <= 9.0) {
                    if (!isHeadedHome(mob)) {
                        mob.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                    }
                } else if (mob.getNavigation().isDone() || level.getGameTime() % 20L == 0L) {
                    walkToTarget(mob, binding, walkSpeed);
                }
            }
            if (lookTarget != null) {
                mob.getLookControl().setLookAt(lookTarget.getX() + 0.5, lookTarget.getY() + 0.9, lookTarget.getZ() + 0.5);
            }
        }
        return null;
    }

    public void updateTargetPos(UUID npcId, BlockPos nextTarget, boolean shouldSit, float yaw) {
        NpcBinding b = activeBindings.get(npcId);
        if (b != null) {
            NpcBinding next = new NpcBinding(b.instanceId, nextTarget, shouldSit, yaw, b.orders, true);
            next.propHandle = b.propHandle;
            activeBindings.put(npcId, next);
        }
    }

    private static void walkToTarget(Mob mob, NpcBinding binding, double speed) {
        mob.getBrain().setMemory(MemoryModuleType.WALK_TARGET,
                new WalkTarget(binding.targetPos, (float) speed, 2));
        mob.getNavigation().moveTo(binding.targetPos.getX() + 0.5, binding.targetPos.getY(),
                binding.targetPos.getZ() + 0.5, speed);
    }

    /** MCA's Go Home sets no state of its own, only a walk target at the villager's home in the same dimension. */
    public static boolean isHeadedHome(LivingEntity mob) {
        var brain = mob.getBrain();
        if (!brain.hasMemoryValue(MemoryModuleType.HOME) || !brain.hasMemoryValue(MemoryModuleType.WALK_TARGET)) {
            return false;
        }
        GlobalPos homeGlobal = brain.getMemory(MemoryModuleType.HOME).orElseThrow();
        if (mob.level() != null && homeGlobal.dimension() != null
                && !homeGlobal.dimension().equals(mob.level().dimension())) {
            return false;
        }
        BlockPos home = homeGlobal.pos();
        BlockPos target = brain.getMemory(MemoryModuleType.WALK_TARGET).orElseThrow().getTarget().currentBlockPosition();
        return target.closerThan(home, 2.5);
    }
}
