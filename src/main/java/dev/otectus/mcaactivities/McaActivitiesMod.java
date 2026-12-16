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
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

@Mod(McaActivitiesMod.MOD_ID)
public class McaActivitiesMod {
    public static final String MOD_ID = "mcaactivities";
    public static final Logger LOGGER = LogUtils.getLogger();

    private static ActivitiesRuntime runtime;

    public McaActivitiesMod() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();

        ModBlocks.register(modBus);
        ModBlockEntities.register(modBus);
        ModItems.register(modBus);
        ModEntities.register(modBus);
        ModSounds.register(modBus);
        ModCreativeTabs.register(modBus);

        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, ActivitiesConfig.COMMON_SPEC);
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, ActivitiesConfig.CLIENT_SPEC);

        runtime = new ActivitiesRuntime();
        modBus.addListener(this::commonSetup);
        MinecraftForge.EVENT_BUS.register(new ActivitiesForgeEvents(runtime));
    }

    public static ActivitiesRuntime runtime() {
        return runtime;
    }

    private void commonSetup(final FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            ActivitiesNetwork.register();
            McaBinding.init();
            runtime.installCommonHooks();
            runtime.ensureIntegrationsInitialized();
        });
    }
}
