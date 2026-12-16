package dev.otectus.mcaactivities.compat;

import dev.otectus.mcaactivities.ActivitiesRuntime;
import dev.otectus.mcaactivities.api.McaActivitiesApi;
import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;
import dev.otectus.mcaactivities.datapack.ActivitiesDataReloadListener;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies that optional companion bridges stay cleanly quarantined when their jars/mods
 * are absent, and that built-in & datapack schemas load without optional dependencies.
 */
class IntegrationQuarantineTest {
    @Test
    void apiAndBuiltInRegistriesInstantiateCleanlyWithoutMods() {
        ActivitiesRuntime rt = new ActivitiesRuntime();
        rt.installCommonHooks();

        assertTrue(McaActivitiesApi.isAvailable());
        assertEquals(McaActivitiesApi.API_VERSION, McaActivitiesApi.get().apiVersion());
        assertTrue(rt.registry().all().size() >= 15);
        assertTrue(rt.registry().categories().size() >= 10);
        assertEquals(4, rt.registry().gameIds().size());
        assertFalse(rt.reloadListener().stories().isEmpty());
        assertTrue(rt.reloadListener().dialogueSelector().countForSituation("quiet") >= 2);
    }

    @Test
    void datapackJsonDefinitionParsesCleanly() {
        String json = """
                {
                  "schema_version": 1,
                  "categories": ["mcaactivities:everyday_social"],
                  "min_participants": 2,
                  "max_participants": 4,
                  "locations": ["garden"],
                  "preference_axes": ["nature"]
                }
                """;
        ActivityDefinitionSpec parsed = ActivitiesDataReloadListener.parseDefinition(
                ResourceLocation.fromNamespaceAndPath("examplepack", "mcaactivities/activities/evening_tea.json"),
                JsonParser.parseString(json).getAsJsonObject());
        assertEquals("examplepack:evening_tea", parsed.id());
        assertEquals(2, parsed.minParticipants());
        assertEquals(4, parsed.maxParticipants());
        assertTrue(parsed.preferredLocationTypes().contains("garden"));
    }

    @Test
    void integrationStatusRegistryHandlesAllStates() {
        IntegrationStatusRegistry reg = new IntegrationStatusRegistry();
        reg.record("mcaquests", "MCA: Quests", IntegrationStatusRegistry.Status.NOT_INSTALLED, "Standalone");
        reg.record("runecraftcore", "Runecraft Core", IntegrationStatusRegistry.Status.UNAVAILABLE_API, "No API");
        assertEquals(2, reg.all().size());
        assertEquals(IntegrationStatusRegistry.Status.NOT_INSTALLED, reg.get("mcaquests").status());
        assertEquals(IntegrationStatusRegistry.Status.UNAVAILABLE_API, reg.get("runecraftcore").status());
    }
}
