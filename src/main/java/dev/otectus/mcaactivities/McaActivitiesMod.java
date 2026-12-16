package dev.otectus.mcaactivities;

import com.mojang.logging.LogUtils;
import dev.otectus.mcaactivities.compat.mca.McaBinding;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.network.ActivitiesNetwork;
import dev.otectus.mcaactivities.registry.ModBlockEntities;
import dev.otectus.mcaactivities.registry.ModBlocks;
import dev.otectus.mcaactivities.registry.ModCreativeTabs;
import dev.otectus.mcaactivities.registry.ModEntities;
import dev.otectus.mcaactivities.registry.ModItems;
import dev.otectus.mcaactivities.registry.ModSounds;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

@Mod(McaActivitiesMod.MOD_ID)
public class McaActivitiesMod {
    public static final String MOD_ID = "mcaactivities";
    public static final Logger LOGGER = LogUtils.getLogger();

    private static ActivitiesRuntime runtime;

    public McaActivitiesMod(IEventBus modBus, ModContainer container) {
        ModBlocks.register(modBus);
        ModBlockEntities.register(modBus);
        ModItems.register(modBus);
        ModEntities.register(modBus);
        ModSounds.register(modBus);
        ModCreativeTabs.register(modBus);

        container.registerConfig(ModConfig.Type.COMMON, ActivitiesConfig.COMMON_SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, ActivitiesConfig.CLIENT_SPEC);

        runtime = new ActivitiesRuntime();
        modBus.addListener(this::commonSetup);
        modBus.addListener(ActivitiesNetwork::registerPayloads);
        NeoForge.EVENT_BUS.register(new ActivitiesForgeEvents(runtime));
    }

    public static ActivitiesRuntime runtime() {
        return runtime;
    }

    private void commonSetup(final FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            McaBinding.init();
            runtime.installCommonHooks();
            runtime.ensureIntegrationsInitialized();
        });
    }
}
