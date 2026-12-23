package dev.otectus.mcaactivities.api;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Clean, versioned public extension contract for MCA: Activities.
 * Implementations are wired by the mod at initialization; external addons only depend on the -api jar.
 */
public final class McaActivitiesApi {
    public static final int API_VERSION = 1;

    private static volatile Backend backend;

    private McaActivitiesApi() {}

    public static void installBackend(Backend impl) {
        backend = impl;
    }

    public static boolean isAvailable() {
        return backend != null;
    }

    /** Whether {@code entityId} is currently committed to an active MCA: Activities session. */
    public static boolean isEntityInActivity(UUID entityId) {
        Backend b = backend;
        return b != null && entityId != null && b.isEntityInActivity(entityId);
    }

    public static Backend get() {
        Backend b = backend;
        if (b == null) {
            throw new IllegalStateException("MCA: Activities API backend is not initialized yet");
        }
        return b;
    }

    public interface Backend {
        int apiVersion();

        Set<ResourceLocation> registeredActivities();

        Set<ResourceLocation> registeredCategories();

        Set<ResourceLocation> registeredGames();

        void registerCategory(ResourceLocation id);

        void registerLocationProvider(LocationProvider provider);

        void registerSeatingProvider(SeatingProvider provider);

        void registerPreferenceProvider(PreferenceProvider provider);

        void registerInvitationProvider(InvitationProvider provider);

        void registerEligibilityPredicate(EligibilityPredicate predicate);

        void registerSocialConsequenceHandler(SocialConsequenceHandler handler);

        void registerMemorySink(MemorySink sink);

        void registerExternalScheduleProvider(ExternalScheduleProvider provider);

        void registerCulturalContextProvider(CulturalContextProvider provider);

        void registerTabletopBoardBridge(TabletopBoardBridge bridge);

        void registerTabletopGameDescriptor(TabletopGameDescriptor descriptor);

        void registerFestivalContract(FutureContracts.FestivalContract contract);

        void registerGuildCommerceContract(FutureContracts.GuildCommerceContract contract);

        void registerReligiousContract(FutureContracts.ReligiousActivityContract contract);

        void registerWorkshopContract(FutureContracts.WorkshopMentorshipContract contract);

        void registerChronicleContract(FutureContracts.ChroniclePublisherContract contract);

        void registerSkillContract(FutureContracts.SkillRecreationContract contract);

        int activeActivityCount(MinecraftServer server);

        default boolean isEntityInActivity(UUID entityId) {
            return false;
        }
    }

    public record ActivityLocationMatch(
            ResourceLocation locationType,
            BlockPos anchorPos,
            List<BlockPos> seatPositions,
            String displayName,
            String sourceModId,
            int priority
    ) {
        public ActivityLocationMatch {
            seatPositions = seatPositions == null ? List.of() : List.copyOf(seatPositions);
        }
    }

    @FunctionalInterface
    public interface LocationProvider {
        List<ActivityLocationMatch> findLocations(ServerLevel level, BlockPos center, int radius, Set<String> desiredTypes);
    }

    public record SeatingSpot(BlockPos blockPos, double seatYOffset, float facingYaw) {}

    @FunctionalInterface
    public interface SeatingProvider {
        Optional<SeatingSpot> findSeat(ServerLevel level, BlockPos pos);
    }

    @FunctionalInterface
    public interface PreferenceProvider {
        Map<String, Double> preferenceAdjustments(LivingEntity npc);
    }

    @FunctionalInterface
    public interface InvitationProvider {
        Optional<String> proposeInvitationActivity(ServerLevel level, LivingEntity npc, ServerPlayer player);
    }

    @FunctionalInterface
    public interface EligibilityPredicate {
        /** Return empty if eligible, or a translation key explaining why the participant cannot join. */
        Optional<String> denyReason(ServerLevel level, LivingEntity npc, ResourceLocation activityId);
    }

    public record ActivityOutcomeView(
            UUID instanceId,
            ResourceLocation activityId,
            String outcome,
            List<UUID> participants,
            int activeTicks,
            double enjoyment,
            double significance,
            String gameResultSummary,
            long completedTick
    ) {
        public ActivityOutcomeView {
            participants = List.copyOf(participants);
        }
    }

    @FunctionalInterface
    public interface SocialConsequenceHandler {
        void onOutcomeApplied(ServerLevel level, ActivityOutcomeView outcome);
    }

    @FunctionalInterface
    public interface MemorySink {
        void recordSharedExperience(ServerLevel level, UUID npcId, Optional<UUID> playerId,
                                    ResourceLocation activityId, String summaryKey,
                                    double significance, boolean consolidateRecurring);
    }

    @FunctionalInterface
    public interface ExternalScheduleProvider {
        Optional<String> currentBusyReason(ServerLevel level, LivingEntity npc);
    }

    @FunctionalInterface
    public interface CulturalContextProvider {
        Optional<String> culturalTag(ServerLevel level, LivingEntity npc);
    }

    public record TabletopGameDescriptor(
            ResourceLocation gameId,
            String titleKey,
            int minPlayers,
            int maxPlayers,
            boolean supportsNpcOpponent,
            boolean supportsSpectators
    ) {}
}
