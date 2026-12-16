# Command Reference (`/activities`)

Registered in [`ActivitiesCommand.java`](../src/main/java/dev/otectus/mcaactivities/command/ActivitiesCommand.java) under the root literal `/activities`. Read-only diagnostic and inspection commands are cleanly separated from permission-gated state changes (`hasPermission(2)` / operator level 2).

---

## Read-Only Inspection Commands (Permission Level `0`)

| Command | Purpose |
| :--- | :--- |
| `/activities list` | Lists all registered built-in and datapack activity definitions with enabled flag and participant capacity |
| `/activities active` | Lists live active activity instances with UUID, lifecycle state, participant count, active ticks, and anchor name |
| `/activities scheduled` | Lists open/scheduled/accepted `InvitationRecord` entries with sender and `scheduledTick` |
| `/activities games` | Lists active Chess, Tavern Dice, Connect Four, and Tic-Tac-Toe matches plus rolling `MatchHistoryBuffer` entry count |
| `/activities integrations` | Prints every tracked companion integration (`IntegrationStatusRegistry`) and active/absent/disabled/unavailable state |
| `/activities queues` | Prints pending, processed, and dropped task counts on the `BoundedWorkQueue` plus active instance count |
| `/activities stats` | Outputs `PerformanceMetricsCollector` counters (`tick_samples`, `avg_tick_us`, `max_tick_us`, `avg_scheduler_us`, `chess_searches`, `avg_chess_ms`, `location_cache_hits`, `location_cache_misses`) |
| `/activities locations [radius]` | Discovers valid activity anchors within `radius` (`8..128`, default `activitySearchRadius`) around the caller without force-loading chunks |
| `/activities preferences <npc>` | Displays an MCA villager's qualitative personality/profession classification and stored preference vectors (admin/diagnostic command) |
| `/activities eligibility <npc> <activity>` | Evaluates `InvitationEvaluator` against `<npc>` and `<activity>` showing decision, translation `reasonKey`, weighted score, and suggested alternative |
| `/activities diagnose <npc> <activity>` | Alias for `/activities eligibility <npc> <activity>` |
| `/activities autonomy explain <npc>` | Reports whether autonomous recreation is enabled and whether MCA work/panic/external-system guards currently hold `<npc>` |

---

## Permission-Gated Administrative & Development Commands (`hasPermission(2)`)

| Command | Permission | Purpose |
| :--- | :---: | :--- |
| `/activities export` | OP 2 | Outputs compact diagnostic summary covering active instances, persisted preferences, open invites, markers, match tables, and tick/AI metrics |
| `/activities stop <all\|uuid>` | OP 2 | Safely cancels all active activities or one specified activity UUID cleanly (`admin_stopped`) |
| `/activities recover all` | OP 2 | Emergency unstuck tool releasing all `ActivityNpcController` overrides, removing active temporary `SeatEntity` mounts, and canceling active instances |
| `/activities recover <target>` | OP 2 | Releases a single stuck player or villager cleanly from any tracked activity or seat |
| `/activities reload` | OP 2 | Invalidates location discovery cache and refreshes journal state (pair with vanilla `/reload` to reload JSON datapacks) |
| `/activities dev start <activity> <npc>` | OP 2 | Development testing helper launching `<activity>` immediately between executor/player and `<npc>` at `<npc>`'s location |
