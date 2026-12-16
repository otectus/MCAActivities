package dev.otectus.mcaactivities.core.lifecycle;

import java.util.List;
import java.util.Locale;

/**
 * Reusable activity category identifiers. External integrations and datapacks may register custom IDs.
 */
public final class ActivityCategoryId {
    public static final String EVERYDAY_SOCIAL = "mcaactivities:everyday_social";
    public static final String OUTDOOR_RECREATION = "mcaactivities:outdoor_recreation";
    public static final String INDOOR_RECREATION = "mcaactivities:indoor_recreation";
    public static final String TABLETOP_GAMES = "mcaactivities:tabletop_games";
    public static final String FAMILY = "mcaactivities:family";
    public static final String ROMANTIC = "mcaactivities:romantic";
    public static final String GROUP_GATHERINGS = "mcaactivities:group_gatherings";
    public static final String COMMUNITY_RECREATION = "mcaactivities:community_recreation";
    public static final String PROFESSIONAL_LEISURE = "mcaactivities:professional_leisure";
    public static final String CULTURAL = "mcaactivities:cultural";

    public static final List<String> BUILTIN_CATEGORIES = List.of(
            EVERYDAY_SOCIAL,
            OUTDOOR_RECREATION,
            INDOOR_RECREATION,
            TABLETOP_GAMES,
            FAMILY,
            ROMANTIC,
            GROUP_GATHERINGS,
            COMMUNITY_RECREATION,
            PROFESSIONAL_LEISURE,
            CULTURAL
    );

    private ActivityCategoryId() {}

    public static String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Category ID cannot be blank");
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        return trimmed.contains(":") ? trimmed : "mcaactivities:" + trimmed;
    }
}
