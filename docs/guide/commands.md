# Built-in Commands & Profiler

All commands are accessible via `/luacore` or the short alias `/lc`.

| Command | Permission | Description |
|---|---|---|
| `/luacore reload [scope]` | OP (2) | Hot-reloads scripts & datapacks without restarting Minecraft! Scopes: `all` (default, also pushes updated pack & reloads client textures), `content`, `textures`, `client`, `lang`, `config`. |
| `/luacore reload_textures [targets]` | OP (2) | Pushes the latest server virtual pack (textures, models, dynamic definitions, client scripts) and forces an immediate resource/texture reload on all players or selected targets. |
| `/luacore give <player> <id> [count]` | OP (2) | Gives **any** native OR zero-restart dynamic LuaCore item (e.g. `/luacore give @s my_pack:ruby_blade 1`). |
| `/luacore summon <entity_id> [pos]` | OP (2) | Spawns **any** native OR zero-restart dynamic LuaCore entity, boss, projectile, or vehicle (e.g. `/luacore summon my_pack:ember_golem ~ ~ ~`). |
| `/luacore encode_texture <asset_path>` | OP (2) | Encodes a PNG under `luacore/assets/` into click-to-copy Base64 PNG for inline `texture_base64` (also writes `luacore/exported/encoded_texture.txt`). |
| `/luacore hand` | Any player | Inspects main-hand item and prints click-to-copy valid Lua literals (`"id"`, `"@mod"`, `"#tags"`). |
| `/luacore offhand` | Any player | Same inspector for the off-hand item. |
| `/luacore packmode [mode]` | OP (2) | Views or switches active `--@packmode` and reloads scripts immediately. |
| `/luacore dump` | OP (2) | Generates LuaLS `---@meta` type stubs and `.luarc.json` in `luacore/`. |
| `/luacore docs` | OP (2) | Generates single-file searchable offline HTML docs at `luacore/exported/luacore-docs.html`. |
| `/luacore profile start` | OP (2) | Starts the low-overhead per-listener Lua execution profiler. |
| `/luacore profile top` | OP (2) | Prints the top 10 slowest Lua listeners (total ms, avg ms, peak ms, call count). |
| `/luacore profile stop` | OP (2) | Stops profiling and prints final top 10 breakdown. |
| `/luacore stage add <player> <stage>` | OP (2) | Grants a built-in LuaCore progression stage and syncs to client. |
| `/luacore stage remove <player> <stage>` | OP (2) | Removes a progression stage. |
| `/luacore stage list <player>` | OP (2) | Lists all active stages for a player. |
| `/luacore help` | Any player | Shows command summary and wiki link. |

## Finding Laggy Scripts with `/luacore profile`

```
/luacore profile start
... play for 30 seconds ...
/luacore profile stop
```

Example output:
```text
=== LuaCore Profiler (Stopped) ===
  14.210 ms total | 0.024 ms avg | 0.890 ms peak | 600 calls — server.tick @ @server_scripts/weather.lua
   1.120 ms total | 0.112 ms avg | 0.310 ms peak |  10 calls — block.right_clicked @ @server_scripts/altar.lua
```
