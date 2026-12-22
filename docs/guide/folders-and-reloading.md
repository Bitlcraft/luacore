# Folder Structure & Reloading

LuaCore creates a clean `./luacore/` directory inside your Minecraft game folder on first launch.

## Directory Layout

| Folder | Purpose | How to Reload |
|---|---|---|
| `luacore/content/` | **Auto-Promotion Dual-Engine** definitions (items, blocks, fluids, effects, menus, portals, tabs, tiers). | `/luacore reload` activates new items/blocks/menus live without restart & updates all callbacks; restarts promote `auto` items/blocks natively. |
| `luacore/startup_scripts/` | Boot-only startup hooks and vanilla content modifications. | Full game restart (top-level callbacks update on reload). |
| `luacore/server_scripts/` | Recipes, tags, loot, worldgen, trades, brewing, commands, stages, and gameplay events. | `/luacore reload` or vanilla `/reload`. |
| `luacore/client_scripts/` | Client-only dynamic tooltips, HUD, lang overrides, keybinds, client visuals. | `/luacore reload client` or `F3 + T`. |
| `luacore/lib/` | Reusable Lua modules imported anywhere via `require("module.name")`. | Automatically cleared & reloaded on `/luacore reload`. |
| `luacore/assets/` | Forced virtual Resource Pack (supports dropping `.zip` packs inside!). | `F3 + T`. |
| `luacore/data/` | Forced virtual Data Pack (supports dropping `.zip` packs inside!). | `/reload`. |
| `luacore/config/` | Distributable JSON configs (`common.json`, `client.json`), `defaultoptions.txt`, `packicon.png`, `luacore.classfilter.txt`. **Only directory (+ world dir) writable by `luacore.io`/`luacore.json`.** | `/luacore reload config`. |
| `luacore/local/` | Local developer flags (`dev.json`) — never accidentally shipped in modpacks! | `/luacore reload config`. |
| `luacore/local_scripts/` | Dedicated server admin override scripts (survive modpack updates). | `/luacore reload`. |
| `luacore/exported/` | Offline HTML docs (`/luacore docs`) and dumps. | Output folder. |

## Virtual Pack Priority Order

1. User-enabled Resource Packs / Data Packs (highest priority — players can always override pack textures)
2. `.zip` packs placed inside `luacore/assets/` or `luacore/data/`
3. Loose files inside `luacore/assets/` or `luacore/data/`
4. Programmatically generated LuaCore assets/data (`luacore.data.json`, auto-generated models/recipes/worldgen)

## Script Headers & Deterministic Cross-OS Loading

LuaCore loads scripts in **strict deterministic order** on Windows, Linux, and macOS:
1. Higher `--@priority` runs first (default `0`).
2. Case-insensitive alphabetical path order (`/`-normalized).

Place stackable directive comments at the top of any `.lua` file:

```lua
--@priority: 20
--@requires: create, farmersdelight
--@packmode: expert
--@ignored: false
```

- `--@priority: <int>` — Controls load order across files.
- `--@requires: <modid> [, <modid2>]` — Skips file unless **all** listed mods are installed (multiple `--@requires` lines act as logical AND).
- `--@packmode: <mode>` — Loads only when `packMode` in `luacore/config/common.json` matches (switch live with `/luacore packmode <mode>`).
- `--@ignored: true` — Completely skips loading the script.

## Reusable Modules with `require()`

Unlike JS scripting mods that dump everything into a mutable `global` bag, LuaCore ships a **sandboxed `require()`**:

```lua
-- luacore/lib/utils/colors.lua
local M = {}
M.ACCENT = "<#4F7CFF>"
return M
```

```lua
-- luacore/server_scripts/welcome.lua
local colors = require("utils.colors")
luacore.events.on("player.logged_in", function(e)
    e.player:tell(colors.ACCENT .. "Welcome back!")
end)
```

## Auto-Reload on File Save

Enable `"autoReloadOnSave": true` in `luacore/config/common.json` to automatically reload scripts 350 ms after saving any `.lua`, `.json`, or `.png` file in your editor!

## Dedicated Server Pack Auto-Sync ("Plugin Mode")

LuaCore works like a server plugin out of the box on NeoForge and Fabric servers (`"serverPluginMode": "auto"` in `luacore/config/common.json`):

- Keep your entire pack (`content/`, `server_scripts/`, `client_scripts/`, `assets/`, `data/`) **only on the server** — players only need the LuaCore mod `.jar` installed with an empty `luacore/` folder!
- On a Dedicated Server, `"serverPluginMode": "auto"` keeps `auto` items/blocks on pre-registered **Dynamic Carriers + `custom_model_data`**, so clients with zero local pack files pass the registry handshake seamlessly.
- When a player joins, the server streams a SHA-256-cached bundle of all generated & disk textures (including `texture_base64` / `texture_pixels`), models, dynamic definitions, menus, and `client_scripts/`, and automatically reloads client textures.
- Whenever an admin runs `/reload`, `/luacore reload`, `/luacore reload_textures [@a]`, or calls `server:reload_client_textures()` / `luacore.server.reload_textures()` from Lua, all connected clients automatically receive the update and refresh their textures live without reconnecting!
