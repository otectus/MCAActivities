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

public record S2COpenDiceScreenPacket(
        UUID matchId,
        int currentRound,
        int currentSeatIndex,
        String turnPhase,
        int dieA,
        int dieB,
        boolean rerolledThisTurn,
        boolean tieBreaker,
        boolean spectator,
        boolean yourTurn,
        String status,
        String endReason,
        String winnerName,
        long revision,
        List<SeatDto> seats
) implements CustomPacketPayload {
    public static final Type<S2COpenDiceScreenPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaActivitiesMod.MOD_ID, "open_dice"));
    public static final StreamCodec<RegistryFriendlyByteBuf, S2COpenDiceScreenPacket> STREAM_CODEC =
            StreamCodec.ofMember(S2COpenDiceScreenPacket::encode, S2COpenDiceScreenPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
    public record SeatDto(UUID id, String name, boolean npc, int cumulativeScore, List<Integer> roundScores) {}

    public static void encode(S2COpenDiceScreenPacket p, FriendlyByteBuf buf) {
        buf.writeUUID(p.matchId);
        buf.writeVarInt(p.currentRound);
        buf.writeVarInt(p.currentSeatIndex);
        buf.writeUtf(p.turnPhase, 32);
        buf.writeVarInt(p.dieA);
        buf.writeVarInt(p.dieB);
        buf.writeBoolean(p.rerolledThisTurn);
        buf.writeBoolean(p.tieBreaker);
        buf.writeBoolean(p.spectator);
        buf.writeBoolean(p.yourTurn);
        buf.writeUtf(p.status, 24);
        buf.writeUtf(p.endReason, 32);
        buf.writeUtf(p.winnerName, 64);
        buf.writeLong(p.revision);
        int sc = Math.min(8, p.seats.size());
        buf.writeVarInt(sc);
        for (int i = 0; i < sc; i++) {
            SeatDto s = p.seats.get(i);
            buf.writeUUID(s.id());
            buf.writeUtf(s.name(), 64);
            buf.writeBoolean(s.npc());
            buf.writeVarInt(s.cumulativeScore());
            int rc = Math.min(12, s.roundScores().size());
            buf.writeVarInt(rc);
            for (int j = 0; j < rc; j++) buf.writeVarInt(s.roundScores().get(j));
        }
    }

    public static S2COpenDiceScreenPacket decode(FriendlyByteBuf buf) {
        UUID matchId = buf.readUUID();
        int round = buf.readVarInt();
        int seatIdx = buf.readVarInt();
        String phase = buf.readUtf(32);
        int dA = buf.readVarInt();
        int dB = buf.readVarInt();
        boolean rerolled = buf.readBoolean();
        boolean tie = buf.readBoolean();
        boolean spec = buf.readBoolean();
        boolean yourTurn = buf.readBoolean();
        String status = buf.readUtf(24);
        String reason = buf.readUtf(32);
        String winner = buf.readUtf(64);
        long rev = buf.readLong();
        int sc = Math.min(8, Math.max(0, buf.readVarInt()));
        List<SeatDto> seats = new ArrayList<>(sc);
        for (int i = 0; i < sc; i++) {
            UUID id = buf.readUUID();
            String name = buf.readUtf(64);
            boolean npc = buf.readBoolean();
            int cum = buf.readVarInt();
            int rc = Math.min(12, Math.max(0, buf.readVarInt()));
            List<Integer> rounds = new ArrayList<>(rc);
            for (int j = 0; j < rc; j++) rounds.add(buf.readVarInt());
            seats.add(new SeatDto(id, name, npc, cum, List.copyOf(rounds)));
        }
        return new S2COpenDiceScreenPacket(matchId, round, seatIdx, phase, dA, dB, rerolled, tie,
                spec, yourTurn, status, reason, winner, rev, List.copyOf(seats));
    }

    public static void handle(S2COpenDiceScreenPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientPacketHandler.handleOpenDice(pkt));
    }
}
