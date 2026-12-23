# MCA: Activities — Companions & Shared Living for MCA Reborn

Give your villages life beyond dialogue. **MCA: Activities** is a companion mod for **Minecraft Comes Alive: Reborn** that lets players and villagers spend meaningful, unhurried time together—sharing meals, walking through gardens, fishing beside rivers, gathering around evening campfires and taverns, or sitting across a real 3D chessboard, Connect Four rack, Tic-Tac-Toe board, or tavern dice table.

---

## Why MCA: Activities?

- **Relationships Built Through Time Together**: Spending an evening over a chessboard or sitting quietly by a lakeside builds familiarity and memories naturally, without turning friendship into a survival meter or repetitive grind.
- **A World That Lives on Its Own**: Villagers possess individual recreational tastes and per-game skills shaped by their personality and profession. You will find friends playing dice at the tavern, neighbors sharing a bench, or rivals meeting at a village chessboard—whether you initiate it or simply walk by and join in.
- **Your Choice Always**: Accept an invitation right away, postpone it for later, decline casually with no harsh penalty, or walk out whenever adventure calls. Player MCA orders (Follow, Stay, Go Home, Chores) always take priority over an activity.

---

## Included in Version `0.1.0`

### Everyday, Outdoor & Social Recreation
- **Sit Together & Quiet Companionship** — Relax on stairs, slabs, benches, tavern seats, or picnic blankets with natural idle pacing and conversation.
- **Take a Walk** — Lead a stroll or follow an NPC guide toward gardens, village squares, or scenic overlooks.
- **Share a Meal & Picnics** — Share real food items safely on server authority or lay down a crafted **Picnic Blanket** outdoors.
- **Fishing Together** — Cast beside lakes and rivers together (villager recreational fishing drops are balanced, vanilla loot-table driven, and strictly hourly-capped).
- **Scenic Relaxation & Storytelling** — Watch sunrises/sunsets and listen to authored folktales around fires or tables.
- **Campfire, Tavern & Family Gatherings** — Multi-participant social spaces respecting MCA family bonds, age rules, and Townstead village chronicles.

### Playable Server-Authoritative Tabletop Games & Table Top Craft Integration
- **World-First Table Top Craft Play (Forge 1.20.1, `table_top_craft` `6.1.2`)**:
  - Challenge a specific MCA villager from either direction (**Shift + Right-Click** a villager, or aim at an idle Table Top Craft board and press **`V`** / right-click with an **Activity Journal**).
  - Supports all **43 Chessboards**, **43 Connect Four boards**, the **Tic-Tac-Toe board**, and optional pairing with any adjacent idle **Chess Clock** (43 variants)—while leaving unreserved boards, free play, shift-settings, dyeing, resets, and human multiplayer completely untouched.
  - Villagers walk to opposite-side seats or standing spots, acknowledge arrival, and play directly on the placed 3D board while preserving native move logs, animations, highlights, particles, and custom colors.
  - Press **`G`** anytime to open the optional full board view (`Esc` closes without resigning or reopening next turn), or press **`V`** on a finished board for a rematch with sides swapped.
- **Full Chess** (`Chessboard` block, Table Top Craft board, or invitation UI): Standard FIDE rules including castling, en passant, promotion, check/checkmate, stalemate, insufficient material, threefold/fivefold repetition preserved across saves, 50/75-move draws, algebraic move history, reasoned NPC draw policy, resignation, and rematch—powered by off-thread `ChessSearchEngine` opponents across 4 distinct skill tiers (`Beginner`, `Casual`, `Skilled`, `Expert`).
- **Connect Four & Tic-Tac-Toe**: Server-authoritative rules with strong off-thread bitboard Connect Four AI (exact endgame solver) and optimal O(1) minimax Tic-Tac-Toe AI, playable both in-world on Table Top Craft boards and via optional screens.
- **Tavern Dice** (`Game Table` block, `Dice Set`, or `Dice Cup`): An original 3-round, 2d6 single-reroll pub game for 2–6 players or NPCs with sudden-death tie-breakers.

---

## Ecosystem Compatibility

MCA: Activities works **standalone** (with or without optional companions) and integrates cleanly when installed alongside:
- **MCA Reborn** (`7.7.5+` verified; pure reflective `MethodHandles`, zero static linkage)
- **Table Top Craft** (Forge 1.20.1 `6.1.2` verified; optional reflection + 9 gated `@Pseudo` mixins)
- **MCA: Conversations**, **MCA: Quests**, **MCA: Reputation**, **MCA: Crime**, **MCA: Kingdoms**, and **Townstead** (`0.8.x` village chronicle support)
- **Runecraft Suite** (`Effective Instruments`, `Runic Skills`, `Runic Races`, `Runic Gods`, `Immersive Smithing`)

---

## Technical Requirements & Controls

- **Forge**: Minecraft `1.20.1` (`47.4.23+`), Java 17
- **NeoForge**: Minecraft `1.21.1` (`21.1.268+`), Java 21 *(shared pure-Java core; native boards)*
- **Controls**: **`J`** (Activity Journal), **`V`** (Quick Invite / Challenge Looked-At Board / Rematch / Join Nearby), **`G`** (Optional Full Board View), or **Shift + Right-Click** an MCA villager.
- **Commands**: `/activities list`, `/activities active`, `/activities games`, `/activities integrations`, `/activities stats`, `/activities recover ...`.
