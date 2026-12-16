package dev.otectus.mcaactivities.compat;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.otectus.mcaactivities.compat.townstead.TownsteadBridge;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Townstead drops an emitted chronicle silently unless a shipped template listens to exactly that key. */
class TownsteadChronicleTemplateTest {
    /** The two roles Townstead fills from the emitted actors, and the parameter this mod supplies. */
    private static final Set<String> SUPPLIED = Set.of("host", "guest", "activity");

    private static JsonObject json(String path) throws Exception {
        try (Reader in = new InputStreamReader(Objects.requireNonNull(
                TownsteadChronicleTemplateTest.class.getResourceAsStream(path), path), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        }
    }

    @Test
    void theEmittedKeyHasATemplate() throws Exception {
        JsonObject template = json("/data/mcaactivities/chronicle_event/gathering.json");
        assertEquals("townstead:chronicle_event/v1", template.get("schema").getAsString());
        assertEquals("external", template.getAsJsonObject("trigger").get("type").getAsString());
        assertEquals(TownsteadBridge.GATHERING_KEY, template.getAsJsonObject("trigger").get("key").getAsString());
    }

    @Test
    void theHeadlineOnlyNamesWhatIsSupplied() throws Exception {
        JsonObject display = json("/data/mcaactivities/chronicle_event/gathering.json").getAsJsonObject("display");
        JsonArray params = display.getAsJsonArray("params");
        params.forEach(p -> assertTrue(SUPPLIED.contains(p.getAsString()), p.getAsString()));
        String headline = json("/assets/mcaactivities/lang/en_us.json")
                .get(display.getAsJsonObject("headline").get("translate").getAsString()).getAsString();
        assertEquals(params.size(), headline.split("%s", -1).length - 1, headline);
    }
}
