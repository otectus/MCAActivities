package dev.otectus.mcaactivities.registry;

import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.block.entity.ActivityMarkerBlockEntity;
import dev.otectus.mcaactivities.block.entity.ChessboardBlockEntity;
import dev.otectus.mcaactivities.block.entity.GameTableBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, McaActivitiesMod.MOD_ID);

    @SuppressWarnings("ConstantConditions")
    public static final RegistryObject<BlockEntityType<ChessboardBlockEntity>> CHESSBOARD =
            BLOCK_ENTITIES.register("chessboard",
                    () -> BlockEntityType.Builder.of(ChessboardBlockEntity::new, ModBlocks.CHESSBOARD.get()).build(null));

    @SuppressWarnings("ConstantConditions")
    public static final RegistryObject<BlockEntityType<GameTableBlockEntity>> GAME_TABLE =
            BLOCK_ENTITIES.register("game_table",
                    () -> BlockEntityType.Builder.of(GameTableBlockEntity::new, ModBlocks.GAME_TABLE.get()).build(null));

    @SuppressWarnings("ConstantConditions")
    public static final RegistryObject<BlockEntityType<ActivityMarkerBlockEntity>> ACTIVITY_MARKER =
            BLOCK_ENTITIES.register("activity_marker",
                    () -> BlockEntityType.Builder.of(ActivityMarkerBlockEntity::new, ModBlocks.ACTIVITY_MARKER.get()).build(null));

    private ModBlockEntities() {}

    public static void register(IEventBus modBus) {
        BLOCK_ENTITIES.register(modBus);
    }
}
