package dev.otectus.mcaactivities.compat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.otectus.mcaactivities.compat.townstead.TownsteadDeepBridge;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies fishing equipment tag coverage (Forge 1.20.1) and Legendary Survival Overhaul 2.4.7
 * canteen NBT key reading, writing, legacy fallback, purification, and sip depletion.
 */
class FishingAndLsoCompatTest {

    private static Map<String, Boolean> readTagEntries(String resourcePath) throws Exception {
        try (Reader in = new InputStreamReader(Objects.requireNonNull(
                FishingAndLsoCompatTest.class.getResourceAsStream(resourcePath), resourcePath), StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(in).getAsJsonObject();
            assertFalse(root.has("replace") && root.get("replace").getAsBoolean(),
                    "fishing_equipment tag must not replace datapack additions");
            JsonArray values = root.getAsJsonArray("values");
            assertNotNull(values, "values array missing in " + resourcePath);
            Map<String, Boolean> entries = new HashMap<>();
            for (JsonElement el : values) {
                if (el.isJsonPrimitive()) {
                    entries.put(el.getAsString(), true);
                } else if (el.isJsonObject()) {
                    JsonObject obj = el.getAsJsonObject();
                    String id = obj.get("id").getAsString();
                    boolean required = !obj.has("required") || obj.get("required").getAsBoolean();
                    entries.put(id, required);
                }
            }
            return entries;
        }
    }

    @Test
    void fishingEquipmentTagIncludesVanillaForgeConventionAndHandsOnFishing() throws Exception {
        Map<String, Boolean> entries = readTagEntries("/data/mcaactivities/tags/items/fishing_equipment.json");
        assertEquals(Boolean.TRUE, entries.get("minecraft:fishing_rod"),
                "Vanilla fishing rod must be present and required");
        assertEquals(Boolean.FALSE, entries.get("#forge:tools/fishing_rods"),
                "Forge fishing rods convention tag must be included as optional");
        assertEquals(Boolean.FALSE, entries.get("handson_fishing:rod"),
                "Hands-On Fishing rod must be included as optional");
    }

    @Test
    void lsoCanteenFillPurifyAndSipUseRealNamespacedKeys() {
        CompoundTag tag = new CompoundTag();
        assertEquals(0, TownsteadDeepBridge.readLsoCanteenCapacity(tag));
        assertFalse(TownsteadDeepBridge.isLsoCanteenImpureTag(tag));

        // Fill from non-clean water source writes real LSO 2.4.7 namespaced keys.
        TownsteadDeepBridge.writeLsoCanteenFilled(tag, 10, false);
        assertEquals(10, tag.getInt(TownsteadDeepBridge.LSO_HYDRATION_CAPACITY_KEY));
        assertEquals("normal", tag.getString(TownsteadDeepBridge.LSO_HYDRATION_PURITY_KEY));
        assertFalse(tag.contains(TownsteadDeepBridge.LEGACY_CANTEEN_CAPACITY_KEY));
        assertFalse(tag.contains(TownsteadDeepBridge.LEGACY_CANTEEN_PURITY_KEY));
        assertEquals(10, TownsteadDeepBridge.readLsoCanteenCapacity(tag));
        assertEquals("normal", TownsteadDeepBridge.readLsoCanteenPurity(tag));
        assertTrue(TownsteadDeepBridge.isLsoCanteenImpureTag(tag));

        // Purifying upgrades purity to "purified" while preserving capacity.
        assertTrue(TownsteadDeepBridge.writeLsoCanteenPurified(tag));
        assertEquals(10, tag.getInt(TownsteadDeepBridge.LSO_HYDRATION_CAPACITY_KEY));
        assertEquals("purified", tag.getString(TownsteadDeepBridge.LSO_HYDRATION_PURITY_KEY));
        assertFalse(TownsteadDeepBridge.isLsoCanteenImpureTag(tag));
        // Already purified canteen should not purify again.
        assertFalse(TownsteadDeepBridge.writeLsoCanteenPurified(tag));

        // Clean-source fill writes "purified" directly.
        CompoundTag cleanTag = new CompoundTag();
        TownsteadDeepBridge.writeLsoCanteenFilled(cleanTag, 20, true);
        assertEquals(20, cleanTag.getInt(TownsteadDeepBridge.LSO_HYDRATION_CAPACITY_KEY));
        assertEquals("purified", cleanTag.getString(TownsteadDeepBridge.LSO_HYDRATION_PURITY_KEY));
        assertFalse(TownsteadDeepBridge.isLsoCanteenImpureTag(cleanTag));

        // Sipping decrements capacity and removes purity tag when emptied (matching LSO CanteenItem#shrinkCapacity).
        CompoundTag sipTag = new CompoundTag();
        TownsteadDeepBridge.writeLsoCanteenFilled(sipTag, 2, true);
        assertTrue(TownsteadDeepBridge.writeLsoCanteenSipConsumed(sipTag));
        assertEquals(1, sipTag.getInt(TownsteadDeepBridge.LSO_HYDRATION_CAPACITY_KEY));
        assertEquals("purified", sipTag.getString(TownsteadDeepBridge.LSO_HYDRATION_PURITY_KEY));

        assertTrue(TownsteadDeepBridge.writeLsoCanteenSipConsumed(sipTag));
        assertEquals(0, sipTag.getInt(TownsteadDeepBridge.LSO_HYDRATION_CAPACITY_KEY));
        assertFalse(sipTag.contains(TownsteadDeepBridge.LSO_HYDRATION_PURITY_KEY),
                "Emptying a canteen must remove HydrationPurity so LSO treats it as empty");
        assertFalse(TownsteadDeepBridge.writeLsoCanteenSipConsumed(sipTag),
                "Sipping an empty canteen must return false");
    }

    @Test
    void lsoCanteenReadsLegacyKeysAndMigratesToNamespacedKeysOnMutation() {
        CompoundTag legacy = new CompoundTag();
        legacy.putInt(TownsteadDeepBridge.LEGACY_CANTEEN_CAPACITY_KEY, 4);
        legacy.putString(TownsteadDeepBridge.LEGACY_CANTEEN_PURITY_KEY, "normal");

        assertEquals(4, TownsteadDeepBridge.readLsoCanteenCapacity(legacy));
        assertEquals("normal", TownsteadDeepBridge.readLsoCanteenPurity(legacy));
        assertTrue(TownsteadDeepBridge.isLsoCanteenImpureTag(legacy));

        // Purifying migrates legacy keys to LSO namespaced keys cleanly.
        assertTrue(TownsteadDeepBridge.writeLsoCanteenPurified(legacy));
        assertEquals(4, legacy.getInt(TownsteadDeepBridge.LSO_HYDRATION_CAPACITY_KEY));
        assertEquals("purified", legacy.getString(TownsteadDeepBridge.LSO_HYDRATION_PURITY_KEY));
        assertFalse(legacy.contains(TownsteadDeepBridge.LEGACY_CANTEEN_CAPACITY_KEY));
        assertFalse(legacy.contains(TownsteadDeepBridge.LEGACY_CANTEEN_PURITY_KEY));

        // Explicit namespaced zero must override any stale legacy Capacity value.
        CompoundTag emptied = new CompoundTag();
        emptied.putInt(TownsteadDeepBridge.LSO_HYDRATION_CAPACITY_KEY, 0);
        emptied.putInt(TownsteadDeepBridge.LEGACY_CANTEEN_CAPACITY_KEY, 5);
        assertEquals(0, TownsteadDeepBridge.readLsoCanteenCapacity(emptied));
        assertFalse(TownsteadDeepBridge.isLsoCanteenImpureTag(emptied));
    }
}
