package com.example.activitiesaddon;

import dev.otectus.mcaactivities.api.McaActivitiesApi;
import dev.otectus.mcaactivities.api.event.ActivityEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

import java.util.List;
import java.util.Optional;

public final class ActivitiesAddonExample {
    public static int apiVersion() {
        return McaActivitiesApi.API_VERSION;
    }

    public static void registerIntegration(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            if (!McaActivitiesApi.isAvailable()) {
                return;
            }
            McaActivitiesApi.Backend api = McaActivitiesApi.get();
            api.registerCategory(new ResourceLocation("exampleaddon", "festival"));
            api.registerCulturalContextProvider((level, npc) -> Optional.of("riverfolk"));
            api.registerLocationProvider((level, center, radius, desiredTypes) -> List.of());
            MinecraftForge.EVENT_BUS.addListener((ActivityEvents.ActivityCompletedEvent completed) -> {
                // External addon reacts to completed shared activities without linking internal classes.
            });
        });
    }
}
