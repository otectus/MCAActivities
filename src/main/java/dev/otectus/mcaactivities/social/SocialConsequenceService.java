package dev.otectus.mcaactivities.social;

import dev.otectus.mcaactivities.activity.ActivityServices;
import dev.otectus.mcaactivities.api.McaActivitiesApi;
import dev.otectus.mcaactivities.api.event.ActivityEvents;
import dev.otectus.mcaactivities.compat.CanonicalActorIds;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;
import dev.otectus.mcaactivities.core.lifecycle.ActivityInstanceState;
import dev.otectus.mcaactivities.core.lifecycle.ActivityOutcome;
import dev.otectus.mcaactivities.core.lifecycle.InvitationRecord;
import dev.otectus.mcaactivities.core.lifecycle.NpcPreferenceProfile;
import dev.otectus.mcaactivities.core.lifecycle.SocialConsequenceCalculator;
import dev.otectus.mcaactivities.invitation.InvitationManager;
import dev.otectus.mcaactivities.persistence.ActivitiesSavedData;
import dev.otectus.mcaactivities.preference.PreferenceManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Applies bounded, idempotent relationship consequences, preference evolution,
 * memory consolidation, and lifecycle events on behalf of ActivityManager/InvitationManager.
 */
public final class SocialConsequenceService implements ActivityServices.ConsequenceSink {
    public interface SocialHook {
        boolean isConversationsRelationshipActive();
        void applyConversationsConsequence(ServerLevel level, LivingEntity npc, ServerPlayer player,
                                           ActivityDefinitionSpec spec, SocialConsequenceCalculator.SocialDelta delta);
        void publishCommunityImpact(ServerLevel level, ActivityDefinitionSpec spec, ActivityInstanceState instance,
                                    double enjoyment, double significance, boolean majorGathering);
    }

    private final ActivityEventDispatcher events;
    private final PreferenceManager preferences;
    private final ApiBackendImpl apiBackend;
    private volatile SocialHook socialHook;

    public SocialConsequenceService(ActivityEventDispatcher events,
                                    PreferenceManager preferences,
                                    ApiBackendImpl apiBackend) {
        this.events = events;
        this.preferences = preferences;
        this.apiBackend = apiBackend;
    }

    public void setSocialHook(SocialHook hook) {
        this.socialHook = hook;
    }

    @Override
    public void onActivityProposed(ServerLevel level, UUID instanceId, String activityId, UUID proposerId) {
        events.publish("proposed:" + instanceId, new ActivityEvents.ActivityProposedEvent(
                ActivityEventDispatcher.newEventId(), instanceId, "mcaactivities", level.getGameTime(),
                instanceId, ResourceLocation.parse(activityId), proposerId));
    }

    @Override
    public void onInvitationIssued(ServerLevel level, InvitationRecord inv) {
        events.publish("inv_issued:" + inv.getInvitationId(), new ActivityEvents.InvitationIssuedEvent(
                ActivityEventDispatcher.newEventId(), inv.getInvitationId(), "mcaactivities", level.getGameTime(),
                inv.getInvitationId(), ResourceLocation.parse(inv.getActivityId()),
                inv.getInvitationId(), inv.getSenderId(), List.copyOf(inv.getInvitedIds())));
    }

    @Override
    public void onInvitationAccepted(ServerLevel level, InvitationRecord inv, UUID responderId) {
        events.publish("inv_acc:" + inv.getInvitationId() + ":" + responderId,
                new ActivityEvents.InvitationAcceptedEvent(
                        ActivityEventDispatcher.newEventId(), inv.getInvitationId(), "mcaactivities", level.getGameTime(),
                        inv.getInvitationId(), ResourceLocation.parse(inv.getActivityId()),
                        inv.getInvitationId(), responderId));
    }

    @Override
    public void onInvitationDeclined(ServerLevel level, InvitationRecord inv, UUID responderId, String reasonKey) {
        events.publish("inv_dec:" + inv.getInvitationId() + ":" + responderId,
                new ActivityEvents.InvitationDeclinedEvent(
                        ActivityEventDispatcher.newEventId(), inv.getInvitationId(), "mcaactivities", level.getGameTime(),
                        inv.getInvitationId(), ResourceLocation.parse(inv.getActivityId()),
                        inv.getInvitationId(), responderId, reasonKey));
    }

    @Override
    public void onActivityScheduled(ServerLevel level, ActivityInstanceState instance) {
        events.publish("sched:" + instance.getInstanceId(),
                new ActivityEvents.ActivityScheduledEvent(
                        ActivityEventDispatcher.newEventId(), instance.getInstanceId(), "mcaactivities", level.getGameTime(),
                        instance.getInstanceId(), ResourceLocation.parse(instance.getDefinitionId()),
                        instance.getScheduledStartTick()));
    }

    @Override
    public void onParticipantArrived(ServerLevel level, ActivityInstanceState instance, UUID participantId) {
        events.publish("arr:" + instance.getInstanceId() + ":" + participantId,
                new ActivityEvents.ParticipantArrivedEvent(
                        ActivityEventDispatcher.newEventId(), instance.getInstanceId(), "mcaactivities", level.getGameTime(),
                        instance.getInstanceId(), ResourceLocation.parse(instance.getDefinitionId()), participantId));
    }

    @Override
    public void onActivityStarted(ServerLevel level, ActivityInstanceState instance) {
        events.publish("started:" + instance.getInstanceId(),
                new ActivityEvents.ActivityStartedEvent(
                        ActivityEventDispatcher.newEventId(), instance.getInstanceId(), "mcaactivities", level.getGameTime(),
                        instance.getInstanceId(), ResourceLocation.parse(instance.getDefinitionId()),
                        List.copyOf(instance.getParticipants().keySet())));
    }

    @Override
    public void onParticipantJoined(ServerLevel level, ActivityInstanceState instance, UUID participantId, boolean spectator) {
        events.publish("joined:" + instance.getInstanceId() + ":" + participantId,
                new ActivityEvents.ParticipantJoinedEvent(
                        ActivityEventDispatcher.newEventId(), instance.getInstanceId(), "mcaactivities", level.getGameTime(),
                        instance.getInstanceId(), ResourceLocation.parse(instance.getDefinitionId()),
                        participantId, spectator));
    }

    @Override
    public void onParticipantWithdrew(ServerLevel level, ActivityInstanceState instance, UUID participantId, String reason) {
        events.publish("withdrew:" + instance.getInstanceId() + ":" + participantId,
                new ActivityEvents.ParticipantWithdrewEvent(
                        ActivityEventDispatcher.newEventId(), instance.getInstanceId(), "mcaactivities", level.getGameTime(),
                        instance.getInstanceId(), ResourceLocation.parse(instance.getDefinitionId()),
                        participantId, reason));
    }

    @Override
    public void onActivityCanceled(ServerLevel level, ActivityInstanceState instance, String reason) {
        events.publish("canceled:" + instance.getInstanceId(),
                new ActivityEvents.ActivityCanceledEvent(
                        ActivityEventDispatcher.newEventId(), instance.getInstanceId(), "mcaactivities", level.getGameTime(),
                        instance.getInstanceId(), ResourceLocation.parse(instance.getDefinitionId()), reason));
    }

    @Override
    public void applyOutcomeConsequences(ServerLevel level, ActivityDefinitionSpec spec, ActivityInstanceState instance) {
        ResourceLocation actRl = ResourceLocation.parse(spec.id());
        List<UUID> participantIds = List.copyOf(instance.getParticipants().keySet());
        int activeTicks = computeActiveTicks(instance, level.getGameTime());

        if (instance.getOutcome() == ActivityOutcome.INTERRUPTED) {
            events.publish("interrupted:" + instance.getInstanceId(),
                    new ActivityEvents.ActivityInterruptedEvent(
                            ActivityEventDispatcher.newEventId(), instance.getInstanceId(), "mcaactivities", level.getGameTime(),
                            instance.getInstanceId(), actRl, instance.getInterruptionReason()));
        } else if (instance.getOutcome() == ActivityOutcome.COMPLETED) {
            events.publish("completed:" + instance.getInstanceId(),
                    new ActivityEvents.ActivityCompletedEvent(
                            ActivityEventDispatcher.newEventId(), instance.getInstanceId(), "mcaactivities", level.getGameTime(),
                            instance.getInstanceId(), actRl, participantIds, activeTicks));
        }

        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        if (!data.markConsequenceApplied(instance.getInstanceId())) {
            return;
        }

        List<ServerPlayer> players = new ArrayList<>();
        List<LivingEntity> npcs = new ArrayList<>();
        for (UUID id : participantIds) {
            ServerPlayer sp = level.getServer().getPlayerList().getPlayer(id);
            if (sp != null) {
                players.add(sp);
                continue;
            }
            Entity ent = level.getEntity(id);
            if (ent instanceof LivingEntity le && McaCompat.isMcaVillager(le)) {
                npcs.add(le);
            }
        }

        double mult = ActivitiesConfig.COMMON.relationshipEffectMultiplier.get();
        int maxDaily = ActivitiesConfig.COMMON.maxDailyRewardedSessionsPerPair.get();
        double memThreshold = ActivitiesConfig.COMMON.memorySignificanceThreshold.get();
        long worldDay = level.getDayTime() / 24000L;
        boolean weatherOk = spec.weatherRequirement().matches(level.isRaining(), level.isThundering(),
                instance.getLocation() == null || !level.canSeeSky(
                        new net.minecraft.core.BlockPos(instance.getLocation().x(), instance.getLocation().y() + 1, instance.getLocation().z())));
        boolean danger = isDangerInterruptionReason(instance.getInterruptionReason());
        boolean fairGame = instance.getGameMatchId() != null && activeTicks >= 40;
        long now = level.getGameTime();
        long pairCooldownTicks = ActivitiesConfig.COMMON.pairActivityCooldownTicks.get();

        double maxEnjoyment = 0.0;
        double maxSig = 0.0;
        List<UUID> playerIds = players.stream().map(ServerPlayer::getUUID).toList();

        for (LivingEntity npc : npcs) {
            UUID canonicalNpcId = CanonicalActorIds.of(npc);
            NpcPreferenceProfile profile = preferences.getOrCreate(level, npc);
            double npcAvgEnjoyment = 0.5;
            if (players.isEmpty()) {
                // Autonomous NPC-only gathering still gently shapes preferences without inflating player affection
                SocialConsequenceCalculator.SocialDelta d = SocialConsequenceCalculator.compute(
                        new SocialConsequenceCalculator.OutcomeInput(spec, instance.getOutcome(), activeTicks,
                                0, 0, profile, weatherOk, danger, fairGame));
                npcAvgEnjoyment = d.enjoyment();
                maxEnjoyment = Math.max(maxEnjoyment, d.enjoyment());
                maxSig = Math.max(maxSig, d.significanceScore());
            } else {
                for (ServerPlayer player : players) {
                    String pairDayKey = canonicalNpcId + ":" + player.getUUID() + ":d" + worldDay;
                    int priorToday = data.pairDailyCounts().getOrDefault(pairDayKey, 0);
                    int hearts = McaCompat.getHearts(npc, player);
                    SocialConsequenceCalculator.SocialDelta delta = SocialConsequenceCalculator.compute(
                            new SocialConsequenceCalculator.OutcomeInput(spec, instance.getOutcome(),
                                    activeTicks, priorToday, hearts, profile, weatherOk, danger, fairGame));

                    if (priorToday < maxDaily && (delta.mcaHeartDelta() > 0 || delta.mcaMoodDelta() > 0)) {
                        int scaledHearts = (int) Math.round(delta.mcaHeartDelta() * mult);
                        McaCompat.addHeartsAndMoodQuietly(npc, player, scaledHearts, delta.mcaMoodDelta());
                        data.pairDailyCounts().put(pairDayKey, priorToday + 1);

                        if (socialHook != null && socialHook.isConversationsRelationshipActive()) {
                            socialHook.applyConversationsConsequence(level, npc, player, spec, delta);
                        }
                        events.publish("social:" + instance.getInstanceId() + ":" + canonicalNpcId + ":" + player.getUUID(),
                                new ActivityEvents.SocialConsequenceAppliedEvent(
                                        ActivityEventDispatcher.newEventId(), instance.getInstanceId(),
                                        "mcaactivities", now, instance.getInstanceId(),
                                        actRl, canonicalNpcId, scaledHearts, delta.enjoyment()));
                    }

                    if (instance.getOutcome() == ActivityOutcome.COMPLETED && pairCooldownTicks > 0L) {
                        data.pairCooldowns().put(
                                InvitationManager.pairKey(canonicalNpcId, player.getUUID()) + ":" + spec.id(),
                                now + pairCooldownTicks);
                    }

                    if (delta.qualifiesForMemory() && delta.significanceScore() >= memThreshold) {
                        McaCompat.remember(npc, "mcaactivities:" + spec.id(), 48000L);
                        for (McaActivitiesApi.MemorySink sink : apiBackend.memorySinks()) {
                            try {
                                sink.recordSharedExperience(level, canonicalNpcId, Optional.of(player.getUUID()),
                                        actRl, spec.titleKey(), delta.significanceScore(), delta.shouldConsolidateRecurring());
                            } catch (Throwable ignored) {
                            }
                        }
                    }

                    npcAvgEnjoyment = delta.enjoyment();
                    maxEnjoyment = Math.max(maxEnjoyment, delta.enjoyment());
                    maxSig = Math.max(maxSig, delta.significanceScore());
                }
            }
            if (instance.getOutcome() == ActivityOutcome.COMPLETED || activeTicks >= spec.minMeaningfulTicks()) {
                preferences.recordExperienceAndDiscover(level, npc, playerIds, spec, npcAvgEnjoyment);
            }
        }

        if (!players.isEmpty() && !npcs.isEmpty() && maxSig >= memThreshold
                && (instance.getOutcome() == ActivityOutcome.COMPLETED || activeTicks >= spec.minMeaningfulTicks())) {
            String summaryKey = spec.titleKey();
            data.addExperience(new ActivitiesSavedData.StandaloneExperienceRecord(
                    UUID.randomUUID(), spec.id(), participantIds, summaryKey,
                    maxSig, worldDay, level.getGameTime(), 1));
            events.publish("exp:" + instance.getInstanceId(),
                    new ActivityEvents.SignificantExperienceRecordedEvent(
                            ActivityEventDispatcher.newEventId(), instance.getInstanceId(), "mcaactivities", level.getGameTime(),
                            instance.getInstanceId(), actRl, participantIds, summaryKey, maxSig));
        }

        var outcomeView = new McaActivitiesApi.ActivityOutcomeView(
                instance.getInstanceId(), actRl, instance.getOutcome().name(), participantIds,
                activeTicks, maxEnjoyment, maxSig,
                instance.getGameMatchId() == null ? "" : instance.getGameMatchId().toString(),
                level.getGameTime());

        for (McaActivitiesApi.SocialConsequenceHandler h : apiBackend.consequenceHandlers()) {
            try {
                h.onOutcomeApplied(level, outcomeView);
            } catch (Throwable ignored) {
            }
        }

        if (socialHook != null) {
            boolean majorGathering = participantIds.size() >= 3 && maxSig >= 0.70;
            socialHook.publishCommunityImpact(level, spec, instance, maxEnjoyment, maxSig, majorGathering);
        }
        data.setDirty();
    }

    /** Danger/emergency/crime interruption reasons exempt from negative social penalties (MA-018). */
    public static boolean isDangerInterruptionReason(String reason) {
        if (reason == null || reason.isBlank()) return false;
        return "danger_nearby".equals(reason)
                || "attacked".equals(reason)
                || "hostile_threat_nearby".equals(reason)
                || "emergency_condition".equals(reason)
                || "crime_incident_nearby".equals(reason)
                || "external_preemption".equals(reason);
    }

    private static int computeActiveTicks(ActivityInstanceState instance, long now) {
        if (instance.getStartedTick() < 0L) {
            return 0;
        }
        long end = instance.getEndedTick() >= instance.getStartedTick() ? instance.getEndedTick() : now;
        return (int) Math.max(0L, end - instance.getStartedTick());
    }
}
