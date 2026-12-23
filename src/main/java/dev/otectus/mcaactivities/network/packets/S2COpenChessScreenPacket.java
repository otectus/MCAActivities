package dev.otectus.mcaactivities.network.packets;

import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.client.ClientPacketHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public record S2COpenChessScreenPacket(
        UUID matchId,
        String fen,
        String whiteName,
        String blackName,
        String playerSide,
        String status,
        String endReason,
        String winnerName,
        boolean canClaimDraw,
        boolean opponentOfferedDraw,
        int lastFrom,
        int lastTo,
        long revision,
        List<String> sanHistory,
        boolean openScreen,
        boolean clockPaired,
        long whiteClockMs,
        long blackClockMs,
        boolean clockRunning,
        boolean clockMissing,
        String difficultyLabel,
        boolean practiceMatch,
        boolean awaitingPromotionChoice,
        int promoFrom,
        int promoTo
) implements CustomPacketPayload {
    public static final Type<S2COpenChessScreenPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaActivitiesMod.MOD_ID, "open_chess"));
    public static final StreamCodec<RegistryFriendlyByteBuf, S2COpenChessScreenPacket> STREAM_CODEC =
            StreamCodec.ofMember(S2COpenChessScreenPacket::encode, S2COpenChessScreenPacket::decode);

    public S2COpenChessScreenPacket(
            UUID matchId, String fen, String whiteName, String blackName, String playerSide,
            String status, String endReason, String winnerName, boolean canClaimDraw,
            boolean opponentOfferedDraw, int lastFrom, int lastTo, long revision, List<String> sanHistory) {
        this(matchId, fen, whiteName, blackName, playerSide, status, endReason, winnerName,
                canClaimDraw, opponentOfferedDraw, lastFrom, lastTo, revision, sanHistory,
                true, false, 0L, 0L, false, false, "", false, false, -1, -1);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void encode(S2COpenChessScreenPacket p, FriendlyByteBuf buf) {
        buf.writeUUID(p.matchId);
        buf.writeUtf(p.fen, 256);
        buf.writeUtf(p.whiteName, 64);
        buf.writeUtf(p.blackName, 64);
        buf.writeUtf(p.playerSide, 16);
        buf.writeUtf(p.status, 24);
        buf.writeUtf(p.endReason, 40);
        buf.writeUtf(p.winnerName, 64);
        buf.writeBoolean(p.canClaimDraw);
        buf.writeBoolean(p.opponentOfferedDraw);
        buf.writeInt(p.lastFrom);
        buf.writeInt(p.lastTo);
        buf.writeLong(p.revision);
        int count = Math.min(120, p.sanHistory.size());
        int start = p.sanHistory.size() - count;
        buf.writeVarInt(count);
        for (int i = start; i < p.sanHistory.size(); i++) {
            buf.writeUtf(p.sanHistory.get(i), 24);
        }
        buf.writeBoolean(p.openScreen);
        buf.writeBoolean(p.clockPaired);
        buf.writeLong(p.whiteClockMs);
        buf.writeLong(p.blackClockMs);
        buf.writeBoolean(p.clockRunning);
        buf.writeBoolean(p.clockMissing);
        buf.writeUtf(p.difficultyLabel == null ? "" : p.difficultyLabel, 32);
        buf.writeBoolean(p.practiceMatch);
        buf.writeBoolean(p.awaitingPromotionChoice);
        buf.writeInt(p.promoFrom);
        buf.writeInt(p.promoTo);
    }

    public static S2COpenChessScreenPacket decode(FriendlyByteBuf buf) {
        UUID matchId = buf.readUUID();
        String fen = buf.readUtf(256);
        String white = buf.readUtf(64);
        String black = buf.readUtf(64);
        String side = buf.readUtf(16);
        String status = buf.readUtf(24);
        String reason = buf.readUtf(40);
        String winner = buf.readUtf(64);
        boolean claim = buf.readBoolean();
        boolean offered = buf.readBoolean();
        int lf = buf.readInt();
        int lt = buf.readInt();
        long rev = buf.readLong();
        int count = Math.min(120, Math.max(0, buf.readVarInt()));
        List<String> history = new ArrayList<>(count);
        for (int i = 0; i < count; i++) history.add(buf.readUtf(24));
        boolean openScreen = buf.readBoolean();
        boolean clockPaired = buf.readBoolean();
        long whiteClockMs = buf.readLong();
        long blackClockMs = buf.readLong();
        boolean clockRunning = buf.readBoolean();
        boolean clockMissing = buf.readBoolean();
        String difficultyLabel = buf.readUtf(32);
        boolean practice = buf.readBoolean();
        boolean awaitingPromo = buf.readBoolean();
        int promoFrom = buf.readInt();
        int promoTo = buf.readInt();
        return new S2COpenChessScreenPacket(matchId, fen, white, black, side, status, reason, winner,
                claim, offered, lf, lt, rev, List.copyOf(history), openScreen,
                clockPaired, whiteClockMs, blackClockMs, clockRunning, clockMissing,
                difficultyLabel, practice, awaitingPromo, promoFrom, promoTo);
    }

    public static void handle(S2COpenChessScreenPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientPacketHandler.handleOpenChess(pkt));
    }
}
