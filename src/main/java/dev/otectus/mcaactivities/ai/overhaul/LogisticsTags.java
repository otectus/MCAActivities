package dev.otectus.mcaactivities.ai.overhaul;

import dev.otectus.mcaactivities.McaActivitiesMod;
import net.minecraft.core.registries.BuiltInRegistries;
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
 * composting, and safe waste disposal (NeoForge 1.21.1).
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

    // --- NeoForge 1.21.1 c:* and legacy forge:* convention tags ---
    public static final TagKey<Item> C_ORES = itemTag("c", "ores");
    public static final TagKey<Item> C_RAW_MATERIALS = itemTag("c", "raw_materials");
    public static final TagKey<Item> C_INGOTS = itemTag("c", "ingots");
    public static final TagKey<Item> C_NUGGETS = itemTag("c", "nuggets");
    public static final TagKey<Item> C_GEMS = itemTag("c", "gems");
    public static final TagKey<Item> C_STORAGE_BLOCKS = itemTag("c", "storage_blocks");
    public static final TagKey<Item> C_DUSTS = itemTag("c", "dusts");
    public static final TagKey<Item> C_SEEDS = itemTag("c", "seeds");
    public static final TagKey<Item> C_CROPS = itemTag("c", "crops");
    public static final TagKey<Item> C_FOODS = itemTag("c", "foods");
    public static final TagKey<Item> C_DRINKS = itemTag("c", "drinks");
    public static final TagKey<Item> C_TOOLS = itemTag("c", "tools");
    public static final TagKey<Item> C_ARMORS = itemTag("c", "armors");
    public static final TagKey<Item> C_DYES = itemTag("c", "dyes");
    public static final TagKey<Item> C_LEATHERS = itemTag("c", "leathers");
    public static final TagKey<Item> C_FEATHERS = itemTag("c", "feathers");
    public static final TagKey<Item> C_STRINGS = itemTag("c", "strings");
    public static final TagKey<Item> C_STONES = itemTag("c", "stones");
    public static final TagKey<Item> C_COBBLESTONES = itemTag("c", "cobblestones");
    public static final TagKey<Item> C_GLASS_BLOCKS = itemTag("c", "glass_blocks");
    public static final TagKey<Item> C_SANDS = itemTag("c", "sands");
    public static final TagKey<Item> C_GRAVELS = itemTag("c", "gravels");
    public static final TagKey<Item> C_BONES = itemTag("c", "bones");
    public static final TagKey<Item> C_RODS = itemTag("c", "rods");
    public static final TagKey<Item> C_GUNPOWDERS = itemTag("c", "gunpowders");
    public static final TagKey<Item> C_SLIME_BALLS = itemTag("c", "slime_balls");
    public static final TagKey<Item> C_MUSIC_DISCS = itemTag("c", "music_discs");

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
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(ns, path));
    }

    private static TagKey<Item> itemTag(String ns, String path) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(ns, path));
    }

    public static boolean isDesignatedDisposalBlock(BlockState state) {
        if (state == null || state.isAir()) return false;
        if (state.is(WASTE_DISPOSAL_BLOCKS)) return true;
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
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
        ResourceLocation itemRl = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (itemRl == null) return false;
        if (entry.endsWith(":*")) {
            String ns = entry.substring(0, entry.length() - 2);
            return itemRl.getNamespace().equalsIgnoreCase(ns);
        }
        return itemRl.toString().equalsIgnoreCase(entry);
    }
}
