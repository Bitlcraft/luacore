---
layout: home

hero:
  name: "LuaCore"
  text: "Full Lua Modloader & Universal Addon Engine for Minecraft 1.21.1"
  tagline: "Packaged .luamod mods in luacore/mods/ with in-game Mod Manager, universal Java & LuaCore addon bridge, screen customization, per-world mod selection, SHA-256 LAN auto-download, 3D Blockbench entities, and zero-restart Dual-Engine — natively on NeoForge & Fabric."
  actions:
    - theme: brand
      text: Get Started
      link: /guide/getting-started
    - theme: alt
      text: Modloader & Addons (v2.0)
      link: /guide/modloader-and-addons
    - theme: alt
      text: Showcase Mod (Mini-Tech)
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
    title: Full Modloader, Per-World Mods & LAN Auto-Download
    details: Drop folders or `.luamod`/`.zip` archives into `luacore/mods/` with `luacore.mod.lua`, enforce Java/Lua dependencies, auto-generate Config GUIs, customize Title/Pause screens (`luacore.screens`), pick mods per world, and stream missing mods over LAN with SHA-256 collision safety & isolation.
  - icon: 🔌
    title: Universal Addons for ANY Mod + config/luacore.toml
    details: Build addons for Create, Mekanism, Botania, Curios, GuideME, or any LuaCore mod via `luacore.java`, `luacore.registries`, `get_capability`, `get/set_component`, and `luacore.api` — with every integration toggleable in `config/luacore.toml`.
  - icon: 🔬
    title: Built-in Profiler & Hand Inspector
    details: Measure exact millisecond cost per Lua listener with `/luacore profile`, and copy ready-to-paste Lua literals and tags straight from `/luacore hand`.
---

## Quick Taste

```lua
-- luacore/mods/my_pack/content/ruby_blade.lua
-- Add this inside your LuaCore mod while Minecraft is running, run `/luacore reload`, and hold it immediately!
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
