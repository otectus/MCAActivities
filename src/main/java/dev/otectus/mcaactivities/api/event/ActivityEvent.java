package dev.otectus.mcaactivities.api.event;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.Event;

import java.util.UUID;

/**
 * Base Forge event for all MCA: Activities lifecycle, invitation, game, and consequence notifications.
 */
public abstract class ActivityEvent extends Event {
    private final UUID eventId;
    private final UUID correlationId;
    private final String provenance;
    private final long gameTime;
    private final UUID instanceId;
    private final ResourceLocation activityId;

    protected ActivityEvent(UUID eventId, UUID correlationId, String provenance, long gameTime,
                            UUID instanceId, ResourceLocation activityId) {
        this.eventId = eventId;
        this.correlationId = correlationId;
        this.provenance = provenance == null ? "mcaactivities" : provenance;
        this.gameTime = gameTime;
        this.instanceId = instanceId;
        this.activityId = activityId;
    }

    public UUID getEventId() { return eventId; }
    public UUID getCorrelationId() { return correlationId; }
    public String getProvenance() { return provenance; }
    public long getGameTime() { return gameTime; }
    public UUID getInstanceId() { return instanceId; }
    public ResourceLocation getActivityId() { return activityId; }
}
