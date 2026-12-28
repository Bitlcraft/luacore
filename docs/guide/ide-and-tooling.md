# IDE Setup & Built-in LuaLS Autocomplete

Unlike KubeJS (which requires installing the third-party `ProbeJS` addon), **LuaCore ships native IDE type stub generation and offline HTML documentation right out of the box.**

## VS Code / Neovim / Zed / IntelliJ Setup (60 Seconds)

1. Install the **Lua (`sumneko.lua` / LuaLS)** extension in VS Code (or enable `lua_ls` in Neovim/Zed).
2. Join your Minecraft world and run:
   ```
   /luacore dump
   ```
3. Open your `luacore/` folder in VS Code.

![LuaCore Live IDE Autocomplete in Zed with LuaLS](/showcase/showcase_ide.png)

LuaCore automatically creates:
- `luacore/.luarc.json` — pre-configured with `runtime.version = "Lua 5.2"`, module search paths (`lib/?.lua` and `mods/*/lib/?.lua`), global declarations, and `.luacore/types` workspace library!
- `luacore/.luacore/types/luacore_api.lua` — complete `---@meta` LuaCATS definitions for all 34 `luacore.*` namespaces, Spec tables (`ItemRegisterSpec`, `BlockRegisterSpec`, `EntityRegisterSpec`, `MenuRegisterSpec`, `CurioItemSpec`, `HudWidgetSpec`), runtime wrappers (`Player : Entity`, `BlockEntity`, `ItemStack`, `Level`, `Server`), and typed callback contexts (`ctx.be`, `ctx.player`, `ctx.item`).
- `luacore/.luacore/types/luacore_events.lua` — literal union of all event IDs with side badges.
- `luacore/.luacore/types/alias_*.lua` — multi-chunk literal string unions for every live registry in your modpack (`ItemId`, `BlockId`, `FluidId`, `EntityId`, `SoundId`, `MobEffectId`, `TagId`)!

::: tip Why chunked aliases?
Large 400-mod packs can choke TypeScript servers (`tsserver`). LuaCore caps and chunks registry literal unions cleanly so LuaLS stays instant even in massive modpacks.
:::

## Offline Single-File HTML Modpack Docs

Want a searchable reference reflecting **your exact installed modlist** (including plugin contributions) without opening an editor? Run:

```
/luacore docs
```

This generates a zero-dependency dark-mode HTML file at `luacore/exported/luacore-docs.html` that opens in any browser offline.

## Watchdog & Safe Debugging

LuaCore's Cobalt VM attaches an instruction-count and timeout watchdog (`max_instructions_per_call` & `max_millis_per_call` in `config/luacore.toml`):
- Accidental infinite loops (`while true do end`) are aborted cleanly with the exact `.lua` file and line number — **never freezing or crashing your Minecraft server**.
- Use `console.info(...)`, `console.warn(...)`, `console.error(...)`, or `print(...)` for clean logs.
