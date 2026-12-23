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
        public final ModConfigSpec.EnumValue<ChessDifficulty> defaultConnectFourDifficulty;
        public final ModConfigSpec.EnumValue<ChessDifficulty> defaultTicTacToeDifficulty;
        public final ModConfigSpec.EnumValue<ChessDifficulty> maxGameDifficultyCap;
        public final ModConfigSpec.BooleanValue allowPlayerDifficultyOverride;
        public final ModConfigSpec.BooleanValue enableNpcGameProgression;
        public final ModConfigSpec.BooleanValue worldFirstTabletopMode;
        public final ModConfigSpec.BooleanValue enableManagedChessClocks;
        public final ModConfigSpec.IntValue chessSearchTimeBudgetMs;
        public final ModConfigSpec.IntValue chessSearchNodeBudget;
        public final ModConfigSpec.IntValue connectFourSearchTimeBudgetMs;
        public final ModConfigSpec.IntValue connectFourSearchNodeBudget;
        public final ModConfigSpec.IntValue gameAiWorkerThreads;
        public final ModConfigSpec.IntValue gameAiQueueCapacity;
        public final ModConfigSpec.IntValue recoveryGraceTicks;
        public final ModConfigSpec.ConfigValue<String> autonomousVenuePolicy;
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
            worldFirstTabletopMode = b.comment("Keep placed tabletop games world-first instead of forcing a full-screen GUI open on start.")
                    .define("worldFirstTabletopMode", true);
            enableManagedChessClocks = b.comment("Allow pairing an adjacent idle chess clock with a managed chess match.")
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
