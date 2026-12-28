package dev.otectus.mcaactivities.core.autonomy;

import java.util.Locale;

/**
 * Population-aware settlement resource planner and anti-hoarding ration policy.
 * Recognizes food, water, bed, and shelter shortages and matches autonomous duties
 * to villager profession, capability, and availability without duplicating work.
 */
public final class SettlementShortagePlanner {

    public enum Severity {
        NONE,
        LOW,
        CRITICAL
    }

    public enum Duty {
        NONE,
        HARVEST_AND_REPLANT_CROPS,
        COOK_RAW_FOOD,
        FETCH_OR_PURIFY_WATER,
        DEPOSIT_SURPLUS_STORAGE,
        SHARE_WITH_DEPENDENT,
        FORAGE_EMERGENCY_FOOD
    }

    /**
     * Snapshot of observed settlement resources relative to active population.
     */
    public record SupplySnapshot(
            int population,
            int readyFoodCount,
            int rawFoodCount,
            int drinkItemCount,
            int waterSourceCount,
            int matureCropCount,
            int usableHeatSourceCount,
            int availableBedCount,
            int hungryVillagers,
            int thirstyVillagers
    ) {
        public Severity foodSeverity() {
            int pop = Math.max(1, population);
            if (readyFoodCount < pop || hungryVillagers >= Math.max(1, pop / 3)) {
                return Severity.CRITICAL;
            }
            if (readyFoodCount < pop * 3) {
                return Severity.LOW;
            }
            return Severity.NONE;
        }

        public Severity waterSeverity() {
            int pop = Math.max(1, population);
            if ((drinkItemCount == 0 && waterSourceCount == 0) || thirstyVillagers >= Math.max(1, pop / 3)) {
                return Severity.CRITICAL;
            }
            if (drinkItemCount < pop && waterSourceCount <= 1) {
                return Severity.LOW;
            }
            return Severity.NONE;
        }

        public Severity bedSeverity() {
            int pop = Math.max(1, population);
            if (availableBedCount < Math.max(1, pop / 2)) {
                return Severity.CRITICAL;
            }
            if (availableBedCount < pop) {
                return Severity.LOW;
            }
            return Severity.NONE;
        }
    }

    /**
     * Anti-hoarding personal ration bounds.
     */
    public record RationPolicy(
            int targetFoodReserve,
            int maxFoodCarry,
            int targetDrinkReserve,
            int maxDrinkCarry,
            int minShareFoodReserve,
            int minShareDrinkReserve,
            int maxRawProduceCarry
    ) {
        public RationPolicy(int targetFoodReserve,
                            int maxFoodCarry,
                            int targetDrinkReserve,
                            int maxDrinkCarry,
                            int minShareFoodReserve,
                            int minShareDrinkReserve) {
            this(targetFoodReserve, maxFoodCarry, targetDrinkReserve, maxDrinkCarry,
                    minShareFoodReserve, minShareDrinkReserve, 12);
        }

        public static final RationPolicy DEFAULT = new RationPolicy(3, 5, 2, 3, 2, 2, 12);

        public int foodWithdrawAmount(int currentlyCarried, boolean criticalPersonalNeed) {
            int cap = criticalPersonalNeed ? Math.min(2, targetFoodReserve) : targetFoodReserve;
            return Math.max(0, cap - Math.max(0, currentlyCarried));
        }

        public int drinkWithdrawAmount(int currentlyCarried, boolean criticalPersonalNeed) {
            int cap = criticalPersonalNeed ? 1 : targetDrinkReserve;
            return Math.max(0, cap - Math.max(0, currentlyCarried));
        }

        public int surplusFoodToDeposit(int currentlyCarried) {
            return Math.max(0, currentlyCarried - maxFoodCarry);
        }

        public int surplusDrinksToDeposit(int currentlyCarried) {
            return Math.max(0, currentlyCarried - maxDrinkCarry);
        }

        /** Surplus raw farm produce/wheat to deposit so cooks can turn harvests into meals. */
        public int surplusRawProduceToDeposit(int currentlyCarriedRawAndWheat) {
            return Math.max(0, currentlyCarriedRawAndWheat - maxRawProduceCarry);
        }

        public boolean canShareFood(int currentlyCarried) {
            return currentlyCarried >= minShareFoodReserve;
        }

        public boolean canShareDrink(int currentlyCarried) {
            return currentlyCarried >= minShareDrinkReserve;
        }
    }

    private SettlementShortagePlanner() {}

    /**
     * Backward-compatible overload assuming carried raw ingredients may include wheat.
     */
    public static Duty selectDuty(SupplySnapshot supply,
                                  String professionId,
                                  boolean isChildOrDependent,
                                  boolean isGuardOnDuty,
                                  int carriedReadyFood,
                                  int carriedRawFoodOrWheat,
                                  int carriedDrinks,
                                  int carriedEmptyVessels,
                                  boolean nearbyDependentNeedsHelp,
                                  int activeHarvesters,
                                  int activeCooks,
                                  int activeWaterFetchers,
                                  RationPolicy policy) {
        return selectDuty(supply, professionId, isChildOrDependent, isGuardOnDuty,
                carriedReadyFood, carriedRawFoodOrWheat, 0, carriedDrinks, carriedEmptyVessels,
                nearbyDependentNeedsHelp, activeHarvesters, activeCooks, activeWaterFetchers, policy);
    }

    /**
     * Selects the highest-value settlement duty for a single capable villager based on
     * profession, inventory, settlement shortages, and currently active peer workers.
     */
    public static Duty selectDuty(SupplySnapshot supply,
                                  String professionId,
                                  boolean isChildOrDependent,
                                  boolean isGuardOnDuty,
                                  int carriedReadyFood,
                                  int carriedCookableRawFood,
                                  int carriedWheat,
                                  int carriedDrinks,
                                  int carriedEmptyVessels,
                                  boolean nearbyDependentNeedsHelp,
                                  int activeHarvesters,
                                  int activeCooks,
                                  int activeWaterFetchers,
                                  RationPolicy policy) {
        if (supply == null || isChildOrDependent || isGuardOnDuty) {
            return Duty.NONE;
        }
        RationPolicy rp = policy != null ? policy : RationPolicy.DEFAULT;
        String prof = professionId == null ? "" : professionId.toLowerCase(Locale.ROOT);
        boolean isFarmer = prof.contains("farmer");
        boolean isCookOrButcher = prof.contains("cook") || prof.contains("chef")
                || prof.contains("baker") || prof.contains("butcher");
        boolean isUnassignedOrFlexible = prof.isEmpty() || prof.contains("none") || prof.contains("nitwit")
                || prof.contains("outlaw") || prof.contains("generic");

        Severity foodSev = supply.foodSeverity();
        Severity waterSev = supply.waterSeverity();
        int maxWorkersPerTask = Math.max(1, (int) Math.ceil(Math.max(1, supply.population()) / 4.0));
        int totalRawCarry = Math.max(0, carriedCookableRawFood) + Math.max(0, carriedWheat);

        // 1. Caregiving: immediately share surplus with hungry/thirsty/collapsed neighbor
        if (nearbyDependentNeedsHelp && (rp.canShareFood(carriedReadyFood) || rp.canShareDrink(carriedDrinks))) {
            return Duty.SHARE_WITH_DEPENDENT;
        }

        // 2. Deposit excess surplus (ready food, drinks, or harvested raw produce/wheat) to communal storage
        if (rp.surplusFoodToDeposit(carriedReadyFood) > 0
                || rp.surplusDrinksToDeposit(carriedDrinks) > 0
                || rp.surplusRawProduceToDeposit(totalRawCarry) > 0) {
            return Duty.DEPOSIT_SURPLUS_STORAGE;
        }

        // 3. Dedicated farmers prioritize harvesting & replanting mature crops first
        if (isFarmer && supply.matureCropCount() > 0 && activeHarvesters < maxWorkersPerTask) {
            return Duty.HARVEST_AND_REPLANT_CROPS;
        }

        // 4. Water shortage duty: fill/purify water if vessels or water sources exist
        if (waterSev != Severity.NONE && supply.waterSourceCount() > 0 && activeWaterFetchers < maxWorkersPerTask) {
            if (carriedEmptyVessels > 0 && (isCookOrButcher || isUnassignedOrFlexible || waterSev == Severity.CRITICAL)) {
                return Duty.FETCH_OR_PURIFY_WATER;
            }
        }

        // 5. Cooking raw food / crafting bread when food is low or villager is a cook
        boolean canCookWithHeat = supply.usableHeatSourceCount() > 0
                && (carriedCookableRawFood >= 1 || supply.rawFoodCount() > 0);
        boolean canBakeBreadWithoutHeat = carriedWheat >= 3;
        if ((canCookWithHeat || canBakeBreadWithoutHeat)
                && (foodSev != Severity.NONE || isCookOrButcher)
                && activeCooks < maxWorkersPerTask) {
            if (isCookOrButcher || isUnassignedOrFlexible || foodSev == Severity.CRITICAL) {
                return Duty.COOK_RAW_FOOD;
            }
        }

        // 6. General/emergency harvesting & replanting mature crops during shortages
        if (supply.matureCropCount() > 0 && activeHarvesters < maxWorkersPerTask) {
            if ((foodSev != Severity.NONE && isUnassignedOrFlexible) || foodSev == Severity.CRITICAL) {
                return Duty.HARVEST_AND_REPLANT_CROPS;
            }
        }

        // 7. Emergency foraging fallback (berries/wild crops) when critically short and no managed farm crops ready
        if (foodSev == Severity.CRITICAL && supply.matureCropCount() == 0 && activeHarvesters < maxWorkersPerTask) {
            return Duty.FORAGE_EMERGENCY_FOOD;
        }

        return Duty.NONE;
    }
}
