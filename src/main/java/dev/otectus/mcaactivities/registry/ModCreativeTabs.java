package dev.otectus.mcaactivities.registry;

import dev.otectus.mcaactivities.McaActivitiesMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, McaActivitiesMod.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> ACTIVITIES_TAB = TABS.register("activities",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.mcaactivities.tab"))
                    .icon(() -> new ItemStack(ModItems.CHESSBOARD.get()))
                    .displayItems((params, output) -> {
                        output.accept(ModItems.CHESSBOARD.get());
                        output.accept(ModItems.GAME_TABLE.get());
                        output.accept(ModItems.PICNIC_BLANKET.get());
                        output.accept(ModItems.DICE_SET.get());
                        output.accept(ModItems.DICE_CUP.get());
                        output.accept(ModItems.ACTIVITY_JOURNAL.get());
                        output.accept(ModItems.ACTIVITY_MARKER.get());
                    })
                    .build());

    private ModCreativeTabs() {}

    public static void register(IEventBus modBus) {
        TABS.register(modBus);
    }
}
