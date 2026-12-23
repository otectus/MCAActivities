package dev.otectus.mcaactivities.ai;

import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.core.lifecycle.ActivityInstanceState;
import dev.otectus.mcaactivities.core.lifecycle.ActivityLifecycleState;
import dev.otectus.mcaactivities.core.lifecycle.LocationAnchorSnapshot;
import dev.otectus.mcaactivities.core.lifecycle.ParticipantState;
import dev.otectus.mcaactivities.location.LocationDiscoveryService;
import dev.otectus.mcaactivities.location.SeatingService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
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
 * Never teleports villagers, never permanently overrides MCA AI goals, gracefully falls back
 * from disappeared seats to standing, and cleans up seats/props on every exit path.
 */
public final class ActivityNpcController {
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

    public ActivityNpcController(SeatingService seatingService) {
        this.seatingService = seatingService;
    }

    public boolean isManagingNpc(UUID npcId) {
        return activeBindings.containsKey(npcId);
    }

    public void assignNpc(UUID npcId, UUID instanceId, BlockPos targetPos, boolean shouldSit, float facingYaw) {
        activeBindings.put(npcId, new NpcBinding(instanceId, targetPos, shouldSit, facingYaw));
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
            seatingService.standUp(le);
            if (binding != null && binding.propHandle != null) {
                binding.propHandle.restore(le);
            }
            // MCA sends a villager home with a single walk target; stopping now would make the brain drop it.
            if (le instanceof Mob mob && !isHeadedHome(mob)) {
                mob.getNavigation().stop();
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
     * disappears), facing, and emergency hazards.
     * Returns an interrupt reason if the activity must immediately terminate.
     */
    public String tickParticipant(ServerLevel level, ActivityInstanceState instance, UUID npcId,
                                  double walkSpeed, BlockPos lookTarget, boolean attended) {
        Entity raw = level.getEntity(npcId);
        if (!(raw instanceof Mob mob) || !mob.isAlive() || mob.isRemoved()) {
            return "participant_missing";
        }
        if (mob.hurtTime > 0 || mob.isSleeping() || McaCompat.isPanickingOrGrieving(mob)) {
            return "emergency_condition";
        }
        List<Monster> threats = level.getEntitiesOfClass(Monster.class,
                new AABB(mob.blockPosition()).inflate(8.0),
                m -> m.isAlive() && (m.getTarget() == mob || m.distanceToSqr(mob) < 25.0));
        if (!threats.isEmpty()) {
            return "hostile_threat_nearby";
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
            } else if (distSq <= 6.25) {
                mob.getNavigation().stop();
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
                } else if (distSq > 6.25 && (mob.getNavigation().isDone() || level.getGameTime() % 20L == 0L)) {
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
        mob.getNavigation().moveTo(binding.targetPos.getX() + 0.5, binding.targetPos.getY(),
                binding.targetPos.getZ() + 0.5, speed);
    }

    /** MCA's Go Home sets no state of its own, only a walk target at the villager's home. */
    public static boolean isHeadedHome(LivingEntity mob) {
        var brain = mob.getBrain();
        if (!brain.hasMemoryValue(MemoryModuleType.HOME) || !brain.hasMemoryValue(MemoryModuleType.WALK_TARGET)) {
            return false;
        }
        BlockPos home = brain.getMemory(MemoryModuleType.HOME).orElseThrow().pos();
        BlockPos target = brain.getMemory(MemoryModuleType.WALK_TARGET).orElseThrow().getTarget().currentBlockPosition();
        return target.closerThan(home, 2.5);
    }
}
