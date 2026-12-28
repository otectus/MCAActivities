package dev.otectus.mcaactivities.ai.overhaul;

import dev.otectus.mcaactivities.compat.townstead.TownsteadDeepBridge;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.autonomy.SettlementShortagePlanner;
import dev.otectus.mcaactivities.core.logistics.ItemCategory;
import dev.otectus.mcaactivities.core.logistics.ItemClassificationEngine;
import dev.otectus.mcaactivities.core.logistics.ItemClassificationSignals;
import dev.otectus.mcaactivities.core.logistics.SortingRuleSpec;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.BannerPatternItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BookItem;
import net.minecraft.world.item.BottleItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.BundleItem;
import net.minecraft.world.item.CompassItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemNameBlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.LeadItem;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.NameTagItem;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SmithingTemplateItem;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.SpyglassItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.WritableBookItem;
import net.minecraft.world.item.WrittenBookItem;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.StemBlock;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dynamic, recipe-aware, component-aware, tag-aware item classifier bridge for NeoForge 1.21.1.
 */
public final class ItemClassifierBridge {

    private static final class RecipeIndex {
        final Set<Item> recipeIngredients = new HashSet<>();
        final Set<Item> smeltableToFood = new HashSet<>();
        final Set<Item> smeltableToMaterial = new HashSet<>();
    }

    private volatile RecipeIndex recipeIndex;
    private final Map<Item, Set<String>> itemTagCache = new ConcurrentHashMap<>();

    public void invalidateCaches() {
        recipeIndex = null;
        itemTagCache.clear();
    }

    public ItemClassificationEngine.ClassificationResult classify(ServerLevel level,
                                                                  ItemStack stack,
                                                                  SettlementSurvivalCoordinator.SettlementCache cache,
                                                                  List<SortingRuleSpec> datapackRules) {
        if (level == null || stack == null || stack.isEmpty()) {
            return ItemClassificationEngine.classify(null, null, datapackRules);
        }
        RecipeIndex idx = ensureRecipeIndex(level.getServer());
        ItemClassificationSignals signals = extractSignals(stack, idx);
        ItemClassificationEngine.PolicyContext policy = buildPolicyContext(cache);
        return ItemClassificationEngine.classify(signals, policy, datapackRules);
    }

    public ItemClassificationEngine.PolicyContext buildPolicyContext(SettlementSurvivalCoordinator.SettlementCache cache) {
        int pop = cache != null ? Math.max(1, cache.population) : 4;
        int readyFood = cache != null ? cache.readyFoodCount : 0;
        int seedCount = cache != null ? cache.seedReserveCount : 0;
        SettlementShortagePlanner.Severity foodSev = cache != null
                ? cache.snapshot().foodSeverity()
                : SettlementShortagePlanner.Severity.NONE;
        boolean hasComposter = cache != null && !cache.composters.isEmpty();
        boolean hasDisposal = cache != null && !cache.disposalReceptacles.isEmpty();

        return new ItemClassificationEngine.PolicyContext(
                !ActivitiesConfig.COMMON.collectionWhitelist.get().isEmpty(),
                ActivitiesConfig.COMMON.enableComposting.get(),
                ActivitiesConfig.COMMON.allowCompostSurplusSeeds.get(),
                ActivitiesConfig.COMMON.allowCompostSurplusFood.get(),
                ActivitiesConfig.COMMON.seedReservePerVillager.get(),
                ActivitiesConfig.COMMON.foodReservePerVillager.get(),
                ActivitiesConfig.COMMON.enableWasteDisposal.get(),
                pop,
                readyFood,
                seedCount,
                foodSev,
                hasComposter,
                hasDisposal
        );
    }

    public boolean isConfigBlacklistedOrIgnored(ItemStack stack, List<SortingRuleSpec> rules) {
        if (stack == null || stack.isEmpty()) return true;
        if (stack.is(LogisticsTags.IGNORED_DROPS)) return true;
        for (String entry : ActivitiesConfig.COMMON.collectionBlacklist.get()) {
            if (LogisticsTags.matchesConfigEntry(stack, entry)) return true;
        }
        List<? extends String> wl = ActivitiesConfig.COMMON.collectionWhitelist.get();
        if (!wl.isEmpty()) {
            boolean matched = false;
            for (String entry : wl) {
                if (LogisticsTags.matchesConfigEntry(stack, entry)) {
                    matched = true;
                    break;
                }
            }
            if (!matched) return true;
        }
        if (rules != null && !rules.isEmpty()) {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            String itemId = id == null ? "" : id.toString().toLowerCase(Locale.ROOT);
            String ns = id == null ? "" : id.getNamespace().toLowerCase(Locale.ROOT);
            Set<String> tags = getTagStrings(stack);
            for (SortingRuleSpec r : rules) {
                if (r.enabled() && Boolean.TRUE.equals(r.ignoreCollection()) && r.matches(itemId, ns, tags)) {
                    return true;
                }
            }
        }
        return false;
    }

    public ItemClassificationSignals extractSignals(ItemStack stack, RecipeIndex idx) {
        Item item = stack.getItem();
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        String idStr = id == null ? "minecraft:air" : id.toString().toLowerCase(Locale.ROOT);
        String path = id == null ? "" : id.getPath().toLowerCase(Locale.ROOT);
        Set<String> tags = getTagStrings(stack);

        boolean customNamed = stack.has(DataComponents.CUSTOM_NAME);
        ItemEnchantments storedEnch = stack.get(DataComponents.STORED_ENCHANTMENTS);
        boolean enchanted = stack.isEnchanted()
                || item instanceof EnchantedBookItem
                || (storedEnch != null && !storedEnch.isEmpty());
        int rarityOrd = stack.getRarity().ordinal();

        boolean hasContainerContents = hasStoredContainerOrDocumentData(stack, item);
        boolean hasSpecialData = hasNonTrivialCustomData(stack);
        boolean uniqueOrRelic = isUniqueOrRelicItem(stack, item, path);

        boolean drinkItem = TownsteadDeepBridge.isDrinkItem(stack)
                || stack.is(LogisticsTags.TOWNSTEAD_DRINKS)
                || stack.is(LogisticsTags.C_DRINKS);
        boolean edibleSafeReady = VillagerSurvivalController.isSafeReadyFood(stack)
                || stack.is(LogisticsTags.TOWNSTEAD_COOK_OUTPUT);
        boolean cookableRawFood = VillagerSurvivalController.isCookableRawFood(stack)
                || stack.is(LogisticsTags.TOWNSTEAD_COOK_SMELTABLE)
                || idx.smeltableToFood.contains(item);
        boolean edibleHarmful = stack.has(DataComponents.FOOD) && !edibleSafeReady && !cookableRawFood && hasHarmfulEffect(stack);

        boolean seedOrSapling = isSeedOrSapling(stack, item, path);
        boolean agriCropOrSupply = isAgriculturalSupply(stack, item, path);

        boolean weapon = isWeaponItem(stack, item, path);
        boolean armor = isArmorItem(stack, item, path);
        boolean tool = isToolOrUtilityItem(stack, item, path);

        boolean gemOrCurrency = isGemOrCurrencyOrValuable(stack, item, path);
        boolean oreOrMetal = isOreOrMetal(stack, item, path);

        boolean blockItem = item instanceof BlockItem;
        boolean solidBuildingBlock = isSolidBuildingBlock(stack, item, path);

        boolean recipeIng = idx.recipeIngredients.contains(item);
        boolean smeltableMat = idx.smeltableToMaterial.contains(item);
        boolean furnaceFuel = stack.getBurnTime(RecipeType.SMELTING) > 0;
        boolean profSupply = isProfessionSupply(stack, item, path);

        float composterChance = Math.max(0.0f, ComposterBlock.getValue(stack));

        boolean taggedProtect = stack.is(LogisticsTags.PROTECTED_PRESERVE);
        boolean taggedIgnore = stack.is(LogisticsTags.IGNORED_DROPS);
        boolean taggedWaste = stack.is(LogisticsTags.DISPOSABLE_WASTE);
        boolean taggedCompost = stack.is(LogisticsTags.COMPOSTABLE_PRIORITY);

        ItemCategory explicitTagCat = resolveExplicitTagCategory(stack);

        boolean cfgBlacklist = matchesAnyConfig(stack, ActivitiesConfig.COMMON.collectionBlacklist.get());
        boolean cfgWhitelist = matchesAnyConfig(stack, ActivitiesConfig.COMMON.collectionWhitelist.get());
        boolean cfgProtect = matchesAnyConfig(stack, ActivitiesConfig.COMMON.protectedPreserveItems.get());
        boolean cfgWaste = matchesAnyConfig(stack, ActivitiesConfig.COMMON.explicitWasteItems.get());

        return ItemClassificationSignals.builder(idStr)
                .itemTags(tags)
                .stackCount(stack.getCount())
                .maxStackSize(stack.getMaxStackSize())
                .rarityOrdinal(rarityOrd)
                .enchanted(enchanted)
                .customNamed(customNamed)
                .hasContainerContents(hasContainerContents)
                .hasSpecialCustomData(hasSpecialData)
                .uniqueOrRelic(uniqueOrRelic)
                .edibleSafeReady(edibleSafeReady)
                .edibleHarmful(edibleHarmful)
                .drinkItem(drinkItem)
                .cookableRawFood(cookableRawFood)
                .seedOrSapling(seedOrSapling)
                .agriculturalCropOrSupply(agriCropOrSupply)
                .weapon(weapon)
                .armor(armor)
                .toolOrUtility(tool)
                .oreOrMetalOrFuel(oreOrMetal)
                .gemOrCurrencyOrValuable(gemOrCurrency)
                .blockItem(blockItem)
                .solidBuildingBlock(solidBuildingBlock)
                .recipeIngredient(recipeIng)
                .smeltableMaterial(smeltableMat)
                .furnaceFuel(furnaceFuel)
                .professionCraftSupply(profSupply)
                .composterChance(composterChance)
                .taggedProtectedPreserve(taggedProtect)
                .taggedIgnoredDrop(taggedIgnore)
                .taggedExplicitWaste(taggedWaste)
                .taggedCompostPriority(taggedCompost)
                .explicitTagCategory(explicitTagCat)
                .configBlacklisted(cfgBlacklist)
                .configWhitelisted(cfgWhitelist)
                .configProtectedPreserve(cfgProtect)
                .configExplicitWaste(cfgWaste)
                .build();
    }

    public static Map<ItemCategory, List<String>> parseStorageOverrides() {
        Map<ItemCategory, List<String>> map = new EnumMap<>(ItemCategory.class);
        for (String raw : ActivitiesConfig.COMMON.storagePreferenceOverrides.get()) {
            if (raw == null || !raw.contains("=")) continue;
            int eq = raw.indexOf('=');
            ItemCategory cat = ItemCategory.parseOrNull(raw.substring(0, eq));
            if (cat == null) continue;
            String rhs = raw.substring(eq + 1);
            List<String> list = new ArrayList<>();
            for (String part : rhs.split(",")) {
                String trimmed = part.trim().toLowerCase(Locale.ROOT);
                if (!trimmed.isEmpty()) list.add(trimmed);
            }
            if (!list.isEmpty()) map.put(cat, List.copyOf(list));
        }
        return map;
    }

    public String describeStack(ServerLevel level,
                                ItemStack stack,
                                SettlementSurvivalCoordinator.SettlementCache cache,
                                List<SortingRuleSpec> rules) {
        if (stack == null || stack.isEmpty()) return "Empty hand";
        RecipeIndex idx = ensureRecipeIndex(level.getServer());
        ItemClassificationSignals s = extractSignals(stack, idx);
        ItemClassificationEngine.ClassificationResult res = ItemClassificationEngine.classify(
                s, buildPolicyContext(cache), rules);
        return String.format(
                "%s -> category=%s disposition=%s reason=%s rule=%s [preserved=%s protected=%s compost=%.2f recipeIng=%s]",
                s.itemId(), res.category(), res.disposition(), res.reason(),
                res.matchedRuleId().isEmpty() ? "none" : res.matchedRuleId(),
                res.isPreserved(), s.isHardProtectedFromDestruction(), s.composterChance(), s.recipeIngredient());
    }

    private RecipeIndex ensureRecipeIndex(MinecraftServer server) {
        RecipeIndex existing = recipeIndex;
        if (existing != null) return existing;
        RecipeIndex built = new RecipeIndex();
        if (server != null) {
            try {
                var access = server.registryAccess();
                for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
                    Recipe<?> recipe = holder.value();
                    try {
                        for (Ingredient ing : recipe.getIngredients()) {
                            for (ItemStack st : ing.getItems()) {
                                if (!st.isEmpty()) built.recipeIngredients.add(st.getItem());
                            }
                        }
                        if (recipe instanceof AbstractCookingRecipe cooking) {
                            ItemStack out = cooking.getResultItem(access);
                            if (!out.isEmpty()) {
                                boolean foodOut = VillagerSurvivalController.isSafeReadyFood(out);
                                for (Ingredient ing : cooking.getIngredients()) {
                                    for (ItemStack st : ing.getItems()) {
                                        if (st.isEmpty()) continue;
                                        if (foodOut) built.smeltableToFood.add(st.getItem());
                                        else built.smeltableToMaterial.add(st.getItem());
                                    }
                                }
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        recipeIndex = built;
        return built;
    }

    private Set<String> getTagStrings(ItemStack stack) {
        return itemTagCache.computeIfAbsent(stack.getItem(), it -> {
            Set<String> set = new LinkedHashSet<>();
            stack.getTags().forEach(tk -> set.add(tk.location().toString().toLowerCase(Locale.ROOT)));
            return Set.copyOf(set);
        });
    }

    private static boolean hasStoredContainerOrDocumentData(ItemStack stack, Item item) {
        if (item instanceof WrittenBookItem || item instanceof WritableBookItem || item instanceof MapItem) {
            return true;
        }
        if (item instanceof BlockItem bi && bi.getBlock() instanceof ShulkerBoxBlock) {
            return true;
        }
        if (item instanceof BundleItem) return true;
        ItemContainerContents container = stack.get(DataComponents.CONTAINER);
        if (container != null && container.nonEmptyStream().findAny().isPresent()) {
            return true;
        }
        BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null && !bundle.isEmpty()) {
            return true;
        }
        return stack.has(DataComponents.WRITTEN_BOOK_CONTENT)
                || stack.has(DataComponents.WRITABLE_BOOK_CONTENT)
                || stack.has(DataComponents.MAP_ID);
    }

    private static boolean hasNonTrivialCustomData(ItemStack stack) {
        if (stack.has(DataComponents.UNBREAKABLE) || stack.has(DataComponents.TRIM)) {
            return true;
        }
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore != null && !lore.lines().isEmpty()) {
            return true;
        }
        CustomData beData = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        if (beData != null && !beData.isEmpty()) {
            return true;
        }
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        if (cd != null && !cd.isEmpty()) {
            CompoundTag tag = cd.copyTag();
            for (String key : tag.getAllKeys()) {
                if ("Damage".equals(key) || "RepairCost".equals(key)) continue;
                return true;
            }
        }
        return false;
    }

    private static boolean isUniqueOrRelicItem(ItemStack stack, Item item, String path) {
        if (item == Items.TOTEM_OF_UNDYING || item == Items.NETHER_STAR || item == Items.DRAGON_EGG
                || item == Items.ELYTRA || item == Items.HEART_OF_THE_SEA || item == Items.BEACON
                || item == Items.CONDUIT || item == Items.ENCHANTED_GOLDEN_APPLE
                || item == Items.ECHO_SHARD || item == Items.RECOVERY_COMPASS
                || item == Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE || item == Items.HEAVY_CORE) {
            return true;
        }
        if (stack.has(DataComponents.JUKEBOX_PLAYABLE) || stack.is(LogisticsTags.C_MUSIC_DISCS)) {
            return true;
        }
        if (item instanceof EnchantedBookItem || item instanceof SmithingTemplateItem
                || item instanceof BannerPatternItem || item instanceof SpawnEggItem) {
            return true;
        }
        return path.contains("relic") || path.contains("artifact") || path.contains("trophy")
                || path.contains("key") || path.contains("grimoire") || path.contains("spellbook")
                || path.contains("backpack") || path.contains("pouch") || path.contains("satchel");
    }

    private static boolean hasHarmfulEffect(ItemStack stack) {
        FoodProperties props = stack.get(DataComponents.FOOD);
        if (props == null) return false;
        for (FoodProperties.PossibleEffect eff : props.effects()) {
            if (eff.effect() != null
                    && eff.effect().getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
                return true;
            }
        }
        return false;
    }

    private static boolean isSeedOrSapling(ItemStack stack, Item item, String path) {
        if (stack.is(LogisticsTags.C_SEEDS) || stack.is(ItemTags.SAPLINGS)) {
            return true;
        }
        if (item instanceof ItemNameBlockItem) return true;
        if (item instanceof BlockItem bi) {
            Block b = bi.getBlock();
            if (b instanceof CropBlock || b instanceof SaplingBlock || b instanceof StemBlock) {
                return true;
            }
        }
        return path.endsWith("_seeds") || path.endsWith("_seed") || path.contains("sapling");
    }

    private static boolean isAgriculturalSupply(ItemStack stack, Item item, String path) {
        if (stack.is(LogisticsTags.C_CROPS) || stack.is(LogisticsTags.TOWNSTEAD_FERTILIZERS)) {
            return true;
        }
        return item == Items.WHEAT || item == Items.BONE_MEAL || item == Items.HAY_BLOCK
                || item == Items.SUGAR_CANE || item == Items.COCOA_BEANS || item == Items.NETHER_WART
                || item == Items.BAMBOO || item == Items.EGG || item == Items.HONEYCOMB
                || path.contains("fertilizer") || path.contains("mulch");
    }

    private static boolean isWeaponItem(ItemStack stack, Item item, String path) {
        if (item instanceof SwordItem || item instanceof BowItem || item instanceof CrossbowItem
                || item instanceof TridentItem || item instanceof ShieldItem || item instanceof MaceItem) {
            return true;
        }
        if (stack.is(LogisticsTags.TOWNSTEAD_WEAPONS) || stack.is(LogisticsTags.TOWNSTEAD_RANGED)) {
            return true;
        }
        return path.endsWith("_sword") || path.endsWith("_dagger") || path.endsWith("_spear")
                || path.endsWith("_halberd") || path.endsWith("_greatsword") || path.endsWith("_katana")
                || path.endsWith("_battleaxe") || path.endsWith("_warhammer") || path.endsWith("_mace")
                || path.endsWith("_bow") || path.endsWith("_crossbow") || path.endsWith("_shield");
    }

    private static boolean isArmorItem(ItemStack stack, Item item, String path) {
        if (item instanceof ArmorItem || stack.is(LogisticsTags.C_ARMORS) || stack.is(LogisticsTags.TOWNSTEAD_ARMOR)) {
            return true;
        }
        return path.endsWith("_helmet") || path.endsWith("_chestplate") || path.endsWith("_leggings")
                || path.endsWith("_boots") || path.contains("horse_armor");
    }

    private static boolean isToolOrUtilityItem(ItemStack stack, Item item, String path) {
        if (item instanceof DiggerItem || item instanceof TieredItem || item instanceof HoeItem
                || item instanceof FishingRodItem || item instanceof ShearsItem
                || item instanceof FlintAndSteelItem || item instanceof CompassItem
                || item instanceof SpyglassItem || item instanceof LeadItem
                || item instanceof NameTagItem || item instanceof BucketItem
                || stack.has(DataComponents.TOOL)) {
            return true;
        }
        if (stack.is(LogisticsTags.C_TOOLS) || stack.is(LogisticsTags.TOWNSTEAD_TOOLS)) {
            return true;
        }
        return item == Items.CLOCK || item == Items.SADDLE
                || path.endsWith("_pickaxe") || path.endsWith("_axe") || path.endsWith("_shovel")
                || path.endsWith("_hoe") || path.endsWith("_hammer") || path.endsWith("_wrench");
    }

    private static boolean isGemOrCurrencyOrValuable(ItemStack stack, Item item, String path) {
        if (stack.is(LogisticsTags.C_GEMS) || stack.is(LogisticsTags.VALUABLES)) {
            return true;
        }
        if (item == Items.DIAMOND || item == Items.EMERALD || item == Items.NETHERITE_INGOT
                || item == Items.NETHERITE_SCRAP || item == Items.ANCIENT_DEBRIS
                || item == Items.GOLD_INGOT || item == Items.GOLD_BLOCK || item == Items.DIAMOND_BLOCK
                || item == Items.EMERALD_BLOCK || item == Items.NETHERITE_BLOCK
                || item == Items.AMETHYST_SHARD || item == Items.ENDER_PEARL || item == Items.ENDER_EYE
                || item == Items.GHAST_TEAR || item == Items.BLAZE_ROD || item == Items.SHULKER_SHELL
                || item == Items.EXPERIENCE_BOTTLE || item == Items.GOLDEN_APPLE) {
            return true;
        }
        return path.contains("coin") || path.contains("currency") || path.contains("ruby")
                || path.contains("sapphire") || path.contains("emerald") || path.contains("diamond")
                || path.contains("jewel") || path.contains("amulet") || path.contains("ring");
    }

    private static boolean isOreOrMetal(ItemStack stack, Item item, String path) {
        if (stack.is(LogisticsTags.C_ORES) || stack.is(LogisticsTags.C_RAW_MATERIALS)
                || stack.is(LogisticsTags.C_INGOTS) || stack.is(LogisticsTags.C_NUGGETS)
                || stack.is(LogisticsTags.C_STORAGE_BLOCKS) || stack.is(ItemTags.COALS)) {
            return true;
        }
        return item == Items.REDSTONE || item == Items.LAPIS_LAZULI || item == Items.QUARTZ
                || item == Items.GLOWSTONE_DUST || item == Items.COAL || item == Items.CHARCOAL
                || path.endsWith("_ore") || path.endsWith("_ingot") || path.endsWith("_nugget")
                || path.startsWith("raw_");
    }

    private static boolean isSolidBuildingBlock(ItemStack stack, Item item, String path) {
        if (!(item instanceof BlockItem bi)) return false;
        Block block = bi.getBlock();
        if (stack.is(ItemTags.PLANKS) || stack.is(ItemTags.LOGS) || stack.is(ItemTags.STONE_BRICKS)
                || stack.is(ItemTags.STONE_CRAFTING_MATERIALS) || stack.is(ItemTags.WOOL)
                || stack.is(ItemTags.TERRACOTTA) || stack.is(ItemTags.SLABS) || stack.is(ItemTags.STAIRS)
                || stack.is(ItemTags.FENCES) || stack.is(ItemTags.WALLS) || stack.is(ItemTags.DOORS)
                || stack.is(LogisticsTags.C_STONES) || stack.is(LogisticsTags.C_COBBLESTONES)
                || stack.is(LogisticsTags.C_GLASS_BLOCKS) || stack.is(LogisticsTags.C_SANDS)
                || stack.is(LogisticsTags.C_GRAVELS) || stack.is(LogisticsTags.BUILDING_MATERIALS)) {
            return true;
        }
        if (stack.is(ItemTags.LEAVES) || stack.is(ItemTags.FLOWERS) || stack.is(ItemTags.SAPLINGS)) {
            return false;
        }
        return block.defaultBlockState().blocksMotion()
                && ComposterBlock.getValue(stack) <= 0.0f;
    }

    private static boolean isProfessionSupply(ItemStack stack, Item item, String path) {
        if (stack.is(LogisticsTags.PROFESSION_SUPPLIES)
                || stack.is(LogisticsTags.C_DYES) || stack.is(LogisticsTags.C_LEATHERS)
                || stack.is(LogisticsTags.C_FEATHERS) || stack.is(LogisticsTags.C_STRINGS)
                || stack.is(LogisticsTags.C_BONES) || stack.is(LogisticsTags.C_RODS)
                || stack.is(LogisticsTags.C_GUNPOWDERS) || stack.is(LogisticsTags.C_SLIME_BALLS)
                || stack.is(LogisticsTags.C_DUSTS)
                || stack.is(LogisticsTags.TOWNSTEAD_LIBRARY) || stack.is(LogisticsTags.TOWNSTEAD_CARTOGRAPHY)) {
            return true;
        }
        return item instanceof DyeItem || item instanceof BookItem || item instanceof ArrowItem
                || item instanceof PotionItem || item instanceof BottleItem
                || item == Items.PAPER || item == Items.INK_SAC || item == Items.GLOW_INK_SAC
                || item == Items.FLINT || item == Items.CLAY_BALL || item == Items.BRICK
                || item == Items.NETHER_BRICK || item == Items.STICK || item == Items.BOWL
                || item == Items.LEATHER || item == Items.RABBIT_HIDE || item == Items.STRING
                || item == Items.FEATHER || item == Items.BONE || item == Items.SLIME_BALL
                || item == Items.GUNPOWDER || item == Items.PHANTOM_MEMBRANE || item == Items.PRISMARINE_SHARD
                || item == Items.PRISMARINE_CRYSTALS || item == Items.TURTLE_SCUTE || item == Items.SPIDER_EYE
                || item == Items.FERMENTED_SPIDER_EYE || item == Items.ROTTEN_FLESH;
    }

    private static ItemCategory resolveExplicitTagCategory(ItemStack stack) {
        if (stack.is(LogisticsTags.VALUABLES)) return ItemCategory.VALUABLES_AND_CURRENCY;
        if (stack.is(LogisticsTags.EQUIPMENT)) return ItemCategory.EQUIPMENT_WEAPONS_AND_ARMOR;
        if (stack.is(LogisticsTags.FOOD_AND_AGRICULTURE)) return ItemCategory.AGRICULTURE_SEEDS_AND_CROPS;
        if (stack.is(LogisticsTags.BUILDING_MATERIALS)) return ItemCategory.BUILDING_MATERIALS;
        if (stack.is(LogisticsTags.PROFESSION_SUPPLIES)) return ItemCategory.CRAFTING_AND_PROFESSION_SUPPLIES;
        return null;
    }

    private static boolean matchesAnyConfig(ItemStack stack, List<? extends String> list) {
        if (list == null || list.isEmpty()) return false;
        for (String entry : list) {
            if (LogisticsTags.matchesConfigEntry(stack, entry)) return true;
        }
        return false;
    }
}
