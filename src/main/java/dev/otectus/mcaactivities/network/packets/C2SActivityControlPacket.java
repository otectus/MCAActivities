package dev.otectus.mcaactivities.network.packets;

import dev.otectus.mcaactivities.network.ServerPacketRouter;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

public record C2SActivityControlPacket(
        Action action,
        UUID targetUuid,
        boolean hasBlockPos,
        BlockPos blockPos
) {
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

    public static void handle(C2SActivityControlPacket pkt, Supplier<NetworkEvent.Context> ctxSup) {
        NetworkEvent.Context ctx = ctxSup.get();
        ServerPlayer sender = ctx.getSender();
        if (sender != null) {
            ctx.enqueueWork(() -> {
                ServerPacketRouter.Handler h = ServerPacketRouter.getHandler();
                if (h != null) h.handleActivityControl(sender, pkt);
            });
        }
        ctx.setPacketHandled(true);
    }
}
