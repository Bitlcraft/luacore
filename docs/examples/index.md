# Examples, Mod Schemas & Showcase

Explore ready-to-drop example scripts inside the repository's [`examples/`](https://github.com/Bitlcraft/luacore/tree/main/examples) directory!

## Included Starter Mod (`examples/starter-pack/`)

Copy the `examples/starter-pack/` folder directly into `./luacore/mods/starter_pack/` (it includes a full `luacore.mod.lua` manifest!) to test:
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

## Downloadable "Working" Full-Mod Example — Sanguis Arcana (`.zip`)

Want to inspect a real, large-scale 0-Java-line mod built entirely in Lua on LuaCore? Download the ready-to-extract prototype archive directly:

- 📦 **[Download `sanguis-arcana-example.zip` (~600 KB)](/luacore/examples/sanguis-arcana-example.zip){target="_blank" download}**

> **Prototype Caveat:** This archive is a real stress-test **"working" prototype** (~189 files: 58 items, 26 blocks, 13 entities, 2 fluids, 4 portals, 5 menus, 2 custom dimensions, 104 recipes, and a GuideME book). Its custom GUI layout still has rough edges/bugs and the 3D models are early prototype drafts — use it as a live architectural reference for how large multi-file LuaCore packs are structured!
>
> **How to try it:** Extract the `.zip` into your Minecraft instance root — it installs directly into `luacore/mods/sanguis_arcana/` with a ready `luacore.mod.lua` manifest (visible immediately in **Title Screen -> LuaCore Mods**). Install LuaCore `2.0.0-alpha.1+` and launch!

## Offline AI & Full Single-File Reference (`llms-full.txt`)

Want to build an entire modpack or showcase mod with an AI assistant using this exact Wiki? Download the auto-generated single-file reference at [`/luacore/llms-full.txt`](/luacore/llms-full.txt){target="_blank"}!
