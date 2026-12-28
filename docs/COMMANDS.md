# Command Reference (`/activities`)

Registered in [`ActivitiesCommand.java`](../src/main/java/dev/otectus/mcaactivities/command/ActivitiesCommand.java) under `/activities`. Read-only inspection commands (permission level `0`) are separated from state-changing operator commands (`hasPermission(2)`).

---

## Read-Only Inspection Commands (Permission Level `0`)

| Command | Purpose |
| :--- | :--- |
| `/activities list` | Lists all registered built-in and datapack activity definitions (`chess`, `connect_four`, `tic_tac_toe`, `tavern_dice`, social activities) |
| `/activities active` | Lists live activity instances with UUID, lifecycle state, participant count, active ticks, and anchor |
| `/activities scheduled` | Lists open/scheduled/accepted invitations |
| `/activities games` | Lists active Chess, Tavern Dice, Connect Four, and Tic-Tac-Toe matches with revision, reserved board `(dim@x,y,z)`, generation token, paired clock times, pause state, last mismatch, and `AsyncGameWorker` load |
| `/activities integrations` | Reports every companion integration plus Table Top Craft version, per-game capability states (`chess`, `c4`, `ttt`, `timer`), hook status, applied mixins, and failed mixins |
| `/activities queues` | Prints `BoundedWorkQueue` counters and active instance count |
| `/activities stats` | Prints `PerformanceMetricsCollector` tick/scheduler/chess timing, `AsyncGameWorker` last depth/nodes/ms, and reserved board count |
| `/activities locations [radius]` | Discovers valid activity anchors within `radius` (`8..128`) without force-loading chunks |
| `/activities preferences <npc>` | Displays an MCA villager's personality/profession classification and preference vectors |
| `/activities eligibility <npc> <activity>` | Evaluates `InvitationEvaluator` showing decision, `reasonKey`, weighted score, and suggested alternative (works from both players and server console) |
| `/activities diagnose <npc> <activity>` | Alias for `/activities eligibility` |
| `/activities autonomy explain <npc>` | Reports autonomy status and MCA/external busy/danger guards for `<npc>` |
| `/activities ai status` | Reports tracked AI overhaul villagers, settlements, navigation recoveries, survival stats, context stats, and item logistics counters |
| `/activities ai diagnose <npc>` | Inspects an individual villager's priority tier, survival needs, navigation/stuck/unreachable state, duty, context action, and item logistics phase |
| `/activities settlement status` | Inspects the nearest settlement cache: population, food/raw/seed reserves, water sources, cooking stations, beds, shelters, containers, composters, and designated disposal receptacles |
| `/activities logistics status` | Reports active item collectors, reserved ground drops, and totals for collected, stored, composted, disposed, player-yielded, and full-storage-deferred items |
| `/activities logistics classify` | Classifies the item held in your main hand using live registry tags, recipes, datapack sorting rules, and settlement reserves (shows category, disposition, matched rule, and protection status) |

---

## Operator & Development Commands (`hasPermission(2)`)

| Command | Permission | Purpose |
| :--- | :---: | :--- |
| `/activities export` | OP 2 | Compact diagnostic snapshot: version, schema version (`2`), active/persisted counts (including `connectFour`, `ticTacToe`, `gameProfiles`, `reserved`), TTC capability summary, AI worker stats, `lastMismatch`, `loadDiag`, and performance metrics |
| `/activities stop <all\|uuid>` | OP 2 | Cleanly cancels all active activities or one specific activity UUID |
| `/activities recover all` | OP 2 | Releases all active NPC controllers, seats, and active instances |
| `/activities recover match <uuid>` | OP 2 | Targeted recovery releasing only the requested tabletop match and its reservation without resetting unrelated boards |
| `/activities recover board <x> <y> <z>` | OP 2 | Targeted recovery releasing only the tabletop reservation at `<x> <y> <z>` without resetting board blocks |
| `/activities recover <target>` | OP 2 | Releases a single stuck player or villager from any tracked activity or seat |
| `/activities reload` | OP 2 | Invalidates location discovery cache and refreshes journal state (pair with `/reload` for datapacks) |
| `/activities dev start <activity> <npc> [<opponent>]` | OP 2 | Launches `<activity>` immediately between executor/player and `<npc>`, or between `<npc>` and `<opponent>` when specified |
