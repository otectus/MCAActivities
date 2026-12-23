package dev.otectus.mcaactivities.config;

import dev.otectus.mcaactivities.core.game.chess.ai.ChessDifficulty;
import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

/**
 * Common and Client configuration options for MCA: Activities.
 */
public final class ActivitiesConfig {
    public static final ForgeConfigSpec COMMON_SPEC;
    public static final Common COMMON;

    public static final ForgeConfigSpec CLIENT_SPEC;
    public static final Client CLIENT;

    static {
        ForgeConfigSpec.Builder commonBuilder = new ForgeConfigSpec.Builder();
        COMMON = new Common(commonBuilder);
        COMMON_SPEC = commonBuilder.build();

        ForgeConfigSpec.Builder clientBuilder = new ForgeConfigSpec.Builder();
        CLIENT = new Client(clientBuilder);
        CLIENT_SPEC = clientBuilder.build();
    }

    private ActivitiesConfig() {}

    public static final class Common {
        // General
        public final ForgeConfigSpec.BooleanValue enableNpcInitiatedInvitations;
        public final ForgeConfigSpec.BooleanValue enableAutonomousNpcRecreation;
        public final ForgeConfigSpec.IntValue activitySearchRadius;
        public final ForgeConfigSpec.IntValue maxConcurrentActivities;
        public final ForgeConfigSpec.IntValue maxGroupSize;
        public final ForgeConfigSpec.IntValue maxActivitiesPerSettlement;
        public final ForgeConfigSpec.DoubleValue maxAutonomousPopulationFraction;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> disabledActivities;

        // Social
        public final ForgeConfigSpec.IntValue npcInvitationIntervalTicks;
        public final ForgeConfigSpec.IntValue npcInvitationCooldownTicks;
        public final ForgeConfigSpec.IntValue pairActivityCooldownTicks;
        public final ForgeConfigSpec.DoubleValue relationshipEffectMultiplier;
        public final ForgeConfigSpec.DoubleValue memorySignificanceThreshold;
        public final ForgeConfigSpec.BooleanValue enablePreferenceEvolution;
        public final ForgeConfigSpec.IntValue maxDailyRewardedSessionsPerPair;
        public final ForgeConfigSpec.BooleanValue enableNpcRecreationalFishingDrops;
        public final ForgeConfigSpec.IntValue maxNpcFishingCatchesPerHour;

        // Games
        public final ForgeConfigSpec.EnumValue<ChessDifficulty> defaultChessDifficulty;
        public final ForgeConfigSpec.EnumValue<ChessDifficulty> defaultConnectFourDifficulty;
        public final ForgeConfigSpec.EnumValue<ChessDifficulty> defaultTicTacToeDifficulty;
        public final ForgeConfigSpec.EnumValue<ChessDifficulty> maxGameDifficultyCap;
        public final ForgeConfigSpec.BooleanValue allowPlayerDifficultyOverride;
        public final ForgeConfigSpec.BooleanValue enableNpcGameProgression;
        public final ForgeConfigSpec.BooleanValue worldFirstTabletopMode;
        public final ForgeConfigSpec.BooleanValue enableManagedChessClocks;
        public final ForgeConfigSpec.IntValue chessSearchTimeBudgetMs;
        public final ForgeConfigSpec.IntValue chessSearchNodeBudget;
        public final ForgeConfigSpec.IntValue connectFourSearchTimeBudgetMs;
        public final ForgeConfigSpec.IntValue connectFourSearchNodeBudget;
        public final ForgeConfigSpec.IntValue gameAiWorkerThreads;
        public final ForgeConfigSpec.IntValue gameAiQueueCapacity;
        public final ForgeConfigSpec.IntValue recoveryGraceTicks;
        public final ForgeConfigSpec.ConfigValue<String> autonomousVenuePolicy;
        public final ForgeConfigSpec.BooleanValue enableAutonomousNpcGames;
        public final ForgeConfigSpec.BooleanValue enableDiceGame;
        public final ForgeConfigSpec.BooleanValue enableSpectators;
        public final ForgeConfigSpec.IntValue gameTurnTimeoutTicks;
        public final ForgeConfigSpec.IntValue matchHistoryRetention;

        // Performance
        public final ForgeConfigSpec.IntValue schedulerIntervalTicks;
        public final ForgeConfigSpec.IntValue locationCacheTtlTicks;
        public final ForgeConfigSpec.IntValue locationValidationBudgetPerTick;
        public final ForgeConfigSpec.IntValue eventQueueBudgetPerTick;
        public final ForgeConfigSpec.BooleanValue enableOffscreenAbstractSimulation;

        // Integrations
        public final ForgeConfigSpec.BooleanValue enableTableTopCraftIntegration;
        public final ForgeConfigSpec.BooleanValue enableConversationsIntegration;
        public final ForgeConfigSpec.BooleanValue enableQuestsIntegration;
        public final ForgeConfigSpec.BooleanValue enableReputationIntegration;
        public final ForgeConfigSpec.BooleanValue enableCrimeIntegration;
        public final ForgeConfigSpec.BooleanValue enableKingdomsIntegration;
        public final ForgeConfigSpec.BooleanValue enableTownsteadIntegration;
        public final ForgeConfigSpec.BooleanValue enableRunecraftIntegrations;

        Common(ForgeConfigSpec.Builder b) {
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
            defaultChessDifficulty = b.comment("Fallback AI difficulty tier for Chess when a villager has no established profile.")
                    .defineEnum("defaultChessDifficulty", ChessDifficulty.CASUAL);
            defaultConnectFourDifficulty = b.comment("Fallback AI difficulty tier for Connect Four.")
                    .defineEnum("defaultConnectFourDifficulty", ChessDifficulty.CASUAL);
            defaultTicTacToeDifficulty = b.comment("Fallback AI difficulty tier for Tic-Tac-Toe.")
                    .defineEnum("defaultTicTacToeDifficulty", ChessDifficulty.CASUAL);
            maxGameDifficultyCap = b.comment("Maximum server-approved AI difficulty cap for all tabletop games.")
                    .defineEnum("maxGameDifficultyCap", ChessDifficulty.EXPERT);
            allowPlayerDifficultyOverride = b.comment("Allow players to override a villager's natural difficulty tier up to maxGameDifficultyCap.")
                    .define("allowPlayerDifficultyOverride", true);
            enableNpcGameProgression = b.comment("Allow villagers to gain capped per-game experience from completed non-practice matches.")
                    .define("enableNpcGameProgression", true);
            worldFirstTabletopMode = b.comment("Keep placed Table Top Craft games world-first instead of forcing a full-screen GUI open on start.")
                    .define("worldFirstTabletopMode", true);
            enableManagedChessClocks = b.comment("Allow pairing an adjacent idle Table Top Craft chess clock with a managed chess match.")
                    .define("enableManagedChessClocks", true);
            chessSearchTimeBudgetMs = b.comment("Maximum wall-clock milliseconds per Chess AI move search.")
                    .defineInRange("chessSearchTimeBudgetMs", 500, 50, 5000);
            chessSearchNodeBudget = b.comment("Maximum node evaluations per Chess AI move search.")
                    .defineInRange("chessSearchNodeBudget", 30000, 500, 500000);
            connectFourSearchTimeBudgetMs = b.comment("Maximum wall-clock milliseconds per Connect Four AI move search.")
                    .defineInRange("connectFourSearchTimeBudgetMs", 250, 25, 3000);
            connectFourSearchNodeBudget = b.comment("Maximum node evaluations per Connect Four AI move search.")
                    .defineInRange("connectFourSearchNodeBudget", 100000, 1000, 1000000);
            gameAiWorkerThreads = b.comment("Number of low-priority background threads for Chess and Connect Four AI searches.")
                    .defineInRange("gameAiWorkerThreads", 2, 1, 8);
            gameAiQueueCapacity = b.comment("Maximum pending off-thread AI searches before backoff.")
                    .defineInRange("gameAiQueueCapacity", 16, 4, 128);
            recoveryGraceTicks = b.comment("Grace ticks to keep a paused tabletop match resumable after chunk unload or disconnect.")
                    .defineInRange("recoveryGraceTicks", 1200, 100, 24000);
            autonomousVenuePolicy = b.comment("Venue restriction for autonomous villager-vs-villager tabletop games: DESIGNATED_VENUES, MARKED_ONLY, or ANY_IDLE.")
                    .define("autonomousVenuePolicy", "DESIGNATED_VENUES",
                            o -> o instanceof String s && ("DESIGNATED_VENUES".equals(s) || "MARKED_ONLY".equals(s) || "ANY_IDLE".equals(s)));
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
        public final ForgeConfigSpec.BooleanValue enableAnimations;
        public final ForgeConfigSpec.BooleanValue enableSounds;
        public final ForgeConfigSpec.BooleanValue showActivityHud;
        public final ForgeConfigSpec.BooleanValue reducedMotion;
        public final ForgeConfigSpec.BooleanValue colorBlindMoveIndicators;
        public final ForgeConfigSpec.BooleanValue renderPhysicalBoardPieces;
        public final ForgeConfigSpec.IntValue notificationFrequencyLevel;

        Client(ForgeConfigSpec.Builder b) {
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
