package dev.otectus.mcaactivities.api;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Explicit future expansion contracts reserved for companion mods (Traditions, Guilds, Runic Gods,
 * Immersive crafting, Runic Chronicles, Runic Skills) without shipping speculative mechanics in 0.1.0.
 */
public final class FutureContracts {
    private FutureContracts() {}

    public interface FestivalContract {
        boolean isFestivalActive(ServerLevel level, BlockPosAnchor anchor);

        List<ResourceLocation> featuredActivities(ServerLevel level, BlockPosAnchor anchor);
    }

    public record BlockPosAnchor(ResourceLocation dimension, int x, int y, int z) {}

    public interface GuildCommerceContract {
        boolean isGuildVenue(ServerLevel level, BlockPosAnchor anchor);

        void onBusinessSocialCompleted(ServerLevel level, UUID matchOrActivityId, List<UUID> participants);
    }

    public interface ReligiousActivityContract {
        Optional<ResourceLocation> activeObservance(ServerLevel level, LivingEntity npc);

        void onCommunalObservance(ServerLevel level, ResourceLocation observanceId, List<UUID> participants);
    }

    public interface WorkshopMentorshipContract {
        boolean isMentorshipEligible(ServerLevel level, LivingEntity mentor, ServerPlayer apprentice);

        void onDemonstrationCompleted(ServerLevel level, LivingEntity mentor, ServerPlayer apprentice, String craftKey);
    }

    public interface ChroniclePublisherContract {
        void publishSignificantGathering(ServerLevel level, ResourceLocation activityId,
                                         List<UUID> participants, String summaryKey, double significance);
    }

    public interface SkillRecreationContract {
        void onSkillActivityCompleted(ServerPlayer player, ResourceLocation activityId, double participationQuality);
    }
}
