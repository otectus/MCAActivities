# Changelog

## [0.2.1] - 2026-12-23

Feature parity, gameplay reliability, and ecosystem compatibility release for **Minecraft 1.21.1 (NeoForge `21.1.268`, Java 21)**.

### Added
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
- **Datapacks & Performance**:
  - Wired `data/<namespace>/mcaactivities/preferences/*.json` profession defaults into villager preference seeding, and ensured datapack stories and dialogue replace built-in fallbacks instead of duplicating them on reload.
  - Staggered per-NPC threat/detention scans, switched location discovery caching to bounded LRU eviction, and cached parsed chess positions on `ChessboardBlockEntity` to avoid per-frame FEN parsing.

### Fixed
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

## [0.1.1] - 2026-12-15

### Fixed
- **Villagers obey you again while they are busy with an activity.** An activity kept steering and seating its
  villagers even after a player used MCA's Follow, Stay, Go Home or a chore, so the order was accepted and then ignored
  until the activity ended. A new order now takes the villager out of the activity.
- Go Home works from a seat. A villager getting up could lose the destination it had just been given and stay where it
  was, most often with MCA 7.7.x and older, which set that destination only once.
- **Villagers are no longer pulled into an activity while you are talking to them.** The check for an open villager menu
  looked for MCA's method on the wrong class and always answered no, unless MCA: Conversations was installed.
- A villager on the way to an activity stands still while you talk to it, instead of walking out of range and closing
  the menu.
- Villagers sitting on open ground are no longer thrown off and given a new seat entity every tick.
- Take a Walk now walks: its waypoints were chosen but villagers were never sent to them.
- **Big gatherings now reach Townstead's village chronicle.** Activities announced them, but shipped no
  `chronicle_event` template for Townstead to write them with, so Townstead 0.8.x recorded nothing. The template is
  `data/mcaactivities/chronicle_event/gathering.json` and can be replaced by a datapack. A gathering needs three or
  more participants and a significant outcome, and is recorded at most once a day for the same host.
- Townstead 0.7.x has no public API; `/activities` now reports it as unavailable instead of as an error.
- A failing Townstead call is logged once instead of disappearing.
- `/activities` diagnostics export prints the real mod version.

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
