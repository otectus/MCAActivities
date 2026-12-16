package dev.otectus.mcaactivities.core.lifecycle;

import java.util.List;
import java.util.Locale;

/**
 * Built-in recreational preference axes. Datapacks and addons can define additional axes.
 */
public final class PreferenceAxis {
    public static final String FISHING = "fishing";
    public static final String WALKING = "walking";
    public static final String NATURE = "nature";
    public static final String GARDENING = "gardening";
    public static final String READING = "reading";
    public static final String STORYTELLING = "storytelling";
    public static final String MUSIC = "music";
    public static final String SOCIAL_GATHERINGS = "social_gatherings";
    public static final String QUIET_COMPANIONSHIP = "quiet_companionship";
    public static final String COMPETITIVE_GAMES = "competitive_games";
    public static final String CHESS = "chess";
    public static final String DICE = "dice";
    public static final String FOOD_AND_COOKING = "food_and_cooking";
    public static final String EXPLORATION = "exploration";
    public static final String OUTDOOR_RECREATION = "outdoor_recreation";

    public static final List<String> ALL_BUILTIN = List.of(
            FISHING, WALKING, NATURE, GARDENING, READING, STORYTELLING, MUSIC,
            SOCIAL_GATHERINGS, QUIET_COMPANIONSHIP, COMPETITIVE_GAMES, CHESS, DICE,
            FOOD_AND_COOKING, EXPLORATION, OUTDOOR_RECREATION
    );

    private PreferenceAxis() {}

    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.trim().toLowerCase(Locale.ROOT);
    }
}
