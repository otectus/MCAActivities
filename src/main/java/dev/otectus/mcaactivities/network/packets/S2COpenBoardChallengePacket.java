package dev.otectus.mcaactivities.network.packets;

import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.client.ClientPacketHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Opens the world-first board challenge picker for an idle placed tabletop or native board.
 */
public record S2COpenBoardChallengePacket(
        BlockPos boardPos,
        String gameId,
        String boardDisplayName,
        String boardStateStatus,
        UUID resumableMatchId,
        String setupNoteKey,
        boolean allowDifficultyOverride,
        String maxDifficultyCap,
        List<CandidateVillagerDto> villagers,
        List<NearbyClockDto> clocks
) implements CustomPacketPayload {
    public static final Type<S2COpenBoardChallengePacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaActivitiesMod.MOD_ID, "open_board_challenge"));
    public static final StreamCodec<RegistryFriendlyByteBuf, S2COpenBoardChallengePacket> STREAM_CODEC =
            StreamCodec.ofMember(S2COpenBoardChallengePacket::encode, S2COpenBoardChallengePacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public record CandidateVillagerDto(
            UUID villagerId,
            String name,
            int distanceBlocks,
            String skillTier,
            boolean eligible,
            String reasonKey
    ) {}

    public record NearbyClockDto(
            BlockPos pos,
            String label,
            long leftTimeMs,
            long rightTimeMs,
            boolean whiteOnLeft,
            boolean alreadyRunning
    ) {}

    public static void encode(S2COpenBoardChallengePacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.boardPos);
        buf.writeUtf(p.gameId, 64);
        buf.writeUtf(p.boardDisplayName, 64);
        buf.writeUtf(p.boardStateStatus, 32);
        buf.writeBoolean(p.resumableMatchId != null);
        if (p.resumableMatchId != null) {
            buf.writeUUID(p.resumableMatchId);
        }
        buf.writeUtf(p.setupNoteKey == null ? "" : p.setupNoteKey, 96);
        buf.writeBoolean(p.allowDifficultyOverride);
        buf.writeUtf(p.maxDifficultyCap == null ? "EXPERT" : p.maxDifficultyCap, 24);

        int vc = Math.min(24, p.villagers.size());
        buf.writeVarInt(vc);
        for (int i = 0; i < vc; i++) {
            CandidateVillagerDto v = p.villagers.get(i);
            buf.writeUUID(v.villagerId());
            buf.writeUtf(v.name(), 64);
            buf.writeVarInt(v.distanceBlocks());
            buf.writeUtf(v.skillTier(), 24);
            buf.writeBoolean(v.eligible());
            buf.writeUtf(v.reasonKey() == null ? "" : v.reasonKey(), 96);
        }

        int cc = Math.min(8, p.clocks.size());
        buf.writeVarInt(cc);
        for (int i = 0; i < cc; i++) {
            NearbyClockDto c = p.clocks.get(i);
            buf.writeBlockPos(c.pos());
            buf.writeUtf(c.label(), 64);
            buf.writeLong(c.leftTimeMs());
            buf.writeLong(c.rightTimeMs());
            buf.writeBoolean(c.whiteOnLeft());
            buf.writeBoolean(c.alreadyRunning());
        }
    }

    public static S2COpenBoardChallengePacket decode(FriendlyByteBuf buf) {
        BlockPos boardPos = buf.readBlockPos();
        String gameId = buf.readUtf(64);
        String display = buf.readUtf(64);
        String status = buf.readUtf(32);
        UUID resumeId = buf.readBoolean() ? buf.readUUID() : null;
        String noteKey = buf.readUtf(96);
        boolean allowOverride = buf.readBoolean();
        String cap = buf.readUtf(24);

        int vc = Math.min(24, Math.max(0, buf.readVarInt()));
        List<CandidateVillagerDto> villagers = new ArrayList<>(vc);
        for (int i = 0; i < vc; i++) {
            villagers.add(new CandidateVillagerDto(
                    buf.readUUID(), buf.readUtf(64), buf.readVarInt(),
                    buf.readUtf(24), buf.readBoolean(), buf.readUtf(96)));
        }

        int cc = Math.min(8, Math.max(0, buf.readVarInt()));
        List<NearbyClockDto> clocks = new ArrayList<>(cc);
        for (int i = 0; i < cc; i++) {
            clocks.add(new NearbyClockDto(
                    buf.readBlockPos(), buf.readUtf(64), buf.readLong(),
                    buf.readLong(), buf.readBoolean(), buf.readBoolean()));
        }

        return new S2COpenBoardChallengePacket(boardPos, gameId, display, status, resumeId, noteKey,
                allowOverride, cap, List.copyOf(villagers), List.copyOf(clocks));
    }

    public static void handle(S2COpenBoardChallengePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientPacketHandler.handleOpenBoardChallenge(pkt));
    }
}
