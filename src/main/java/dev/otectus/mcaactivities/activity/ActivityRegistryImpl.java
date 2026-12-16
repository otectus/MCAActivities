package dev.otectus.mcaactivities.activity;

import dev.otectus.mcaactivities.api.McaActivitiesApi;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.datapack.SchemaValidator;
import dev.otectus.mcaactivities.core.lifecycle.ActivityCategoryId;
import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Thread-safe registry for activity definitions, categories, and registered tabletop games.
 */
public final class ActivityRegistryImpl {
    private final Map<String, ActivityDefinitionSpec> builtinDefinitions = new LinkedHashMap<>();
    private final Map<String, ActivityDefinitionSpec> datapackDefinitions = new LinkedHashMap<>();
    private final Set<String> categories = new LinkedHashSet<>(ActivityCategoryId.BUILTIN_CATEGORIES);
    private final Map<String, McaActivitiesApi.TabletopGameDescriptor> games = new LinkedHashMap<>();

    public synchronized void registerBuiltin(ActivityDefinitionSpec spec) {
        builtinDefinitions.put(spec.id(), spec);
    }

    public synchronized void registerCategory(String categoryId) {
        categories.add(ActivityCategoryId.normalize(categoryId));
    }

    public synchronized void registerGame(McaActivitiesApi.TabletopGameDescriptor descriptor) {
        if (descriptor != null && descriptor.gameId() != null) {
            games.put(descriptor.gameId().toString(), descriptor);
        }
    }

    public synchronized void replaceDatapackDefinitions(List<ActivityDefinitionSpec> entries,
                                                        Set<String> extraCategories) {
        datapackDefinitions.clear();
        for (String cat : extraCategories) {
            registerCategory(cat);
        }
        for (ActivityDefinitionSpec spec : entries) {
            SchemaValidator.ValidationReport report = SchemaValidator.validateDefinition(
                    spec, categories, games.keySet());
            if (report.isValid()) {
                datapackDefinitions.put(spec.id(), spec);
            }
        }
    }

    public synchronized Optional<ActivityDefinitionSpec> get(String id) {
        if (id == null) return Optional.empty();
        ActivityDefinitionSpec raw = datapackDefinitions.getOrDefault(id, builtinDefinitions.get(id));
        if (raw == null) return Optional.empty();
        if (isConfigDisabled(id)) {
            return Optional.of(new ActivityDefinitionSpec(
                    raw.id(), raw.categories(), raw.titleKey(), raw.descriptionKey(),
                    raw.minParticipants(), raw.maxParticipants(), raw.supportedModes(),
                    raw.ageEligibility(), raw.relationshipRequirement(), raw.preferredLocationTypes(),
                    raw.requiredEquipmentTags(), raw.weatherRequirement(), raw.preferredTimes(),
                    raw.minMeaningfulTicks(), raw.expectedDurationTicks(), raw.maxDurationTicks(),
                    raw.cooldownTicks(), raw.autonomousEligible(), raw.persistencePolicy(),
                    raw.requiresFixedParticipants(), raw.basePreferenceWeight(), raw.preferenceAxes(),
                    raw.relationshipWeight(), raw.memorySignificance(), raw.tabletopGameId(),
                    raw.requiredIntegrations(), raw.schemaVersion(), false));
        }
        return Optional.of(raw);
    }

    public synchronized List<ActivityDefinitionSpec> all() {
        Map<String, ActivityDefinitionSpec> merged = new LinkedHashMap<>(builtinDefinitions);
        merged.putAll(datapackDefinitions);
        List<ActivityDefinitionSpec> out = new ArrayList<>(merged.size());
        for (String id : merged.keySet()) {
            get(id).ifPresent(out::add);
        }
        return out;
    }

    public synchronized Set<String> categories() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(categories));
    }

    public synchronized Collection<McaActivitiesApi.TabletopGameDescriptor> games() {
        return List.copyOf(games.values());
    }

    public synchronized Set<String> gameIds() {
        return Set.copyOf(games.keySet());
    }

    private static boolean isConfigDisabled(String id) {
        try {
            if (!ActivitiesConfig.COMMON.enableDiceGame.get() && id.equals("mcaactivities:tavern_dice")) {
                return true;
            }
            return ActivitiesConfig.COMMON.disabledActivities.get().contains(id);
        } catch (IllegalStateException ignored) {
            return false; // Before config loaded (e.g. unit tests)
        }
    }
}
