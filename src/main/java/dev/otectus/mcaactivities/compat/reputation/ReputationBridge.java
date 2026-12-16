package dev.otectus.mcaactivities.compat.reputation;

import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.compat.IntegrationStatusRegistry;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcareputation.api.McaReputationApi;
import dev.otectus.mcareputation.api.ReputationCapabilities;
import dev.otectus.mcareputation.community.CommunityKey;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.ModList;

import java.util.Optional;
import java.util.UUID;

/**
 * Optional bridge to MCA: Reputation awarding modest standing only for significant community gatherings.
 */
public final class ReputationBridge {
    private static final ResourceLocation COMMUNITY_GATHERING =
            ResourceLocation.fromNamespaceAndPath(McaActivitiesMod.MOD_ID, "community_gathering");
    private boolean loaded;

    public void init(IntegrationStatusRegistry statusRegistry) {
        if (!ModList.get().isLoaded("mcareputation")) {
            statusRegistry.record("mcareputation", "MCA: Reputation",
                    IntegrationStatusRegistry.Status.NOT_INSTALLED, "Standalone mode active");
            return;
        }
        if (!ActivitiesConfig.COMMON.enableReputationIntegration.get()) {
            statusRegistry.record("mcareputation", "MCA: Reputation",
                    IntegrationStatusRegistry.Status.DISABLED_BY_CONFIG, "Disabled in config");
            return;
        }
        loaded = true;
        statusRegistry.record("mcareputation", "MCA: Reputation",
                IntegrationStatusRegistry.Status.ACTIVE, "Capability-checked standing bridge ready");
    }

    public boolean isAvailable() {
        return loaded && ActivitiesConfig.COMMON.enableReputationIntegration.get();
    }

    public void rewardCommunityParticipation(ServerLevel level, BlockPos pos, UUID playerId,
                                             UUID instanceId, String activityId) {
        if (!isAvailable() || level == null || pos == null || playerId == null) return;
        try {
            MinecraftServer server = level.getServer();
            ReputationCapabilities caps = McaReputationApi.capabilities(server);
            if (!caps.enabled() || !caps.has(ReputationCapabilities.FEATURE_STANDING_CHANGE)) {
                return;
            }
            Optional<CommunityKey> keyOpt = McaReputationApi.resolveCommunity(level, pos, 48);
            if (keyOpt.isEmpty()) return;

            // Modest +1 standing, strictly deduplicated by instanceId so routine gatherings cannot inflate rank.
            McaReputationApi.deliverStandingEffect(
                    server,
                    playerId,
                    keyOpt.get(),
                    1,
                    COMMUNITY_GATHERING,
                    "mcaactivities:gathering:" + instanceId + ":" + playerId,
                    level.getGameTime(),
                    "Participated in " + activityId);
        } catch (Throwable ignored) {
        }
    }
}
