package dev.otectus.mcaactivities.network.packets;

import dev.otectus.mcaactivities.network.ServerPacketRouter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

public record C2SInvitationActionPacket(
        Action action,
        UUID invitationId,
        UUID targetNpcId,
        String activityId,
        boolean usePlayerLocation,
        long postponeTicks,
        List<UUID> extraParticipants,
        String sidePreference,
        String difficultyOverride
) {
    public enum Action { SEND, ACCEPT, DECLINE, POSTPONE, CANCEL }

    public C2SInvitationActionPacket(Action action, UUID invitationId, UUID targetNpcId, String activityId,
                                     boolean usePlayerLocation, long postponeTicks, List<UUID> extraParticipants) {
        this(action, invitationId, targetNpcId, activityId, usePlayerLocation, postponeTicks,
                extraParticipants, "FIRST", "");
    }

    public static void encode(C2SInvitationActionPacket p, FriendlyByteBuf buf) {
        buf.writeEnum(p.action);
        buf.writeUUID(p.invitationId);
        buf.writeUUID(p.targetNpcId);
        buf.writeUtf(p.activityId == null ? "" : p.activityId, 64);
        buf.writeBoolean(p.usePlayerLocation);
        buf.writeLong(p.postponeTicks);
        int ec = Math.min(8, p.extraParticipants.size());
        buf.writeVarInt(ec);
        for (int i = 0; i < ec; i++) buf.writeUUID(p.extraParticipants.get(i));
        buf.writeUtf(p.sidePreference == null ? "FIRST" : p.sidePreference, 16);
        buf.writeUtf(p.difficultyOverride == null ? "" : p.difficultyOverride, 24);
    }

    public static C2SInvitationActionPacket decode(FriendlyByteBuf buf) {
        Action action = buf.readEnum(Action.class);
        UUID invId = buf.readUUID();
        UUID npcId = buf.readUUID();
        String actId = buf.readUtf(64);
        boolean useLoc = buf.readBoolean();
        long delay = buf.readLong();
        int ec = Math.min(8, Math.max(0, buf.readVarInt()));
        List<UUID> extra = new ArrayList<>(ec);
        for (int i = 0; i < ec; i++) extra.add(buf.readUUID());
        String side = buf.readUtf(16);
        String diff = buf.readUtf(24);
        return new C2SInvitationActionPacket(action, invId, npcId, actId, useLoc, delay, List.copyOf(extra), side, diff);
    }

    public static void handle(C2SInvitationActionPacket pkt, Supplier<NetworkEvent.Context> ctxSup) {
        NetworkEvent.Context ctx = ctxSup.get();
        ServerPlayer sender = ctx.getSender();
        if (sender != null) {
            ctx.enqueueWork(() -> {
                ServerPacketRouter.Handler h = ServerPacketRouter.getHandler();
                if (h != null) h.handleInvitationAction(sender, pkt);
            });
        }
        ctx.setPacketHandled(true);
    }
}
