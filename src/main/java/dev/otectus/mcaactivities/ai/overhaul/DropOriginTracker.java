package dev.otectus.mcaactivities.ai.overhaul;

import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.logistics.DropEligibilityPolicy;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.lang.reflect.Field;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Tracks drop provenance (player deaths, intentional player tosses, villager drops), pickup delays,
 * exclusive ownership targets, and player proximity exclusion zones (Forge 1.20.1).
 */
public final class DropOriginTracker {
    public static final String NBT_PLAYER_DEATH_DROP = "mcaactivities:player_death_drop";
    public static final String NBT_PLAYER_TOSSED = "mcaactivities:player_tossed";
    public static final String NBT_OWNER_UUID = "mcaactivities:owner_uuid";
    public static final String NBT_DROP_TICK = "mcaactivities:drop_tick";
    public static final String NBT_VILLAGER_DROPPER = "mcaactivities:villager_dropper";
    public static final String NBT_VILLAGER_DROP_TICK = "mcaactivities:villager_drop_tick";

    private static volatile boolean itemEntityFieldsResolved;
    private static volatile Field targetField;
    private static volatile Field pickupDelayField;

    private DropOriginTracker() {}

    public static void markPlayerDeathDrops(ServerPlayer player, Collection<ItemEntity> drops, long gameTime) {
        if (player == null || drops == null || drops.isEmpty()) return;
        UUID pid = player.getUUID();
        for (ItemEntity drop : drops) {
            if (drop == null) continue;
            CompoundTag data = drop.getPersistentData();
            data.putBoolean(NBT_PLAYER_DEATH_DROP, true);
            data.putUUID(NBT_OWNER_UUID, pid);
            data.putLong(NBT_DROP_TICK, gameTime);
        }
    }

    public static void markPlayerTossedDrop(Player player, ItemEntity drop, long gameTime) {
        if (player == null || drop == null) return;
        CompoundTag data = drop.getPersistentData();
        data.putBoolean(NBT_PLAYER_TOSSED, true);
        data.putUUID(NBT_OWNER_UUID, player.getUUID());
        data.putLong(NBT_DROP_TICK, gameTime);
    }

    public static void markVillagerDropped(ItemEntity drop, UUID villagerId, long gameTime) {
        if (drop == null || villagerId == null) return;
        CompoundTag data = drop.getPersistentData();
        data.putUUID(NBT_VILLAGER_DROPPER, villagerId);
        data.putLong(NBT_VILLAGER_DROP_TICK, gameTime);
    }

    public static boolean isPlayerDeathDrop(ItemEntity drop) {
        if (drop == null) return false;
        CompoundTag data = drop.getPersistentData();
        if (data.getBoolean(NBT_PLAYER_DEATH_DROP)) return true;
        // Soft detection for common corpse/grave/tombstone drop tags
        return data.getBoolean("corpse_drop") || data.getBoolean("grave_drop")
                || data.contains("GraveOwner") || data.contains("mcacorpses:owner");
    }

    public static boolean isPlayerTossedOrOwned(ItemEntity drop) {
        if (drop == null) return false;
        CompoundTag data = drop.getPersistentData();
        if (data.getBoolean(NBT_PLAYER_TOSSED) || data.getBoolean(NBT_PLAYER_DEATH_DROP)) {
            return true;
        }
        Entity owner = drop.getOwner();
        return owner instanceof Player;
    }

    public static boolean isAnyPlayerNear(ServerLevel level, BlockPos pos, double radius) {
        if (level == null || pos == null || radius <= 0.0) return false;
        double rSq = radius * radius;
        double cx = pos.getX() + 0.5;
        double cy = pos.getY() + 0.5;
        double cz = pos.getZ() + 0.5;
        List<ServerPlayer> players = level.players();
        for (int i = 0; i < players.size(); i++) {
            ServerPlayer sp = players.get(i);
            if (!sp.isAlive() || sp.isSpectator()) continue;
            if (sp.distanceToSqr(cx, cy, cz) <= rSq) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks if a player-corpse entity (e.g. Corpse mod / MCA: Corpses) sits immediately beside the drop.
     */
    public static boolean isNearFreshCorpseEntity(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) return false;
        List<Entity> nearby = level.getEntities((Entity) null, new AABB(pos).inflate(3.0), e -> {
            if (!e.isAlive()) return false;
            String name = e.getType().toShortString().toLowerCase(java.util.Locale.ROOT);
            return name.contains("corpse") || name.contains("gravestone") || name.contains("tombstone");
        });
        return !nearby.isEmpty();
    }

    public static UUID getExclusiveTargetUuid(ItemEntity drop) {
        if (drop == null) return null;
        resolveItemEntityFields();
        Field f = targetField;
        if (f != null) {
            try {
                Object val = f.get(drop);
                if (val instanceof UUID u) return u;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    public static boolean hasInfinitePickupDelay(ItemEntity drop) {
        if (drop == null) return true;
        resolveItemEntityFields();
        Field f = pickupDelayField;
        if (f != null) {
            try {
                return f.getInt(drop) >= 32767;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    public static DropEligibilityPolicy.Config currentConfig() {
        return new DropEligibilityPolicy.Config(
                ActivitiesConfig.COMMON.abandonedDropGraceTicks.get(),
                ActivitiesConfig.COMMON.playerDropGraceTicks.get(),
                ActivitiesConfig.COMMON.protectPlayerDeathDrops.get(),
                ActivitiesConfig.COMMON.playerDeathDropGraceTicks.get(),
                600,
                100,
                ActivitiesConfig.COMMON.respectSettlementBoundaries.get()
        );
    }

    public static DropEligibilityPolicy.DropContext buildContext(ServerLevel level,
                                                                 ItemEntity drop,
                                                                 boolean insideSettlement,
                                                                 boolean reservedByOther,
                                                                 boolean unreachable,
                                                                 boolean villagerHasSpace,
                                                                 boolean itemIgnored) {
        if (level == null || drop == null || !drop.isAlive() || drop.isRemoved() || drop.getItem().isEmpty()) {
            return new DropEligibilityPolicy.DropContext(false, true, true, 0, false, false,
                    null, null, Long.MIN_VALUE, true, false, true, true, true, false, true);
        }
        BlockPos pos = drop.blockPosition();
        CompoundTag data = drop.getPersistentData();
        UUID villagerDropper = data.hasUUID(NBT_VILLAGER_DROPPER) ? data.getUUID(NBT_VILLAGER_DROPPER) : null;
        long villagerDropTick = data.contains(NBT_VILLAGER_DROP_TICK) ? data.getLong(NBT_VILLAGER_DROP_TICK) : Long.MIN_VALUE;

        boolean deathDrop = isPlayerDeathDrop(drop) || (isNearFreshCorpseEntity(level, pos) && drop.getAge() < 6000);
        boolean playerTossed = isPlayerTossedOrOwned(drop);
        double playerRadius = ActivitiesConfig.COMMON.playerExclusionRadius.get();
        boolean playerNear = isAnyPlayerNear(level, pos, playerRadius);

        boolean hazard = false;
        if (level.isLoaded(pos)) {
            BlockState st = level.getBlockState(pos);
            hazard = NavigationTags.isNavigationHazard(st)
                    || drop.isOnFire()
                    || drop.isInLava()
                    || !st.getFluidState().isEmpty();
        } else {
            hazard = true;
        }

        return new DropEligibilityPolicy.DropContext(
                true,
                drop.hasPickUpDelay(),
                hasInfinitePickupDelay(drop),
                Math.max(0, drop.getAge()),
                deathDrop,
                playerTossed,
                getExclusiveTargetUuid(drop),
                villagerDropper,
                villagerDropTick,
                playerNear,
                insideSettlement,
                hazard,
                reservedByOther,
                unreachable,
                villagerHasSpace,
                itemIgnored
        );
    }

    private static void resolveItemEntityFields() {
        if (itemEntityFieldsResolved) return;
        synchronized (DropOriginTracker.class) {
            if (itemEntityFieldsResolved) return;
            itemEntityFieldsResolved = true;
            // Supports both dev (Mojmap official) and production (Forge 1.20.1 SRG) field names
            for (String name : new String[]{"target", "f_265881_"}) {
                try {
                    Field f = ItemEntity.class.getDeclaredField(name);
                    f.setAccessible(true);
                    targetField = f;
                    break;
                } catch (Throwable ignored) {
                }
            }
            for (String name : new String[]{"pickupDelay", "f_31986_"}) {
                try {
                    Field f = ItemEntity.class.getDeclaredField(name);
                    f.setAccessible(true);
                    pickupDelayField = f;
                    break;
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
