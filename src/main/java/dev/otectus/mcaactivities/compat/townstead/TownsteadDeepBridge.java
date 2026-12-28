package dev.otectus.mcaactivities.compat.townstead;

import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Purely reflective optional deep bridge into Townstead 0.8.x internals and thirst compat
 * for NeoForge 1.21.1 without adding any compile-time dependency on Townstead internals.
 */
public final class TownsteadDeepBridge {

    public record DeepNeedsView(
            boolean available,
            int hunger,
            float saturation,
            int thirst,
            int quenched,
            boolean thirstSimulated,
            int fatigue,
            int energy,
            boolean collapsed,
            boolean nocturnal,
            boolean senior,
            String scheduleActivity,
            boolean externallyControlledByTownstead
    ) {
        public static final DeepNeedsView UNAVAILABLE = new DeepNeedsView(
                false, 80, 5.0f, 20, 20, false, 0, 20, false, false, false, "", false);

        public boolean isCriticalSurvival() {
            if (!available) return false;
            if (hunger <= 20 || collapsed || fatigue >= 16) return true;
            return thirstSimulated && thirst <= 5;
        }

        public boolean isProactiveHunger() { return available && hunger <= 55; }
        public boolean isProactiveThirst() { return available && thirstSimulated && thirst <= 12; }
        public boolean isProactiveFatigue() { return available && fatigue >= 11; }
        public boolean isProactiveSurvival() { return isProactiveHunger() || isProactiveThirst() || isProactiveFatigue(); }
    }

    private static final Set<String> EXCLUSIVE_TOWNSTEAD_OWNERS = Set.of(
            "DOWNED", "COLLAPSED", "REACTION", "RITUAL", "STORY", "LEAVING", "COMPANION", "PERSONA_WALK"
    );

    private static volatile boolean resolved;
    private static volatile boolean present;
    private static volatile boolean amenitiesRegistered;

    private static volatile Method roomMayAccess;
    private static volatile Method roomMaySleep;
    private static volatile Method roomMayClaimHome;
    private static volatile Method roomIsPrivate;

    private static volatile Method tvGet;
    private static volatile Method tvNeeds;
    private static volatile Method tvFlush;
    private static volatile Method needsHunger;
    private static volatile Method needsSaturation;
    private static volatile Method needsThirst;
    private static volatile Method needsQuenched;
    private static volatile Method needsFatigue;
    private static volatile Method needsCollapsed;
    private static volatile Method needsEatingMode;
    private static volatile Method needsDrinkingMode;
    private static volatile Method needsSetHunger;
    private static volatile Method needsSetThirst;
    private static volatile Method needsSetQuenched;
    private static volatile Method needsSetFatigue;
    private static volatile Method needsSetLastDrankTime;
    private static volatile Method needsSetDrinkingMode;
    private static volatile Method needsSetEatingMode;

    private static volatile Method consumptionIsConsuming;
    private static volatile Method consumptionApply;
    private static volatile Method reachabilityCanAttempt;
    private static volatile Method reachabilityRecordFailure;
    private static volatile Method claimsIsClaimedByOtherPos;
    private static volatile Method claimsTryClaimPos;
    private static volatile Method foodSafetyIsSafeToEat;

    private static volatile Method thirstResolverIsActive;
    private static volatile Method thirstResolverGet;
    private static volatile Method thirstBridgeIsDrink;
    private static volatile Method thirstBridgeRestoresThirst;

    private static volatile Method villagerControlOutrankedBy;
    private static volatile Object villagerControlWorkOwner;
    private static volatile Method thermalCareOwner;

    private static volatile Method storageRolesDenied;
    private static volatile Method storageRolesSemanticRoles;
    private static volatile Method buildingStorageRolesFor;
    private static volatile Method villageStorageIndexInvalidatePos;

    public static final String LSO_HYDRATION_CAPACITY_KEY = "legendarysurvivaloverhaul:HydrationCapacity";
    public static final String LSO_HYDRATION_PURITY_KEY = "legendarysurvivaloverhaul:HydrationPurity";
    public static final String LEGACY_CANTEEN_CAPACITY_KEY = "Capacity";
    public static final String LEGACY_CANTEEN_PURITY_KEY = "HydrationPurity";
    public static final int DEFAULT_CANTEEN_CAPACITY = 10;
    public static final int DEFAULT_LARGE_CANTEEN_CAPACITY = 20;

    private static final ResourceLocation LSO_PURIFIED_WATER_BOTTLE = ResourceLocation.fromNamespaceAndPath("legendarysurvivaloverhaul", "purified_water_bottle");
    private static final ResourceLocation LSO_WATER_BOTTLE = ResourceLocation.fromNamespaceAndPath("legendarysurvivaloverhaul", "water_bottle");
    private static final ResourceLocation LSO_CANTEEN = ResourceLocation.fromNamespaceAndPath("legendarysurvivaloverhaul", "canteen");
    private static final ResourceLocation LSO_LARGE_CANTEEN = ResourceLocation.fromNamespaceAndPath("legendarysurvivaloverhaul", "large_canteen");

    private static final Map<Class<?>, Optional<Method>> CANTEEN_MAX_CAPACITY_METHODS = new ConcurrentHashMap<>();

    private TownsteadDeepBridge() {}

    public static boolean isAvailable() {
        resolveOnce();
        return present && ActivitiesConfig.COMMON.enableTownsteadIntegration.get();
    }

    public static void ensureWorldSourcesRegistered() {
        resolveOnce();
        if (!present || amenitiesRegistered || !ActivitiesConfig.COMMON.enableTownsteadIntegration.get()) {
            return;
        }
        synchronized (TownsteadDeepBridge.class) {
            if (amenitiesRegistered) return;
            amenitiesRegistered = true;
            try {
                ClassLoader cl = TownsteadDeepBridge.class.getClassLoader();
                Class<?> amenitiesCls = Class.forName("com.aetherianartificer.townstead.needs.Amenities", false, cl);
                Class<?> wsInterface = Class.forName("com.aetherianartificer.townstead.needs.Amenities$WorldSource", false, cl);
                Method registerMethod = amenitiesCls.getMethod("registerWorldSource", wsInterface);

                ResourceLocation sourceId = ResourceLocation.fromNamespaceAndPath(McaActivitiesMod.MOD_ID, "village_water_cauldron");
                Set<ResourceLocation> blocks = Set.of(ResourceLocation.fromNamespaceAndPath("minecraft", "water_cauldron"));

                Object proxy = Proxy.newProxyInstance(cl, new Class<?>[]{wsInterface}, (p, method, args) -> {
                    String name = method.getName();
                    if ("id".equals(name)) return sourceId;
                    if ("blocks".equals(name)) return blocks;
                    if ("available".equals(name) || "hydrates".equals(name)) {
                        if (args != null && args.length >= 2 && args[0] instanceof ServerLevel sl && args[1] instanceof BlockPos bp) {
                            if (!sl.isLoaded(bp)) return false;
                            BlockState st = sl.getBlockState(bp);
                            return st.is(Blocks.WATER_CAULDRON)
                                    && st.hasProperty(LayeredCauldronBlock.LEVEL)
                                    && st.getValue(LayeredCauldronBlock.LEVEL) > 0;
                        }
                        return false;
                    }
                    if ("feeds".equals(name)) return false;
                    if ("serving".equals(name)) return ItemStack.EMPTY;
                    if ("use".equals(name)) {
                        if (args != null && args.length >= 3
                                && args[0] instanceof ServerLevel sl
                                && args[1] instanceof LivingEntity villager
                                && args[2] instanceof BlockPos bp) {
                            return drinkFromCauldron(sl, villager, bp);
                        }
                        return false;
                    }
                    if ("toString".equals(name)) return "McaActivitiesCauldronWorldSource";
                    if ("hashCode".equals(name)) return sourceId.hashCode();
                    if ("equals".equals(name)) return p == (args != null && args.length > 0 ? args[0] : null);
                    return null;
                });

                registerMethod.invoke(null, proxy);
                McaActivitiesMod.LOGGER.info("[MCA: Activities] Registered village water cauldron amenity with Townstead.");
            } catch (Throwable ignored) {
            }
        }
    }

    private static boolean drinkFromCauldron(ServerLevel level, LivingEntity villager, BlockPos pos) {
        if (level == null || villager == null || pos == null || !level.isLoaded(pos)) return false;
        BlockState st = level.getBlockState(pos);
        if (!st.is(Blocks.WATER_CAULDRON) || !st.hasProperty(LayeredCauldronBlock.LEVEL)) return false;
        if (st.getValue(LayeredCauldronBlock.LEVEL) <= 0) return false;
        LayeredCauldronBlock.lowerFillLevel(st, level, pos);
        return applyDirectHydration(level, villager, 6, 4);
    }

    public static boolean mayAccess(ServerLevel level, Mob mob, BlockPos pos) {
        if (!isAvailable() || roomMayAccess == null || level == null || mob == null || pos == null) return true;
        if (!McaCompat.isMcaVillager(mob)) return true;
        try {
            Object res = roomMayAccess.invoke(null, level, mob, pos);
            return !(res instanceof Boolean b) || b;
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static boolean maySleep(ServerLevel level, Mob mob, BlockPos pos) {
        if (!isAvailable() || roomMaySleep == null || level == null || mob == null || pos == null) return true;
        if (!McaCompat.isMcaVillager(mob)) return true;
        try {
            Object res = roomMaySleep.invoke(null, level, mob, pos);
            return !(res instanceof Boolean b) || b;
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static boolean mayClaimHome(ServerLevel level, Mob mob, BlockPos pos) {
        if (!isAvailable() || roomMayClaimHome == null || level == null || mob == null || pos == null) return true;
        if (!McaCompat.isMcaVillager(mob)) return true;
        try {
            Object res = roomMayClaimHome.invoke(null, level, mob, pos);
            return !(res instanceof Boolean b) || b;
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static boolean isPrivate(ServerLevel level, BlockPos pos) {
        if (!isAvailable() || roomIsPrivate == null || level == null || pos == null || !level.isLoaded(pos)) return false;
        try {
            Object res = roomIsPrivate.invoke(null, level, pos);
            return res instanceof Boolean b && b;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isStorageDenied(BlockState state) {
        if (!isAvailable() || storageRolesDenied == null || state == null) return false;
        try {
            Object res = storageRolesDenied.invoke(null, state);
            return res instanceof Boolean b && b;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static Set<String> getBlockStorageRoles(BlockState state) {
        if (!isAvailable() || storageRolesSemanticRoles == null || state == null) return Set.of();
        try {
            Object res = storageRolesSemanticRoles.invoke(null, state);
            if (res instanceof java.util.Collection<?> col && !col.isEmpty()) {
                java.util.Set<String> out = new java.util.LinkedHashSet<>();
                for (Object item : col) {
                    if (item != null) out.add(item.toString().toLowerCase(Locale.ROOT));
                }
                return Set.copyOf(out);
            }
        } catch (Throwable ignored) {
        }
        return Set.of();
    }

    public static Set<String> getBuildingStorageRoles(String buildingType) {
        if (!isAvailable() || buildingStorageRolesFor == null || buildingType == null || buildingType.isBlank()) {
            return Set.of();
        }
        try {
            Object res = buildingStorageRolesFor.invoke(null, buildingType);
            if (res instanceof java.util.Collection<?> col && !col.isEmpty()) {
                java.util.Set<String> out = new java.util.LinkedHashSet<>();
                for (Object item : col) {
                    if (item != null) out.add(item.toString().toLowerCase(Locale.ROOT));
                }
                return Set.copyOf(out);
            }
        } catch (Throwable ignored) {
        }
        return Set.of();
    }

    public static void invalidateVillageStorageAt(ServerLevel level, BlockPos pos) {
        if (!isAvailable() || villageStorageIndexInvalidatePos == null || level == null || pos == null) return;
        try {
            villageStorageIndexInvalidatePos.invoke(null, level, pos);
        } catch (Throwable ignored) {
        }
    }

    public static boolean isThirstSimulated() {
        if (!isAvailable() || thirstResolverIsActive == null) return false;
        try {
            Object res = thirstResolverIsActive.invoke(null);
            return res instanceof Boolean b && b;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isActivelyConsuming(LivingEntity npc) {
        if (!isAvailable() || npc == null || consumptionIsConsuming == null || !McaCompat.isMcaVillager(npc)) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(consumptionIsConsuming.invoke(null, npc));
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isTownsteadRefueling(LivingEntity npc) {
        if (isActivelyConsuming(npc)) return true;
        if (!isAvailable() || npc == null || !McaCompat.isMcaVillager(npc) || tvGet == null || tvNeeds == null) {
            return false;
        }
        try {
            Object tv = tvGet.invoke(null, npc);
            Object needs = tv != null ? tvNeeds.invoke(tv) : null;
            if (needs == null) return false;
            boolean eating = needsEatingMode != null && Boolean.TRUE.equals(needsEatingMode.invoke(needs));
            boolean drinking = needsDrinkingMode != null && Boolean.TRUE.equals(needsDrinkingMode.invoke(needs));
            return eating || drinking;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean canAttemptTarget(ServerLevel level, Mob mob, BlockPos pos) {
        if (!isAvailable() || level == null || mob == null || pos == null
                || reachabilityCanAttempt == null || !McaCompat.isMcaVillager(mob)) {
            return true;
        }
        try {
            Object res = reachabilityCanAttempt.invoke(null, level, mob, pos);
            return !(res instanceof Boolean b) || b;
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static void recordUnreachableTarget(ServerLevel level, Mob mob, BlockPos pos, int ttlTicks) {
        if (!isAvailable() || level == null || mob == null || pos == null
                || reachabilityRecordFailure == null || !McaCompat.isMcaVillager(mob)) {
            return;
        }
        try {
            reachabilityRecordFailure.invoke(null, level, mob, pos, Math.max(80, ttlTicks));
        } catch (Throwable ignored) {
        }
    }

    public static boolean isClaimedByOtherInTownstead(ServerLevel level, UUID requesterId, String category, BlockPos pos) {
        if (!isAvailable() || level == null || requesterId == null || pos == null || claimsIsClaimedByOtherPos == null) {
            return false;
        }
        try {
            Object res = claimsIsClaimedByOtherPos.invoke(null, level, requesterId, category == null ? "refuel" : category, pos);
            return res instanceof Boolean b && b;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void tryClaimPosInTownstead(ServerLevel level, UUID holderId, String category, BlockPos pos, long durationTicks) {
        if (!isAvailable() || level == null || holderId == null || pos == null || claimsTryClaimPos == null) {
            return;
        }
        try {
            claimsTryClaimPos.invoke(null, level, holderId, category == null ? "refuel" : category, pos, Math.max(40L, durationTicks));
        } catch (Throwable ignored) {
        }
    }

    public static boolean isFoodSafeInTownstead(ItemStack stack, LivingEntity mob) {
        if (!isAvailable() || stack == null || stack.isEmpty() || foodSafetyIsSafeToEat == null) {
            return true;
        }
        try {
            Object res = foodSafetyIsSafeToEat.invoke(null, stack, mob);
            return !(res instanceof Boolean b) || b;
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static DeepNeedsView readNeeds(LivingEntity npc) {
        if (!isAvailable() || npc == null || !McaCompat.isMcaVillager(npc) || tvGet == null || tvNeeds == null) {
            return DeepNeedsView.UNAVAILABLE;
        }
        try {
            Object tv = tvGet.invoke(null, npc);
            if (tv == null) return DeepNeedsView.UNAVAILABLE;
            Object needs = tvNeeds.invoke(tv);
            if (needs == null) return DeepNeedsView.UNAVAILABLE;

            int hunger = needsHunger != null ? ((Number) needsHunger.invoke(needs)).intValue() : 80;
            float sat = needsSaturation != null ? ((Number) needsSaturation.invoke(needs)).floatValue() : 5.0f;
            int thirst = needsThirst != null ? ((Number) needsThirst.invoke(needs)).intValue() : 20;
            int quenched = needsQuenched != null ? ((Number) needsQuenched.invoke(needs)).intValue() : 20;
            int fatigue = needsFatigue != null ? ((Number) needsFatigue.invoke(needs)).intValue() : 0;
            boolean collapsed = needsCollapsed != null && Boolean.TRUE.equals(needsCollapsed.invoke(needs));
            boolean thirstSim = isThirstSimulated();
            boolean extControl = isExclusivelyControlledByTownstead(npc);

            return new DeepNeedsView(true, hunger, sat, thirst, quenched, thirstSim, fatigue,
                    Math.max(0, 20 - fatigue), collapsed, false, false, "", extControl);
        } catch (Throwable ignored) {
            return DeepNeedsView.UNAVAILABLE;
        }
    }

    private static boolean isExclusivelyControlledByTownstead(LivingEntity npc) {
        if (thermalCareOwner != null) {
            try {
                Object owner = thermalCareOwner.invoke(null, npc);
                if (owner instanceof String s && !s.isEmpty()) return true;
            } catch (Throwable ignored) {
            }
        }
        if (villagerControlOutrankedBy != null && villagerControlWorkOwner != null) {
            try {
                Object owner = villagerControlOutrankedBy.invoke(null, npc, villagerControlWorkOwner);
                if (owner instanceof Enum<?> e && EXCLUSIVE_TOWNSTEAD_OWNERS.contains(e.name())) return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    public enum ConsumeResult {
        NOT_APPLIED,
        APPLIED_BY_TOWNSTEAD,
        APPLIED_STANDALONE
    }

    public static ConsumeResult consumeRealItem(ServerLevel level, LivingEntity villager, ItemStack stack) {
        if (level == null || villager == null || stack == null || stack.isEmpty()) return ConsumeResult.NOT_APPLIED;
        if (isAvailable() && McaCompat.isMcaVillager(villager) && tvGet != null && tvNeeds != null && consumptionApply != null) {
            try {
                Object tv = tvGet.invoke(null, villager);
                Object needs = tv != null ? tvNeeds.invoke(tv) : null;
                if (needs != null) {
                    Object res = consumptionApply.invoke(null, villager, villager, stack, needs);
                    if (tvFlush != null) tvFlush.invoke(null, villager);
                    if (res instanceof Boolean b && b) return ConsumeResult.APPLIED_BY_TOWNSTEAD;
                }
            } catch (Throwable ignored) {
            }
        }
        FoodProperties props = stack.get(DataComponents.FOOD);
        if (props != null) {
            if (villager.getHealth() < villager.getMaxHealth()) {
                villager.heal(Math.max(1.0f, props.nutrition() * 0.5f));
            }
            return ConsumeResult.APPLIED_STANDALONE;
        }
        return ConsumeResult.NOT_APPLIED;
    }

    public static boolean applyDirectHydration(ServerLevel level, LivingEntity villager, int thirstGain, int quenchedGain) {
        if (level == null || villager == null || thirstGain <= 0) return false;
        if (!isAvailable() || !McaCompat.isMcaVillager(villager) || tvGet == null || tvNeeds == null) {
            if (villager.getHealth() < villager.getMaxHealth()) {
                villager.heal(0.5f);
            }
            return true;
        }
        try {
            Object tv = tvGet.invoke(null, villager);
            Object needs = tv != null ? tvNeeds.invoke(tv) : null;
            if (needs == null) return false;
            int curThirst = needsThirst != null ? ((Number) needsThirst.invoke(needs)).intValue() : 20;
            int curQuenched = needsQuenched != null ? ((Number) needsQuenched.invoke(needs)).intValue() : 20;
            int nextThirst = Math.min(20, curThirst + thirstGain);
            int nextQuenched = Math.min(20, curQuenched + Math.max(0, quenchedGain));
            if (needsSetThirst != null) needsSetThirst.invoke(needs, nextThirst);
            if (needsSetQuenched != null) needsSetQuenched.invoke(needs, nextQuenched);
            if (needsSetLastDrankTime != null) needsSetLastDrankTime.invoke(needs, level.getGameTime());
            if (needsSetDrinkingMode != null && nextThirst >= 16) needsSetDrinkingMode.invoke(needs, false);
            if (tvFlush != null) tvFlush.invoke(null, villager);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void applyTimeSkipClamp(LivingEntity villager, int clampedHunger, int clampedThirst, int clampedFatigue) {
        if (!isAvailable() || villager == null || !McaCompat.isMcaVillager(villager) || tvGet == null || tvNeeds == null) {
            return;
        }
        try {
            Object tv = tvGet.invoke(null, villager);
            Object needs = tv != null ? tvNeeds.invoke(tv) : null;
            if (needs == null) return;
            boolean changed = false;
            if (needsHunger != null && needsSetHunger != null) {
                int cur = ((Number) needsHunger.invoke(needs)).intValue();
                if (clampedHunger > cur) {
                    needsSetHunger.invoke(needs, Math.min(100, clampedHunger));
                    if (needsSetEatingMode != null && clampedHunger > 20) needsSetEatingMode.invoke(needs, false);
                    changed = true;
                }
            }
            if (needsThirst != null && needsSetThirst != null) {
                int cur = ((Number) needsThirst.invoke(needs)).intValue();
                if (clampedThirst > cur) {
                    needsSetThirst.invoke(needs, Math.min(20, clampedThirst));
                    if (needsSetDrinkingMode != null && clampedThirst > 5) needsSetDrinkingMode.invoke(needs, false);
                    changed = true;
                }
            }
            if (needsFatigue != null && needsSetFatigue != null) {
                int cur = ((Number) needsFatigue.invoke(needs)).intValue();
                if (clampedFatigue < cur) {
                    needsSetFatigue.invoke(needs, Math.max(0, clampedFatigue));
                    changed = true;
                }
            }
            if (changed && tvFlush != null) tvFlush.invoke(null, villager);
        } catch (Throwable ignored) {
        }
    }

    private static boolean isLsoCanteenId(ResourceLocation id) {
        return id != null && (id.equals(LSO_CANTEEN) || id.equals(LSO_LARGE_CANTEEN));
    }

    private static CompoundTag readCustomDataTag(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        return cd != null ? cd.copyTag() : null;
    }

    public static int readLsoCanteenCapacity(CompoundTag tag) {
        if (tag == null) return 0;
        if (tag.contains(LSO_HYDRATION_CAPACITY_KEY)) {
            return Math.max(0, tag.getInt(LSO_HYDRATION_CAPACITY_KEY));
        }
        if (tag.contains(LEGACY_CANTEEN_CAPACITY_KEY)) {
            return Math.max(0, tag.getInt(LEGACY_CANTEEN_CAPACITY_KEY));
        }
        return 0;
    }

    public static String readLsoCanteenPurity(CompoundTag tag) {
        if (tag == null) return "";
        if (tag.contains(LSO_HYDRATION_PURITY_KEY)) {
            return tag.getString(LSO_HYDRATION_PURITY_KEY);
        }
        if (tag.contains(LEGACY_CANTEEN_PURITY_KEY)) {
            return tag.getString(LEGACY_CANTEEN_PURITY_KEY);
        }
        return "";
    }

    public static boolean isLsoCanteenImpureTag(CompoundTag tag) {
        return readLsoCanteenCapacity(tag) > 0 && !"purified".equalsIgnoreCase(readLsoCanteenPurity(tag));
    }

    public static void writeLsoCanteenFilled(CompoundTag tag, int capacity, boolean cleanSource) {
        if (tag == null) return;
        tag.putInt(LSO_HYDRATION_CAPACITY_KEY, Math.max(1, capacity));
        tag.putString(LSO_HYDRATION_PURITY_KEY, cleanSource ? "purified" : "normal");
        tag.remove(LEGACY_CANTEEN_CAPACITY_KEY);
        tag.remove(LEGACY_CANTEEN_PURITY_KEY);
    }

    public static boolean writeLsoCanteenPurified(CompoundTag tag) {
        if (tag == null) return false;
        int cap = readLsoCanteenCapacity(tag);
        if (cap <= 0 || "purified".equalsIgnoreCase(readLsoCanteenPurity(tag))) {
            return false;
        }
        tag.putInt(LSO_HYDRATION_CAPACITY_KEY, cap);
        tag.putString(LSO_HYDRATION_PURITY_KEY, "purified");
        tag.remove(LEGACY_CANTEEN_CAPACITY_KEY);
        tag.remove(LEGACY_CANTEEN_PURITY_KEY);
        return true;
    }

    public static boolean writeLsoCanteenSipConsumed(CompoundTag tag) {
        if (tag == null) return false;
        int cap = readLsoCanteenCapacity(tag);
        if (cap <= 0) return false;
        int nextCap = cap - 1;
        String purity = readLsoCanteenPurity(tag);
        tag.putInt(LSO_HYDRATION_CAPACITY_KEY, nextCap);
        if (nextCap <= 0) {
            tag.remove(LSO_HYDRATION_PURITY_KEY);
        } else {
            tag.putString(LSO_HYDRATION_PURITY_KEY, purity.isEmpty() ? "normal" : purity);
        }
        tag.remove(LEGACY_CANTEEN_CAPACITY_KEY);
        tag.remove(LEGACY_CANTEEN_PURITY_KEY);
        return true;
    }

    private static int resolveLsoCanteenMaxCapacity(ItemStack stack, ResourceLocation id) {
        if (stack != null && !stack.isEmpty()) {
            Optional<Method> m = CANTEEN_MAX_CAPACITY_METHODS.computeIfAbsent(stack.getItem().getClass(), cls -> {
                try {
                    return Optional.of(cls.getMethod("getMaxCapacity", ItemStack.class));
                } catch (Throwable ignored) {
                    return Optional.empty();
                }
            });
            if (m.isPresent()) {
                try {
                    Object res = m.get().invoke(stack.getItem(), stack);
                    if (res instanceof Number n && n.intValue() > 0) {
                        return n.intValue();
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return LSO_LARGE_CANTEEN.equals(id) ? DEFAULT_LARGE_CANTEEN_CAPACITY : DEFAULT_CANTEEN_CAPACITY;
    }

    public static boolean isDrinkItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (isLsoCanteenId(id)) {
            return readLsoCanteenCapacity(readCustomDataTag(stack)) > 0;
        }
        if (isAvailable() && thirstResolverGet != null && thirstBridgeIsDrink != null) {
            try {
                Object bridge = thirstResolverGet.invoke(null);
                if (bridge != null) {
                    if (Boolean.TRUE.equals(thirstBridgeIsDrink.invoke(bridge, stack))) return true;
                    if (thirstBridgeRestoresThirst != null
                            && Boolean.TRUE.equals(thirstBridgeRestoresThirst.invoke(bridge, stack))) return true;
                }
            } catch (Throwable ignored) {
            }
        }
        if (isWaterPotion(stack) || stack.is(Items.MILK_BUCKET)) {
            return true;
        }
        if (id == null) return false;
        if (id.equals(LSO_PURIFIED_WATER_BOTTLE) || id.equals(LSO_WATER_BOTTLE)) return true;
        String path = id.getPath().toLowerCase(Locale.ROOT);
        return (path.contains("juice") || path.contains("cider") || path.contains("tea")
                || path.contains("purified_water") || path.contains("melon_juice"))
                && !path.contains("empty") && !path.contains("bucket");
    }

    public static boolean isEmptyWaterVessel(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (stack.is(Items.GLASS_BOTTLE)) return true;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (isLsoCanteenId(id)) {
            return readLsoCanteenCapacity(readCustomDataTag(stack)) <= 0;
        }
        return false;
    }

    public static ItemStack createFilledWaterItem(ItemStack emptyVessel, boolean cleanSource) {
        if (emptyVessel == null || emptyVessel.isEmpty()) return ItemStack.EMPTY;
        if (emptyVessel.is(Items.GLASS_BOTTLE)) {
            if (cleanSource && BuiltInRegistries.ITEM.containsKey(LSO_PURIFIED_WATER_BOTTLE)) {
                return new ItemStack(BuiltInRegistries.ITEM.get(LSO_PURIFIED_WATER_BOTTLE));
            }
            if (!cleanSource && BuiltInRegistries.ITEM.containsKey(LSO_WATER_BOTTLE)) {
                return new ItemStack(BuiltInRegistries.ITEM.get(LSO_WATER_BOTTLE));
            }
            return PotionContents.createItemStack(Items.POTION, Potions.WATER);
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(emptyVessel.getItem());
        if (isLsoCanteenId(id)) {
            ItemStack filled = emptyVessel.copyWithCount(1);
            CompoundTag tag = filled.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
            int cap = resolveLsoCanteenMaxCapacity(filled, id);
            writeLsoCanteenFilled(tag, cap, cleanSource);
            filled.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
            return filled;
        }
        return ItemStack.EMPTY;
    }

    public static ItemStack purifyWaterItem(ItemStack input) {
        if (input == null || input.isEmpty()) return ItemStack.EMPTY;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(input.getItem());
        if (id != null && id.equals(LSO_WATER_BOTTLE) && BuiltInRegistries.ITEM.containsKey(LSO_PURIFIED_WATER_BOTTLE)) {
            return new ItemStack(BuiltInRegistries.ITEM.get(LSO_PURIFIED_WATER_BOTTLE));
        }
        if (isWaterPotion(input) && BuiltInRegistries.ITEM.containsKey(LSO_PURIFIED_WATER_BOTTLE)) {
            return new ItemStack(BuiltInRegistries.ITEM.get(LSO_PURIFIED_WATER_BOTTLE));
        }
        if (isLsoCanteenId(id)) {
            CompoundTag tag = readCustomDataTag(input);
            if (tag != null && writeLsoCanteenPurified(tag)) {
                ItemStack out = input.copyWithCount(1);
                out.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
                return out;
            }
        }
        return ItemStack.EMPTY;
    }

    public static boolean isImpureWaterItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id != null && id.equals(LSO_WATER_BOTTLE)) return true;
        if (isLsoCanteenId(id)) {
            return isLsoCanteenImpureTag(readCustomDataTag(stack));
        }
        return isWaterPotion(stack) && BuiltInRegistries.ITEM.containsKey(LSO_PURIFIED_WATER_BOTTLE);
    }

    /**
     * Computes the container remainder when a villager drinks an item in standalone mode (without Townstead
     * handling remainders): decrements LSO canteen capacity (removing purity when empty) and returns empty
     * glass bottles for potions/LSO water bottles.
     */
    public static ItemStack getStandaloneDrinkRemainder(ItemStack single) {
        if (single == null || single.isEmpty()) return ItemStack.EMPTY;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(single.getItem());
        if (isLsoCanteenId(id)) {
            ItemStack out = single.copyWithCount(1);
            CompoundTag tag = out.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
            writeLsoCanteenSipConsumed(tag);
            out.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
            return out;
        }
        ItemStack rem = single.getCraftingRemainingItem();
        if (!rem.isEmpty()) return rem;
        if (single.is(Items.POTION) || LSO_WATER_BOTTLE.equals(id) || LSO_PURIFIED_WATER_BOTTLE.equals(id)) {
            return new ItemStack(Items.GLASS_BOTTLE);
        }
        return ItemStack.EMPTY;
    }

    private static boolean isWaterPotion(ItemStack stack) {
        if (!stack.is(Items.POTION)) return false;
        PotionContents pc = stack.get(DataComponents.POTION_CONTENTS);
        return pc != null && pc.is(Potions.WATER);
    }

    private static void resolveOnce() {
        if (resolved) return;
        synchronized (TownsteadDeepBridge.class) {
            if (resolved) return;
            resolved = true;
            ModList mods = ModList.get();
            if (mods == null || !mods.isLoaded("townstead")) return;
            try {
                ClassLoader cl = TownsteadDeepBridge.class.getClassLoader();
                Class<?> mcaVillagerCls = McaCompat.isMcaAvailable()
                        ? dev.otectus.mcaactivities.compat.mca.McaHandles.VILLAGER_CLASS : null;

                try {
                    Class<?> roa = Class.forName("com.aetherianartificer.townstead.storage.RoomOwnershipAccess", false, cl);
                    roomIsPrivate = roa.getMethod("isPrivate", ServerLevel.class, BlockPos.class);
                    if (mcaVillagerCls != null) {
                        roomMayAccess = roa.getMethod("mayAccess", ServerLevel.class, mcaVillagerCls, BlockPos.class);
                        roomMaySleep = roa.getMethod("maySleep", ServerLevel.class, mcaVillagerCls, BlockPos.class);
                        roomMayClaimHome = roa.getMethod("mayClaimHome", ServerLevel.class, mcaVillagerCls, BlockPos.class);
                    }
                } catch (Throwable ignored) {
                }

                try {
                    Class<?> tvCls = Class.forName("com.aetherianartificer.townstead.villager.TownsteadVillagers", false, cl);
                    Class<?> tInstCls = Class.forName("com.aetherianartificer.townstead.villager.TownsteadVillager", false, cl);
                    Class<?> needsCls = Class.forName("com.aetherianartificer.townstead.villager.TownsteadVillager$Needs", false, cl);
                    if (mcaVillagerCls != null) {
                        tvGet = tvCls.getMethod("get", mcaVillagerCls);
                        tvFlush = tvCls.getMethod("flush", mcaVillagerCls);
                    }
                    tvNeeds = tInstCls.getMethod("needs");
                    needsHunger = needsCls.getMethod("hunger");
                    needsSaturation = needsCls.getMethod("saturation");
                    needsThirst = needsCls.getMethod("thirst");
                    needsQuenched = needsCls.getMethod("quenched");
                    needsFatigue = needsCls.getMethod("fatigue");
                    needsCollapsed = needsCls.getMethod("collapsed");
                    needsEatingMode = needsCls.getMethod("eatingMode");
                    needsDrinkingMode = needsCls.getMethod("drinkingMode");
                    needsSetHunger = needsCls.getMethod("setHunger", int.class);
                    needsSetThirst = needsCls.getMethod("setThirst", int.class);
                    needsSetQuenched = needsCls.getMethod("setQuenched", int.class);
                    needsSetFatigue = needsCls.getMethod("setFatigue", int.class);
                    needsSetLastDrankTime = needsCls.getMethod("setLastDrankTime", long.class);
                    needsSetDrinkingMode = needsCls.getMethod("setDrinkingMode", boolean.class);
                    needsSetEatingMode = needsCls.getMethod("setEatingMode", boolean.class);

                    if (mcaVillagerCls != null) {
                        Class<?> vcmCls = Class.forName("com.aetherianartificer.townstead.hunger.VillagerConsumptionManager", false, cl);
                        consumptionIsConsuming = vcmCls.getMethod("isConsuming", mcaVillagerCls);
                        consumptionApply = vcmCls.getMethod("applyConsumption",
                                mcaVillagerCls, mcaVillagerCls, ItemStack.class, needsCls);
                    }
                } catch (Throwable ignored) {
                }

                try {
                    if (mcaVillagerCls != null) {
                        Class<?> trcCls = Class.forName("com.aetherianartificer.townstead.hunger.TargetReachabilityCache", false, cl);
                        reachabilityCanAttempt = trcCls.getMethod("canAttempt", ServerLevel.class, mcaVillagerCls, BlockPos.class);
                        reachabilityRecordFailure = trcCls.getMethod("recordFailure", ServerLevel.class, mcaVillagerCls, BlockPos.class, int.class);
                    }
                } catch (Throwable ignored) {
                }
                try {
                    Class<?> ctcCls = Class.forName("com.aetherianartificer.townstead.hunger.ConsumableTargetClaims", false, cl);
                    claimsIsClaimedByOtherPos = ctcCls.getMethod("isClaimedByOtherPos", ServerLevel.class, UUID.class, String.class, BlockPos.class);
                    claimsTryClaimPos = ctcCls.getMethod("tryClaimPos", ServerLevel.class, UUID.class, String.class, BlockPos.class, long.class);
                } catch (Throwable ignored) {
                }
                try {
                    Class<?> fsCls = Class.forName("com.aetherianartificer.townstead.hunger.FoodSafety", false, cl);
                    foodSafetyIsSafeToEat = fsCls.getMethod("isSafeToEat", ItemStack.class, LivingEntity.class);
                } catch (Throwable ignored) {
                }

                try {
                    Class<?> tbrCls = Class.forName("com.aetherianartificer.townstead.compat.thirst.ThirstBridgeResolver", false, cl);
                    Class<?> tbCls = Class.forName("com.aetherianartificer.townstead.compat.thirst.ThirstCompatBridge", false, cl);
                    thirstResolverIsActive = tbrCls.getMethod("isActive");
                    thirstResolverGet = tbrCls.getMethod("get");
                    thirstBridgeIsDrink = tbCls.getMethod("isDrink", ItemStack.class);
                    thirstBridgeRestoresThirst = tbCls.getMethod("itemRestoresThirst", ItemStack.class);
                } catch (Throwable ignored) {
                }

                try {
                    if (mcaVillagerCls != null) {
                        Class<?> vcCls = Class.forName("com.aetherianartificer.townstead.villager.VillagerControl", false, cl);
                        Class<?> ownerEnum = Class.forName("com.aetherianartificer.townstead.villager.VillagerControl$Owner", false, cl);
                        villagerControlOutrankedBy = vcCls.getMethod("outrankedBy", mcaVillagerCls, ownerEnum);
                        for (Object c : ownerEnum.getEnumConstants()) {
                            if (c instanceof Enum<?> e && "WORK".equals(e.name())) {
                                villagerControlWorkOwner = c;
                                break;
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
                try {
                    if (mcaVillagerCls != null) {
                        Class<?> tcCls = Class.forName("com.aetherianartificer.townstead.temperature.ThermalCare", false, cl);
                        thermalCareOwner = tcCls.getMethod("owner", mcaVillagerCls);
                    }
                } catch (Throwable ignored) {
                }

                try {
                    Class<?> srCls = Class.forName("com.aetherianartificer.townstead.storage.StorageRoles", false, cl);
                    storageRolesDenied = srCls.getMethod("denied", BlockState.class);
                    storageRolesSemanticRoles = srCls.getMethod("semanticRoles", BlockState.class);
                } catch (Throwable ignored) {
                }
                try {
                    Class<?> bsrCls = Class.forName("com.aetherianartificer.townstead.storage.BuildingStorageRoles", false, cl);
                    buildingStorageRolesFor = bsrCls.getMethod("rolesFor", String.class);
                } catch (Throwable ignored) {
                }
                try {
                    Class<?> vsiCls = Class.forName("com.aetherianartificer.townstead.storage.VillageStorageIndex", false, cl);
                    villageStorageIndexInvalidatePos = vsiCls.getMethod("invalidate", ServerLevel.class, BlockPos.class);
                } catch (Throwable ignored) {
                }

                present = (roomIsPrivate != null || tvGet != null || thirstResolverIsActive != null || storageRolesDenied != null);
            } catch (Throwable ignored) {
                present = false;
            }
        }
    }
}
