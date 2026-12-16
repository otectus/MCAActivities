# Changelog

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
