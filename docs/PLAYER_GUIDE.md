# Player Guide (`0.1.0`)

Welcome to **MCA: Activities**. Here is how to invite villagers, play physical Table Top Craft boards in-world, join town life, craft tabletop sets, and customize controls.

---

## 1. Inviting Villagers & Joining Activities

- **Invite a Villager Directly**: **Shift + Right-Click** any MCA villager (empty hand or Activity Journal), or aim at a villager and press **`V`** (`Quick Invite / Join Nearest`). MCA Reborn's normal right-click interaction menu remains completely untouched.
- **Challenge from a Placed Table Top Craft Board (No Crafted Item Needed)**:
  - Aim at any idle **Table Top Craft** Chessboard, Connect Four board, or Tic-Tac-Toe board and press **`V`**, OR right-click it with an **Activity Journal**.
  - The **Board Challenge** picker (`BoardChallengeScreen`) displays nearby eligible villagers with their distance, natural game skill tier, and clear refusal reasons when unavailable.
  - Choose who goes first (**First**, **Second**, or **Random**), optionally adjust difficulty (up to the server's `maxGameDifficultyCap`), optionally pair an adjacent idle **Chess Clock** (with White/Black side preview), choose **Use Position** or explicit **Reset & Start** (with confirmation) on non-empty boards, or select **Practice** explicitly (no social credit).
  - On unreserved boards, ordinary Table Top Craft right-click play, shift-settings, dyeing, resets, clocks, and human multiplayer stay 100% untouched.
- **Play In-World (World-First)**:
  - After accepting, the invited villager walks to a seat or standing spot across the table and acknowledges arrival.
  - **Chess**: Right-click your piece, then right-click its destination square directly on the 3D board. If a pawn promotes, choose Queen/Rook/Bishop/Knight before the move commits.
  - **Connect Four**: Right-click a column on either face of the vertical board to drop a disc.
  - **Tic-Tac-Toe**: Right-click any open cell on the top face to place your mark.
  - **Optional Full Board View**: Press **`G`** (`Open Board View`) at any time to open the full board screen (also offering draw offers/claims, resign, and move history). Pressing **`Esc`** closes the screen without resigning and will not reopen it on the next turn.
  - **Rematch**: When a match finishes, the final board remains visible. Aim at the board and press **`V`** (or click **Rematch** in the screen) to revalidate both participants and start a new match with sides swapped.
- **Share Food During a Meal**: While in a shared meal/picnic, **Shift + Right-Click** a participating villager while holding edible food to share one piece.
- **Join or Spectate**: Press **`V`** near an ongoing activity or match to join (or spectate read-only when seats are full).
- **Activity Journal (`J` or Activity Journal item)**: View invitations, shared memories, match history (with game, sides, outcome, move count, and duration), and discovered villager interests.

---

## 2. Blocks, Items & Crafting Recipes

All custom blocks/items are in the `MCA: Activities` creative tab:

| Item / Block | Usage | Ingredients Summary |
| :--- | :--- | :--- |
| **Chessboard** (`mcaactivities:chessboard`) | Native 3D chessboard; right-click to start, resume, or spectate | Smooth Stone Slab + Coal + Quartz + Dark Oak & Oak Planks |
| **Game Table** (`mcaactivities:game_table`) | Right-click for **Tavern Dice** (2–6 seats); **Shift + Right-Click** for Connect Four | Wooden Slabs, Planks & Gold Nugget inlay |
| **Picnic Blanket** (`mcaactivities:picnic_blanket`) | Outdoor gathering anchor; right-click to sit and invite nearby companions | Wool + White Wool + Carpet |
| **Activity Marker** (`mcaactivities:activity_marker`) | Builders/admins right-click to cycle custom settlement spot type (`tavern`, `village_square`, `garden`, etc.) | Stone Brick Slab + Sticks + Paper |
| **Dice Set** / **Dice Cup** | Start Tavern Dice anywhere near companions | Bone + Charcoal (+ Leather) |
| **Activity Journal** (`mcaactivities:activity_journal`) | Open Journal, or right-click an idle Table Top Craft board to challenge a villager | Book + Feather + Paper |

---

## 3. Controls & Keybinds

Configurable under **Controls -> MCA: Activities**:
- **`J`** (`key.mcaactivities.open_journal`): Open Activity Journal
- **`V`** (`key.mcaactivities.quick_invite`): Quick Invite targeted villager / Challenge on looked-at board / Rematch finished board / Join nearest activity
- **`G`** (`key.mcaactivities.open_board_view`): Open optional full board view for your active/spectated match (`Esc` closes without resigning)
- **Screen Shortcuts**: Number keys `1`–`7` drop Connect Four columns; `R` / `K` / `1` / `2` control Tavern Dice (`Roll`, `Keep`, `Reroll A`, `Reroll B`).

---

## 4. Key Configuration Defaults

### Common (`config/mcaactivities-common.toml`)
- `[games]`
  - `defaultChessDifficulty = "CASUAL"`, `defaultConnectFourDifficulty = "CASUAL"`, `defaultTicTacToeDifficulty = "CASUAL"`
  - `maxGameDifficultyCap = "EXPERT"`, `allowPlayerDifficultyOverride = true`
  - `enableNpcGameProgression = true`
  - `worldFirstTabletopMode = true`
  - `enableManagedChessClocks = true`
  - `chessSearchTimeBudgetMs = 500`, `chessSearchNodeBudget = 30000`
  - `connectFourSearchTimeBudgetMs = 250`, `connectFourSearchNodeBudget = 100000`
  - `gameAiWorkerThreads = 2`, `gameAiQueueCapacity = 16`
  - `recoveryGraceTicks = 1200` (60s)
  - `autonomousVenuePolicy = "DESIGNATED_VENUES"` (`DESIGNATED_VENUES`, `MARKED_ONLY`, or `ANY_IDLE`)
  - `enableAutonomousNpcGames = true`, `enableDiceGame = true`, `enableSpectators = true`
  - `gameTurnTimeoutTicks = 6000` (5 min), `matchHistoryRetention = 32`
- `[integrations]`
  - `enableTableTopCraftIntegration = true` (plus per-mod toggles for Conversations, Quests, Reputation, Crime, Kingdoms, Townstead, Runecraft)

### Client (`config/mcaactivities-client.toml`)
- `showActivityHud = true`, `enableSounds = true`, `enableAnimations = true`, `renderPhysicalBoardPieces = true`, `notificationFrequencyLevel = 2`
- `reducedMotion = false`, `colorBlindMoveIndicators = true`
