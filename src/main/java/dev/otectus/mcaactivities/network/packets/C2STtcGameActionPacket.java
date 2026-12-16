package dev.otectus.mcaactivities.network.packets;

import dev.otectus.mcaactivities.network.ServerPacketRouter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

public record C2STtcGameActionPacket(
        UUID matchId,
        String gameType,
        Action action,
        int cellOrColumn,
        long expectedRevision
) {
    public enum Action { PLAY, RESIGN, REMATCH }

    public static void encode(C2STtcGameActionPacket p, FriendlyByteBuf buf) {
        buf.writeUUID(p.matchId);
        buf.writeUtf(p.gameType, 24);
        buf.writeEnum(p.action);
        buf.writeVarInt(p.cellOrColumn);
        buf.writeLong(p.expectedRevision);
    }

    public static C2STtcGameActionPacket decode(FriendlyByteBuf buf) {
        return new C2STtcGameActionPacket(
                buf.readUUID(), buf.readUtf(24), buf.readEnum(Action.class), buf.readVarInt(), buf.readLong());
    }

    public static void handle(C2STtcGameActionPacket pkt, Supplier<NetworkEvent.Context> ctxSup) {
        NetworkEvent.Context ctx = ctxSup.get();
        ServerPlayer sender = ctx.getSender();
        if (sender != null) {
            ctx.enqueueWork(() -> {
                ServerPacketRouter.Handler h = ServerPacketRouter.getHandler();
                if (h != null) h.handleTtcGameAction(sender, pkt);
            });
        }
        ctx.setPacketHandled(true);
    }
}
