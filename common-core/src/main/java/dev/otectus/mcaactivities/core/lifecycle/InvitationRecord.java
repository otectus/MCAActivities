package dev.otectus.mcaactivities.core.lifecycle;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Persistent invitation record bridging discovery, acceptance, scheduling, and expiration.
 */
public final class InvitationRecord {
    private final UUID invitationId;
    private final String activityId;
    private final UUID senderId;
    private final boolean senderIsNpc;
    private final String senderName;
    private final Set<UUID> invitedIds = new LinkedHashSet<>();
    private final Set<UUID> acceptedIds = new LinkedHashSet<>();
    private final Set<UUID> declinedIds = new LinkedHashSet<>();
    private LocationAnchorSnapshot proposedLocation;
    private final long createdTick;
    private long scheduledTick;
    private long expiresTick;
    private boolean immediate;
    private boolean reminderSent;
    private InvitationState state = InvitationState.PENDING;
    private String alternativeActivityId = "";
    private String responseReasonKey = "";
    private String ownerModId = "mcaactivities";
    private long revision = 1L;

    public InvitationRecord(UUID invitationId, String activityId, UUID senderId, boolean senderIsNpc,
                            String senderName, long createdTick, long scheduledTick, long expiresTick,
                            boolean immediate) {
        this.invitationId = invitationId;
        this.activityId = activityId;
        this.senderId = senderId;
        this.senderIsNpc = senderIsNpc;
        this.senderName = senderName == null ? "Someone" : senderName;
        this.createdTick = createdTick;
        this.scheduledTick = scheduledTick;
        this.expiresTick = expiresTick;
        this.immediate = immediate;
    }

    public UUID getInvitationId() { return invitationId; }
    public String getActivityId() { return activityId; }
    public UUID getSenderId() { return senderId; }
    public boolean isSenderIsNpc() { return senderIsNpc; }
    public String getSenderName() { return senderName; }
    public Set<UUID> getInvitedIds() { return invitedIds; }
    public Set<UUID> getAcceptedIds() { return acceptedIds; }
    public Set<UUID> getDeclinedIds() { return declinedIds; }
    public LocationAnchorSnapshot getProposedLocation() { return proposedLocation; }
    public void setProposedLocation(LocationAnchorSnapshot proposedLocation) { this.proposedLocation = proposedLocation; revision++; }
    public long getCreatedTick() { return createdTick; }
    public long getScheduledTick() { return scheduledTick; }
    public void setScheduledTick(long scheduledTick) { this.scheduledTick = scheduledTick; revision++; }
    public long getExpiresTick() { return expiresTick; }
    public void setExpiresTick(long expiresTick) { this.expiresTick = expiresTick; revision++; }
    public boolean isImmediate() { return immediate; }
    public void setImmediate(boolean immediate) { this.immediate = immediate; revision++; }
    public boolean isReminderSent() { return reminderSent; }
    public void setReminderSent(boolean reminderSent) { this.reminderSent = reminderSent; }
    public InvitationState getState() { return state; }
    public void setState(InvitationState state) { this.state = state; revision++; }
    public String getAlternativeActivityId() { return alternativeActivityId; }
    public void setAlternativeActivityId(String alternativeActivityId) { this.alternativeActivityId = alternativeActivityId == null ? "" : alternativeActivityId; }
    public String getResponseReasonKey() { return responseReasonKey; }
    public void setResponseReasonKey(String responseReasonKey) { this.responseReasonKey = responseReasonKey == null ? "" : responseReasonKey; }
    public String getOwnerModId() { return ownerModId; }
    public void setOwnerModId(String ownerModId) { this.ownerModId = ownerModId == null ? "mcaactivities" : ownerModId; }
    public long getRevision() { return revision; }
}
