package dev.otectus.mcaactivities.api.event;

import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.UUID;

/**
 * All 16 lifecycle, invitation, game, and social consequence events documented in §26.
 */
public final class ActivityEvents {
    private ActivityEvents() {}

    public static final class ActivityProposedEvent extends ActivityEvent {
        private final UUID proposerId;
        public ActivityProposedEvent(UUID eid, UUID cid, String prov, long gt, UUID iid, ResourceLocation aid, UUID proposerId) {
            super(eid, cid, prov, gt, iid, aid);
            this.proposerId = proposerId;
        }
        public UUID getProposerId() { return proposerId; }
    }

    public static final class InvitationIssuedEvent extends ActivityEvent {
        private final UUID invitationId;
        private final UUID senderId;
        private final List<UUID> targets;
        public InvitationIssuedEvent(UUID eid, UUID cid, String prov, long gt, UUID iid, ResourceLocation aid,
                                     UUID invitationId, UUID senderId, List<UUID> targets) {
            super(eid, cid, prov, gt, iid, aid);
            this.invitationId = invitationId;
            this.senderId = senderId;
            this.targets = List.copyOf(targets);
        }
        public UUID getInvitationId() { return invitationId; }
        public UUID getSenderId() { return senderId; }
        public List<UUID> getTargets() { return targets; }
    }

    public static final class InvitationAcceptedEvent extends ActivityEvent {
        private final UUID invitationId;
        private final UUID responderId;
        public InvitationAcceptedEvent(UUID eid, UUID cid, String prov, long gt, UUID iid, ResourceLocation aid,
                                       UUID invitationId, UUID responderId) {
            super(eid, cid, prov, gt, iid, aid);
            this.invitationId = invitationId;
            this.responderId = responderId;
        }
        public UUID getInvitationId() { return invitationId; }
        public UUID getResponderId() { return responderId; }
    }

    public static final class InvitationDeclinedEvent extends ActivityEvent {
        private final UUID invitationId;
        private final UUID responderId;
        private final String reasonKey;
        public InvitationDeclinedEvent(UUID eid, UUID cid, String prov, long gt, UUID iid, ResourceLocation aid,
                                       UUID invitationId, UUID responderId, String reasonKey) {
            super(eid, cid, prov, gt, iid, aid);
            this.invitationId = invitationId;
            this.responderId = responderId;
            this.reasonKey = reasonKey;
        }
        public UUID getInvitationId() { return invitationId; }
        public UUID getResponderId() { return responderId; }
        public String getReasonKey() { return reasonKey; }
    }

    public static final class ActivityScheduledEvent extends ActivityEvent {
        private final long scheduledTick;
        public ActivityScheduledEvent(UUID eid, UUID cid, String prov, long gt, UUID iid, ResourceLocation aid, long scheduledTick) {
            super(eid, cid, prov, gt, iid, aid);
            this.scheduledTick = scheduledTick;
        }
        public long getScheduledTick() { return scheduledTick; }
    }

    public static final class ParticipantArrivedEvent extends ActivityEvent {
        private final UUID participantId;
        public ParticipantArrivedEvent(UUID eid, UUID cid, String prov, long gt, UUID iid, ResourceLocation aid, UUID participantId) {
            super(eid, cid, prov, gt, iid, aid);
            this.participantId = participantId;
        }
        public UUID getParticipantId() { return participantId; }
    }

    public static final class ActivityStartedEvent extends ActivityEvent {
        private final List<UUID> participants;
        public ActivityStartedEvent(UUID eid, UUID cid, String prov, long gt, UUID iid, ResourceLocation aid, List<UUID> participants) {
            super(eid, cid, prov, gt, iid, aid);
            this.participants = List.copyOf(participants);
        }
        public List<UUID> getParticipants() { return participants; }
    }

    public static final class ParticipantJoinedEvent extends ActivityEvent {
        private final UUID participantId;
        private final boolean spectator;
        public ParticipantJoinedEvent(UUID eid, UUID cid, String prov, long gt, UUID iid, ResourceLocation aid,
                                      UUID participantId, boolean spectator) {
            super(eid, cid, prov, gt, iid, aid);
            this.participantId = participantId;
            this.spectator = spectator;
        }
        public UUID getParticipantId() { return participantId; }
        public boolean isSpectator() { return spectator; }
    }

    public static final class ParticipantWithdrewEvent extends ActivityEvent {
        private final UUID participantId;
        private final String reason;
        public ParticipantWithdrewEvent(UUID eid, UUID cid, String prov, long gt, UUID iid, ResourceLocation aid,
                                        UUID participantId, String reason) {
            super(eid, cid, prov, gt, iid, aid);
            this.participantId = participantId;
            this.reason = reason;
        }
        public UUID getParticipantId() { return participantId; }
        public String getReason() { return reason; }
    }

    public static final class GameStartedEvent extends ActivityEvent {
        private final UUID matchId;
        private final ResourceLocation gameId;
        private final List<UUID> players;
        public GameStartedEvent(UUID eid, UUID cid, String prov, long gt, UUID iid, ResourceLocation aid,
                                UUID matchId, ResourceLocation gameId, List<UUID> players) {
            super(eid, cid, prov, gt, iid, aid);
            this.matchId = matchId;
            this.gameId = gameId;
            this.players = List.copyOf(players);
        }
        public UUID getMatchId() { return matchId; }
        public ResourceLocation getGameId() { return gameId; }
        public List<UUID> getPlayers() { return players; }
    }

    public static final class GameCompletedEvent extends ActivityEvent {
        private final UUID matchId;
        private final ResourceLocation gameId;
        private final String endReason;
        private final UUID winnerId;
        public GameCompletedEvent(UUID eid, UUID cid, String prov, long gt, UUID iid, ResourceLocation aid,
                                  UUID matchId, ResourceLocation gameId, String endReason, UUID winnerId) {
            super(eid, cid, prov, gt, iid, aid);
            this.matchId = matchId;
            this.gameId = gameId;
            this.endReason = endReason;
            this.winnerId = winnerId;
        }
        public UUID getMatchId() { return matchId; }
        public ResourceLocation getGameId() { return gameId; }
        public String getEndReason() { return endReason; }
        public UUID getWinnerId() { return winnerId; }
    }

    public static final class ActivityCompletedEvent extends ActivityEvent {
        private final List<UUID> participants;
        private final int activeTicks;
        public ActivityCompletedEvent(UUID eid, UUID cid, String prov, long gt, UUID iid, ResourceLocation aid,
                                      List<UUID> participants, int activeTicks) {
            super(eid, cid, prov, gt, iid, aid);
            this.participants = List.copyOf(participants);
            this.activeTicks = activeTicks;
        }
        public List<UUID> getParticipants() { return participants; }
        public int getActiveTicks() { return activeTicks; }
    }

    public static final class ActivityInterruptedEvent extends ActivityEvent {
        private final String reason;
        public ActivityInterruptedEvent(UUID eid, UUID cid, String prov, long gt, UUID iid, ResourceLocation aid, String reason) {
            super(eid, cid, prov, gt, iid, aid);
            this.reason = reason;
        }
        public String getReason() { return reason; }
    }

    public static final class ActivityCanceledEvent extends ActivityEvent {
        private final String reason;
        public ActivityCanceledEvent(UUID eid, UUID cid, String prov, long gt, UUID iid, ResourceLocation aid, String reason) {
            super(eid, cid, prov, gt, iid, aid);
            this.reason = reason;
        }
        public String getReason() { return reason; }
    }

    public static final class SocialConsequenceAppliedEvent extends ActivityEvent {
        private final UUID targetId;
        private final int heartDelta;
        private final double enjoyment;
        public SocialConsequenceAppliedEvent(UUID eid, UUID cid, String prov, long gt, UUID iid, ResourceLocation aid,
                                             UUID targetId, int heartDelta, double enjoyment) {
            super(eid, cid, prov, gt, iid, aid);
            this.targetId = targetId;
            this.heartDelta = heartDelta;
            this.enjoyment = enjoyment;
        }
        public UUID getTargetId() { return targetId; }
        public int getHeartDelta() { return heartDelta; }
        public double getEnjoyment() { return enjoyment; }
    }

    public static final class SignificantExperienceRecordedEvent extends ActivityEvent {
        private final List<UUID> participants;
        private final String summaryKey;
        private final double significance;
        public SignificantExperienceRecordedEvent(UUID eid, UUID cid, String prov, long gt, UUID iid, ResourceLocation aid,
                                                  List<UUID> participants, String summaryKey, double significance) {
            super(eid, cid, prov, gt, iid, aid);
            this.participants = List.copyOf(participants);
            this.summaryKey = summaryKey;
            this.significance = significance;
        }
        public List<UUID> getParticipants() { return participants; }
        public String getSummaryKey() { return summaryKey; }
        public double getSignificance() { return significance; }
    }
}
