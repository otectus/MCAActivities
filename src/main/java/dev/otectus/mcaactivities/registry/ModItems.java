package dev.otectus.mcaactivities.registry;

import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.item.ActivityJournalItem;
import dev.otectus.mcaactivities.item.DiceCupItem;
import dev.otectus.mcaactivities.item.DiceSetItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModItems {
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, McaActivitiesMod.MOD_ID);

    public static final RegistryObject<Item> CHESSBOARD = ITEMS.register("chessboard",
            () -> new BlockItem(ModBlocks.CHESSBOARD.get(), new Item.Properties()));

    public static final RegistryObject<Item> GAME_TABLE = ITEMS.register("game_table",
            () -> new BlockItem(ModBlocks.GAME_TABLE.get(), new Item.Properties()));

    public static final RegistryObject<Item> PICNIC_BLANKET = ITEMS.register("picnic_blanket",
            () -> new BlockItem(ModBlocks.PICNIC_BLANKET.get(), new Item.Properties()));

    public static final RegistryObject<Item> ACTIVITY_MARKER = ITEMS.register("activity_marker",
            () -> new BlockItem(ModBlocks.ACTIVITY_MARKER.get(), new Item.Properties()));

    public static final RegistryObject<Item> DICE_SET = ITEMS.register("dice_set",
            () -> new DiceSetItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> DICE_CUP = ITEMS.register("dice_cup",
            () -> new DiceCupItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> ACTIVITY_JOURNAL = ITEMS.register("activity_journal",
            () -> new ActivityJournalItem(new Item.Properties().stacksTo(1)));

    private ModItems() {}

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }
}
