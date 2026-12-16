# Companion Mod Integrations & Extension Contracts (`0.1.1`)

Every companion integration in **MCA: Activities** is strictly **optional at compile time or quarantined via pure reflection**. When any optional mod is missing, disabled in `mcaactivities-common.toml`, or exposes an older API version, the mod degrades cleanly without throwing `NoClassDefFoundError`.

---

## 1. Authoritative Ownership Boundaries

| System | Authoritative Owner | MCA: Activities Role |
| :--- | :--- | :--- |
| Villager Identity, Relationships (`hearts`), Family, Professions, Movement | **MCA Reborn** (`mca`) | Consumer via pure `MethodHandles` (`McaBinding`) |
| Dialogue Flow, Dispositions (`WARMTH`/`TRUST`/`FAMILIARITY`), Memory History | **MCA: Conversations** (`mcaconversations`) | Invokes dialogue/attention checks and appends shared memories reflectively; Conversations owns dialogue state & personal memory storage |
| Formal Quests & Narratives | **MCA: Quests** (`mcaquests`) | Notifies topic hooks and notable gathering outcomes without converting casual recreation into quests |
| Community Reputation | **MCA: Reputation** (`mcareputation`) | Reports bounded major gathering credit (`reputationGate`) with tight per-gathering caps |
| Legal Restrictions & Crime Witness Interruptions | **MCA: Crime** (`mcacrime`) | Respects detain/restraint state and interrupts nearby gatherings safely when violent crime is witnessed; Crime owns legal state |
| Settlement Context & Emergencies | **MCA: Kingdoms** (`mcakingdoms`) & **Townstead** (`townstead`) | Consumes settlement status, busy work schedules, and cultural context tags; never overrides Kingdoms/Townstead authority. Townstead `0.8.x` also records big gatherings in its village chronicle (`data/mcaactivities/chronicle_event/gathering.json`); `0.7.x` has no public API and is reported as unavailable |
| 3D Physical Board Rendering (Forge 1.20.1) | **Table Top Craft** (`table_top_craft`) | Reconciles physical board interactions with server-authoritative matches (`TableTopCraftBoardBridge`) |
| Instrumentation & Future Mods | **Public API** (`mcaactivities-0.1.1-api.jar`) | Exposes `McaActivitiesApi`, 16 events (`ActivityEvents`), and `FutureContracts` (`FestivalContract`, `GuildCommerceContract`, `ReligiousActivityContract`, `WorkshopMentorshipContract`, `ChroniclePublisherContract`, `SkillRecreationContract`) |

---

## 2. Verified Bindings & Documented Upstream Blockers

### MCA Reborn (`mca`)
- **Binding**: Pure reflection across `CANDIDATE_ROOTS` (`forge.net.conczin.mca.`, `forge.net.mca.`, `neoforge.net.conczin.mca.`, `neoforge.net.mca.`, `net.conczin.mca.`, `net.mca.`) in [`McaBinding.java`](../src/main/java/dev/otectus/mcaactivities/compat/mca/McaBinding.java).
- **Verified Jars**: Resolves with `Status.BOUND` (`unresolvedRequired = []`) against **8 Forge 1.20.1 MCA versions** and **2 NeoForge 1.21.1 POM-cached MCA builds (`EGdYukBI`, `ZvtiqhuE`)**, enforced via `McaBindingProbeTest` and `NoMcaStaticLinkTest`.

### Table Top Craft (`table_top_craft`)
- **Forge 1.20.1**: **Active** (`table_top_craft-forge-1.20.1-6.1.2.jar` / Modrinth `TSPHNuY1`, SHA-256 `f27c7028ba08932986b170c06abcf991c98af14746ac045e237781b58ac5d82c`). Reflected via `TableTopCraftBinding` + `TableTopCraftBoardBridge` (Chessboard, Connect Four, Tic-Tac-Toe, ChessTimer) and `TableTopCraftInteractionHandler` (Shift+Right-Click NPC challenge). Verified in `TableTopCraftBindingProbeTest`.
- **NeoForge 1.21.1 Blocker**: Upstream **Table Top Craft** has **no NeoForge 1.21.1 release** available. `TableTopCraftBoardBridge.isAvailable()` returns `false`, `CompatHub` logs `IntegrationStatusRegistry.Status.UNAVAILABLE_API`, native `ChessboardBlock` / `GameTableBlock` handle all 1.21.1 tabletop play smoothly, and the public `TabletopBoardBridge` SPI stays open.

### MCA: Conversations (`mcaconversations`)
- **Integration Model**: Upstream **MCA: Conversations** publishes no separate `-api.jar` or `api.*` package. `ConversationsBridge` inspects `ConversationPresence`, `VillagerAttention`, `DispositionAxis`, `DispositionApply`, `Dispositions`, and personal history classes exclusively via standard Java reflection (verified absent from static bytecode by `NoMcaStaticLinkTest`).

### MCA: Quests (`mcaquests`)
- **Forge 1.20.1**: Built cleanly against vendored `mcaquests-2.0.0-api.jar` (`IntegrationContracts` + `NarrativeApi` + `McaQuestsApi`).
- **NeoForge 1.21.1 API Delta**: Vendored NeoForge jar `mcaquests-1.9.3-api.jar` lacks 2.0.0's `IntegrationContracts` and `NarrativeApi`. On NeoForge 1.21.1, [`QuestsBridge`](../neoforge-1.21.1/src/main/java/dev/otectus/mcaactivities/compat/quests/QuestsBridge.java) binds `McaQuestsApi.notifyVillagerConversation(player, npc)` and skips `NarrativeApi` cleanly without errors.

### Runecraft Suite (`effectiveinstruments`, `runicskills`, `runic_races`, `runic_gods`, `immersive_smithing`, `runecraftcore`)
- Integrated reflectively inside `RunecraftBridges`:
  - `Effective Instruments`: detects active music performances (`EffectiveInstrumentsAPI#getMobileState`) during tavern/campfire gatherings.
  - `Runic Races` (`RaceHelper#getRaceId`) & `Runic Gods` (`RunicGodsAPI#getPlayerGodId`): supply optional cultural context hints.
  - `Runic Skills` (`SkillCapability`) & `Immersive Smithing` (`ImmersiveSmithingAPI`): verified probe readiness paired with `FutureContracts.SkillRecreationContract` and `FutureContracts.WorkshopMentorshipContract`.
  - **Runecraft Core Blocker**: Exposes no public Java API (`Status.UNAVAILABLE_API`); pack creators configure Runecraft RPG behavior through MCA: Activities TOML config files and datapack JSON definitions.
