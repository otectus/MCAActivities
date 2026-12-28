package dev.otectus.mcaactivities.ai.overhaul;

import dev.otectus.mcaactivities.compat.CompatHub;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.compat.townstead.TownsteadDeepBridge;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.autonomy.SettlementShortagePlanner;
import dev.otectus.mcaactivities.core.autonomy.TimeSkipDeltaSanitizer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Autonomous, non-cheating survival &amp; settlement self-sufficiency controller.
 *
 * <p>Harmonizes with Townstead (never fighting active {@code VillagerConsumptionManager} or smoothly
 * running {@code RefuelTask} walks) while filling every real settlement sustainability gap:
 * <ul>
 *   <li>Time-skip &amp; chunk-unload burst protection via {@link TimeSkipDeltaSanitizer}</li>
 *   <li>Congestion-aware, accessibility-verified target selection spreading villagers across multiple chests/wells/stations</li>
 *   <li>Real water drinking &amp; vessel filling at wells, cauldrons, shorelines, and sinks</li>
 *   <li>Real cooking of raw food, wheat-to-bread baking, water boiling/purification, crop harvesting + replanting</li>
 *   <li>Anti-hoarding deposits of both ready surplus AND harvested raw produce/wheat to close the farm-&gt;cook-&gt;storage loop</li>
 *   <li>Cooperative caregiving for hungry/thirsty/collapsed neighbors</li>
 * </ul>
 */
public final class VillagerSurvivalController {
    private static final int MAX_ACCESSIBILITY_PROBES = 3;
    private static final int SHARED_CONTAINER_CAPACITY = 2;
    private static final int SHARED_STATION_CAPACITY = 2;

    public static final class SurvivalState {
        public final TimeSkipDeltaSanitizer timeSanitizer = new TimeSkipDeltaSanitizer();
        public int lastObservedHunger = -1;
        public int lastObservedThirst = -1;
        public int lastObservedFatigue = -1;
        public long lastConsumeTick = Long.MIN_VALUE;
        public long lastWorkActionTick = Long.MIN_VALUE;
        public String lastSurvivalAction = "none";
        public SettlementShortagePlanner.Duty currentDuty = SettlementShortagePlanner.Duty.NONE;
    }

    private record ScoredPos(BlockPos pos, double score) {}

    private final Map<UUID, SurvivalState> states = new ConcurrentHashMap<>();
    private final AtomicInteger mealsConsumed = new AtomicInteger();
    private final AtomicInteger drinksConsumed = new AtomicInteger();
    private final AtomicInteger waterSourceDrinks = new AtomicInteger();
    private final AtomicInteger cropsHarvested = new AtomicInteger();
    private final AtomicInteger itemsCookedOrPurified = new AtomicInteger();
    private final AtomicInteger surplusDeposits = new AtomicInteger();
    private final AtomicInteger cooperativeShares = new AtomicInteger();
    private final AtomicInteger timeSkipReconciliations = new AtomicInteger();

    public SurvivalState stateOf(UUID id) {
        return states.computeIfAbsent(id, k -> new SurvivalState());
    }

    public int mealsConsumed() { return mealsConsumed.get(); }
    public int drinksConsumed() { return drinksConsumed.get(); }
    public int waterSourceDrinks() { return waterSourceDrinks.get(); }
    public int cropsHarvested() { return cropsHarvested.get(); }
    public int itemsCookedOrPurified() { return itemsCookedOrPurified.get(); }
    public int surplusDeposits() { return surplusDeposits.get(); }
    public int cooperativeShares() { return cooperativeShares.get(); }
    public int timeSkipReconciliations() { return timeSkipReconciliations.get(); }

    public void releaseMob(UUID id) {
        if (id != null) states.remove(id);
    }

    public void clearAll() {
        states.clear();
    }

    /**
     * Guards against Townstead single-tick catch-up drain bursts during player sleep/time-skip
     * or chunk unload transitions while preserving 100% authentic survival drain during active gameplay.
     */
    public TownsteadDeepBridge.DeepNeedsView observeAndSanitizeNeeds(ServerLevel level, Mob mob) {
        TownsteadDeepBridge.DeepNeedsView view = TownsteadDeepBridge.readNeeds(mob);
        SurvivalState st = stateOf(mob.getUUID());
        TimeSkipDeltaSanitizer.Classification cls = st.timeSanitizer.observe(level.getGameTime(), level.getDayTime());

        if (view.available()) {
            if (cls.abnormalGapOrSkip() && st.lastObservedHunger >= 0
                    && ActivitiesConfig.COMMON.enableTimeSkipDrainProtection.get()) {
                boolean wasResting = mob.isSleeping() || "REST".equalsIgnoreCase(view.scheduleActivity());
                int maxHungerLoss = wasResting ? 2 : 5;
                int maxThirstLoss = wasResting ? 1 : 2;
                int maxFatigueGain = wasResting ? 0 : 2;

                int safeHunger = TimeSkipDeltaSanitizer.clampSuddenLoss(st.lastObservedHunger, view.hunger(), maxHungerLoss, true);
                int safeThirst = TimeSkipDeltaSanitizer.clampSuddenLoss(st.lastObservedThirst, view.thirst(), maxThirstLoss, true);
                int safeFatigue = TimeSkipDeltaSanitizer.clampSuddenGain(st.lastObservedFatigue, view.fatigue(), maxFatigueGain, true);

                if (safeHunger != view.hunger() || safeThirst != view.thirst() || safeFatigue != view.fatigue()) {
                    TownsteadDeepBridge.applyTimeSkipClamp(mob, safeHunger, safeThirst, safeFatigue);
                    timeSkipReconciliations.incrementAndGet();
                    st.lastSurvivalAction = cls.wasTimeSkip() ? "reconciled_time_skip" : "reconciled_unload_gap";
                    view = TownsteadDeepBridge.readNeeds(mob);
                }
            }
            st.lastObservedHunger = view.hunger();
            st.lastObservedThirst = view.thirst();
            st.lastObservedFatigue = view.fatigue();
        }
        return view;
    }

    private static boolean cooldownElapsed(long now, long lastTick, long cooldown) {
        return lastTick == Long.MIN_VALUE || now - lastTick >= cooldown;
    }

    public boolean tryInventoryOnlySelfCare(ServerLevel level, Mob mob, TownsteadDeepBridge.DeepNeedsView needs) {
        if (level == null || mob == null || TownsteadDeepBridge.isActivelyConsuming(mob)) return false;
        long now = level.getGameTime();
        SurvivalState st = stateOf(mob.getUUID());
        if (!cooldownElapsed(now, st.lastConsumeTick, 40L)) return false;
        if (needs.available() && needs.isProactiveThirst() && tryConsumeInventoryDrink(level, mob, st, now)) {
            return true;
        }
        boolean wantsFood = needs.available() ? needs.isProactiveHunger() : (mob.getHealth() < mob.getMaxHealth() - 1.0f);
        if (wantsFood) {
            if (tryConsumeInventoryFood(level, mob, st, now)) return true;
            if (tryCraftBreadFromInventory(mob)) return tryConsumeInventoryFood(level, mob, st, now);
        }
        return false;
    }

    public boolean handleStationarySelfCare(ServerLevel level,
                                            Mob mob,
                                            TownsteadDeepBridge.DeepNeedsView needs,
                                            CompatHub compatHub) {
        if (level == null || mob == null || TownsteadDeepBridge.isActivelyConsuming(mob)) return false;
        long now = level.getGameTime();
        SurvivalState st = stateOf(mob.getUUID());
        if (!cooldownElapsed(now, st.lastConsumeTick, 40L)) return false;

        boolean wantsDrink = needs.available() && needs.isProactiveThirst();
        boolean wantsFood = needs.available() ? needs.isProactiveHunger() : (mob.getHealth() < mob.getMaxHealth() - 1.0f);

        if (wantsDrink) {
            if (tryConsumeInventoryDrink(level, mob, st, now)) return true;
            if (tryConsumeAdjacentContainerItem(level, mob, true, compatHub, st, now)) return true;
            if (tryDrinkAdjacentWater(level, mob, st, now)) return true;
        }
        if (wantsFood) {
            if (tryConsumeInventoryFood(level, mob, st, now)) return true;
            if (tryCraftBreadFromInventory(mob)) {
                return tryConsumeInventoryFood(level, mob, st, now);
            }
            if (tryConsumeAdjacentContainerItem(level, mob, false, compatHub, st, now)) return true;
        }
        return false;
    }

    /**
     * Handles proactive or critical personal thirst and hunger needs (mobile villagers).
     * Yields cleanly whenever Townstead is actively animating consumption or smoothly walking a refuel route.
     */
    public boolean tickPersonalSurvival(ServerLevel level,
                                        Mob mob,
                                        TownsteadDeepBridge.DeepNeedsView needs,
                                        SettlementSurvivalCoordinator.SettlementCache cache,
                                        VillagerNavigationController nav,
                                        CompatHub compatHub) {
        if (!ActivitiesConfig.COMMON.enableAutonomousSurvival.get()) return false;
        if (TownsteadDeepBridge.isActivelyConsuming(mob)) return false;

        long now = level.getGameTime();
        SurvivalState st = stateOf(mob.getUUID());
        boolean criticalThirst = needs.available() && needs.thirstSimulated() && needs.thirst() <= 5;
        boolean proactiveThirst = needs.available() && needs.thirstSimulated() && needs.thirst() <= 12;
        boolean criticalHunger = needs.available() && needs.hunger() <= 20;
        // Harmonize with Townstead: when Townstead is active, let Townstead RefuelTask lead from 50 while we assist seamlessly
        boolean proactiveHunger = needs.available()
                ? needs.hunger() <= 55
                : (mob.getHealth() < mob.getMaxHealth() - 1.0f);

        if (!criticalThirst && !proactiveThirst && !criticalHunger && !proactiveHunger) {
            return false;
        }

        // If Townstead RefuelTask is actively walking smoothly and not stuck, avoid hijacking its WALK_TARGET!
        boolean townsteadWalkingRefuel = needs.available()
                && TownsteadDeepBridge.isTownsteadRefueling(mob)
                && mob.getNavigation().isInProgress()
                && nav.stateOf(mob.getUUID()).stuck.stuckTicks() < 20
                && !criticalThirst && !criticalHunger;
        if (townsteadWalkingRefuel) {
            // Still allow immediate in-inventory consumption/bread baking if already carrying food/drink
            if (proactiveThirst && cooldownElapsed(now, st.lastConsumeTick, 20L) && tryConsumeInventoryDrink(level, mob, st, now)) {
                return true;
            }
            if (proactiveHunger && cooldownElapsed(now, st.lastConsumeTick, 20L)) {
                if (tryConsumeInventoryFood(level, mob, st, now)) return true;
                if (tryCraftBreadFromInventory(mob)) return tryConsumeInventoryFood(level, mob, st, now);
            }
            return false;
        }

        // 1. Prioritize critical/proactive thirst first (dehydration kills & slows villagers quickly)
        if (criticalThirst || (proactiveThirst && !criticalHunger)) {
            if (satisfyThirst(level, mob, criticalThirst, cache, nav, compatHub, st, now)) {
                return true;
            }
        }

        // 2. Satisfy critical/proactive hunger
        // When Townstead is active, allow inventory snacking/bread-baking at <=55, while giving
        // Townstead's native RefuelTask (starts at <=50) first chance before walking to external chests at <=45.
        boolean allowExternalHungerWalk = !needs.available() || criticalHunger || needs.hunger() <= 45;
        if (criticalHunger || proactiveHunger) {
            if (satisfyHunger(level, mob, criticalHunger, allowExternalHungerWalk, cache, nav, compatHub, st, now)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Executes coordinated settlement self-sufficiency duties (harvesting &amp; replanting crops,
     * cooking raw food, boiling/purifying water, depositing anti-hoarding &amp; raw produce surplus, caregiving).
     */
    public boolean tickSettlementDuty(ServerLevel level,
                                      Mob mob,
                                      SettlementSurvivalCoordinator.SettlementCache cache,
                                      VillagerNavigationController nav,
                                      CompatHub compatHub,
                                      boolean isGuardOnDuty) {
        if (!ActivitiesConfig.COMMON.enableSettlementCoordination.get() || cache == null) return false;
        if (TownsteadDeepBridge.isActivelyConsuming(mob)) return false;
        long now = level.getGameTime();
        SurvivalState st = stateOf(mob.getUUID());
        if (!cooldownElapsed(now, st.lastWorkActionTick, 30L)) return false;

        SimpleContainer inv = getVillagerInventory(mob);
        if (inv == null) return false;

        int readyFood = countReadyFood(inv, mob);
        int cookableRaw = countCookableRawFood(inv);
        int wheat = countWheat(inv);
        int drinks = countDrinks(inv);
        int waterProcessableVessels = countEmptyVessels(inv)
                + (cache.cookingStations.isEmpty() ? 0 : countImpureWater(inv));

        String age = McaCompat.getAgeGroup(mob);
        boolean dependent = "child".equals(age) || "toddler".equals(age) || "baby".equals(age) || mob.isBaby();
        String prof = McaCompat.getProfessionId(mob);

        Optional<Mob> needyNeighbor = findNearbyNeedyVillager(level, mob,
                SettlementShortagePlanner.RationPolicy.DEFAULT.canShareFood(readyFood),
                SettlementShortagePlanner.RationPolicy.DEFAULT.canShareDrink(drinks));

        SettlementShortagePlanner.Duty duty = SettlementShortagePlanner.selectDuty(
                cache.snapshot(),
                prof,
                dependent,
                isGuardOnDuty,
                readyFood,
                cookableRaw,
                wheat,
                drinks,
                waterProcessableVessels,
                needyNeighbor.isPresent(),
                cache.countActiveDuty(SettlementShortagePlanner.Duty.HARVEST_AND_REPLANT_CROPS),
                cache.countActiveDuty(SettlementShortagePlanner.Duty.COOK_RAW_FOOD),
                cache.countActiveDuty(SettlementShortagePlanner.Duty.FETCH_OR_PURIFY_WATER),
                SettlementShortagePlanner.RationPolicy.DEFAULT);

        if (duty == SettlementShortagePlanner.Duty.NONE) {
            st.currentDuty = SettlementShortagePlanner.Duty.NONE;
            cache.activeDuties.remove(mob.getUUID());
            return false;
        }

        boolean executed = switch (duty) {
            case SHARE_WITH_DEPENDENT -> needyNeighbor.isPresent()
                    && executeCaregivingShare(level, mob, needyNeighbor.get(), inv, st, now);
            case DEPOSIT_SURPLUS_STORAGE -> executeSurplusDeposit(level, mob, inv, cache, nav, compatHub, st, now);
            case FETCH_OR_PURIFY_WATER -> executeWaterFetchOrPurify(level, mob, inv, cache, nav, compatHub, st, now);
            case COOK_RAW_FOOD -> executeCookOrBake(level, mob, inv, cache, nav, compatHub, st, now);
            case HARVEST_AND_REPLANT_CROPS -> executeHarvestAndReplant(level, mob, inv, cache, nav, compatHub, st, now);
            case FORAGE_EMERGENCY_FOOD -> executeForageBerries(level, mob, inv, cache, nav, compatHub, st, now);
            default -> false;
        };

        if (executed) {
            st.currentDuty = duty;
            cache.activeDuties.put(mob.getUUID(), duty);
        } else {
            st.currentDuty = SettlementShortagePlanner.Duty.NONE;
            cache.activeDuties.remove(mob.getUUID());
        }
        return executed;
    }

    private boolean satisfyThirst(ServerLevel level,
                                  Mob mob,
                                  boolean critical,
                                  SettlementSurvivalCoordinator.SettlementCache cache,
                                  VillagerNavigationController nav,
                                  CompatHub compatHub,
                                  SurvivalState st,
                                  long now) {
        if (cooldownElapsed(now, st.lastConsumeTick, 20L) && tryConsumeInventoryDrink(level, mob, st, now)) {
            return true;
        }

        // Step 2: Withdraw bounded drink ration from an accessible, non-congested communal container
        if (cache != null) {
            SimpleContainer inv = getVillagerInventory(mob);
            int need = SettlementShortagePlanner.RationPolicy.DEFAULT.drinkWithdrawAmount(
                    inv != null ? countDrinks(inv) : 0, critical);
            if (need > 0) {
                Optional<BlockPos> chestOpt = findBestAccessibleContainer(level, mob, cache, true, false, nav, compatHub, now);
                if (chestOpt.isPresent()) {
                    BlockPos chestPos = chestOpt.get();
                    if (mob.blockPosition().distSqr(chestPos) <= 9.0) {
                        if (withdrawFromContainer(level, mob, chestPos, true, need, compatHub)) {
                            tryConsumeInventoryDrink(level, mob, st, now);
                            st.lastSurvivalAction = "withdrew_drink@" + chestPos.toShortString();
                            return true;
                        }
                    } else {
                        BlockPos stand = findAdjacentStandingTile(level, mob, chestPos, compatHub).orElse(chestPos);
                        String claimKey = "drink_chest:" + chestPos.asLong();
                        if (nav.navigateIfNeeded(level, mob, chestPos, stand, "drink_chest", claimKey,
                                SHARED_CONTAINER_CAPACITY, critical ? 0.70 : 0.62, 2, now, 120L)) {
                            TownsteadDeepBridge.tryClaimPosInTownstead(level, mob.getUUID(), "refuel", chestPos, 120L);
                            st.lastSurvivalAction = "walking_drink_chest";
                            return true;
                        }
                    }
                }
            }
        }

        // Step 3: Drink directly from (or fill vessel at) nearest accessible, non-congested water source
        if (cache != null) {
            Optional<BlockPos> waterOpt = findBestAccessibleWaterSource(level, mob, cache, nav, compatHub, now);
            if (waterOpt.isPresent()) {
                BlockPos waterPos = waterOpt.get();
                if (mob.blockPosition().distSqr(waterPos) <= 9.0) {
                    if (drinkOrFillAtWaterPos(level, mob, waterPos, cache, st, now)) {
                        return true;
                    }
                } else {
                    BlockPos standTile = findAdjacentStandingTile(level, mob, waterPos, compatHub).orElse(waterPos);
                    String claimKey = "water_source:" + waterPos.asLong();
                    if (nav.navigateIfNeeded(level, mob, waterPos, standTile, "water_source", claimKey,
                            SHARED_STATION_CAPACITY, critical ? 0.72 : 0.62, 2, now, 120L)) {
                        st.lastSurvivalAction = "walking_water_source";
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean satisfyHunger(ServerLevel level,
                                  Mob mob,
                                  boolean critical,
                                  boolean allowExternalWalk,
                                  SettlementSurvivalCoordinator.SettlementCache cache,
                                  VillagerNavigationController nav,
                                  CompatHub compatHub,
                                  SurvivalState st,
                                  long now) {
        if (cooldownElapsed(now, st.lastConsumeTick, 20L) && tryConsumeInventoryFood(level, mob, st, now)) {
            return true;
        }

        if (tryCraftBreadFromInventory(mob)) {
            tryConsumeInventoryFood(level, mob, st, now);
            return true;
        }

        if (!allowExternalWalk) {
            return false;
        }

        SimpleContainer inv = getVillagerInventory(mob);
        if (inv != null && countCookableRawFood(inv) > 0 && cache != null && !cache.cookingStations.isEmpty()) {
            if (executeCookOrBake(level, mob, inv, cache, nav, compatHub, st, now)) {
                return true;
            }
        }

        // Step 4: Withdraw bounded food ration from an accessible, congestion-spread communal container
        if (cache != null) {
            int need = SettlementShortagePlanner.RationPolicy.DEFAULT.foodWithdrawAmount(
                    inv != null ? countReadyFood(inv, mob) : 0, critical);
            if (need > 0) {
                Optional<BlockPos> chestOpt = findBestAccessibleContainer(level, mob, cache, false, false, nav, compatHub, now);
                if (chestOpt.isPresent()) {
                    BlockPos chestPos = chestOpt.get();
                    if (mob.blockPosition().distSqr(chestPos) <= 9.0) {
                        if (withdrawFromContainer(level, mob, chestPos, false, need, compatHub)) {
                            tryConsumeInventoryFood(level, mob, st, now);
                            st.lastSurvivalAction = "withdrew_food@" + chestPos.toShortString();
                            return true;
                        }
                    } else {
                        BlockPos stand = findAdjacentStandingTile(level, mob, chestPos, compatHub).orElse(chestPos);
                        String claimKey = "food_chest:" + chestPos.asLong();
                        if (nav.navigateIfNeeded(level, mob, chestPos, stand, "food_chest", claimKey,
                                SHARED_CONTAINER_CAPACITY, critical ? 0.72 : 0.62, 2, now, 120L)) {
                            TownsteadDeepBridge.tryClaimPosInTownstead(level, mob.getUUID(), "refuel", chestPos, 120L);
                            st.lastSurvivalAction = "walking_food_chest";
                            return true;
                        }
                    }
                }
            }
        }

        // Step 5: Pick up safe nearby dropped food item
        Optional<ItemEntity> groundFood = findNearbyGroundFood(level, mob, nav, now);
        if (groundFood.isPresent()) {
            ItemEntity drop = groundFood.get();
            if (mob.distanceToSqr(drop) <= 4.0) {
                if (inv != null && !drop.isRemoved()) {
                    ItemStack remainder = inv.addItem(drop.getItem().copy());
                    if (remainder.isEmpty()) {
                        drop.discard();
                    } else {
                        drop.setItem(remainder);
                    }
                    tryConsumeInventoryFood(level, mob, st, now);
                    st.lastSurvivalAction = "picked_ground_food";
                    return true;
                }
            } else {
                BlockPos dp = drop.blockPosition();
                if (nav.navigateIfNeeded(level, mob, dp, dp, "ground_food", "drop:" + drop.getId(),
                        1, 0.65, 1, now, 80L)) {
                    return true;
                }
            }
        }

        // Step 6: Real fallback when storage is empty — harvest & replant a mature crop or forage ripe berries!
        if (cache != null && inv != null) {
            if (!cache.matureCrops.isEmpty() && executeHarvestAndReplant(level, mob, inv, cache, nav, compatHub, st, now)) {
                return true;
            }
            if (!cache.berryBushes.isEmpty() && executeForageBerries(level, mob, inv, cache, nav, compatHub, st, now)) {
                return true;
            }
        }
        return false;
    }

    private boolean tryConsumeInventoryDrink(ServerLevel level, Mob mob, SurvivalState st, long now) {
        SimpleContainer inv = getVillagerInventory(mob);
        if (inv == null) return false;
        int bestSlot = -1;
        boolean bestIsPure = false;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!TownsteadDeepBridge.isDrinkItem(s)) continue;
            boolean pure = !TownsteadDeepBridge.isImpureWaterItem(s);
            if (bestSlot < 0 || (pure && !bestIsPure)) {
                bestSlot = i;
                bestIsPure = pure;
            }
        }
        if (bestSlot < 0) return false;
        ItemStack stack = inv.getItem(bestSlot);
        ItemStack single = stack.copyWithCount(1);
        boolean clearedSlot = stack.getCount() <= 1;
        if (clearedSlot) {
            inv.setItem(bestSlot, ItemStack.EMPTY);
        } else {
            stack.shrink(1);
        }
        TownsteadDeepBridge.ConsumeResult result = TownsteadDeepBridge.consumeRealItem(level, mob, single);
        boolean applied = result != TownsteadDeepBridge.ConsumeResult.NOT_APPLIED;
        if (!applied) {
            int hyd = bestIsPure ? 6 : 4;
            int qu = bestIsPure ? 5 : 2;
            applied = TownsteadDeepBridge.applyDirectHydration(level, mob, hyd, qu);
            if (applied) result = TownsteadDeepBridge.ConsumeResult.APPLIED_STANDALONE;
        }
        if (applied) {
            if (result == TownsteadDeepBridge.ConsumeResult.APPLIED_STANDALONE) {
                ItemStack rem = TownsteadDeepBridge.getStandaloneDrinkRemainder(single);
                if (!rem.isEmpty()) inv.addItem(rem);
            }
            level.playSound(null, mob.blockPosition(), SoundEvents.GENERIC_DRINK, SoundSource.NEUTRAL, 0.5f, 1.0f);
            st.lastConsumeTick = now;
            st.lastSurvivalAction = "drank_inventory";
            drinksConsumed.incrementAndGet();
            return true;
        }
        // Restore consumed drink if neither Townstead nor standalone hydration applied it.
        if (clearedSlot && inv.getItem(bestSlot).isEmpty()) {
            inv.setItem(bestSlot, single);
        } else {
            inv.addItem(single);
        }
        return false;
    }

    private boolean tryConsumeInventoryFood(ServerLevel level, Mob mob, SurvivalState st, long now) {
        SimpleContainer inv = getVillagerInventory(mob);
        if (inv == null) return false;
        int bestSlot = -1;
        int bestScore = -1;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!isSafeReadyFood(s, mob)) continue;
            FoodProperties props = s.getFoodProperties(mob);
            int score = props != null ? props.getNutrition() * 10 + (int) (props.getSaturationModifier() * 10) : 10;
            if (score > bestScore) {
                bestScore = score;
                bestSlot = i;
            }
        }
        if (bestSlot < 0) return false;
        ItemStack stack = inv.getItem(bestSlot);
        ItemStack single = stack.copyWithCount(1);
        TownsteadDeepBridge.ConsumeResult result = TownsteadDeepBridge.consumeRealItem(level, mob, single);
        if (result != TownsteadDeepBridge.ConsumeResult.NOT_APPLIED) {
            stack.shrink(1);
            if (stack.isEmpty()) {
                inv.setItem(bestSlot, ItemStack.EMPTY);
            }
            if (result == TownsteadDeepBridge.ConsumeResult.APPLIED_STANDALONE) {
                ItemStack rem = single.getItem().getCraftingRemainingItem(single);
                if (!rem.isEmpty()) {
                    inv.addItem(rem);
                }
            }
            level.playSound(null, mob.blockPosition(), SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL, 0.5f, 1.0f);
            st.lastConsumeTick = now;
            st.lastSurvivalAction = "ate_inventory";
            mealsConsumed.incrementAndGet();
            return true;
        }
        return false;
    }

    private boolean tryConsumeAdjacentContainerItem(ServerLevel level,
                                                    Mob mob,
                                                    boolean wantDrink,
                                                    CompatHub compatHub,
                                                    SurvivalState st,
                                                    long now) {
        BlockPos origin = mob.blockPosition();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    BlockPos pos = origin.offset(dx, dy, dz);
                    if (!level.isLoaded(pos)) continue;
                    if (!LockAndAccessGuard.mayAccessStorage(level, mob, pos, true, compatHub)) continue;
                    BlockEntity be = level.getBlockEntity(pos);
                    if (be != null && SettlementSurvivalCoordinator.isInspectableStorage(be)) {
                        if (withdrawFromContainer(level, mob, pos, wantDrink, 1, compatHub)) {
                            return wantDrink
                                    ? tryConsumeInventoryDrink(level, mob, st, now)
                                    : tryConsumeInventoryFood(level, mob, st, now);
                        }
                    }
                }
            }
        }
        return false;
    }

    private boolean tryDrinkAdjacentWater(ServerLevel level, Mob mob, SurvivalState st, long now) {
        BlockPos origin = mob.blockPosition();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    BlockPos pos = origin.offset(dx, dy, dz);
                    if (!level.isLoaded(pos)) continue;
                    if (NavigationTags.isWaterSourceBlock(level.getBlockState(pos))) {
                        return drinkOrFillAtWaterPos(level, mob, pos, null, st, now);
                    }
                }
            }
        }
        return false;
    }

    private boolean drinkOrFillAtWaterPos(ServerLevel level, Mob mob, BlockPos waterPos,
                                          SettlementSurvivalCoordinator.SettlementCache cache,
                                          SurvivalState st, long now) {
        if (!level.isLoaded(waterPos)) return false;
        BlockState state = level.getBlockState(waterPos);
        if (!NavigationTags.isWaterSourceBlock(state)) {
            if (cache != null) cache.evictDepletedWater(waterPos);
            return false;
        }

        boolean clean = NavigationTags.isCleanWaterBlock(state);
        if (state.is(Blocks.WATER_CAULDRON)) {
            if (!state.hasProperty(LayeredCauldronBlock.LEVEL) || state.getValue(LayeredCauldronBlock.LEVEL) <= 0) {
                if (cache != null) cache.evictDepletedWater(waterPos);
                return false;
            }
            int prevLevel = state.getValue(LayeredCauldronBlock.LEVEL);
            LayeredCauldronBlock.lowerFillLevel(state, level, waterPos);
            if (prevLevel <= 1 && cache != null) {
                cache.evictDepletedWater(waterPos);
            }
        }

        SimpleContainer inv = getVillagerInventory(mob);
        if (inv != null) {
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack vessel = inv.getItem(i);
                if (TownsteadDeepBridge.isEmptyWaterVessel(vessel)) {
                    ItemStack filled = TownsteadDeepBridge.createFilledWaterItem(vessel, clean);
                    if (!filled.isEmpty()) {
                        vessel.shrink(1);
                        if (vessel.isEmpty()) inv.setItem(i, ItemStack.EMPTY);
                        inv.addItem(filled);
                        level.playSound(null, waterPos, SoundEvents.BOTTLE_FILL, SoundSource.NEUTRAL, 0.6f, 1.0f);
                        if (tryConsumeInventoryDrink(level, mob, st, now)) {
                            waterSourceDrinks.incrementAndGet();
                            return true;
                        }
                        st.lastSurvivalAction = "filled_water_vessel";
                        st.lastWorkActionTick = now;
                        return true;
                    }
                }
            }
        }

        int hydration = clean ? 6 : 4;
        int quenched = clean ? 4 : 2;
        if (TownsteadDeepBridge.applyDirectHydration(level, mob, hydration, quenched)) {
            level.playSound(null, waterPos, SoundEvents.GENERIC_DRINK, SoundSource.NEUTRAL, 0.55f, 1.0f);
            st.lastConsumeTick = now;
            st.lastSurvivalAction = clean ? "drank_clean_water" : "drank_shore_water";
            waterSourceDrinks.incrementAndGet();
            return true;
        }
        return false;
    }

    private boolean executeCaregivingShare(ServerLevel level, Mob giver, Mob recipient,
                                           SimpleContainer giverInv, SurvivalState st, long now) {
        if (giver.distanceToSqr(recipient) > 9.0) {
            if (giver.getNavigation().isDone() || now % 25L == 0L) {
                giver.getNavigation().moveTo(recipient, 0.65);
            }
            st.lastSurvivalAction = "walking_caregive";
            return true;
        }
        SimpleContainer recInv = getVillagerInventory(recipient);
        if (recInv == null) return false;

        TownsteadDeepBridge.DeepNeedsView recNeeds = TownsteadDeepBridge.readNeeds(recipient);
        boolean needsDrink = recNeeds.available() && recNeeds.isProactiveThirst();

        for (int i = 0; i < giverInv.getContainerSize(); i++) {
            ItemStack s = giverInv.getItem(i);
            if (s.isEmpty()) continue;
            boolean match = needsDrink ? TownsteadDeepBridge.isDrinkItem(s) : isSafeReadyFood(s, recipient);
            if (!match) continue;
            ItemStack handoff = s.copyWithCount(1);
            ItemStack rem = recInv.addItem(handoff);
            if (rem.isEmpty()) {
                s.shrink(1);
                if (s.isEmpty()) giverInv.setItem(i, ItemStack.EMPTY);
                giver.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                st.lastWorkActionTick = now;
                st.lastSurvivalAction = "shared_with_neighbor";
                cooperativeShares.incrementAndGet();
                return true;
            }
        }
        return false;
    }

    private boolean executeSurplusDeposit(ServerLevel level, Mob mob, SimpleContainer inv,
                                          SettlementSurvivalCoordinator.SettlementCache cache,
                                          VillagerNavigationController nav, CompatHub compatHub,
                                          SurvivalState st, long now) {
        Optional<BlockPos> chestOpt = findBestAccessibleDepositContainer(level, mob, cache, nav, compatHub, now);
        if (chestOpt.isEmpty()) return false;
        BlockPos bestChest = chestOpt.get();
        if (mob.blockPosition().distSqr(bestChest) > 9.0) {
            BlockPos stand = findAdjacentStandingTile(level, mob, bestChest, compatHub).orElse(bestChest);
            if (nav.navigateIfNeeded(level, mob, bestChest, stand, "deposit_chest",
                    "deposit_chest:" + bestChest.asLong(), SHARED_CONTAINER_CAPACITY, 0.58, 2, now, 120L)) {
                st.lastSurvivalAction = "walking_deposit_surplus";
                return true;
            }
            return false;
        }
        int foodToDeposit = SettlementShortagePlanner.RationPolicy.DEFAULT.surplusFoodToDeposit(countReadyFood(inv, mob));
        int drinkToDeposit = SettlementShortagePlanner.RationPolicy.DEFAULT.surplusDrinksToDeposit(countDrinks(inv));
        int rawToDeposit = SettlementShortagePlanner.RationPolicy.DEFAULT.surplusRawProduceToDeposit(countRawFoodAndWheat(inv));
        boolean deposited = false;
        if (foodToDeposit > 0) {
            deposited |= depositItemsToContainer(level, mob, inv, bestChest, 0, foodToDeposit, compatHub);
        }
        if (drinkToDeposit > 0) {
            deposited |= depositItemsToContainer(level, mob, inv, bestChest, 1, drinkToDeposit, compatHub);
        }
        if (rawToDeposit > 0) {
            deposited |= depositItemsToContainer(level, mob, inv, bestChest, 2, rawToDeposit, compatHub);
        }
        if (deposited) {
            st.lastWorkActionTick = now;
            st.lastSurvivalAction = "deposited_surplus@" + bestChest.toShortString();
            surplusDeposits.incrementAndGet();
            return true;
        }
        return false;
    }

    private boolean executeWaterFetchOrPurify(ServerLevel level, Mob mob, SimpleContainer inv,
                                              SettlementSurvivalCoordinator.SettlementCache cache,
                                              VillagerNavigationController nav, CompatHub compatHub,
                                              SurvivalState st, long now) {
        int impureSlot = findImpureWaterSlot(inv);
        if (impureSlot >= 0 && !cache.cookingStations.isEmpty()) {
            Optional<BlockPos> stationOpt = findBestAccessibleStation(level, mob, cache.cookingStations, "purify_station", nav, compatHub, now);
            if (stationOpt.isPresent()) {
                BlockPos station = stationOpt.get();
                if (mob.blockPosition().distSqr(station) <= 9.0) {
                    ItemStack raw = inv.getItem(impureSlot);
                    ItemStack purified = TownsteadDeepBridge.purifyWaterItem(raw);
                    if (!purified.isEmpty()) {
                        raw.shrink(1);
                        if (raw.isEmpty()) inv.setItem(impureSlot, ItemStack.EMPTY);
                        inv.addItem(purified);
                        level.playSound(null, station, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.35f, 1.4f);
                        st.lastWorkActionTick = now;
                        st.lastSurvivalAction = "purified_water";
                        itemsCookedOrPurified.incrementAndGet();
                        return true;
                    }
                } else {
                    BlockPos stand = findAdjacentStandingTile(level, mob, station, compatHub).orElse(station);
                    if (nav.navigateIfNeeded(level, mob, station, stand, "purify_station",
                            "purify_station:" + station.asLong(), SHARED_STATION_CAPACITY, 0.6, 2, now, 120L)) {
                        st.lastSurvivalAction = "walking_purify_water";
                        return true;
                    }
                }
            }
        }

        Optional<BlockPos> waterOpt = findBestAccessibleWaterSource(level, mob, cache, nav, compatHub, now);
        if (waterOpt.isPresent()) {
            BlockPos waterPos = waterOpt.get();
            if (mob.blockPosition().distSqr(waterPos) <= 9.0) {
                return drinkOrFillAtWaterPos(level, mob, waterPos, cache, st, now);
            } else {
                BlockPos stand = findAdjacentStandingTile(level, mob, waterPos, compatHub).orElse(waterPos);
                if (nav.navigateIfNeeded(level, mob, waterPos, stand, "fetch_water",
                        "water_source:" + waterPos.asLong(), SHARED_STATION_CAPACITY, 0.6, 2, now, 120L)) {
                    st.lastSurvivalAction = "walking_fetch_water";
                    return true;
                }
            }
        }
        return false;
    }

    private boolean executeCookOrBake(ServerLevel level, Mob mob, SimpleContainer inv,
                                      SettlementSurvivalCoordinator.SettlementCache cache,
                                      VillagerNavigationController nav, CompatHub compatHub,
                                      SurvivalState st, long now) {
        if (tryCraftBreadFromInventory(mob)) {
            st.lastWorkActionTick = now;
            st.lastSurvivalAction = "baked_bread_from_wheat";
            itemsCookedOrPurified.incrementAndGet();
            return true;
        }
        if (cache.cookingStations.isEmpty()) return false;
        int rawSlot = findCookableRawFoodSlot(inv);
        if (rawSlot < 0) {
            Optional<BlockPos> rawChest = findBestAccessibleContainer(level, mob, cache, false, true, nav, compatHub, now);
            if (rawChest.isPresent()) {
                BlockPos cp = rawChest.get();
                if (mob.blockPosition().distSqr(cp) <= 9.0) {
                    if (withdrawRawIngredientFromContainer(level, mob, cp, 3, compatHub)) {
                        if (tryCraftBreadFromInventory(mob)) {
                            st.lastWorkActionTick = now;
                            st.lastSurvivalAction = "baked_bread_from_chest_wheat";
                            itemsCookedOrPurified.incrementAndGet();
                            return true;
                        }
                        rawSlot = findCookableRawFoodSlot(inv);
                    }
                } else {
                    BlockPos stand = findAdjacentStandingTile(level, mob, cp, compatHub).orElse(cp);
                    if (nav.navigateIfNeeded(level, mob, cp, stand, "raw_chest",
                            "raw_chest:" + cp.asLong(), SHARED_CONTAINER_CAPACITY, 0.58, 2, now, 120L)) {
                        st.lastSurvivalAction = "walking_raw_ingredients";
                        return true;
                    }
                }
            }
            if (rawSlot < 0) return false;
        }

        Optional<BlockPos> stationOpt = findBestAccessibleStation(level, mob, cache.cookingStations, "cook_station", nav, compatHub, now);
        if (stationOpt.isEmpty()) return false;
        BlockPos station = stationOpt.get();
        if (mob.blockPosition().distSqr(station) > 9.0) {
            BlockPos stand = findAdjacentStandingTile(level, mob, station, compatHub).orElse(station);
            if (nav.navigateIfNeeded(level, mob, station, stand, "cook_station",
                    "cook_station:" + station.asLong(), SHARED_STATION_CAPACITY, 0.6, 2, now, 120L)) {
                st.lastSurvivalAction = "walking_cook_station";
                return true;
            }
            return false;
        }

        ItemStack rawStack = inv.getItem(rawSlot);
        ItemStack cooked = resolveSmeltingFoodResult(level, rawStack, mob);
        if (cooked.isEmpty()) return false;

        rawStack.shrink(1);
        if (rawStack.isEmpty()) inv.setItem(rawSlot, ItemStack.EMPTY);
        inv.addItem(cooked);
        level.playSound(null, station, SoundEvents.CAMPFIRE_CRACKLE, SoundSource.BLOCKS, 0.5f, 1.1f);
        st.lastWorkActionTick = now;
        st.lastSurvivalAction = "cooked_food@" + station.toShortString();
        itemsCookedOrPurified.incrementAndGet();
        return true;
    }

    private boolean executeHarvestAndReplant(ServerLevel level, Mob mob, SimpleContainer inv,
                                             SettlementSurvivalCoordinator.SettlementCache cache,
                                             VillagerNavigationController nav, CompatHub compatHub,
                                             SurvivalState st, long now) {
        Optional<BlockPos> cropOpt = findBestAccessibleCrop(level, mob, cache, nav, compatHub, now);
        if (cropOpt.isEmpty()) return false;
        BlockPos cropPos = cropOpt.get();
        if (mob.blockPosition().distSqr(cropPos) > 9.0) {
            if (nav.navigateIfNeeded(level, mob, cropPos, cropPos, "crop",
                    "crop:" + cropPos.asLong(), 1, 0.6, 1, now, 120L)) {
                st.lastSurvivalAction = "walking_harvest_crop";
                return true;
            }
            return false;
        }
        if (!level.isLoaded(cropPos)) return false;
        BlockState state = level.getBlockState(cropPos);
        if (!(state.getBlock() instanceof CropBlock crop) || !crop.isMaxAge(state)) {
            cache.evictHarvestedCrop(cropPos);
            return false;
        }
        if (!TownsteadDeepBridge.mayAccess(level, mob, cropPos)) return false;

        List<ItemStack> drops = net.minecraft.world.level.block.Block.getDrops(state, level, cropPos, null, mob, ItemStack.EMPTY);
        boolean consumedReplantSeed = false;
        for (ItemStack drop : drops) {
            if (drop.isEmpty()) continue;
            if (!consumedReplantSeed && isCropSeed(drop)) {
                drop.shrink(1);
                consumedReplantSeed = true;
            }
            if (!drop.isEmpty()) {
                inv.addItem(drop.copy());
            }
        }
        level.setBlock(cropPos, crop.getStateForAge(0), 3);
        cache.evictHarvestedCrop(cropPos);
        nav.crowdCoordinator().release("crop:" + cropPos.asLong(), mob.getUUID());
        level.playSound(null, cropPos, SoundEvents.CROP_BREAK, SoundSource.BLOCKS, 0.6f, 1.0f);
        st.lastWorkActionTick = now;
        st.lastSurvivalAction = "harvested_replanted@" + cropPos.toShortString();
        cropsHarvested.incrementAndGet();
        return true;
    }

    private boolean executeForageBerries(ServerLevel level, Mob mob, SimpleContainer inv,
                                         SettlementSurvivalCoordinator.SettlementCache cache,
                                         VillagerNavigationController nav, CompatHub compatHub,
                                         SurvivalState st, long now) {
        Optional<BlockPos> bushOpt = findBestAccessibleBerryBush(level, mob, cache, nav, compatHub, now);
        if (bushOpt.isEmpty()) return false;
        BlockPos bushPos = bushOpt.get();
        if (mob.blockPosition().distSqr(bushPos) > 9.0) {
            BlockPos standPos = findAdjacentStandingTile(level, mob, bushPos, compatHub).orElse(bushPos);
            if (nav.navigateIfNeeded(level, mob, bushPos, standPos, "berry",
                    "berry:" + bushPos.asLong(), 1, 0.58, 1, now, 120L)) {
                st.lastSurvivalAction = "walking_forage_berries";
                return true;
            }
            return false;
        }
        BlockState state = level.getBlockState(bushPos);
        if (!(state.getBlock() instanceof SweetBerryBushBlock)) {
            cache.evictBerryBush(bushPos);
            return false;
        }
        int age = state.getValue(SweetBerryBushBlock.AGE);
        if (age < 2) {
            cache.evictBerryBush(bushPos);
            return false;
        }
        int count = age == 3 ? 2 : 1;
        inv.addItem(new ItemStack(Items.SWEET_BERRIES, count));
        level.setBlock(bushPos, state.setValue(SweetBerryBushBlock.AGE, 1), 2);
        cache.evictBerryBush(bushPos);
        nav.crowdCoordinator().release("berry:" + bushPos.asLong(), mob.getUUID());
        level.playSound(null, bushPos, SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES, SoundSource.BLOCKS, 0.6f, 1.0f);
        st.lastWorkActionTick = now;
        st.lastSurvivalAction = "foraged_berries";
        cropsHarvested.incrementAndGet();
        return true;
    }

    private boolean withdrawFromContainer(ServerLevel level, Mob mob, BlockPos pos, boolean wantDrink,
                                          int maxCount, CompatHub compatHub) {
        if (!LockAndAccessGuard.mayAccessStorage(level, mob, pos, true, compatHub)) return false;
        SimpleContainer inv = getVillagerInventory(mob);
        if (inv == null) return false;
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) return false;

        int remaining = maxCount;
        if (be instanceof Container container) {
            for (int i = 0; i < container.getContainerSize() && remaining > 0; i++) {
                ItemStack s = container.getItem(i);
                if (s.isEmpty()) continue;
                boolean match = wantDrink ? TownsteadDeepBridge.isDrinkItem(s) : isSafeReadyFood(s, mob);
                if (!match) continue;
                int take = Math.min(remaining, s.getCount());
                ItemStack extracted = container.removeItem(i, take);
                ItemStack leftover = inv.addItem(extracted);
                if (!leftover.isEmpty()) {
                    if (container.getItem(i).isEmpty()) {
                        container.setItem(i, leftover);
                    } else {
                        container.getItem(i).grow(leftover.getCount());
                    }
                    break;
                }
                remaining -= take;
            }
            if (remaining < maxCount) {
                container.setChanged();
                TownsteadDeepBridge.invalidateVillageStorageAt(level, pos);
                return true;
            }
            return false;
        }
        Optional<IItemHandler> handlerOpt = be.getCapability(ForgeCapabilities.ITEM_HANDLER).resolve();
        if (handlerOpt.isPresent()) {
            IItemHandler h = handlerOpt.get();
            for (int i = 0; i < h.getSlots() && remaining > 0; i++) {
                ItemStack s = h.getStackInSlot(i);
                if (s.isEmpty()) continue;
                boolean match = wantDrink ? TownsteadDeepBridge.isDrinkItem(s) : isSafeReadyFood(s, mob);
                if (!match) continue;
                ItemStack extracted = h.extractItem(i, remaining, false);
                if (!extracted.isEmpty()) {
                    ItemStack leftover = inv.addItem(extracted);
                    if (!leftover.isEmpty()) {
                        h.insertItem(i, leftover, false);
                        break;
                    }
                    remaining -= extracted.getCount();
                }
            }
            if (remaining < maxCount) {
                TownsteadDeepBridge.invalidateVillageStorageAt(level, pos);
                return true;
            }
            return false;
        }
        return false;
    }

    /** mode: 0 = ready food, 1 = drinks, 2 = raw cookable food & wheat */
    private boolean depositItemsToContainer(ServerLevel level, Mob mob, SimpleContainer inv, BlockPos pos,
                                            int mode, int maxCount, CompatHub compatHub) {
        if (!LockAndAccessGuard.mayAccessStorage(level, mob, pos, false, compatHub)) return false;
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) return false;
        int remaining = maxCount;

        for (int i = 0; i < inv.getContainerSize() && remaining > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty()) continue;
            boolean match = switch (mode) {
                case 1 -> TownsteadDeepBridge.isDrinkItem(s);
                case 2 -> isCookableRawFood(s) || s.is(Items.WHEAT);
                default -> isSafeReadyFood(s, mob);
            };
            if (!match) continue;
            int move = Math.min(remaining, s.getCount());
            ItemStack toInsert = s.copyWithCount(move);
            ItemStack leftover = insertIntoBlockEntity(be, toInsert);
            int inserted = move - leftover.getCount();
            if (inserted > 0) {
                s.shrink(inserted);
                if (s.isEmpty()) inv.setItem(i, ItemStack.EMPTY);
                remaining -= inserted;
            }
        }
        if (remaining < maxCount) {
            TownsteadDeepBridge.invalidateVillageStorageAt(level, pos);
            return true;
        }
        return false;
    }

    private static ItemStack insertIntoBlockEntity(BlockEntity be, ItemStack stack) {
        if (be instanceof Container container) {
            ItemStack rem = stack.copy();
            for (int i = 0; i < container.getContainerSize() && !rem.isEmpty(); i++) {
                ItemStack slot = container.getItem(i);
                if (slot.isEmpty()) {
                    container.setItem(i, rem.copy());
                    rem = ItemStack.EMPTY;
                } else if (ItemStack.isSameItemSameTags(slot, rem) && slot.getCount() < slot.getMaxStackSize()) {
                    int add = Math.min(rem.getCount(), slot.getMaxStackSize() - slot.getCount());
                    slot.grow(add);
                    rem.shrink(add);
                }
            }
            container.setChanged();
            return rem;
        }
        Optional<IItemHandler> handlerOpt = be.getCapability(ForgeCapabilities.ITEM_HANDLER).resolve();
        if (handlerOpt.isPresent()) {
            IItemHandler h = handlerOpt.get();
            ItemStack rem = stack.copy();
            for (int i = 0; i < h.getSlots() && !rem.isEmpty(); i++) {
                rem = h.insertItem(i, rem, false);
            }
            return rem;
        }
        return stack;
    }

    private static boolean tryCraftBreadFromInventory(Mob mob) {
        SimpleContainer inv = getVillagerInventory(mob);
        if (inv == null) return false;
        int wheatCount = countWheat(inv);
        if (wheatCount < 3) return false;
        int toConsume = 3;
        for (int i = 0; i < inv.getContainerSize() && toConsume > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.is(Items.WHEAT)) continue;
            int take = Math.min(toConsume, s.getCount());
            s.shrink(take);
            if (s.isEmpty()) inv.setItem(i, ItemStack.EMPTY);
            toConsume -= take;
        }
        inv.addItem(new ItemStack(Items.BREAD, 1));
        return true;
    }

    private static ItemStack resolveSmeltingFoodResult(ServerLevel level, ItemStack rawStack, Mob mob) {
        SimpleContainer tmp = new SimpleContainer(rawStack.copyWithCount(1));
        Optional<SmeltingRecipe> rec = level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, tmp, level);
        if (rec.isPresent()) {
            ItemStack out = rec.get().getResultItem(level.registryAccess()).copy();
            if (!out.isEmpty() && isSafeReadyFood(out, mob)) {
                return out;
            }
        }
        return ItemStack.EMPTY;
    }

    private boolean withdrawRawIngredientFromContainer(ServerLevel level, Mob mob, BlockPos pos,
                                                       int maxCount, CompatHub compatHub) {
        if (!LockAndAccessGuard.mayAccessStorage(level, mob, pos, true, compatHub)) return false;
        SimpleContainer inv = getVillagerInventory(mob);
        if (inv == null) return false;
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) return false;
        int remaining = maxCount;
        if (be instanceof Container c) {
            for (int i = 0; i < c.getContainerSize() && remaining > 0; i++) {
                ItemStack s = c.getItem(i);
                if (s.isEmpty() || (!isCookableRawFood(s) && !s.is(Items.WHEAT))) continue;
                int take = Math.min(remaining, s.getCount());
                ItemStack extracted = c.removeItem(i, take);
                ItemStack leftover = inv.addItem(extracted);
                if (!leftover.isEmpty()) {
                    if (c.getItem(i).isEmpty()) c.setItem(i, leftover);
                    else c.getItem(i).grow(leftover.getCount());
                    break;
                }
                remaining -= take;
            }
            if (remaining < maxCount) {
                c.setChanged();
                return true;
            }
            return false;
        }
        Optional<IItemHandler> hOpt = be.getCapability(ForgeCapabilities.ITEM_HANDLER).resolve();
        if (hOpt.isPresent()) {
            IItemHandler h = hOpt.get();
            for (int i = 0; i < h.getSlots() && remaining > 0; i++) {
                ItemStack s = h.getStackInSlot(i);
                if (s.isEmpty() || (!isCookableRawFood(s) && !s.is(Items.WHEAT))) continue;
                ItemStack extracted = h.extractItem(i, remaining, false);
                if (!extracted.isEmpty()) {
                    ItemStack leftover = inv.addItem(extracted);
                    if (!leftover.isEmpty()) {
                        h.insertItem(i, leftover, false);
                        break;
                    }
                    remaining -= extracted.getCount();
                }
            }
            return remaining < maxCount;
        }
        return false;
    }

    /**
     * Congestion-spread, accessibility-probed container finder (food, drink, or raw ingredients).
     * Penalizes crowded chests so villagers fan out across available storage instead of stampeding one chest.
     */
    private Optional<BlockPos> findBestAccessibleContainer(ServerLevel level, Mob mob,
                                                           SettlementSurvivalCoordinator.SettlementCache cache,
                                                           boolean wantDrink, boolean wantRaw,
                                                           VillagerNavigationController nav,
                                                           CompatHub compatHub, long now) {
        String cat = wantRaw ? "raw_chest" : (wantDrink ? "drink_chest" : "food_chest");
        List<ScoredPos> candidates = new ArrayList<>();
        for (BlockPos pos : cache.communalContainers) {
            if (!level.isLoaded(pos)) continue;
            if (!LockAndAccessGuard.mayAccessStorage(level, mob, pos, true, compatHub)) continue;
            if (nav.isTargetTemporarilyUnreachable(level, mob, pos, now)) continue;
            int others = nav.crowdCoordinator().countOtherClaimants(cat + ":" + pos.asLong(), mob.getUUID(), now);
            if (others >= SHARED_CONTAINER_CAPACITY) continue;
            BlockEntity be = level.getBlockEntity(pos);
            if (be == null) continue;
            boolean hasMatch = wantRaw ? containerHasRawIngredient(be) : containerHasItem(be, wantDrink, mob);
            if (!hasMatch) continue;
            double score = pos.distSqr(mob.blockPosition()) + others * 81.0;
            if (TownsteadDeepBridge.isClaimedByOtherInTownstead(level, mob.getUUID(), "refuel", pos)) {
                score += 64.0;
            }
            candidates.add(new ScoredPos(pos, score));
        }
        return pickFirstAccessible(level, mob, candidates, nav, compatHub, true, now);
    }

    private Optional<BlockPos> findBestAccessibleDepositContainer(ServerLevel level, Mob mob,
                                                                  SettlementSurvivalCoordinator.SettlementCache cache,
                                                                  VillagerNavigationController nav,
                                                                  CompatHub compatHub, long now) {
        List<ScoredPos> candidates = new ArrayList<>();
        for (BlockPos pos : cache.communalContainers) {
            if (!level.isLoaded(pos)) continue;
            if (!LockAndAccessGuard.mayAccessStorage(level, mob, pos, false, compatHub)) continue;
            if (nav.isTargetTemporarilyUnreachable(level, mob, pos, now)) continue;
            int others = nav.crowdCoordinator().countOtherClaimants("deposit_chest:" + pos.asLong(), mob.getUUID(), now);
            if (others >= SHARED_CONTAINER_CAPACITY) continue;
            double score = pos.distSqr(mob.blockPosition()) + others * 64.0;
            candidates.add(new ScoredPos(pos, score));
        }
        return pickFirstAccessible(level, mob, candidates, nav, compatHub, true, now);
    }

    private Optional<BlockPos> findBestAccessibleWaterSource(ServerLevel level, Mob mob,
                                                             SettlementSurvivalCoordinator.SettlementCache cache,
                                                             VillagerNavigationController nav,
                                                             CompatHub compatHub, long now) {
        List<ScoredPos> candidates = new ArrayList<>();
        for (BlockPos pos : cache.waterSources) {
            if (!level.isLoaded(pos)) continue;
            BlockState st = level.getBlockState(pos);
            if (!NavigationTags.isWaterSourceBlock(st)) continue;
            if (nav.isTargetTemporarilyUnreachable(level, mob, pos, now)) continue;
            if (!TownsteadDeepBridge.mayAccess(level, mob, pos)) continue;
            int others = nav.crowdCoordinator().countOtherClaimants("water_source:" + pos.asLong(), mob.getUUID(), now);
            if (others >= SHARED_STATION_CAPACITY) continue;
            boolean clean = NavigationTags.isCleanWaterBlock(st);
            double score = pos.distSqr(mob.blockPosition()) - (clean ? 144.0 : 0.0) + others * 64.0;
            candidates.add(new ScoredPos(pos, score));
        }
        return pickFirstAccessible(level, mob, candidates, nav, compatHub, true, now);
    }

    private Optional<BlockPos> findBestAccessibleStation(ServerLevel level, Mob mob, List<BlockPos> stations,
                                                         String category, VillagerNavigationController nav,
                                                         CompatHub compatHub, long now) {
        List<ScoredPos> candidates = new ArrayList<>();
        for (BlockPos pos : stations) {
            if (!level.isLoaded(pos)) continue;
            if (!NavigationTags.isUsableCookingStation(level.getBlockState(pos))) continue;
            if (nav.isTargetTemporarilyUnreachable(level, mob, pos, now)) continue;
            if (!TownsteadDeepBridge.mayAccess(level, mob, pos)) continue;
            int others = nav.crowdCoordinator().countOtherClaimants(category + ":" + pos.asLong(), mob.getUUID(), now);
            if (others >= SHARED_STATION_CAPACITY) continue;
            double score = pos.distSqr(mob.blockPosition()) + others * 64.0;
            candidates.add(new ScoredPos(pos, score));
        }
        return pickFirstAccessible(level, mob, candidates, nav, compatHub, true, now);
    }

    private Optional<BlockPos> findBestAccessibleCrop(ServerLevel level, Mob mob,
                                                      SettlementSurvivalCoordinator.SettlementCache cache,
                                                      VillagerNavigationController nav,
                                                      CompatHub compatHub, long now) {
        List<ScoredPos> candidates = new ArrayList<>();
        for (BlockPos pos : cache.matureCrops) {
            if (!level.isLoaded(pos)) continue;
            BlockState st = level.getBlockState(pos);
            if (!(st.getBlock() instanceof CropBlock crop) || !crop.isMaxAge(st)) continue;
            if (nav.isTargetTemporarilyUnreachable(level, mob, pos, now)) continue;
            if (nav.crowdCoordinator().isClaimedByOther("crop:" + pos.asLong(), mob.getUUID(), now)) continue;
            if (!TownsteadDeepBridge.mayAccess(level, mob, pos)) continue;
            candidates.add(new ScoredPos(pos, pos.distSqr(mob.blockPosition())));
        }
        return pickFirstAccessible(level, mob, candidates, nav, compatHub, false, now);
    }

    private Optional<BlockPos> findBestAccessibleBerryBush(ServerLevel level, Mob mob,
                                                           SettlementSurvivalCoordinator.SettlementCache cache,
                                                           VillagerNavigationController nav,
                                                           CompatHub compatHub, long now) {
        List<ScoredPos> candidates = new ArrayList<>();
        for (BlockPos pos : cache.berryBushes) {
            if (!level.isLoaded(pos)) continue;
            BlockState st = level.getBlockState(pos);
            if (!(st.getBlock() instanceof SweetBerryBushBlock) || st.getValue(SweetBerryBushBlock.AGE) < 2) continue;
            if (nav.isTargetTemporarilyUnreachable(level, mob, pos, now)) continue;
            if (nav.crowdCoordinator().isClaimedByOther("berry:" + pos.asLong(), mob.getUUID(), now)) continue;
            candidates.add(new ScoredPos(pos, pos.distSqr(mob.blockPosition())));
        }
        return pickFirstAccessible(level, mob, candidates, nav, compatHub, true, now);
    }

    private Optional<BlockPos> pickFirstAccessible(ServerLevel level, Mob mob, List<ScoredPos> candidates,
                                                   VillagerNavigationController nav, CompatHub compatHub,
                                                   boolean useAdjacentStandTile, long now) {
        if (candidates.isEmpty()) return Optional.empty();
        candidates.sort(Comparator.comparingDouble(ScoredPos::score));
        int probes = 0;
        for (ScoredPos sp : candidates) {
            BlockPos target = sp.pos();
            if (mob.blockPosition().distSqr(target) <= 9.0
                    && SafePositionValidator.hasUnobstructedReach(level, mob.blockPosition(), target, compatHub)) {
                return Optional.of(target);
            }
            if (probes >= MAX_ACCESSIBILITY_PROBES) {
                break;
            }
            probes++;
            Optional<BlockPos> standOpt = useAdjacentStandTile
                    ? findAdjacentStandingTile(level, mob, target, compatHub)
                    : Optional.of(target);
            if (standOpt.isEmpty()) {
                nav.markTargetUnreachable(level, mob, target, now, 400);
                continue;
            }
            BlockPos probePos = standOpt.get();
            if (nav.isDestinationAccessible(level, mob, probePos, compatHub)) {
                return Optional.of(target);
            }
            if (!probePos.equals(target)) {
                nav.markTargetUnreachable(level, mob, target, now, 400);
            }
        }
        return Optional.empty();
    }

    private static boolean containerHasRawIngredient(BlockEntity be) {
        if (be instanceof Container c) {
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack s = c.getItem(i);
                if (!s.isEmpty() && (isCookableRawFood(s) || s.is(Items.WHEAT))) return true;
            }
            return false;
        }
        Optional<IItemHandler> hOpt = be.getCapability(ForgeCapabilities.ITEM_HANDLER).resolve();
        if (hOpt.isPresent()) {
            IItemHandler h = hOpt.get();
            for (int i = 0; i < h.getSlots(); i++) {
                ItemStack s = h.getStackInSlot(i);
                if (!s.isEmpty() && (isCookableRawFood(s) || s.is(Items.WHEAT))) return true;
            }
        }
        return false;
    }

    private static boolean containerHasItem(BlockEntity be, boolean wantDrink, Mob mob) {
        if (be instanceof Container c) {
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack s = c.getItem(i);
                if (!s.isEmpty() && (wantDrink ? TownsteadDeepBridge.isDrinkItem(s) : isSafeReadyFood(s, mob))) {
                    return true;
                }
            }
            return false;
        }
        Optional<IItemHandler> hOpt = be.getCapability(ForgeCapabilities.ITEM_HANDLER).resolve();
        if (hOpt.isPresent()) {
            IItemHandler h = hOpt.get();
            for (int i = 0; i < h.getSlots(); i++) {
                ItemStack s = h.getStackInSlot(i);
                if (!s.isEmpty() && (wantDrink ? TownsteadDeepBridge.isDrinkItem(s) : isSafeReadyFood(s, mob))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Optional<ItemEntity> findNearbyGroundFood(ServerLevel level, Mob mob,
                                                             VillagerNavigationController nav, long now) {
        var cfg = DropOriginTracker.currentConfig();
        List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class,
                new AABB(mob.blockPosition()).inflate(10.0, 3.0, 10.0),
                ie -> {
                    if (!ie.isAlive() || ie.hasPickUpDelay() || !isSafeReadyFood(ie.getItem(), mob)) {
                        return false;
                    }
                    var dCtx = DropOriginTracker.buildContext(
                            level, ie, true, false,
                            nav.isTargetTemporarilyUnreachable(level, mob, ie.blockPosition(), now),
                            true, false);
                    return dev.otectus.mcaactivities.core.logistics.DropEligibilityPolicy
                            .evaluate(dCtx, mob.getUUID(), now, cfg)
                            == dev.otectus.mcaactivities.core.logistics.DropEligibilityPolicy.Verdict.ELIGIBLE;
                });
        return drops.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(mob)));
    }

    private static Optional<Mob> findNearbyNeedyVillager(ServerLevel level, Mob giver,
                                                         boolean canGiveFood, boolean canGiveDrink) {
        if (!canGiveFood && !canGiveDrink) return Optional.empty();
        List<Mob> peers = level.getEntitiesOfClass(Mob.class,
                new AABB(giver.blockPosition()).inflate(14.0, 4.0, 14.0),
                m -> m != giver && m.isAlive()
                        && (m instanceof AbstractVillager || McaCompat.isMcaVillager(m)));
        for (Mob peer : peers) {
            TownsteadDeepBridge.DeepNeedsView nv = TownsteadDeepBridge.readNeeds(peer);
            if (nv.available()) {
                if (canGiveDrink && nv.thirstSimulated() && nv.thirst() <= 8) return Optional.of(peer);
                if (canGiveFood && (nv.hunger() <= 35 || nv.collapsed())) return Optional.of(peer);
            } else if (canGiveFood && (peer.isBaby() || peer.getHealth() < peer.getMaxHealth() * 0.6f)) {
                return Optional.of(peer);
            }
        }
        return Optional.empty();
    }

    private static Optional<BlockPos> findAdjacentStandingTile(ServerLevel level, Mob mob, BlockPos target,
                                                               CompatHub compatHub) {
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (int[] d : dirs) {
            boolean diagonal = d[0] != 0 && d[1] != 0;
            for (int dy = 0; dy <= 1; dy++) {
                BlockPos cand = target.offset(d[0], dy, d[1]);
                if (!SafePositionValidator.isSafeStandingPos(level, mob, cand, compatHub)) continue;
                if (diagonal && isCornerSealed(level, target, d[0], dy, d[1])) continue;
                if (!SafePositionValidator.hasUnobstructedReach(level, cand, target, compatHub)) continue;
                double dist = cand.distSqr(mob.blockPosition()) + (diagonal ? 1.5 : 0.0);
                if (dist < bestDist) {
                    bestDist = dist;
                    best = cand;
                }
            }
        }
        return Optional.ofNullable(best);
    }

    private static boolean isCornerSealed(ServerLevel level, BlockPos target, int dx, int dy, int dz) {
        BlockPos sideX = target.offset(dx, dy, 0);
        BlockPos sideZ = target.offset(0, dy, dz);
        boolean blockX = !level.isLoaded(sideX)
                || NavigationTags.isVerticalTrapdoor(level.getBlockState(sideX))
                || !level.getBlockState(sideX).getCollisionShape(level, sideX).isEmpty();
        boolean blockZ = !level.isLoaded(sideZ)
                || NavigationTags.isVerticalTrapdoor(level.getBlockState(sideZ))
                || !level.getBlockState(sideZ).getCollisionShape(level, sideZ).isEmpty();
        return blockX && blockZ;
    }

    public static SimpleContainer getVillagerInventory(Mob mob) {
        if (mob instanceof AbstractVillager av) {
            return av.getInventory();
        }
        return null;
    }

    public static boolean isSafeReadyFood(ItemStack stack) {
        return isSafeReadyFood(stack, null);
    }

    public static boolean isSafeReadyFood(ItemStack stack, LivingEntity mob) {
        if (stack == null || stack.isEmpty() || !stack.isEdible()) return false;
        Item item = stack.getItem();
        if (item == Items.ROTTEN_FLESH || item == Items.SPIDER_EYE || item == Items.POISONOUS_POTATO
                || item == Items.PUFFERFISH || item == Items.CHORUS_FRUIT || item == Items.SUSPICIOUS_STEW) {
            return false;
        }
        if (isCookableRawFood(stack)) {
            return false;
        }
        FoodProperties props = stack.getFoodProperties(mob);
        if (props != null) {
            for (var pair : props.getEffects()) {
                if (pair.getFirst() != null
                        && pair.getFirst().getEffect().getCategory() == MobEffectCategory.HARMFUL) {
                    return false;
                }
            }
        }
        if (mob != null && !TownsteadDeepBridge.isFoodSafeInTownstead(stack, mob)) {
            return false;
        }
        return true;
    }

    public static boolean isCookableRawFood(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        Item item = stack.getItem();
        return item == Items.BEEF || item == Items.PORKCHOP || item == Items.CHICKEN
                || item == Items.MUTTON || item == Items.RABBIT || item == Items.COD
                || item == Items.SALMON || item == Items.POTATO || item == Items.KELP;
    }

    private static boolean isCropSeed(ItemStack stack) {
        Item item = stack.getItem();
        return item == Items.WHEAT_SEEDS || item == Items.BEETROOT_SEEDS
                || item == Items.CARROT || item == Items.POTATO;
    }

    public static int countReadyFood(SimpleContainer inv) {
        return countReadyFood(inv, null);
    }

    public static int countReadyFood(SimpleContainer inv, LivingEntity mob) {
        int total = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (isSafeReadyFood(s, mob)) total += s.getCount();
        }
        return total;
    }

    public static int countCookableRawFood(SimpleContainer inv) {
        int total = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (isCookableRawFood(s)) total += s.getCount();
        }
        return total;
    }

    public static int countWheat(SimpleContainer inv) {
        int total = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(Items.WHEAT)) total += s.getCount();
        }
        return total;
    }

    public static int countRawFoodAndWheat(SimpleContainer inv) {
        int total = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (isCookableRawFood(s) || s.is(Items.WHEAT)) total += s.getCount();
        }
        return total;
    }

    public static int countDrinks(SimpleContainer inv) {
        int total = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (TownsteadDeepBridge.isDrinkItem(s)) total += s.getCount();
        }
        return total;
    }

    public static int countEmptyVessels(SimpleContainer inv) {
        int total = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (TownsteadDeepBridge.isEmptyWaterVessel(s)) total += s.getCount();
        }
        return total;
    }

    public static int countImpureWater(SimpleContainer inv) {
        int total = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (TownsteadDeepBridge.isImpureWaterItem(s)) total += s.getCount();
        }
        return total;
    }

    private static int findCookableRawFoodSlot(SimpleContainer inv) {
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (isCookableRawFood(inv.getItem(i))) return i;
        }
        return -1;
    }

    private static int findImpureWaterSlot(SimpleContainer inv) {
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (TownsteadDeepBridge.isImpureWaterItem(inv.getItem(i))) return i;
        }
        return -1;
    }
}
