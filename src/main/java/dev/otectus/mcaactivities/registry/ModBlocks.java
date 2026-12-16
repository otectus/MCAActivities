package dev.otectus.mcaactivities.registry;

import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.block.ActivityMarkerBlock;
import dev.otectus.mcaactivities.block.ChessboardBlock;
import dev.otectus.mcaactivities.block.GameTableBlock;
import dev.otectus.mcaactivities.block.PicnicBlanketBlock;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(Registries.BLOCK, McaActivitiesMod.MOD_ID);

    public static final DeferredHolder<Block, Block> CHESSBOARD = BLOCKS.register("chessboard",
            () -> new ChessboardBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .strength(1.5f)
                    .sound(SoundType.WOOD)
                    .noOcclusion()));

    public static final DeferredHolder<Block, Block> GAME_TABLE = BLOCKS.register("game_table",
            () -> new GameTableBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .strength(2.0f)
                    .sound(SoundType.WOOD)
                    .noOcclusion()));

    public static final DeferredHolder<Block, Block> PICNIC_BLANKET = BLOCKS.register("picnic_blanket",
            () -> new PicnicBlanketBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_RED)
                    .strength(0.5f)
                    .sound(SoundType.WOOL)
                    .noOcclusion()));

    public static final DeferredHolder<Block, Block> ACTIVITY_MARKER = BLOCKS.register("activity_marker",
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
