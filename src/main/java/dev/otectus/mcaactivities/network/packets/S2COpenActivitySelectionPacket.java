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

public record S2COpenActivitySelectionPacket(
        UUID targetNpcId,
        String targetNpcName,
        String personalityLabel,
        List<String> discoveredInterests,
        List<OptionDto> options,
        List<NearbyNpcDto> nearbyNpcs,
        boolean allowDifficultyOverride,
        String maxDifficultyCap
) implements CustomPacketPayload {
    public static final Type<S2COpenActivitySelectionPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaActivitiesMod.MOD_ID, "open_activity_selection"));
    public static final StreamCodec<RegistryFriendlyByteBuf, S2COpenActivitySelectionPacket> STREAM_CODEC =
            StreamCodec.ofMember(S2COpenActivitySelectionPacket::encode, S2COpenActivitySelectionPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public record OptionDto(
            String activityId,
            String titleKey,
            String descriptionKey,
            boolean eligible,
            boolean suggestLater,
            String reasonKey,
            String locationSummary,
            boolean supportsGroup,
            boolean isTabletopGame,
            String skillLabel
    ) {
        public OptionDto(String activityId, String titleKey, String descriptionKey,
                         boolean eligible, boolean suggestLater, String reasonKey,
                         String locationSummary, boolean supportsGroup) {
            this(activityId, titleKey, descriptionKey, eligible, suggestLater, reasonKey,
                    locationSummary, supportsGroup, false, "");
        }
    }

    public record NearbyNpcDto(UUID id, String name) {}

    public S2COpenActivitySelectionPacket(UUID targetNpcId, String targetNpcName, String personalityLabel,
                                          List<String> discoveredInterests, List<OptionDto> options,
                                          List<NearbyNpcDto> nearbyNpcs) {
        this(targetNpcId, targetNpcName, personalityLabel, discoveredInterests, options, nearbyNpcs, true, "EXPERT");
    }

    public static void encode(S2COpenActivitySelectionPacket p, FriendlyByteBuf buf) {
        buf.writeUUID(p.targetNpcId);
        buf.writeUtf(p.targetNpcName, 64);
        buf.writeUtf(p.personalityLabel, 64);
        int di = Math.min(20, p.discoveredInterests.size());
        buf.writeVarInt(di);
        for (int i = 0; i < di; i++) buf.writeUtf(p.discoveredInterests.get(i), 64);
        int oc = Math.min(48, p.options.size());
        buf.writeVarInt(oc);
        for (int i = 0; i < oc; i++) {
            OptionDto o = p.options.get(i);
            buf.writeUtf(o.activityId(), 64);
            buf.writeUtf(o.titleKey(), 96);
            buf.writeUtf(o.descriptionKey(), 96);
            buf.writeBoolean(o.eligible());
            buf.writeBoolean(o.suggestLater());
            buf.writeUtf(o.reasonKey(), 96);
            buf.writeUtf(o.locationSummary(), 96);
            buf.writeBoolean(o.supportsGroup());
            buf.writeBoolean(o.isTabletopGame());
            buf.writeUtf(o.skillLabel() == null ? "" : o.skillLabel(), 32);
        }
        int nc = Math.min(24, p.nearbyNpcs.size());
        buf.writeVarInt(nc);
        for (int i = 0; i < nc; i++) {
            NearbyNpcDto n = p.nearbyNpcs.get(i);
            buf.writeUUID(n.id());
            buf.writeUtf(n.name(), 64);
        }
        buf.writeBoolean(p.allowDifficultyOverride);
        buf.writeUtf(p.maxDifficultyCap == null ? "EXPERT" : p.maxDifficultyCap, 24);
    }

    public static S2COpenActivitySelectionPacket decode(FriendlyByteBuf buf) {
        UUID npcId = buf.readUUID();
        String npcName = buf.readUtf(64);
        String pers = buf.readUtf(64);
        int di = Math.min(20, Math.max(0, buf.readVarInt()));
        List<String> disc = new ArrayList<>(di);
        for (int i = 0; i < di; i++) disc.add(buf.readUtf(64));
        int oc = Math.min(48, Math.max(0, buf.readVarInt()));
        List<OptionDto> opts = new ArrayList<>(oc);
        for (int i = 0; i < oc; i++) {
            opts.add(new OptionDto(buf.readUtf(64), buf.readUtf(96), buf.readUtf(96),
                    buf.readBoolean(), buf.readBoolean(), buf.readUtf(96), buf.readUtf(96),
                    buf.readBoolean(), buf.readBoolean(), buf.readUtf(32)));
        }
        int nc = Math.min(24, Math.max(0, buf.readVarInt()));
        List<NearbyNpcDto> npcs = new ArrayList<>(nc);
        for (int i = 0; i < nc; i++) npcs.add(new NearbyNpcDto(buf.readUUID(), buf.readUtf(64)));
        boolean allowDiff = buf.readBoolean();
        String maxCap = buf.readUtf(24);
        return new S2COpenActivitySelectionPacket(npcId, npcName, pers, List.copyOf(disc),
                List.copyOf(opts), List.copyOf(npcs), allowDiff, maxCap);
    }

    public static void handle(S2COpenActivitySelectionPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientPacketHandler.handleOpenActivitySelection(pkt));
    }
}
