---
layout: home

hero:
  name: "LuaCore"
  text: "Next-Gen Lua Scripting for Minecraft 1.21.1"
  tagline: "Zero-restart item, block & GUI prototyping, native NeoForge + Fabric support, built-in LuaLS autocomplete, declarative recipe schemas, loot, worldgen, and HUD overlays — all in clean, safe Lua."
  actions:
    - theme: brand
      text: Get Started
      link: /guide/getting-started
    - theme: alt
      text: Zero-Restart Dual-Engine
      link: /content/dual-engine
    - theme: alt
      text: Example Mod (.zip)
      link: /examples/
    - theme: alt
      text: GitHub Repository
      link: https://github.com/Bitlcraft/luacore

features:
  - icon: ⚡
    title: Zero-Restart Hot Prototyping (Dual-Engine)
    details: Add brand-new items, tools, food, blocks, and interactive container GUIs while Minecraft is running and run `/luacore reload` — they appear immediately via Data Component carriers, then auto-promote to 100% native registry entries on next boot.
  - icon: 🧩
    title: Native NeoForge + Fabric (MC 1.21.1)
    details: Built natively for both NeoForge 21.1 and Fabric 1.21.1 with zero external runtime library mods required on NeoForge.
  - icon: 🧠
    title: Built-in LuaLS Autocomplete & Offline Docs
    details: Run `/luacore dump` to auto-generate chunked `---@meta` stubs + `.luarc.json` for VS Code, Neovim, Zed, and IntelliJ — plus `/luacore docs` for a single-file offline HTML pack reference.
  - icon: 📦
    title: All-in-One Modpack Toolkit
    details: Recipes + Lua/JSON Declarative Schemas, Tags, built-in LootJS-grade Loot Engine, live Worldgen DSL, Villager Trades, Brewing, Compostables, Fuels, Stages, BlockEntities (FE/Fluids/Inventory), HUD/Painter v2, and unified JEI/REI/EMI.
  - icon: 🛡️
    title: Safe, Idiomatic Pure-Java Lua (Cobalt)
    details: Powered by SquidDev's Cobalt VM with an instruction/timeout watchdog preventing infinite loops from freezing servers, sandboxed `require()`, deterministic cross-OS ordering, and `pcall`-safe events.
  - icon: 🔬
    title: Built-in Profiler & Hand Inspector
    details: Measure exact millisecond cost per Lua listener with `/luacore profile`, and copy ready-to-paste Lua literals and tags straight from `/luacore hand`.
---

## Quick Taste

```lua
-- luacore/content/ruby_blade.lua
-- Add this file while Minecraft is running, run `/luacore reload`, and hold it immediately!
luacore.items.register("my_pack:ruby_blade", {
    type = "sword",
    name = "<red><bold>Ruby Flameblade</bold></red>",
    durability = 2048,
    rarity = "epic",
    glow = true,
    on_hurt_enemy = function(ctx)
        ctx.target:set_on_fire(5)
    end,
    on_use = function(ctx)
        if not ctx.is_client then
            ctx.player:heal(4)
        end
        return true
    end,
})
```
