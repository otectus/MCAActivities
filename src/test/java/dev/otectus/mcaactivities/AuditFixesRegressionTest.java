package dev.otectus.mcaactivities;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.otectus.mcaactivities.activity.ActivityRegistryImpl;
import dev.otectus.mcaactivities.compat.mca.McaBinding;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.compat.townstead.TownsteadBridge;
import dev.otectus.mcaactivities.core.datapack.DialogueSelector;
import dev.otectus.mcaactivities.core.datapack.StoryEntry;
import dev.otectus.mcaactivities.datapack.ActivitiesDataReloadListener;
import dev.otectus.mcaactivities.game.TabletopGameManager;
import dev.otectus.mcaactivities.location.LocationDiscoveryService;
import dev.otectus.mcaactivities.social.SocialConsequenceService;
import net.minecraft.core.BlockPos;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Forge 1.20.1 regression tests for MA-001, MA-004, MA-014, MA-018, MA-019, MA-021, MA-025, and XM-012.
 */
class AuditFixesRegressionTest {

    @Test
    void mcaBindingManifestExcludesShouldGrieveAndDeadInventoryHandles() {
        List<String> entries = McaBinding.MANIFEST.stream().map(Object::toString).toList();
        assertTrue(entries.stream().noneMatch(s -> s.contains("shouldGrieve")),
                "MA-001: side-effecting shouldGrieve must not be in McaBinding.MANIFEST");
        assertTrue(entries.stream().noneMatch(s -> s.contains("getInventory")),
                "MA-025: dead getInventory handle must be removed");
        assertTrue(entries.stream().noneMatch(s -> s.endsWith(".inventory")),
                "MA-025: dead inventory field handle must be removed");
    }

    @Test
    void chessPromotionCharValidationRejectsInvalidCharacters() {
        assertTrue(TabletopGameManager.isValidPromotionChar('q'));
        assertTrue(TabletopGameManager.isValidPromotionChar('r'));
        assertTrue(TabletopGameManager.isValidPromotionChar('b'));
        assertTrue(TabletopGameManager.isValidPromotionChar('n'));
        assertTrue(TabletopGameManager.isValidPromotionChar('Q'));
        assertTrue(TabletopGameManager.isValidPromotionChar('\0')); // empty char means no promotion
        assertFalse(TabletopGameManager.isValidPromotionChar('k'));
        assertFalse(TabletopGameManager.isValidPromotionChar('p'));
        assertFalse(TabletopGameManager.isValidPromotionChar(' '));
        assertFalse(TabletopGameManager.isValidPromotionChar('x'));
    }

    @Test
    void townsteadDiningMappingAndCrimeDangerExemptionMatchSpec() {
        assertEquals("dining_area", TownsteadBridge.mapBuildingType("dining", ""));
        assertEquals("dining_area", TownsteadBridge.mapBuildingType("kitchen", "dining_hall"));
        assertEquals("tavern", TownsteadBridge.mapBuildingType("tavern", ""));
        assertEquals("tavern", TownsteadBridge.mapBuildingType("inn", ""));
        assertEquals("library", TownsteadBridge.mapBuildingType("library", ""));
        assertEquals("library", TownsteadBridge.mapBuildingType("study", ""));

        assertTrue(SocialConsequenceService.isDangerInterruptionReason("crime_incident_nearby"));
        assertTrue(SocialConsequenceService.isDangerInterruptionReason("external_preemption"));
        assertTrue(SocialConsequenceService.isDangerInterruptionReason("danger_nearby"));
        assertFalse(SocialConsequenceService.isDangerInterruptionReason("player_cancelled"));
        assertFalse(SocialConsequenceService.isDangerInterruptionReason(""));
    }

    @Test
    void buildingBoundsEnforcePos0ToPos1ForPrivateHouseExclusion() {
        McaCompat.McaBuildingView house = new McaCompat.McaBuildingView(
                1, "house", new BlockPos(10, 64, 10), new BlockPos(6, 63, 6), new BlockPos(14, 70, 14));
        assertTrue(LocationDiscoveryService.isWithinBuildingBounds(house, new BlockPos(10, 65, 10), 0));
        assertTrue(LocationDiscoveryService.isWithinBuildingBounds(house, new BlockPos(6, 63, 6), 0));
        assertFalse(LocationDiscoveryService.isWithinBuildingBounds(house, new BlockPos(16, 65, 10), 0));
        // Porch margin=2 allows 2 blocks outside bounds
        assertTrue(LocationDiscoveryService.isWithinBuildingBounds(house, new BlockPos(16, 65, 10), 2));
        assertFalse(LocationDiscoveryService.isWithinBuildingBounds(house, new BlockPos(17, 65, 10), 2));
    }

    @Test
    void reloadListenerDoesNotDoubleSeedWhenDatapackSuppliesDialogueAndStories() {
        ActivityRegistryImpl reg = new ActivityRegistryImpl();
        ActivitiesDataReloadListener listener = new ActivitiesDataReloadListener(reg, impacts -> {});
        int fallbackStoryCount = listener.stories().size();
        int fallbackQuietCount = listener.dialogueSelector().countForSituation("quiet");
        assertTrue(fallbackStoryCount > 0 && fallbackQuietCount > 0);

        // Apply a datapack bundle with exactly 1 story, 1 dialogue line, and 1 profession default
        var bundle = new ActivitiesDataReloadListener.ParsedBundle(
                Set.of(),
                List.of(),
                List.of(new StoryEntry("test:s1", StoryEntry.ProvenanceType.FICTIONAL_FOLKTALE,
                        "folktale", "story.test.title", List.of("story.test.1"), 1, 10)),
                List.of(new DialogueSelector.DialogueCandidate("dialogue.test.1", "quiet", "", "", true, 10)),
                Map.of("librarian", Map.of("chess", 0.90))
        );
        listener.applyBundle(bundle);
        assertEquals(1, listener.stories().size(), "Datapack stories must replace fallback, not append");
        assertEquals(1, listener.dialogueSelector().countForSituation("quiet"),
                "Datapack dialogue must replace fallback, not duplicate");
        assertEquals(0.90, listener.professionDefaultsFor("minecraft:librarian").get("chess"), 1e-6);
        assertEquals(0.90, listener.professionDefaultsFor("librarian").get("chess"), 1e-6);

        // Empty datapack bundle falls back to built-in content cleanly
        listener.applyBundle(new ActivitiesDataReloadListener.ParsedBundle(
                Set.of(), List.of(), List.of(), List.of(), Map.of()));
        assertEquals(fallbackStoryCount, listener.stories().size());
        assertEquals(fallbackQuietCount, listener.dialogueSelector().countForSituation("quiet"));
    }

    @Test
    void livingDeathHandlersUseHighestForPropRestoreAndLowestForObservers() throws Exception {
        Method restore = ActivitiesForgeEvents.class.getMethod("onLivingDeathRestoreProps", LivingDeathEvent.class);
        SubscribeEvent restoreAnn = restore.getAnnotation(SubscribeEvent.class);
        assertNotNull(restoreAnn);
        assertEquals(EventPriority.HIGHEST, restoreAnn.priority());

        Method observer = ActivitiesForgeEvents.class.getMethod("onLivingDeath", LivingDeathEvent.class);
        SubscribeEvent observerAnn = observer.getAnnotation(SubscribeEvent.class);
        assertNotNull(observerAnn);
        assertEquals(EventPriority.LOWEST, observerAnn.priority());
    }

    @Test
    void allReferencedLangKeysExistInEnUsJson() throws Exception {
        Path langPath = Path.of("src/main/resources/assets/mcaactivities/lang/en_us.json");
        assertTrue(Files.isRegularFile(langPath));
        JsonObject lang = JsonParser.parseString(Files.readString(langPath, StandardCharsets.UTF_8)).getAsJsonObject();

        Pattern keyPattern = Pattern.compile(
                "\"((?:activity|hud|item|block|screen|msg|command|key|category|interest|personality)\\.mcaactivities\\.[a-z0-9_.]+)\"");
        Set<String> referenced = new TreeSet<>();
        for (Path srcRoot : List.of(Path.of("src/main/java"), Path.of("common-core/src/main/java"))) {
            if (!Files.isDirectory(srcRoot)) continue;
            try (Stream<Path> walk = Files.walk(srcRoot)) {
                for (Path f : walk.filter(p -> p.toString().endsWith(".java")).toList()) {
                    String text = Files.readString(f, StandardCharsets.UTF_8);
                    Matcher m = keyPattern.matcher(text);
                    while (m.find()) {
                        String key = m.group(1);
                        if (!key.endsWith(".")) {
                            referenced.add(key);
                        }
                    }
                }
            }
        }
        assertFalse(referenced.isEmpty());
        List<String> missing = new ArrayList<>();
        for (String key : referenced) {
            if (!lang.has(key)) {
                missing.add(key);
            }
        }
        assertTrue(missing.isEmpty(), "Missing translation keys in en_us.json: " + missing);
    }
}
