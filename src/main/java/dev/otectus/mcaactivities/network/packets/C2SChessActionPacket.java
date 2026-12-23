package dev.otectus.mcaactivities.network.packets;

import dev.otectus.mcaactivities.network.ServerPacketRouter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

public record C2SChessActionPacket(
        UUID matchId,
        Action action,
        int fromSquare,
        int toSquare,
        char promotionChar,
        long expectedRevision
) {
    public enum Action {
        MOVE,
        SELECT_SQUARE,
        OFFER_OR_ACCEPT_DRAW,
        CLAIM_DRAW,
        RESIGN,
        REMATCH,
        CONTINUE_UNTIMED
    }

    public static void encode(C2SChessActionPacket p, FriendlyByteBuf buf) {
        buf.writeUUID(p.matchId);
        buf.writeEnum(p.action);
        buf.writeInt(p.fromSquare);
        buf.writeInt(p.toSquare);
        buf.writeChar(p.promotionChar);
        buf.writeLong(p.expectedRevision);
    }

    public static C2SChessActionPacket decode(FriendlyByteBuf buf) {
        return new C2SChessActionPacket(
                buf.readUUID(), buf.readEnum(Action.class),
                buf.readInt(), buf.readInt(), buf.readChar(), buf.readLong());
    }

    public static void handle(C2SChessActionPacket pkt, Supplier<NetworkEvent.Context> ctxSup) {
        NetworkEvent.Context ctx = ctxSup.get();
        ServerPlayer sender = ctx.getSender();
        if (sender != null) {
            ctx.enqueueWork(() -> {
                ServerPacketRouter.Handler h = ServerPacketRouter.getHandler();
                if (h != null) h.handleChessAction(sender, pkt);
            });
        }
        ctx.setPacketHandled(true);
    }
}
