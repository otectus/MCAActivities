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

public record C2STtcGameActionPacket(
        UUID matchId,
        String gameType,
        Action action,
        int cellOrColumn,
        long expectedRevision
) implements CustomPacketPayload {
    public static final Type<C2STtcGameActionPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaActivitiesMod.MOD_ID, "ttc_game_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, C2STtcGameActionPacket> STREAM_CODEC =
            StreamCodec.ofMember(C2STtcGameActionPacket::encode, C2STtcGameActionPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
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

    public static void handle(C2STtcGameActionPacket pkt, IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer sender) {
            ctx.enqueueWork(() -> {
                ServerPacketRouter.Handler h = ServerPacketRouter.getHandler();
                if (h != null) h.handleTtcGameAction(sender, pkt);
            });
        }
    }
}
