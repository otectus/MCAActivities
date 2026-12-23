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

public record C2SChessActionPacket(
        UUID matchId,
        Action action,
        int fromSquare,
        int toSquare,
        char promotionChar,
        long expectedRevision
) implements CustomPacketPayload {
    public static final Type<C2SChessActionPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaActivitiesMod.MOD_ID, "chess_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, C2SChessActionPacket> STREAM_CODEC =
            StreamCodec.ofMember(C2SChessActionPacket::encode, C2SChessActionPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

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

    public static void handle(C2SChessActionPacket pkt, IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer sender) {
            ctx.enqueueWork(() -> {
                ServerPacketRouter.Handler h = ServerPacketRouter.getHandler();
                if (h != null) h.handleChessAction(sender, pkt);
            });
        }
    }
}
