package dev.otectus.mcaactivities.compat.quests;

import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.compat.IntegrationStatusRegistry;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;
import dev.otectus.mcaactivities.core.lifecycle.ActivityInstanceState;
import dev.otectus.mcaactivities.core.lifecycle.InvitationRecord;
import dev.otectus.mcaactivities.invitation.InvitationManager;
import dev.otectus.mcaquests.api.McaQuestsApi;
import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import dev.otectus.mcaquests.api.integration.SocialActivityProvider;
import dev.otectus.mcaquests.api.narrative.NarrativeApi;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Optional bridge to MCA: Quests (2.0.0-api) exposing invitations without converting
 * casual recreation into quests, and publishing genuinely notable community gatherings.
 */
public final class QuestsBridge {
    private static final ResourceLocation SOCIAL_GATHERING_EVENT =
            new ResourceLocation(McaActivitiesMod.MOD_ID, "social_gathering");

    private boolean active;

    public void init(IntegrationStatusRegistry statusRegistry, InvitationManager invitations) {
        if (!ModList.get().isLoaded("mcaquests")) {
            statusRegistry.record("mcaquests", "MCA: Quests",
                    IntegrationStatusRegistry.Status.NOT_INSTALLED, "Standalone mode active");
            return;
        }
        if (!ActivitiesConfig.COMMON.enableQuestsIntegration.get()) {
            statusRegistry.record("mcaquests", "MCA: Quests",
                    IntegrationStatusRegistry.Status.DISABLED_BY_CONFIG, "Disabled in config");
            return;
        }
        try {
            IntegrationContracts.registerSocialActivityProvider(new SocialActivityProvider() {
                @Override
                public String providerId() {
                    return McaActivitiesMod.MOD_ID;
                }

                @Override
                public List<ActivityInvitation> activeInvitationsFor(ServerPlayer player) {
                    if (player == null || !isAvailable()) return List.of();
                    List<ActivityInvitation> list = new ArrayList<>();
                    for (InvitationRecord r : invitations.openInvitationsFor(player.getServer(), player.getUUID())) {
                        list.add(new ActivityInvitation(
                                r.getInvitationId(),
                                r.getActivityId(),
                                new ResourceLocation(r.getActivityId()),
                                r.getSenderId(),
                                r.getScheduledTick(),
                                true));
                    }
                    return list;
                }

                @Override
                public boolean scheduleInvitation(ServerPlayer player, UUID npcUuid, String activityId, long scheduledTick) {
                    return false; // External quests propose via MCA: Activities' invitation API rather than bypassing validation
                }
            });

            NarrativeApi.registerEventType(SOCIAL_GATHERING_EVENT, 35, "community", 12000L, 48000L, false);
            active = true;
            statusRegistry.record("mcaquests", "MCA: Quests",
                    IntegrationStatusRegistry.Status.ACTIVE, "SocialActivityProvider & NarrativeApi bound");
        } catch (Throwable t) {
            active = false;
            statusRegistry.record("mcaquests", "MCA: Quests",
                    IntegrationStatusRegistry.Status.ERROR, t.getClass().getSimpleName());
        }
    }

    public boolean isAvailable() {
        return active && ActivitiesConfig.COMMON.enableQuestsIntegration.get();
    }

    public void notifyConversationHook(ServerPlayer player, UUID npcId, String activityId) {
        if (!isAvailable() || player == null || npcId == null) return;
        try {
            NarrativeApi.notifyConversationTopic(player, npcId, "activity:" + activityId);
        } catch (Throwable ignored) {
        }
    }

    public void publishNotableGathering(ServerLevel level, ActivityDefinitionSpec spec,
                                        ActivityInstanceState instance, double significance) {
        if (!isAvailable() || level == null || significance < 0.72) return;
        try {
            MinecraftServer server = level.getServer();
            BlockPos pos = instance.getLocation() == null ? BlockPos.ZERO
                    : new BlockPos(instance.getLocation().x(), instance.getLocation().y(), instance.getLocation().z());
            List<UUID> subjects = new ArrayList<>(instance.getParticipants().keySet());
            NarrativeApi.publishEvent(
                    server,
                    SOCIAL_GATHERING_EVENT,
                    spec.id(),
                    true,
                    level.dimension().location(),
                    OptionalInt.empty(),
                    pos,
                    subjects,
                    List.of(),
                    Map.of("activity", spec.id(), "instance", instance.getInstanceId().toString()),
                    instance.getInstanceId(),
                    instance.getInstanceId(),
                    "mcaactivities:" + instance.getInstanceId());
        } catch (Throwable ignored) {
        }
    }
}
