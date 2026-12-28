# Changelog

## [0.1.2] - 2026-12-26

Fishing mod compatibility and **Legendary Survival Overhaul** canteen integration parity fixes for **Minecraft 1.21.1 (NeoForge `21.1.268`, Java 21)**.

### Fixed
- **Fishing Equipment Tag & Fishing Mod Compatibility (`Fishing Together`)**:
  - Expanded `data/mcaactivities/tags/item/fishing_equipment.json` with optional entries for NeoForge's `#c:tools/fishing_rod` (`Tags.Items.TOOLS_FISHING_ROD`), `#c:tools/fishing_rods`, and `handson_fishing:rod` alongside `minecraft:fishing_rod`, supporting **Hands-On Fishing**, **Tide**, **Aquaculture**, and other NeoForge fishing mods.
  - Updated `InvitationManager.hasRequiredEquipment` to recognize any `FishingRodItem` subclass (as well as `#mcaactivities:fishing_equipment`) across player mainhand/offhand/inventory and NPC mainhand/offhand, and preserved existing fishing rods held by participating villagers during `mcaactivities:fishing_together`.
- **Legendary Survival Overhaul Canteen CustomData & Drinking Lifecycle**:
  - Fixed `TownsteadDeepBridge` to read and write LSO's real namespaced keys (`legendarysurvivaloverhaul:HydrationCapacity` and `legendarysurvivaloverhaul:HydrationPurity`) inside `DataComponents.CUSTOM_DATA`, while retaining safe backwards-compatible read fallback and migration for legacy un-namespaced `Capacity` / `HydrationPurity` tags.
  - Added reflective `getMaxCapacity(ItemStack)` resolution (with `10` / `20` defaults), guarded empty canteens against false drink detection, fixed standalone canteen sipping in `VillagerSurvivalController` to decrement capacity and clear `HydrationPurity` when emptied, and freed the consumed inventory slot before applying drinks so container remainders are never dropped on a full inventory.

## [0.1.1] - 2026-12-23

Comprehensive Villager AI & Self-Sufficiency Overhaul, feature parity, gameplay reliability, and ecosystem compatibility release for **Minecraft 1.21.1 (NeoForge `21.1.268`, Java 21)** (consolidated with all post-`0.1.0` improvements).

### Added
- **Intelligent Villager Item Collection, Sorting, Storage, Composting & Safe Waste Disposal (`[item_logistics]` config)**:
  - **Full Multi-Loader Parity with Forge 1.20.1 (`common-core/core/logistics/*` + NeoForge 1.21.1 DataComponents & `Capabilities.ItemHandler.BLOCK`)**:
    - Implemented staggered, bounded abandoned-drop collection (`VillagerLogisticsController`, `DropOriginTracker`, `DropEligibilityPolicy`) with player proximity yielding, separate abandoned vs player-toss grace periods, strict player death-drop protection (`LivingDropsEvent` + corpse/grave checks), exclusive target ownership respect, settlement boundary enforcement (Townstead / MCA / MCA: Kingdoms / standalone), anti-loop villager redrop cooldowns, exclusive drop reservations, and collector concurrency caps.
    - Added dynamic mod-aware classification (`ItemClassifierBridge` using reload-cached `RecipeManager`, NeoForge `ComposterBlock.getValue` DataMaps, `DataComponents`, `c:`/Townstead/custom singular `tags/item/` & `tags/block/` tags, and `data/<namespace>/mcaactivities/sorting/*.json` datapack rules) with absolute preservation by default for valuable, enchanted, custom-named, container-bearing, or unrecognized items.
    - Added multi-factor storage routing (`StorageRoutingScorer`) across Food & Agriculture, Equipment & Valuables, and Materials & Supplies with full **Townstead** (`VillagesApi`, `WorkApi`, `StorageRoles`, `BuildingStorageRoles`, `RoomOwnershipAccess`, `VillageStorageIndex` invalidation), **Locks Reforged** (`LocksUtil.locked` reflective binding now active on NeoForge 1.21.1 as well), **MCA: Crime**, and standalone fallbacks.
    - Added authentic reserve-respecting `ComposterBlock` composting, explicit-waste-only designated disposal (`#mcaactivities:waste_disposal_blocks` / named Trash bins), `/activities logistics status`, and `/activities logistics classify`.
- **Comprehensive Villager AI & Self-Sufficiency Overhaul (`[autonomy_overhaul]` config)**:
  - **Autonomous Survival & Deep Townstead Integration**:
    - Added proactive hunger, thirst, and fatigue management harmonizing with **Townstead** (never interrupting active `VillagerConsumptionManager` animations or smoothly running `RefuelTask` walks, syncing failed destinations with `TargetReachabilityCache`, sharing container reservations with `ConsumableTargetClaims`, and respecting `FoodSafety`, `ThermalCare`, and `VillagerControl` priority ownership) while keeping survival mechanics authentic.
    - Added real village drinking-water sourcing and vessel refilling across water cauldrons (including Townstead `Amenities.WorldSource` registration), wells, clean-water blocks, and safe shorelines, plus water purification/boiling and raw-food cooking at lit campfires, furnaces, smokers, and tagged cooking stations.
    - Added population-aware settlement shortage coordination (`SettlementShortagePlanner` + `SettlementSurvivalCoordinator`) with anti-hoarding personal ration caps, surplus ready-food/drink and harvested raw-produce/wheat communal storage deposits, mature crop harvesting with replanting, wheat-to-bread baking, safe berry foraging fallbacks, and cooperative caregiving for hungry, thirsty, collapsed, or dependent neighbors.
    - Added time-skip and chunk-unload burst protection (`TimeSkipDeltaSanitizer`) so sleep/time skips or chunk-unload gaps never dump bogus single-tick survival drain bursts while preserving normal active drain.
    - Respected room, bed, and storage ownership and locks across **Townstead** (`RoomOwnershipAccess`, `#townstead:not_storage`, `#townstead:storage_roles/personal`) and **MCA: Crime** (`McaCrimeApi.isLockedAgainst`, `blocksAutomatedTransfer`).
  - **Advanced Pathfinding, Hazard Avoidance & Escalating Recovery**:
    - Added a scoped `WalkNodeEvaluator` enhancement (`mcaactivities.nav.mixins.json`) and extensible singular `tags/block/` tags (`#mcaactivities:navigation_hazards`, `#mcaactivities:preferred_paths`, `#mcaactivities:drinkable_water_blocks`, `#mcaactivities:cooking_stations`, `#mcaactivities:confinement_barriers`) classifying exact per-cell path types and node geometry so villagers prefer roads, paths, stairs, slabs, and bridges over swimming or rough terrain, avoid hazards, reject impassable vertical/head-height trapdoors, low partial-block overhangs, and barrier tops, and treat locked or private doors as impassable.
    - Added `VillagerDoorHandler` to reliably open unlocked wooden doors, fence gates, and modded hand-openable doors strictly along active paths while checking all nearby villagers, players, and approaching paths before closing and refusing iron doors, locked doors, and decorative/structural trapdoors.
    - Implemented exact progressive stuck recovery (`1s` gentle local steering -> `2s` repath -> `5s` short validated safe step along reachable paths -> `8s` abandon with oscillation timeout and dynamically invalidated unreachable-target memory), water recovery (`3s` shoreline -> `10s` dry land + drowning rescue), accidental pit/enclosure escape strictly gated against escaping prisons/detention/locked cells/Stay, and deterministic crowd/doorway yielding with bounded multi-slot destination reservations and accessibility-probed candidate selection.
  - **Context-Aware Behavioral Arbitration, Stay, Follow & Home/Night/Weather**:
    - Added `VillagerPriorityArbiter` with actual tier-based dispatch, hysteresis, and anti-oscillation damping, authoritative persisted **Stay** with stationary self-care, multiplayer-safe responsive **Follow** with pet-like safe catch-up teleportation, distance-scaled dusk recall, broken/occupied home bed recovery and borrowing, storm/night shelter seeking (preferring own indoor home first), nocturnal/night-duty guard respect, and `/activities ai status`, `/activities ai diagnose <npc>`, and `/activities settlement status` commands.
- **Board Challenge Flow, World-First Tabletop Controls & Reservation Protection**:
  - Added `BoardChallengeScreen` (press **`V`** or right-click with an **Activity Journal** on an idle chessboard or game table) with nearby villager distance, skill tier, side choice, server-capped difficulty overrides, and separate Practice mode, plus `BoardReservationService` keyed by `(dimension, BlockPos)` and optional board-view keybind **`G`** (`key.mcaactivities.open_board_view`) so pressing `Esc` dismisses the screen without resigning or reopening on the next turn.
  - Added explosion, block-break (`EventPriority.LOWEST`), multi-block piston push protection, and chunk-unload recovery grace periods for reserved tabletop boards. (Table Top Craft has no upstream NeoForge 1.21.1 release, so its optional bridge reports `UNAVAILABLE_API` while native `ChessboardBlock` and `GameTableBlock` gameplay remains fully supported.)
- **Upgraded Tabletop AI Engines, Progression & Persistence**:
  - Brought NeoForge 1.21.1 to full shared `common-core/` parity: per-villager, per-game skill, progression, play style, and rivalry profiles (`NpcGameProfile`), tapered `ChessEvaluator` + check-safe quiescence `ChessSearchEngine` + `ChessDrawPolicy`, bitboard `ConnectFourAi` with exact late-endgame solver, optimal `TicTacToeAi`, and priority-scheduled off-thread `AsyncGameWorker` with expanded `ActivitiesConfig` budgets and venue policies.
  - Upgraded `ActivitiesSavedData` to Schema v2 (with v1 migration) persisting repetition/drop histories, game profiles, rematch state, and match history; added `/activities recover` and expanded `/activities` diagnostics, plus `McaActivitiesApi.isEntityInActivity(UUID)` and network protocol `2`.
- **Full MCA: Quests 2.0.x Integration on NeoForge 1.21.1**:
  - Upgraded `QuestsBridge` from the 1.9.3 fallback to register `SocialActivityProvider` and publish notable community gatherings and activity conversation topics via `NarrativeApi`.

### Improved
- **MCA Reborn 7.8.x Personality, Interaction & Compatibility Support**:
  - Normalized namespaced MCA 7.7+/7.8+ personality IDs (such as `mca:friendly` and `mca:introverted`) and legacy aliases across villager preference seeding, tabletop AI playstyles, activity dialogue selection, and localized UI labels in the Activity Selection and Activity Journal screens.
  - Refined Shift + Right-Click villager interaction handling onto both `EntityInteractSpecific` and `EntityInteract` at `EventPriority.LOW` with a 1-tick deduplication window, only intercepting empty hand, Activity Journal, or edible food during an active meal.
  - Replaced MCA's side-effecting/removed `shouldGrieve` reflection lookup with non-mutating Brain activity inspection (`Activity.PANIC` and `mca:grieve`), and verified runtime binding coverage through MCA Reborn `7.8.5+1.21.1`.
- **Cross-Mod Companion Alignment & Cooperative Actor Leases**:
  - Rebuilt against updated companion APIs: **MCA: Reputation `0.7.3`**, **MCA: Kingdoms `0.6.2`**, **MCA: Quests `2.0.6`**, and **MCA: Crime `1.0.6`** (retaining **Townstead `0.8.0`** API), and aligned optional companion version ranges in `neoforge.mods.toml`.
  - Active villagers now publish the `mcaactivities:active` lease marker and step aside immediately when preempted by higher-priority companion leases (`mcacrime:detained`, `mcakingdoms:duty`, `mcaquests:escort`), with emergency, crime, and preemption interruptions exempt from negative relationship penalties.
  - Resolved canonical character UUIDs for **MCA: Mob Compatibility** actors across preferences, memories, social consequences, and pair cooldowns, and respected `maySocialize` during villager interaction and autonomous gathering selection.
  - Prevented autonomous recreation scheduling from recruiting hungry, thirsty, drowsy, or staying villagers before their survival needs are met.
- **Datapacks & Performance**:
  - Wired `data/<namespace>/mcaactivities/preferences/*.json` profession defaults into villager preference seeding, and ensured datapack stories and dialogue replace built-in fallbacks instead of duplicating them on reload.
  - Staggered per-NPC threat/detention scans, navigation/survival evaluations, and cached chunk-safe settlement scans (zero chunk force-loading), switched location discovery caching to bounded LRU eviction, and cached parsed chess positions on `ChessboardBlockEntity`.

### Fixed
- **Player Orders, Dialogue, Seating & Townstead Chronicle Reliability**:
  - Villagers immediately yield out of active activities when given MCA Follow, Stay, Go Home, or Chore orders; standing up from a seat preserves Go Home walk targets.
  - Villagers talking to a player pause travel and are never pulled into autonomous activities; fixed open-ground seat churn and Take a Walk waypoint dispatch.
  - Shipped `data/mcaactivities/chronicle_event/gathering.json` so major gatherings record cleanly in Townstead 0.8.x chronicles, reported Townstead 0.7.x cleanly as `UNAVAILABLE_API`, logged Townstead failures once, and printed the real mod version in `/activities export`.
- **Temporary Visual Props & Death Recovery**:
  - Stamped temporary activity props with `mca_suite:temporary_prop` / `mca:temporary` and persisted displaced held items in entity data, restoring original items at `EventPriority.HIGHEST` before death loot runs and on entity reload after chunk unloads or crashes. Irreversible death withdrawal now runs at `EventPriority.LOWEST` only on uncanceled deaths.
- **Tabletop Games & Board Safety**:
  - Fixed spectator clicks on reserved boards being swallowed silently on the client, and added active match state resync when a player logs back in.
  - Added automatic cleanup for finished-match rematch HUD prompts (after 30 seconds or walking more than 24 blocks away), dynamic keybind tokens (`{BOARD_KEY}`, `{QUICK_KEY}`) and full localization on HUD/Chess badges, and aligned `ChessScreen` panel layout.
  - Revalidated requester and villager availability, leases, and proximity before consuming rematch state; enforced `enableDiceGame`, `maxGroupSize`, NPC eligibility, and table reservation on Tavern Dice; rejected out-of-bounds chess squares, invalid promotion characters, and stale `<= 0` revisions server-side.
- **Activities, Invitations, Seating & Dimensions**:
  - Enabled autonomous recreation scheduling, NPC-initiated invitations, and scheduled invitation reminders across all loaded dimensions rather than only the Overworld, and used exact dimension lookup when recovering saved activities.
  - Scoped seating occupancy by `(dimension, BlockPos)`, auto-evicted stale seats on entity removal, used collision-safe dismount positions, honored external `SeatingProvider` offsets and `mcaactivities:seating` / `mcaactivities:game_tables` block tags, and stopped treating top slabs or upside-down stairs as seats.
  - Fixed accepting a future-scheduled invitation launching immediately instead of waiting until the scheduled tick, added Activity Journal controls for postponed (`Accept`/`Decline`) and accepted (`Cancel`) invitations, enforced sender/invitee authorization on invitation actions, and enforced `maxGroupSize` and `pairActivityCooldownTicks` consistently.
  - Added cleanup hooks when breaking `ActivityMarkerBlock` or `PicnicBlanketBlock`, enforced actual MCA building bounds (explicitly excluding private houses) for autonomous `DESIGNATED_VENUES` tabletop play, mapped Townstead dining/kitchen/bakery halls to `dining_area`, and stopped `/activities reload` from forcing the Activity Journal open for all players.
  - Applied `matchHistoryRetention`, persisted NPC invite cooldowns and fishing windows across restarts, and pruned expired terminal matches while keeping active rematch contexts intact.

## [0.1.0] - 2026-12-13

Initial public foundational release for **Minecraft 1.20.1 (Forge)** and **Minecraft 1.21.1 (NeoForge)**.

### Added
- **Shared Core Architecture (`common-core/`)**:
  - 12-stage activity lifecycle state machine (`DISCOVERED` -> `CLOSED`) with distinct terminal/deferral outcomes (`COMPLETED`, `INTERRUPTED`, `CANCELED`, `EXPIRED`, `FAILED`, `POSTPONED`, `WITHDRAWN`).
  - Persistent qualitative NPC preference profiles (`PreferenceAxis`) with personality/profession seeding, bounded positive drift, and gradual discovery tracking.
  - Flexible invitation workflow supporting immediate, scheduled, postponed, declined (with natural NPC feedback), expired, and group invitations.
  - Anti-exploitation social consequence calculator enforcing minimum meaningful duration, repetition damping (`maxDailyRewardedSessionsPerPair`), daily reset pruning, and idempotency keys.
  - Bounded work queue scheduling (`BoundedWorkQueue`), per-player packet rate limiting (`PerPlayerRateLimiter`), lightweight off-screen pair simulation (`OffscreenAbstractSimulator`), and runtime metrics collector (`PerformanceMetricsCollector`).
- **World Gameplay & AI**:
  - Chunk-safe radial location discovery (`LocationDiscoveryService`) consuming MCA village buildings, optional companion settlement APIs, `ActivityMarkerBlock`, native game/picnic furniture, campfires, waterbanks, flowers, and seats without ever force-loading chunks.
  - 11 built-in everyday, outdoor, storytelling, campfire, tavern, and family activities (`BuiltInActivities`).
  - Non-destructive `ActivityNpcController` that steps aside cleanly for sleep, work, panic, attacks, hostile nearby mobs, death, chunk unload, or player withdrawal.
  - Bounded `AutonomousRecreationScheduler` keeping independent NPC recreation naturally lively without exceeding settlement or population caps.
- **Server-Authoritative Tabletop Games**:
  - Complete **Chess** (`ChessPosition`, `ChessMoveGenerator`, `ChessMatchState`) supporting all standard FIDE rules, SAN notation history, claimable vs automatic draws, rematch/resignation, off-thread minimax/alpha-beta `ChessSearchEngine` (`AsyncChessWorker`), and revision-checked server validation.
  - Original **Tavern Dice** (`TavernDiceMatchState`, `TavernDiceAi`) supporting 2–6 players, 3 rounds of 2d6 with 1 optional single-die reroll per turn, sudden-death tie-breakers, and configurable `StakesContract`.
  - Playable **Connect Four** and **Tic-Tac-Toe** with AI opponents, revision-checked turns, and physical board integration.
  - Physical two-way **Table Top Craft** reflection bridge (`TableTopCraftBoardBridge`) on Forge 1.20.1 syncing Chessboard (FEN), Connect Four, Tic-Tac-Toe, and ChessTimer blocks.
- **Blocks, Items, Presentation & Commands**:
  - Blocks/Entities: `chessboard` (`ChessboardBlockEntity` + live piece BER), `game_table` (`GameTableBlockEntity`), `picnic_blanket`, `activity_marker` (`ActivityMarkerBlockEntity`), and `SeatEntity`.
  - Items & Recipes: `chessboard`, `game_table`, `picnic_blanket`, `dice_set`, `dice_cup`, `activity_journal`, `activity_marker`.
  - Dedicated screens (`ActivitySelectionScreen`, `ActivityJournalScreen`, `ChessScreen`, `DiceScreen`, `ConnectFourScreen`, `TicTacToeScreen`), restrained `ActivityHudOverlay`, 7 sound events, and accessibility toggles (`reducedMotion`, `colorBlindMoveIndicators`, sound/notification controls).
  - `/activities` command hierarchy separating read-only inspection subcommands from op-level stop/recover/reload/dev commands.
- **Integrations, Datapacks & Public API**:
  - Versioned `McaActivitiesApi` (`API_VERSION = 1`), 16 lifecycle/game events (`ActivityEvents`), and future extension contracts (`FutureContracts`), distributed in a clean `mcaactivities-0.1.0-api.jar`.
  - Quarantined optional bridges (`CompatHub`) for MCA Reborn, MCA: Conversations, MCA: Quests, MCA: Reputation, MCA: Crime, MCA: Kingdoms, Townstead, and the Runecraft suite (`NoMcaStaticLinkTest` enforced).
  - Datapack reload listener (`data/<ns>/mcaactivities/{categories,activities,stories,dialogue}`) plus standalone example pack (`examples/datapack/mcaactivities-example-pack`) and example API addon (`examples/addon`).

### Fixes & Verification Highlights
- Fixed `LocationDiscoveryService.scanLocalBlocks(...)` to search radially outward from `origin` starting at `dy = 0` so nearby campfires, picnic blankets, seats, and boards are discovered within budget instead of stalling on `dy = -3`.
- Verified `35` JUnit tests + `5/5` live server GameTests on Forge 1.20.1 (`47.4.23`, Java 17) and `33` JUnit tests + `5/5` live server GameTests on NeoForge 1.21.1 (`21.1.268`, Java 21), along with static asset validation (`check_mod.py`: `0 errors, 0 warnings, 0 notes` on both loaders).
