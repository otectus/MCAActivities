# Changelog

## [0.2.1] - 2026-12-23

Maintenance, gameplay reliability, and ecosystem compatibility release for **Minecraft 1.20.1 (Forge `47.4.23`, Java 17)**.

### Improved
- **MCA Reborn 7.7.x Personality & Compatibility Support**:
  - Normalized namespaced MCA 7.7+ personality IDs (such as `mca:friendly` and `mca:introverted`) and legacy aliases across villager preference seeding, tabletop AI playstyles, activity dialogue selection, and localized UI labels in the Activity Selection and Activity Journal screens.
  - Replaced MCA's side-effecting `shouldGrieve` reflection lookup with non-mutating Brain activity inspection (`Activity.PANIC` and `mca:grieve`), and verified runtime binding coverage through MCA Reborn `7.7.6+1.20.1`.
- **Cross-Mod Companion Alignment & Cooperative Actor Leases**:
  - Rebuilt against updated companion APIs: **MCA: Reputation `0.7.3`**, **MCA: Kingdoms `0.6.2`**, **MCA: Quests `2.0.6`**, and **MCA: Crime `1.0.6`** (retaining **Townstead `0.8.0`** API).
  - Active villagers now publish the `mcaactivities:active` lease marker and step aside immediately when preempted by higher-priority companion leases (`mcacrime:detained`, `mcakingdoms:duty`, `mcaquests:escort`), with emergency, crime, and preemption interruptions exempt from negative relationship penalties.
  - Resolved canonical character UUIDs for **MCA: Mob Compatibility** actors across preferences, memories, social consequences, and pair cooldowns, and respected `maySocialize` during autonomous gathering selection.
- **Datapacks & Performance**:
  - Wired `data/<namespace>/mcaactivities/preferences/*.json` profession defaults into villager preference seeding, and ensured datapack stories and dialogue replace built-in fallbacks instead of duplicating them on reload.
  - Staggered per-NPC threat/detention scans, switched location discovery caching to bounded LRU eviction, and cached parsed chess positions on `ChessboardBlockEntity` to avoid per-frame FEN parsing.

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
