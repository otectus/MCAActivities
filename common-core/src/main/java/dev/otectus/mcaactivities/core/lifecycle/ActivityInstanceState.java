package dev.otectus.mcaactivities.core.lifecycle;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Persistent runtime state of a single activity instance.
 */
public final class ActivityInstanceState {
    private final UUID instanceId;
    private final String definitionId;
    private final UUID organizerId;
    private final boolean autonomous;
    private final PersistencePolicy persistencePolicy;
    private final Map<UUID, ActivityParticipantRecord> participants = new LinkedHashMap<>();
    private LocationAnchorSnapshot location;
    private ActivityLifecycleState lifecycleState;
    private ActivityOutcome outcome = ActivityOutcome.NONE;
    private String interruptionReason = "";
    private final long createdTick;
    private long scheduledStartTick;
    private long startedTick = -1L;
    private long endedTick = -1L;
    private long lastActiveTick;
    private UUID gameMatchId;
    private final Map<String, String> equipmentRefs = new LinkedHashMap<>();
    private final Map<String, Double> progress = new LinkedHashMap<>();
    private boolean consequencesApplied;
    private long revision = 1L;

    public ActivityInstanceState(UUID instanceId, String definitionId, UUID organizerId,
                                 boolean autonomous, PersistencePolicy persistencePolicy,
                                 long createdTick) {
        this.instanceId = instanceId;
        this.definitionId = definitionId;
        this.organizerId = organizerId;
        this.autonomous = autonomous;
        this.persistencePolicy = persistencePolicy == null ? PersistencePolicy.TERMINATE_CLEANLY : persistencePolicy;
        this.lifecycleState = ActivityLifecycleState.DISCOVERED;
        this.createdTick = createdTick;
        this.lastActiveTick = createdTick;
    }

    public UUID getInstanceId() { return instanceId; }
    public String getDefinitionId() { return definitionId; }
    public UUID getOrganizerId() { return organizerId; }
    public boolean isAutonomous() { return autonomous; }
    public PersistencePolicy getPersistencePolicy() { return persistencePolicy; }
    public Map<UUID, ActivityParticipantRecord> getParticipants() { return Collections.unmodifiableMap(participants); }
    public ActivityParticipantRecord getParticipant(UUID id) { return participants.get(id); }
    public void putParticipant(ActivityParticipantRecord record) { participants.put(record.getParticipantId(), record); bumpRevision(); }
    public LocationAnchorSnapshot getLocation() { return location; }
    public void setLocation(LocationAnchorSnapshot location) { this.location = location; bumpRevision(); }
    public ActivityLifecycleState getLifecycleState() { return lifecycleState; }
    public void setLifecycleState(ActivityLifecycleState lifecycleState) { this.lifecycleState = lifecycleState; bumpRevision(); }
    public ActivityOutcome getOutcome() { return outcome; }
    public void setOutcome(ActivityOutcome outcome) { this.outcome = outcome; bumpRevision(); }
    public String getInterruptionReason() { return interruptionReason; }
    public void setInterruptionReason(String interruptionReason) { this.interruptionReason = interruptionReason == null ? "" : interruptionReason; }
    public long getCreatedTick() { return createdTick; }
    public long getScheduledStartTick() { return scheduledStartTick; }
    public void setScheduledStartTick(long scheduledStartTick) { this.scheduledStartTick = scheduledStartTick; bumpRevision(); }
    public long getStartedTick() { return startedTick; }
    public void setStartedTick(long startedTick) { this.startedTick = startedTick; bumpRevision(); }
    public long getEndedTick() { return endedTick; }
    public void setEndedTick(long endedTick) { this.endedTick = endedTick; }
    public long getLastActiveTick() { return lastActiveTick; }
    public void setLastActiveTick(long lastActiveTick) { this.lastActiveTick = lastActiveTick; }
    public UUID getGameMatchId() { return gameMatchId; }
    public void setGameMatchId(UUID gameMatchId) { this.gameMatchId = gameMatchId; bumpRevision(); }
    public Map<String, String> getEquipmentRefs() { return equipmentRefs; }
    public Map<String, Double> getProgress() { return progress; }
    public boolean isConsequencesApplied() { return consequencesApplied; }
    public void markConsequencesApplied() { this.consequencesApplied = true; bumpRevision(); }
    public long getRevision() { return revision; }
    public void bumpRevision() { this.revision++; }

    public int countActiveOrCommittedNonSpectators() {
        int count = 0;
        for (ActivityParticipantRecord r : participants.values()) {
            if (r.getRole().countsTowardCapacity() && r.getState().isCommitted()) {
                count++;
            }
        }
        return count;
    }

    public int countArrivedOrActiveNonSpectators() {
        int count = 0;
        for (ActivityParticipantRecord r : participants.values()) {
            if (r.getRole().countsTowardCapacity() && r.getState().isPresent()) {
                count++;
            }
        }
        return count;
    }

    public List<UUID> activePlayerIds() {
        return participants.values().stream()
                .filter(p -> !p.isNpc() && p.getState().isCommitted())
                .map(ActivityParticipantRecord::getParticipantId)
                .toList();
    }

    public List<UUID> activeNpcIds() {
        return participants.values().stream()
                .filter(p -> p.isNpc() && p.getState().isCommitted())
                .map(ActivityParticipantRecord::getParticipantId)
                .toList();
    }
}
