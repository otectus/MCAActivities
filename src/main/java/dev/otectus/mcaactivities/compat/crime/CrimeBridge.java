package dev.otectus.mcaactivities.compat.crime;

import dev.otectus.mcaactivities.compat.IntegrationStatusRegistry;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcacrime.api.McaCrimeApi;
import dev.otectus.mcacrime.api.event.CrimeWitnessedEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.ModList;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * Optional bridge to MCA: Crime: checks custody/restraint eligibility without ever blaming
 * recreational attendees, and interrupts gatherings when an active crime incident occurs nearby.
 */
public final class CrimeBridge {
    private boolean available;

    public void init(IntegrationStatusRegistry statusRegistry, Consumer<ServerPlayer> onNearbyCrimeWitnessed) {
        if (!ModList.get().isLoaded("mcacrime")) {
            statusRegistry.record("mcacrime", "MCA: Crime",
                    IntegrationStatusRegistry.Status.NOT_INSTALLED, "Standalone mode active");
            return;
        }
        if (!ActivitiesConfig.COMMON.enableCrimeIntegration.get()) {
            statusRegistry.record("mcacrime", "MCA: Crime",
                    IntegrationStatusRegistry.Status.DISABLED_BY_CONFIG, "Disabled in config");
            return;
        }
        try {
            MinecraftForge.EVENT_BUS.addListener((CrimeWitnessedEvent evt) -> {
                if (isAvailable() && evt.getPlayer() != null) {
                    onNearbyCrimeWitnessed.accept(evt.getPlayer());
                }
            });
            available = true;
            statusRegistry.record("mcacrime", "MCA: Crime",
                    IntegrationStatusRegistry.Status.ACTIVE, "Restraint checks & incident interruption bound");
        } catch (Throwable t) {
            available = false;
            statusRegistry.record("mcacrime", "MCA: Crime",
                    IntegrationStatusRegistry.Status.ERROR, t.getClass().getSimpleName());
        }
    }

    public boolean isAvailable() {
        return available && ActivitiesConfig.COMMON.enableCrimeIntegration.get();
    }

    public boolean isRestrainedOrDetained(MinecraftServer server, UUID entityId) {
        if (!isAvailable() || server == null || entityId == null) return false;
        try {
            var rest = McaCrimeApi.restraints(server, entityId);
            if (rest.isPresent() && rest.get().restrained()) return true;
            var cust = McaCrimeApi.custody(server, entityId);
            if (cust.isPresent()) return true;
            var det = McaCrimeApi.detention(server, entityId);
            return det.isPresent();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public boolean isBlockLocked(ServerLevel level, BlockPos pos) {
        if (!isAvailable() || level == null || pos == null) return false;
        try {
            return McaCrimeApi.isLockedAgainst(null, level, pos);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public boolean blocksAutomatedTransfer(ServerLevel level, BlockPos pos, boolean extract) {
        if (!isAvailable() || level == null || pos == null) return false;
        try {
            return McaCrimeApi.blocksAutomatedTransfer(level, pos, extract);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
