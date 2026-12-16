package dev.otectus.mcaactivities.network.packets;

import dev.otectus.mcaactivities.client.ClientPacketHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record S2CActivityHudSyncPacket(
        boolean active,
        String activityId,
        String titleKey,
        String phaseText,
        String locationName,
        int participantCount,
        boolean quietActivity,
        String promptText
) {
    public static void encode(S2CActivityHudSyncPacket p, FriendlyByteBuf buf) {
        buf.writeBoolean(p.active);
        buf.writeUtf(p.activityId, 64);
        buf.writeUtf(p.titleKey, 96);
        buf.writeUtf(p.phaseText, 64);
        buf.writeUtf(p.locationName, 64);
        buf.writeVarInt(p.participantCount);
        buf.writeBoolean(p.quietActivity);
        buf.writeUtf(p.promptText, 96);
    }

    public static S2CActivityHudSyncPacket decode(FriendlyByteBuf buf) {
        return new S2CActivityHudSyncPacket(
                buf.readBoolean(), buf.readUtf(64), buf.readUtf(96), buf.readUtf(64),
                buf.readUtf(64), buf.readVarInt(), buf.readBoolean(), buf.readUtf(96));
    }

    public static void handle(S2CActivityHudSyncPacket pkt, Supplier<NetworkEvent.Context> ctxSup) {
        NetworkEvent.Context ctx = ctxSup.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandler.handleHudSync(pkt)));
        ctx.setPacketHandled(true);
    }
}
