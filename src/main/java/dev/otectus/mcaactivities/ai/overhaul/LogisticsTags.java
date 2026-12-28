package dev.otectus.mcaactivities.ai.overhaul;

import dev.otectus.mcaactivities.McaActivitiesMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Locale;

/**
 * Extensible block and item tags for autonomous item collection, sorting, storage routing,
 * composting, and safe waste disposal (Forge 1.20.1).
 */
public final class LogisticsTags {

    // --- Block tags (storage roles & designated disposal receptacles) ---
    public static final TagKey<Block> WASTE_DISPOSAL_BLOCKS = blockTag(McaActivitiesMod.MOD_ID, "waste_disposal_blocks");
    public static final TagKey<Block> FOOD_STORAGE_BLOCKS = blockTag(McaActivitiesMod.MOD_ID, "food_storage_blocks");
    public static final TagKey<Block> VALUABLE_STORAGE_BLOCKS = blockTag(McaActivitiesMod.MOD_ID, "valuable_storage_blocks");
    public static final TagKey<Block> WORKSHOP_STORAGE_BLOCKS = blockTag(McaActivitiesMod.MOD_ID, "workshop_storage_blocks");

    // --- Item tags (data-driven collection, preservation, composting, disposal & overrides) ---
    public static final TagKey<Item> IGNORED_DROPS = itemTag(McaActivitiesMod.MOD_ID, "ignored_drops");
    public static final TagKey<Item> PROTECTED_PRESERVE = itemTag(McaActivitiesMod.MOD_ID, "protected_preserve");
    public static final TagKey<Item> DISPOSABLE_WASTE = itemTag(McaActivitiesMod.MOD_ID, "disposable_waste");
    public static final TagKey<Item> COMPOSTABLE_PRIORITY = itemTag(McaActivitiesMod.MOD_ID, "compostable_priority");
    public static final TagKey<Item> VALUABLES = itemTag(McaActivitiesMod.MOD_ID, "valuables");
    public static final TagKey<Item> FOOD_AND_AGRICULTURE = itemTag(McaActivitiesMod.MOD_ID, "food_and_agriculture");
    public static final TagKey<Item> EQUIPMENT = itemTag(McaActivitiesMod.MOD_ID, "equipment");
    public static final TagKey<Item> BUILDING_MATERIALS = itemTag(McaActivitiesMod.MOD_ID, "building_materials");
    public static final TagKey<Item> PROFESSION_SUPPLIES = itemTag(McaActivitiesMod.MOD_ID, "profession_supplies");

    // --- Convention & mod ecosystem item tags (soft lookups; empty if mod not present) ---
    public static final TagKey<Item> FORGE_ORES = itemTag("forge", "ores");
    public static final TagKey<Item> FORGE_RAW_MATERIALS = itemTag("forge", "raw_materials");
    public static final TagKey<Item> FORGE_INGOTS = itemTag("forge", "ingots");
    public static final TagKey<Item> FORGE_NUGGETS = itemTag("forge", "nuggets");
    public static final TagKey<Item> FORGE_GEMS = itemTag("forge", "gems");
    public static final TagKey<Item> FORGE_STORAGE_BLOCKS = itemTag("forge", "storage_blocks");
    public static final TagKey<Item> FORGE_DUSTS = itemTag("forge", "dusts");
    public static final TagKey<Item> FORGE_SEEDS = itemTag("forge", "seeds");
    public static final TagKey<Item> FORGE_CROPS = itemTag("forge", "crops");
    public static final TagKey<Item> FORGE_TOOLS = itemTag("forge", "tools");
    public static final TagKey<Item> FORGE_ARMORS = itemTag("forge", "armors");
    public static final TagKey<Item> FORGE_DYES = itemTag("forge", "dyes");
    public static final TagKey<Item> FORGE_LEATHER = itemTag("forge", "leather");
    public static final TagKey<Item> FORGE_FEATHERS = itemTag("forge", "feathers");
    public static final TagKey<Item> FORGE_STRING = itemTag("forge", "string");
    public static final TagKey<Item> FORGE_STONE = itemTag("forge", "stone");
    public static final TagKey<Item> FORGE_COBBLESTONE = itemTag("forge", "cobblestone");
    public static final TagKey<Item> FORGE_GLASS = itemTag("forge", "glass");
    public static final TagKey<Item> FORGE_SAND = itemTag("forge", "sand");
    public static final TagKey<Item> FORGE_GRAVEL = itemTag("forge", "gravel");
    public static final TagKey<Item> FORGE_BONES = itemTag("forge", "bones");
    public static final TagKey<Item> FORGE_RODS = itemTag("forge", "rods");
    public static final TagKey<Item> FORGE_GUNPOWDER = itemTag("forge", "gunpowder");
    public static final TagKey<Item> FORGE_SLIMEBALLS = itemTag("forge", "slimeballs");

    public static final TagKey<Item> C_ORES = itemTag("c", "ores");
    public static final TagKey<Item> C_INGOTS = itemTag("c", "ingots");
    public static final TagKey<Item> C_GEMS = itemTag("c", "gems");
    public static final TagKey<Item> C_SEEDS = itemTag("c", "seeds");
    public static final TagKey<Item> C_CROPS = itemTag("c", "crops");
    public static final TagKey<Item> C_FOODS = itemTag("c", "foods");
    public static final TagKey<Item> C_DRINKS = itemTag("c", "drinks");
    public static final TagKey<Item> C_TOOLS = itemTag("c", "tools");
    public static final TagKey<Item> C_ARMORS = itemTag("c", "armors");

    public static final TagKey<Item> TOWNSTEAD_DRINKS = itemTag("townstead", "drinks");
    public static final TagKey<Item> TOWNSTEAD_COOK_OUTPUT = itemTag("townstead", "cook_output");
    public static final TagKey<Item> TOWNSTEAD_COOK_SMELTABLE = itemTag("townstead", "cook_smeltable");
    public static final TagKey<Item> TOWNSTEAD_FERTILIZERS = itemTag("townstead", "crop_fertilizers");
    public static final TagKey<Item> TOWNSTEAD_WEAPONS = itemTag("townstead", "crafts/weapons");
    public static final TagKey<Item> TOWNSTEAD_ARMOR = itemTag("townstead", "crafts/armor");
    public static final TagKey<Item> TOWNSTEAD_TOOLS = itemTag("townstead", "crafts/tools");
    public static final TagKey<Item> TOWNSTEAD_RANGED = itemTag("townstead", "crafts/ranged");
    public static final TagKey<Item> TOWNSTEAD_LIBRARY = itemTag("townstead", "crafts/library");
    public static final TagKey<Item> TOWNSTEAD_CARTOGRAPHY = itemTag("townstead", "crafts/cartography");

    private LogisticsTags() {}

    private static TagKey<Block> blockTag(String ns, String path) {
        return TagKey.create(Registries.BLOCK, new ResourceLocation(ns, path));
    }

    private static TagKey<Item> itemTag(String ns, String path) {
        return TagKey.create(Registries.ITEM, new ResourceLocation(ns, path));
    }

    public static boolean isDesignatedDisposalBlock(BlockState state) {
        if (state == null || state.isAir()) return false;
        if (state.is(WASTE_DISPOSAL_BLOCKS)) return true;
        ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (id == null) return false;
        String path = id.getPath().toLowerCase(Locale.ROOT);
        return path.contains("trash_can") || path.equals("trashcan") || path.contains("waste_bin")
                || path.contains("disposal_bin") || path.contains("incinerator_bin");
    }

    public static boolean isNamedDisposalContainer(String customName) {
        if (customName == null || customName.isBlank()) return false;
        String low = customName.trim().toLowerCase(Locale.ROOT);
        return low.contains("trash") || low.contains("waste") || low.contains("disposal")
                || low.contains("garbage") || low.contains("rubbish") || low.equals("junk")
                || low.contains("junk bin") || low.contains("trash bin");
    }

    public static boolean matchesConfigEntry(ItemStack stack, String rawEntry) {
        if (stack == null || stack.isEmpty() || rawEntry == null || rawEntry.isBlank()) return false;
        String entry = rawEntry.trim().toLowerCase(Locale.ROOT);
        if (entry.startsWith("#")) {
            ResourceLocation tagRl = ResourceLocation.tryParse(entry.substring(1));
            if (tagRl == null) return false;
            return stack.is(TagKey.create(Registries.ITEM, tagRl));
        }
        ResourceLocation itemRl = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (itemRl == null) return false;
        if (entry.endsWith(":*")) {
            String ns = entry.substring(0, entry.length() - 2);
            return itemRl.getNamespace().equalsIgnoreCase(ns);
        }
        return itemRl.toString().equalsIgnoreCase(entry);
    }
}
