# Examples, Mod Schemas & Showcase

Explore ready-to-drop example scripts inside the repository's [`examples/`](https://github.com/Bitlcraft/luacore/tree/main/examples) directory!

## Included Starter Pack (`examples/starter-pack/`)

Copy the contents of `examples/starter-pack/` directly into your `./luacore/` folder to test:
- `lib/helpers.lua` — Reusable module loaded via `require("helpers")` (`register_metal_set`, chat helper)
- `content/ruby_kit.lua` — Auto-Promotion sword, custom food, BlockEntity machine with FE energy & server tick, and zero-restart `DynamicContainerMenu` GUI
- `content/entities_and_3d.lua` + `assets/my_pack/models/**/*.bbmodel` — Complete zero-dependency **3D Blockbench showcase**: `Ember Golem` 3D animated boss (Molang + BossBar + 2 abilities + spawn egg), `Ember Bolt` 3D homing projectile + `Ember Scepter` staff, `Crown of Embers` 3D wearable armor, `Arcane Pedestal` 3D animated BlockEntity, `Crystal Wisp` tamable companion, `Orichalcum Slab`, `Molten Orichalcum` custom fluid, `Ruby Gate` cross-dimension portal, and custom Creative tab
- `server_scripts/recipes_and_tags.lua` — Shaped, shapeless, blasting, smithing, removals, bulk replacements, and regex tags
- `server_scripts/loot_worldgen_gameplay.lua` — Built-in Loot Engine, Worldgen ore DSL, Villager trades, compostables, fuels, and `/heal`
- `server_scripts/events_and_hud.lua` — `player.data` persistent data, stages, target-indexed events, post-chat bot, and server-synced HUD overlay
- `client_scripts/tooltips_and_viewer.lua` — Static & dynamic tooltips, custom keybind (`V`), unified Recipe Viewer info, and lang overrides

## Curated Recipe Schemas (`examples/recipe-schemas/popular_mods.lua`)

Ready-to-use declarative Lua Recipe Schemas for:
- **Create** (`create:crushing`, `create:pressing`)
- **Farmer's Delight** (`farmersdelight:cutting`)
- **Mekanism** (`mekanism:enriching`)
- **Powah** (`powah:energizing`)

## Offline AI & Full Single-File Reference (`llms-full.txt`)

Want to build an entire modpack or showcase mod with an AI assistant using this exact Wiki? Download the auto-generated single-file reference at [`/llms-full.txt`](/llms-full.txt)!

## Community Showcase Slot

> **Coming in v1.0 Release:** Our full-scale showcase modpack `.zip` and screenshot gallery built directly from this Wiki will be featured right here ahead of the Modrinth & CurseForge launch!
