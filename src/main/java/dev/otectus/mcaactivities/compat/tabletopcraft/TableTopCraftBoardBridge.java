package dev.otectus.mcaactivities.compat.tabletopcraft;

import dev.otectus.mcaactivities.api.TabletopBoardBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.List;
import java.util.Optional;

/**
 * Table Top Craft has no NeoForge 1.21.1 release; preserves the public {@link TabletopBoardBridge}
 * SPI and cleanly reports unavailable on 1.21.1 so native Chessboard & Game Table play seamlessly.
 */
public final class TableTopCraftBoardBridge implements TabletopBoardBridge {
    @Override
    public String bridgeId() {
        return "table_top_craft";
    }

    @Override
    public int priority() {
        return 100;
    }

    public boolean isModInstalled() {
        return false;
    }

    public boolean isConfigEnabled() {
        return false;
    }

    public boolean isAvailable() {
        return false;
    }

    public String diagnosticSummary() {
        return "No NeoForge 1.21.1 upstream release; using native boards and UI";
    }

    public boolean isBoardAnimationOrPromoBusy(ServerLevel level, BlockPos pos) {
        return false;
    }

    public boolean replayConnectFourDrops(ServerLevel level, BlockPos pos, List<Integer> drops, String expectedBoard) {
        return false;
    }

    public static Direction extractHorizontalFacing(BlockState state) {
        if (state != null && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        }
        return Direction.NORTH;
    }

    @Override
    public CapabilityState capabilityFor(ResourceLocation gameId) {
        return CapabilityState.ABSENT;
    }

    @Override
    public boolean isBoardAnimationTimerActive(ServerLevel level, BlockPos pos, ResourceLocation gameId) {
        return false;
    }

    @Override
    public Optional<ResourceLocation> detectBoardGame(ServerLevel level, BlockPos pos) {
        return Optional.empty();
    }

    @Override
    public Optional<String> readBoardState(ServerLevel level, BlockPos pos, ResourceLocation gameId) {
        return Optional.empty();
    }

    @Override
    public boolean writeBoardState(ServerLevel level, BlockPos pos, ResourceLocation gameId,
                                   String stateString, int fromIdx, int toIdx, boolean capture) {
        return false;
    }

    @Override
    public void resetBoard(ServerLevel level, BlockPos pos, ResourceLocation gameId) {
        // No-op when Table Top Craft is unavailable on NeoForge 1.21.1
    }
}
