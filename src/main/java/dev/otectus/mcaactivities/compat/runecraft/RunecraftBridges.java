package dev.otectus.mcaactivities.compat.runecraft;

import dev.otectus.mcaactivities.compat.IntegrationStatusRegistry;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;
import java.util.Optional;

/**
 * Purely reflective optional integration probes for the Runecraft suite
 * (Effective Instruments, Runic Skills, Runic Races, Runic Gods, Immersive Smithing, Runecraft Core).
 */
public final class RunecraftBridges {
    private boolean effectiveInstrumentsActive;
    private Method eiGetMobileState;

    private boolean runicRacesActive;
    private Method rrGetRaceId;

    private boolean runicGodsActive;
    private Method rgGetPlayerGodId;

    private boolean runicSkillsActive;
    private boolean immersiveSmithingActive;

    public void init(IntegrationStatusRegistry statusRegistry) {
        if (!ActivitiesConfig.COMMON.enableRunecraftIntegrations.get()) {
            recordDisabled(statusRegistry, "effectiveinstruments", "Effective Instruments");
            recordDisabled(statusRegistry, "runicskills", "Runic Skills");
            recordDisabled(statusRegistry, "runic_races", "Runic Races");
            recordDisabled(statusRegistry, "runic_gods", "Runic Gods");
            recordDisabled(statusRegistry, "immersive_smithing", "Immersive Smithing");
            recordDisabled(statusRegistry, "runecraftcore", "Runecraft Core");
            return;
        }

        // Effective Instruments
        if (ModList.get().isLoaded("effectiveinstruments")) {
            try {
                Class<?> api = Class.forName("com.crims.effectiveinstruments.api.EffectiveInstrumentsAPI");
                eiGetMobileState = api.getMethod("getMobileState", ServerPlayer.class);
                effectiveInstrumentsActive = true;
                statusRegistry.record("effectiveinstruments", "Effective Instruments",
                        IntegrationStatusRegistry.Status.ACTIVE, "Performance awareness active");
            } catch (Throwable t) {
                statusRegistry.record("effectiveinstruments", "Effective Instruments",
                        IntegrationStatusRegistry.Status.ERROR, t.getClass().getSimpleName());
            }
        } else {
            statusRegistry.record("effectiveinstruments", "Effective Instruments",
                    IntegrationStatusRegistry.Status.NOT_INSTALLED, "Standalone mode active");
        }

        // Runic Skills
        if (ModList.get().isLoaded("runicskills")) {
            try {
                Class.forName("com.otectus.runicskills.common.capability.SkillCapability");
                runicSkillsActive = true;
                statusRegistry.record("runicskills", "Runic Skills",
                        IntegrationStatusRegistry.Status.ACTIVE, "Capability bridge & contract ready");
            } catch (Throwable t) {
                statusRegistry.record("runicskills", "Runic Skills",
                        IntegrationStatusRegistry.Status.ERROR, t.getClass().getSimpleName());
            }
        } else {
            statusRegistry.record("runicskills", "Runic Skills",
                    IntegrationStatusRegistry.Status.NOT_INSTALLED, "Standalone mode active");
        }

        // Runic Races
        if (ModList.get().isLoaded("runic_races")) {
            try {
                Class<?> helper = Class.forName("com.otectus.runic_races.util.RaceHelper");
                rrGetRaceId = helper.getMethod("getRaceId", Player.class);
                runicRacesActive = true;
                statusRegistry.record("runic_races", "Runic Races",
                        IntegrationStatusRegistry.Status.ACTIVE, "Cultural origin hint reader active");
            } catch (Throwable t) {
                statusRegistry.record("runic_races", "Runic Races",
                        IntegrationStatusRegistry.Status.ERROR, t.getClass().getSimpleName());
            }
        } else {
            statusRegistry.record("runic_races", "Runic Races",
                    IntegrationStatusRegistry.Status.NOT_INSTALLED, "Standalone mode active");
        }

        // Runic Gods
        if (ModList.get().isLoaded("runic_gods")) {
            try {
                Class<?> rg = Class.forName("com.otectus.runic_gods.compat.RunicGodsAPI");
                rgGetPlayerGodId = rg.getMethod("getPlayerGodId", ServerPlayer.class);
                runicGodsActive = true;
                statusRegistry.record("runic_gods", "Runic Gods",
                        IntegrationStatusRegistry.Status.ACTIVE, "Divinity context & contract ready");
            } catch (Throwable t) {
                statusRegistry.record("runic_gods", "Runic Gods",
                        IntegrationStatusRegistry.Status.ERROR, t.getClass().getSimpleName());
            }
        } else {
            statusRegistry.record("runic_gods", "Runic Gods",
                    IntegrationStatusRegistry.Status.NOT_INSTALLED, "Standalone mode active");
        }

        // Immersive Smithing
        if (ModList.get().isLoaded("immersive_smithing")) {
            try {
                Class.forName("com.otectus.immersivesmithing.api.ImmersiveSmithingAPI");
                immersiveSmithingActive = true;
                statusRegistry.record("immersive_smithing", "Immersive Smithing",
                        IntegrationStatusRegistry.Status.ACTIVE, "Workshop mentorship contract ready");
            } catch (Throwable t) {
                statusRegistry.record("immersive_smithing", "Immersive Smithing",
                        IntegrationStatusRegistry.Status.ERROR, t.getClass().getSimpleName());
            }
        } else {
            statusRegistry.record("immersive_smithing", "Immersive Smithing",
                    IntegrationStatusRegistry.Status.NOT_INSTALLED, "Standalone mode active");
        }

        // Runecraft Core (no public Java API)
        if (ModList.get().isLoaded("runecraftcore")) {
            statusRegistry.record("runecraftcore", "Runecraft Core",
                    IntegrationStatusRegistry.Status.UNAVAILABLE_API,
                    "No public Java API in RunecraftCore; customize via datapacks and config");
        } else {
            statusRegistry.record("runecraftcore", "Runecraft Core",
                    IntegrationStatusRegistry.Status.NOT_INSTALLED, "Not required");
        }
    }

    private static void recordDisabled(IntegrationStatusRegistry reg, String id, String name) {
        if (ModList.get().isLoaded(id)) {
            reg.record(id, name, IntegrationStatusRegistry.Status.DISABLED_BY_CONFIG, "Disabled in config");
        } else {
            reg.record(id, name, IntegrationStatusRegistry.Status.NOT_INSTALLED, "Standalone mode active");
        }
    }

    public boolean isPlayerPerformingMusic(ServerPlayer player) {
        if (!effectiveInstrumentsActive || eiGetMobileState == null || player == null) return false;
        try {
            return eiGetMobileState.invoke(null, player) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public Optional<String> getPlayerRaceTag(ServerPlayer player) {
        if (!runicRacesActive || rrGetRaceId == null || player == null) return Optional.empty();
        try {
            Object opt = rrGetRaceId.invoke(null, player);
            if (opt instanceof Optional<?> o && o.isPresent() && o.get() instanceof ResourceLocation rl) {
                return Optional.of(rl.toString());
            }
        } catch (Throwable ignored) {
        }
        return Optional.empty();
    }

    public Optional<String> getPlayerGodTag(ServerPlayer player) {
        if (!runicGodsActive || rgGetPlayerGodId == null || player == null) return Optional.empty();
        try {
            Object god = rgGetPlayerGodId.invoke(null, player);
            return god instanceof String s && !s.isBlank() ? Optional.of(s) : Optional.empty();
        } catch (Throwable ignored) {
            return Optional.empty();
        }
    }

    public boolean isRunicSkillsActive() { return runicSkillsActive; }
    public boolean isImmersiveSmithingActive() { return immersiveSmithingActive; }
}
