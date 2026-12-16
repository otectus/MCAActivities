package dev.otectus.mcaactivities.registry;

import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.block.entity.ActivityMarkerBlockEntity;
import dev.otectus.mcaactivities.block.entity.ChessboardBlockEntity;
import dev.otectus.mcaactivities.block.entity.GameTableBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, McaActivitiesMod.MOD_ID);

    @SuppressWarnings("ConstantConditions")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ChessboardBlockEntity>> CHESSBOARD =
            BLOCK_ENTITIES.register("chessboard",
                    () -> BlockEntityType.Builder.of(ChessboardBlockEntity::new, ModBlocks.CHESSBOARD.get()).build(null));

    @SuppressWarnings("ConstantConditions")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<GameTableBlockEntity>> GAME_TABLE =
            BLOCK_ENTITIES.register("game_table",
                    () -> BlockEntityType.Builder.of(GameTableBlockEntity::new, ModBlocks.GAME_TABLE.get()).build(null));

    @SuppressWarnings("ConstantConditions")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ActivityMarkerBlockEntity>> ACTIVITY_MARKER =
            BLOCK_ENTITIES.register("activity_marker",
                    () -> BlockEntityType.Builder.of(ActivityMarkerBlockEntity::new, ModBlocks.ACTIVITY_MARKER.get()).build(null));

    private ModBlockEntities() {}

    public static void register(IEventBus modBus) {
        BLOCK_ENTITIES.register(modBus);
    }
}
