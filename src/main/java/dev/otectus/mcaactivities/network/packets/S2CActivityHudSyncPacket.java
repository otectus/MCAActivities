package dev.otectus.mcaactivities.network.packets;

import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.client.ClientPacketHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record S2CActivityHudSyncPacket(
        boolean active,
        String activityId,
        String titleKey,
        String phaseText,
        String locationName,
        int participantCount,
        boolean quietActivity,
        String promptText
) implements CustomPacketPayload {
    public static final Type<S2CActivityHudSyncPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaActivitiesMod.MOD_ID, "hud_sync"));
    public static final StreamCodec<RegistryFriendlyByteBuf, S2CActivityHudSyncPacket> STREAM_CODEC =
            StreamCodec.ofMember(S2CActivityHudSyncPacket::encode, S2CActivityHudSyncPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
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

    public static void handle(S2CActivityHudSyncPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientPacketHandler.handleHudSync(pkt));
    }
}
