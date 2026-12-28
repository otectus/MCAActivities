# MCA: Activities (`0.1.2`)

Companion mod for **Minecraft Comes Alive: Reborn** adding shared everyday social activities, outdoor recreation, informal village gatherings, autonomous NPC recreation, server-authoritative tabletop games (**Chess**, **Connect Four**, **Tic-Tac-Toe**, and **Tavern Dice**) with full world-first **Table Top Craft** physical board integration, social memories, datapack customization, and a clean public extension API.

Supports **Minecraft 1.20.1 (Forge `47.4.23`, Java 17)** and **Minecraft 1.21.1 (NeoForge `21.1.268`, Java 21)** sharing pure-Java game logic and lifecycle engines under [`common-core/`](common-core).

---

## Key Features in v0.1.2

- **12-Stage Server-Authoritative Activity Lifecycle**: Discovery, invitations (`immediate` or `scheduled`), acceptance/refusal/postponement, chunk-safe location selection, preparation, assembly, active participation, completion/interruption/withdrawal, idempotent social consequences, and historical recording.
- **Persistent Qualitative NPC Preferences & Game Profiles**: Villagers hold personality-, profession-, and trait-seeded interest axes (`NpcPreferenceProfile`) plus per-game skill tiers, capped progression with diminishing returns, play styles, and rivalry memory (`NpcGameProfile`).
- **11 Built-in Social, Outdoor & Group Activities**:
  - Everyday: `mcaactivities:sit_together`, `mcaactivities:take_a_walk`, `mcaactivities:share_meal`, `mcaactivities:quiet_companionship`
  - Outdoor: `mcaactivities:fishing_together`, `mcaactivities:picnic`, `mcaactivities:scenic_relaxation`
  - Social & Family Gatherings: `mcaactivities:campfire_gathering`, `mcaactivities:tavern_gathering`, `mcaactivities:storytelling`, `mcaactivities:family_gathering`
- **Complete Playable Tabletop Games (`4` built-in game activities)**:
  - `mcaactivities:chess`: Full FIDE ruleset (castling, en passant, promotion, threefold/fivefold repetition preserved across saves, 50/75-move rules, insufficient material, stalemate, checkmate, SAN history, reasoned NPC draw offers/claims), perft-verified through depth 4 + Kiwipete + tactical positions, plus off-thread `ChessSearchEngine` NPC opponents (`BEGINNER`, `CASUAL`, `SKILLED`, `EXPERT`).
  - `mcaactivities:connect_four`: `7×6` gravity rules with ordered drop history, 4-in-a-row detection, and iterative-deepening 7-bit-per-column bitboard `ConnectFourAi` (mirrored transposition table, forced-block/suicide-above guard, exact late-endgame solver).
  - `mcaactivities:tic_tac_toe`: Exact move counting, 8-line win/draw detection, and complete O(1) minimax `TicTacToeAi` (`0/4,520` suboptimal moves at Expert).
  - `mcaactivities:tavern_dice`: Original 3-round, 2d6, single-die-reroll social dice game for 2–6 participants with sudden-death tie-breakers and AI risk decision-making.
- **Full World-First Table Top Craft Integration (Forge 1.20.1, `table_top_craft` `6.1.2`)**:
  - Challenge a specific MCA villager from either direction: **Shift + Right-Click** a villager, or press **`V`** / right-click with an **Activity Journal** on any idle Table Top Craft board (all 43 Chessboards, 43 Connect Four boards, Tic-Tac-Toe board, and optional pairing with any of the 43 Chess Clocks; decorative `ChessPieceFigureBlock` excluded).
  - Villagers walk to opposite-side seats or safe standing spots, acknowledge arrival, and play directly on the physical 3D board using native TTC move transitions (preserving `ChessMoveLog`, highlights, animations, particles, custom colors, and human-only advancements).
  - Press **`G`** (`Open Board View`) to open the optional full screen at any time (`Esc` dismisses without resigning or reopening next turn); press **`V`** on a finished board for a revalidated rematch with sides swapped.
  - 9 narrowly gated `@Pseudo` optional mixins (`mcaactivities.mixins.json`) protect reserved boards and paired clocks while leaving unreserved TTC boards, shift-settings, dyeing, resets, and human multiplayer untouched.
- **Physical Furniture & Items**: Native `ChessboardBlock`, `GameTableBlock`, `PicnicBlanketBlock`, `ActivityMarkerBlock`, `SeatEntity`, `DiceSetItem`, `DiceCupItem`, `ActivityJournalItem`.
- **Autonomous Villager AI, Survival & Settlement Item Logistics (`[autonomy_overhaul]`, `[item_logistics]`)**:
  - Unified priority arbitration (`VillagerPriorityArbiter`), hazard-aware pathfinding, progressive stuck/water/hole/crowd recovery, authoritative Stay, responsive Follow, dusk recall, shelter seeking, and authentic Townstead-harmonized survival & settlement self-sufficiency.
  - Intelligent ground-drop collection, dynamic recipe/tag-aware sorting (Food & Agriculture, Equipment & Valuables, Materials & Supplies), reserve-respecting composting, explicit-waste-only designated disposal, Townstead storage-role & building routing, Locks Reforged / MCA: Crime access respect, strict player-priority & death-drop protection, and data-driven sorting rules under `data/<namespace>/mcaactivities/sorting/*.json`.
- **Optional Quarantined Ecosystem Integration**: Optional runtime support for MCA Reborn (pure reflective `MethodHandles`, zero static linkage), Table Top Craft, MCA: Conversations, MCA: Quests, MCA: Reputation, MCA: Crime, MCA: Kingdoms, Townstead (including `chronicle_event/gathering.json` and storage/building recognition), Legendary Survival Overhaul (`2.4.7` canteen NBT/component hydration, refilling, and purification), Hands-On Fishing / Tide / Aquaculture (`#mcaactivities:fishing_equipment` + `FishingRodItem`), Locks Reforged, Effective Instruments, Runic Skills/Races/Gods, and Immersive Smithing.
- **Public Extension API & Datapacks**: Isolated `-api.jar` (`McaActivitiesApi.API_VERSION == 1`), 16 typed events under `ActivityEvents`, example addon, and JSON schema datapack definitions under `data/<namespace>/mcaactivities/*`.

---

## Documentation Index

| Document | Contents |
| :--- | :--- |
| [ARCHITECTURE.md](docs/ARCHITECTURE.md) | Shared `common-core/` vs loader shims, reservations, optional mixins, physical-side isolation, quarantine & API jar verification |
| [ACTIVITY_LIFECYCLE.md](docs/ACTIVITY_LIFECYCLE.md) | 12-stage FSM, invitation states, anti-exploit social consequences, Schema v2 persistence & migration |
| [GAME_RULES.md](docs/GAME_RULES.md) | Chess rules/perft/AI, Tavern Dice rules, Connect Four & Tic-Tac-Toe, Table Top Craft 3D board & clock bridge |
| [PLAYER_GUIDE.md](docs/PLAYER_GUIDE.md) | Inviting NPCs, world-first Table Top Craft play, crafting recipes, controls, config defaults & accessibility |
| [COMMANDS.md](docs/COMMANDS.md) | Complete `/activities` inspection, diagnostics, targeted recovery, and admin/dev commands |
| [INTEGRATIONS.md](docs/INTEGRATIONS.md) | Authoritative ownership boundaries, verified bindings, optional mixins, and documented upstream API blockers |
| [DATAPACKS.md](docs/DATAPACKS.md) | Custom categories, activity definitions, stories, dialogue, Townstead chronicle template & reload behavior |
| [COMPATIBILITY_MATRIX.md](docs/COMPATIBILITY_MATRIX.md) | Tested loader versions, MCA & Table Top Craft probe jars, live companion coexistence & standalone matrix |
| [PERFORMANCE_BENCHMARKS.md](docs/PERFORMANCE_BENCHMARKS.md) | Measured tick overhead, 24-board/100-cycle V12 benchmarks, and adjacent-tier AI quality results |
| [MANUAL_ACCEPTANCE_REPORT.md](docs/MANUAL_ACCEPTANCE_REPORT.md) | T1–T6 regressions, V1–V12 Table Top Craft acceptance matrix, and Scenario A–I traceability |
| [IMPLEMENTATION_REPORT.md](docs/IMPLEMENTATION_REPORT.md) | Release v0.1.0 status, built artifacts & SHA-256 checksums, verified checks, and known limitations |
| [CHANGELOG.md](CHANGELOG.md) | Detailed release changelog |

---

## Building from Source (Offline Verified)

- **Forge 1.20.1 (Java 17)**:
  - Check & build: `/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh /home/otectus/Projects/Mods/MCAActivities check build apiJar --offline`
  - Live server GameTests: `/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh /home/otectus/Projects/Mods/MCAActivities runGameTestServer --offline`
  - Output jars: `build/libs/mcaactivities-0.1.2.jar`, `mcaactivities-0.1.2-api.jar`, `mcaactivities-0.1.2-sources.jar`
- **NeoForge 1.21.1 (Java 21)**:
  - Check & build: `/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh /home/otectus/Projects/Mods/MCAActivities/neoforge-1.21.1 check build apiJar --offline`
  - Live server GameTests: `/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh /home/otectus/Projects/Mods/MCAActivities/neoforge-1.21.1 runGameTestServer --offline`

License: [`GPL-3.0-only`](LICENSE).
