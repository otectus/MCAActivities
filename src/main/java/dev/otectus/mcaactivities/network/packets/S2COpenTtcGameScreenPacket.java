package dev.otectus.mcaactivities.network.packets;

import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.client.ClientPacketHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

public record S2COpenTtcGameScreenPacket(
        String gameType,
        UUID matchId,
        String boardState,
        String playerOneName,
        String playerTwoName,
        int activeTurn,
        boolean spectator,
        boolean yourTurn,
        String status,
        String endReason,
        String winnerName,
        long revision
) implements CustomPacketPayload {
    public static final Type<S2COpenTtcGameScreenPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaActivitiesMod.MOD_ID, "open_ttc_game"));
    public static final StreamCodec<RegistryFriendlyByteBuf, S2COpenTtcGameScreenPacket> STREAM_CODEC =
            StreamCodec.ofMember(S2COpenTtcGameScreenPacket::encode, S2COpenTtcGameScreenPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
    public static void encode(S2COpenTtcGameScreenPacket p, FriendlyByteBuf buf) {
        buf.writeUtf(p.gameType, 24);
        buf.writeUUID(p.matchId);
        buf.writeUtf(p.boardState, 128);
        buf.writeUtf(p.playerOneName, 64);
        buf.writeUtf(p.playerTwoName, 64);
        buf.writeVarInt(p.activeTurn);
        buf.writeBoolean(p.spectator);
        buf.writeBoolean(p.yourTurn);
        buf.writeUtf(p.status, 24);
        buf.writeUtf(p.endReason, 32);
        buf.writeUtf(p.winnerName, 64);
        buf.writeLong(p.revision);
    }

    public static S2COpenTtcGameScreenPacket decode(FriendlyByteBuf buf) {
        return new S2COpenTtcGameScreenPacket(
                buf.readUtf(24), buf.readUUID(), buf.readUtf(128),
                buf.readUtf(64), buf.readUtf(64), buf.readVarInt(),
                buf.readBoolean(), buf.readBoolean(),
                buf.readUtf(24), buf.readUtf(32), buf.readUtf(64), buf.readLong());
    }

    public static void handle(S2COpenTtcGameScreenPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientPacketHandler.handleOpenTtcGame(pkt));
    }
}
