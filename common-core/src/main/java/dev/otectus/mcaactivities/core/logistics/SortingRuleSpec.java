package dev.otectus.mcaactivities.core.logistics;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Data-driven item sorting and routing rule loaded from {@code data/<namespace>/mcaactivities/sorting/*.json}.
 * Allows modpacks and server owners to classify modded items and override storage destinations cleanly.
 */
public record SortingRuleSpec(
        String id,
        int priority,
        boolean enabled,
        Set<String> matchItems,
        Set<String> matchTags,
        Set<String> matchNamespaces,
        ItemCategory categoryOverride,
        List<String> preferredBuildings,
        List<String> preferredStorageRoles,
        List<String> preferredWorkstations,
        List<String> preferredProfessions,
        Boolean allowCompost,
        Boolean allowDispose,
        Boolean protectPreserve,
        Boolean ignoreCollection
) {
    public SortingRuleSpec {
        id = id == null ? "" : id.trim();
        matchItems = matchItems == null ? Set.of() : Set.copyOf(matchItems);
        matchTags = matchTags == null ? Set.of() : Set.copyOf(matchTags);
        matchNamespaces = matchNamespaces == null ? Set.of() : Set.copyOf(matchNamespaces);
        preferredBuildings = preferredBuildings == null ? List.of() : List.copyOf(preferredBuildings);
        preferredStorageRoles = preferredStorageRoles == null ? List.of() : List.copyOf(preferredStorageRoles);
        preferredWorkstations = preferredWorkstations == null ? List.of() : List.copyOf(preferredWorkstations);
        preferredProfessions = preferredProfessions == null ? List.of() : List.copyOf(preferredProfessions);
    }

    public boolean matches(String itemId, String namespace, Set<String> itemTags) {
        if (!enabled) return false;
        if (matchItems.isEmpty() && matchTags.isEmpty() && matchNamespaces.isEmpty()) {
            return false;
        }
        String normId = itemId == null ? "" : itemId.toLowerCase(Locale.ROOT);
        String normNs = namespace == null ? "" : namespace.toLowerCase(Locale.ROOT);
        if (!matchItems.isEmpty() && matchItems.contains(normId)) {
            return true;
        }
        if (!matchNamespaces.isEmpty() && matchNamespaces.contains(normNs)) {
            return true;
        }
        if (!matchTags.isEmpty() && itemTags != null && !itemTags.isEmpty()) {
            for (String tag : matchTags) {
                String clean = tag.startsWith("#") ? tag.substring(1) : tag;
                if (itemTags.contains(clean.toLowerCase(Locale.ROOT))) {
                    return true;
                }
            }
        }
        return false;
    }
}
