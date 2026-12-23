# MCA: Activities v0.1.0 — Implementation & Verification Report

## 1. Release Summary

**MCA: Activities** version `0.1.0` delivers the complete foundational release plus full world-first **Table Top Craft** (`1.20.1-6.1.2`) physical board and paired chess clock integration on **Minecraft 1.20.1 (Forge `47.4.23`, Java 17)**, sharing pure-Java game rules, upgraded AI engines, and lifecycle simulation under `common-core/` with **Minecraft 1.21.1 (NeoForge `21.1.268`, Java 21)**.

---

## 2. Built Artifacts (Forge 1.20.1)

| Artifact | Size | SHA-256 | Purpose |
| :--- | :---: | :--- | :--- |
| `build/libs/mcaactivities-0.1.0.jar` | `858 KB` | `d0945e9df7d4a8643f3bfcdbf6e3eca5dd861fe07f26094e968843132ccce1bc` | Reobfuscated mod runtime JAR (includes `mcaactivities.mixins.json` & refmap) |
| `build/libs/mcaactivities-0.1.0-api.jar` | `42 KB` | `5a5ef0ed1dd2c17657641327ac184367b3cdc620d512dfbb97cfbbca827764cc` | Isolated public API (`dev.otectus.mcaactivities.api.*`, `verifyApiJar` clean) |
| `build/libs/mcaactivities-0.1.0-sources.jar` | `382 KB` | `b03897b0ac61029535420e81f888d9fd209c9aeb668a86809c637db230e34a3e` | Sources archive |

---

## 3. Automated & Live Server Verification Summary

| Suite / Tool | Result |
| :--- | :--- |
| `clean check build apiJar --offline` (Forge `1.20.1`, Java `17.0.21.1`) | **PASS** (`verifySiblingApis`, `reobfJar`, `verifyApiJar`, `checkJarContents`, `compileAddonExampleJava`, `test`) |
| JUnit Unit & Regression Suite (`test`) | **74 tests, 0 failures, 0 errors, 0 skipped** across 22 suites (incl. `TtcBaselineRegressionTest` T1–T6, `AiQualityGatesTest`, `TableTopCraftBindingProbeTest`, `TableTopCraftGeometryTest`, `BoardReservationServiceTest`, `AsyncGameWorkerTest`, `SavedDataRoundTripTest` Schema v1/v2, `NoMcaStaticLinkTest`, `McaBindingProbeTest`, `PlayerOrderWatchTest`, `ActivitiesShiftInteractTest`, `SecurityValidationTest`) |
| Live `runGameTestServer --offline` *(standalone, zero companion APIs)* | **8 / 8 passed** (`All 8 required tests passed :)`) |
| Static Check (`check_mod.py`) | **0 errors, 0 warnings, 0 notes** |
| Sibling `neoforge-1.21.1` shared `common-core/` (`test --offline`) | **PASS** (zero regressions) |
| Live Forge `47.4.23` Dedicated Server QA (`V1a`, `V1b`, `V1c`, `V2`–`V11`) | **PASS** — clean boot/shutdown with TTC absent (`NOT_INSTALLED`), TTC disabled (`DISABLED_BY_CONFIG`), and full pairing with MCA Reborn `7.7.5`, Table Top Craft `1.20.1-6.1.2` (`9/9` optional `@Pseudo` mixins applied, all 4 subsystems `OPERATIONAL`), and 10 Runecraft companion mods; real MCA villagers played Chess (`MoveLog` 9 native moves), Connect Four (`16–32` discs preserving custom colors), and Tic-Tac-Toe (completed 9-move game `OXX/XOO/OXX`) onto physical TTC block entities; survived full restart with `loadDiag=0`, `lastMismatch=none`, clean board-break abandonment, targeted `/activities recover board`, and untouched unclaimed TTC board |
| V12 Matched Performance & Endurance (`V12PerformanceRunner`) | **PASS** — `+0.146 ms` added p95 (1 board), `+0.258 ms` (8 boards), `+0.285 ms` (24 concurrent boards, max queue `14/16`, `0` rejections), `100` start/end cycles in `54 ms` (`0` leaked reservations, bounded 64-entry history, flat `4 MB -> 4 MB` heap) |

---

## 4. Documented Limitations & Remaining Interactive Client Checks

1. **Table Top Craft on NeoForge 1.21.1**: Upstream Table Top Craft has no NeoForge `1.21.1` build (`UNAVAILABLE_API`); native `ChessboardBlock` and `GameTableBlock` deliver full tabletop gameplay on `1.21.1`.
2. **MCA: Quests `1.9.3` on NeoForge 1.21.1**: Lacks `IntegrationContracts` and `NarrativeApi`; NeoForge binds `McaQuestsApi.notifyVillagerConversation(player, npc)` cleanly.
3. **MCA: Conversations & Runecraft Core APIs**: `mcaconversations` publishes no separate `-api.jar` and is integrated purely via reflection; `runecraftcore` exposes no Java API (`UNAVAILABLE_API`).
4. **Interactive Graphical Client Playtest & 30-Minute Soak**: Live graphical 1–2 human player clicks on `BoardChallengeScreen`, `[G]`/`Esc` screen dismiss, visual shader/animation toggles, paired clock client rendering, in-game screenshots/recordings, and a continuous 30-minute Spark soak remain for interactive client playtesting; see [MANUAL_ACCEPTANCE_REPORT.md](MANUAL_ACCEPTANCE_REPORT.md).
