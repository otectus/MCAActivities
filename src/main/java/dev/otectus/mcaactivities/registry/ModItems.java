package dev.otectus.mcaactivities.registry;

import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.item.ActivityJournalItem;
import dev.otectus.mcaactivities.item.DiceCupItem;
import dev.otectus.mcaactivities.item.DiceSetItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(Registries.ITEM, McaActivitiesMod.MOD_ID);

    public static final DeferredHolder<Item, Item> CHESSBOARD = ITEMS.register("chessboard",
            () -> new BlockItem(ModBlocks.CHESSBOARD.get(), new Item.Properties()));

    public static final DeferredHolder<Item, Item> GAME_TABLE = ITEMS.register("game_table",
            () -> new BlockItem(ModBlocks.GAME_TABLE.get(), new Item.Properties()));

    public static final DeferredHolder<Item, Item> PICNIC_BLANKET = ITEMS.register("picnic_blanket",
            () -> new BlockItem(ModBlocks.PICNIC_BLANKET.get(), new Item.Properties()));

    public static final DeferredHolder<Item, Item> ACTIVITY_MARKER = ITEMS.register("activity_marker",
            () -> new BlockItem(ModBlocks.ACTIVITY_MARKER.get(), new Item.Properties()));

    public static final DeferredHolder<Item, Item> DICE_SET = ITEMS.register("dice_set",
            () -> new DiceSetItem(new Item.Properties().stacksTo(1)));

    public static final DeferredHolder<Item, Item> DICE_CUP = ITEMS.register("dice_cup",
            () -> new DiceCupItem(new Item.Properties().stacksTo(1)));

    public static final DeferredHolder<Item, Item> ACTIVITY_JOURNAL = ITEMS.register("activity_journal",
            () -> new ActivityJournalItem(new Item.Properties().stacksTo(1)));

    private ModItems() {}

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }
}
