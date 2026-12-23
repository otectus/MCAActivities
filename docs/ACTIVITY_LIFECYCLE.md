# Activity Lifecycle & Social Consequence Specification (`0.1.0`)

## 1. Twelve-Stage Activity Lifecycle

Every live activity tracked by `ActivityManager` uses an `ActivityInstanceState` governed by `ActivityLifecycleMachine`:

| # | `ActivityLifecycleState` | Meaning & Runtime Behavior |
| :---: | :--- | :--- |
| 1 | `DISCOVERED` | Opportunity identified via villager picker, `BoardChallengeScreen`, NPC proposal, or autonomous scheduler |
| 2 | `INVITED` | `InvitationRecord` dispatched with open targets (`PENDING` / `POSTPONED`) |
| 3 | `ACCEPTED` | Target(s) committed after re-checking eligibility, board fingerprint, availability, and distance |
| 4 | `SCHEDULED` | Deferred activity held until `scheduledStartTick` with reminder eligibility |
| 5 | `LOCATION_SELECTED` | Validated loaded `LocationAnchorSnapshot` reserved atomically via `BoardReservationService` |
| 6 | `PREPARING` | Participants bound, optional equipment checked (e.g., rods / food), opposite-side seats/standing spots computed |
| 7 | `TRAVELING` | NPCs walk toward anchor (`ActivityNpcController`); falls back to safe standing spots if a seat disappears, cancels cleanly on blocked access |
| 8 | `INITIATING` | Both participants assembled at the table; villager acknowledges arrival, `TabletopGameManager` creates the bound match (canceling cleanly if match creation fails) |
| 9 | `ACTIVE` | Active recreation, contextual dialogue, optional eating/fishing/storytelling, or server-authoritative board turns & optional paired clock ticks |
| 10 | `COMPLETING` | Normal duration reached or linked game finished via unified `finalizeMatch` (`COMPLETED` / `INTERRUPTED` / `WITHDRAWN`) |
| 11 | `CONSEQUENCES_APPLIED` | `SocialConsequenceCalculator` and `NpcGameProfile` progression evaluated once per match/activity ID (deduplicated in `ActivitiesSavedData`) |
| 12 | `CLOSED` | Entities released, temporary props/seats cleared, board & clock reservations released, history archived |

### Distinct Outcomes (`ActivityOutcome`)

`ActivityLifecycleMachine` distinguishes outcomes so casual interruptions never mimic failed quests:
- `COMPLETED` *(terminal, positive)*
- `INTERRUPTED` *(terminal; immediately frees endangered NPCs on combat/damage/panic/order takeover; applies partial reward only if `activeTicks >= minMeaningfulTicks`)*
- `WITHDRAWN` *(terminal when roster drops below `minParticipants` or player walks away past grace period; zero rewards if withdrawn early)*
- `CANCELED` *(terminal, zero reward)*
- `EXPIRED` *(terminal when invitation or assembly window elapses, zero reward)*
- `FAILED` *(terminal, zero reward)*
- `POSTPONED` *(non-terminal deferral back to `SCHEDULED`)*

## 2. Bidirectional Invitation System & Flexibility

- **From Villager**: **Shift + Right-Click** an MCA villager (empty hand or Activity Journal) or press **`V`** targeting them to open `ActivitySelectionScreen`. Shows qualitative personality tags, discovered interests, eligibility checks, clear refusal/deferral reasons, skill tiers, and group guest selection.
- **From Placed Board (No Crafted Item Required)**: Aim at an idle Table Top Craft board and press **`V`** (or right-click with an **Activity Journal**) to open `BoardChallengeScreen`, showing nearby villagers with distance, game skill, refusal reasons, side choice (First / Second / Random), optional server-capped difficulty override, nearby idle chess clock pairing, Use Position vs confirmed Reset & Start on non-empty boards, and explicit Practice mode (no social credit).
- **NPC-Initiated (`AutonomousRecreationScheduler`)**: Periodically proposes activities to online players when idle (never interrupting players in activities, combat, or active dialogue) and schedules villager-vs-villager games only on opted-in idle boards matching `autonomousVenuePolicy`.
- **Decline Grace & Player Order Priority**: Declining an invitation carries zero heart penalty; giving a villager an MCA Follow, Stay, Go Home, or Chore order immediately releases them from any activity (`PlayerOrderWatch`).

## 3. Anti-Spam & Consequence Safeguards

In [`SocialConsequenceCalculator.java`](../common-core/src/main/java/dev/otectus/mcaactivities/core/lifecycle/SocialConsequenceCalculator.java) and [`NpcGameProfile.java`](../common-core/src/main/java/dev/otectus/mcaactivities/core/game/NpcGameProfile.java):
- **Minimum Meaningful Duration & Moves**: Early withdrawal, immediate resignation, practice matches, custom board setups, spectators, and admin recovery produce zero social hearts and zero NPC game XP.
- **Daily Repetition Damping & Hard Cap**: Per `(player, npc, worldDay)` session count in `ActivitiesSavedData.pairDailyCounts()` applies damping `1.0` -> `0.5` -> `0.2` -> `0.0` (capped at `3` rewarded sessions/pair/day via `maxDailyRewardedSessionsPerPair`).
- **Memory Consolidation**: Significant first-time activities (`priorTotal == 0`) or scores `>= memorySignificanceThreshold` (`0.55`) generate shared experience memories; repeated `>= 2` times are consolidated.
- **Single Application Guarantee**: `ActivitiesSavedData.markConsequenceApplied(instanceId)` and `markMatchSettled(matchId)` guarantee consequences, journal history, and XP fire at most once across restarts and rematches.

## 4. Schema v2 Persistence, 0.1.0 Migration & Restart Recovery

Each `ActivityDefinitionSpec` defines an explicit `PersistencePolicy`, evaluated on server start by `ActivityLifecycleMachine.evaluateRecovery(...)`:

| `PersistencePolicy` | World Restart Behavior | Used For |
| :--- | :--- | :--- |
| `RESUME` | Rebuilds reservations, reverse activity links, and timers; verifies board identity/state in its dimension on load before resuming, else cancels/releases cleanly | `chess`, `tavern_dice`, `connect_four`, `tic_tac_toe` |
| `TERMINATE_CLEANLY` | Safely closes in-flight session without leaving immobilized NPCs or orphaned seats | All 11 casual/social/outdoor/group activities |
| `EXPIRE_OR_CANCEL` | Cancels stale unstarted sessions whose preconditions lapsed | Incompatible reloads / missing targets |

`ActivitiesSavedData` (`SCHEMA_VERSION = 2`) persists:
- Open `InvitationRecord` entries, `NpcPreferenceProfile`, and `NpcGameProfile` (per-game skill/XP/rivalry memory).
- Active/resumable match states (`ChessMatchState` with `initialFen` and full UCI/SAN history for exact threefold/fivefold repetition recovery, `ConnectFourMatchState` with ordered `dropHistory`, `TicTacToeMatchState` with exact `moveCount`/`moveHistory`, `TavernDiceMatchState`).
- `PersistedMatchMetadata` (dimension/block fingerprint, generation token, linked `activityId`, pending TTC animations/human promotions, paired chess clock state/remaining ms, pause/timeout remaining, durable `resultId` and settlement flags).
- `MatchHistoryBuffer` (bounded summary retention with elapsed ticks, sides, and end reason), `PersistedBoardAnchor`, `PersistedMarker`, pair cooldowns, and deduplication sets. Spectators remain strictly transient.
- **Schema v1 Migration & Corrupt Isolation**: Older Schema v1 saves rebuild reverse activity links from surviving `GameMatchId` fields, quarantine legacy `"Practice Partner"` / `"Challenger"` records as `practiceMatch = true`, and isolate corrupt FENs or illegal board states into `loadDiagnostics()` so healthy matches survive intact.
