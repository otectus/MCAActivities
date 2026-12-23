package dev.otectus.mcaactivities.network;

import dev.otectus.mcaactivities.network.packets.*;
import net.minecraft.server.level.ServerPlayer;

/**
 * Server-thread packet handler contract wired during server lifecycle startup.
 */
public final class ServerPacketRouter {
    public interface Handler {
        void handleChessAction(ServerPlayer player, C2SChessActionPacket pkt);
        void handleDiceAction(ServerPlayer player, C2SDiceActionPacket pkt);
        void handleTtcGameAction(ServerPlayer player, C2STtcGameActionPacket pkt);
        void handleInvitationAction(ServerPlayer player, C2SInvitationActionPacket pkt);
        void handleActivityControl(ServerPlayer player, C2SActivityControlPacket pkt);
        void handleBoardChallenge(ServerPlayer player, C2SBoardChallengePacket pkt);
    }

    private static volatile Handler handler;

    private ServerPacketRouter() {}

    public static void setHandler(Handler h) {
        handler = h;
    }

    public static Handler getHandler() {
        return handler;
    }
}
