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

public record S2COpenJournalPacket(
        List<InvitationDto> invitations,
        List<ExperienceDto> experiences,
        List<MatchSummaryDto> matchHistory,
        List<InterestDto> knownInterests
) implements CustomPacketPayload {
    public static final Type<S2COpenJournalPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaActivitiesMod.MOD_ID, "open_journal"));
    public static final StreamCodec<RegistryFriendlyByteBuf, S2COpenJournalPacket> STREAM_CODEC =
            StreamCodec.ofMember(S2COpenJournalPacket::encode, S2COpenJournalPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public record InvitationDto(
            UUID invitationId,
            String activityId,
            String titleKey,
            String senderName,
            boolean fromNpc,
            String state,
            long scheduledTick,
            String locationName,
            boolean immediate
    ) {}

    public record ExperienceDto(String activityId, String summaryKey, int occurrences, long worldDay) {}

    public record MatchSummaryDto(
            String gameId,
            String participants,
            String outcomeText,
            int count,
            String sidesText,
            int elapsedSeconds,
            String endReason
    ) {
        public MatchSummaryDto(String gameId, String participants, String outcomeText, int count) {
            this(gameId, participants, outcomeText, count, "", 0, "");
        }
    }

    public record InterestDto(String npcName, String axis, String qualitativeKey) {}

    public static void encode(S2COpenJournalPacket p, FriendlyByteBuf buf) {
        int ic = Math.min(32, p.invitations.size());
        buf.writeVarInt(ic);
        for (int i = 0; i < ic; i++) {
            InvitationDto d = p.invitations.get(i);
            buf.writeUUID(d.invitationId());
            buf.writeUtf(d.activityId(), 64);
            buf.writeUtf(d.titleKey(), 96);
            buf.writeUtf(d.senderName(), 64);
            buf.writeBoolean(d.fromNpc());
            buf.writeUtf(d.state(), 24);
            buf.writeLong(d.scheduledTick());
            buf.writeUtf(d.locationName(), 64);
            buf.writeBoolean(d.immediate());
        }
        int ec = Math.min(32, p.experiences.size());
        buf.writeVarInt(ec);
        for (int i = 0; i < ec; i++) {
            ExperienceDto e = p.experiences.get(i);
            buf.writeUtf(e.activityId(), 64);
            buf.writeUtf(e.summaryKey(), 96);
            buf.writeVarInt(e.occurrences());
            buf.writeLong(e.worldDay());
        }
        int mc = Math.min(32, p.matchHistory.size());
        buf.writeVarInt(mc);
        for (int i = 0; i < mc; i++) {
            MatchSummaryDto m = p.matchHistory.get(i);
            buf.writeUtf(m.gameId(), 64);
            buf.writeUtf(m.participants(), 128);
            buf.writeUtf(m.outcomeText(), 96);
            buf.writeVarInt(m.count());
            buf.writeUtf(m.sidesText() == null ? "" : m.sidesText(), 96);
            buf.writeVarInt(m.elapsedSeconds());
            buf.writeUtf(m.endReason() == null ? "" : m.endReason(), 40);
        }
        int kc = Math.min(48, p.knownInterests.size());
        buf.writeVarInt(kc);
        for (int i = 0; i < kc; i++) {
            InterestDto k = p.knownInterests.get(i);
            buf.writeUtf(k.npcName(), 64);
            buf.writeUtf(k.axis(), 48);
            buf.writeUtf(k.qualitativeKey(), 64);
        }
    }

    public static S2COpenJournalPacket decode(FriendlyByteBuf buf) {
        int ic = Math.min(32, Math.max(0, buf.readVarInt()));
        List<InvitationDto> invs = new ArrayList<>(ic);
        for (int i = 0; i < ic; i++) {
            invs.add(new InvitationDto(buf.readUUID(), buf.readUtf(64), buf.readUtf(96), buf.readUtf(64),
                    buf.readBoolean(), buf.readUtf(24), buf.readLong(), buf.readUtf(64), buf.readBoolean()));
        }
        int ec = Math.min(32, Math.max(0, buf.readVarInt()));
        List<ExperienceDto> exps = new ArrayList<>(ec);
        for (int i = 0; i < ec; i++) {
            exps.add(new ExperienceDto(buf.readUtf(64), buf.readUtf(96), buf.readVarInt(), buf.readLong()));
        }
        int mc = Math.min(32, Math.max(0, buf.readVarInt()));
        List<MatchSummaryDto> hist = new ArrayList<>(mc);
        for (int i = 0; i < mc; i++) {
            hist.add(new MatchSummaryDto(buf.readUtf(64), buf.readUtf(128), buf.readUtf(96), buf.readVarInt(),
                    buf.readUtf(96), buf.readVarInt(), buf.readUtf(40)));
        }
        int kc = Math.min(48, Math.max(0, buf.readVarInt()));
        List<InterestDto> ints = new ArrayList<>(kc);
        for (int i = 0; i < kc; i++) {
            ints.add(new InterestDto(buf.readUtf(64), buf.readUtf(48), buf.readUtf(64)));
        }
        return new S2COpenJournalPacket(List.copyOf(invs), List.copyOf(exps), List.copyOf(hist), List.copyOf(ints));
    }

    public static void handle(S2COpenJournalPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientPacketHandler.handleOpenJournal(pkt));
    }
}
