package dev.otectus.mcaactivities.compat.tabletopcraft;

import dev.otectus.mcaactivities.api.TabletopBoardBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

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

    public boolean isAvailable() {
        return false;
    }

    public boolean isBoardAnimationOrPromoBusy(ServerLevel level, BlockPos pos) {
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
