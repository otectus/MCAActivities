# Companion Mod Integrations & Extension Contracts (`0.1.2`)

Every companion integration in **MCA: Activities** is strictly **optional at compile time or quarantined via pure reflection**. When any optional mod is missing, disabled in `mcaactivities-common.toml`, or exposes an incompatible version, the mod degrades cleanly without throwing `NoClassDefFoundError`.

---

## 1. Authoritative Ownership Boundaries

| System | Authoritative Owner | MCA: Activities Role |
| :--- | :--- | :--- |
| Villager Identity, Relationships (`hearts`), Family, Professions, Movement | **MCA Reborn** (`mca`) | Consumer via pure `MethodHandles` (`McaBinding`) |
| Dialogue Flow, Dispositions (`WARMTH`/`TRUST`/`FAMILIARITY`), Memory History | **MCA: Conversations** (`mcaconversations`) | Invokes dialogue/attention checks and appends shared memories reflectively; Conversations owns dialogue state & personal memory storage |
| Formal Quests & Narratives | **MCA: Quests** (`mcaquests`) | Notifies topic hooks and notable gathering outcomes without converting casual recreation into quests |
| Community Reputation | **MCA: Reputation** (`mcareputation`) | Reports bounded major gathering credit (`reputationGate`) with tight per-gathering caps |
| Legal Restrictions & Crime Witness Interruptions | **MCA: Crime** (`mcacrime`) | Respects detain/restraint state and interrupts nearby gatherings safely when violent crime is witnessed; Crime owns legal state |
| Settlement Context, Storage Roles & Emergencies | **MCA: Kingdoms** (`mcakingdoms`) & **Townstead** (`townstead`) | Consumes settlement bounds, Townstead `VillagesApi` buildings, `WorkApi` storage roles/worksites, `RoomOwnershipAccess`, `StorageRoles` / `BuildingStorageRoles`, and `VillageStorageIndex` invalidation; respects busy work schedules and cultural context tags while degrading cleanly to standalone building/workstation/content heuristics when absent. Townstead `0.8.x` records qualifying big gatherings in its village chronicle (`data/mcaactivities/chronicle_event/gathering.json`); `0.7.x` is reported as unavailable |
| Door & Container Lock Protection | **Locks Reforged** (`locks`) & **MCA: Crime** (`mcacrime`) | Reflectively queries `LocksUtil.locked(Level, BlockPos)` on both Forge `1.20.1` and NeoForge `1.21.1` (covering plain cuboids, bound doors, and Create vaults without loading chunks) plus `McaCrimeApi.isLockedAgainst` and `blocksAutomatedTransfer` so villagers never open locked doors or touch locked containers |
| Thirst, Water Vessels & Canteens | **Legendary Survival Overhaul** (`legendarysurvivaloverhaul`) & **Townstead** (`townstead`) | Pure data/NBT (`DataComponents.CUSTOM_DATA` on 1.21.1) and reflective `getMaxCapacity(ItemStack)` integration using LSO `2.4.7`'s real namespaced keys (`legendarysurvivaloverhaul:HydrationCapacity` and `legendarysurvivaloverhaul:HydrationPurity`) with legacy fallback read, refilling, purification, and sip depletion — zero compile-time linkage |
| Modded Fishing Rods (`Fishing Together`) | **Hands-On Fishing** (`handson_fishing`), **Tide** (`tide`), **Aquaculture** & Forge/NeoForge convention tags | Data-driven `#mcaactivities:fishing_equipment` tag (`#forge:tools/fishing_rods` / `#c:tools/fishing_rod`, `#c:tools/fishing_rods`, and `handson_fishing:rod` marked `required: false`) plus `FishingRodItem` subclass recognition and standard `ItemFishedEvent` hooks — zero compile-time linkage |
| 3D Physical Board & Clock Rendering (Forge 1.20.1) | **Table Top Craft** (`table_top_craft`) | Owns reserved matches via `TabletopGameManager`, `BoardReservationService`, `TableTopCraftBoardBridge`, and 9 optional `@Pseudo` mixins while TTC owns all unreserved free play and physical rendering |
| Instrumentation & Future Mods | **Public API** (`mcaactivities-0.1.2-api.jar`) | Exposes `McaActivitiesApi` (incl. `isEntityInActivity`), `TabletopBoardBridge`, 16 events (`ActivityEvents`), and `FutureContracts` |

---

## 2. Verified Bindings & Documented Upstream Blockers

### MCA Reborn (`mca`)
- **Binding**: Pure reflection across `CANDIDATE_ROOTS` (`forge.net.conczin.mca.`, `forge.net.mca.`, `neoforge.net.conczin.mca.`, `neoforge.net.mca.`, `net.conczin.mca.`, `net.mca.`) in [`McaBinding.java`](../src/main/java/dev/otectus/mcaactivities/compat/mca/McaBinding.java). Handles `AgeState.UNASSIGNED` safely on freshly summoned adults while preserving `BABY`/`TODDLER`/`CHILD` age gates.
- **Verified Jars**: Resolves with `Status.BOUND` (`0` unresolved required members) against **8 Forge 1.20.1 MCA versions** plus live dedicated-server verification on **MCA Reborn `7.7.5`**, enforced via `McaBindingProbeTest` and `NoMcaStaticLinkTest`.

### Table Top Craft (`table_top_craft`)
- **Forge 1.20.1 (`1.20.1-6.1.2`)**: **Operational** (SHA-256 `f27c7028ba08932986b170c06abcf991c98af14746ac045e237781b58ac5d82c`).
  - Exact-descriptor reflection in `TableTopCraftBinding` + `TableTopCraftBoardBridge` with independent probes for Chess (`CHESS_CORE`, `CHESS_NATIVE_MOVE`, `CHESS_ANIMATION`), Connect Four (`CONNECT_FOUR`), Tic-Tac-Toe (`TIC_TAC_TOE`), Chess Clock (`TIMER`), and player advancement triggers (`TRIGGERS`).
  - Covers all 43 Chessboards, 43 Connect Four boards, 1 Tic-Tac-Toe board, and 43 Chess Clocks while explicitly excluding decorative `ChessPieceFigureBlock`.
  - 9 narrowly gated `@Pseudo` optional mixins (`mcaactivities.mixins.json`, `TtcMixinPlugin`) guard reserved boards & paired clocks on TTC's server network handlers and clock tick without touching unreserved free play, shift-settings, dyeing, resets, or human multiplayer.
  - Invitations from placed boards use **`V`** (`Quick Invite`) or **Activity Journal** right-click (`TableTopCraftInteractionHandler`), never hijacking TTC's Shift + Right-Click gesture.
  - Verified via `TableTopCraftBindingProbeTest`, `TableTopCraftGeometryTest`, `NoMcaStaticLinkTest`, and live Forge `47.4.23` + MCA `7.7.5` + TTC `6.1.2` dedicated-server execution (`9/9` mixins applied).
- **NeoForge 1.21.1 Blocker**: Upstream **Table Top Craft** has **no NeoForge 1.21.1 release** available. `CompatHub` logs `UNAVAILABLE_API`, native `ChessboardBlock` / `GameTableBlock` handle 1.21.1 tabletop play, and the public `TabletopBoardBridge` SPI stays open.

### MCA: Conversations (`mcaconversations`)
- **Integration Model**: Upstream **MCA: Conversations** publishes no separate `-api.jar` or `api.*` package. `ConversationsBridge` inspects `ConversationPresence`, `VillagerAttention`, `DispositionAxis`, `DispositionApply`, `Dispositions`, and personal history classes exclusively via reflection (verified absent from static bytecode by `NoMcaStaticLinkTest`; live coexistence verified with `2.1.1`).

### MCA: Quests (`mcaquests`), Reputation (`mcareputation`), Crime (`mcacrime`), Kingdoms (`mcakingdoms`), Townstead (`townstead`)
- **Forge 1.20.1**: Built against vendored compile-only `-api.jar` artifacts under `libs/api/` quarantined behind `ModList` gates; live dedicated-server coexistence verified with `mcaquests-2.0.4`, `mcareputation-0.7.2`, `mcacrime-1.0.4` (+ `geckolib-4.8.6`), `mcakingdoms-0.6.1`, `townstead-0.8.2`, and `mcamobcompat-0.4.3`.
- **NeoForge 1.21.1 API Delta**: Vendored `mcaquests-1.9.3-api.jar` lacks 2.0.0's `IntegrationContracts` and `NarrativeApi`, so NeoForge binds `McaQuestsApi.notifyVillagerConversation(player, npc)` and skips `NarrativeApi` cleanly.

### Runecraft Suite (`effectiveinstruments`, `runicskills`, `runic_races`, `runic_gods`, `immersive_smithing`, `runecraftcore`)
- Integrated reflectively inside `RunecraftBridges`:
  - `Effective Instruments`: detects active music performances (`EffectiveInstrumentsAPI#getMobileState`) during tavern/campfire gatherings (live coexistence verified with `1.7.1`).
  - `Runic Races` & `Runic Gods`: supply optional cultural context hints.
  - `Runic Skills` & `Immersive Smithing`: probe readiness paired with `FutureContracts`.
  - **Runecraft Core Blocker**: Exposes no public Java API (`Status.UNAVAILABLE_API`); configure via TOML config and datapack JSON definitions.
