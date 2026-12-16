package dev.otectus.mcaactivities.core.datapack;

import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Validates datapack activity definitions and classifies reload compatibility.
 */
public final class SchemaValidator {
    public static final int SUPPORTED_SCHEMA_VERSION = 1;
    public static final int MAX_PARTICIPANTS_HARD_CAP = 16;
    public static final int MAX_DURATION_HARD_CAP = 24000;

    private SchemaValidator() {}

    public enum ReloadImpact {
        UNCHANGED,
        COMPATIBLE_UPDATE,
        INCOMPATIBLE_CANCEL
    }

    public record ValidationReport(List<String> errors, List<String> warnings) {
        public boolean isValid() {
            return errors.isEmpty();
        }
    }

    public static ValidationReport validateDefinition(ActivityDefinitionSpec spec, Set<String> registeredCategories,
                                                      Set<String> registeredGames) {
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        if (spec.schemaVersion() != SUPPORTED_SCHEMA_VERSION) {
            errors.add("Unsupported schema_version " + spec.schemaVersion() + " on " + spec.id()
                    + " (expected " + SUPPORTED_SCHEMA_VERSION + ")");
        }
        if (spec.id().isBlank() || !spec.id().contains(":")) {
            errors.add("Activity id must be namespaced: '" + spec.id() + "'");
        }
        if (spec.minParticipants() < 1 || spec.maxParticipants() > MAX_PARTICIPANTS_HARD_CAP) {
            errors.add("Participant bounds out of allowed range 1.." + MAX_PARTICIPANTS_HARD_CAP + " on " + spec.id());
        }
        if (spec.maxDurationTicks() > MAX_DURATION_HARD_CAP) {
            errors.add("maxDurationTicks exceeds safety cap " + MAX_DURATION_HARD_CAP + " on " + spec.id());
        }
        if (spec.minMeaningfulTicks() > spec.expectedDurationTicks()) {
            warnings.add("minMeaningfulTicks > expectedDurationTicks on " + spec.id());
        }
        for (String cat : spec.categories()) {
            if (!registeredCategories.contains(cat)) {
                warnings.add("Unknown category '" + cat + "' referenced by " + spec.id());
            }
        }
        if (spec.supportsTabletopGame() && !registeredGames.contains(spec.tabletopGameId())) {
            errors.add("Missing tabletopGameId '" + spec.tabletopGameId() + "' referenced by " + spec.id());
        }
        return new ValidationReport(List.copyOf(errors), List.copyOf(warnings));
    }

    public static ReloadImpact classifyReload(ActivityDefinitionSpec before, ActivityDefinitionSpec after) {
        if (after == null || !after.enabled()) {
            return ReloadImpact.INCOMPATIBLE_CANCEL;
        }
        if (before == null) {
            return ReloadImpact.COMPATIBLE_UPDATE;
        }
        if (before.equals(after)) {
            return ReloadImpact.UNCHANGED;
        }
        if (before.requiresFixedParticipants() != after.requiresFixedParticipants()
                || !String.valueOf(before.tabletopGameId()).equals(String.valueOf(after.tabletopGameId()))
                || after.maxParticipants() < before.minParticipants()) {
            return ReloadImpact.INCOMPATIBLE_CANCEL;
        }
        return ReloadImpact.COMPATIBLE_UPDATE;
    }
}
