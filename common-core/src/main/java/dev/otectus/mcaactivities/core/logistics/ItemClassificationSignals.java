package dev.otectus.mcaactivities.core.logistics;

import java.util.Set;

/**
 * Immutable, loader-agnostic snapshot of all registry, tag, recipe, NBT/component, and mod-integration
 * signals describing an {@code ItemStack} for dynamic sorting and safety classification.
 */
public record ItemClassificationSignals(
        String itemId,
        String namespace,
        String path,
        Set<String> itemTags,
        int stackCount,
        int maxStackSize,
        int rarityOrdinal,          // 0 = COMMON, 1 = UNCOMMON, 2 = RARE, 3 = EPIC+
        boolean enchanted,
        boolean customNamed,
        boolean hasContainerContents, // shulker box, bundle, backpack, written book, filled map
        boolean hasSpecialCustomData, // non-trivial mod/relic NBT or custom components
        boolean uniqueOrRelic,        // totem, nether star, music disc, enchanted book, smithing template, etc.
        boolean edibleSafeReady,
        boolean edibleHarmful,
        boolean drinkItem,
        boolean cookableRawFood,
        boolean seedOrSapling,
        boolean agriculturalCropOrSupply,
        boolean weapon,
        boolean armor,
        boolean toolOrUtility,
        boolean oreOrMetalOrFuel,
        boolean gemOrCurrencyOrValuable,
        boolean blockItem,
        boolean solidBuildingBlock,
        boolean recipeIngredient,
        boolean smeltableMaterial,
        boolean furnaceFuel,
        boolean professionCraftSupply,
        float composterChance,
        boolean taggedProtectedPreserve,
        boolean taggedIgnoredDrop,
        boolean taggedExplicitWaste,
        boolean taggedCompostPriority,
        ItemCategory explicitTagCategory,
        boolean configBlacklisted,
        boolean configWhitelisted,
        boolean configProtectedPreserve,
        boolean configExplicitWaste
) {
    public boolean isIrreplaceableOrUnique() {
        return enchanted
                || customNamed
                || rarityOrdinal >= 1
                || hasContainerContents
                || hasSpecialCustomData
                || uniqueOrRelic;
    }

    public boolean isHardProtectedFromDestruction() {
        return isIrreplaceableOrUnique()
                || taggedProtectedPreserve
                || configProtectedPreserve;
    }

    public static Builder builder(String itemId) {
        return new Builder(itemId);
    }

    public static final class Builder {
        private final String itemId;
        private final String namespace;
        private final String path;
        private Set<String> itemTags = Set.of();
        private int stackCount = 1;
        private int maxStackSize = 64;
        private int rarityOrdinal = 0;
        private boolean enchanted;
        private boolean customNamed;
        private boolean hasContainerContents;
        private boolean hasSpecialCustomData;
        private boolean uniqueOrRelic;
        private boolean edibleSafeReady;
        private boolean edibleHarmful;
        private boolean drinkItem;
        private boolean cookableRawFood;
        private boolean seedOrSapling;
        private boolean agriculturalCropOrSupply;
        private boolean weapon;
        private boolean armor;
        private boolean toolOrUtility;
        private boolean oreOrMetalOrFuel;
        private boolean gemOrCurrencyOrValuable;
        private boolean blockItem;
        private boolean solidBuildingBlock;
        private boolean recipeIngredient;
        private boolean smeltableMaterial;
        private boolean furnaceFuel;
        private boolean professionCraftSupply;
        private float composterChance;
        private boolean taggedProtectedPreserve;
        private boolean taggedIgnoredDrop;
        private boolean taggedExplicitWaste;
        private boolean taggedCompostPriority;
        private ItemCategory explicitTagCategory;
        private boolean configBlacklisted;
        private boolean configWhitelisted;
        private boolean configProtectedPreserve;
        private boolean configExplicitWaste;

        public Builder(String itemId) {
            String safe = itemId == null ? "minecraft:air" : itemId.trim().toLowerCase(java.util.Locale.ROOT);
            this.itemId = safe;
            int idx = safe.indexOf(':');
            this.namespace = idx >= 0 ? safe.substring(0, idx) : "minecraft";
            this.path = idx >= 0 ? safe.substring(idx + 1) : safe;
        }

        public Builder itemTags(Set<String> v) { this.itemTags = v == null ? Set.of() : v; return this; }
        public Builder stackCount(int v) { this.stackCount = v; return this; }
        public Builder maxStackSize(int v) { this.maxStackSize = v; return this; }
        public Builder rarityOrdinal(int v) { this.rarityOrdinal = v; return this; }
        public Builder enchanted(boolean v) { this.enchanted = v; return this; }
        public Builder customNamed(boolean v) { this.customNamed = v; return this; }
        public Builder hasContainerContents(boolean v) { this.hasContainerContents = v; return this; }
        public Builder hasSpecialCustomData(boolean v) { this.hasSpecialCustomData = v; return this; }
        public Builder uniqueOrRelic(boolean v) { this.uniqueOrRelic = v; return this; }
        public Builder edibleSafeReady(boolean v) { this.edibleSafeReady = v; return this; }
        public Builder edibleHarmful(boolean v) { this.edibleHarmful = v; return this; }
        public Builder drinkItem(boolean v) { this.drinkItem = v; return this; }
        public Builder cookableRawFood(boolean v) { this.cookableRawFood = v; return this; }
        public Builder seedOrSapling(boolean v) { this.seedOrSapling = v; return this; }
        public Builder agriculturalCropOrSupply(boolean v) { this.agriculturalCropOrSupply = v; return this; }
        public Builder weapon(boolean v) { this.weapon = v; return this; }
        public Builder armor(boolean v) { this.armor = v; return this; }
        public Builder toolOrUtility(boolean v) { this.toolOrUtility = v; return this; }
        public Builder oreOrMetalOrFuel(boolean v) { this.oreOrMetalOrFuel = v; return this; }
        public Builder gemOrCurrencyOrValuable(boolean v) { this.gemOrCurrencyOrValuable = v; return this; }
        public Builder blockItem(boolean v) { this.blockItem = v; return this; }
        public Builder solidBuildingBlock(boolean v) { this.solidBuildingBlock = v; return this; }
        public Builder recipeIngredient(boolean v) { this.recipeIngredient = v; return this; }
        public Builder smeltableMaterial(boolean v) { this.smeltableMaterial = v; return this; }
        public Builder furnaceFuel(boolean v) { this.furnaceFuel = v; return this; }
        public Builder professionCraftSupply(boolean v) { this.professionCraftSupply = v; return this; }
        public Builder composterChance(float v) { this.composterChance = v; return this; }
        public Builder taggedProtectedPreserve(boolean v) { this.taggedProtectedPreserve = v; return this; }
        public Builder taggedIgnoredDrop(boolean v) { this.taggedIgnoredDrop = v; return this; }
        public Builder taggedExplicitWaste(boolean v) { this.taggedExplicitWaste = v; return this; }
        public Builder taggedCompostPriority(boolean v) { this.taggedCompostPriority = v; return this; }
        public Builder explicitTagCategory(ItemCategory v) { this.explicitTagCategory = v; return this; }
        public Builder configBlacklisted(boolean v) { this.configBlacklisted = v; return this; }
        public Builder configWhitelisted(boolean v) { this.configWhitelisted = v; return this; }
        public Builder configProtectedPreserve(boolean v) { this.configProtectedPreserve = v; return this; }
        public Builder configExplicitWaste(boolean v) { this.configExplicitWaste = v; return this; }

        public ItemClassificationSignals build() {
            return new ItemClassificationSignals(
                    itemId, namespace, path, itemTags, stackCount, maxStackSize, rarityOrdinal,
                    enchanted, customNamed, hasContainerContents, hasSpecialCustomData, uniqueOrRelic,
                    edibleSafeReady, edibleHarmful, drinkItem, cookableRawFood, seedOrSapling,
                    agriculturalCropOrSupply, weapon, armor, toolOrUtility, oreOrMetalOrFuel,
                    gemOrCurrencyOrValuable, blockItem, solidBuildingBlock, recipeIngredient,
                    smeltableMaterial, furnaceFuel, professionCraftSupply, composterChance,
                    taggedProtectedPreserve, taggedIgnoredDrop, taggedExplicitWaste, taggedCompostPriority,
                    explicitTagCategory, configBlacklisted, configWhitelisted, configProtectedPreserve,
                    configExplicitWaste);
        }
    }
}
