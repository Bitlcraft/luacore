# Introduction & Installation

**LuaCore v2.0** is a full **Lua Modloader & Universal Addon Engine** for **Minecraft 1.21.1** running natively on both **NeoForge** and **Fabric**.

## Why LuaCore?

| Capability | LuaCore v2.0 | Traditional JS Scripting |
|---|---|---|
| **Loaders (1.21.1)** | Native **NeoForge + Fabric** | NeoForge-only (7.x) |
| **Packaged Lua Mods** | `luacore/mods/` (folders, `.luamod`, `.zip` + `luacore.mod.lua` + in-game Manager GUI) | Flat loose scripts only |
| **Universal Addons for ANY Mod** | `luacore.java`, `luacore.registries`, `get_capability`, `get/set_component`, `luacore.api` | Limited / requires Java addon jars |
| **Per-World Mods & LAN Download** | Built-in Create World selector + SHA-256 LAN auto-download & host-world isolation | Manual install only |
| **Screen Customization & Mod Configs** | Built-in `luacore.screens`, auto `config_schema` GUI, `config/luacore.toml` | Needs FancyMenu / external config mods |
| **Add new item/block/GUI live** | **Zero-restart** via Auto-Promotion Dual-Engine | Full 2–5 min game restart |
| **3D Blockbench Models & Entities** | Native `.bbmodel` / Molang for mobs, bosses, armor, items & blocks (zero GeckoLib!) | External Java mods required |
| **IDE Autocomplete** | Built-in `/luacore dump` (LuaLS `---@meta`) | Requires external ProbeJS addon |
| **Loot, Worldgen, Structures, Trades** | All built-in (`luacore.loot`, `worldgen`, `structures`, `gameplay`, `guides`) | Requires LootJS / MoreJS / datapacks |
| **Infinite Loop & VM Error Protection** | Cobalt instruction watchdog + DebugState unwind + event circuit-breaker | Can freeze server thread |

## Requirements

- **Minecraft:** `1.21.1`
- **Java:** `21`
- **NeoForge:** `21.1.x` (zero required library mods!)
- **Fabric:** Fabric Loader `0.16+` + **Fabric API**

## Installation

1. Download the matching `.jar` (`luacore-neoforge-1.21.1-*.jar` or `luacore-fabric-1.21.1-*.jar`).
2. Drop it into your Minecraft instance's `mods/` folder.
3. Launch Minecraft once — LuaCore creates `./luacore/mods/` and `./config/luacore.toml`, and adds the **LuaCore Mods** button to the Title Screen.
4. Join a world and run `/luacore dump` to generate VS Code / LuaLS autocomplete definitions.

## Your First LuaCore Mod (Zero Restart!)

1. Create `luacore/mods/my_pack/luacore.mod.lua`:

```lua
return {
    id = "my_pack",
    name = "My First Lua Mod",
    version = "1.0.0",
    authors = { "You" },
    description = "Adds the Spark Wand without a single line of Java."
}
```

2. Create `luacore/mods/my_pack/content/hello_item.lua`:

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

3. In-game, run `/luacore reload` (or click **Hot-Reload Mods** inside **LuaCore Mods**) and `/luacore give @s my_pack:spark_wand` — it works immediately, and auto-promotes into a 100% native Minecraft registry item on next boot!
