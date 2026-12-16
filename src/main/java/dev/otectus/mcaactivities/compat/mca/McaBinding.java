package dev.otectus.mcaactivities.compat.mca;

import dev.otectus.mcaactivities.McaActivitiesMod;
import net.minecraft.server.level.ServerLevel;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Runtime reflective binding for Minecraft Comes Alive: Reborn across all known package roots
 * without static class linkage.
 */
public final class McaBinding {
    private static final String[] CANDIDATE_ROOTS = {
            "neoforge.net.conczin.mca.",
            "neoforge.net.mca.",
            "net.conczin.mca.",
            "net.mca.",
            "forge.net.conczin.mca.",
            "forge.net.mca.",
    };

    private static final String PROBE_CLASS = "entity.VillagerEntityMCA";
    private static final String[] MCA_MARKER_RESOURCES = {
            "mca.png", "mca.classtweaker", "mca.mixins.json", "neoforge-mca.mixin.json", "forge-mca.mixin.json", "fabric-mca.mixin.json"
    };

    public enum Status {
        ABSENT,
        UNBINDABLE,
        PARTIAL,
        BOUND
    }

    private enum Kind { CLASS, VIRTUAL, STATIC, GETTER, OPTIONAL_VIRTUAL, OPTIONAL_GETTER }

    public static final class Member {
        private final Kind kind;
        private final String ownerRelative;
        private final String name;
        private final Class<?> returnType;
        private final int arity;
        private final Class<?> firstParamHint;
        private final boolean required;

        private Member(Kind kind, String ownerRelative, String name, Class<?> returnType, int arity,
                       Class<?> firstParamHint, boolean required) {
            this.kind = kind;
            this.ownerRelative = ownerRelative;
            this.name = name;
            this.returnType = returnType;
            this.arity = arity;
            this.firstParamHint = firstParamHint;
            this.required = required;
        }

        public boolean required() { return required; }

        @Override
        public String toString() {
            return switch (kind) {
                case CLASS -> ownerRelative;
                case GETTER, OPTIONAL_GETTER -> ownerRelative + "." + name;
                default -> ownerRelative + "#" + name + "/" + arity;
            };
        }

        private MethodType erasedType() {
            int params = switch (kind) {
                case VIRTUAL, OPTIONAL_VIRTUAL, GETTER, OPTIONAL_GETTER -> arity + 1;
                case STATIC -> arity;
                case CLASS -> 0;
            };
            return MethodType.methodType(returnType, Collections.nCopies(params, Object.class));
        }
    }

    private static Member cls(String rel) { return new Member(Kind.CLASS, rel, "<class>", void.class, 0, null, true); }
    private static Member virtual(String rel, String name, Class<?> ret, int arity) {
        return new Member(Kind.VIRTUAL, rel, name, ret, arity, null, true);
    }
    private static Member virtual(String rel, String name, Class<?> ret, int arity, Class<?> hint) {
        return new Member(Kind.VIRTUAL, rel, name, ret, arity, hint, true);
    }
    private static Member optionalVirtual(String rel, String name, Class<?> ret, int arity) {
        return new Member(Kind.OPTIONAL_VIRTUAL, rel, name, ret, arity, null, false);
    }
    private static Member statik(String rel, String name, Class<?> ret, int arity) {
        return new Member(Kind.STATIC, rel, name, ret, arity, null, true);
    }
    private static Member optionalGetter(String rel, String field) {
        return new Member(Kind.OPTIONAL_GETTER, rel, field, Object.class, 0, null, false);
    }

    private static final String C_VILLAGER = "entity.VillagerEntityMCA";
    private static final String C_VILLAGER_LIKE = "entity.VillagerLike";
    private static final String C_COMMAND_HANDLER = "entity.interaction.EntityCommandHandler";
    private static final String C_BRAIN = "entity.ai.brain.VillagerBrain";
    private static final String C_MEMORIES = "entity.ai.Memories";
    private static final String C_MOOD = "entity.ai.Mood";
    private static final String C_LTM = "entity.ai.LongTermMemory";
    private static final String C_RESIDENCY = "entity.ai.Residency";
    private static final String C_TRAITS = "entity.ai.Traits";
    private static final String C_TRAIT = "entity.ai.Traits$Trait";
    private static final String C_RELATIONSHIP = "entity.ai.relationship.EntityRelationship";
    private static final String C_FAMILY_TREE = "server.world.data.FamilyTree";
    private static final String C_FAMILY_NODE = "server.world.data.FamilyTreeNode";
    private static final String C_VILLAGE_MANAGER = "server.world.data.VillageManager";
    private static final String C_VILLAGE = "server.world.data.Village";
    private static final String C_BUILDING = "server.world.data.Building";

    public static final Member VILLAGER_CLASS = cls(C_VILLAGER);
    public static final Member VILLAGER_LIKE_CLASS = cls(C_VILLAGER_LIKE);

    public static final Member GET_VILLAGER_BRAIN = virtual(C_VILLAGER, "getVillagerBrain", Object.class, 0);
    public static final Member GET_LONG_TERM_MEMORY = virtual(C_VILLAGER, "getLongTermMemory", Object.class, 0);
    public static final Member GET_RESIDENCY = virtual(C_VILLAGER, "getResidency", Object.class, 0);
    public static final Member GET_PROFESSION_ID = virtual(C_VILLAGER, "getProfessionId", Object.class, 0);
    public static final Member GET_PROFESSION_NAME = virtual(C_VILLAGER_LIKE, "getProfessionName", Object.class, 0);
    public static final Member GET_AGE_STATE = virtual(C_VILLAGER_LIKE, "getAgeState", Object.class, 0);
    public static final Member GET_TRAITS = virtual(C_VILLAGER, "getTraits", Object.class, 0);
    public static final Member TRAITS_GET_TRAITS = virtual(C_TRAITS, "getTraits", Object.class, 0);
    public static final Member TRAIT_GET_ID = optionalVirtual(C_TRAIT, "getId", Object.class, 0);
    public static final Member TRAIT_ID_LEGACY = optionalVirtual(C_TRAIT, "id", Object.class, 0);
    public static final Member GET_VILLAGER_INVENTORY = optionalVirtual(C_VILLAGER, "getInventory", Object.class, 0);
    public static final Member VILLAGER_INVENTORY_FIELD = optionalGetter(C_VILLAGER, "inventory");
    public static final Member GET_INTERACTIONS = virtual(C_VILLAGER, "getInteractions", Object.class, 0);
    public static final Member GET_INTERACTING_PLAYER = virtual(C_COMMAND_HANDLER, "getInteractingPlayer", Object.class, 0);
    public static final Member SEND_CHAT_MESSAGE_COMPONENT = virtual(C_VILLAGER, "sendChatMessage", Object.class, 2);

    public static final Member BRAIN_GET_MEMORIES_FOR_PLAYER = virtual(C_BRAIN, "getMemoriesForPlayer", Object.class, 1);
    public static final Member BRAIN_REWARD_HEARTS = virtual(C_BRAIN, "rewardHearts", void.class, 2);
    public static final Member BRAIN_GET_PERSONALITY = virtual(C_BRAIN, "getPersonality", Object.class, 0);
    public static final Member BRAIN_GET_MOOD = virtual(C_BRAIN, "getMood", Object.class, 0);
    public static final Member BRAIN_GET_MOOD_VALUE = optionalVirtual(C_BRAIN, "getMoodValue", int.class, 0);
    public static final Member BRAIN_MODIFY_MOOD_VALUE = optionalVirtual(C_BRAIN, "modifyMoodValue", void.class, 1);
    public static final Member BRAIN_IS_PANICKING = virtual(C_BRAIN, "isPanicking", boolean.class, 0);
    public static final Member BRAIN_SHOULD_GRIEVE = optionalVirtual(C_BRAIN, "shouldGrieve", boolean.class, 0);
    public static final Member BRAIN_GET_CURRENT_JOB = virtual(C_BRAIN, "getCurrentJob", Object.class, 0);
    public static final Member BRAIN_GET_MOVE_STATE = optionalVirtual(C_BRAIN, "getMoveState", Object.class, 0);

    public static final Member MEMORIES_GET_HEARTS = virtual(C_MEMORIES, "getHearts", int.class, 0);
    public static final Member MEMORIES_MOD_HEARTS = virtual(C_MEMORIES, "modHearts", void.class, 1);
    public static final Member MOOD_GET_NAME = virtual(C_MOOD, "getName", String.class, 0);

    public static final Member LTM_REMEMBER_FOR = virtual(C_LTM, "remember", void.class, 2);
    public static final Member LTM_HAS_MEMORY = virtual(C_LTM, "hasMemory", boolean.class, 1);

    public static final Member RESIDENCY_GET_HOME_VILLAGE = virtual(C_RESIDENCY, "getHomeVillage", Object.class, 0);
    public static final Member RESIDENCY_GET_WORKPLACE = virtual(C_RESIDENCY, "getWorkplace", Object.class, 0);
    public static final Member RESIDENCY_GET_HOME = virtual(C_RESIDENCY, "getHome", Object.class, 0);

    public static final Member REL_OF = statik(C_RELATIONSHIP, "of", Object.class, 1);
    public static final Member REL_IS_MARRIED = virtual(C_RELATIONSHIP, "isMarried", boolean.class, 0);
    public static final Member REL_IS_MARRIED_TO = virtual(C_RELATIONSHIP, "isMarriedTo", boolean.class, 1);
    public static final Member REL_IS_ENGAGED_WITH = optionalVirtual(C_RELATIONSHIP, "isEngagedWith", boolean.class, 1);
    public static final Member REL_IS_PROMISED_TO = optionalVirtual(C_RELATIONSHIP, "isPromisedTo", boolean.class, 1);
    public static final Member REL_GET_PARTNER_UUID = virtual(C_RELATIONSHIP, "getPartnerUUID", Object.class, 0);

    public static final Member FAMILY_TREE_GET = statik(C_FAMILY_TREE, "get", Object.class, 1);
    public static final Member FAMILY_TREE_GET_OR_EMPTY = virtual(C_FAMILY_TREE, "getOrEmpty", Object.class, 1);
    public static final Member NODE_IS_RELATIVE = optionalVirtual(C_FAMILY_NODE, "isRelative", boolean.class, 1);
    public static final Member NODE_IS_BLOOD_RELATIVE = optionalVirtual(C_FAMILY_NODE, "isBloodRelative", boolean.class, 1);
    public static final Member NODE_CHILDREN = virtual(C_FAMILY_NODE, "children", Object.class, 0);
    public static final Member NODE_SIBLINGS = virtual(C_FAMILY_NODE, "siblings", Object.class, 0);
    public static final Member NODE_PARTNER = virtual(C_FAMILY_NODE, "partner", Object.class, 0);
    public static final Member NODE_FATHER = virtual(C_FAMILY_NODE, "father", Object.class, 0);
    public static final Member NODE_MOTHER = virtual(C_FAMILY_NODE, "mother", Object.class, 0);
    public static final Member NODE_IS_DECEASED = virtual(C_FAMILY_NODE, "isDeceased", boolean.class, 0);

    public static final Member VILLAGE_MANAGER_GET = statik(C_VILLAGE_MANAGER, "get", Object.class, 1);
    public static final Member VILLAGE_MANAGER_FIND_NEAREST_ENTITY = virtual(C_VILLAGE_MANAGER, "findNearestVillage", Object.class, 1);
    public static final Member VILLAGE_MANAGER_FIND_NEAREST_POS = virtual(C_VILLAGE_MANAGER, "findNearestVillage", Object.class, 2);

    public static final Member VILLAGE_GET_ID = virtual(C_VILLAGE, "getId", int.class, 0);
    public static final Member VILLAGE_GET_NAME = virtual(C_VILLAGE, "getName", String.class, 0);
    public static final Member VILLAGE_GET_CENTER = optionalVirtual(C_VILLAGE, "getCenter", Object.class, 0);
    public static final Member VILLAGE_GET_POPULATION = virtual(C_VILLAGE, "getPopulation", int.class, 0);
    public static final Member VILLAGE_GET_RESIDENTS = virtual(C_VILLAGE, "getResidents", List.class, 1, ServerLevel.class);
    public static final Member VILLAGE_GET_RESIDENTS_UUIDS = virtual(C_VILLAGE, "getResidentsUUIDs", Object.class, 0);
    public static final Member VILLAGE_GET_RESIDENT_NAMES = virtual(C_VILLAGE, "getResidentNames", Map.class, 0);
    public static final Member VILLAGE_GET_BUILDINGS = virtual(C_VILLAGE, "getBuildings", Map.class, 0);
    public static final Member VILLAGE_GET_BUILDING_AT = virtual(C_VILLAGE, "getBuildingAt", Object.class, 1);

    public static final Member BUILDING_GET_ID = virtual(C_BUILDING, "getId", int.class, 0);
    public static final Member BUILDING_GET_TYPE = virtual(C_BUILDING, "getType", String.class, 0);
    public static final Member BUILDING_GET_CENTER = virtual(C_BUILDING, "getCenter", Object.class, 0);
    public static final Member BUILDING_GET_POS0 = virtual(C_BUILDING, "getPos0", Object.class, 0);
    public static final Member BUILDING_GET_POS1 = virtual(C_BUILDING, "getPos1", Object.class, 0);
    public static final Member BUILDING_CONTAINS_POS = virtual(C_BUILDING, "containsPos", boolean.class, 1);

    public static final List<Member> MANIFEST = List.of(
            VILLAGER_CLASS, VILLAGER_LIKE_CLASS,
            GET_VILLAGER_BRAIN, GET_LONG_TERM_MEMORY, GET_RESIDENCY, GET_PROFESSION_ID, GET_PROFESSION_NAME, GET_AGE_STATE,
            GET_TRAITS, TRAITS_GET_TRAITS, TRAIT_GET_ID, TRAIT_ID_LEGACY, GET_VILLAGER_INVENTORY, VILLAGER_INVENTORY_FIELD,
            GET_INTERACTIONS, GET_INTERACTING_PLAYER, SEND_CHAT_MESSAGE_COMPONENT,
            BRAIN_GET_MEMORIES_FOR_PLAYER, BRAIN_REWARD_HEARTS, BRAIN_GET_PERSONALITY, BRAIN_GET_MOOD,
            BRAIN_GET_MOOD_VALUE, BRAIN_MODIFY_MOOD_VALUE, BRAIN_IS_PANICKING, BRAIN_SHOULD_GRIEVE,
            BRAIN_GET_CURRENT_JOB, BRAIN_GET_MOVE_STATE,
            MEMORIES_GET_HEARTS, MEMORIES_MOD_HEARTS, MOOD_GET_NAME,
            LTM_REMEMBER_FOR, LTM_HAS_MEMORY,
            RESIDENCY_GET_HOME_VILLAGE, RESIDENCY_GET_WORKPLACE, RESIDENCY_GET_HOME,
            REL_OF, REL_IS_MARRIED, REL_IS_MARRIED_TO, REL_IS_ENGAGED_WITH, REL_IS_PROMISED_TO, REL_GET_PARTNER_UUID,
            FAMILY_TREE_GET, FAMILY_TREE_GET_OR_EMPTY, NODE_IS_RELATIVE, NODE_IS_BLOOD_RELATIVE,
            NODE_CHILDREN, NODE_SIBLINGS, NODE_PARTNER, NODE_FATHER, NODE_MOTHER, NODE_IS_DECEASED,
            VILLAGE_MANAGER_GET, VILLAGE_MANAGER_FIND_NEAREST_ENTITY, VILLAGE_MANAGER_FIND_NEAREST_POS,
            VILLAGE_GET_ID, VILLAGE_GET_NAME, VILLAGE_GET_CENTER, VILLAGE_GET_POPULATION,
            VILLAGE_GET_RESIDENTS, VILLAGE_GET_RESIDENTS_UUIDS, VILLAGE_GET_RESIDENT_NAMES,
            VILLAGE_GET_BUILDINGS, VILLAGE_GET_BUILDING_AT,
            BUILDING_GET_ID, BUILDING_GET_TYPE, BUILDING_GET_CENTER, BUILDING_GET_POS0, BUILDING_GET_POS1, BUILDING_CONTAINS_POS
    );

    public static final class Resolution {
        private final Status status;
        private final String root;
        private final Map<Member, Object> resolved;
        private final List<String> unresolvedRequired;
        private final List<String> unresolvedOptional;

        private Resolution(Status status, String root, Map<Member, Object> resolved,
                           List<String> unresolvedRequired, List<String> unresolvedOptional) {
            this.status = status;
            this.root = root;
            this.resolved = resolved;
            this.unresolvedRequired = List.copyOf(unresolvedRequired);
            this.unresolvedOptional = List.copyOf(unresolvedOptional);
        }

        public Status status() { return status; }
        public String root() { return root; }
        public List<String> unresolvedRequired() { return unresolvedRequired; }
        public List<String> unresolvedOptional() { return unresolvedOptional; }

        public Class<?> cls(Member member) {
            Object v = resolved.get(member);
            return v instanceof Class<?> c ? c : null;
        }

        public MethodHandle handle(Member member) {
            Object v = resolved.get(member);
            return v instanceof MethodHandle h ? h : MethodHandles.empty(member.erasedType());
        }

        public boolean has(Member member) {
            return resolved.get(member) instanceof MethodHandle;
        }
    }

    public static Resolution absent() {
        return new Resolution(Status.ABSENT, null, Map.of(), List.of(), List.of());
    }

    public static Resolution resolveAgainst(ClassLoader loader) {
        String root = probeRoot(loader);
        if (root == null) {
            return new Resolution(mcaOnClasspath(loader) ? Status.UNBINDABLE : Status.ABSENT,
                    null, new IdentityHashMap<>(), new ArrayList<>(), new ArrayList<>());
        }
        Map<Member, Object> resolved = new IdentityHashMap<>();
        List<String> missingReq = new ArrayList<>();
        List<String> missingOpt = new ArrayList<>();
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        Map<String, Class<?>> classes = new HashMap<>();

        for (Member member : MANIFEST) {
            try {
                Class<?> owner = classes.computeIfAbsent(member.ownerRelative, rel -> loadOrNull(loader, root + rel));
                if (owner == null) {
                    (member.required ? missingReq : missingOpt).add(member.toString());
                    continue;
                }
                Object value = switch (member.kind) {
                    case CLASS -> owner;
                    case GETTER, OPTIONAL_GETTER -> bindGetter(lookup, owner, member);
                    default -> bindMethod(lookup, owner, member);
                };
                if (value == null) {
                    (member.required ? missingReq : missingOpt).add(member.toString());
                } else {
                    resolved.put(member, value);
                }
            } catch (Throwable t) {
                (member.required ? missingReq : missingOpt).add(member.toString());
            }
        }
        Status status = missingReq.isEmpty() ? Status.BOUND : Status.PARTIAL;
        return new Resolution(status, root, resolved, missingReq, missingOpt);
    }

    private static String probeRoot(ClassLoader loader) {
        for (String root : CANDIDATE_ROOTS) {
            if (loadOrNull(loader, root + PROBE_CLASS) != null) {
                return root;
            }
        }
        return null;
    }

    private static boolean mcaOnClasspath(ClassLoader loader) {
        if (loader == null) return false;
        for (String marker : MCA_MARKER_RESOURCES) {
            if (loader.getResource(marker) != null) return true;
        }
        return false;
    }

    private static Class<?> loadOrNull(ClassLoader loader, String name) {
        try {
            return Class.forName(name, false, loader);
        } catch (Throwable t) {
            return null;
        }
    }

    private static MethodHandle bindMethod(MethodHandles.Lookup lookup, Class<?> owner, Member member) {
        Method match = null;
        for (Method candidate : owner.getMethods()) {
            if (candidate.isBridge()
                    || !candidate.getName().equals(member.name)
                    || candidate.getParameterCount() != member.arity
                    || Modifier.isStatic(candidate.getModifiers()) != (member.kind == Kind.STATIC)) {
                continue;
            }
            if (member.firstParamHint != null
                    && (member.arity == 0 || !candidate.getParameterTypes()[0].equals(member.firstParamHint))) {
                continue;
            }
            match = candidate;
            break;
        }
        if (match == null) return null;
        try {
            match.setAccessible(true);
            return lookup.unreflect(match).asFixedArity().asType(member.erasedType());
        } catch (Throwable t) {
            return null;
        }
    }

    private static MethodHandle bindGetter(MethodHandles.Lookup lookup, Class<?> owner, Member member) {
        try {
            Field field = findField(owner, member.name);
            if (field == null || Modifier.isStatic(field.getModifiers())) {
                return null;
            }
            field.setAccessible(true);
            return lookup.unreflectGetter(field).asFixedArity().asType(member.erasedType());
        } catch (Throwable t) {
            return null;
        }
    }

    private static Field findField(Class<?> owner, String name) {
        try {
            return owner.getField(name);
        } catch (NoSuchFieldException ignored) {
        }
        for (Class<?> c = owner; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                return c.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
            }
        }
        return null;
    }

    private static boolean logged;

    private McaBinding() {}

    public static synchronized void init() {
        if (logged) return;
        logged = true;
        Resolution r = McaHandles.resolution();
        switch (r.status()) {
            case BOUND -> McaActivitiesMod.LOGGER.info("[MCA: Activities] Bound to MCA Reborn at '{}' ({} members).",
                    r.root(), MANIFEST.size());
            case PARTIAL -> McaActivitiesMod.LOGGER.warn("[MCA: Activities] Partially bound to MCA Reborn at '{}'; missing required={}",
                    r.root(), r.unresolvedRequired());
            case UNBINDABLE -> McaActivitiesMod.LOGGER.error("[MCA: Activities] MCA Reborn detected on classpath, but no package root matched {}.",
                    String.join(", ", CANDIDATE_ROOTS));
            case ABSENT -> McaActivitiesMod.LOGGER.info("[MCA: Activities] MCA Reborn not present on classpath.");
        }
    }
}
