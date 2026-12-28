# Changelog

## [0.1.3] - 2026-12-28

Optional cooperative presentation bridge for **MCA: Unified** (`Forge 1.20.1` & `NeoForge 1.21.1`).

### Added
- **`ActivitiesPresentationHooks` & Cached Journal Snapshot (`ClientPacketHandler`, `ActivityHudOverlay`, `ClientInit`, `ClientForgeEvents`):**
  - Added client-only cooperative bridge (`dev.otectus.mcaactivities.client.ActivitiesPresentationHooks`) supporting optional Activity HUD yield, Activity Journal keybind/open delegation, silent cached journal sync (`ClientPacketHandler.lastJournal()`), and server-validated invitation/board action routing with zero dependency on MCA: Unified.
  - Preserved all physical board interactions, Table Top Craft compatibility, `OPEN_BOARD_VIEW` (`G`), `QUICK_INVITE` (`V`), and native Chess / Connect Four / Tic-Tac-Toe / Tavern Dice screens identically when MCA: Unified is present or absent.

## [0.1.2] - 2026-12-26

Fishing mod compatibility and **Legendary Survival Overhaul** (`2.4.7`) canteen integration fixes for **Minecraft 1.20.1 (Forge `47.4.23`, Java 17)**.

### Fixed
- **Fishing Equipment Tag & Fishing Mod Compatibility (`Fishing Together`)**:
  - Expanded `data/mcaactivities/tags/items/fishing_equipment.json` with optional entries for `#forge:tools/fishing_rods`, `#c:tools/fishing_rod`, and `handson_fishing:rod` alongside `minecraft:fishing_rod`, enabling seamless compatibility with **Hands-On Fishing**, **Tide**, **Aquaculture**, and other Forge fishing mods.
  - Updated `InvitationManager.hasRequiredEquipment` to accept any `FishingRodItem` subclass (as well as `#mcaactivities:fishing_equipment`) in player mainhand/offhand/inventory or NPC mainhand/offhand, and updated `ActivityManager` so villagers already carrying a vanilla or modded fishing rod keep their own rod instead of having it displaced by a temporary vanilla prop.
- **Legendary Survival Overhaul (`2.4.7`) Canteen NBT & Drinking Lifecycle**:
  - Fixed `TownsteadDeepBridge` to read and write LSO's real namespaced NBT keys (`legendarysurvivaloverhaul:HydrationCapacity` and `legendarysurvivaloverhaul:HydrationPurity`) while keeping safe read fallback and clean migration for legacy un-namespaced `Capacity` / `HydrationPurity` tags.
  - Added reflective `CanteenItem#getMaxCapacity(ItemStack)` resolution (with authentic LSO defaults `10` / `20` for regular and large canteens), guarded empty canteens from being treated as drinkable, fixed standalone canteen sipping in `VillagerSurvivalController` to decrement capacity and remove `HydrationPurity` when emptied (instead of deleting the canteen), and freed the source slot before applying drinks so container remainders are never lost when a villager's inventory is full.

## [0.1.1] - 2026-12-23

Comprehensive Villager AI & Self-Sufficiency Overhaul, gameplay reliability, and ecosystem compatibility release for **Minecraft 1.20.1 (Forge `47.4.23`, Java 17)** (consolidated with all post-`0.1.0` improvements).

### Added
- **Intelligent Villager Item Collection, Sorting, Storage, Composting & Safe Waste Disposal (`[item_logistics]` config)**:
  - **Context-Aware Abandoned Drop Collection (`VillagerLogisticsController` + `DropOriginTracker` + `DropEligibilityPolicy`)**:
    - Villagers periodically scan bounded nearby ground drops on staggered per-entity intervals, respecting configurable collection radius, vertical radius, settlement boundaries (Townstead village bounds -> MCA village building bounds -> MCA: Kingdoms bounds -> standalone fallback), inventory capacity pre-checks, destination availability pre-checks, and `maxActiveCollectorsPerSettlement` caps.
    - Strictly prioritizes players: yields immediately when any non-spectator player is within `playerExclusionRadius` (even mid-walk), enforces separate grace periods for non-player abandoned drops (`abandonedDropGraceTicks`, default 10s) vs intentionally player-dropped items (`playerDropGraceTicks`, default 60s), honors pickup delays and exclusive `ItemEntity` targets, strictly protects player death drops (`LivingDropsEvent` + corpse/grave proximity detection, `protectPlayerDeathDrops = true`), and stamps villager-dropped items to prevent pickup/drop loops.
    - Plays natural animations (`lookControl`, arm swing, `Mob#take` item-arc animation, chest/barrel/composter audio), physically navigates via `VillagerNavigationController` (inheriting hazard avoidance, door handling, locked-door respect, stuck recovery, and crowd yielding), and yields cleanly to emergencies, detention, combat, Stay, Follow, survival needs, storms, sleep, and active work/activities while keeping collected items safely inside the villager's real persisted inventory (zero duplication, zero item loss).
  - **Dynamic Mod-Aware Classification & Absolute Preservation (`ItemClassificationEngine` + `ItemClassifierBridge`)**:
    - Classifies vanilla and modded items dynamically using a reload-cached `RecipeManager` ingredient/cooking index, vanilla/Forge/`c:`/Townstead item tags, item classes, burn times, `ComposterBlock` values, NBT/component inspection, datapack sorting rules (`data/<namespace>/mcaactivities/sorting/*.json`), and extensible tags (`#mcaactivities:ignored_drops`, `#mcaactivities:protected_preserve`, `#mcaactivities:disposable_waste`, `#mcaactivities:compostable_priority`, category tags).
    - Guarantees absolute protection against unintended item loss: enchanted, custom-named, rare/epic, relic, container-with-contents, custom-data, or unrecognized modded items ALWAYS default to `UNCLASSIFIED_PRESERVE` / `STORE` and are never composted or destroyed.
  - **Intelligent Storage Routing, Composting & Responsible Waste Disposal (`StorageRoutingScorer`)**:
    - Routes Food & Agriculture to pantries, granaries, kitchens, bakeries, farms, and smoker/campfire storage; Equipment & Valuables to armories, treasuries, smithies, and smithing-table/anvil storage; Materials & Supplies to profession-matched workshops, libraries, weaving mills, mason yards, and stack-consolidated containers, with seamless Townstead `BuildingSnapshot` / `StorageRoles` / `BuildingStorageRoles` / `RoomOwnershipAccess` / `VillageStorageIndex` invalidation, **Locks Reforged** (`LocksUtil.locked`), **MCA: Crime**, and standalone fallback support.
    - Authentically deposits surplus compostable organics into accessible `ComposterBlock`s (harvesting ready bone meal first) only when settlement food and seed reserves are healthy.
    - Responsibly routes ONLY explicitly recognized worthless waste (`#mcaactivities:disposable_waste` / `explicitWasteItems`) to explicitly designated disposal receptacles (`#mcaactivities:waste_disposal_blocks` or custom-named `Trash`/`Waste`/`Disposal` containers), preserving safely whenever no disposal mechanism exists.
  - **Diagnostics & Commands**: Added `/activities logistics status`, `/activities logistics classify` (inspect held item classification live), enriched `/activities settlement status` (seed reserves, composters, disposal receptacles) and `/activities ai diagnose <npc>`.
- **Comprehensive Villager AI & Self-Sufficiency Overhaul (`[autonomy_overhaul]` config)**:
  - **Autonomous Survival & Deep Townstead Integration**:
    - Added proactive hunger, thirst, and fatigue management that harmonizes with **Townstead** (never interrupting active `VillagerConsumptionManager` animations or smoothly running `RefuelTask` walks, syncing failed destinations with `TargetReachabilityCache`, sharing container reservations with `ConsumableTargetClaims`, and respecting `FoodSafety`, `ThermalCare`, and `VillagerControl` priority ownership) while keeping all survival mechanics authentic.
    - Added real village drinking-water sourcing and vessel refilling for **Legendary Survival Overhaul** and Townstead thirst bridges across water cauldrons (lowering fill levels authentically and registering a real `Amenities.WorldSource` with Townstead), village wells, clean-water blocks, and safe shorelines, plus water purification/boiling and raw-food cooking at lit campfires, furnaces, smokers, and tagged cooking stations.
    - Added population-aware settlement shortage coordination (`SettlementShortagePlanner` + `SettlementSurvivalCoordinator`) with anti-hoarding personal ration caps, surplus ready-food/drink and harvested raw-produce/wheat communal storage deposits, mature crop harvesting with automatic replanting, wheat-to-bread baking, safe sweet-berry foraging fallbacks, and cooperative caregiving where surplus villagers hand real food or drinks to hungry, thirsty, collapsed, or dependent neighbors.
    - Added time-skip and chunk-unload burst protection (`TimeSkipDeltaSanitizer`) so sleeping through the night, `/time set`, or chunk-unload gaps no longer dump multi-hour single-tick hunger/thirst/fatigue bursts on villagers while leaving normal active drain completely untouched.
    - Respected room, bed, and storage ownership and locks across **Townstead** (`RoomOwnershipAccess`, `#townstead:not_storage`, `#townstead:storage_roles/personal`), **LocksReforged**, and **MCA: Crime** (`McaCrimeApi.isLockedAgainst`, `blocksAutomatedTransfer`).
  - **Advanced Pathfinding, Hazard Avoidance & Escalating Recovery**:
    - Added a scoped `WalkNodeEvaluator` enhancement (`mcaactivities.nav.mixins.json`) and extensible data tags (`#mcaactivities:navigation_hazards`, `#mcaactivities:preferred_paths`, `#mcaactivities:drinkable_water_blocks`, `#mcaactivities:cooking_stations`, `#mcaactivities:confinement_barriers`) classifying exact per-cell path types and node geometry so villagers prefer established roads, paths, stairs, slabs, and bridges over swimming or rough terrain, avoid damaging hazards, reject impassable vertical/head-height trapdoors, low partial-block overhangs, and barrier tops, and treat locked or private doors as impassable.
    - Added `VillagerDoorHandler` to reliably open unlocked wooden doors, fence gates, and modded hand-openable doors strictly along active paths while checking all nearby villagers, players, and approaching paths before closing (preventing doorway slamming across MCA genders) and refusing iron doors, locked doors, and decorative/structural trapdoors.
    - Implemented exact progressive stuck recovery (`1s` gentle local steering -> `2s` route recalculation -> `5s` short validated safe repositioning along reachable paths -> `8s` destination abandon with oscillation timeout and exponential unreachable-target memory invalidated dynamically on nearby block changes), strictly suppressed during legitimate stationary states (sleeping, working, eating/drinking, sitting, conversing, staying, waiting).
    - Implemented water recovery (`3s` seek safe shoreline -> `10s` validated dry-land reposition, plus immediate drowning rescue) and accidental pit/enclosure escape strictly gated by confinement and room/post detection so imprisoned, detained, iron-bar-enclosed, locked-room, or staying villagers can never escape intentional confinement.
    - Added deterministic crowd and doorway yielding (`CrowdYieldCoordinator`) with bounded multi-slot destination reservations and accessibility-probed candidate selection to spread villagers across multiple chests, water sources, cooking stations, beds, and shelters without bottleneck dogpiling.
  - **Context-Aware Behavioral Arbitration, Stay, Follow & Home/Night/Weather**:
    - Added `VillagerPriorityArbiter` with actual tier-based dispatch, hysteresis, and anti-oscillation damping unifying environmental emergencies, detention/external leases, combat/panic, authoritative Stay, Follow/conversations, survival needs, shelter, shortage duties, rest, work, caregiving, and recreation.
    - Enforced authoritative **Stay** orders persisted across reloads and chunk transitions (preventing autonomous wandering, Townstead refuel/rest overrides, home-seeking, and recovery displacement while allowing stationary self-care from own inventory or adjacent unlocked chests/water).
    - Enhanced **Follow** behavior with brisk catch-up movement and pet-like safe catch-up teleportation when separated or persistently obstructed while respecting dimensions, combat, hazards, Stay, confinement, and multiplayer player identity.
    - Added distance-scaled dusk return-home recall, broken/occupied/unreachable home bed recovery and unoccupied bed borrowing, thunderstorm/night indoor shelter seeking (preferring own indoor home first), and full respect for nocturnal chronotypes and night-duty guards.
  - Added `/activities ai status`, `/activities ai diagnose <npc>`, and `/activities settlement status` diagnostic subcommands.

### Improved
- **MCA Reborn 7.7.x Personality & Compatibility Support**:
  - Normalized namespaced MCA 7.7+ personality IDs (such as `mca:friendly` and `mca:introverted`) and legacy aliases across villager preference seeding, tabletop AI playstyles, activity dialogue selection, and localized UI labels in the Activity Selection and Activity Journal screens.
  - Replaced MCA's side-effecting `shouldGrieve` reflection lookup with non-mutating Brain activity inspection (`Activity.PANIC` and `mca:grieve`), and verified runtime binding coverage through MCA Reborn `7.7.6+1.20.1`.
- **Cross-Mod Companion Alignment & Cooperative Actor Leases**:
  - Rebuilt against updated companion APIs: **MCA: Reputation `0.7.3`**, **MCA: Kingdoms `0.6.2`**, **MCA: Quests `2.0.6`**, and **MCA: Crime `1.0.6`** (retaining **Townstead `0.8.0`** API).
  - Active villagers now publish the `mcaactivities:active` lease marker and step aside immediately when preempted by higher-priority companion leases (`mcacrime:detained`, `mcakingdoms:duty`, `mcaquests:escort`), with emergency, crime, and preemption interruptions exempt from negative relationship penalties.
  - Resolved canonical character UUIDs for **MCA: Mob Compatibility** actors across preferences, memories, social consequences, and pair cooldowns, and respected `maySocialize` during autonomous gathering selection.
  - Prevented autonomous recreation scheduling from recruiting hungry, thirsty, drowsy, or staying villagers before their survival needs are met.
- **Datapacks & Performance**:
  - Wired `data/<namespace>/mcaactivities/preferences/*.json` profession defaults into villager preference seeding, and ensured datapack stories and dialogue replace built-in fallbacks instead of duplicating them on reload.
  - Staggered per-NPC threat/detention scans, navigation/survival evaluations, and cached chunk-safe settlement scans (zero chunk force-loading), switched location discovery caching to bounded LRU eviction, and cached parsed chess positions on `ChessboardBlockEntity`.

### Fixed
- **Temporary Visual Props & Death Recovery**:
  - Stamped temporary activity props with `mca_suite:temporary_prop` / `mca:temporary` and persisted displaced held items in entity data, restoring original items at `EventPriority.HIGHEST` before death loot runs and on entity reload after chunk unloads or crashes. Irreversible death withdrawal now runs at `EventPriority.LOWEST` only on uncanceled deaths.
- **Tabletop Games, Table Top Craft & Board Safety**:
  - Fixed piston push chains moving or breaking reserved tabletop boards or paired chess clocks by canceling pistons whose full structure resolution affects a reserved block.
  - Fixed Table Top Craft pawn promotions stalling on the latched `waitingForPromotion` flag instead of committing once the piece slide timer finishes.
  - Fixed spectator and paired chess clock clicks on reserved boards being swallowed silently on the client, and added active match state resync when a player logs back in.
  - Added automatic cleanup for finished-match rematch HUD prompts (after 30 seconds or walking more than 24 blocks away), dynamic keybind tokens (`{BOARD_KEY}`, `{QUICK_KEY}`) and full localization on HUD/Chess badges, and aligned `ChessScreen` panel layout.
  - Revalidated requester and villager availability, leases, and proximity before consuming rematch state; enforced `enableDiceGame`, `maxGroupSize`, NPC eligibility, and table reservation on Tavern Dice; rejected out-of-bounds chess squares, invalid promotion characters, and stale `<= 0` revisions server-side.
- **Activities, Invitations, Seating & Dimensions**:
  - Enabled autonomous recreation scheduling, NPC-initiated invitations, and scheduled invitation reminders across all loaded dimensions rather than only the Overworld, and used exact dimension lookup when recovering saved activities.
  - Scoped seating occupancy by `(dimension, BlockPos)`, auto-evicted stale seats on entity removal, used collision-safe dismount positions, honored external `SeatingProvider` offsets and `mcaactivities:seating` / `mcaactivities:game_tables` block tags, and stopped treating top slabs or upside-down stairs as seats.
  - Fixed accepting a future-scheduled invitation launching immediately instead of waiting until the scheduled tick, added Activity Journal controls for postponed (`Accept`/`Decline`) and accepted (`Cancel`) invitations, enforced sender/invitee authorization on invitation actions, and enforced `maxGroupSize` and `pairActivityCooldownTicks` consistently.
  - Added cleanup hooks when breaking `ActivityMarkerBlock` or `PicnicBlanketBlock`, enforced actual MCA building bounds (explicitly excluding private houses) for autonomous `DESIGNATED_VENUES` tabletop play, mapped Townstead dining/kitchen/bakery halls to `dining_area`, and stopped `/activities reload` from forcing the Activity Journal open for all players.
  - Applied `matchHistoryRetention`, persisted NPC invite cooldowns and fishing windows across restarts, and pruned expired terminal matches while keeping active rematch contexts intact.

## [0.1.0] - 2026-12-23

Initial public release of **MCA: Activities** for **Minecraft 1.20.1 (Forge `47.4.23`, Java 17)** with shared pure-Java core support for **Minecraft 1.21.1 (NeoForge `21.1.268`, Java 21)**.

### Added
- **Shared Core Architecture (`common-core/`)**:
  - 12-stage activity lifecycle state machine (`DISCOVERED` -> `CLOSED`) with distinct terminal/deferral outcomes (`COMPLETED`, `INTERRUPTED`, `CANCELED`, `EXPIRED`, `FAILED`, `POSTPONED`, `WITHDRAWN`).
  - Persistent qualitative NPC preference profiles (`NpcPreferenceProfile`) and per-villager, per-game skill, progression, play style, and rivalry profiles (`NpcGameProfile`) with capped XP and daily diminishing returns.
  - Flexible invitation workflow supporting immediate, scheduled, postponed, declined (with natural NPC feedback), expired, and group invitations.
  - Anti-exploitation social consequence calculator enforcing minimum meaningful duration, repetition damping (`maxDailyRewardedSessionsPerPair = 3`), daily reset pruning, and idempotency keys.
  - Bounded work queue scheduling (`BoundedWorkQueue`), per-player packet rate limiting (`PerPlayerRateLimiter`), lightweight off-screen pair simulation (`OffscreenAbstractSimulator`), and runtime metrics collector (`PerformanceMetricsCollector`).
- **World Gameplay, Villager AI & 11 Built-in Social Activities**:
  - Chunk-safe radial location discovery (`LocationDiscoveryService`) consuming MCA village buildings, optional companion settlement APIs, `ActivityMarkerBlock`, native furniture, Table Top Craft boards/clocks, campfires, waterbanks, flowers, and seats without ever force-loading chunks.
  - 11 built-in everyday, outdoor, storytelling, campfire, tavern, and family activities (`BuiltInActivities`).
  - Non-destructive `ActivityNpcController` that steps aside immediately for player MCA orders (Follow, Stay, Go Home, Chores), dialogue, sleep, work, panic, attacks, hostile nearby mobs, death, chunk unload, or player withdrawal.
  - Bounded `AutonomousRecreationScheduler` honoring settlement/population caps, opt-in venue policy (`autonomousVenuePolicy`), and external busy guards.
- **Server-Authoritative Tabletop Games & Upgraded AI Engines**:
  - **Chess (`mcaactivities:chess`)**: Complete FIDE ruleset (castling, en passant, promotion, SAN history, threefold/fivefold repetition preserved across saves, 50/75-move rules, insufficient material, stalemate, checkmate, resignation, rematch), perft-verified through depth 4 (standard & Kiwipete), tapered middlegame/endgame `ChessEvaluator`, check-safe fail-soft quiescence `ChessSearchEngine`, and reasoned `ChessDrawPolicy`.
  - **Connect Four (`mcaactivities:connect_four`)**: `7×6` gravity rules with ordered drop history (`[1,0,0]` stacked-disc exactness), last-cell victory before draw, and 7-bit-per-column bitboard `ConnectFourAi` with mirrored transposition table, forced-block/suicide-above guard, and exact late-endgame solver.
  - **Tic-Tac-Toe (`mcaactivities:tic_tac_toe`)**: Exact `moveCount` and `moveHistory`, 8-line win/draw rules, and complete O(1) minimax `TicTacToeAi` (`0/4,520` outcome-suboptimal choices at Expert).
  - **Tavern Dice (`mcaactivities:tavern_dice`)**: Original 3-round, 2d6 single-die-reroll game for 2–6 seats with sudden-death tie-breakers, `TavernDiceAi`, and `StakesContract`.
  - **Bounded Off-Thread AI Worker (`AsyncGameWorker`)**: Priority-scheduled worker pool (`gameAiWorkerThreads = 2`, `gameAiQueueCapacity = 16`, player matches prioritized over autonomous matches, per-match coalescing, no `CallerRunsPolicy`, lifecycle shutdown draining).
- **World-First Table Top Craft Integration (Forge 1.20.1, `table_top_craft` `6.1.2`)**:
  - Bidirectional villager challenges: **Shift + Right-Click** a villager, or press **`V`** / right-click with an **Activity Journal** on an idle TTC board to open `BoardChallengeScreen` (villager distance, skill tier, refusal reasons, side choice, server-capped difficulty override, nearby idle chess clock selector, explicit Use Position / Reset confirmation, separate Practice mode).
  - Full coverage of all 43 Chessboards, 43 Connect Four boards, Tic-Tac-Toe board, and 43 Chess Clocks (excluding decorative `ChessPieceFigureBlock`), with unreserved boards and human free play left completely untouched.
  - Native incremental board transitions: Chess `MoveFactory`/`makeMove` (preserving `ChessMoveLog`, highlights, animations, particles, custom colors, human-only advancements) + 4-arg `FenUtil` rebuilds; Connect Four `addPieceToColumn` with `6 * col + landingRow` animations; Tic-Tac-Toe `setTicTacToeFrameAt(0, cell)` with negative-coordinate top-face hit mapping; optional paired `ChessTimerBlock` coordination (`LEFT`/`RIGHT` button inversion, facing-to-color mapping, animation pauses, flag fall, missing-clock recovery).
  - Unified `BoardReservationService` keyed by `(dimension, BlockPos)` (explicitly supporting `BlockPos.ZERO` and dimension twins) plus 9 narrowly gated optional `@Pseudo` mixins (`mcaactivities.mixins.json`, `TtcMixinPlugin`) protecting reserved boards and paired clocks with zero static TTC bytecode linkage.
  - World-first controls: play directly on placed 3D boards, press **`G`** (`key.mcaactivities.open_board_view`) for the optional full board screen (`Esc` dismisses without resigning or reopening next turn), press **`V`** on a finished board for a revalidated rematch with sides swapped.
- **Blocks, Items, Presentation, Persistence & Commands**:
  - Blocks/Entities: `chessboard` (`ChessboardBlockEntity` + live 3D piece BER), `game_table` (`GameTableBlockEntity`), `picnic_blanket`, `activity_marker` (`ActivityMarkerBlockEntity`), and `SeatEntity`.
  - Items & Recipes: `chessboard`, `game_table`, `picnic_blanket`, `dice_set`, `dice_cup`, `activity_journal`, `activity_marker`.
  - Screens: `ActivitySelectionScreen`, `BoardChallengeScreen`, `ActivityJournalScreen`, `ChessScreen`, `DiceScreen`, `ConnectFourScreen`, `TicTacToeScreen`, restrained `ActivityHudOverlay`, 7 sound events, and accessibility toggles (`reducedMotion`, `colorBlindMoveIndicators`).
  - `ActivitiesSavedData` (`SCHEMA_VERSION = 2`) persisting match metadata, repetition & drop histories, pending animations/promotions, paired clock state, settlement deduplication, and transient spectators, with conservative Schema v1 migration and corrupt-record isolation.
  - `/activities` commands covering inspection (`list`, `active`, `scheduled`, `games`, `integrations`, `queues`, `stats`, `locations`, `preferences`, `eligibility`/`diagnose`, `autonomy explain`) and operator tools (`export`, `stop`, `recover all|match|board|<target>`, `reload`, `dev start <activity> <npc> [<opponent>]`).
- **Integrations, Datapacks & Public API**:
  - Versioned `McaActivitiesApi` (`API_VERSION = 1`, including `isEntityInActivity`), 16 lifecycle/game events (`ActivityEvents`), extended backwards-compatible `TabletopBoardBridge`, and `FutureContracts`, distributed in `mcaactivities-0.1.0-api.jar`.
  - Quarantined optional bridges (`CompatHub`) for MCA Reborn, Table Top Craft, MCA: Conversations, MCA: Quests, MCA: Reputation, MCA: Crime, MCA: Kingdoms, Townstead (including `data/mcaactivities/chronicle_event/gathering.json`), MCA Mob Compat (hostile proxy guard), and the Runecraft suite (`NoMcaStaticLinkTest` enforced).
  - Datapack reload listener (`data/<ns>/mcaactivities/{categories,activities,stories,dialogue}`) plus example pack (`examples/datapack/mcaactivities-example-pack`) and example API addon (`examples/addon`).

### Key Fixes Included in 0.1.0
- Player MCA orders (Follow, Stay, Go Home, Chores) cleanly take villagers out of active activities; standing up from a seat preserves Go Home walk targets.
- Villagers in dialogue with a player are no longer pulled into activities and pause travel while being spoken to; Shift + Right-Click only intercepts empty hand, Activity Journal, or edible food during an active meal.
- Fixed open-ground seating churn and Take a Walk waypoint dispatch; radial outward `LocationDiscoveryService` scans start at `dy = 0` and enforce exact game compatibility on physical bridge boards.
- Fixed Townstead 0.8.x gathering chronicle template (`gathering.json`), Townstead 0.7.x unavailable reporting, single-log Townstead error handling, real mod version in `/activities export`, console null-safety in `/activities eligibility`, and MCA `AgeState.UNASSIGNED` handling on freshly summoned adult villagers.
- Fixed Connect Four stacked-disc sync order, Chess threefold repetition persistence across save/load, Tic-Tac-Toe exact move counting, Connect Four root fail-low tie-breaker tier inversion, and `AsyncGameWorker` queued cancellation counter accounting.
