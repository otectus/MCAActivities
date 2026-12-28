package dev.otectus.mcaactivities.datapack;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.activity.ActivityRegistryImpl;
import dev.otectus.mcaactivities.core.datapack.DialogueSelector;
import dev.otectus.mcaactivities.core.datapack.SchemaValidator;
import dev.otectus.mcaactivities.core.datapack.StoryEntry;
import dev.otectus.mcaactivities.core.logistics.ItemCategory;
import dev.otectus.mcaactivities.core.logistics.ItemClassificationEngine;
import dev.otectus.mcaactivities.core.logistics.SortingRuleSpec;
import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;
import dev.otectus.mcaactivities.core.lifecycle.AgeEligibility;
import dev.otectus.mcaactivities.core.lifecycle.ParticipantMode;
import dev.otectus.mcaactivities.core.lifecycle.PersistencePolicy;
import dev.otectus.mcaactivities.core.lifecycle.RelationshipRequirement;
import dev.otectus.mcaactivities.core.lifecycle.TimeOfDayWindow;
import dev.otectus.mcaactivities.core.lifecycle.WeatherRequirement;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.io.Reader;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Reloads datapack categories, activities, stories, dialogue, and profession preference defaults cleanly
 * under `data/<namespace>/mcaactivities/*`, validating schemas and safely migrating active state.
 */
public final class ActivitiesDataReloadListener extends SimplePreparableReloadListener<ActivitiesDataReloadListener.ParsedBundle> {
    private static final Gson GSON = new GsonBuilder().create();
    private static final String FOLDER_ROOT = "mcaactivities";

    public record ParsedBundle(
            Set<String> categories,
            List<ActivityDefinitionSpec> definitions,
            List<StoryEntry> stories,
            List<DialogueSelector.DialogueCandidate> dialogue,
            Map<String, Map<String, Double>> professionDefaults,
            List<SortingRuleSpec> sortingRules
    ) {
        public ParsedBundle(Set<String> categories,
                            List<ActivityDefinitionSpec> definitions,
                            List<StoryEntry> stories,
                            List<DialogueSelector.DialogueCandidate> dialogue,
                            Map<String, Map<String, Double>> professionDefaults) {
            this(categories, definitions, stories, dialogue, professionDefaults, List.of());
        }
    }

    private final ActivityRegistryImpl registry;
    private final List<StoryEntry> stories = new ArrayList<>();
    private final DialogueSelector dialogueSelector = new DialogueSelector();
    private final Map<String, Map<String, Double>> professionDefaults = new LinkedHashMap<>();
    private final List<SortingRuleSpec> sortingRules = new ArrayList<>();
    private final Consumer<Map<String, SchemaValidator.ReloadImpact>> reloadImpactHandler;
    private Runnable onSortingReloaded;

    public ActivitiesDataReloadListener(ActivityRegistryImpl registry,
                                        Consumer<Map<String, SchemaValidator.ReloadImpact>> reloadImpactHandler) {
        this.registry = registry;
        this.reloadImpactHandler = reloadImpactHandler;
        seedFallbackStories();
        seedFallbackDialogue();
    }

    public List<StoryEntry> stories() {
        synchronized (stories) {
            return List.copyOf(stories);
        }
    }

    public DialogueSelector dialogueSelector() {
        return dialogueSelector;
    }

    public List<SortingRuleSpec> sortingRules() {
        synchronized (sortingRules) {
            return List.copyOf(sortingRules);
        }
    }

    public void setOnSortingReloaded(Runnable callback) {
        this.onSortingReloaded = callback;
    }

    public Map<String, Double> professionDefaultsFor(String professionId) {
        if (professionId == null || professionId.isBlank()) return Map.of();
        String norm = professionId.trim().toLowerCase(java.util.Locale.ROOT);
        synchronized (professionDefaults) {
            Map<String, Double> exact = professionDefaults.get(norm);
            if (exact != null) return exact;
            if (!norm.contains(":")) {
                Map<String, Double> mc = professionDefaults.get("minecraft:" + norm);
                if (mc != null) return mc;
            } else {
                int colon = norm.lastIndexOf(':');
                Map<String, Double> bare = professionDefaults.get(norm.substring(colon + 1));
                if (bare != null) return bare;
            }
            return Map.of();
        }
    }

    private void seedFallbackStories() {
        synchronized (stories) {
            stories.clear();
            stories.add(new StoryEntry("mcaactivities:old_mill_lantern", StoryEntry.ProvenanceType.FICTIONAL_FOLKTALE,
                    "folktale", "story.mcaactivities.folktale.old_mill.title",
                    List.of("story.mcaactivities.folktale.old_mill.1", "story.mcaactivities.folktale.old_mill.2"), 2, 10));
            stories.add(new StoryEntry("mcaactivities:stone_king", StoryEntry.ProvenanceType.FICTIONAL_FOLKTALE,
                    "folktale", "story.mcaactivities.folktale.stone_king.title",
                    List.of("story.mcaactivities.folktale.stone_king.1", "story.mcaactivities.folktale.stone_king.2"), 2, 10));
            stories.add(new StoryEntry("mcaactivities:patient_carp", StoryEntry.ProvenanceType.FICTIONAL_FOLKTALE,
                    "folktale", "story.mcaactivities.folktale.carp.title",
                    List.of("story.mcaactivities.folktale.carp.1", "story.mcaactivities.folktale.carp.2"), 2, 10));
        }
    }

    private void seedFallbackDialogue() {
        dialogueSelector.clear();
        dialogueSelector.register(new DialogueSelector.DialogueCandidate("dialogue.mcaactivities.active.quiet.1", "quiet", "", "", true, 10));
        dialogueSelector.register(new DialogueSelector.DialogueCandidate("dialogue.mcaactivities.active.quiet.2", "quiet", "", "", true, 10));
        dialogueSelector.register(new DialogueSelector.DialogueCandidate("dialogue.mcaactivities.active.fishing.1", "fishing", "", "", true, 10));
        dialogueSelector.register(new DialogueSelector.DialogueCandidate("dialogue.mcaactivities.active.fishing.2", "fishing", "", "", true, 10));
        dialogueSelector.register(new DialogueSelector.DialogueCandidate("dialogue.mcaactivities.active.meal.1", "meal", "", "", true, 10));
        dialogueSelector.register(new DialogueSelector.DialogueCandidate("dialogue.mcaactivities.active.walk.1", "walk", "", "", true, 10));
        dialogueSelector.register(new DialogueSelector.DialogueCandidate("dialogue.mcaactivities.active.tavern.1", "tavern", "", "", false, 10));
        dialogueSelector.register(new DialogueSelector.DialogueCandidate("dialogue.mcaactivities.chess.capture", "chess_capture", "", "", false, 10));
        dialogueSelector.register(new DialogueSelector.DialogueCandidate("dialogue.mcaactivities.chess.check", "chess_check", "", "", false, 10));
        dialogueSelector.register(new DialogueSelector.DialogueCandidate("dialogue.mcaactivities.chess.end_win", "chess_end_win", "", "", false, 10));
        dialogueSelector.register(new DialogueSelector.DialogueCandidate("dialogue.mcaactivities.chess.end_loss", "chess_end_loss", "", "", false, 10));
        dialogueSelector.register(new DialogueSelector.DialogueCandidate("dialogue.mcaactivities.chess.end_draw", "chess_end_draw", "", "", false, 10));
        dialogueSelector.register(new DialogueSelector.DialogueCandidate("dialogue.mcaactivities.dice.roll_high", "dice_roll_high", "", "", false, 10));
        dialogueSelector.register(new DialogueSelector.DialogueCandidate("dialogue.mcaactivities.dice.end", "dice_end", "", "", false, 10));
    }

    @Override
    protected ParsedBundle prepare(ResourceManager rm, ProfilerFiller profiler) {
        return parseFromResourceManager(rm);
    }

    public static ParsedBundle parseFromResourceManager(ResourceManager rm) {
        Set<String> cats = new LinkedHashSet<>();
        List<ActivityDefinitionSpec> defs = new ArrayList<>();
        List<StoryEntry> parsedStories = new ArrayList<>();
        List<DialogueSelector.DialogueCandidate> parsedDialogue = new ArrayList<>();
        Map<String, Map<String, Double>> parsedProfDefaults = new LinkedHashMap<>();
        List<SortingRuleSpec> parsedSortingRules = new ArrayList<>();

        for (Map.Entry<ResourceLocation, Resource> e : listJson(rm, FOLDER_ROOT + "/categories").entrySet()) {
            try (Reader r = e.getValue().openAsReader()) {
                JsonObject obj = JsonParser.parseReader(r).getAsJsonObject();
                if (obj.has("categories") && obj.get("categories").isJsonArray()) {
                    for (JsonElement el : obj.getAsJsonArray("categories")) {
                        cats.add(el.getAsString());
                    }
                }
            } catch (Exception ex) {
                McaActivitiesMod.LOGGER.warn("Skipping invalid categories datapack {}: {}", e.getKey(), ex.getMessage());
            }
        }

        for (Map.Entry<ResourceLocation, Resource> e : listJson(rm, FOLDER_ROOT + "/activities").entrySet()) {
            try (Reader r = e.getValue().openAsReader()) {
                JsonObject obj = JsonParser.parseReader(r).getAsJsonObject();
                defs.add(parseDefinition(e.getKey(), obj));
            } catch (Exception ex) {
                McaActivitiesMod.LOGGER.warn("Skipping invalid activity datapack {}: {}", e.getKey(), ex.getMessage());
            }
        }

        for (Map.Entry<ResourceLocation, Resource> e : listJson(rm, FOLDER_ROOT + "/stories").entrySet()) {
            try (Reader r = e.getValue().openAsReader()) {
                JsonObject obj = JsonParser.parseReader(r).getAsJsonObject();
                if (obj.has("stories") && obj.get("stories").isJsonArray()) {
                    for (JsonElement el : obj.getAsJsonArray("stories")) {
                        parsedStories.add(parseStory(e.getKey().getNamespace(), el.getAsJsonObject()));
                    }
                }
            } catch (Exception ex) {
                McaActivitiesMod.LOGGER.warn("Skipping invalid story datapack {}: {}", e.getKey(), ex.getMessage());
            }
        }

        for (Map.Entry<ResourceLocation, Resource> e : listJson(rm, FOLDER_ROOT + "/dialogue").entrySet()) {
            try (Reader r = e.getValue().openAsReader()) {
                JsonObject obj = JsonParser.parseReader(r).getAsJsonObject();
                if (obj.has("entries") && obj.get("entries").isJsonArray()) {
                    for (JsonElement el : obj.getAsJsonArray("entries")) {
                        parsedDialogue.add(parseDialogue(el.getAsJsonObject()));
                    }
                }
            } catch (Exception ex) {
                McaActivitiesMod.LOGGER.warn("Skipping invalid dialogue datapack {}: {}", e.getKey(), ex.getMessage());
            }
        }

        for (Map.Entry<ResourceLocation, Resource> e : listJson(rm, FOLDER_ROOT + "/preferences").entrySet()) {
            try (Reader r = e.getValue().openAsReader()) {
                JsonObject obj = JsonParser.parseReader(r).getAsJsonObject();
                if (obj.has("professions") && obj.get("professions").isJsonObject()) {
                    JsonObject profs = obj.getAsJsonObject("professions");
                    for (Map.Entry<String, JsonElement> pe : profs.entrySet()) {
                        if (!pe.getValue().isJsonObject()) continue;
                        Map<String, Double> axes = new LinkedHashMap<>();
                        for (Map.Entry<String, JsonElement> ae : pe.getValue().getAsJsonObject().entrySet()) {
                            if (ae.getValue().isJsonPrimitive() && ae.getValue().getAsJsonPrimitive().isNumber()) {
                                axes.put(ae.getKey(), ae.getValue().getAsDouble());
                            }
                        }
                        if (!axes.isEmpty()) {
                            parsedProfDefaults.put(pe.getKey().trim().toLowerCase(java.util.Locale.ROOT), Map.copyOf(axes));
                        }
                    }
                }
            } catch (Exception ex) {
                McaActivitiesMod.LOGGER.warn("Skipping invalid preferences datapack {}: {}", e.getKey(), ex.getMessage());
            }
        }

        for (Map.Entry<ResourceLocation, Resource> e : listJson(rm, FOLDER_ROOT + "/sorting").entrySet()) {
            try (Reader r = e.getValue().openAsReader()) {
                JsonObject obj = JsonParser.parseReader(r).getAsJsonObject();
                if (obj.has("rules") && obj.get("rules").isJsonArray()) {
                    for (JsonElement el : obj.getAsJsonArray("rules")) {
                        if (el.isJsonObject()) {
                            SortingRuleSpec spec = parseSortingRule(e.getKey(), el.getAsJsonObject());
                            if (spec != null) parsedSortingRules.add(spec);
                        }
                    }
                } else {
                    SortingRuleSpec spec = parseSortingRule(e.getKey(), obj);
                    if (spec != null) parsedSortingRules.add(spec);
                }
            } catch (Exception ex) {
                McaActivitiesMod.LOGGER.warn("Skipping invalid sorting datapack {}: {}", e.getKey(), ex.getMessage());
            }
        }

        return new ParsedBundle(Set.copyOf(cats), List.copyOf(defs), List.copyOf(parsedStories),
                List.copyOf(parsedDialogue), Map.copyOf(parsedProfDefaults),
                ItemClassificationEngine.sortRulesDescending(parsedSortingRules));
    }

    @Override
    protected void apply(ParsedBundle bundle, ResourceManager rm, ProfilerFiller profiler) {
        applyBundle(bundle);
    }

    /** Applies a parsed bundle cleanly without duplicating built-in dialogue or stories (MA-021). */
    public void applyBundle(ParsedBundle bundle) {
        Map<String, ActivityDefinitionSpec> beforeMap = new LinkedHashMap<>();
        for (ActivityDefinitionSpec s : registry.all()) {
            beforeMap.put(s.id(), s);
        }

        registry.replaceDatapackDefinitions(bundle.definitions(), bundle.categories());

        Map<String, SchemaValidator.ReloadImpact> impacts = new LinkedHashMap<>();
        for (Map.Entry<String, ActivityDefinitionSpec> prev : beforeMap.entrySet()) {
            ActivityDefinitionSpec after = registry.get(prev.getKey()).orElse(null);
            SchemaValidator.ReloadImpact imp = SchemaValidator.classifyReload(prev.getValue(), after);
            if (imp != SchemaValidator.ReloadImpact.UNCHANGED) {
                impacts.put(prev.getKey(), imp);
            }
        }
        if (reloadImpactHandler != null && !impacts.isEmpty()) {
            reloadImpactHandler.accept(impacts);
        }

        if (bundle.stories().isEmpty()) {
            seedFallbackStories();
        } else {
            synchronized (stories) {
                Map<String, StoryEntry> dedup = new LinkedHashMap<>();
                for (StoryEntry se : bundle.stories()) dedup.put(se.id(), se);
                stories.clear();
                stories.addAll(dedup.values());
            }
        }

        if (bundle.dialogue().isEmpty()) {
            seedFallbackDialogue();
        } else {
            dialogueSelector.clear();
            for (DialogueSelector.DialogueCandidate c : bundle.dialogue()) {
                dialogueSelector.register(c);
            }
        }

        synchronized (professionDefaults) {
            professionDefaults.clear();
            professionDefaults.putAll(bundle.professionDefaults());
        }

        synchronized (sortingRules) {
            sortingRules.clear();
            sortingRules.addAll(bundle.sortingRules());
        }
        if (onSortingReloaded != null) {
            onSortingReloaded.run();
        }
    }

    public static SortingRuleSpec parseSortingRule(ResourceLocation fileId, JsonObject o) {
        if (o == null) return null;
        String subPath = fileId.getPath();
        int slash = subPath.lastIndexOf('/');
        String stem = slash >= 0 ? subPath.substring(slash + 1) : subPath;
        if (stem.endsWith(".json")) stem = stem.substring(0, stem.length() - 5);
        String id = o.has("id") ? o.get("id").getAsString() : (fileId.getNamespace() + ":" + stem);
        int priority = o.has("priority") ? o.get("priority").getAsInt() : 100;
        boolean enabled = !o.has("enabled") || o.get("enabled").getAsBoolean();

        Set<String> items = readNormalizedStringSet(o, "match_items");
        Set<String> tags = readNormalizedStringSet(o, "match_tags");
        Set<String> namespaces = readNormalizedStringSet(o, "match_namespaces");
        ItemCategory category = o.has("category") ? ItemCategory.parseOrNull(o.get("category").getAsString()) : null;

        List<String> prefBuildings = readStringList(o, "preferred_buildings", List.of());
        List<String> prefRoles = readStringList(o, "preferred_storage_roles", List.of());
        List<String> prefStations = readStringList(o, "preferred_workstations", List.of());
        List<String> prefProfs = readStringList(o, "preferred_professions", List.of());

        Boolean allowCompost = o.has("allow_compost") ? o.get("allow_compost").getAsBoolean() : null;
        Boolean allowDispose = o.has("allow_dispose") ? o.get("allow_dispose").getAsBoolean() : null;
        Boolean protectPreserve = o.has("protect_preserve") ? o.get("protect_preserve").getAsBoolean() : null;
        Boolean ignoreCollection = o.has("ignore_collection") ? o.get("ignore_collection").getAsBoolean() : null;

        return new SortingRuleSpec(id, priority, enabled, items, tags, namespaces, category,
                prefBuildings, prefRoles, prefStations, prefProfs,
                allowCompost, allowDispose, protectPreserve, ignoreCollection);
    }

    private static Set<String> readNormalizedStringSet(JsonObject o, String field) {
        if (!o.has(field) || !o.get(field).isJsonArray()) return Set.of();
        Set<String> out = new LinkedHashSet<>();
        for (JsonElement el : o.getAsJsonArray(field)) {
            if (el.isJsonPrimitive()) {
                String v = el.getAsString().trim().toLowerCase(java.util.Locale.ROOT);
                if (!v.isEmpty()) out.add(v);
            }
        }
        return Set.copyOf(out);
    }

    private static Map<ResourceLocation, Resource> listJson(ResourceManager rm, String folder) {
        return rm.listResources(folder, rl -> rl.getPath().endsWith(".json"));
    }

    public static ActivityDefinitionSpec parseDefinition(ResourceLocation fileId, JsonObject o) {
        String subPath = fileId.getPath();
        int slash = subPath.lastIndexOf('/');
        String stem = slash >= 0 ? subPath.substring(slash + 1) : subPath;
        if (stem.endsWith(".json")) stem = stem.substring(0, stem.length() - 5);
        String id = o.has("id") ? o.get("id").getAsString() : (fileId.getNamespace() + ":" + stem);

        Set<String> categories = readStringSet(o, "categories", Set.of("mcaactivities:everyday_social"));
        String titleKey = o.has("title_key") ? o.get("title_key").getAsString() : ("activity." + id.replace(':', '.'));
        String descKey = o.has("description_key") ? o.get("description_key").getAsString() : (titleKey + ".desc");
        int minP = o.has("min_participants") ? o.get("min_participants").getAsInt() : 2;
        int maxP = o.has("max_participants") ? o.get("max_participants").getAsInt() : 2;

        Set<ParticipantMode> modes = EnumSet.noneOf(ParticipantMode.class);
        if (o.has("participant_modes")) {
            for (JsonElement el : o.getAsJsonArray("participant_modes")) {
                modes.add(ParticipantMode.valueOf(el.getAsString().toUpperCase()));
            }
        }
        if (modes.isEmpty()) modes.add(ParticipantMode.PLAYER_AND_NPC);

        AgeEligibility age = o.has("age_eligibility")
                ? AgeEligibility.valueOf(o.get("age_eligibility").getAsString().toUpperCase())
                : AgeEligibility.ADULTS_AND_TEENS;

        int minHearts = o.has("min_hearts") ? o.get("min_hearts").getAsInt() : -50;
        boolean reqFamily = o.has("requires_family") && o.get("requires_family").getAsBoolean();
        boolean reqRomance = o.has("requires_romance") && o.get("requires_romance").getAsBoolean();
        boolean reqNonHostile = !o.has("requires_non_hostile") || o.get("requires_non_hostile").getAsBoolean();
        RelationshipRequirement relReq = new RelationshipRequirement(minHearts, reqFamily, reqRomance, reqNonHostile);

        List<String> locTypes = readStringList(o, "locations", List.of("village_square"));
        List<String> equipTags = readStringList(o, "required_equipment_tags", List.of());
        WeatherRequirement weather = o.has("weather")
                ? WeatherRequirement.valueOf(o.get("weather").getAsString().toUpperCase())
                : WeatherRequirement.ANY;

        Set<TimeOfDayWindow> times = EnumSet.noneOf(TimeOfDayWindow.class);
        if (o.has("preferred_times")) {
            for (JsonElement el : o.getAsJsonArray("preferred_times")) {
                times.add(TimeOfDayWindow.valueOf(el.getAsString().toUpperCase()));
            }
        }
        if (times.isEmpty()) times.add(TimeOfDayWindow.ANY);

        int minTicks = o.has("min_meaningful_ticks") ? o.get("min_meaningful_ticks").getAsInt() : 200;
        int expTicks = o.has("expected_duration_ticks") ? o.get("expected_duration_ticks").getAsInt() : 1200;
        int maxTicks = o.has("max_duration_ticks") ? o.get("max_duration_ticks").getAsInt() : 3600;
        int cdTicks = o.has("cooldown_ticks") ? o.get("cooldown_ticks").getAsInt() : 1200;
        boolean autoEligible = !o.has("autonomous_eligible") || o.get("autonomous_eligible").getAsBoolean();
        PersistencePolicy policy = o.has("persistence_policy")
                ? PersistencePolicy.valueOf(o.get("persistence_policy").getAsString().toUpperCase())
                : PersistencePolicy.TERMINATE_CLEANLY;
        boolean fixed = o.has("requires_fixed_participants") && o.get("requires_fixed_participants").getAsBoolean();
        double baseWeight = o.has("base_preference_weight") ? o.get("base_preference_weight").getAsDouble() : 1.0;
        List<String> axes = readStringList(o, "preference_axes", List.of("quiet_companionship"));
        double relWeight = o.has("relationship_weight") ? o.get("relationship_weight").getAsDouble() : 0.6;
        double memSig = o.has("memory_significance") ? o.get("memory_significance").getAsDouble() : 0.45;
        String gameId = o.has("tabletop_game_id") ? o.get("tabletop_game_id").getAsString() : "";
        Set<String> reqIntegrations = readStringSet(o, "required_integrations", Set.of());
        int schemaVer = o.has("schema_version") ? o.get("schema_version").getAsInt() : 1;
        boolean enabled = !o.has("enabled") || o.get("enabled").getAsBoolean();

        return new ActivityDefinitionSpec(
                id, categories, titleKey, descKey, minP, maxP, modes, age, relReq, locTypes, equipTags,
                weather, times, minTicks, expTicks, maxTicks, cdTicks, autoEligible, policy, fixed,
                baseWeight, axes, relWeight, memSig, gameId, reqIntegrations, schemaVer, enabled);
    }

    private static StoryEntry parseStory(String ns, JsonObject o) {
        String id = o.get("id").getAsString();
        if (!id.contains(":")) id = ns + ":" + id;
        StoryEntry.ProvenanceType prov = o.has("provenance")
                && "HISTORICAL_EXPERIENCE".equalsIgnoreCase(o.get("provenance").getAsString())
                ? StoryEntry.ProvenanceType.HISTORICAL_EXPERIENCE
                : StoryEntry.ProvenanceType.FICTIONAL_FOLKTALE;
        String category = o.has("category") ? o.get("category").getAsString() : "folktale";
        String titleKey = o.get("title_key").getAsString();
        List<String> lines = new ArrayList<>();
        JsonArray arr = o.getAsJsonArray("lines");
        for (JsonElement el : arr) lines.add(el.getAsString());
        int minP = o.has("min_participants") ? o.get("min_participants").getAsInt() : 2;
        int weight = o.has("weight") ? o.get("weight").getAsInt() : 10;
        return new StoryEntry(id, prov, category, titleKey, lines, minP, weight);
    }

    private static DialogueSelector.DialogueCandidate parseDialogue(JsonObject o) {
        return new DialogueSelector.DialogueCandidate(
                o.get("key").getAsString(),
                o.get("situation").getAsString(),
                o.has("personality") ? o.get("personality").getAsString() : "",
                o.has("relationship") ? o.get("relationship").getAsString() : "",
                !o.has("quiet_friendly") || o.get("quiet_friendly").getAsBoolean(),
                o.has("weight") ? o.get("weight").getAsInt() : 10);
    }

    private static Set<String> readStringSet(JsonObject o, String field, Set<String> fallback) {
        if (!o.has(field) || !o.get(field).isJsonArray()) return fallback;
        Set<String> out = new LinkedHashSet<>();
        for (JsonElement el : o.getAsJsonArray(field)) out.add(el.getAsString());
        return out.isEmpty() ? fallback : Set.copyOf(out);
    }

    private static List<String> readStringList(JsonObject o, String field, List<String> fallback) {
        if (!o.has(field) || !o.get(field).isJsonArray()) return fallback;
        List<String> out = new ArrayList<>();
        for (JsonElement el : o.getAsJsonArray(field)) out.add(el.getAsString());
        return out.isEmpty() ? fallback : List.copyOf(out);
    }
}
