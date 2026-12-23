# Performance Benchmarks & AI Quality Profile (`0.1.0`)

All AI searches execute off-thread on the bounded priority worker pool (`AsyncGameWorker`: default `2` daemon threads, queue capacity `16`, player matches prioritized ahead of autonomous matches, single-job coalescing per match, no `CallerRunsPolicy`).

---

## 1. Test Machine & Runtime

- **Java:** OpenJDK `17.0.21.1` (64-Bit Server VM)
- **CPU / Heap:** 24 logical cores, `7952 MB` max heap (benchmark JVM) / `2048 MB` (live Forge 47.4.23 server)
- **Loader:** Forge `47.4.23` (`Minecraft 1.20.1`)

---

## 2. Matched Tick-Thread Overhead & 100-Cycle Endurance (`V12PerformanceRunner`)

Matched 500-tick runs comparing idle vs active concurrent boards (mix of Chess, Connect Four, and Tic-Tac-Toe with staggered turns, simultaneous off-thread searches, and periodic expiry sweeps):

| Scenario | p50 Tick | p95 Tick | p99 Tick | Added p95 vs Idle | Target | Moves Applied | Off-Thread Searches | Max Queue | Rejections |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **Idle (0 boards)** | `0.005 ms` | `0.021 ms` | `0.030 ms` | — | — | `0` | `0` | `0` | `0` |
| **1 active board** | `0.005 ms` | `0.167 ms` | `0.253 ms` | **`+0.146 ms`** | `< 1.0 ms` | `45` | `45` | `1` | `0` |
| **8 busy boards** | `0.098 ms` | `0.279 ms` | `0.456 ms` | **`+0.258 ms`** | `< 1.0 ms` | `290` | `272` | `3` | `0` |
| **24 boards (configured max)** | `0.101 ms` | `0.306 ms` | `0.873 ms` | **`+0.285 ms`** | `< 2.0 ms` | `651` | `579` | `14` / `16` | `0` |

- **100 Start/End Cycles (incl. 20 mid-search cancellations):** Completed in `54 ms`; `remainingReservations = 0`, `boundedHistorySize = 64` (at cap `64`), `activeWorkersAfterShutdown = 0`, heap `4 MB -> 4 MB` (zero leak).
- **Live Forge 47.4.23 + MCA 7.7.5 + TTC 6.1.2 + 10 Companion Mods (`/activities stats`):**
  - Idle baseline: `avg_tick_us = 24.99–50.68 µs`
  - 3 active physical TTC boards with 6 real MCA villagers: `avg_tick_us = 120.29 µs` (`0.120 ms`), `avg_scheduler_us = 16.50 µs`, `avg_chess_ms = 6.11 ms` (max `11 ms` off-thread).
- **Note:** A continuous 30-minute wall-clock endurance soak and interactive multiplayer Spark profile were not run in this automated session.

---

## 3. AI Quality Gate & Adjacent-Tier Benchmark Results

### Tic-Tac-Toe (`TicTacToeAi`)
- Enumerated all `5,478` reachable states (`4,520` nonterminal) against an independent minimax oracle:
  - Pre-upgrade baseline: `215/4,520` outcome-suboptimal choices (`T2` fork failed).
  - **0.1.0 Final Expert:** **`0/4,520`** outcome-suboptimal choices, **`0`** illegal moves (both seats); `T2` fork (`X--/-O-/--X`) plays edge and draws optimally.

### Connect Four (`ConnectFourAi`)
- **100-Position Late Endgame Exactness (`<= 8` empty cells vs independent exhaustive solver):** **`100/100`** optimal outcomes (`0` suboptimal, `0` illegal).
- **50 Paired Color-Swapped Openings (`100` games per pairing, fixed seeds, 250 ms cap):**

| Pairing | W | D | L | Score | Higher Tier Depth / Nodes / Hits | Lower Tier Depth / Nodes / Hits |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| `CASUAL` vs `BEGINNER` | `91` | `6` | `3` | **`94.0 – 6.0`** | `3.24` / `355` / `0` | `1.59` / `16` / `0` |
| `SKILLED` vs `CASUAL` | `71` | `12` | `17` | **`77.0 – 23.0`** | `5.42` / `1,553` / `51` | `3.29` / `331` / `0` |
| `EXPERT` vs `SKILLED` | `68` | `8` | `24` | **`72.0 – 28.0`** | `7.94` / `10,501` / `827` | `5.59` / `1,574` / `76` |
| `EXPERT` vs `BEGINNER` | `96` | `2` | `2` | **`97.0 – 3.0`** | `7.41` / `11,803` / `608` | `1.60` / `17` / `0` |

*(Zero tier inversions; fixed root fail-low tie-breaking bug discovered during initial `EXPERT vs SKILLED` testing.)*

### Chess (`ChessSearchEngine`, `ChessEvaluator`, `ChessDrawPolicy`)
- **Perft (T5 & T6):** Standard depth 1–4 = `20 / 400 / 8,902 / 197,281`; Kiwipete depth 1–4 = `48 / 2,039 / 97,862 / 4,085,603`.
- **Mandatory Corpus:** `11/11` (`100%`) passed (mates in 1–2, unique evasions, quiet back-rank defense, winning knight underpromotion fork).
- **32-Tactic Independent Suite @ Expert (`30,000` nodes / `500 ms`):** **`31/32` (`96.9%`, target `>= 90%`)**, avg depth `4.44`, avg nodes `12,522`, total `485 ms`. Single miss: `T28 Mate Q on g7` selected `a1h1` (forced mate in 2, slower than mate in 1 at depth 3).
- **50 Paired Color-Swapped Openings (`100` games per pairing, deterministic node budgets):**

| Pairing | W | D | L | Score | Higher Tier Depth / Nodes | Lower Tier Depth / Nodes |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| `CASUAL` vs `BEGINNER` | `77` | `23` | `0` | **`88.5 – 11.5`** | `0.85` / `891` | `0.40` / `247` |
| `SKILLED` vs `CASUAL` | `31` | `56` | `13` | **`59.0 – 41.0`** | `1.22` / `2,473` | `0.75` / `891` |
| `EXPERT` vs `SKILLED` | `24` | `73` | `3` | **`60.5 – 39.5`** | `2.62` / `5,941` | `1.24` / `2,487` |
| `EXPERT` vs `BEGINNER` | `97` | `3` | `0` | **`98.5 – 1.5`** | `2.59` / `5,854` | `0.49` / `244` |
