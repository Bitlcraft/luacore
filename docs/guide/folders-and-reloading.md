# Folder Structure & Reloading (v2.0 Modloader)

On first launch, LuaCore generates a clean **Modloader layout** under `./luacore/` plus the main compatibility configuration at **`./config/luacore.toml`**.

## Root Directory Layout

| Path | Purpose |
|---|---|
| `config/luacore.toml` | **Main LuaCore compatibility config** (all integrations, mixins, UI buttons, LAN sync, and sandbox toggles — every integration defaults to `true` with mod-conflict hints; also editable in-game via **LuaCore Mods -> LuaCore Settings**). |
| `luacore/mods/` | **All LuaCore Mods** — drop unpacked mod folders, `.luamod`, or `.zip` archives here! |
| `luacore/config/` | Per-mod configs (`mods/<mod_id>.json`), `enabled_mods.json`, `luacore.classfilter.txt`, `defaultoptions.txt`, `packicon.png`. **Only directory (+ world dir) writable by `luacore.io` / `luacore.json`.** |
| `luacore/exported/` | One-click packed `.luamod` archives & offline HTML docs (`/luacore docs`). |
| `luacore/local/` | Local caches (never shipped in modpacks). |
| `luacore/logs/` | LuaCore diagnostic logs. |

## Inside Every LuaCore Mod (`luacore/mods/<my_mod>/` or `.luamod`)

| Sub-path inside a mod | Purpose | How to Reload |
|---|---|---|
| `luacore.mod.lua` | **Canonical Lua manifest** (`id`, `name`, `version`, `authors`, `description`, `icon`, `prefer_native`, `dependencies`, `conflicts`, `config_schema`). | **Hot-Reload Mods** button in `LuaCore Mods` or `/luacore reload mods`. |
| `icon.png` | Optional mod icon shown in the **LuaCore Mods** manager (or use `icon_base64` / `icon_pixels`). | **Hot-Reload Mods**. |
| `content/` | **Auto-Promotion Dual-Engine** definitions (items, blocks, entities, fluids, effects, menus, portals, tabs, tiers, Curios slots). | `/luacore reload` activates new content immediately via carriers; next boot auto-promotes to native registries. |
| `startup_scripts/` | Boot-only startup hooks and vanilla content modifications. | Full game restart. |
| `server_scripts/` | Recipes, tags, loot, worldgen, structures, trades, brewing, commands, stages, `luacore.api`, and gameplay events. | `/luacore reload` or vanilla `/reload`. |
| `client_scripts/` | Screen customization (`luacore.screens`), dynamic tooltips, HUD, toasts, lang overrides, keybinds, custom sounds. | `/luacore reload client` or `F3 + T`. |
| `lib/` | Reusable Lua modules imported via `require("module.name")` (works seamlessly inside `.luamod`/`.zip` archives!). | Automatically cleared & reloaded on `/luacore reload`. |
| `assets/` | Virtual Resource Pack (textures, 3D `.bbmodel`, `.ogg` sounds, GuideME pages). | `F3 + T`. |
| `data/` | Virtual Data Pack (custom JSON, dimensions, structures, Curios tags). | `/reload`. |

## Quick Reference: Where to Register What (v2.0)

| API / Namespace | Recommended Folder | Notes |
| :--- | :--- | :--- |
| Mod metadata, `dependencies`, `conflicts`, `config_schema` | `luacore.mod.lua` | Root of each mod folder or `.luamod`/`.zip` archive |
| `luacore.items`, `luacore.blocks`, `luacore.entities`, `luacore.fluids`, `luacore.effects`, `luacore.tool_tiers`, `luacore.armor_tiers`, `luacore.tabs`, `luacore.menus`, `luacore.portals`, `luacore.curios.register_slot`, `luacore.models`, `luacore.textures` | `content/` | Auto-promoted natively at boot; hot-reloads via carriers while running |
| `luacore.sounds.register` | `content/` *(recommended)* or `client_scripts/` | Registering in `content/` also registers a native `SoundEvent` at boot (required for `jukebox_song` string IDs) |
| `luacore.items.modify`, `luacore.blocks.modify`, early `luacore.events.on("startup.init", ...)` | `startup_scripts/` | Boot-only modifications |
| `luacore.recipes`, `luacore.tags`, `luacore.loot`, `luacore.worldgen`, `luacore.structures.register`, `luacore.gameplay`, `luacore.commands`, `luacore.data`, gameplay `luacore.events.on(...)` | `server_scripts/` | Reloads via `/luacore reload` or `/reload`; `structures`/`worldgen` work both top-level and in `server.generate_data` |
| `luacore.screens.*`, `luacore.client.*`, `luacore.tooltips`, `luacore.hud`, `luacore.lang`, `luacore.keybinds`, `luacore.recipe_viewer` (`register_category`, `hide`, `info`), `luacore.guides.register` | `client_scripts/` | Reloads via `/luacore reload client` or `F3 + T` (`guides.register` also works in `content/` or `server_scripts/`) |
| `luacore.api`, `luacore.config`, `luacore.mods`, `luacore.registries`, `luacore.java`, `luacore.native.on`, `luacore.network` | Any folder (`content/`, `server_scripts/`, `client_scripts/`) | Respects active side (`luacore.native.on` auto-unregisters per side on reload) |

## Deterministic Mod & Script Ordering

1. **Mod order**: Topological sort by `dependencies` in `luacore.mod.lua` (base libraries always load before addons that depend on them).
2. **Script order inside a mod**:
   - Higher `--@priority` runs first (default `0`).
   - Case-insensitive alphabetical path order (`/`-normalized) across Windows, Linux, and macOS.

```lua
--@priority: 20
--@requires: create, farmersdelight
--@packmode: expert
--@ignored: false
```

## Reusable Modules with `require()`

```lua
-- luacore/mods/my_pack/lib/utils/colors.lua
local M = {}
M.ACCENT = "<#4F7CFF>"
return M
```

```lua
-- luacore/mods/my_pack/server_scripts/welcome.lua
local colors = require("utils.colors")
luacore.events.on("player.logged_in", function(e)
    e.player:tell(colors.ACCENT .. "Welcome back!")
end)
```

## Auto-Reload on File Save

Enable `auto_reload_on_save = true` in `config/luacore.toml` to automatically hot-reload `luacore/mods/` 350 ms after saving any `.lua`, `.json`, or `.png` file!

## Per-World Mods, LAN Auto-Download & Server Plugin Mode

- On **Create New World**, click **LuaCore Mods...** to choose which LuaCore mods are enabled for that world (`<world>/luacore_world_mods.json`).
- When opened to **LAN** or hosted on a server, joining players receive a SHA-256 mod offer modal, download missing `.luamod` archives directly into `luacore/mods/` (with automatic `_XXXXXX.luamod` suffix on hash collisions so local versions are never overwritten), and have extra personal mods automatically isolated during the host session!
