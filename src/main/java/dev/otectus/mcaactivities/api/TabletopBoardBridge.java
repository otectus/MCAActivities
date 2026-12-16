package dev.otectus.mcaactivities.api;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.Optional;
import java.util.UUID;

/**
 * Bridge contract connecting server-authoritative tabletop matches to physical in-world board blocks
 * (such as Table Top Craft boards or native MCA: Activities boards).
 */
public interface TabletopBoardBridge {
    String bridgeId();

    int priority();

    /** Returns the game ID supported by the block at pos (e.g. mcaactivities:chess), or empty. */
    Optional<ResourceLocation> detectBoardGame(ServerLevel level, BlockPos pos);

    /** Reads the current serialized board state string (e.g. FEN for chess, columns for connect four). */
    Optional<String> readBoardState(ServerLevel level, BlockPos pos, ResourceLocation gameId);

    /** Applies the authoritative state string onto the physical board block and syncs tracking clients. */
    boolean writeBoardState(ServerLevel level, BlockPos pos, ResourceLocation gameId,
                            String stateString, int fromIdx, int toIdx, boolean capture);

    /** Notifies physical board of an animated match reset. */
    void resetBoard(ServerLevel level, BlockPos pos, ResourceLocation gameId);

    /** Optional physical turn timer sync (e.g. adjacent TTC ChessTimerBlock). */
    default void syncTurnTimer(ServerLevel level, BlockPos pos, UUID activeMatchId, boolean whiteTurn) {}
}
