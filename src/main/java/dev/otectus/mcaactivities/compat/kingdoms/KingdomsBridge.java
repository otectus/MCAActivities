package dev.otectus.mcaactivities.compat.kingdoms;

import dev.otectus.mcaactivities.compat.IntegrationStatusRegistry;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcakingdoms.api.McaKingdomsApi;
import dev.otectus.mcakingdoms.api.SettlementView;
import dev.otectus.mcakingdoms.api.warfare.WarfareApi;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.fml.ModList;

import java.util.Optional;

/**
 * Optional read-only adapter to MCA: Kingdoms for settlement context, culture, and warfare crisis checks.
 */
public final class KingdomsBridge {
    private boolean available;

    public void init(IntegrationStatusRegistry statusRegistry) {
        if (!ModList.get().isLoaded("mcakingdoms")) {
            statusRegistry.record("mcakingdoms", "MCA: Kingdoms",
                    IntegrationStatusRegistry.Status.NOT_INSTALLED, "Standalone mode active");
            return;
        }
        if (!ActivitiesConfig.COMMON.enableKingdomsIntegration.get()) {
            statusRegistry.record("mcakingdoms", "MCA: Kingdoms",
                    IntegrationStatusRegistry.Status.DISABLED_BY_CONFIG, "Disabled in config");
            return;
        }
        available = true;
        statusRegistry.record("mcakingdoms", "MCA: Kingdoms",
                IntegrationStatusRegistry.Status.ACTIVE, "Settlement & warfare status queries active");
    }

    public boolean isAvailable() {
        return available && ActivitiesConfig.COMMON.enableKingdomsIntegration.get();
    }

    public boolean isSettlementInCrisis(ServerLevel level, BlockPos pos) {
        if (!isAvailable() || level == null || pos == null) return false;
        try {
            Optional<SettlementView> settlement = McaKingdomsApi.get(level.getServer()).getSettlementAt(level, pos);
            if (settlement.isEmpty()) return false;
            Optional<WarfareApi.Provider> warfare = WarfareApi.get(level.getServer());
            if (warfare.isEmpty()) return false;
            return warfare.get().control(settlement.get().id()).map(WarfareApi.Control::contested).orElse(false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public Optional<String> getCulturalStyle(ServerLevel level, LivingEntity npc) {
        if (!isAvailable() || level == null || npc == null) return Optional.empty();
        try {
            return McaKingdomsApi.get(level.getServer()).getSettlementAt(level, npc.blockPosition())
                    .flatMap(SettlementView::styleId)
                    .map(Object::toString);
        } catch (Throwable ignored) {
            return Optional.empty();
        }
    }

    public Optional<int[]> getSettlementBoundsAt(ServerLevel level, BlockPos pos) {
        if (!isAvailable() || level == null || pos == null) return Optional.empty();
        try {
            return McaKingdomsApi.get(level.getServer()).getSettlementAt(level, pos)
                    .map(sv -> {
                        var b = sv.bounds();
                        if (b != null) {
                            return new int[]{b.minX(), b.minZ(), b.maxX(), b.maxZ()};
                        }
                        BlockPos anchor = sv.anchor();
                        int r = Math.max(16, sv.radius());
                        return new int[]{anchor.getX() - r, anchor.getZ() - r, anchor.getX() + r, anchor.getZ() + r};
                    });
        } catch (Throwable ignored) {
            return Optional.empty();
        }
    }
}
