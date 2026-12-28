package dev.otectus.mcaactivities.compat;

import dev.otectus.mcaactivities.api.FutureContracts;
import dev.otectus.mcaactivities.compat.conversations.ConversationsBridge;
import dev.otectus.mcaactivities.compat.crime.CrimeBridge;
import dev.otectus.mcaactivities.compat.kingdoms.KingdomsBridge;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.compat.quests.QuestsBridge;
import dev.otectus.mcaactivities.compat.reputation.ReputationBridge;
import dev.otectus.mcaactivities.compat.runecraft.RunecraftBridges;
import dev.otectus.mcaactivities.compat.tabletopcraft.TableTopCraftBoardBridge;
import dev.otectus.mcaactivities.compat.townstead.TownsteadBridge;
import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;
import dev.otectus.mcaactivities.core.lifecycle.ActivityInstanceState;
import dev.otectus.mcaactivities.core.lifecycle.SocialConsequenceCalculator;
import dev.otectus.mcaactivities.invitation.InvitationManager;
import dev.otectus.mcaactivities.location.LocationDiscoveryService;
import dev.otectus.mcaactivities.preference.PreferenceManager;
import dev.otectus.mcaactivities.social.ApiBackendImpl;
import dev.otectus.mcaactivities.social.SocialConsequenceService;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Quarantine hub guaranteeing optional companion bridges are instantiated and linked
 * ONLY when their corresponding mod is present, preventing NoClassDefFoundError in standalone environments.
 */
public final class CompatHub implements SocialConsequenceService.SocialHook, PreferenceManager.ContextSupplement {
    public record BuildingContext(String type, String family, BlockPos center, BlockPos min, BlockPos max, boolean complete) {}
    public record SettlementBoundsBox(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, int margin) {
        public boolean contains(BlockPos pos, int extraMargin) {
            if (pos == null) return false;
            int m = Math.max(0, margin) + Math.max(0, extraMargin);
            return pos.getX() >= minX - m && pos.getX() <= maxX + m
                    && pos.getZ() >= minZ - m && pos.getZ() <= maxZ + m
                    && pos.getY() >= minY - Math.max(12, m) && pos.getY() <= maxY + Math.max(12, m);
        }
    }

    private final IntegrationStatusRegistry statuses;
    private final TableTopCraftBoardBridge ttcBridge;
    private final ConversationsBridge conversationsBridge = new ConversationsBridge();
    private final RunecraftBridges runecraftBridges = new RunecraftBridges();

    // Isolated gate delegates whose classes reference compileOnly sibling APIs.
    private QuestsGate questsGate;
    private ReputationGate reputationGate;
    private CrimeGate crimeGate;
    private KingdomsGate kingdomsGate;
    private TownsteadGate townsteadGate;

    // Purely reflective optional gate for MCA: Mob Compatibility (zero compile/static dependency).
    private volatile boolean mobCompatResolved;
    private volatile Method mobCompatMaySocialize;

    public CompatHub(IntegrationStatusRegistry statuses, TableTopCraftBoardBridge ttcBridge) {
        this.statuses = statuses;
        this.ttcBridge = ttcBridge;
    }

    public void init(LocationDiscoveryService locations,
                     InvitationManager invitations,
                     java.util.function.Consumer<ServerPlayer> onCrimeWitnessed) {
        statuses.clear();

        if (McaCompat.isMcaAvailable()) {
            statuses.record("mca", "MCA Reborn", IntegrationStatusRegistry.Status.ACTIVE, "Reflective handle binding active");
        } else {
            statuses.record("mca", "MCA Reborn", ModList.get().isLoaded("mca")
                    ? IntegrationStatusRegistry.Status.ERROR : IntegrationStatusRegistry.Status.NOT_INSTALLED,
                    "Villager entity features reduced");
        }

        if (!ttcBridge.isModInstalled()) {
            statuses.record("table_top_craft", "Table Top Craft",
                    IntegrationStatusRegistry.Status.NOT_INSTALLED, "Using native boards and UI");
        } else if (!ttcBridge.isConfigEnabled()) {
            statuses.record("table_top_craft", "Table Top Craft",
                    IntegrationStatusRegistry.Status.DISABLED_BY_CONFIG, ttcBridge.diagnosticSummary());
        } else if (ttcBridge.isAvailable()) {
            var chessCap = ttcBridge.capabilityFor(new ResourceLocation("mcaactivities", "chess"));
            var c4Cap = ttcBridge.capabilityFor(new ResourceLocation("mcaactivities", "connect_four"));
            var tttCap = ttcBridge.capabilityFor(new ResourceLocation("mcaactivities", "tic_tac_toe"));
            boolean allOperational = chessCap == dev.otectus.mcaactivities.api.TabletopBoardBridge.CapabilityState.OPERATIONAL
                    && c4Cap == dev.otectus.mcaactivities.api.TabletopBoardBridge.CapabilityState.OPERATIONAL
                    && tttCap == dev.otectus.mcaactivities.api.TabletopBoardBridge.CapabilityState.OPERATIONAL;
            statuses.record("table_top_craft", "Table Top Craft",
                    allOperational ? IntegrationStatusRegistry.Status.ACTIVE : IntegrationStatusRegistry.Status.UNAVAILABLE_API,
                    ttcBridge.diagnosticSummary());
        } else {
            statuses.record("table_top_craft", "Table Top Craft",
                    IntegrationStatusRegistry.Status.ERROR, ttcBridge.diagnosticSummary());
        }

        conversationsBridge.init(statuses);
        runecraftBridges.init(statuses);

        if (ModList.get().isLoaded("mcaquests")) {
            questsGate = new QuestsGate(statuses, invitations);
        } else {
            statuses.record("mcaquests", "MCA: Quests", IntegrationStatusRegistry.Status.NOT_INSTALLED, "Standalone mode active");
        }

        if (ModList.get().isLoaded("mcareputation")) {
            reputationGate = new ReputationGate(statuses);
        } else {
            statuses.record("mcareputation", "MCA: Reputation", IntegrationStatusRegistry.Status.NOT_INSTALLED, "Standalone mode active");
        }

        if (ModList.get().isLoaded("mcacrime")) {
            crimeGate = new CrimeGate(statuses, onCrimeWitnessed);
        } else {
            statuses.record("mcacrime", "MCA: Crime", IntegrationStatusRegistry.Status.NOT_INSTALLED, "Standalone mode active");
        }

        if (ModList.get().isLoaded("mcakingdoms")) {
            kingdomsGate = new KingdomsGate(statuses);
        } else {
            statuses.record("mcakingdoms", "MCA: Kingdoms", IntegrationStatusRegistry.Status.NOT_INSTALLED, "Standalone mode active");
        }

        if (ModList.get().isLoaded("townstead")) {
            townsteadGate = new TownsteadGate(statuses, locations);
        } else {
            statuses.record("townstead", "Townstead", IntegrationStatusRegistry.Status.NOT_INSTALLED, "Standalone mode active");
        }
    }

    public boolean isInActiveConversation(UUID entityId) {
        return conversationsBridge.isInActiveConversation(entityId);
    }

    public boolean isRestrainedOrDetained(ServerLevel level, UUID entityId) {
        return crimeGate != null && crimeGate.isRestrained(level.getServer(), entityId);
    }

    public boolean isBlockLockedByCrime(ServerLevel level, BlockPos pos) {
        return crimeGate != null && crimeGate.isBlockLocked(level, pos);
    }

    public boolean blocksAutomatedTransferByCrime(ServerLevel level, BlockPos pos, boolean extract) {
        return crimeGate != null && crimeGate.blocksAutomatedTransfer(level, pos, extract);
    }

    /**
     * Optional reflective check against {@code mcamobcompat}'s {@code MobCompatibilityAPI#maySocialize(Entity, Player)}.
     * Returns {@code true} when MCA: Mob Compatibility is not installed or unavailable, and {@code false} when it
     * explicitly denies socialization (e.g., hostile or unredeemed creature proxies).
     */
    public boolean maySocialize(Entity npc, Player player) {
        if (npc == null) return false;
        Method method = resolveMobCompatMaySocialize();
        if (method == null) return true;
        try {
            Object result = method.invoke(null, npc, player);
            return !(result instanceof Boolean b) || b;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private Method resolveMobCompatMaySocialize() {
        if (mobCompatResolved) {
            return mobCompatMaySocialize;
        }
        synchronized (this) {
            if (mobCompatResolved) {
                return mobCompatMaySocialize;
            }
            ModList mods = ModList.get();
            if (mods == null) {
                return null;
            }
            mobCompatResolved = true;
            if (!mods.isLoaded("mcamobcompat")) {
                return null;
            }
            try {
                Class<?> api = Class.forName("dev.otectus.mcamobcompat.api.MobCompatibilityAPI",
                        false, CompatHub.class.getClassLoader());
                mobCompatMaySocialize = api.getMethod("maySocialize", Entity.class, Player.class);
            } catch (Throwable ignored) {
                mobCompatMaySocialize = null;
            }
            return mobCompatMaySocialize;
        }
    }

    public boolean isBusyInTownstead(LivingEntity npc) {
        return townsteadGate != null && townsteadGate.isBusy(npc);
    }

    public boolean isTownsteadNocturnal(LivingEntity npc) {
        return townsteadGate != null && townsteadGate.isNocturnal(npc);
    }

    public boolean isTownsteadSenior(LivingEntity npc) {
        return townsteadGate != null && townsteadGate.isSenior(npc);
    }

    public String townsteadScheduleActivity(LivingEntity npc) {
        return townsteadGate != null ? townsteadGate.scheduleActivity(npc) : "";
    }

    public Optional<BuildingContext> findTownsteadBuildingAt(ServerLevel level, BlockPos pos) {
        return townsteadGate != null ? townsteadGate.findBuildingAt(level, pos) : Optional.empty();
    }

    public Set<String> getTownsteadStorageRolesAt(ServerLevel level, BlockPos pos) {
        return townsteadGate != null ? townsteadGate.storageRolesAt(level, pos) : Set.of();
    }

    public Optional<String> getTownsteadWorksiteBindingAt(ServerLevel level, BlockPos pos) {
        return townsteadGate != null ? townsteadGate.worksiteBindingAt(level, pos) : Optional.empty();
    }

    public Optional<SettlementBoundsBox> findTownsteadVillageBounds(ServerLevel level, BlockPos pos) {
        return townsteadGate != null ? townsteadGate.villageBounds(level, pos) : Optional.empty();
    }

    public Optional<SettlementBoundsBox> findKingdomsSettlementBounds(ServerLevel level, BlockPos pos) {
        return kingdomsGate != null ? kingdomsGate.settlementBounds(level, pos) : Optional.empty();
    }

    public boolean isSettlementInCrisis(ServerLevel level, BlockPos pos) {
        return kingdomsGate != null && kingdomsGate.isCrisis(level, pos);
    }

    public boolean isQuestIntegrationActive() {
        return questsGate != null && questsGate.isAvailable();
    }

    public boolean hasHistoricalMemory(ServerLevel level, UUID npcId, UUID playerId) {
        if (!conversationsBridge.isAvailable()) return false;
        Entity npc = level.getEntity(npcId);
        ServerPlayer sp = level.getServer().getPlayerList().getPlayer(playerId);
        return npc instanceof LivingEntity le && sp != null && conversationsBridge.hasHistoricalInteraction(level, le, sp);
    }

    public void notifyQuestConversationHook(ServerPlayer player, ResourceLocation activityId, UUID npcId) {
        if (questsGate != null) {
            questsGate.notifyTopic(player, npcId, activityId.toString());
        }
    }

    public boolean isPlayerPerformingMusic(ServerPlayer player) {
        return runecraftBridges.isPlayerPerformingMusic(player);
    }

    @Override
    public boolean isConversationsRelationshipActive() {
        return conversationsBridge.isAvailable();
    }

    @Override
    public void applyConversationsConsequence(ServerLevel level, LivingEntity npc, ServerPlayer player,
                                              ActivityDefinitionSpec spec, SocialConsequenceCalculator.SocialDelta delta) {
        conversationsBridge.applySharedExperience(level, npc, player, spec, delta);
    }

    @Override
    public void publishCommunityImpact(ServerLevel level, ActivityDefinitionSpec spec, ActivityInstanceState instance,
                                       double enjoyment, double significance, boolean majorGathering) {
        if (questsGate != null) {
            questsGate.publish(level, spec, instance, significance);
        }
        if (majorGathering && instance.getLocation() != null && reputationGate != null) {
            BlockPos pos = new BlockPos(instance.getLocation().x(), instance.getLocation().y(), instance.getLocation().z());
            for (UUID pid : instance.getParticipants().keySet()) {
                ServerPlayer sp = level.getServer().getPlayerList().getPlayer(pid);
                if (sp != null) {
                    reputationGate.reward(level, pos, pid, instance.getInstanceId(), spec.id());
                }
            }
        }
        if (majorGathering && townsteadGate != null) {
            LivingEntity first = null;
            LivingEntity second = null;
            for (UUID pid : instance.getParticipants().keySet()) {
                Entity e = level.getEntity(pid);
                if (e instanceof LivingEntity le) {
                    if (first == null) first = le;
                    else if (second == null) second = le;
                }
            }
            if (first != null && second != null) {
                townsteadGate.emitChronicle(level, first, second, spec.id(), spec.titleKey(), enjoyment);
            }
        }
    }

    public void invokeFutureContracts(ServerLevel level, ApiBackendImpl api, ActivityDefinitionSpec spec,
                                      ActivityInstanceState instance, double enjoyment) {
        BlockPos pos = instance.getLocation() == null ? BlockPos.ZERO
                : new BlockPos(instance.getLocation().x(), instance.getLocation().y(), instance.getLocation().z());
        for (FutureContracts.ChroniclePublisherContract c : api.chronicleContracts()) {
            try {
                c.publishSignificantGathering(level, new ResourceLocation(spec.id()),
                        java.util.List.copyOf(instance.getParticipants().keySet()), spec.titleKey(), enjoyment);
            } catch (Throwable ignored) {
            }
        }
        if (enjoyment >= 0.65 && spec.categories().contains("mcaactivities:professional_leisure")) {
            for (FutureContracts.WorkshopMentorshipContract w : api.workshopContracts()) {
                try {
                    // Ready extension point for cooperative workshop sessions
                } catch (Throwable ignored) {
                }
            }
        }
    }

    @Override
    public Set<String> conversationInterests(LivingEntity npc) {
        return conversationsBridge.inferInterestsFromContext(npc);
    }

    @Override
    public String culturalTag(ServerLevel level, LivingEntity npc) {
        if (townsteadGate != null) {
            Optional<String> root = townsteadGate.culturalRoot(npc);
            if (root.isPresent()) return root.get();
        }
        if (kingdomsGate != null) {
            Optional<String> style = kingdomsGate.culturalStyle(level, npc);
            if (style.isPresent()) return style.get();
        }
        return "";
    }

    // Separate nested classes ensure JVM loads sibling API bridge classes ONLY when instantiated inside the loaded guard.
    private static final class QuestsGate {
        private final QuestsBridge bridge = new QuestsBridge();
        QuestsGate(IntegrationStatusRegistry reg, InvitationManager inv) { bridge.init(reg, inv); }
        boolean isAvailable() { return bridge.isAvailable(); }
        void notifyTopic(ServerPlayer p, UUID npc, String id) { bridge.notifyConversationHook(p, npc, id); }
        void publish(ServerLevel l, ActivityDefinitionSpec s, ActivityInstanceState i, double sig) {
            bridge.publishNotableGathering(l, s, i, sig);
        }
    }

    private static final class ReputationGate {
        private final ReputationBridge bridge = new ReputationBridge();
        ReputationGate(IntegrationStatusRegistry reg) { bridge.init(reg); }
        void reward(ServerLevel l, BlockPos p, UUID playerId, UUID instId, String actId) {
            bridge.rewardCommunityParticipation(l, p, playerId, instId, actId);
        }
    }

    private static final class CrimeGate {
        private final CrimeBridge bridge = new CrimeBridge();
        CrimeGate(IntegrationStatusRegistry reg, java.util.function.Consumer<ServerPlayer> cb) { bridge.init(reg, cb); }
        boolean isRestrained(MinecraftServer s, UUID id) { return bridge.isRestrainedOrDetained(s, id); }
        boolean isBlockLocked(ServerLevel l, BlockPos p) { return bridge.isBlockLocked(l, p); }
        boolean blocksAutomatedTransfer(ServerLevel l, BlockPos p, boolean extract) {
            return bridge.blocksAutomatedTransfer(l, p, extract);
        }
    }

    private static final class KingdomsGate {
        private final KingdomsBridge bridge = new KingdomsBridge();
        KingdomsGate(IntegrationStatusRegistry reg) { bridge.init(reg); }
        boolean isCrisis(ServerLevel l, BlockPos p) { return bridge.isSettlementInCrisis(l, p); }
        Optional<String> culturalStyle(ServerLevel l, LivingEntity npc) { return bridge.getCulturalStyle(l, npc); }
        Optional<SettlementBoundsBox> settlementBounds(ServerLevel l, BlockPos p) {
            return bridge.getSettlementBoundsAt(l, p).map(arr ->
                    new SettlementBoundsBox(arr[0], l.getMinBuildHeight(), arr[1], arr[2], l.getMaxBuildHeight(), arr[3], 8));
        }
    }

    private static final class TownsteadGate {
        private final TownsteadBridge bridge = new TownsteadBridge();
        TownsteadGate(IntegrationStatusRegistry reg, LocationDiscoveryService loc) { bridge.init(reg, loc); }
        boolean isBusy(LivingEntity npc) { return bridge.isInBusyTownsteadScheduleOrHangout(npc); }
        boolean isNocturnal(LivingEntity npc) { return bridge.getLifeAndScheduleInfo(npc).nocturnal(); }
        boolean isSenior(LivingEntity npc) { return bridge.getLifeAndScheduleInfo(npc).senior(); }
        String scheduleActivity(LivingEntity npc) { return bridge.getLifeAndScheduleInfo(npc).currentActivity(); }
        Optional<String> culturalRoot(LivingEntity npc) { return bridge.getCulturalRoot(npc); }
        Optional<BuildingContext> findBuildingAt(ServerLevel l, BlockPos p) {
            return bridge.findBuildingAt(l, p).map(b ->
                    new BuildingContext(b.type(), b.family(), b.center(), b.min(), b.max(), b.complete()));
        }
        Set<String> storageRolesAt(ServerLevel l, BlockPos p) { return bridge.getStorageRolesAt(l, p); }
        Optional<String> worksiteBindingAt(ServerLevel l, BlockPos p) { return bridge.getWorksiteBindingAt(l, p); }
        Optional<SettlementBoundsBox> villageBounds(ServerLevel l, BlockPos p) {
            return bridge.findVillageBounds(l, p).map(v ->
                    new SettlementBoundsBox(v.min().getX(), v.min().getY(), v.min().getZ(),
                            v.max().getX(), v.max().getY(), v.max().getZ(), v.rangeMargin()));
        }
        void emitChronicle(ServerLevel l, LivingEntity host, LivingEntity guest, String actId, String title, double enj) {
            bridge.emitMajorChronicle(l, host, guest, actId, title, enj);
        }
    }
}
