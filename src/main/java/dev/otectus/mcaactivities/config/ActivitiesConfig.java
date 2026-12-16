package dev.otectus.mcaactivities.config;

import dev.otectus.mcaactivities.core.game.chess.ai.ChessDifficulty;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

/**
 * Common and Client configuration options for MCA: Activities.
 */
public final class ActivitiesConfig {
    public static final ModConfigSpec COMMON_SPEC;
    public static final Common COMMON;

    public static final ModConfigSpec CLIENT_SPEC;
    public static final Client CLIENT;

    static {
        ModConfigSpec.Builder commonBuilder = new ModConfigSpec.Builder();
        COMMON = new Common(commonBuilder);
        COMMON_SPEC = commonBuilder.build();

        ModConfigSpec.Builder clientBuilder = new ModConfigSpec.Builder();
        CLIENT = new Client(clientBuilder);
        CLIENT_SPEC = clientBuilder.build();
    }

    private ActivitiesConfig() {}

    public static final class Common {
        // General
        public final ModConfigSpec.BooleanValue enableNpcInitiatedInvitations;
        public final ModConfigSpec.BooleanValue enableAutonomousNpcRecreation;
        public final ModConfigSpec.IntValue activitySearchRadius;
        public final ModConfigSpec.IntValue maxConcurrentActivities;
        public final ModConfigSpec.IntValue maxGroupSize;
        public final ModConfigSpec.IntValue maxActivitiesPerSettlement;
        public final ModConfigSpec.DoubleValue maxAutonomousPopulationFraction;
        public final ModConfigSpec.ConfigValue<List<? extends String>> disabledActivities;

        // Social
        public final ModConfigSpec.IntValue npcInvitationIntervalTicks;
        public final ModConfigSpec.IntValue npcInvitationCooldownTicks;
        public final ModConfigSpec.IntValue pairActivityCooldownTicks;
        public final ModConfigSpec.DoubleValue relationshipEffectMultiplier;
        public final ModConfigSpec.DoubleValue memorySignificanceThreshold;
        public final ModConfigSpec.BooleanValue enablePreferenceEvolution;
        public final ModConfigSpec.IntValue maxDailyRewardedSessionsPerPair;
        public final ModConfigSpec.BooleanValue enableNpcRecreationalFishingDrops;
        public final ModConfigSpec.IntValue maxNpcFishingCatchesPerHour;

        // Games
        public final ModConfigSpec.EnumValue<ChessDifficulty> defaultChessDifficulty;
        public final ModConfigSpec.IntValue chessSearchTimeBudgetMs;
        public final ModConfigSpec.IntValue chessSearchNodeBudget;
        public final ModConfigSpec.BooleanValue enableAutonomousNpcGames;
        public final ModConfigSpec.BooleanValue enableDiceGame;
        public final ModConfigSpec.BooleanValue enableSpectators;
        public final ModConfigSpec.IntValue gameTurnTimeoutTicks;
        public final ModConfigSpec.IntValue matchHistoryRetention;

        // Performance
        public final ModConfigSpec.IntValue schedulerIntervalTicks;
        public final ModConfigSpec.IntValue locationCacheTtlTicks;
        public final ModConfigSpec.IntValue locationValidationBudgetPerTick;
        public final ModConfigSpec.IntValue eventQueueBudgetPerTick;
        public final ModConfigSpec.BooleanValue enableOffscreenAbstractSimulation;

        // Integrations
        public final ModConfigSpec.BooleanValue enableTableTopCraftIntegration;
        public final ModConfigSpec.BooleanValue enableConversationsIntegration;
        public final ModConfigSpec.BooleanValue enableQuestsIntegration;
        public final ModConfigSpec.BooleanValue enableReputationIntegration;
        public final ModConfigSpec.BooleanValue enableCrimeIntegration;
        public final ModConfigSpec.BooleanValue enableKingdomsIntegration;
        public final ModConfigSpec.BooleanValue enableTownsteadIntegration;
        public final ModConfigSpec.BooleanValue enableRunecraftIntegrations;

        Common(ModConfigSpec.Builder b) {
            b.push("general");
            enableNpcInitiatedInvitations = b.define("enableNpcInitiatedInvitations", true);
            enableAutonomousNpcRecreation = b.define("enableAutonomousNpcRecreation", true);
            activitySearchRadius = b.defineInRange("activitySearchRadius", 48, 8, 128);
            maxConcurrentActivities = b.defineInRange("maxConcurrentActivities", 24, 1, 128);
            maxGroupSize = b.defineInRange("maxGroupSize", 6, 2, 16);
            maxActivitiesPerSettlement = b.defineInRange("maxActivitiesPerSettlement", 3, 1, 16);
            maxAutonomousPopulationFraction = b.defineInRange("maxAutonomousPopulationFraction", 0.35, 0.05, 0.85);
            disabledActivities = b.defineListAllowEmpty("disabledActivities", List.of(), o -> o instanceof String);
            b.pop();

            b.push("social");
            npcInvitationIntervalTicks = b.defineInRange("npcInvitationIntervalTicks", 1200, 200, 72000);
            npcInvitationCooldownTicks = b.defineInRange("npcInvitationCooldownTicks", 6000, 400, 144000);
            pairActivityCooldownTicks = b.defineInRange("pairActivityCooldownTicks", 1200, 100, 72000);
            relationshipEffectMultiplier = b.defineInRange("relationshipEffectMultiplier", 1.0, 0.0, 3.0);
            memorySignificanceThreshold = b.defineInRange("memorySignificanceThreshold", 0.55, 0.0, 1.0);
            enablePreferenceEvolution = b.define("enablePreferenceEvolution", true);
            maxDailyRewardedSessionsPerPair = b.defineInRange("maxDailyRewardedSessionsPerPair", 3, 1, 10);
            enableNpcRecreationalFishingDrops = b.define("enableNpcRecreationalFishingDrops", true);
            maxNpcFishingCatchesPerHour = b.defineInRange("maxNpcFishingCatchesPerHour", 4, 0, 24);
            b.pop();

            b.push("games");
            defaultChessDifficulty = b.defineEnum("defaultChessDifficulty", ChessDifficulty.CASUAL);
            chessSearchTimeBudgetMs = b.defineInRange("chessSearchTimeBudgetMs", 500, 50, 5000);
            chessSearchNodeBudget = b.defineInRange("chessSearchNodeBudget", 30000, 500, 500000);
            enableAutonomousNpcGames = b.define("enableAutonomousNpcGames", true);
            enableDiceGame = b.define("enableDiceGame", true);
            enableSpectators = b.define("enableSpectators", true);
            gameTurnTimeoutTicks = b.defineInRange("gameTurnTimeoutTicks", 6000, 600, 72000);
            matchHistoryRetention = b.defineInRange("matchHistoryRetention", 32, 4, 256);
            b.pop();

            b.push("performance");
            schedulerIntervalTicks = b.defineInRange("schedulerIntervalTicks", 200, 20, 2400);
            locationCacheTtlTicks = b.defineInRange("locationCacheTtlTicks", 600, 40, 12000);
            locationValidationBudgetPerTick = b.defineInRange("locationValidationBudgetPerTick", 16, 2, 128);
            eventQueueBudgetPerTick = b.defineInRange("eventQueueBudgetPerTick", 8, 1, 64);
            enableOffscreenAbstractSimulation = b.define("enableOffscreenAbstractSimulation", true);
            b.pop();

            b.push("integrations");
            enableTableTopCraftIntegration = b.define("enableTableTopCraftIntegration", true);
            enableConversationsIntegration = b.define("enableConversationsIntegration", true);
            enableQuestsIntegration = b.define("enableQuestsIntegration", true);
            enableReputationIntegration = b.define("enableReputationIntegration", true);
            enableCrimeIntegration = b.define("enableCrimeIntegration", true);
            enableKingdomsIntegration = b.define("enableKingdomsIntegration", true);
            enableTownsteadIntegration = b.define("enableTownsteadIntegration", true);
            enableRunecraftIntegrations = b.define("enableRunecraftIntegrations", true);
            b.pop();
        }
    }

    public static final class Client {
        public final ModConfigSpec.BooleanValue enableAnimations;
        public final ModConfigSpec.BooleanValue enableSounds;
        public final ModConfigSpec.BooleanValue showActivityHud;
        public final ModConfigSpec.BooleanValue reducedMotion;
        public final ModConfigSpec.BooleanValue colorBlindMoveIndicators;
        public final ModConfigSpec.BooleanValue renderPhysicalBoardPieces;
        public final ModConfigSpec.IntValue notificationFrequencyLevel;

        Client(ModConfigSpec.Builder b) {
            b.push("presentation");
            enableAnimations = b.define("enableAnimations", true);
            enableSounds = b.define("enableSounds", true);
            showActivityHud = b.define("showActivityHud", true);
            renderPhysicalBoardPieces = b.define("renderPhysicalBoardPieces", true);
            notificationFrequencyLevel = b.defineInRange("notificationFrequencyLevel", 2, 0, 3);
            b.pop();

            b.push("accessibility");
            reducedMotion = b.define("reducedMotion", false);
            colorBlindMoveIndicators = b.define("colorBlindMoveIndicators", true);
            b.pop();
        }
    }
}
