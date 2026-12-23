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

public record C2SActivityControlPacket(
        Action action,
        UUID targetUuid,
        boolean hasBlockPos,
        BlockPos blockPos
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
        JOIN_NEAREST,
        OPEN_BOARD_CHALLENGE,
        OPEN_ACTIVE_BOARD_SCREEN,
        QUICK_REMATCH,
        QUICK_RESIGN,
        QUICK_DRAW_OFFER,
        QUICK_DRAW_CLAIM,
        CONTINUE_UNTIMED_CLOCK,
        SPECTATE_BOARD,
        INSPECT_CLOCK
    }

    public C2SActivityControlPacket(Action action, UUID targetUuid) {
        this(action, targetUuid, false, BlockPos.ZERO);
    }

    public static C2SActivityControlPacket forBoardPos(Action action, BlockPos pos) {
        return new C2SActivityControlPacket(action, new UUID(0L, 0L), pos != null, pos == null ? BlockPos.ZERO : pos);
    }

    public static void encode(C2SActivityControlPacket p, FriendlyByteBuf buf) {
        buf.writeEnum(p.action);
        buf.writeUUID(p.targetUuid);
        buf.writeBoolean(p.hasBlockPos);
        if (p.hasBlockPos) {
            buf.writeBlockPos(p.blockPos);
        }
    }

    public static C2SActivityControlPacket decode(FriendlyByteBuf buf) {
        Action act = buf.readEnum(Action.class);
        UUID id = buf.readUUID();
        boolean hasPos = buf.readBoolean();
        BlockPos pos = hasPos ? buf.readBlockPos() : BlockPos.ZERO;
        return new C2SActivityControlPacket(act, id, hasPos, pos);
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
