# Acceptance Scenarios & Verification Report (`0.1.0`)

This report distinguishes clearly between **automated verification actually executed** (deterministic JUnit unit tests + headless live Minecraft `runGameTestServer` tests on both Forge `1.20.1` and NeoForge `1.21.1`) and **live graphical player playtesting** that requires a rendered client with MCA Reborn and companion mods present.

---

## Scenario Verification Matrix (Prompt §34)

| Scenario | Automated Coverage Executed | What Requires Live Graphical / Multi-Mod Client Playtest |
| :--- | :--- | :--- |
| **A: Afternoon Fishing with a Friend** | Core registration, fishing equipment tags, `LocationDiscoveryService`, hourly fishing loot-table cap checks (`maxNpcFishingCatchesPerHour`), cooldowns, and anti-farming duration damping verified in `ActivityLifecycleAndSecurityTest`, `SecurityValidationTest`, and `ActivitiesGameTests` | Observing full live MCA villager casting animation, pathfinding along natural riverbanks, and live localized chat cadence in `runClient` with MCA Reborn loaded |
| **B: Unexpected Tavern Invitation** | Invitation proposal, `InvitationEvaluator` refusal/postpone/accept transitions, persistence round-trip (`SavedDataRoundTripTest`), and autonomous gathering cleanup verified | Observing unsolicited toast/dialogue prompt arriving while building in a populated MCA village tavern |
| **C: Genuine Chess Opponent** | 100% ruleset + 5-position Perft (`197,281` at depth 4, Kiwipete, pin/e.p., promotion), `ChessAiTest`, `SecurityValidationTest` (spectator/turn/revision rejection), and live `ChessboardBlockEntity` match creation + break cleanup (`ActivitiesGameTests#chessboardBlockEntityAndMatchLifecycle`) passing on **both loaders** | Interactive mouse click-move UX, sound chimes, promotion dialog buttons, and 3D `ChessboardBlockEntityRenderer` visual alignment on a graphical client |
| **D: Casual Dice Game** | 3-round + tie-breaker rules, single reroll, `TavernDiceAi`, turn enforcement, and persistence verified in `TavernDiceTest`, `SavedDataRoundTripTest`, `PerformanceBenchmarkTest`, and live `ActivitiesGameTests#tavernDiceMatchAndMultiplayerAuthority` passing on **both loaders** | Multi-player live LAN/dedicated server dice roll timing, sounds (`dice_cup_shake`, `dice_roll`), and screen responsiveness |
| **E: Life Without the Player** | Bounded autonomous scheduling (`BoundedWorkQueue`, settlement caps, offscreen pair sim) and autonomous NPC campfire assembly + cleanup verified in `PerformanceBenchmarkTest` and `ActivitiesGameTests` | Observing live two-villager MCA town life spontaneously starting across long world-day cycles |
| **F: Family Life** | `AgeEligibility.FAMILY_ALL_AGES`, `RelationshipRequirement.FAMILY_ONLY`, and `McaCompat` family reflection probes verified across 8 Forge MCA jars & 2 NeoForge MCA jars (`McaBindingProbeTest`) | Live multi-NPC MCA spouse/child family picnic behavior in-world |
| **G: Emergency Interruption** | **Live GameTest** (`ActivitiesGameTests#activityLifecycleLocationDiscoveryAndEmergencyInterrupt`) spawns real server Villagers at a placed Campfire + Picnic Blanket, activates `campfire_gathering`, triggers `interruptActivity(..., "hostile_threat")`, and verifies complete NPC release + entity cleanup on **both Forge 1.20.1 & NeoForge 1.21.1** | Live mob-aggro panic handoff with real zombie attacks during a gathering |
| **H: Standalone Compatibility** | **Both `runGameTestServer` harnesses** explicitly remove all sibling `-api.jar` files from runtime classpath and verify `standaloneQuarantineAndApiAvailability` passes (`all 5 required tests passed`) without `mca`, `mcaconversations`, `mcaquests`, `mcareputation`, `mcacrime`, `mcakingdoms`, `townstead`, or `table_top_craft` loaded | Dedicated server + single-player visual launch check without optional mods |
| **I: Persistent Friendship & Memories** | `SocialConsequenceCalculator` memory significance thresholds, recurring consolidation (`priorTotal >= 2`), idempotent SavedData consequence markers, and `IntegrationQuarantineTest` verified | Multi-day playthrough with live `MCA: Conversations` jar loaded to confirm conversational recall phrasing in dialogue GUI |

---

## Bug Caught & Fixed During Live Server Acceptance Testing

During the initial live Forge `1.20.1` `runGameTestServer` execution, `activityLifecycleLocationDiscoveryAndEmergencyInterrupt` failed with `Failed to discover placed picnic blanket`:
- **Root Cause**: [`LocationDiscoveryService.scanLocalBlocks(...)`](../src/main/java/dev/otectus/mcaactivities/location/LocationDiscoveryService.java) previously began scanning at `dy = -3` with `scanR = 16`, exhausting the per-scan block budget (`256` checks) three blocks underground before reaching `dy = 0`.
- **Fix**: Rewrote `scanLocalBlocks(...)` on both Forge `1.20.1` and NeoForge `1.21.1` to traverse outward in radial square rings (`ring = 0..24`, `dy` ordered `{0, 1, -1, 2, -2}`), discovering nearby surface blocks in the first checks while preserving strict bounded budget caps. Both loaders subsequently passed `5/5` live GameTests (`All 5 required tests passed :)`).
