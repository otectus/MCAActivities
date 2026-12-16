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

public record C2SActivityControlPacket(
        Action action,
        UUID targetUuid
) implements CustomPacketPayload {
    public static final Type<C2SActivityControlPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaActivitiesMod.MOD_ID, "activity_control"));
    public static final StreamCodec<RegistryFriendlyByteBuf, C2SActivityControlPacket> STREAM_CODEC =
            StreamCodec.ofMember(C2SActivityControlPacket::encode, C2SActivityControlPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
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

    public static void handle(C2SActivityControlPacket pkt, IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer sender) {
            ctx.enqueueWork(() -> {
                ServerPacketRouter.Handler h = ServerPacketRouter.getHandler();
                if (h != null) h.handleActivityControl(sender, pkt);
            });
        }
    }
}
