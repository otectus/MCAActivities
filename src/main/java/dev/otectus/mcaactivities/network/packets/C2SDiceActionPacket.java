package dev.otectus.mcaactivities.network.packets;

import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.network.ServerPacketRouter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

public record C2SDiceActionPacket(
        UUID matchId,
        Action action,
        long expectedRevision
) implements CustomPacketPayload {
    public static final Type<C2SDiceActionPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaActivitiesMod.MOD_ID, "dice_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, C2SDiceActionPacket> STREAM_CODEC =
            StreamCodec.ofMember(C2SDiceActionPacket::encode, C2SDiceActionPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
    public enum Action { ROLL, KEEP, REROLL_A, REROLL_B, RESIGN, REMATCH }

    public static void encode(C2SDiceActionPacket p, FriendlyByteBuf buf) {
        buf.writeUUID(p.matchId);
        buf.writeEnum(p.action);
        buf.writeLong(p.expectedRevision);
    }

    public static C2SDiceActionPacket decode(FriendlyByteBuf buf) {
        return new C2SDiceActionPacket(buf.readUUID(), buf.readEnum(Action.class), buf.readLong());
    }

    public static void handle(C2SDiceActionPacket pkt, IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer sender) {
            ctx.enqueueWork(() -> {
                ServerPacketRouter.Handler h = ServerPacketRouter.getHandler();
                if (h != null) h.handleDiceAction(sender, pkt);
            });
        }
    }
}
