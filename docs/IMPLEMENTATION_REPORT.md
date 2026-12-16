# MCA: Activities v0.1.0 — Final Implementation Report

## 1. Release Summary

**MCA: Activities** version `0.1.0` delivers the complete foundational release targets across **Minecraft 1.20.1 (Forge `47.4.23`, Java 17)** and **Minecraft 1.21.1 (NeoForge `21.1.268`, Java 21)**, powered by shared pure-Java domain simulation under `common-core/`.

All 7 planned implementation milestones (architectural foundations, social coordination, 11 everyday/outdoor/group activities, 4 playable server-authoritative tabletop games, social consequences & quarantined integrations, custom blocks/items/assets/UI/commands/datapacks, and cross-loader regression + live GameTest verification) have been implemented and verified.

---

## 2. Built Artifacts

| Platform | Artifact Path | Purpose | Size |
| :--- | :--- | :--- | :---: |
| Forge 1.20.1 | `build/libs/mcaactivities-0.1.0.jar` | Mod runtime jar (reobfuscated) | Verified |
| Forge 1.20.1 | `build/libs/mcaactivities-0.1.0-api.jar` | Isolated public API (`dev.otectus.mcaactivities.api.*`, `verifyApiJar` clean) | Verified |
| Forge 1.20.1 | `build/libs/mcaactivities-0.1.0-sources.jar` | Sources archive | Verified |
| NeoForge 1.21.1 | `neoforge-1.21.1/build/libs/mcaactivities-0.1.0.jar` | Mod runtime jar | Verified |
| NeoForge 1.21.1 | `neoforge-1.21.1/build/libs/mcaactivities-0.1.0-api.jar` | Isolated public API (`verifyApiJar` clean) | Verified |
| NeoForge 1.21.1 | `neoforge-1.21.1/build/libs/mcaactivities-0.1.0-sources.jar` | Sources archive | Verified |

---

## 3. Automated Verification Summary

| Suite / Tool | Forge 1.20.1 Result | NeoForge 1.21.1 Result |
| :--- | :--- | :--- |
| `./gradlew-quiet.sh <repo> check --offline` | **PASS** (includes `verifySiblingApis`, `verifyApiJar`, `checkJarContents`, `compileAddonExampleJava`, `test`) | **PASS** (includes `verifySiblingApis`, `verifyApiJar`, `checkJarContents`, `compileAddonExampleJava`, `test`) |
| JUnit Test Suite (`test`) | **35 tests, 0 failures, 0 errors, 0 skipped** (`1.135 s`) across 13 suites | **33 tests, 0 failures, 0 errors, 0 skipped** (`1.548 s`) across 12 suites |
| `McaBindingProbeTest` (Reflective MCA Binding) | `BOUND` on all 8 probed MCA `1.20.1` jars (`0` unresolved required members) | `BOUND` on both POM-cached MCA `1.21.1` jars (`EGdYukBI`, `ZvtiqhuE`, `0` unresolved required members) |
| `TableTopCraftBindingProbeTest` | `BOUND` against `table_top_craft-forge-1.20.1-6.1.2.jar` | Omitted (upstream TTC has no NeoForge `1.21.1` release) |
| `NoMcaStaticLinkTest` | **PASS** (zero static bytecode refs to MCA, TTC, Conversations, Runecraft) | **PASS** |
| Live `runGameTestServer --offline` *(standalone)* | **5 / 5 passed** (`All 5 required tests passed :)`) | **5 / 5 passed** (`All 5 required tests passed :)`, `1.191 s`) |
| Static Check (`check_mod.py`) | **0 errors, 0 warnings, 0 notes** | **0 errors, 0 warnings, 0 notes** |

---

## 4. Documented Limitations, Ecosystem Gaps & Untested Interactive Checks

1. **Table Top Craft on NeoForge 1.21.1**: Upstream Table Top Craft does not ship a NeoForge `1.21.1` build. Native `ChessboardBlock` and `GameTableBlock` deliver complete 3D/GUI gameplay on `1.21.1`, `CompatHub` reports `"table_top_craft"` as `UNAVAILABLE_API`, and `TabletopBoardBridge` preserves the SPI contract for future adapters.
2. **MCA: Quests `1.9.3` on NeoForge 1.21.1**: Unlike Forge `2.0.0-api`, `mcaquests-1.9.3-api.jar` lacks `IntegrationContracts` and `NarrativeApi`, so NeoForge binds `McaQuestsApi.notifyVillagerConversation(player, npc)` and skips `NarrativeApi` narrative publishing cleanly.
3. **MCA: Conversations & Runecraft Core APIs**: `mcaconversations` publishes no separate `-api.jar` and is integrated purely via reflection; `runecraftcore` exposes no Java API (`UNAVAILABLE_API`), customized via datapacks and config.
4. **Live Graphical Client & Modpack `spark` Profiling**: Headless Gradle unit tests and standalone server GameTests do not replace graphical player interaction tests (`runClient`, GUI clicks, sound timing, visual rendering alongside live MCA villagers and companion mods) or live `spark` profiler captures in a populated modpack server; see [MANUAL_ACCEPTANCE_REPORT.md](MANUAL_ACCEPTANCE_REPORT.md).
