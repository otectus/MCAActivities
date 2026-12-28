# Datapack Guide & Schema Specification (`0.1.0`)

Pack creators can add or customize activity categories, activity definitions, storytelling tales, and contextual dialogue without recompiling Java code, loaded safely via [`ActivitiesDataReloadListener`](../src/main/java/dev/otectus/mcaactivities/datapack/ActivitiesDataReloadListener.java).

> **Note**: Both Forge `1.20.1` (`pack_format = 15`) and NeoForge `1.21.1` (`pack_format = 48` data / `34` resources) load MCA: Activities custom content under the identical namespace root `data/<namespace>/mcaactivities/`. Standard vanilla/recipe/tag/loot-table folders follow each version's convention (**plural** on Forge `1.20.1`: `recipes/`, `loot_tables/`, `tags/blocks/`, `tags/items/`; **singular** on NeoForge `1.21.1`: `recipe/`, `loot_table/`, `tags/block/`, `tags/item/`).

---

## 1. Custom Datapack Directory Layout

```text
data/<your_namespace>/mcaactivities/
├── categories/*.json    # Additional ActivityCategoryId entries
├── activities/*.json    # ActivityDefinitionSpec entries (new or patched)
├── stories/*.json       # Authored folktale / reflection / memory-referenced stories
├── dialogue/*.json      # Contextual lines filtered by situation, preference, and quiet mode
├── preferences/*.json   # Profession preference defaults
└── sorting/*.json       # Data-driven item logistics classification & storage routing rules
```

See the full runnable reference pack shipped in [`examples/datapack/mcaactivities-example-pack/`](../examples/datapack/mcaactivities-example-pack).

---

## 2. Activity Definition Schema (`mcaactivities/activities/<name>.json`)

Validated strictly by [`SchemaValidator.java`](../common-core/src/main/java/dev/otectus/mcaactivities/core/datapack/SchemaValidator.java):
- Supported keys:
  - `schema_version` (`int`, currently `1`)
  - `id` (`string`, defaults to `<namespace>:<filename>`)
  - `categories` (`string[]`, e.g. `"mcaactivities:everyday_social"`)
  - `title_key`, `description_key` (`string`)
  - `min_participants` (`1..16`), `max_participants` (`min..16`)
  - `participant_modes` (`"SOLO_NPC"`, `"PLAYER_AND_NPC"`, `"PLAYER_AND_GROUP"`, `"MULTI_PLAYER"`, `"MIXED_GROUP"`, `"NPC_AUTONOMOUS"`)
  - `age_eligibility` (`"ADULTS_ONLY"`, `"ADULTS_AND_TEENS"`, `"FAMILY_ALL_AGES"`, `"ANY_NON_BABY"`)
  - `min_hearts` (`int`, `-100..200`, mapped onto `RelationshipRequirement`)
  - `locations` (`string[]`, e.g. `"tavern"`, `"campfire"`, `"garden"`, `"fishing"`, `"picnic"`, `"seating"`, `"home"`, `"chess"`, `"chessboard"`, `"connect_four"`, `"tic_tac_toe"`, `"game_table"`, `"riverbank"`) — physical bridge boards enforce exact game compatibility (`chess` never scores for `connect_four`/`tic_tac_toe`/`game_table` and vice versa)
  - `equipment` (`string[]` item/tag hints), `weather` (`"ANY"`, `"CLEAR"`, `"NOT_THUNDERING"`, `"CLEAR_OR_SHELTERED"`, `"SHELTERED_OR_CLEAR"`), `preferred_times` (`"ANY"`, `"MORNING"`, `"AFTERNOON"`, `"EVENING"`, `"NIGHT"`, `"SUNRISE"`, `"SUNSET"`)
  - `min_meaningful_ticks`, `expected_duration_ticks`, `max_duration_ticks`, `cooldown_ticks`
  - `autonomous_eligible` (`boolean`), `persistence_policy` (`"RESUME"`, `"TERMINATE_CLEANLY"`, `"EXPIRE_OR_CANCEL"`), `requires_fixed_participants` (`boolean`)
  - `base_preference_weight` (`double`), `preference_axes` (`string[]`), `relationship_weight` (`0..2`), `memory_significance` (`0..1`), `enabled` (`boolean`)
- **Bounds Clamping & Security**: Participant caps (`<= 16`), duration bounds (`<= 72000` ticks / 1 hr max), and preference weights are validated and clamped so malformed definitions cannot stall servers or enable unrestricted code execution.

---

## 3. Categories, Stories & Dialogue JSONs

- **Categories** (`categories/*.json`): `{ "categories": ["yourpack:your_category"] }`
- **Stories** (`stories/*.json`): `{ "stories": [{ "id": "...", "provenance": "FICTIONAL_FOLKTALE", "theme": "folktale", "title_key": "...", "line_keys": ["..."], "min_participants": 2, "weight": 10 }] }` — strictly distinguishes `FICTIONAL_FOLKTALE` from `HISTORICAL_SHARED_MEMORY` so NPCs never fabricate fake deeds (`§12.3`).
- **Dialogue** (`dialogue/*.json`): `{ "entries": [{ "key": "...", "situation": "quiet", "personality": "", "preference": "", "allow_quiet": true, "weight": 10 }] }`

---

## 5. Item Logistics Sorting Rules & Tags (`mcaactivities/sorting/*.json`)

Pack creators can customize how villagers classify, route, compost, preserve, or dispose of vanilla and modded items without code changes:

- **Item Tags** (`tags/items/` on Forge 1.20.1, `tags/item/` on NeoForge 1.21.1):
  - `#mcaactivities:ignored_drops` — items villagers never collect from the ground
  - `#mcaactivities:protected_preserve` — items guaranteed never composted or disposed
  - `#mcaactivities:disposable_waste` — explicitly recognized genuinely worthless waste eligible ONLY for designated disposal receptacles (defaults to `minecraft:poisonous_potato`; enchanted, named, rare, or unique items are still strictly protected)
  - `#mcaactivities:compostable_priority` — organic trimmings prioritized for composting
  - `#mcaactivities:valuables`, `#mcaactivities:equipment`, `#mcaactivities:food_and_agriculture`, `#mcaactivities:building_materials`, `#mcaactivities:profession_supplies` — explicit category override tags
- **Block Tags** (`tags/blocks/` on Forge 1.20.1, `tags/block/` on NeoForge 1.21.1):
  - `#mcaactivities:waste_disposal_blocks` — explicitly designated disposal receptacles (modded trash cans, etc.); unlocked chests/barrels custom-named `Trash`, `Waste`, `Disposal`, `Garbage`, or `Bin` are also supported when `allowNamedDisposalContainers = true`
  - `#mcaactivities:food_storage_blocks`, `#mcaactivities:valuable_storage_blocks`, `#mcaactivities:workshop_storage_blocks` — optional storage affinity hints
- **Sorting Rule Schema** (`data/<namespace>/mcaactivities/sorting/*.json`):
  ```json
  {
    "rules": [
      {
        "id": "yourpack:modded_ores",
        "priority": 75,
        "enabled": true,
        "match_items": ["yourmod:mythril_ore"],
        "match_tags": ["c:ores", "forge:ores"],
        "match_namespaces": [],
        "category": "ORES_AND_METALS",
        "preferred_buildings": ["blacksmith", "smithy", "warehouse"],
        "preferred_storage_roles": ["inputs", "reserves"],
        "preferred_workstations": ["minecraft:blast_furnace"],
        "preferred_professions": ["armorer", "toolsmith", "weaponsmith"],
        "allow_compost": false,
        "allow_dispose": false,
        "protect_preserve": true,
        "ignore_collection": false
      }
    ]
  }
  ```
  Rules are evaluated highest `priority` first and reload cleanly on `/reload`, automatically refreshing the recipe ingredient index and item tag caches.

---

## 6. Safe Reload Behavior (`/reload`)

On `/reload`:
1. `ActivitiesDataReloadListener` snapshots existing definitions and parses pack JSONs cleanly (invalid files log a clear warning and are skipped without crashing the reload).
2. `SchemaValidator.evaluateReload(...)` compares active instances' old vs new definitions:
   - Compatible property edits (`description_key`, durations within reason, category tweaks) migrate cleanly (`ReloadImpact.COMPATIBLE`).
   - Incompatible reductions in participant cap below current occupancy, disabling an activity mid-session, or changing fixed-participant requirements trigger safe cleanup (`ReloadImpact.INCOMPATIBLE_CANCEL` -> `activityManager.cancelActivity(..., "definition_reloaded")`), releasing all NPC AI state and seats cleanly.
