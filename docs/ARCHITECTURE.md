# MCA: Activities — Architecture (`0.1.0`)

## 1. Multi-Loader Workspace Layout

MCA: Activities shares its pure-Java domain simulation, game rules, AI engines, and lifecycle logic across both target Minecraft loaders while isolating loader registries, networking, optional mixins, and physical-client UI/rendering:

```text
MCAActivities/
├── common-core/src/{main,test}/java/       # Pure-Java rules, AI engines, lifecycle, profiles, datapack schema, metrics
├── src/                                    # Forge 1.20.1 (ForgeGradle 6, Forge 47.4.23, MixinGradle 0.7.38, Java 17)
│   ├── main/java/dev/otectus/mcaactivities/
│   │   ├── api/                            # Public API (packaged cleanly into -api.jar; zero core/compat/MCA/TTC refs)
│   │   ├── activity/                       # Registry impl, BuiltInActivities (15), ActivityManager (12-stage runtime)
│   │   ├── ai/                             # Bounded ActivityNpcController, PlayerOrderWatch & temporary prop/pose cleanup
│   │   ├── autonomy/                       # AutonomousRecreationScheduler (opt-in venue policy, caps, guards)
│   │   ├── block/                          # Native tabletop/gathering blocks, BEs & SeatEntity
│   │   ├── client/                         # @Dist.CLIENT ONLY: Screens (incl. BoardChallengeScreen), BER, HUD, Keybinds
│   │   ├── command/                        # /activities inspection, targeted recovery & admin/dev commands
│   │   ├── compat/                         # Reflective bridges (MCA, TTC + 9 optional @Pseudo mixins, Conversations, Runecraft)
│   │   ├── config/                         # ActivitiesConfig (ForgeConfigSpec)
│   │   ├── datapack/                       # SimplePreparableReloadListener under data/<ns>/mcaactivities/*
│   │   ├── game/                           # TabletopGameManager, BoardReservationService, AsyncGameWorker, AsyncChessWorker
│   │   ├── invitation/                     # InvitationManager
│   │   ├── location/                       # LocationDiscoveryService (exact game compat, clocks, seats) & SeatingService
│   │   ├── network/                        # Forge SimpleChannel (protocol = "2")
│   │   ├── persistence/                    # ActivitiesSavedData (Overworld SavedData, SCHEMA_VERSION = 2 + v1 migration)
│   │   ├── preference/                     # PreferenceManager
│   │   └── social/                         # ApiBackendImpl, ActivityEventDispatcher, SocialConsequenceService
│   ├── main/resources/mcaactivities.mixins.json # Optional TTC mixins (required=false, TtcMixinPlugin)
│   ├── test/java/                          # Unit, SavedData v1/v2, Geometry, Reservations, AsyncWorker, Probes, NoMcaStaticLink
│   └── gameTest/java/                      # Live server-level GameTests (sibling API jars excluded from runtime)
├── neoforge-1.21.1/                        # NeoForge 1.21.1 sibling (ModDevGradle 2.0.149, NeoForge 21.1.268, Java 21)
└── examples/                               # Minimal addon consumer (-api.jar only) + datapack template
```

## 2. Shared Core (`common-core/`) Invariants

Everything inside `dev.otectus.mcaactivities.core.*` has **zero Minecraft or loader imports**, making it deterministically testable without booting a Minecraft client or server:
- `core.lifecycle.*`: `ActivityLifecycleState`, `ActivityLifecycleMachine`, `ActivityDefinitionSpec`, `ActivityInstanceState`, `InvitationEvaluator`, `InvitationRecord`, `NpcPreferenceProfile`, `SocialConsequenceCalculator`, `GroupParticipationRules`.
- `core.game.*`: `NpcGameProfile` (per-game skill, XP progression, play style, rivalry memory), `GameEndReason` (including `FLAG_FALL`), `MatchHistoryBuffer` (deduplicated with elapsed ticks/sides/reason).
- `core.game.chess.*`: Immutable-board `ChessPosition` (`repetitionHash`, `toPhysicalKey`, `validateForAdoption`), `ChessMoveGenerator` (perft-verified), `ChessMatchState`, and `ai.{ChessDifficulty, ChessEvaluator, ChessSearchEngine, ChessDrawPolicy}`.
- `core.game.ttc.*`: `ConnectFourMatchState` (ordered `dropHistory`, snapshot validation, bounded reachability search), `ConnectFourAi` (7-bit-per-column bitboard + mirrored TT + exact endgame solver), `TicTacToeMatchState` (exact `moveCount`/`moveHistory`), `TicTacToeAi` (complete O(1) minimax lookup table).
- `core.game.dice.*`: `TavernDiceMatchState`, `TavernDiceAi`.
- `core.scheduling.*`: `BoundedWorkQueue`, `PerPlayerRateLimiter`, `OffscreenAbstractSimulator`, `PerformanceMetricsCollector`.
- `core.autonomy.*`: `VillagerPriorityTier` (including `SETTLEMENT_MAINTENANCE`), `VillagerPriorityArbiter`, `SettlementShortagePlanner`, `ProgressiveStuckTracker`, `WaterRecoveryTracker`, `HoleEnclosureTracker`, `UnreachableTargetMemory`, `CrowdYieldCoordinator`, `StayAndFollowPolicy`, `TimeSkipDeltaSanitizer`.
- `core.logistics.*`: `ItemCategory`, `ItemDisposition`, `SortingRuleSpec`, `ItemClassificationSignals`, `ItemClassificationEngine` (absolute preservation invariants, composting reserve gating, explicit-waste-only disposal), `DropEligibilityPolicy` (player proximity, grace periods, death-drop protection, ownership, anti-loop cooldowns, settlement bounds), `StorageRoutingScorer`, `ItemCollectionReservationTable`.
- `core.datapack.*`: `SchemaValidator`, `DialogueSelector`, `StoryEntry`.

## 3. Physical-Side Isolation

Dedicated server stability is protected by three structural boundaries:
1. No common, server, network-registration, block, item, or packet-record class imports `net.minecraft.client.*` or calls `Minecraft.getInstance()`.
2. Client UI, keybinds, reserved-board client click interception, and rendering reside exclusively under `dev.otectus.mcaactivities.client.*`, bridged at packet delivery through `ClientPacketHandler.ClientSink` populated during client setup (`ClientInit`).
   - On Forge 1.20.1, S2C `SimpleChannel` handlers dispatch via `DistExecutor.unsafeRunWhenOn(Dist.CLIENT, ...)`.
   - Passive board updates (`openScreen = false`) sync state without opening or reopening screens dismissed with `Esc`.

## 4. Reflection Quarantine, Optional Mixins & API Hygiene

- **Zero Static MCA / TTC / Conversations / Runecraft Bytecode**: Verified by `NoMcaStaticLinkTest`, which scans every compiled `.class` file across `main` output and rejects any constant-pool reference to MCA, Table Top Craft, Conversations, Effective Instruments, Runic Skills/Races/Gods, or Immersive Smithing packages.
- **Optional Table Top Craft Mixins (`TtcMixinPlugin`)**: All 9 TTC server-thread guards (`TtcChessInteractionMixin`, `TtcChessPromotionMixin`, `TtcNewChessGameMixin`, `TtcLoadFenMixin`, `TtcConnectFourInteractionMixin`, `TtcAdjustTimerMixin`, `TtcPauseTimerMixin`, `TtcResetTimerMixin`, `TtcChessTimerTickMixin`) use `@Pseudo`, dotted class target names, `@Coerce Object`, and ASM descriptor pre-verification in `TtcMixinPlugin` before application. When TTC is absent or incompatible, mixins skip silently with zero classloading errors; applied/failed status is exposed via `TtcGuardRegistry` and `/activities integrations`.
- **Compile-Only Companion Isolation**: Vendored `-api.jar` artifacts under `libs/api/` (`verifySiblingApis` SHA-256 verified before `compileJava`) stay quarantined inside nested `CompatHub` gates instantiated strictly inside `ModList.get().isLoaded(...)` checks. `gameTest` excludes `siblingApiFiles` from its runtime classpath and exercises standalone initialization live.
- **Public `-api.jar` Verification (`verifyApiJar`, `checkJarContents`, `compileAddonExampleJava`)**: Gradle verifies that `mcaactivities-0.1.0-api.jar` contains **only** `dev/otectus/mcaactivities/api/**` with zero constant-pool references to `core/`, `client/`, `compat/`, MCA, or TTC internals.

## 5. Threading Model, Board Ownership & Chunk Safety

- All Minecraft entity, level, inventory, block entity, and `SavedData` mutations execute synchronously on the server thread inside tick/packet/event callbacks.
- `BoardReservationService` enforces atomic ownership keyed by `(dimensionId, BlockPos)` (explicitly supporting `BlockPos.ZERO` and dimension twins), monotonic generation tokens, paired clock ownership, and single-reservation-per-actor invariants.
- Chess and Connect Four AI searches run off-thread on `AsyncGameWorker` (bounded daemon pool: default `2` threads, queue `16`, player matches prioritized over autonomous matches, per-match coalescing, lifecycle token invalidation, no `CallerRunsPolicy`). Results return to the server thread and apply only after validating revision, generation, chunk loaded state, and active status.
- `LocationDiscoveryService` and `TabletopGameManager` explicitly guard every block read/write with `level.isLoaded(pos)` and pause physical play on `ChunkEvent.Unload`, never force-loading chunks.
