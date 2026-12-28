package dev.otectus.mcaactivities.compat.mca;

import dev.otectus.mcaactivities.core.lifecycle.PersonalityNormalizer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.schedule.Activity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Fail-safe facade over McaHandles for querying MCA villagers, relationships, family trees,
 * villages, buildings, hearts, and delivering speech safely.
 */
public final class McaCompat {
    public static final String HOSTILE_PROXY_TAG = "mcamobcompat_hostile";
    private static final ResourceLocation MCA_GRIEVE_ACTIVITY_ID =
            ResourceLocation.fromNamespaceAndPath("mca", "grieve");
    private static volatile boolean grieveActivityResolved;
    private static volatile Activity cachedGrieveActivity;

    public record McaBuildingView(int id, String type, BlockPos center, BlockPos pos0, BlockPos pos1) {}
    public record McaVillageView(int id, String name, BlockPos center, int population, List<McaBuildingView> buildings) {}

    private McaCompat() {}

    public static boolean isMcaAvailable() {
        return McaHandles.isBound();
    }

    public static boolean isMcaVillager(Entity entity) {
        if (entity == null || McaHandles.VILLAGER_CLASS == null) {
            return false;
        }
        if (!McaHandles.VILLAGER_CLASS.isInstance(entity)) {
            return false;
        }
        return !entity.getTags().contains(HOSTILE_PROXY_TAG);
    }

    public static boolean isHostileMobCompatProxy(Entity entity) {
        return entity != null && entity.getTags().contains(HOSTILE_PROXY_TAG);
    }

    public static String getPersonalityName(Entity villager) {
        if (!isMcaVillager(villager)) return "";
        try {
            Object brain = McaHandles.GET_VILLAGER_BRAIN.invoke(villager);
            if (brain == null) return "";
            Object p = McaHandles.BRAIN_GET_PERSONALITY.invoke(brain);
            return normalizePersonalityObject(p);
        } catch (Throwable t) {
            return "";
        }
    }

    /**
     * Extracts and normalizes an MCA Personality instance across MCA 7.7.x and 7.8.x
     * (registry-backed {@code "mca:<id>"} or enum).
     */
    public static String normalizePersonalityObject(Object personality) {
        if (personality == null) return "";
        if (personality instanceof Enum<?> e) {
            return PersonalityNormalizer.normalize(e.name());
        }
        return PersonalityNormalizer.normalize(personality.toString());
    }

    public static String getProfessionId(Entity villager) {
        if (!isMcaVillager(villager)) return "";
        try {
            Object id = McaHandles.GET_PROFESSION_ID.invoke(villager);
            return id == null ? "" : id.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    public static String getAgeGroup(Entity villager) {
        if (!isMcaVillager(villager)) return "adult";
        try {
            Object age = McaHandles.GET_AGE_STATE.invoke(villager);
            if (age == null) {
                return (villager instanceof AgeableMob am && am.isBaby()) ? "child" : "adult";
            }
            String norm = age.toString().toLowerCase();
            if ("unassigned".equals(norm)) {
                return (villager instanceof AgeableMob am && am.isBaby()) ? "child" : "adult";
            }
            return norm;
        } catch (Throwable t) {
            return (villager instanceof AgeableMob am && am.isBaby()) ? "child" : "adult";
        }
    }

    public static Set<String> getTraitIds(Entity villager) {
        if (!isMcaVillager(villager)) return Set.of();
        try {
            Object traitsObj = McaHandles.GET_TRAITS.invoke(villager);
            if (traitsObj == null) return Set.of();
            Object raw = McaHandles.TRAITS_GET_TRAITS.invoke(traitsObj);
            if (!(raw instanceof Collection<?> col)) return Set.of();
            Set<String> out = new LinkedHashSet<>();
            for (Object trait : col) {
                Object idObj = McaHandles.resolution().has(McaBinding.TRAIT_GET_ID)
                        ? McaHandles.TRAIT_GET_ID.invoke(trait)
                        : McaHandles.TRAIT_ID_LEGACY.invoke(trait);
                if (idObj != null) out.add(idObj.toString());
            }
            return out;
        } catch (Throwable t) {
            return Set.of();
        }
    }

    public static boolean isPanickingOrGrieving(Entity villager) {
        if (!isMcaVillager(villager)) return false;
        try {
            Object brain = McaHandles.GET_VILLAGER_BRAIN.invoke(villager);
            if (brain != null && (boolean) McaHandles.BRAIN_IS_PANICKING.invoke(brain)) {
                return true;
            }
            if (villager instanceof LivingEntity le) {
                return isBrainPanickingOrGrieving(le);
            }
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Non-mutating check against Minecraft Brain activities for active panic or MCA grieving.
     * Never calls MCA's mutating/removed {@code VillagerBrain#shouldGrieve()}.
     */
    public static boolean isBrainPanickingOrGrieving(LivingEntity entity) {
        if (entity == null) return false;
        var brain = entity.getBrain();
        if (brain.isActive(Activity.PANIC)) {
            return true;
        }
        Activity grieve = resolveMcaGrieveActivity();
        if (grieve != null && brain.isActive(grieve)) {
            return true;
        }
        return brain.getActiveNonCoreActivity()
                .map(BuiltInRegistries.ACTIVITY::getKey)
                .map(rl -> "grieve".equals(rl.getPath()) || "panic".equals(rl.getPath()))
                .orElse(false);
    }

    private static Activity resolveMcaGrieveActivity() {
        if (!grieveActivityResolved) {
            try {
                cachedGrieveActivity = BuiltInRegistries.ACTIVITY.getOptional(MCA_GRIEVE_ACTIVITY_ID).orElse(null);
            } catch (Throwable ignored) {
                cachedGrieveActivity = null;
            }
            grieveActivityResolved = true;
        }
        return cachedGrieveActivity;
    }

    public static boolean hasChoreOrFollowOrStay(Entity villager) {
        if (!isMcaVillager(villager)) return false;
        try {
            Object brain = McaHandles.GET_VILLAGER_BRAIN.invoke(villager);
            if (brain == null) return false;
            Object job = McaHandles.BRAIN_GET_CURRENT_JOB.invoke(brain);
            if (job != null && !"NONE".equalsIgnoreCase(job.toString())) {
                return true;
            }
            if (McaHandles.resolution().has(McaBinding.BRAIN_GET_MOVE_STATE)) {
                Object ms = McaHandles.BRAIN_GET_MOVE_STATE.invoke(brain);
                if (ms != null && !"MOVE".equalsIgnoreCase(ms.toString())) {
                    return true;
                }
            }
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    public static String getMoveStateName(Entity villager) {
        if (!isMcaVillager(villager)) return "";
        try {
            if (!McaHandles.resolution().has(McaBinding.BRAIN_GET_MOVE_STATE)) return "";
            Object brain = McaHandles.GET_VILLAGER_BRAIN.invoke(villager);
            if (brain == null) return "";
            Object ms = McaHandles.BRAIN_GET_MOVE_STATE.invoke(brain);
            return ms == null ? "" : ms.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    public static void trySeekHome(Entity villager) {
        if (!isMcaVillager(villager)) return;
        try {
            if (!McaHandles.resolution().has(McaBinding.RESIDENCY_SEEK_HOME)) return;
            Object res = McaHandles.GET_RESIDENCY.invoke(villager);
            if (res != null) {
                McaHandles.RESIDENCY_SEEK_HOME.invoke(res);
            }
        } catch (Throwable ignored) {
        }
    }

    public static boolean isInteractingWithAnyPlayer(Entity villager) {
        if (!isMcaVillager(villager)) return false;
        try {
            if (McaHandles.resolution().has(McaBinding.GET_INTERACTING_PLAYER)) {
                Object interactions = McaHandles.GET_INTERACTIONS.invoke(villager);
                Object res = interactions == null ? null : McaHandles.GET_INTERACTING_PLAYER.invoke(interactions);
                if (res instanceof Optional<?> opt) {
                    return opt.isPresent();
                }
                return res != null;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static int getHearts(Entity villager, ServerPlayer player) {
        if (!isMcaVillager(villager) || player == null) return 0;
        try {
            Object brain = McaHandles.GET_VILLAGER_BRAIN.invoke(villager);
            if (brain == null) return 0;
            Object mem = McaHandles.BRAIN_GET_MEMORIES_FOR_PLAYER.invoke(brain, player);
            if (mem == null) return 0;
            return (int) McaHandles.MEMORIES_GET_HEARTS.invoke(mem);
        } catch (Throwable t) {
            return 0;
        }
    }

    public static void addHeartsAndMoodQuietly(Entity villager, ServerPlayer player, int heartDelta, int moodDelta) {
        if (!isMcaVillager(villager) || player == null) return;
        try {
            Object brain = McaHandles.GET_VILLAGER_BRAIN.invoke(villager);
            if (brain == null) return;
            if (heartDelta != 0) {
                Object mem = McaHandles.BRAIN_GET_MEMORIES_FOR_PLAYER.invoke(brain, player);
                if (mem != null) {
                    McaHandles.MEMORIES_MOD_HEARTS.invoke(mem, heartDelta);
                }
            }
            if (moodDelta != 0 && McaHandles.resolution().has(McaBinding.BRAIN_MODIFY_MOOD_VALUE)) {
                McaHandles.BRAIN_MODIFY_MOOD_VALUE.invoke(brain, moodDelta);
            }
        } catch (Throwable ignored) {
        }
    }

    public static boolean isRomanticOrSpouse(Entity villager, ServerPlayer player) {
        if (!isMcaVillager(villager) || player == null) return false;
        try {
            Object relOpt = McaHandles.REL_OF.invoke(villager);
            if (!(relOpt instanceof Optional<?> opt) || opt.isEmpty()) return false;
            Object rel = opt.get();
            if ((boolean) McaHandles.REL_IS_MARRIED_TO.invoke(rel, player.getUUID())) return true;
            if (McaHandles.resolution().has(McaBinding.REL_IS_ENGAGED_WITH)
                    && (boolean) McaHandles.REL_IS_ENGAGED_WITH.invoke(rel, player.getUUID())) return true;
            if (McaHandles.resolution().has(McaBinding.REL_IS_PROMISED_TO)
                    && (boolean) McaHandles.REL_IS_PROMISED_TO.invoke(rel, player.getUUID())) return true;
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static boolean areFamily(ServerLevel level, UUID entityA, UUID entityB) {
        if (level == null || entityA == null || entityB == null || !isMcaAvailable()) return false;
        try {
            Object tree = McaHandles.FAMILY_TREE_GET.invoke(level);
            if (tree == null) return false;
            Object optA = McaHandles.FAMILY_TREE_GET_OR_EMPTY.invoke(tree, entityA);
            if (!(optA instanceof Optional<?> opt) || opt.isEmpty()) return false;
            Object nodeA = opt.get();
            if (McaHandles.resolution().has(McaBinding.NODE_IS_RELATIVE)
                    && (boolean) McaHandles.NODE_IS_RELATIVE.invoke(nodeA, entityB)) {
                return true;
            }
            Object partner = McaHandles.NODE_PARTNER.invoke(nodeA);
            if (entityB.equals(partner)) return true;
            Object father = McaHandles.NODE_FATHER.invoke(nodeA);
            Object mother = McaHandles.NODE_MOTHER.invoke(nodeA);
            if (entityB.equals(father) || entityB.equals(mother)) return true;
            Object children = McaHandles.NODE_CHILDREN.invoke(nodeA);
            if (children instanceof Collection<?> col && col.contains(entityB)) return true;
            Object siblings = McaHandles.NODE_SIBLINGS.invoke(nodeA);
            if (siblings instanceof Collection<?> col && col.contains(entityB)) return true;
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static Optional<McaVillageView> findNearestVillage(ServerLevel level, BlockPos pos, int maxRadius) {
        if (level == null || pos == null || !isMcaAvailable()) return Optional.empty();
        try {
            Object mgr = McaHandles.VILLAGE_MANAGER_GET.invoke(level);
            if (mgr == null) return Optional.empty();
            Object vOpt = McaHandles.VILLAGE_MANAGER_FIND_NEAREST_POS.invoke(mgr, pos, maxRadius);
            if (!(vOpt instanceof Optional<?> opt) || opt.isEmpty()) return Optional.empty();
            return Optional.of(extractVillageView(opt.get()));
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    public static Optional<McaVillageView> getHomeVillage(Entity villager) {
        if (!isMcaVillager(villager)) return Optional.empty();
        try {
            Object res = McaHandles.GET_RESIDENCY.invoke(villager);
            if (res == null) return Optional.empty();
            Object vOpt = McaHandles.RESIDENCY_GET_HOME_VILLAGE.invoke(res);
            if (!(vOpt instanceof Optional<?> opt) || opt.isEmpty()) return Optional.empty();
            return Optional.of(extractVillageView(opt.get()));
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    public static Optional<BlockPos> getHomePos(Entity villager) {
        if (!isMcaVillager(villager)) return Optional.empty();
        try {
            Object res = McaHandles.GET_RESIDENCY.invoke(villager);
            if (res == null) return Optional.empty();
            Object hOpt = McaHandles.RESIDENCY_GET_HOME.invoke(res);
            if (hOpt instanceof Optional<?> opt && opt.isPresent() && opt.get() instanceof GlobalPos gp) {
                if (villager.level() != null && gp.dimension() != null
                        && !gp.dimension().equals(villager.level().dimension())) {
                    return Optional.empty();
                }
                return Optional.of(gp.pos());
            }
        } catch (Throwable ignored) {
        }
        return Optional.empty();
    }

    public static List<LivingEntity> getNearbyVillageResidents(ServerLevel level, BlockPos center, double radius) {
        List<LivingEntity> result = new ArrayList<>();
        if (level == null || center == null || !isMcaAvailable()) return result;
        List<Mob> mobs = level.getEntitiesOfClass(Mob.class,
                new net.minecraft.world.phys.AABB(center).inflate(radius),
                e -> isMcaVillager(e) && e.isAlive());
        result.addAll(mobs);
        return result;
    }

    public static void sayToPlayer(Entity villager, ServerPlayer player, MutableComponent text) {
        if (!isMcaVillager(villager) || player == null || text == null) return;
        try {
            McaHandles.SEND_CHAT_MESSAGE_COMPONENT.invoke(villager, text, player);
        } catch (Throwable t) {
            player.sendSystemMessage(Component.literal("<").append(villager.getDisplayName()).append("> ").append(text));
        }
    }

    public static void remember(Entity villager, String memoryKey, long ticks) {
        if (!isMcaVillager(villager) || memoryKey == null || memoryKey.isBlank()) return;
        try {
            Object ltm = McaHandles.GET_LONG_TERM_MEMORY.invoke(villager);
            if (ltm != null) {
                McaHandles.LTM_REMEMBER_FOR.invoke(ltm, memoryKey, ticks);
            }
        } catch (Throwable ignored) {
        }
    }

    private static McaVillageView extractVillageView(Object village) throws Throwable {
        int id = (int) McaHandles.VILLAGE_GET_ID.invoke(village);
        String name = (String) McaHandles.VILLAGE_GET_NAME.invoke(village);
        int pop = (int) McaHandles.VILLAGE_GET_POPULATION.invoke(village);
        Object centerObj = McaHandles.VILLAGE_GET_CENTER.invoke(village);
        BlockPos center = centerObj instanceof Vec3i v ? new BlockPos(v) : BlockPos.ZERO;
        List<McaBuildingView> bList = new ArrayList<>();
        Object bMapObj = McaHandles.VILLAGE_GET_BUILDINGS.invoke(village);
        if (bMapObj instanceof Map<?, ?> map) {
            for (Object b : map.values()) {
                int bid = (int) McaHandles.BUILDING_GET_ID.invoke(b);
                String btype = String.valueOf(McaHandles.BUILDING_GET_TYPE.invoke(b));
                Object bc = McaHandles.BUILDING_GET_CENTER.invoke(b);
                Object b0 = McaHandles.BUILDING_GET_POS0.invoke(b);
                Object b1 = McaHandles.BUILDING_GET_POS1.invoke(b);
                bList.add(new McaBuildingView(
                        bid, btype,
                        bc instanceof Vec3i v ? new BlockPos(v) : center,
                        b0 instanceof Vec3i v ? new BlockPos(v) : center,
                        b1 instanceof Vec3i v ? new BlockPos(v) : center));
            }
        }
        return new McaVillageView(id, name == null ? "Village" : name, center, pop, List.copyOf(bList));
    }
}
