# MCA: Activities (`0.1.1`)

Companion mod for **Minecraft Comes Alive: Reborn** adding shared everyday social activities, outdoor recreation, informal village gatherings, autonomous NPC recreation, server-authoritative tabletop games (Chess & Tavern Dice, plus optional Table Top Craft board sync), social memories, datapack customization, and a clean public extension API.

Supports **Minecraft 1.20.1 (Forge `47.4.23`, Java 17)** and **Minecraft 1.21.1 (NeoForge `21.1.268`, Java 21)** sharing pure-Java game logic and lifecycle engines under [`common-core/`](common-core).

---

## Key Features in v0.1.0

- **12-Stage Server-Authoritative Activity Lifecycle**: Discovery, invitations (`immediate` or `scheduled`), acceptance/refusal/postponement, chunk-safe location selection, preparation, assembly, active participation, completion/interruption/withdrawal, idempotent social consequences, and historical recording.
- **Persistent Qualitative NPC Preferences**: Villagers hold personality-, profession-, and culture-seeded interest axes (fishing, chess, dice, walking, storytelling, music, quiet companionship, social gatherings, etc.) that evolve within tight bounds and reveal naturally rather than as raw debug stats.
- **11 Built-in Social, Outdoor & Group Activities**:
  - Everyday: `mcaactivities:sit_together`, `mcaactivities:take_a_walk`, `mcaactivities:share_meal`, `mcaactivities:quiet_companionship`
  - Outdoor: `mcaactivities:fishing_together`, `mcaactivities:picnic`, `mcaactivities:scenic_relaxation`
  - Social & Family Gatherings: `mcaactivities:campfire_gathering`, `mcaactivities:tavern_gathering`, `mcaactivities:storytelling`, `mcaactivities:family_gathering`
- **Complete Playable Tabletop Games** (`4` built-in game activities):
  - `mcaactivities:chess`: Full FIDE ruleset (castling, en passant, promotion, threefold/fivefold repetition, 50/75-move rules, insufficient material, stalemate, checkmate, SAN history, draw offers/claims), perft-verified through depth 4 + Kiwipete + tactical positions, plus off-thread `ChessSearchEngine` NPC opponents (`BEGINNER`, `CASUAL`, `SKILLED`, `EXPERT`).
  - `mcaactivities:tavern_dice`: Original 3-round, 2d6, single-die-reroll social dice game for 2–6 participants with sudden-death tie-breakers and AI risk decision-making.
  - `mcaactivities:connect_four` & `mcaactivities:tic_tac_toe`: Server-authoritative rules, AI opponents, standalone GUI, and **two-way 3D physical board sync** when **Table Top Craft** (`table_top_craft`) is installed on Forge 1.20.1.
- **Physical Furniture & Items**: Native `ChessboardBlock`, `GameTableBlock`, `PicnicBlanketBlock`, `ActivityMarkerBlock`, `SeatEntity`, `DiceSetItem`, `DiceCupItem`, `ActivityJournalItem`.
- **Optional Quarantined Ecosystem Integration**: Optional runtime support for MCA Reborn (required only dynamically via reflective `MethodHandles`, or degrades cleanly in standalone tests), MCA: Conversations, MCA: Quests, MCA: Reputation, MCA: Crime, MCA: Kingdoms, Townstead, Effective Instruments, Runic Skills/Races/Gods, Immersive Smithing, and Table Top Craft.
- **Public Extension API & Datapacks**: Isolated `-api.jar` (`McaActivitiesApi.API_VERSION == 1`), 16 typed events under `ActivityEvents`, example addon, and JSON schema datapack definitions under `data/<namespace>/mcaactivities/*`.

---

## Documentation Index

| Document | Contents |
| :--- | :--- |
| [ARCHITECTURE.md](docs/ARCHITECTURE.md) | Shared `common-core/` vs loader shims, physical-side isolation, quarantine & API jar verification |
| [ACTIVITY_LIFECYCLE.md](docs/ACTIVITY_LIFECYCLE.md) | 12-stage FSM, invitation states, anti-exploit social consequences, persistence & crash recovery policies |
| [GAME_RULES.md](docs/GAME_RULES.md) | Chess rules/perft/AI, Tavern Dice rules, Connect Four & Tic-Tac-Toe, Table Top Craft 3D board bridge |
| [PLAYER_GUIDE.md](docs/PLAYER_GUIDE.md) | Inviting NPCs, joining gatherings, crafting recipes, controls, accessibility options |
| [COMMANDS.md](docs/COMMANDS.md) | Complete `/activities` inspection, diagnostic, and permission-gated admin/dev commands |
| [INTEGRATIONS.md](docs/INTEGRATIONS.md) | Authoritative ownership boundaries, verified bindings, and documented upstream API blockers |
| [DATAPACKS.md](docs/DATAPACKS.md) | Custom categories, activity definitions, stories, dialogue, reload behavior & example pack |
| [COMPATIBILITY_MATRIX.md](docs/COMPATIBILITY_MATRIX.md) | Tested loader versions, MCA probe jars, sibling API jars, and standalone matrix |
| [PERFORMANCE_BENCHMARKS.md](docs/PERFORMANCE_BENCHMARKS.md) | Measured tick overhead, scheduler budgets, chess AI latencies, and chunk-safety rules |
| [MANUAL_ACCEPTANCE_REPORT.md](docs/MANUAL_ACCEPTANCE_REPORT.md) | Scenario A–I traceability across automated JUnit + GameTests and pending live-client manual checks |
| [IMPLEMENTATION_REPORT.md](docs/IMPLEMENTATION_REPORT.md) | Release v0.1.0 status, built artifacts, verified checks, and known limitations |

---

## Building from Source (Offline Verified)

- **Forge 1.20.1 (Java 17)**:
  - Check & build: `/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh /home/otectus/Projects/MCAActivities check build apiJar --offline`
  - Live server GameTests: `/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh /home/otectus/Projects/MCAActivities runGameTestServer --offline`
  - Output jars: `build/libs/mcaactivities-0.1.1.jar`, `mcaactivities-0.1.1-api.jar`, `mcaactivities-0.1.1-sources.jar`
- **NeoForge 1.21.1 (Java 21)**:
  - Check & build: `/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh /home/otectus/Projects/MCAActivities/neoforge-1.21.1 check build apiJar --offline`
  - Live server GameTests: `/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh /home/otectus/Projects/MCAActivities/neoforge-1.21.1 runGameTestServer --offline`
  - Output jars: `neoforge-1.21.1/build/libs/mcaactivities-0.1.1.jar`, `mcaactivities-0.1.1-api.jar`, `mcaactivities-0.1.1-sources.jar`

License: [`GPL-3.0-only`](LICENSE).
