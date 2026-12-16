package dev.otectus.mcaactivities.compat.conversations;

import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.compat.IntegrationStatusRegistry;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;
import dev.otectus.mcaactivities.core.lifecycle.SocialConsequenceCalculator;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Purely reflective integration bridge to MCA: Conversations (which has no separate -api.jar).
 * Preserves Conversations ownership over active dialogue, dispositions, and personal history.
 */
public final class ConversationsBridge {
    private boolean initialized;
    private boolean available;

    private Method presenceOfVillager;
    private Method attentionHoldsMovement;
    private Method dispositionsApply;
    private Method historyRecordPlayed;
    private Method historyRecordContact;
    private Method historyPair;
    private Class<?> dispAxisEnum;
    private Constructor<?> dispApplyCtor;
    private Object axisWarmth;
    private Object axisTrust;
    private Object axisFamiliarity;

    public void init(IntegrationStatusRegistry statusRegistry) {
        if (!ModList.get().isLoaded("mcaconversations")) {
            statusRegistry.record("mcaconversations", "MCA: Conversations",
                    IntegrationStatusRegistry.Status.NOT_INSTALLED, "Standalone mode active");
            return;
        }
        if (!ActivitiesConfig.COMMON.enableConversationsIntegration.get()) {
            statusRegistry.record("mcaconversations", "MCA: Conversations",
                    IntegrationStatusRegistry.Status.DISABLED_BY_CONFIG, "Disabled in config");
            return;
        }
        try {
            Class<?> presenceCls = Class.forName("dev.otectus.mcaconversations.conversation.ConversationPresence");
            presenceOfVillager = presenceCls.getMethod("ofVillager", UUID.class);

            Class<?> attnCls = Class.forName("dev.otectus.mcaconversations.chat.VillagerAttention");
            attentionHoldsMovement = attnCls.getMethod("holdsMovement", UUID.class);

            dispAxisEnum = Class.forName("dev.otectus.mcaconversations.disposition.DispositionAxis");
            Class<?> dispApplyCls = Class.forName("dev.otectus.mcaconversations.disposition.DispositionApply");
            dispApplyCtor = dispApplyCls.getConstructor(String.class, Map.class);
            axisWarmth = Enum.valueOf(dispAxisEnum.asSubclass(Enum.class), "WARMTH");
            axisTrust = Enum.valueOf(dispAxisEnum.asSubclass(Enum.class), "TRUST");
            axisFamiliarity = Enum.valueOf(dispAxisEnum.asSubclass(Enum.class), "FAMILIARITY");

            Class<?> dispCls = Class.forName("dev.otectus.mcaconversations.disposition.Dispositions");
            dispositionsApply = dispCls.getMethod("apply", Entity.class, ServerPlayer.class, dispApplyCls);

            Class<?> histCls = Class.forName("dev.otectus.mcaconversations.history.History");
            historyRecordPlayed = histCls.getMethod("recordPlayed",
                    Entity.class, ServerPlayer.class, String.class, String.class, String.class, String.class, long.class);
            historyRecordContact = histCls.getMethod("recordContact", Entity.class, ServerPlayer.class, boolean.class);
            historyPair = histCls.getMethod("pair", Entity.class, ServerPlayer.class);

            available = true;
            initialized = true;
            statusRegistry.record("mcaconversations", "MCA: Conversations",
                    IntegrationStatusRegistry.Status.ACTIVE, "Reflective presence, disposition & history bridge active");
        } catch (Throwable t) {
            available = false;
            initialized = true;
            statusRegistry.record("mcaconversations", "MCA: Conversations",
                    IntegrationStatusRegistry.Status.ERROR, t.getClass().getSimpleName() + ": " + t.getMessage());
            McaActivitiesMod.LOGGER.warn("Failed to bind MCA: Conversations reflectively; continuing standalone", t);
        }
    }

    public boolean isAvailable() {
        return initialized && available && ActivitiesConfig.COMMON.enableConversationsIntegration.get();
    }

    public boolean isInActiveConversation(UUID entityId) {
        if (!isAvailable() || entityId == null) return false;
        try {
            Object opt = presenceOfVillager.invoke(null, entityId);
            if (opt instanceof Optional<?> o && o.isPresent()) {
                return true;
            }
            Object holds = attentionHoldsMovement.invoke(null, entityId);
            return Boolean.TRUE.equals(holds);
        } catch (Throwable ignored) {
            return false;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public void applySharedExperience(ServerLevel level, LivingEntity npc, ServerPlayer player,
                                      ActivityDefinitionSpec spec, SocialConsequenceCalculator.SocialDelta delta) {
        if (!isAvailable() || npc == null || player == null) return;
        try {
            long today = level.getDayTime() / 24000L;
            String shortId = spec.id().contains(":") ? spec.id().substring(spec.id().indexOf(':') + 1) : spec.id();

            Map rawMap = new EnumMap((Class) dispAxisEnum);
            if (delta.conversationsWarmthDelta() > 0) rawMap.put(axisWarmth, Math.min(10, delta.conversationsWarmthDelta()));
            if (delta.conversationsTrustDelta() > 0) rawMap.put(axisTrust, Math.min(10, delta.conversationsTrustDelta()));
            if (delta.conversationsFamiliarityDelta() > 0) rawMap.put(axisFamiliarity, Math.min(10, delta.conversationsFamiliarityDelta()));
            if (!rawMap.isEmpty()) {
                Object directive = dispApplyCtor.newInstance("activities." + shortId, Map.copyOf(rawMap));
                dispositionsApply.invoke(null, npc, player, directive);
            }

            historyRecordContact.invoke(null, npc, player, false);
            historyRecordPlayed.invoke(null, npc, player,
                    "mcaactivities:" + shortId, shortId, "shared_activity", spec.id(), today);
        } catch (Throwable ignored) {
        }
    }

    public boolean hasHistoricalInteraction(ServerLevel level, LivingEntity npc, ServerPlayer player) {
        if (!isAvailable() || npc == null || player == null) return false;
        try {
            Object opt = historyPair.invoke(null, npc, player);
            return opt instanceof Optional<?> o && o.isPresent();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public Set<String> inferInterestsFromContext(LivingEntity npc) {
        return new LinkedHashSet<>();
    }
}
