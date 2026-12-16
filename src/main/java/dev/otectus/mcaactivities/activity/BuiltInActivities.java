package dev.otectus.mcaactivities.activity;

import dev.otectus.mcaactivities.api.McaActivitiesApi;
import dev.otectus.mcaactivities.core.game.TabletopGameId;
import dev.otectus.mcaactivities.core.lifecycle.ActivityCategoryId;
import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;
import dev.otectus.mcaactivities.core.lifecycle.AgeEligibility;
import dev.otectus.mcaactivities.core.lifecycle.ParticipantMode;
import dev.otectus.mcaactivities.core.lifecycle.PersistencePolicy;
import dev.otectus.mcaactivities.core.lifecycle.PreferenceAxis;
import dev.otectus.mcaactivities.core.lifecycle.RelationshipRequirement;
import dev.otectus.mcaactivities.core.lifecycle.TimeOfDayWindow;
import dev.otectus.mcaactivities.core.lifecycle.WeatherRequirement;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Set;

/**
 * Populates all 11 built-in everyday/outdoor/social activities and 4 tabletop games for v0.1.0.
 */
public final class BuiltInActivities {
    private BuiltInActivities() {}

    public static void registerDefaults(ActivityRegistryImpl registry) {
        // Games
        registry.registerGame(new McaActivitiesApi.TabletopGameDescriptor(
                ResourceLocation.fromNamespaceAndPath("mcaactivities", "chess"), "activity.mcaactivities.chess", 2, 2, true, true));
        registry.registerGame(new McaActivitiesApi.TabletopGameDescriptor(
                ResourceLocation.fromNamespaceAndPath("mcaactivities", "tavern_dice"), "activity.mcaactivities.tavern_dice", 2, 6, true, true));
        registry.registerGame(new McaActivitiesApi.TabletopGameDescriptor(
                ResourceLocation.fromNamespaceAndPath("mcaactivities", "connect_four"), "activity.mcaactivities.connect_four", 2, 2, true, true));
        registry.registerGame(new McaActivitiesApi.TabletopGameDescriptor(
                ResourceLocation.fromNamespaceAndPath("mcaactivities", "tic_tac_toe"), "activity.mcaactivities.tic_tac_toe", 2, 2, true, true));

        // 1. Sit Together
        registry.registerBuiltin(spec("mcaactivities:sit_together",
                Set.of(ActivityCategoryId.EVERYDAY_SOCIAL, ActivityCategoryId.INDOOR_RECREATION),
                2, 4, Set.of(ParticipantMode.PLAYER_AND_NPC, ParticipantMode.PLAYER_AND_GROUP, ParticipantMode.NPC_AUTONOMOUS),
                AgeEligibility.FAMILY_ALL_AGES, RelationshipRequirement.CASUAL,
                List.of("seating", "home", "tavern", "garden"), List.of(),
                WeatherRequirement.SHELTERED_OR_CLEAR, Set.of(TimeOfDayWindow.ANY),
                300, 1200, 4800, 400, true, PersistencePolicy.TERMINATE_CLEANLY, false,
                0.55, List.of(PreferenceAxis.QUIET_COMPANIONSHIP, PreferenceAxis.SOCIAL_GATHERINGS),
                0.55, 0.35, ""));

        // 2. Take a Walk
        registry.registerBuiltin(spec("mcaactivities:take_a_walk",
                Set.of(ActivityCategoryId.EVERYDAY_SOCIAL, ActivityCategoryId.OUTDOOR_RECREATION, ActivityCategoryId.ROMANTIC),
                2, 4, Set.of(ParticipantMode.PLAYER_AND_NPC, ParticipantMode.PLAYER_AND_GROUP, ParticipantMode.NPC_AUTONOMOUS),
                AgeEligibility.FAMILY_ALL_AGES, RelationshipRequirement.CASUAL,
                List.of("walk_path", "garden", "village_square", "scenic_overlook"), List.of(),
                WeatherRequirement.NOT_THUNDERING, Set.of(TimeOfDayWindow.MORNING, TimeOfDayWindow.AFTERNOON, TimeOfDayWindow.EVENING),
                360, 1600, 4800, 600, true, PersistencePolicy.TERMINATE_CLEANLY, false,
                0.60, List.of(PreferenceAxis.WALKING, PreferenceAxis.NATURE, PreferenceAxis.OUTDOOR_RECREATION),
                0.65, 0.45, ""));

        // 3. Share a Meal
        registry.registerBuiltin(spec("mcaactivities:share_meal",
                Set.of(ActivityCategoryId.EVERYDAY_SOCIAL, ActivityCategoryId.FAMILY, ActivityCategoryId.COMMUNITY_RECREATION),
                2, 6, Set.of(ParticipantMode.PLAYER_AND_NPC, ParticipantMode.PLAYER_AND_GROUP, ParticipantMode.MIXED_GROUP, ParticipantMode.NPC_AUTONOMOUS),
                AgeEligibility.FAMILY_ALL_AGES, RelationshipRequirement.CASUAL,
                List.of("dining_area", "tavern", "home", "picnic"), List.of("mcaactivities:meal_foods"),
                WeatherRequirement.SHELTERED_OR_CLEAR, Set.of(TimeOfDayWindow.ANY),
                300, 1200, 3600, 800, true, PersistencePolicy.TERMINATE_CLEANLY, false,
                0.65, List.of(PreferenceAxis.FOOD_AND_COOKING, PreferenceAxis.SOCIAL_GATHERINGS),
                0.75, 0.55, ""));

        // 4. Quiet Companionship
        registry.registerBuiltin(spec("mcaactivities:quiet_companionship",
                Set.of(ActivityCategoryId.EVERYDAY_SOCIAL, ActivityCategoryId.ROMANTIC, ActivityCategoryId.INDOOR_RECREATION),
                2, 2, Set.of(ParticipantMode.PLAYER_AND_NPC, ParticipantMode.NPC_AUTONOMOUS),
                AgeEligibility.ADULTS_AND_TEENS, RelationshipRequirement.FRIENDLY,
                List.of("seating", "campfire", "garden", "home"), List.of(),
                WeatherRequirement.ANY, Set.of(TimeOfDayWindow.ANY),
                400, 1600, 6000, 600, true, PersistencePolicy.TERMINATE_CLEANLY, false,
                0.55, List.of(PreferenceAxis.QUIET_COMPANIONSHIP, PreferenceAxis.NATURE),
                0.70, 0.50, ""));

        // 5. Fishing Together
        registry.registerBuiltin(spec("mcaactivities:fishing_together",
                Set.of(ActivityCategoryId.OUTDOOR_RECREATION, ActivityCategoryId.EVERYDAY_SOCIAL),
                1, 4, Set.of(ParticipantMode.SOLO_NPC, ParticipantMode.PLAYER_AND_NPC, ParticipantMode.PLAYER_AND_GROUP, ParticipantMode.NPC_AUTONOMOUS),
                AgeEligibility.ADULTS_AND_TEENS, RelationshipRequirement.CASUAL,
                List.of("fishing"), List.of("mcaactivities:fishing_equipment"),
                WeatherRequirement.NOT_THUNDERING, Set.of(TimeOfDayWindow.MORNING, TimeOfDayWindow.AFTERNOON, TimeOfDayWindow.SUNSET),
                400, 2400, 7200, 800, true, PersistencePolicy.TERMINATE_CLEANLY, false,
                0.60, List.of(PreferenceAxis.FISHING, PreferenceAxis.OUTDOOR_RECREATION, PreferenceAxis.QUIET_COMPANIONSHIP),
                0.75, 0.65, ""));

        // 6. Picnic
        registry.registerBuiltin(spec("mcaactivities:picnic",
                Set.of(ActivityCategoryId.OUTDOOR_RECREATION, ActivityCategoryId.FAMILY, ActivityCategoryId.ROMANTIC),
                2, 6, Set.of(ParticipantMode.PLAYER_AND_NPC, ParticipantMode.PLAYER_AND_GROUP, ParticipantMode.MIXED_GROUP, ParticipantMode.NPC_AUTONOMOUS),
                AgeEligibility.FAMILY_ALL_AGES, RelationshipRequirement.CASUAL,
                List.of("picnic", "garden", "scenic_overlook"), List.of(),
                WeatherRequirement.CLEAR, Set.of(TimeOfDayWindow.MORNING, TimeOfDayWindow.AFTERNOON),
                360, 1800, 4800, 900, true, PersistencePolicy.TERMINATE_CLEANLY, false,
                0.60, List.of(PreferenceAxis.FOOD_AND_COOKING, PreferenceAxis.NATURE, PreferenceAxis.OUTDOOR_RECREATION),
                0.80, 0.70, ""));

        // 7. Scenic Relaxation
        registry.registerBuiltin(spec("mcaactivities:scenic_relaxation",
                Set.of(ActivityCategoryId.OUTDOOR_RECREATION, ActivityCategoryId.ROMANTIC),
                1, 3, Set.of(ParticipantMode.SOLO_NPC, ParticipantMode.PLAYER_AND_NPC, ParticipantMode.NPC_AUTONOMOUS),
                AgeEligibility.ADULTS_AND_TEENS, RelationshipRequirement.CASUAL,
                List.of("scenic_overlook", "garden", "fishing"), List.of(),
                WeatherRequirement.CLEAR, Set.of(TimeOfDayWindow.SUNRISE, TimeOfDayWindow.SUNSET, TimeOfDayWindow.AFTERNOON),
                300, 1400, 3600, 700, true, PersistencePolicy.TERMINATE_CLEANLY, false,
                0.55, List.of(PreferenceAxis.NATURE, PreferenceAxis.QUIET_COMPANIONSHIP, PreferenceAxis.OUTDOOR_RECREATION),
                0.65, 0.60, ""));

        // 8. Campfire Gathering
        registry.registerBuiltin(spec("mcaactivities:campfire_gathering",
                Set.of(ActivityCategoryId.GROUP_GATHERINGS, ActivityCategoryId.OUTDOOR_RECREATION, ActivityCategoryId.COMMUNITY_RECREATION),
                2, 6, Set.of(ParticipantMode.PLAYER_AND_GROUP, ParticipantMode.MIXED_GROUP, ParticipantMode.NPC_AUTONOMOUS),
                AgeEligibility.FAMILY_ALL_AGES, RelationshipRequirement.CASUAL,
                List.of("campfire"), List.of(),
                WeatherRequirement.NOT_THUNDERING, Set.of(TimeOfDayWindow.EVENING, TimeOfDayWindow.NIGHT, TimeOfDayWindow.SUNSET),
                400, 2200, 6000, 900, true, PersistencePolicy.TERMINATE_CLEANLY, false,
                0.65, List.of(PreferenceAxis.SOCIAL_GATHERINGS, PreferenceAxis.STORYTELLING, PreferenceAxis.OUTDOOR_RECREATION),
                0.75, 0.65, ""));

        // 9. Tavern Gathering
        registry.registerBuiltin(spec("mcaactivities:tavern_gathering",
                Set.of(ActivityCategoryId.GROUP_GATHERINGS, ActivityCategoryId.INDOOR_RECREATION, ActivityCategoryId.COMMUNITY_RECREATION),
                2, 8, Set.of(ParticipantMode.PLAYER_AND_GROUP, ParticipantMode.MIXED_GROUP, ParticipantMode.NPC_AUTONOMOUS),
                AgeEligibility.ADULTS_AND_TEENS, RelationshipRequirement.CASUAL,
                List.of("tavern", "game_table", "dining_area"), List.of(),
                WeatherRequirement.ANY, Set.of(TimeOfDayWindow.EVENING, TimeOfDayWindow.NIGHT, TimeOfDayWindow.AFTERNOON),
                400, 2400, 7200, 900, true, PersistencePolicy.TERMINATE_CLEANLY, false,
                0.65, List.of(PreferenceAxis.SOCIAL_GATHERINGS, PreferenceAxis.DICE, PreferenceAxis.FOOD_AND_COOKING, PreferenceAxis.MUSIC),
                0.75, 0.60, ""));

        // 10. Storytelling
        registry.registerBuiltin(spec("mcaactivities:storytelling",
                Set.of(ActivityCategoryId.CULTURAL, ActivityCategoryId.GROUP_GATHERINGS, ActivityCategoryId.INDOOR_RECREATION),
                2, 6, Set.of(ParticipantMode.PLAYER_AND_NPC, ParticipantMode.PLAYER_AND_GROUP, ParticipantMode.NPC_AUTONOMOUS),
                AgeEligibility.FAMILY_ALL_AGES, RelationshipRequirement.CASUAL,
                List.of("campfire", "tavern", "library", "seating"), List.of(),
                WeatherRequirement.ANY, Set.of(TimeOfDayWindow.EVENING, TimeOfDayWindow.NIGHT, TimeOfDayWindow.AFTERNOON),
                320, 1400, 4000, 800, true, PersistencePolicy.TERMINATE_CLEANLY, false,
                0.60, List.of(PreferenceAxis.STORYTELLING, PreferenceAxis.READING, PreferenceAxis.SOCIAL_GATHERINGS),
                0.70, 0.65, ""));

        // 11. Family Gathering
        registry.registerBuiltin(spec("mcaactivities:family_gathering",
                Set.of(ActivityCategoryId.FAMILY, ActivityCategoryId.GROUP_GATHERINGS, ActivityCategoryId.EVERYDAY_SOCIAL),
                2, 6, Set.of(ParticipantMode.PLAYER_AND_NPC, ParticipantMode.PLAYER_AND_GROUP, ParticipantMode.NPC_AUTONOMOUS),
                AgeEligibility.FAMILY_ALL_AGES, RelationshipRequirement.FAMILY_ONLY,
                List.of("home", "dining_area", "picnic", "campfire"), List.of(),
                WeatherRequirement.SHELTERED_OR_CLEAR, Set.of(TimeOfDayWindow.ANY),
                400, 2000, 6000, 1200, true, PersistencePolicy.TERMINATE_CLEANLY, false,
                0.75, List.of(PreferenceAxis.FOOD_AND_COOKING, PreferenceAxis.SOCIAL_GATHERINGS, PreferenceAxis.QUIET_COMPANIONSHIP),
                0.90, 0.75, ""));

        // 12. Chess
        registry.registerBuiltin(spec("mcaactivities:chess",
                Set.of(ActivityCategoryId.TABLETOP_GAMES, ActivityCategoryId.INDOOR_RECREATION, ActivityCategoryId.PROFESSIONAL_LEISURE),
                2, 2, Set.of(ParticipantMode.PLAYER_AND_NPC, ParticipantMode.MULTI_PLAYER, ParticipantMode.NPC_AUTONOMOUS),
                AgeEligibility.ADULTS_AND_TEENS, RelationshipRequirement.CASUAL,
                List.of("chessboard", "tavern", "library", "home"), List.of(),
                WeatherRequirement.SHELTERED_OR_CLEAR, Set.of(TimeOfDayWindow.ANY),
                200, 2400, 12000, 400, true, PersistencePolicy.RESUME, true,
                0.60, List.of(PreferenceAxis.CHESS, PreferenceAxis.COMPETITIVE_GAMES, PreferenceAxis.READING),
                0.80, 0.65, TabletopGameId.CHESS));

        // 13. Tavern Dice
        registry.registerBuiltin(spec("mcaactivities:tavern_dice",
                Set.of(ActivityCategoryId.TABLETOP_GAMES, ActivityCategoryId.GROUP_GATHERINGS, ActivityCategoryId.INDOOR_RECREATION),
                2, 6, Set.of(ParticipantMode.PLAYER_AND_NPC, ParticipantMode.PLAYER_AND_GROUP, ParticipantMode.MULTI_PLAYER, ParticipantMode.NPC_AUTONOMOUS),
                AgeEligibility.ADULTS_AND_TEENS, RelationshipRequirement.CASUAL,
                List.of("game_table", "tavern", "campfire", "village_square"), List.of(),
                WeatherRequirement.ANY, Set.of(TimeOfDayWindow.ANY),
                120, 1400, 6000, 300, true, PersistencePolicy.RESUME, true,
                0.62, List.of(PreferenceAxis.DICE, PreferenceAxis.SOCIAL_GATHERINGS, PreferenceAxis.COMPETITIVE_GAMES),
                0.70, 0.50, TabletopGameId.TAVERN_DICE));

        // 14. Connect Four (Table Top Craft)
        registry.registerBuiltin(spec("mcaactivities:connect_four",
                Set.of(ActivityCategoryId.TABLETOP_GAMES, ActivityCategoryId.INDOOR_RECREATION),
                2, 2, Set.of(ParticipantMode.PLAYER_AND_NPC, ParticipantMode.MULTI_PLAYER, ParticipantMode.NPC_AUTONOMOUS),
                AgeEligibility.FAMILY_ALL_AGES, RelationshipRequirement.CASUAL,
                List.of("connect_four", "game_table", "tavern"), List.of(),
                WeatherRequirement.ANY, Set.of(TimeOfDayWindow.ANY),
                120, 1200, 6000, 300, true, PersistencePolicy.RESUME, true,
                0.55, List.of(PreferenceAxis.COMPETITIVE_GAMES, PreferenceAxis.SOCIAL_GATHERINGS),
                0.65, 0.45, TabletopGameId.CONNECT_FOUR));

        // 15. Tic-Tac-Toe (Table Top Craft)
        registry.registerBuiltin(spec("mcaactivities:tic_tac_toe",
                Set.of(ActivityCategoryId.TABLETOP_GAMES, ActivityCategoryId.EVERYDAY_SOCIAL),
                2, 2, Set.of(ParticipantMode.PLAYER_AND_NPC, ParticipantMode.MULTI_PLAYER, ParticipantMode.NPC_AUTONOMOUS),
                AgeEligibility.FAMILY_ALL_AGES, RelationshipRequirement.CASUAL,
                List.of("tic_tac_toe", "game_table"), List.of(),
                WeatherRequirement.ANY, Set.of(TimeOfDayWindow.ANY),
                80, 800, 3600, 200, true, PersistencePolicy.RESUME, true,
                0.52, List.of(PreferenceAxis.COMPETITIVE_GAMES, PreferenceAxis.QUIET_COMPANIONSHIP),
                0.55, 0.35, TabletopGameId.TIC_TAC_TOE));
    }

    private static ActivityDefinitionSpec spec(
            String id, Set<String> categories, int minP, int maxP,
            Set<ParticipantMode> modes, AgeEligibility age, RelationshipRequirement rel,
            List<String> locs, List<String> equip, WeatherRequirement weather, Set<TimeOfDayWindow> times,
            int minTicks, int expTicks, int maxTicks, int cdTicks,
            boolean auto, PersistencePolicy persist, boolean fixed,
            double basePref, List<String> axes, double relWeight, double memSig, String gameId) {
        String shortName = id.substring(id.indexOf(':') + 1);
        return new ActivityDefinitionSpec(
                id, categories,
                "activity.mcaactivities." + shortName,
                "activity.mcaactivities." + shortName + ".desc",
                minP, maxP, modes, age, rel, locs, equip, weather, times,
                minTicks, expTicks, maxTicks, cdTicks, auto, persist, fixed,
                basePref, axes, relWeight, memSig, gameId, Set.of(), 1, true);
    }
}
