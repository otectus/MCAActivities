package dev.otectus.mcaactivities.network.packets;

import dev.otectus.mcaactivities.network.ServerPacketRouter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

public record C2SDiceActionPacket(
        UUID matchId,
        Action action,
        long expectedRevision
) {
    public enum Action { ROLL, KEEP, REROLL_A, REROLL_B, RESIGN, REMATCH }

    public static void encode(C2SDiceActionPacket p, FriendlyByteBuf buf) {
        buf.writeUUID(p.matchId);
        buf.writeEnum(p.action);
        buf.writeLong(p.expectedRevision);
    }

    public static C2SDiceActionPacket decode(FriendlyByteBuf buf) {
        return new C2SDiceActionPacket(buf.readUUID(), buf.readEnum(Action.class), buf.readLong());
    }

    public static void handle(C2SDiceActionPacket pkt, Supplier<NetworkEvent.Context> ctxSup) {
        NetworkEvent.Context ctx = ctxSup.get();
        ServerPlayer sender = ctx.getSender();
        if (sender != null) {
            ctx.enqueueWork(() -> {
                ServerPacketRouter.Handler h = ServerPacketRouter.getHandler();
                if (h != null) h.handleDiceAction(sender, pkt);
            });
        }
        ctx.setPacketHandled(true);
    }
}
