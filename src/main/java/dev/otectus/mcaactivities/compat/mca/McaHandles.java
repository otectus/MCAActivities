package dev.otectus.mcaactivities.compat.mca;

import java.lang.invoke.MethodHandle;

/**
 * Constant-foldable resolved MethodHandle table for MCA Reborn.
 */
public final class McaHandles {
    private static final McaBinding.Resolution RESOLUTION;

    static {
        McaBinding.Resolution resolved;
        try {
            resolved = McaBinding.resolveAgainst(McaBinding.class.getClassLoader());
        } catch (Throwable t) {
            resolved = McaBinding.absent();
        }
        RESOLUTION = resolved;
    }

    public static final Class<?> VILLAGER_CLASS = RESOLUTION.cls(McaBinding.VILLAGER_CLASS);
    public static final Class<?> VILLAGER_LIKE_CLASS = RESOLUTION.cls(McaBinding.VILLAGER_LIKE_CLASS);

    public static final MethodHandle GET_VILLAGER_BRAIN = RESOLUTION.handle(McaBinding.GET_VILLAGER_BRAIN);
    public static final MethodHandle GET_LONG_TERM_MEMORY = RESOLUTION.handle(McaBinding.GET_LONG_TERM_MEMORY);
    public static final MethodHandle GET_RESIDENCY = RESOLUTION.handle(McaBinding.GET_RESIDENCY);
    public static final MethodHandle GET_PROFESSION_ID = RESOLUTION.handle(McaBinding.GET_PROFESSION_ID);
    public static final MethodHandle GET_PROFESSION_NAME = RESOLUTION.handle(McaBinding.GET_PROFESSION_NAME);
    public static final MethodHandle GET_AGE_STATE = RESOLUTION.handle(McaBinding.GET_AGE_STATE);
    public static final MethodHandle GET_TRAITS = RESOLUTION.handle(McaBinding.GET_TRAITS);
    public static final MethodHandle TRAITS_GET_TRAITS = RESOLUTION.handle(McaBinding.TRAITS_GET_TRAITS);
    public static final MethodHandle TRAIT_GET_ID = RESOLUTION.handle(McaBinding.TRAIT_GET_ID);
    public static final MethodHandle TRAIT_ID_LEGACY = RESOLUTION.handle(McaBinding.TRAIT_ID_LEGACY);
    public static final MethodHandle GET_INTERACTIONS = RESOLUTION.handle(McaBinding.GET_INTERACTIONS);
    public static final MethodHandle GET_INTERACTING_PLAYER = RESOLUTION.handle(McaBinding.GET_INTERACTING_PLAYER);
    public static final MethodHandle SEND_CHAT_MESSAGE_COMPONENT = RESOLUTION.handle(McaBinding.SEND_CHAT_MESSAGE_COMPONENT);

    public static final MethodHandle BRAIN_GET_MEMORIES_FOR_PLAYER = RESOLUTION.handle(McaBinding.BRAIN_GET_MEMORIES_FOR_PLAYER);
    public static final MethodHandle BRAIN_REWARD_HEARTS = RESOLUTION.handle(McaBinding.BRAIN_REWARD_HEARTS);
    public static final MethodHandle BRAIN_GET_PERSONALITY = RESOLUTION.handle(McaBinding.BRAIN_GET_PERSONALITY);
    public static final MethodHandle BRAIN_GET_MOOD = RESOLUTION.handle(McaBinding.BRAIN_GET_MOOD);
    public static final MethodHandle BRAIN_GET_MOOD_VALUE = RESOLUTION.handle(McaBinding.BRAIN_GET_MOOD_VALUE);
    public static final MethodHandle BRAIN_MODIFY_MOOD_VALUE = RESOLUTION.handle(McaBinding.BRAIN_MODIFY_MOOD_VALUE);
    public static final MethodHandle BRAIN_IS_PANICKING = RESOLUTION.handle(McaBinding.BRAIN_IS_PANICKING);
    public static final MethodHandle BRAIN_SHOULD_GRIEVE = RESOLUTION.handle(McaBinding.BRAIN_SHOULD_GRIEVE);
    public static final MethodHandle BRAIN_GET_CURRENT_JOB = RESOLUTION.handle(McaBinding.BRAIN_GET_CURRENT_JOB);
    public static final MethodHandle BRAIN_GET_MOVE_STATE = RESOLUTION.handle(McaBinding.BRAIN_GET_MOVE_STATE);

    public static final MethodHandle MEMORIES_GET_HEARTS = RESOLUTION.handle(McaBinding.MEMORIES_GET_HEARTS);
    public static final MethodHandle MEMORIES_MOD_HEARTS = RESOLUTION.handle(McaBinding.MEMORIES_MOD_HEARTS);
    public static final MethodHandle MOOD_GET_NAME = RESOLUTION.handle(McaBinding.MOOD_GET_NAME);

    public static final MethodHandle LTM_REMEMBER_FOR = RESOLUTION.handle(McaBinding.LTM_REMEMBER_FOR);
    public static final MethodHandle LTM_HAS_MEMORY = RESOLUTION.handle(McaBinding.LTM_HAS_MEMORY);

    public static final MethodHandle RESIDENCY_GET_HOME_VILLAGE = RESOLUTION.handle(McaBinding.RESIDENCY_GET_HOME_VILLAGE);
    public static final MethodHandle RESIDENCY_GET_WORKPLACE = RESOLUTION.handle(McaBinding.RESIDENCY_GET_WORKPLACE);
    public static final MethodHandle RESIDENCY_GET_HOME = RESOLUTION.handle(McaBinding.RESIDENCY_GET_HOME);

    public static final MethodHandle REL_OF = RESOLUTION.handle(McaBinding.REL_OF);
    public static final MethodHandle REL_IS_MARRIED = RESOLUTION.handle(McaBinding.REL_IS_MARRIED);
    public static final MethodHandle REL_IS_MARRIED_TO = RESOLUTION.handle(McaBinding.REL_IS_MARRIED_TO);
    public static final MethodHandle REL_IS_ENGAGED_WITH = RESOLUTION.handle(McaBinding.REL_IS_ENGAGED_WITH);
    public static final MethodHandle REL_IS_PROMISED_TO = RESOLUTION.handle(McaBinding.REL_IS_PROMISED_TO);
    public static final MethodHandle REL_GET_PARTNER_UUID = RESOLUTION.handle(McaBinding.REL_GET_PARTNER_UUID);

    public static final MethodHandle FAMILY_TREE_GET = RESOLUTION.handle(McaBinding.FAMILY_TREE_GET);
    public static final MethodHandle FAMILY_TREE_GET_OR_EMPTY = RESOLUTION.handle(McaBinding.FAMILY_TREE_GET_OR_EMPTY);
    public static final MethodHandle NODE_IS_RELATIVE = RESOLUTION.handle(McaBinding.NODE_IS_RELATIVE);
    public static final MethodHandle NODE_IS_BLOOD_RELATIVE = RESOLUTION.handle(McaBinding.NODE_IS_BLOOD_RELATIVE);
    public static final MethodHandle NODE_CHILDREN = RESOLUTION.handle(McaBinding.NODE_CHILDREN);
    public static final MethodHandle NODE_SIBLINGS = RESOLUTION.handle(McaBinding.NODE_SIBLINGS);
    public static final MethodHandle NODE_PARTNER = RESOLUTION.handle(McaBinding.NODE_PARTNER);
    public static final MethodHandle NODE_FATHER = RESOLUTION.handle(McaBinding.NODE_FATHER);
    public static final MethodHandle NODE_MOTHER = RESOLUTION.handle(McaBinding.NODE_MOTHER);
    public static final MethodHandle NODE_IS_DECEASED = RESOLUTION.handle(McaBinding.NODE_IS_DECEASED);

    public static final MethodHandle VILLAGE_MANAGER_GET = RESOLUTION.handle(McaBinding.VILLAGE_MANAGER_GET);
    public static final MethodHandle VILLAGE_MANAGER_FIND_NEAREST_ENTITY = RESOLUTION.handle(McaBinding.VILLAGE_MANAGER_FIND_NEAREST_ENTITY);
    public static final MethodHandle VILLAGE_MANAGER_FIND_NEAREST_POS = RESOLUTION.handle(McaBinding.VILLAGE_MANAGER_FIND_NEAREST_POS);

    public static final MethodHandle VILLAGE_GET_ID = RESOLUTION.handle(McaBinding.VILLAGE_GET_ID);
    public static final MethodHandle VILLAGE_GET_NAME = RESOLUTION.handle(McaBinding.VILLAGE_GET_NAME);
    public static final MethodHandle VILLAGE_GET_CENTER = RESOLUTION.handle(McaBinding.VILLAGE_GET_CENTER);
    public static final MethodHandle VILLAGE_GET_POPULATION = RESOLUTION.handle(McaBinding.VILLAGE_GET_POPULATION);
    public static final MethodHandle VILLAGE_GET_RESIDENTS = RESOLUTION.handle(McaBinding.VILLAGE_GET_RESIDENTS);
    public static final MethodHandle VILLAGE_GET_RESIDENTS_UUIDS = RESOLUTION.handle(McaBinding.VILLAGE_GET_RESIDENTS_UUIDS);
    public static final MethodHandle VILLAGE_GET_RESIDENT_NAMES = RESOLUTION.handle(McaBinding.VILLAGE_GET_RESIDENT_NAMES);
    public static final MethodHandle VILLAGE_GET_BUILDINGS = RESOLUTION.handle(McaBinding.VILLAGE_GET_BUILDINGS);
    public static final MethodHandle VILLAGE_GET_BUILDING_AT = RESOLUTION.handle(McaBinding.VILLAGE_GET_BUILDING_AT);

    public static final MethodHandle BUILDING_GET_ID = RESOLUTION.handle(McaBinding.BUILDING_GET_ID);
    public static final MethodHandle BUILDING_GET_TYPE = RESOLUTION.handle(McaBinding.BUILDING_GET_TYPE);
    public static final MethodHandle BUILDING_GET_CENTER = RESOLUTION.handle(McaBinding.BUILDING_GET_CENTER);
    public static final MethodHandle BUILDING_GET_POS0 = RESOLUTION.handle(McaBinding.BUILDING_GET_POS0);
    public static final MethodHandle BUILDING_GET_POS1 = RESOLUTION.handle(McaBinding.BUILDING_GET_POS1);
    public static final MethodHandle BUILDING_CONTAINS_POS = RESOLUTION.handle(McaBinding.BUILDING_CONTAINS_POS);

    private McaHandles() {}

    public static McaBinding.Resolution resolution() {
        return RESOLUTION;
    }

    public static boolean isBound() {
        return RESOLUTION.status() == McaBinding.Status.BOUND;
    }
}
