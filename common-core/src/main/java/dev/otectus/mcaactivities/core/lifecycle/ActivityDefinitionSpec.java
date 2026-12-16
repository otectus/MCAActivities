package dev.otectus.mcaactivities.core.lifecycle;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable metadata & behavioral contract for a registered activity definition.
 */
public record ActivityDefinitionSpec(
        String id,
        Set<String> categories,
        String titleKey,
        String descriptionKey,
        int minParticipants,
        int maxParticipants,
        Set<ParticipantMode> supportedModes,
        AgeEligibility ageEligibility,
        RelationshipRequirement relationshipRequirement,
        List<String> preferredLocationTypes,
        List<String> requiredEquipmentTags,
        WeatherRequirement weatherRequirement,
        Set<TimeOfDayWindow> preferredTimes,
        int minMeaningfulTicks,
        int expectedDurationTicks,
        int maxDurationTicks,
        int cooldownTicks,
        boolean autonomousEligible,
        PersistencePolicy persistencePolicy,
        boolean requiresFixedParticipants,
        double basePreferenceWeight,
        List<String> preferenceAxes,
        double relationshipWeight,
        double memorySignificance,
        String tabletopGameId,
        Set<String> requiredIntegrations,
        int schemaVersion,
        boolean enabled
) {
    public ActivityDefinitionSpec {
        Objects.requireNonNull(id, "id");
        categories = Set.copyOf(categories);
        supportedModes = Set.copyOf(supportedModes);
        preferredLocationTypes = List.copyOf(preferredLocationTypes);
        requiredEquipmentTags = List.copyOf(requiredEquipmentTags);
        preferredTimes = Set.copyOf(preferredTimes);
        preferenceAxes = List.copyOf(preferenceAxes);
        requiredIntegrations = Set.copyOf(requiredIntegrations);
        if (minParticipants < 1 || maxParticipants < minParticipants) {
            throw new IllegalArgumentException("Invalid participant bounds for " + id + ": " + minParticipants + ".." + maxParticipants);
        }
        if (expectedDurationTicks < 20) {
            throw new IllegalArgumentException("Expected duration too small for " + id);
        }
    }

    public boolean supportsTabletopGame() {
        return tabletopGameId != null && !tabletopGameId.isBlank();
    }

    public boolean supportsMode(ParticipantMode mode) {
        return supportedModes.contains(mode);
    }

    public boolean isPreferredTime(long dayTime) {
        if (preferredTimes.isEmpty() || preferredTimes.contains(TimeOfDayWindow.ANY)) {
            return true;
        }
        for (TimeOfDayWindow window : preferredTimes) {
            if (window.matchesWorldTime(dayTime)) {
                return true;
            }
        }
        return false;
    }
}
