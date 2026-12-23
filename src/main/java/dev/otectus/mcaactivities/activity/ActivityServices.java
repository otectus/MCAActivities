package dev.otectus.mcaactivities.activity;

import dev.otectus.mcaactivities.core.datapack.DialogueSelector;
import dev.otectus.mcaactivities.core.datapack.StoryEntry;
import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;
import dev.otectus.mcaactivities.core.lifecycle.ActivityInstanceState;
import dev.otectus.mcaactivities.core.lifecycle.InvitationRecord;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Clean modular service contracts linking ActivityManager/InvitationManager with
 * Tabletop games, social consequences, datapacks, and companion integrations.
 */
public final class ActivityServices {
    private ActivityServices() {}

    /**
     * Authoritative configuration for launching a tabletop match from an activity or board challenge.
     */
    public record TabletopMatchLaunchOptions(
            String sidePreference,
            String difficultyOverride,
            boolean useExistingBoardPosition,
            boolean resetBoardBeforeStart,
            boolean practiceMatch,
            boolean pairClock,
            BlockPos clockPos
    ) {
        public static final TabletopMatchLaunchOptions DEFAULT =
                new TabletopMatchLaunchOptions("FIRST", "", false, true, false, false, null);
    }

    public interface ConsequenceSink {
        void onActivityProposed(ServerLevel level, UUID instanceId, String activityId, UUID proposerId);
        void onInvitationIssued(ServerLevel level, InvitationRecord inv);
        void onInvitationAccepted(ServerLevel level, InvitationRecord inv, UUID responderId);
        void onInvitationDeclined(ServerLevel level, InvitationRecord inv, UUID responderId, String reasonKey);
        void onActivityScheduled(ServerLevel level, ActivityInstanceState instance);
        void onParticipantArrived(ServerLevel level, ActivityInstanceState instance, UUID participantId);
        void onActivityStarted(ServerLevel level, ActivityInstanceState instance);
        void onParticipantJoined(ServerLevel level, ActivityInstanceState instance, UUID participantId, boolean spectator);
        void onParticipantWithdrew(ServerLevel level, ActivityInstanceState instance, UUID participantId, String reason);
        void onActivityCanceled(ServerLevel level, ActivityInstanceState instance, String reason);
        void applyOutcomeConsequences(ServerLevel level, ActivityDefinitionSpec spec, ActivityInstanceState instance);
    }

    public interface GameStarter {
        Optional<UUID> startMatchForActivity(ServerLevel level, ActivityDefinitionSpec spec,
                                             ActivityInstanceState instance, BlockPos boardPos);

        default Optional<UUID> startMatchForActivity(ServerLevel level, ActivityDefinitionSpec spec,
                                                     ActivityInstanceState instance, BlockPos boardPos,
                                                     TabletopMatchLaunchOptions options) {
            return startMatchForActivity(level, spec, instance, boardPos);
        }

        void onBoardBrokenOrRemoved(ServerLevel level, BlockPos pos, UUID matchId);

        void abandonMatchForActivity(ServerLevel level, UUID matchId, String reason);

        default void onChunkUnloaded(ServerLevel level, int chunkX, int chunkZ) {}

        default void onActivityAssembled(ServerLevel level, UUID matchId) {}

        default java.util.Set<UUID> activeRematchMatchIds() { return java.util.Set.of(); }
    }

    public interface EcosystemView {
        boolean isInActiveConversation(UUID entityId);
        boolean isInDangerOrRestrained(ServerLevel level, UUID entityId);
        boolean isBusyInExternalSystem(ServerLevel level, LivingEntity npc);
        Optional<String> externalBusyReason(ServerLevel level, LivingEntity npc);
        boolean isSettlementInCrisis(ServerLevel level, BlockPos pos);
        List<StoryEntry> getStories();
        DialogueSelector getDialogueSelector();
        boolean hasHistoricalMemory(ServerLevel level, UUID npcId, UUID playerId);
        void registerActivityQuestHook(MinecraftServer server, ServerPlayer player, ResourceLocation activityId, UUID npcId);
        boolean isQuestIntegrationActive();
        default boolean maySocialize(LivingEntity npc, ServerPlayer player) { return true; }
        default boolean isNpcEligibleForActivity(ServerLevel level, LivingEntity npc, ServerPlayer player) { return true; }
    }
}
