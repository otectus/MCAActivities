# MCA: Activities — Architecture (`0.1.0`)

## 1. Multi-Loader Workspace Layout

MCA: Activities shares its pure-Java domain simulation, game rules, and lifecycle logic across both target Minecraft loaders while isolating loader registries, networking, and physical-client UI/rendering:

```text
MCAActivities/
├── common-core/src/{main,test}/java/       # Pure-Java rules, AI, lifecycle, preferences, datapack schema, metrics
├── src/                                    # Forge 1.20.1 (ForgeGradle 6, Forge 47.4.23, Java 17)
│   ├── main/java/dev/otectus/mcaactivities/
│   │   ├── api/                            # Public API (packaged cleanly into -api.jar; zero core/compat/MCA refs)
│   │   ├── activity/                       # Registry impl, BuiltInActivities (15), ActivityManager (12-stage runtime)
│   │   ├── ai/                             # Bounded ActivityNpcController & temporary equipment/pose cleanup
│   │   ├── autonomy/                       # AutonomousRecreationScheduler
│   │   ├── block/                          # Native tabletop/gathering blocks, BEs & SeatEntity
│   │   ├── client/                         # @Dist.CLIENT ONLY: Screens, BER, HUD overlay, Keybinds, Sound chimes
│   │   ├── command/                        # /activities inspection & administrative commands
│   │   ├── compat/                         # Reflective bridges (MCA, TTC, Conversations, Runecraft) + gated API bridges
│   │   ├── config/                         # ActivitiesConfig (ForgeConfigSpec / ModConfigSpec)
│   │   ├── datapack/                       # SimplePreparableReloadListener under data/<ns>/mcaactivities/*
│   │   ├── game/                           # TabletopGameManager + AsyncChessWorker (off-thread snapshot search)
│   │   ├── invitation/                     # InvitationManager
│   │   ├── location/                       # LocationDiscoveryService & SeatingService
│   │   ├── network/                        # Forge SimpleChannel vs NeoForge CustomPacketPayload
│   │   ├── persistence/                    # ActivitiesSavedData (World Overworld SavedData)
│   │   ├── preference/                     # PreferenceManager
│   │   └── social/                         # ApiBackendImpl, ActivityEventDispatcher, SocialConsequenceService
│   ├── test/java/                          # Unit, SavedData round-trip, Security, McaBindingProbe, NoMcaStaticLink
│   └── gameTest/java/                      # Live server-level GameTests (sibling API jars excluded from runtime)
├── neoforge-1.21.1/                        # NeoForge 1.21.1 (ModDevGradle 2.0.149, NeoForge 21.1.268, Java 21)
└── examples/                               # Minimal addon consumer (-api.jar only) + datapack template
```

## 2. Shared Core (`common-core/`) Invariants

Everything inside `dev.otectus.mcaactivities.core.*` has **zero Minecraft or loader imports**, making it deterministically testable without booting a Minecraft client or server:
- `core.lifecycle.*`: `ActivityLifecycleState`, `ActivityLifecycleMachine`, `ActivityDefinitionSpec`, `ActivityInstanceState`, `InvitationEvaluator`, `InvitationRecord`, `NpcPreferenceProfile`, `SocialConsequenceCalculator`, `GroupParticipationRules`.
- `core.game.chess.*`: Immutable-board `ChessPosition`, `ChessMoveGenerator` (perft-verified), `ChessMatchState`, and `ai.ChessSearchEngine` (iterative-deepening alpha-beta search operating purely on snapshots + `AtomicBoolean cancelled`).
- `core.game.dice.*`: `TavernDiceMatchState`, `TavernDiceAi`.
- `core.game.ttc.*`: `ConnectFourMatchState`, `ConnectFourAi`, `TicTacToeMatchState`, `TicTacToeAi`.
- `core.scheduling.*`: `BoundedWorkQueue`, `PerPlayerRateLimiter`, `OffscreenAbstractSimulator`, `PerformanceMetricsCollector`.
- `core.datapack.*`: `SchemaValidator`, `DialogueSelector`, `StoryEntry`.

## 3. Physical-Side Isolation

Dedicated server stability is protected by three structural boundaries:
1. No common, server, network-registration, block, item, or packet-record class imports `net.minecraft.client.*` or calls `Minecraft.getInstance()`.
2. Client UI and rendering reside exclusively under `dev.otectus.mcaactivities.client.*` and are bridged at packet delivery through `ClientPacketHandler.ClientSink` (an interface containing only packet DTO types), populated during client setup (`ClientInit`).
   - On Forge 1.20.1, S2C `SimpleChannel` handlers dispatch via `DistExecutor.unsafeRunWhenOn(Dist.CLIENT, ...)`.
   - On NeoForge 1.21.1, `PayloadRegistrar.playToClient(...)` registers S2C handlers that invoke `ClientPacketHandler.handle*(pkt)` on the main thread; `ClientInit` runs only under `@EventBusSubscriber(modid = MOD_ID, value = Dist.CLIENT)`.

## 4. Reflection Quarantine & API Artifact Hygiene

- **Zero Static MCA / TTC / Conversations / Runecraft Bytecode**: Verified by `NoMcaStaticLinkTest`, which scans every compiled `.class` file across `main` output and rejects any constant-pool reference to MCA, Table Top Craft, Conversations, Effective Instruments, Runic Skills/Races/Gods, or Immersive Smithing packages.
- **Compile-Only Companion Isolation**: Vendored `-api.jar` artifacts under `libs/api/` (`verifySiblingApis` SHA-256 verified before `compileJava`) are exposed **only** inside nested gate delegates inside `CompatHub` (`QuestsGate`, `ReputationGate`, `CrimeGate`, `KingdomsGate`, `TownsteadGate`), instantiated strictly inside `ModList.get().isLoaded(...)` guards. `gameTest` explicitly excludes `siblingApiFiles` from its runtime classpath and exercises standalone initialization live.
- **Public `-api.jar` Verification (`verifyApiJar`, `checkJarContents`, `compileAddonExampleJava`)**: Gradle asserts that `mcaactivities-0.1.0-api.jar` contains **only** classes under `dev/otectus/mcaactivities/api/**` with zero constant-pool references to `core/`, `client/`, `compat/`, or MCA internals, while compiling `examples/addon` solely against the public API jar.

## 5. Threading Model & Chunk Safety

- All Minecraft entity, level, inventory, and `SavedData` mutations occur synchronously on the server thread inside tick/packet/event callbacks.
- Chess AI searches run on daemon workers (`AsyncChessWorker`, capped thread pool) using immutable `ChessPosition` snapshots; results return to `ConcurrentHashMap<UUID, CompletedSearch>` queues and are applied back onto `ChessMatchState` on the main server thread only after validating `expectedRevision == match.getRevision()` and checking cancellation/abandonment flags.
- `LocationDiscoveryService` explicitly guards every lookup with `level.isLoaded(pos)` before reading any `BlockState`, preventing forced chunk generation or chunk loading.
