# Activity Lifecycle & Social Consequence Specification (`0.1.0`)

## 1. Twelve-Stage Activity Lifecycle

Every live activity tracked by `ActivityManager` uses an `ActivityInstanceState` governed by `ActivityLifecycleMachine`:

| # | `ActivityLifecycleState` | Meaning & Runtime Behavior |
| :---: | :--- | :--- |
| 1 | `DISCOVERED` | Opportunity identified via player selection, NPC proposal, or autonomous scheduler |
| 2 | `INVITED` | `InvitationRecord` dispatched with open targets (`PENDING` / `POSTPONED`) |
| 3 | `ACCEPTED` | Target(s) committed; checked against commitments & eligibility |
| 4 | `SCHEDULED` | Deferred activity held until `scheduledStartTick` with reminder eligibility |
| 5 | `LOCATION_SELECTED` | Validated loaded `LocationAnchorSnapshot` locked and marked occupied |
| 6 | `PREPARING` | Participants bound, optional equipment checked (e.g., rods / food), NPC seat indices assigned |
| 7 | `TRAVELING` | NPCs walk toward anchor (`ActivityNpcController`); skips/bails out on inaccessible targets after timeout |
| 8 | `INITIATING` | Participants arrived within assembly window; spawns `SeatEntity` or initiates linked tabletop game match |
| 9 | `ACTIVE` | Active recreation, contextual dialogue, optional eating/fishing/storytelling, or board turn ticks |
| 10 | `COMPLETING` | Normal duration reached or linked game finished (`ActivityOutcome.COMPLETED` / `INTERRUPTED` / `WITHDRAWN`) |
| 11 | `CONSEQUENCES_APPLIED` | `SocialConsequenceCalculator` evaluated once per `instanceId` (idempotency guard in `ActivitiesSavedData`) |
| 12 | `CLOSED` | Entities released, temporary props cleared, seat entities discarded, occupancy freed, persisted history archived |

### Distinct Outcomes (`ActivityOutcome`)

`ActivityLifecycleMachine` distinguishes outcomes so casual interruptions never mimic failed quests:
- `COMPLETED` *(terminal, positive)*
- `INTERRUPTED` *(terminal, neutral/negative if danger; applies partial reward only if `activeTicks >= minMeaningfulTicks`)*
- `WITHDRAWN` *(terminal when roster drops below `minParticipants`; zero rewards if withdrawn early)*
- `CANCELED` *(terminal, zero reward)*
- `EXPIRED` *(terminal when invitation or assembly window elapses, zero reward)*
- `FAILED` *(terminal, zero reward)*
- `POSTPONED` *(non-terminal deferral back to `SCHEDULED`)*

## 2. Invitation System & Flexibility

- **Player-Initiated**: Shift + Right-Click an MCA villager (or press `V` while targeting them) opens `ActivitySelectionScreen`. Shows qualitative personality tags, already-discovered interests, per-activity eligibility checks, real failure/deferral translation reasons (work, affinity, relationship, weather, time of day), optional current-location override, and optional extra guest selection for group activities.
- **NPC-Initiated (`AutonomousRecreationScheduler`)**: Periodically proposes activities to online players within range when idle (never interrupting players in active activities, combat, recent hurt state, or active Conversations dialogues) using weighted preference + familiarity selection.
- **Decline Grace**: Declining a casual invitation carries **zero** friendship/heart penalty (`SocialConsequenceCalculator.SocialDelta.NONE`).

## 3. Anti-Spam & Consequence Safeguards

In [`SocialConsequenceCalculator.java`](../common-core/src/main/java/dev/otectus/mcaactivities/core/lifecycle/SocialConsequenceCalculator.java):
- **Minimum Meaningful Duration**: Early cancellation (`WITHDRAWN`) before `spec.minMeaningfulTicks()` produces zero hearts/mood/warmth/memories unless a tabletop game legitimately finished (`gameCompletedFairly`).
- **Daily Repetition Damping & Hard Cap**: Per `(player, npc, worldDay)` session count in `ActivitiesSavedData.pairDailyCounts()` applies multipliers `1.0` -> `0.5` -> `0.2` -> `0.0` (capped at `3` rewarded sessions/pair/day by default via `maxDailyRewardedSessionsPerPair`), preventing start-stop heart farming.
- **Memory Consolidation**: Significant first-time activities (`priorTotal == 0`) or scores `>= memorySignificanceThreshold` (`0.55`) generate shared experience memories; repeated `>= 2` times are flagged `shouldConsolidateRecurring = true` to avoid duplicate memory spam.
- **Single Application Guarantee**: `ActivitiesSavedData.markConsequenceApplied(instanceId)` ensures outcome consequences fire at most once across reloads and reconnects.

## 4. Persistence Policies & Restart Recovery

Each `ActivityDefinitionSpec` defines an explicit `PersistencePolicy`, evaluated on server start by `ActivityLifecycleMachine.evaluateRecovery(...)`:

| `PersistencePolicy` | World Restart Behavior | Used For |
| :--- | :--- | :--- |
| `RESUME` | Re-attaches if definition, world anchor & required participants still exist; else cancels cleanly | `chess`, `tavern_dice`, `connect_four`, `tic_tac_toe` |
| `TERMINATE_CLEANLY` | Safely closes in-flight session without leaving immobilized NPCs or orphaned seats | All 11 casual/social/outdoor/group activities |
| `EXPIRE_OR_CANCEL` | Cancels stale unstarted sessions whose preconditions lapsed | Incompatible reloads / missing targets |

Open `InvitationRecord` entries (`PENDING`, `ACCEPTED`, `POSTPONED`), `NpcPreferenceProfile` maps, active/resumable tabletop match states (`ChessMatchState`, `TavernDiceMatchState`, `ConnectFourMatchState`, `TicTacToeMatchState`), `MatchHistoryBuffer` (rolling bounded retention), `PersistedBoardAnchor`, `PersistedMarker`, pair cooldowns, and applied consequence UUIDs persist across saves in `ActivitiesSavedData` (`SCHEMA_VERSION = 1`).
