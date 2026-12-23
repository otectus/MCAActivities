package dev.otectus.mcaactivities.network.packets;

import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.network.ServerPacketRouter;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * Sent from the board challenge picker to start, resume, adopt, or practice on a specific placed board.
 */
public record C2SBoardChallengePacket(
        BlockPos boardPos,
        String gameId,
        StartMode mode,
        UUID targetVillagerId,
        String sidePreference,
        String difficultyOverride,
        boolean pairClock,
        BlockPos clockPos,
        boolean resetConfirmed
) implements CustomPacketPayload {
    public static final Type<C2SBoardChallengePacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaActivitiesMod.MOD_ID, "board_challenge"));
    public static final StreamCodec<RegistryFriendlyByteBuf, C2SBoardChallengePacket> STREAM_CODEC =
            StreamCodec.ofMember(C2SBoardChallengePacket::encode, C2SBoardChallengePacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public enum StartMode {
        RESUME,
        USE_POSITION,
        RESET_AND_START,
        PRACTICE_USE_POSITION,
        PRACTICE_RESET
    }

    public static void encode(C2SBoardChallengePacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.boardPos);
        buf.writeUtf(p.gameId == null ? "" : p.gameId, 64);
        buf.writeEnum(p.mode);
        buf.writeUUID(p.targetVillagerId == null ? new UUID(0L, 0L) : p.targetVillagerId);
        buf.writeUtf(p.sidePreference == null ? "FIRST" : p.sidePreference, 16);
        buf.writeUtf(p.difficultyOverride == null ? "" : p.difficultyOverride, 24);
        buf.writeBoolean(p.pairClock);
        if (p.pairClock) {
            buf.writeBlockPos(p.clockPos == null ? BlockPos.ZERO : p.clockPos);
        }
        buf.writeBoolean(p.resetConfirmed);
    }

    public static C2SBoardChallengePacket decode(FriendlyByteBuf buf) {
        BlockPos boardPos = buf.readBlockPos();
        String gameId = buf.readUtf(64);
        StartMode mode = buf.readEnum(StartMode.class);
        UUID villagerId = buf.readUUID();
        String side = buf.readUtf(16);
        String diff = buf.readUtf(24);
        boolean pairClock = buf.readBoolean();
        BlockPos clockPos = pairClock ? buf.readBlockPos() : BlockPos.ZERO;
        boolean resetConfirmed = buf.readBoolean();
        return new C2SBoardChallengePacket(boardPos, gameId, mode, villagerId, side, diff, pairClock, clockPos, resetConfirmed);
    }

    public static void handle(C2SBoardChallengePacket pkt, IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer sender) {
            ctx.enqueueWork(() -> {
                ServerPacketRouter.Handler h = ServerPacketRouter.getHandler();
                if (h != null) h.handleBoardChallenge(sender, pkt);
            });
        }
    }
}
