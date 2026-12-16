# Performance Benchmarks & Scalability Profile (`0.1.0`)

Performance budgets in **MCA: Activities** are designed around large multi-settlement worlds using bounded work queues, staggered intervals, cached chunk-safe discovery, off-thread chess calculation, and zero global per-tick entity scans.

---

## 1. Reproducible Benchmark Harness (`PerformanceBenchmarkTest`)

Benchmark harness in [`PerformanceBenchmarkTest.java`](../common-core/src/test/java/dev/otectus/mcaactivities/core/PerformanceBenchmarkTest.java) simulates:
- **500 persistent NPC profiles** partitioned across **10 settlements** (`50 NPCs/settlement`)
- **200 scheduler ticks** draining bounded offscreen simulation work (`BoundedWorkQueue`, max 4 ops/tick)
- **20 midgame Chess AI searches** (`r1bq1rk1/ppp2ppp/2np1n2/2b1p3/2B1P3/2NP1N2/PPP2PPP/R1BQ1RK1 w - - 4 7`, alternating `CASUAL` and `SKILLED`, capped at `400 ms` budget)
- **20 complete 3-round Tavern Dice matches** driven by `TavernDiceAi`

### Actual Measured Results (Deterministic Re-run via `-PshowTestOutput`)

| Target Environment | Total 200-Tick Sim | Avg Tick Cost | Max Single-Tick Spike | Avg Scheduler Batch | Avg Chess Search *(off-thread)* | Max Chess Search | 20 Full Dice Matches |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **Forge 1.20.1 (Java 17)** (`gradle-MCAActivities-test-20261213-061813.log`) | `3 ms` | **`16.58 µs`** | `1371.62 µs` | `9.72 µs` | `9.50 ms` | `98 ms` | `4 ms` |
| **NeoForge 1.21.1 (Java 21)** (`gradle-neoforge-1.21.1-test-20261213-061823.log`) | `6 ms` | **`30.34 µs`** | `3128.36 µs` | `24.94 µs` | `9.25 ms` | `82 ms` | `5 ms` |

*(Note: Chess searches execute off the server tick thread on daemon workers in `AsyncChessWorker` and never block server ticks.)*

### Chess Move-Generation Perft Timing
- **Forge 1.20.1 (`ChessPerftTest`, 5 positions up to depth 4)**: `0.094 s` (`~379,192` leaf nodes verified across standard, Kiwipete, pin, castling/promotion, and check suites).
- **NeoForge 1.21.1 (`ChessPerftTest`, 5 positions up to depth 4)**: `0.093 s`.

---

## 2. Runtime Safeguards & Configured Defaults (`ActivitiesConfig`)

| Safeguard | Config Key | Default | Effect |
| :--- | :--- | :---: | :--- |
| Tick scheduling cadence | `schedulerIntervalTicks` | `200` (10s) | Autonomous proposals run staggered, never every tick |
| Concurrent activity cap | `maxConcurrentActivities` | `24` | Hard cap preventing unbounded world simulation |
| Per-settlement throttle | `maxActivitiesPerSettlement` | `3` | Prevents one village from spamming simultaneous gatherings |
| Population engagement cap | `maxAutonomousPopulationFraction` | `0.35` | Keeps majority of villagers free for chores/professions/commerce |
| Chunk-load prevention | `level.isLoaded(pos)` check | Always on | Never force-loads chunks during discovery, seating, or cleanup |
| Radial bounded block scan | `locationValidationBudgetPerTick` | `16` (`*48` budget cap) | Scans outward radially from `origin` starting at `dy=0`, cached for `600` ticks |
| Bounded queues & spam guards | `eventQueueBudgetPerTick` | `8` | `BoundedWorkQueue` + `PerPlayerRateLimiter` protect against UI/network bursts |
| Off-thread chess search | `chessSearchTimeBudgetMs` / `chessSearchNodeBudget` | `500 ms` / `30,000` nodes | Isolated immutable snapshots; stale revisions safely discarded on server thread |

---

## 3. Profiling Status Note

Synthetic scaling (`PerformanceBenchmarkTest`) and live 5-test standalone `runGameTestServer` runs (`1.191 s` in-server GameTest duration on NeoForge 1.21.1) are measured and reproducible offline. **Live `spark` profiling under an interactive modded multiplayer pack containing active MCA villagers and companion mods** requires a human/live server session and was not executed in this offline build environment.
