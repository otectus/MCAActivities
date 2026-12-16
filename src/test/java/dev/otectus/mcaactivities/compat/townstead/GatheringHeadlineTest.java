package dev.otectus.mcaactivities.compat.townstead;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class GatheringHeadlineTest {
    @Test
    void builtInHeadlinesHaveOnlyNameArgumentsAndMatchingTriggers() throws Exception {
        try (var en = getClass().getResourceAsStream("/assets/mcaactivities/lang/en_us.json")) {
            var lang = JsonParser.parseReader(new InputStreamReader(en, StandardCharsets.UTF_8)).getAsJsonObject();
            for (String name : TownsteadBridge.GROUP_HEADLINES) {
                String title = "activity.mcaactivities." + name;
                assertTrue(lang.has(title));
                String trigger = TownsteadBridge.gatheringTrigger("mcaactivities:" + name, title);
                try (var in = getClass().getResourceAsStream("/data/mcaactivities/chronicle_event/gathering_" + name + ".json")) {
                    var doc = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                    assertEquals(trigger, doc.getAsJsonObject("trigger").get("key").getAsString());
                    var display = doc.getAsJsonObject("display");
                    String key = display.getAsJsonObject("headline").get("translate").getAsString();
                    assertEquals(2, display.getAsJsonArray("params").size());
                    assertEquals(2, lang.get(key).getAsString().split("%s", -1).length - 1);
                }
            }
        }
        assertEquals(TownsteadBridge.GATHERING_KEY, TownsteadBridge.gatheringTrigger("other:picnic", "custom"));
    }
}
