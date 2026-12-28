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

        // Villager AI & Self-Sufficiency Overhaul
        public final ModConfigSpec.BooleanValue enableVillagerAiOverhaul;
        public final ModConfigSpec.BooleanValue enableAutonomousSurvival;
        public final ModConfigSpec.BooleanValue enableSettlementCoordination;
        public final ModConfigSpec.BooleanValue enableTimeSkipDrainProtection;
        public final ModConfigSpec.BooleanValue enableEnhancedPathfinding;
        public final ModConfigSpec.BooleanValue preferRoadsAndBridges;
        public final ModConfigSpec.BooleanValue enableProgressiveStuckRecovery;
        public final ModConfigSpec.BooleanValue enableWaterRecovery;
        public final ModConfigSpec.BooleanValue enableHoleRecovery;
        public final ModConfigSpec.BooleanValue enableCrowdYielding;
        public final ModConfigSpec.BooleanValue enableAuthoritativeStay;
        public final ModConfigSpec.BooleanValue enableEnhancedFollow;
        public final ModConfigSpec.BooleanValue enableHomeAndShelterRecovery;
        public final ModConfigSpec.IntValue enhancedFollowRange;
        public final ModConfigSpec.IntValue overhaulActiveRadius;
        public final ModConfigSpec.IntValue settlementScanRadius;
        public final ModConfigSpec.IntValue settlementScanIntervalTicks;

        // Item Collection, Sorting, Storage, Composting & Disposal Logistics
        public final ModConfigSpec.BooleanValue enableItemLogistics;
        public final ModConfigSpec.IntValue collectionRadius;
        public final ModConfigSpec.IntValue verticalCollectionRadius;
        public final ModConfigSpec.BooleanValue respectSettlementBoundaries;
        public final ModConfigSpec.IntValue settlementBoundaryMargin;
        public final ModConfigSpec.IntValue playerExclusionRadius;
        public final ModConfigSpec.IntValue abandonedDropGraceTicks;
        public final ModConfigSpec.IntValue playerDropGraceTicks;
        public final ModConfigSpec.BooleanValue protectPlayerDeathDrops;
        public final ModConfigSpec.IntValue playerDeathDropGraceTicks;
        public final ModConfigSpec.IntValue collectionScanIntervalTicks;
        public final ModConfigSpec.IntValue postTaskCooldownTicks;
        public final ModConfigSpec.IntValue maxItemsEvaluatedPerScan;
        public final ModConfigSpec.IntValue maxActiveCollectorsPerSettlement;
        public final ModConfigSpec.BooleanValue enableProfessionPriorities;
        public final ModConfigSpec.BooleanValue preferExistingItemContainers;
        public final ModConfigSpec.BooleanValue enableComposting;
        public final ModConfigSpec.BooleanValue allowCompostSurplusSeeds;
        public final ModConfigSpec.BooleanValue allowCompostSurplusFood;
        public final ModConfigSpec.IntValue seedReservePerVillager;
        public final ModConfigSpec.IntValue foodReservePerVillager;
        public final ModConfigSpec.BooleanValue enableWasteDisposal;
        public final ModConfigSpec.BooleanValue allowNamedDisposalContainers;
        public final ModConfigSpec.ConfigValue<List<? extends String>> sortingPriorityOrder;
        public final ModConfigSpec.ConfigValue<List<? extends String>> collectionWhitelist;
        public final ModConfigSpec.ConfigValue<List<? extends String>> collectionBlacklist;
        public final ModConfigSpec.ConfigValue<List<? extends String>> protectedPreserveItems;
        public final ModConfigSpec.ConfigValue<List<? extends String>> explicitWasteItems;
        public final ModConfigSpec.ConfigValue<List<? extends String>> storagePreferenceOverrides;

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

            b.push("autonomy_overhaul");
            enableVillagerAiOverhaul = b.comment("Master toggle for the MCA: Activities villager AI, navigation, and autonomous survival overhaul.")
                    .define("enableVillagerAiOverhaul", true);
            enableAutonomousSurvival = b.comment("Enable proactive villager hunger, thirst, water sourcing, cooking, and crop/foraging self-sufficiency.")
                    .define("enableAutonomousSurvival", true);
            enableSettlementCoordination = b.comment("Enable population-aware settlement shortage duties, anti-hoarding communal storage deposits, and caregiving.")
                    .define("enableSettlementCoordination", true);
            enableTimeSkipDrainProtection = b.comment("Prevent abnormal single-tick Townstead survival drain bursts during player sleep/time skips or chunk unload gaps.")
                    .define("enableTimeSkipDrainProtection", true);
            enableEnhancedPathfinding = b.comment("Enable enhanced hazard avoidance, locked-door respect, fence-gate/modded-door traversal, and longer path lookahead.")
                    .define("enableEnhancedPathfinding", true);
            preferRoadsAndBridges = b.comment("Prefer established roads, paths, stairs, slabs, and bridges over rough terrain and swimming.")
                    .define("preferRoadsAndBridges", true);
            enableProgressiveStuckRecovery = b.comment("Enable escalating stuck recovery (1s nudge -> 2s repath -> 5s safe step -> 8s abandon + cooldown).")
                    .define("enableProgressiveStuckRecovery", true);
            enableWaterRecovery = b.comment("Enable water shoreline escape (3s), dry-land recovery (10s), and immediate drowning survival.")
                    .define("enableWaterRecovery", true);
            enableHoleRecovery = b.comment("Enable accidental pit/depression escape while strictly respecting prisons, jails, locked rooms, and Stay orders.")
                    .define("enableHoleRecovery", true);
            enableCrowdYielding = b.comment("Enable mutual obstruction detection, doorway yielding, and shared destination coordination.")
                    .define("enableCrowdYielding", true);
            enableAuthoritativeStay = b.comment("Enforce authoritative Stay orders across reloads with stationary self-care.")
                    .define("enableAuthoritativeStay", true);
            enableEnhancedFollow = b.comment("Enable responsive Follow movement and pet-like safe catch-up teleportation.")
                    .define("enableEnhancedFollow", true);
            enableHomeAndShelterRecovery = b.comment("Enable distance-scaled dusk home return, broken/occupied bed recovery, and storm/night shelter seeking.")
                    .define("enableHomeAndShelterRecovery", true);
            enhancedFollowRange = b.comment("Minimum pathfinding follow-range horizon for MCA villagers (blocks).")
                    .defineInRange("enhancedFollowRange", 64, 32, 128);
            overhaulActiveRadius = b.comment("Horizontal radius around players in which villagers are supervised by the AI overhaul.")
                    .defineInRange("overhaulActiveRadius", 72, 24, 160);
            settlementScanRadius = b.comment("Horizontal radius for cached settlement resource discovery (chunk-loaded tiles only).")
                    .defineInRange("settlementScanRadius", 32, 12, 48);
            settlementScanIntervalTicks = b.comment("Ticks between cached settlement resource rescans.")
                    .defineInRange("settlementScanIntervalTicks", 200, 60, 1200);
            b.pop();

            b.push("item_logistics");
            enableItemLogistics = b.comment("Master toggle for autonomous villager ground-drop collection, intelligent sorting, storage delivery, composting, and safe waste disposal.")
                    .define("enableItemLogistics", true);
            collectionRadius = b.comment("Horizontal search radius (blocks) for identifying abandoned ground drops.")
                    .defineInRange("collectionRadius", 20, 4, 64);
            verticalCollectionRadius = b.comment("Vertical search radius (blocks) for abandoned ground drops.")
                    .defineInRange("verticalCollectionRadius", 6, 2, 16);
            respectSettlementBoundaries = b.comment("Restrict autonomous item collection to recognized settlement boundaries (plus margin).")
                    .define("respectSettlementBoundaries", true);
            settlementBoundaryMargin = b.comment("Extra blocks beyond settlement bounds still treated as village outskirts for cleanup.")
                    .defineInRange("settlementBoundaryMargin", 12, 0, 48);
            playerExclusionRadius = b.comment("Blocks around any non-spectator player where villagers yield and never collect ground drops.")
                    .defineInRange("playerExclusionRadius", 12, 0, 48);
            abandonedDropGraceTicks = b.comment("Minimum age (ticks) before non-player ground drops (mob loot, fallen crops, broken blocks) become eligible for villager collection.")
                    .defineInRange("abandonedDropGraceTicks", 200, 20, 12000);
            playerDropGraceTicks = b.comment("Minimum age (ticks) before intentionally player-dropped items become eligible for villager collection when no player is nearby.")
                    .defineInRange("playerDropGraceTicks", 1200, 40, 72000);
            protectPlayerDeathDrops = b.comment("Strictly protect items dropped when a player dies so villagers never collect or disturb them.")
                    .define("protectPlayerDeathDrops", true);
            playerDeathDropGraceTicks = b.comment("Fallback grace period (ticks) for player death drops ONLY when protectPlayerDeathDrops is disabled.")
                    .defineInRange("playerDeathDropGraceTicks", 4800, 200, 72000);
            collectionScanIntervalTicks = b.comment("Staggered interval (ticks) between ground-drop scans per villager.")
                    .defineInRange("collectionScanIntervalTicks", 40, 10, 600);
            postTaskCooldownTicks = b.comment("Cooldown (ticks) after completing a collection/delivery cycle before scanning again.")
                    .defineInRange("postTaskCooldownTicks", 60, 0, 1200);
            maxItemsEvaluatedPerScan = b.comment("Maximum ground ItemEntity stacks inspected per villager scan to bound server CPU overhead.")
                    .defineInRange("maxItemsEvaluatedPerScan", 24, 4, 128);
            maxActiveCollectorsPerSettlement = b.comment("Maximum villagers concurrently collecting ground drops per settlement.")
                    .defineInRange("maxActiveCollectorsPerSettlement", 4, 1, 32);
            enableProfessionPriorities = b.comment("Prioritize items and workshop storage matching each villager's profession.")
                    .define("enableProfessionPriorities", true);
            preferExistingItemContainers = b.comment("Prefer consolidating items into accessible containers already holding the same item or category.")
                    .define("preferExistingItemContainers", true);
            enableComposting = b.comment("Allow villagers to deposit surplus compostable materials into accessible composters when reserves are healthy.")
                    .define("enableComposting", true);
            allowCompostSurplusSeeds = b.comment("Allow composting surplus seeds/crops once settlement seed and food reserves are satisfied.")
                    .define("allowCompostSurplusSeeds", true);
            allowCompostSurplusFood = b.comment("Allow composting surplus edible food once settlement food reserves are exceeded (disabled by default to conserve meals).")
                    .define("allowCompostSurplusFood", false);
            seedReservePerVillager = b.comment("Minimum seeds/agricultural items per villager before surplus seeds may be composted.")
                    .defineInRange("seedReservePerVillager", 8, 0, 128);
            foodReservePerVillager = b.comment("Minimum ready food per villager before composting any food/seed surplus.")
                    .defineInRange("foodReservePerVillager", 6, 0, 128);
            enableWasteDisposal = b.comment("Allow responsible disposal of ONLY explicitly recognized worthless waste into designated disposal receptacles.")
                    .define("enableWasteDisposal", true);
            allowNamedDisposalContainers = b.comment("Recognize unlocked chests/barrels custom-named Trash, Waste, Disposal, Garbage, or Bin as safe disposal receptacles.")
                    .define("allowNamedDisposalContainers", true);
            sortingPriorityOrder = b.comment("Category priority order (highest priority first) used when choosing which abandoned drops to collect first.")
                    .defineListAllowEmpty("sortingPriorityOrder", List.of(
                            "VALUABLES_AND_CURRENCY",
                            "EQUIPMENT_WEAPONS_AND_ARMOR",
                            "FOOD_READY",
                            "FOOD_RAW_AND_INGREDIENTS",
                            "AGRICULTURE_SEEDS_AND_CROPS",
                            "ORES_AND_METALS",
                            "TOOLS_AND_UTILITY",
                            "CRAFTING_AND_PROFESSION_SUPPLIES",
                            "BUILDING_MATERIALS",
                            "COMPOSTABLE_SURPLUS",
                            "EXPLICIT_WASTE",
                            "UNCLASSIFIED_PRESERVE"
                    ), o -> o instanceof String);
            collectionWhitelist = b.comment("Optional item IDs (modid:item), namespaces (modid:*), or tags (#namespace:tag). When non-empty, villagers collect ONLY matching items.")
                    .defineListAllowEmpty("collectionWhitelist", List.of(), o -> o instanceof String);
            collectionBlacklist = b.comment("Item IDs, namespaces (modid:*), or tags (#namespace:tag) that villagers will NEVER collect from the ground.")
                    .defineListAllowEmpty("collectionBlacklist", List.of(), o -> o instanceof String);
            protectedPreserveItems = b.comment("Item IDs, namespaces, or tags that villagers will ALWAYS preserve in storage and NEVER compost or dispose.")
                    .defineListAllowEmpty("protectedPreserveItems", List.of(), o -> o instanceof String);
            explicitWasteItems = b.comment("Item IDs, namespaces, or tags explicitly recognized as genuinely worthless waste eligible for designated disposal receptacles.")
                    .defineListAllowEmpty("explicitWasteItems", List.of(), o -> o instanceof String);
            storagePreferenceOverrides = b.comment("Optional per-category building preference overrides formatted as 'CATEGORY=building1,building2' (e.g. 'ORES_AND_METALS=blacksmith,warehouse').")
                    .defineListAllowEmpty("storagePreferenceOverrides", List.of(), o -> o instanceof String);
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
