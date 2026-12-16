package dev.otectus.mcaactivities.compat.quests;

import dev.otectus.mcaactivities.compat.IntegrationStatusRegistry;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;
import dev.otectus.mcaactivities.core.lifecycle.ActivityInstanceState;
import dev.otectus.mcaactivities.invitation.InvitationManager;
import dev.otectus.mcaquests.api.McaQuestsApi;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.fml.ModList;

import java.util.UUID;

/**
 * Optional NeoForge 1.21.1 bridge to MCA: Quests (1.9.3-api).
 * Uses McaQuestsApi#notifyVillagerConversation; 2.0.0 NarrativeApi/SocialActivityProvider are not present in 1.9.3.
 */
public final class QuestsBridge {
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
        active = true;
        statusRegistry.record("mcaquests", "MCA: Quests",
                IntegrationStatusRegistry.Status.ACTIVE,
                "1.9.3 API conversation notify active (2.0.0 NarrativeApi not present in 1.9.3)");
    }

    public boolean isAvailable() {
        return active && ActivitiesConfig.COMMON.enableQuestsIntegration.get();
    }

    public void notifyConversationHook(ServerPlayer player, UUID npcId, String activityId) {
        if (!isAvailable() || player == null || npcId == null) return;
        try {
            Entity npc = player.serverLevel().getEntity(npcId);
            if (npc != null) {
                McaQuestsApi.notifyVillagerConversation(player, npc);
            }
        } catch (Throwable ignored) {
        }
    }

    public void publishNotableGathering(ServerLevel level, ActivityDefinitionSpec spec,
                                        ActivityInstanceState instance, double significance) {
        // NarrativeApi is absent in MCAQuests 1.9.3 on 1.21.1; notable gatherings record locally cleanly.
    }
}
