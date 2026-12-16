package dev.otectus.mcaactivities.registry;

import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.block.ActivityMarkerBlock;
import dev.otectus.mcaactivities.block.ChessboardBlock;
import dev.otectus.mcaactivities.block.GameTableBlock;
import dev.otectus.mcaactivities.block.PicnicBlanketBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModBlocks {
    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, McaActivitiesMod.MOD_ID);

    public static final RegistryObject<Block> CHESSBOARD = BLOCKS.register("chessboard",
            () -> new ChessboardBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .strength(1.5f)
                    .sound(SoundType.WOOD)
                    .noOcclusion()));

    public static final RegistryObject<Block> GAME_TABLE = BLOCKS.register("game_table",
            () -> new GameTableBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .strength(2.0f)
                    .sound(SoundType.WOOD)
                    .noOcclusion()));

    public static final RegistryObject<Block> PICNIC_BLANKET = BLOCKS.register("picnic_blanket",
            () -> new PicnicBlanketBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_RED)
                    .strength(0.5f)
                    .sound(SoundType.WOOL)
                    .noOcclusion()));

    public static final RegistryObject<Block> ACTIVITY_MARKER = BLOCKS.register("activity_marker",
            () -> new ActivityMarkerBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE)
                    .strength(1.5f)
                    .sound(SoundType.STONE)
                    .noOcclusion()));

    private ModBlocks() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
    }
}
