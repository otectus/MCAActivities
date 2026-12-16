package dev.otectus.mcaactivities.network.packets;

import dev.otectus.mcaactivities.network.ServerPacketRouter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

public record C2SActivityControlPacket(
        Action action,
        UUID targetUuid
) {
    public enum Action {
        LEAVE_CURRENT,
        STOP_CURRENT,
        REQUEST_JOURNAL,
        OPEN_SELECTION_FOR_NPC,
        SHARE_MEAL_OFFER,
        JOIN_NEAREST
    }

    public static void encode(C2SActivityControlPacket p, FriendlyByteBuf buf) {
        buf.writeEnum(p.action);
        buf.writeUUID(p.targetUuid);
    }

    public static C2SActivityControlPacket decode(FriendlyByteBuf buf) {
        return new C2SActivityControlPacket(buf.readEnum(Action.class), buf.readUUID());
    }

    public static void handle(C2SActivityControlPacket pkt, Supplier<NetworkEvent.Context> ctxSup) {
        NetworkEvent.Context ctx = ctxSup.get();
        ServerPlayer sender = ctx.getSender();
        if (sender != null) {
            ctx.enqueueWork(() -> {
                ServerPacketRouter.Handler h = ServerPacketRouter.getHandler();
                if (h != null) h.handleActivityControl(sender, pkt);
            });
        }
        ctx.setPacketHandled(true);
    }
}
