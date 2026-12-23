package dev.otectus.mcaactivities.block;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;

import java.util.UUID;

/**
 * Clean server-side interaction dispatch decoupler for blocks and items.
 */
public final class ServerInteractionRouter {
    public interface Handler {
        void onChessboardUse(ServerPlayer player, BlockPos pos);
        void onGameTableUse(ServerPlayer player, BlockPos pos, boolean sneaking);
        void onPicnicBlanketUse(ServerPlayer player, BlockPos pos);
        void onActivityMarkerUse(ServerPlayer player, BlockPos pos, boolean sneaking);
        void onBoardRemoved(ServerLevel level, BlockPos pos, UUID matchId);
        default void onMarkerRemoved(ServerLevel level, BlockPos pos) {}
        default void onPicnicBlanketRemoved(ServerLevel level, BlockPos pos) {}
        void onDiceItemUse(ServerPlayer player, InteractionHand hand, boolean cupVariant);
        void onJournalUse(ServerPlayer player);
    }

    private static volatile Handler handler;

    private ServerInteractionRouter() {}

    public static void setHandler(Handler h) {
        handler = h;
    }

    public static Handler getHandler() {
        return handler;
    }
}
