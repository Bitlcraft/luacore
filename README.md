# LuaCore

**High-performance Lua scripting & modpack customization engine for Minecraft 1.21.1 (NeoForge & Fabric).**

[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
[![Minecraft 1.21.1](https://img.shields.io/badge/Minecraft-1.21.1-green.svg)](https://bitlcraft.github.io/luacore/)
[![NeoForge & Fabric](https://img.shields.io/badge/Loaders-NeoForge%20%2B%20Fabric-orange.svg)](https://bitlcraft.github.io/luacore/)

## Why LuaCore?

- **Zero-Restart Hot Prototyping (Auto-Promotion Dual-Engine):** Add brand-new custom items, tools, armor, food, blocks, and interactive container GUIs while Minecraft is running and hit `/luacore reload` — they appear in-game immediately via polymorphic Data Component carriers! On next boot, LuaCore automatically promotes them to 100% native Minecraft registry entries.
- **Native Multi-Loader (NeoForge + Fabric 1.21.1):** Zero runtime dependency on external library mods on NeoForge, lightweight Fabric API adapter on Fabric.
- **Built-in IDE Autocomplete (`/luacore dump`):** Generates chunked **LuaLS (`---@meta`)** annotations + `.luarc.json` and an offline single-file HTML reference (`/luacore docs`) with zero external addons.
- **All-in-One Modpack Toolkit:** Recipes + Lua/JSON Declarative Recipe Schemas + 1.21 `MapCodec` introspection, Tags, built-in Loot Engine, live Worldgen DSL (Ore/Feature add & remove), Villager Trades, Brewing, Compostables, Fuels, Stages, BlockEntities with Item/Fluid/Energy capabilities, HUD/Painter v2, Dynamic Container Menus, Keybinds, and server-synced unified **JEI / REI / EMI** integration.
- **Safe, Idiomatic Lua:** Powered by pure-Java **Cobalt** with instruction-limit infinite-loop protection, `require()` modules, deterministic cross-OS loading, `pcall`-safe events, and `/luacore profile`.

## Documentation

- **Wiki & Guides (EN / RU / 中文):** https://bitlcraft.github.io/luacore/
- **Starter Pack & Mod Recipe Schemas:** See [`examples/`](examples/)

## Building from Source

```bash
# Run pure-JVM runtime unit tests
./gradlew :runtime:test

# Build NeoForge and Fabric jars (Java 21)
./gradlew build

# Build documentation site locally
cd docs && npm ci && npm run docs:build
```
