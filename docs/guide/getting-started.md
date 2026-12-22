# Introduction & Installation

**LuaCore** is a modern, high-performance Lua scripting and modpack customization engine for **Minecraft 1.21.1** on both **NeoForge** and **Fabric**.

## Why LuaCore?

| Capability | LuaCore v1.0 | Traditional JS Scripting |
|---|---|---|
| **Loaders (1.21.1)** | Native **NeoForge + Fabric** | NeoForge-only (7.x) |
| **Add new item/block/GUI live** | **Zero-restart** via Auto-Promotion Dual-Engine | Full 2–5 min game restart |
| **Hot-reload custom item/block callbacks** | Built-in `LiveCallbackRegistry` | Requires `global.fn` indirection |
| **IDE Autocomplete** | Built-in `/luacore dump` (LuaLS `---@meta`) | Requires external ProbeJS addon |
| **Loot Tables** | Built-in `luacore.loot` engine | Requires LootJS addon |
| **Worldgen (1.21.1)** | Built-in `luacore.worldgen` DSL | Disabled / raw JSON only |
| **Villager Trades / Brewing / Fuels** | Built-in `luacore.gameplay` | Requires MoreJS addon |
| **HUD Overlays & Container Menus** | Built-in `luacore.hud` + `luacore.menus` | Painter removed >1.21; needs ScreenJS |
| **Persistent Data Syntax (1.21.1)** | `player.data.key = value` metatable | Verbose `putBoolean`/`getBoolean` |
| **Infinite Loop Protection** | Built-in Cobalt instruction watchdog | Can freeze server thread |

## Requirements

- **Minecraft:** `1.21.1`
- **Java:** `21`
- **NeoForge:** `21.1.x` (zero required library mods!)
- **Fabric:** Fabric Loader `0.16+` + **Fabric API**

## Installation

1. Download the matching `.jar` (`luacore-neoforge-1.21.1-*.jar` or `luacore-fabric-1.21.1-*.jar`).
2. Drop it into your Minecraft instance's `mods/` folder.
3. Launch Minecraft once — LuaCore automatically generates the `./luacore/` workspace directory and configs.
4. Join a world and run `/luacore dump` to generate VS Code / LuaLS autocomplete definitions.

## Your First Script (Zero Restart!)

Create `luacore/content/hello_item.lua`:

```lua
luacore.items.register("my_pack:spark_wand", {
    name = "<aqua><bold>Spark Wand</bold></aqua>",
    max_stack_size = 1,
    glow = true,
    on_use = function(ctx)
        if not ctx.is_client then
            ctx.player:actionbar("<gold>Zap!</gold>")
            ctx.player:play_sound("minecraft:entity.experience_orb.pickup", 1.0, 1.2)
        end
        return true
    end,
})
```

In-game, run:

```
/luacore reload
/luacore give @s my_pack:spark_wand
```

No restart required! And the next time you restart Minecraft, `my_pack:spark_wand` automatically promotes into a 100% native Minecraft registry item.
