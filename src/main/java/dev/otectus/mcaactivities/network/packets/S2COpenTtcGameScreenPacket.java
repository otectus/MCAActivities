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
        long revision,
        boolean openScreen,
        int moveCount,
        String difficultyLabel,
        boolean practiceMatch,
        int[] winningCells
) implements CustomPacketPayload {
    public static final Type<S2COpenTtcGameScreenPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaActivitiesMod.MOD_ID, "open_ttc_game"));
    public static final StreamCodec<RegistryFriendlyByteBuf, S2COpenTtcGameScreenPacket> STREAM_CODEC =
            StreamCodec.ofMember(S2COpenTtcGameScreenPacket::encode, S2COpenTtcGameScreenPacket::decode);

    public S2COpenTtcGameScreenPacket(
            String gameType, UUID matchId, String boardState, String playerOneName, String playerTwoName,
            int activeTurn, boolean spectator, boolean yourTurn, String status, String endReason,
            String winnerName, long revision) {
        this(gameType, matchId, boardState, playerOneName, playerTwoName, activeTurn, spectator, yourTurn,
                status, endReason, winnerName, revision, true, 0, "", false, new int[0]);
    }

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
        buf.writeBoolean(p.openScreen);
        buf.writeVarInt(p.moveCount);
        buf.writeUtf(p.difficultyLabel == null ? "" : p.difficultyLabel, 32);
        buf.writeBoolean(p.practiceMatch);
        int[] win = p.winningCells == null ? new int[0] : p.winningCells;
        int wc = Math.min(8, win.length);
        buf.writeVarInt(wc);
        for (int i = 0; i < wc; i++) buf.writeVarInt(win[i]);
    }

    public static S2COpenTtcGameScreenPacket decode(FriendlyByteBuf buf) {
        String gameType = buf.readUtf(24);
        UUID matchId = buf.readUUID();
        String boardState = buf.readUtf(128);
        String p1 = buf.readUtf(64);
        String p2 = buf.readUtf(64);
        int turn = buf.readVarInt();
        boolean spec = buf.readBoolean();
        boolean yourTurn = buf.readBoolean();
        String status = buf.readUtf(24);
        String endReason = buf.readUtf(32);
        String winner = buf.readUtf(64);
        long rev = buf.readLong();
        boolean openScreen = buf.readBoolean();
        int moveCount = buf.readVarInt();
        String diff = buf.readUtf(32);
        boolean practice = buf.readBoolean();
        int wc = Math.min(8, Math.max(0, buf.readVarInt()));
        int[] win = new int[wc];
        for (int i = 0; i < wc; i++) win[i] = buf.readVarInt();
        return new S2COpenTtcGameScreenPacket(gameType, matchId, boardState, p1, p2, turn, spec, yourTurn,
                status, endReason, winner, rev, openScreen, moveCount, diff, practice, win);
    }

    public static void handle(S2COpenTtcGameScreenPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientPacketHandler.handleOpenTtcGame(pkt));
    }
}
