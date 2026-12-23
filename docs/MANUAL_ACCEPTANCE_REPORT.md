# Acceptance Scenarios & Verification Report (`0.1.0`)

This report distinguishes clearly between **automated and live dedicated-server verification actually executed** (74 JUnit tests, 8 live `runGameTestServer` tests, and live Forge `47.4.23` + MCA Reborn `7.7.5` + Table Top Craft `6.1.2` + 10 companion mods server runs) and **live interactive graphical client playtesting** requiring human mouse/keyboard sessions.

---

## 1. Reproducible Baseline-vs-Final Regressions (`T1`–`T6`)

Verified in [`TtcBaselineRegressionTest.java`](../common-core/src/test/java/dev/otectus/mcaactivities/core/TtcBaselineRegressionTest.java) and [`SavedDataRoundTripTest.java`](../src/test/java/dev/otectus/mcaactivities/persistence/SavedDataRoundTripTest.java):

| ID | Pre-Upgrade Baseline | Final 0.1.0 Result | Status |
| :--- | :--- | :--- | :---: |
| **T1 · Tic-Tac-Toe Oracle** | `215/4,520` outcome-suboptimal choices | **`0/4,520`** suboptimal, **`0`** illegal across all `5,478` states (both seats, independent oracle) | **PASS** |
| **T2 · Tic-Tac-Toe Fork** | Played corner `2` and lost to `0,4,8,2,6,3,7` | Plays edge (`1/3/5/7`) at `X--/-O-/--X`, draws against optimal continuation | **PASS** |
| **T3 · Stacked Discs `[1,0,0]`** | Color-list reconstruction scrambled to `[0,0,1]` (`gi----`) | Exact `ig----/g-----/...`, animation target `6*0+1 = 1`, ordered `dropHistory` preserved across Schema v2 save/load | **PASS** |
| **T4 · Chess Repetition** | `canClaimThreefoldRepetition()` became `false` after FEN + history restore | Remains **`true`** across `restoreHistoryAndRepetition` and full NBT save/load; distinguishes castling rights and legally available en passant | **PASS** |
| **T5 · Standard Perft (1–4)** | `20 / 400 / 8,902 / 197,281` | Exact match: `20 / 400 / 8,902 / 197,281` | **PASS** |
| **T6 · Kiwipete Perft (1–4)** | `48 / 2,039 / 97,862 / 4,085,603` | Exact match: `48 / 2,039 / 97,862 / 4,085,603` | **PASS** |

---

## 2. Table Top Craft × MCA Acceptance Matrix (`V1`–`V12`)

| ID | Scope | Status | Evidence / Explicit Unrun Checks |
| :--- | :--- | :---: | :--- |
| **V1** | TTC absent, integration off, standalone GameTest, full reference pairing | **VERIFIED** | Live Forge `47.4.23` server booted & exited `0` for TTC absent (`NOT_INSTALLED`), TTC + `enableTableTopCraftIntegration=false` (`DISABLED_BY_CONFIG`), and full pairing (`ACTIVE`, `9/9` optional mixins applied, `0` client classloads); `8/8` standalone GameTests passed. |
| **V2** | 43 chess, 43 C4, 1 TTT, 43 clocks, decorative figure excluded, orientations/neg/origin/dimensions | **VERIFIED** | `TableTopCraftBindingProbeTest` verified `43 / 43 / 1 / 43 / 1` registrations; `TableTopCraftGeometryTest` verified all 4 facings, negative coords, and clock inversion; live `/activities locations` detected all playable families & excluded `chess_piece_figure`/`oak_chess_timer`; GameTest verified `BlockPos.ZERO` & Nether twins. |
| **V3** | Bidirectional invites, refusals, age rules, seat fallback, race contention | **PARTIAL** | Live MCA `7.7.5` eligibility (`ACCEPT` on adult), `BoardReservationService` atomic conflict checks, and `ActivitiesShiftInteractTest` verified. **Unrun:** interactive human client GUI invite flow & path-blocked visual walk check. |
| **V4** | World-first play for all 3 games + mixed GUI + villager-first + rematch | **PARTIAL** | Live Forge `47.4.23` + MCA `7.7.5` + TTC `6.1.2` verified real MCA villagers playing all 3 games onto physical TTC block entities (Chess `MoveLog` 9 native moves, Connect Four `16–32` discs preserving custom colors, Tic-Tac-Toe completed 9-move game `OXX/XOO/OXX`). **Unrun:** interactive human mouse clicks, `[G]`/`Esc` screen dismiss, two-client sync, and live screenshots/recordings. |
| **V5** | Outcomes, move counts, journal, social credit, dedup, rematch side swap | **PARTIAL** | Unit + GameTest + live server verified exact TTT `moveCount`, C4 order, deduplicated history/settlement, and preserved final board. **Unrun:** interactive human rematch click & visual journal layout check. |
| **V6** | Spectator block, stale revision, rate limits, open settings guard | **PARTIAL** | Server `SecurityValidationTest`, GameTests, and `9/9` live applied TTC server-packet guard mixins verified. **Unrun:** two-client concurrent click & pre-opened TTC settings GUI test. |
| **V7** | Chess special moves, `MoveLog`, FEN adoption, clock, colors, animations on/off | **PARTIAL** | Live server verified real `MoveLog` + preserved colors + `PlayPieceAnimations: 1`; unit tests verified 4-arg `FenUtil`, promotion, castling, en passant, clock inversion. **Unrun:** visual animation toggle, shaders, live paired clock ticking on client, and advancement toast check. |
| **V8** | Interrupts, chunk unload, restart recovery mid-match / mid-search | **VERIFIED (server)** | Live Forge `47.4.23` server saved mid-match with active Chess (`rev=14`) & Connect Four (`pieces=28`), restarted cleanly, rebuilt both reservations (`loadDiag=0`, `lastMismatch=none`), and continued play; GameTest verified emergency interrupt cleanup. **Unrun:** live player reconnect and mid-promotion client restart. |
| **V9** | Block break, protection cancel, explosion, piston/contraption | **PARTIAL** | Live `/setblock 0 -60 0 minecraft:air` abandoned active Chess & released reservation without touching active Connect Four or unclaimed Birch board; `BreakEvent(LOWEST)`, `ExplosionEvent.Detonate`, `PistonEvent.Pre` wired. **Unrun:** protection-mod cancel & Create contraption test. |
| **V10** | Native boards, Tavern Dice, unclaimed TTC free play, Runecraft social mods | **VERIFIED (server)** | Unclaimed `table_top_craft:birch_chess` at `8,-60,8` remained untouched (`MoveLog: []`); 10 Runecraft companion mods coexisted with 0 MCA:Activities errors; GameTests verified native boards & Tavern Dice. **Unrun:** live two-human free play beside a villager match. |
| **V11** | Schema v1 migration, malformed records, missing mod reload, worker errors, recovery | **VERIFIED** | `SavedDataRoundTripTest` verified Schema v1 migration, legacy `"Practice Partner"` quarantine, and corrupt FEN/floating-disc isolation; `AsyncGameWorkerTest` verified saturation/coalescing; live `/activities recover board` released only the targeted board. |
| **V12** | Matched tick overhead, 24 concurrent boards, 100 cycles, 30-min soak | **PARTIAL** | `V12PerformanceRunner` measured `+0.146 ms` (1 board), `+0.258 ms` (8 boards), `+0.285 ms` (24 boards, max queue `14/16`), 100 cycles in `54 ms` (`0` leaks, flat `4 MB` heap); live server `/activities stats` averaged `0.120 ms/tick` with 3 active TTC boards. **Unrun:** continuous 30-minute soak & Spark capture. |

---

## 3. Core Activity Scenarios (`A`–`I`)

| Scenario | Automated / Live Server Coverage | Interactive Client Follow-Up |
| :--- | :--- | :--- |
| **A: Afternoon Fishing** | Tags, `LocationDiscoveryService`, hourly loot-table cap, cooldowns, and anti-farming damping verified in unit + GameTests | Live casting animation & riverbank pathfinding in `runClient` |
| **B: Unexpected Tavern Invitation** | `InvitationEvaluator`, persistence round-trip, and autonomous gathering cleanup verified | Live toast/dialogue pacing in a populated village tavern |
| **C: Genuine Chess Opponent** | Perft T5/T6, 32-tactic corpus (`31/32`), adjacent-tier tournaments, `SecurityValidationTest`, native GameTest, and live MCA × TTC Chess match | Live human click-move UX, promotion dialog, paired clock visuals |
| **D: Casual Dice Game** | 3-round + tie-breaker rules, single reroll, `TavernDiceAi`, and live `ActivitiesGameTests` | Multi-player LAN dice sound timing & screen responsiveness |
| **E: Life Without the Player** | Bounded scheduling, opt-in venue policy, settlement caps, and live MCA villager matches | Long multi-day observation of autonomous village routines |
| **F: Family Life** | `AgeEligibility`, `RelationshipRequirement`, and MCA reflection probes verified | Live multi-NPC spouse/child family picnic in-world |
| **G: Emergency Interruption** | Live GameTest (`activityLifecycleLocationDiscoveryAndEmergencyInterrupt`) + `PlayerOrderWatchTest` verified | Live mob-aggro panic handoff with zombies during gathering |
| **H: Standalone Compatibility** | `8/8` standalone GameTests with all sibling API jars excluded + live V1a server without TTC | Single-player graphical launch without optional mods |
| **I: Persistent Friendship & Memories** | `SocialConsequenceCalculator`, `NpcGameProfile`, idempotent SavedData markers, Townstead `gathering.json` verified | Multi-day dialogue recall check with `MCA: Conversations` UI |

---

## 4. Bugs Caught & Fixed During Verification

1. **Connect Four Root Fail-Low Tier Inversion (`ConnectFourAi.java`)**: Adjacent-tier testing revealed `EXPERT` losing to `SKILLED` (`27–73`) because `EXPERT` randomly sampled root columns whose fail-low alpha bound equaled `bestScore`. Fixed `EXPERT`/`SKILLED` to play the exact PV move and gave `CASUAL` a clean full root window; re-test flipped `EXPERT vs SKILLED` to **`72.0 – 28.0`** with zero inversions across all tiers.
2. **Queued Cancellation Counter Leak (`AsyncGameWorker.java`)**: `AsyncGameWorkerTest` caught `PrioritizedJob.run()` returning early on cancelled tasks without decrementing `queuedCounter` or completing the future. Fixed to cancel futures immediately and always run cleanup in `finally`.
3. **Console Command NPE (`InvitationManager.java`)**: Live server QA revealed `/activities eligibility` threw NPE from server console when `player == null`. Added clean null guards so server operators can diagnose villagers from console.
4. **MCA `AgeState.UNASSIGNED` Handling (`McaCompat.java`)**: Live MCA `7.7.5` testing revealed freshly summoned adult villagers report `AgeState.UNASSIGNED`, triggering false `age_ineligible` declines. Updated `getAgeGroup` to fall back to `AgeableMob#isBaby()` for `UNASSIGNED` while preserving `BABY`/`TODDLER`/`CHILD` gates.
5. **Radial Location Discovery (`LocationDiscoveryService.java`)**: Fixed radial outward scans to start at `dy = 0` and enforce exact game compatibility (`bridgeGameMatchesDesired`) on physical bridge boards.
