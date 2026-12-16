package dev.otectus.mcaactivities.core.lifecycle;

import java.util.UUID;

public final class ActivityParticipantRecord {
    private final UUID participantId;
    private final boolean npc;
    private final String displayName;
    private ParticipantRole role;
    private ParticipantState state;
    private long joinedTick;
    private int activeTicks;
    private double contribution;
    private int assignedSeatIndex = -1;

    public ActivityParticipantRecord(UUID participantId, boolean npc, String displayName,
                                     ParticipantRole role, ParticipantState state, long joinedTick) {
        this.participantId = participantId;
        this.npc = npc;
        this.displayName = displayName == null ? "Unknown" : displayName;
        this.role = role;
        this.state = state;
        this.joinedTick = joinedTick;
    }

    public UUID getParticipantId() { return participantId; }
    public boolean isNpc() { return npc; }
    public String getDisplayName() { return displayName; }
    public ParticipantRole getRole() { return role; }
    public void setRole(ParticipantRole role) { this.role = role; }
    public ParticipantState getState() { return state; }
    public void setState(ParticipantState state) { this.state = state; }
    public long getJoinedTick() { return joinedTick; }
    public void setJoinedTick(long joinedTick) { this.joinedTick = joinedTick; }
    public int getActiveTicks() { return activeTicks; }
    public void addActiveTicks(int ticks) { this.activeTicks = Math.max(0, this.activeTicks + ticks); }
    public void setActiveTicks(int activeTicks) { this.activeTicks = Math.max(0, activeTicks); }
    public double getContribution() { return contribution; }
    public void addContribution(double delta) { this.contribution = Math.max(0.0, this.contribution + delta); }
    public int getAssignedSeatIndex() { return assignedSeatIndex; }
    public void setAssignedSeatIndex(int assignedSeatIndex) { this.assignedSeatIndex = assignedSeatIndex; }
}
