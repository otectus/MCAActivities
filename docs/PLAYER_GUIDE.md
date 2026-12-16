# Player Guide (`0.1.0`)

Welcome to **MCA: Activities**. Here is how to invite villagers, join town life, craft tabletop sets, and customize your controls.

---

## 1. Inviting Villagers & Joining Activities

- **Invite a Villager**: **Shift + Right-Click** any MCA villager (empty hand, or any non-food item), or aim at a nearby villager and press **`V`** (`Quick Invite / Join Nearest` default keybind). This preserves MCA Reborn's normal right-click dialogue menu completely untouched.
- **Share Food During a Meal**: While actively participating in a shared meal/picnic nearby, **Shift + Right-Click** an invited villager while holding an edible item (`isEdible()` on 1.20.1 / `DataComponents.FOOD` on 1.21.1) to offer one piece safely from server inventory.
- **Join Villagers Already Hanging Out**: When no villager is directly targeted under your crosshair, pressing **`V`** near an ongoing autonomous activity requests to join in (or spectate tabletop games).
- **Respond to Invitations & View Memories**: Press **`J`** (or right-click an **Activity Journal**) to view:
  1. Pending, accepted, or postponed invitations (`Accept`, `Postpone`, `Decline`)
  2. Significant shared experiences and recurring traditions
  3. Match history for Chess, Tavern Dice, Connect Four, and Tic-Tac-Toe
  4. Qualitative interests you have naturally discovered from villagers (no immersion-breaking raw numbers!)

---

## 2. Blocks, Items & Crafting Recipes

All custom blocks/items are also listed in the creative tab (`MCA: Activities`):

| Item / Block | Usage | Ingredients Summary |
| :--- | :--- | :--- |
| **Chessboard** (`mcaactivities:chessboard`) | Right-click to start, resume, or spectate a live 3D chessboard match; decorative when idle | Smooth Stone Slab + Coal + Quartz + Dark Oak & Oak Planks |
| **Game Table** (`mcaactivities:game_table`) | Right-click for **Tavern Dice** (up to 4 nearby NPCs); **Shift + Right-Click** for Connect Four | Wooden Slabs, Planks & Gold Nugget inlay |
| **Picnic Blanket** (`mcaactivities:picnic_blanket`) | Outdoor gathering anchor; right-click to sit and invite nearby companions to picnic | Wool + White Wool + Carpet |
| **Activity Marker** (`mcaactivities:activity_marker`) | Builders/admins right-click to cycle custom settlement spot type (`tavern`, `village_square`, `garden`, etc.) | Stone Brick Slab + Sticks + Paper |
| **Dice Set** (`mcaactivities:dice_set`) | Handheld item; right-click anywhere near companions to start Tavern Dice | Bone + Charcoal |
| **Dice Cup** (`mcaactivities:dice_cup`) | Leather pub variant with dice cup rattle sound (`dice_cup_shake`) | Leather + Dice Set |
| **Activity Journal** (`mcaactivities:activity_journal`) | Handheld journal; right-click to open invitations, memories, match logs & discovered interests | Book + Feather + Paper |

---

## 3. Built-in Activity Types

- **Sit Together & Quiet Companionship**: Uses stairs, bottom slabs, carpets, picnic blankets, tavern seats, or nearby safe ground with `SeatEntity`. Leave freely anytime by sneaking/dismounting or via Journal.
- **Take a Walk**: Leisurely village strolls toward gardens, overlooks, or player pacing; cancels safely if interrupted.
- **Fishing Together**: Gather beside rivers/lakeshores with fishing rods (`mcaactivities:fishing_equipment` tag). NPCs catch from the configured vanilla-style `gameplay/npc_recreational_fishing` loot table, capped per NPC per hour (`maxNpcFishingCatchesPerHour = 4`) to prevent AFK farming.
- **Campfire & Tavern Gatherings**: Multi-participant evenings with contextual conversation, storytelling, music appreciation (when **Effective Instruments** is installed), shared meals, and dice/chess games.
- **Chess, Tavern Dice, Connect Four & Tic-Tac-Toe**: Play right in world on furniture (including **Table Top Craft** boards on Forge 1.20.1!) or through dedicated keyboard-accessible UIs.

---

## 4. Controls & Accessibility Settings

- **Keybinds** (configurable under Controls -> `MCA: Activities`):
  - **`J`**: Open Activity Journal (`key.mcaactivities.open_journal`)
  - **`V`**: Quick Invite Targeted NPC / Join Nearest Activity (`key.mcaactivities.quick_invite`)
- **Chess / Dice / Grid Keyboard Controls**: Number keys `1`–`7` play Connect Four columns; `R` / `K` / `1` / `2` control Tavern Dice (`Roll`, `Keep`, `Reroll A`, `Reroll B`).
- **Accessibility Config (`mcaactivities-client.toml`)**:
  - `showActivityHud` (`true`): Subtle top-right HUD card (never shows timers/progress bars during quiet activities).
  - `reducedMotion` (`false`): Disables/dampens dice shake and movement flair.
  - `colorBlindMoveIndicators` (`true`): Shapes/outlines move markers independently of color.
  - `enableSounds` (`true`), `enableAnimations` (`true`), `renderPhysicalBoardPieces` (`true`), `notificationFrequencyLevel` (`2`).
