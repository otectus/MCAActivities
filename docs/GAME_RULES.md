# Tabletop Game Rules & Technical Specification (`0.1.0`)

All tabletop games execute purely server-side inside [`TabletopGameManager`](../src/main/java/dev/otectus/mcaactivities/game/TabletopGameManager.java) and [`common-core/`](../common-core/src/main/java/dev/otectus/mcaactivities/core/game). Clients never compute authoritative state, dice RNG, or legality; clients send revision-stamped intentions (`C2S*ActionPacket`) and receive synchronized server snapshots (`S2C*ScreenPacket`).

---

## 1. Chess (`mcaactivities:chess`)

### Supported Modes
- Player vs NPC (difficulty `BEGINNER`, `CASUAL`, `SKILLED`, `EXPERT`)
- Player vs Player (two players sharing a `ChessboardBlock` or invited match)
- Autonomous NPC vs NPC matches (spectatable; no off-thread budget spikes)
- Spectators (read-only UI synced automatically; all mutation packets from spectators rejected server-side)

### Authoritative Ruleset (`ChessPosition`, `ChessMoveGenerator`, `ChessMatchState`)
- Coordinate convention: `0 = a8 .. 7 = h8`, `56 = a1 .. 63 = h1` (`Square.java`), matching standard FEN and Table Top Craft's `BoardUtils`.
- Standard opening FEN: `rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1`.
- Complete movement rules: sliding rays, knight jumps, king single-steps, double pawn push, pawn captures, en passant target square + horizontal pin check, kingside/queenside castling (`O-O`/`O-O-O` verifying castling rights, empty intermediate squares, and non-attacked origin/transit/destination squares), and pawn promotion (`Q`, `R`, `B`, `N`).
- Self-check filtering: pseudo-legal moves leaving the side-to-move's king in check are stripped unconditionally.
- Standard Algebraic Notation (`SAN`) history generation (`+` check, `#` checkmate, castling, captures, minimal disambiguation, promotion `=Q`).
- Draws & Termination:
  - **Automatic draws**: Stalemate, insufficient material (`K vs K`, `K+N vs K`, `K+B vs K`, `K+B vs K+B` same-colored bishops), fivefold repetition (`repCount >= 5`), 75-move rule (`halfmoveClock >= 150`).
  - **Claimable draws**: Threefold repetition (`repCount >= 3`), 50-move rule (`halfmoveClock >= 100`), mutual draw agreement via `OFFER_OR_ACCEPT_DRAW`.
  - **Resignation & Rematch**: Swaps White/Black colors cleanly on rematch and bumps state revision.

### Perft Verification (`ChessPerftTest`)
Verified on every Gradle test run:
- Standard position depth 1–4: `20`, `400`, `8902`, `197281`
- Kiwipete position depth 1–3: `48`, `2039`, `97862`
- Position 3 (horizontal e.p. pin) depth 1–4: `14`, `191`, `2812`, `43238`
- Position 4 (promotions/castling) depth 1–3: `6`, `264`, `9467`
- Position 5 depth 1–3: `44`, `1486`, `62379`

### Off-Thread NPC Opponent (`ChessSearchEngine`, `AsyncChessWorker`)
- Runs iterative-deepening negamax with alpha-beta pruning, MVV-LVA capture ordering, promotion priority, checkmate/stalemate scoring, and piece-square positional tables (`BEGINNER`, `CASUAL`, `SKILLED`, `EXPERT`) inside bounded per-move node (`chessSearchNodeBudget`, default `30000`) and time (`chessSearchTimeBudgetMs`, default `500 ms`) budgets.
- Executes on a background daemon executor using immutable `ChessPosition` snapshots; server tick polls completed moves and validates `match.getRevision() == expectedRevision` before mutating world/match state.

---

## 2. Tavern Dice (`mcaactivities:tavern_dice`)

Designed in `TavernDiceMatchState` as a quick, readable tavern/campfire social game for **2 to 6 seats** (Players and/or NPCs).

### Finalized Official Rules (v0.1.0)
1. A standard match lasts **3 rounds**. Each round, seats act in turn order.
2. On their turn (`AWAITING_INITIAL_ROLL`), the active participant sends `ROLL` to roll **2d6** server-side.
3. After inspecting the two dice (`AWAITING_REROLL_OR_KEEP`), the participant makes **one** choice:
   - `KEEP`: lock in `dieA + dieB` immediately as their round score.
   - `REROLL_A` or `REROLL_B`: reroll **one chosen die once** (`rerolledThisTurn = true`), then immediately lock in the new sum `dieA + dieB` (`2..12`) and advance to the next seat.
4. After Round 3 completes, the seat with the highest cumulative score wins (`COMPLETED`).
5. **Sudden-Death Tie-Breaker**: If multiple participants share the highest cumulative score after Round 3, only tied leaders remain `activeInTieBreaker` for sudden-death tie-breaker rounds (up to safety cap `MAX_TIEBREAKER_ROUND = 10`, settling cleanly as a draw if still tied at cap).
6. **NPC Decision-Making (`TavernDiceAi`)**: Uses round gap, leader deficit, remaining rounds, and seat `riskTolerance` (`0.0..1.0`) to decide between keeping both dice or rerolling the lower die (especially targeting weak dice `<= 3` or aggressive catch-up rerolls when behind).

### Stakes Extension Contract (`StakesContract`)
By default (`StakesContract.NO_OP`), matches carry zero material currency or item stakes (`§15.5`). Optional integrations can register custom non-exploitative contracts without altering core dice mechanics.

---

## 3. Connect Four (`mcaactivities:connect_four`) & Tic-Tac-Toe (`mcaactivities:tic_tac_toe`)

- **Connect Four**: Standard `7 x 6` vertical grid, column-drop validation (`0..6`), 4-in-a-row win detection (horizontal/vertical/both diagonals), last-cell victory before full-board draw, ordered `dropHistory` persistence, and `ConnectFourAi` (7-bit-per-column bitboard engine with mirrored TT, forced-block/suicide-above checks, and exact late-endgame solver).
- **Tic-Tac-Toe**: `3 x 3` grid (`0..8`), `X`/`O` turn alternation, exact `moveCount` & `moveHistory` tracking, 8-line win/draw detection, and `TicTacToeAi` (complete O(1) minimax table with `0/4,520` suboptimal moves at Expert).

---

## 4. Physical Boards & Table Top Craft Sync

- **Native Boards**: Right-clicking `ChessboardBlock` opens or spectates/plays chess anchored at that block; `ChessboardBlockEntity` renders live 3D pieces (`ChessboardBlockEntityRenderer`). Right-clicking `GameTableBlock` starts Tavern Dice (or Connect Four while sneaking). Breaking any active board invokes `TabletopGameManager.onBoardBrokenOrRemoved(...)`, abandoning the linked match safely.
- **Table Top Craft Bridge (Forge 1.20.1, `table_top_craft` `6.1.2`)**:
  - `TableTopCraftBinding` binds exact descriptors via `MethodHandles` (zero static bytecode linkage) and probes Chess, Connect Four, Tic-Tac-Toe, animations, and Chess Timer independently.
  - 9 narrowly gated `@Pseudo` optional mixins (`mcaactivities.mixins.json`, `TtcMixinPlugin`) protect reserved boards and paired clocks across TTC's native server packets and clock ticks while keeping unreserved boards, free play, shift-settings, dyeing, resets, and human multiplayer untouched.
  - **Challenge Gesture**: Aim at an idle TTC board and press **`V`**, or right-click with an **Activity Journal**, to open `BoardChallengeScreen` (or invite a villager directly via **Shift + Right-Click** on the villager). Ordinary TTC Shift + Right-Click settings/reset gestures are never hijacked on unreserved boards.
  - **Native Incremental Sync**:
    - Chess uses native `MoveFactory.createMove` / `makeMove` transitions (preserving `ChessMoveLog`, previous-move highlights, particles, animations, custom colors, and human-only advancements) and 4-arg `FenUtil.createGameFromFEN` for controlled rebuilds so castling/first-move flags stay exact.
    - Connect Four uses incremental `addPieceToColumn(byte)` with `6 * col + landingRow` animations (removing legacy color-interleave reconstruction) and validates imported boards strictly.
    - Tic-Tac-Toe uses `setTicTacToeGame` + single-cell `setTicTacToeFrameAt(0, cell)` preserving custom marker colors and top-face negative-coordinate hit mapping.
    - Optional paired **Chess Clock** (`ChessTimerBlock`) coordinates TTC 6.1.2 `LEFT`/`RIGHT` button inversion, facing-to-color mapping, animation pauses, sub-second accumulation, flag fall, and missing-clock recovery.
- **NeoForge 1.21.1 Status**: Upstream Table Top Craft has no 1.21.1 release (`UNAVAILABLE_API`), so NeoForge 1.21.1 uses native `ChessboardBlock` / `GameTableBlock` seamlessly while sharing `common-core/` AI and rule engines.
