# LuaCore

<p align="center">
  <img src="common/src/main/resources/assets/luacore/icon.png" alt="LuaCore Logo" width="128" />
</p>

<p align="center">
  <strong>Full Lua Modloader &amp; Universal Modpack Scripting Engine for Minecraft 1.21.1 (NeoForge &amp; Fabric)</strong>
</p>

<p align="center">
  <a href="https://bitlcraft.github.io/luacore/"><img src="https://img.shields.io/badge/Official%20Wiki-EN%20%7C%20RU%20%7C%20%E4%B8%AD%E6%96%87-0052CC?style=for-the-badge&logo=gitbook&logoColor=white" alt="LuaCore Wiki" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-blue?style=for-the-badge" alt="License: MIT" /></a>
  <img src="https://img.shields.io/badge/Minecraft-1.21.1-4CAF50?style=for-the-badge" alt="Minecraft 1.21.1" />
  <img src="https://img.shields.io/badge/Loaders-NeoForge%20%2B%20Fabric-FF7043?style=for-the-badge" alt="NeoForge + Fabric" />
</p>

---

## Documentation & Wiki

> **[📖 Read the Full LuaCore Wiki (English / Русский / 中文) → https://bitlcraft.github.io/luacore/](https://bitlcraft.github.io/luacore/)**

---

## Key Features (`1.0.0-beta.1`)

- **Full In-Game Lua Modloader (`luacore/mods/`):** Drop unzipped folders or `.luamod`/`.zip` packages with a declarative `luacore.mod.lua` manifest. Includes an in-game **LuaCore Mods** manager (enable/disable, status badges, dependencies, auto-generated per-mod Config GUI, `.luamod` export, and one-click hot-reload).
- **Per-World Mod Selection & LAN Auto-Download:** Pick which LuaCore mods belong to each world directly from the **Create New World** screen, and stream missing mods automatically to joining LAN/multiplayer clients with SHA-256 verification and isolated remote sessions.
- **Zero-Restart Auto-Promotion Dual-Engine:** Add new items, paxels, armor, food, blocks, machines, and interactive container GUIs while Minecraft is running and hit `/luacore reload` — they appear immediately via Data Component carriers and auto-promote to 100% native Minecraft registry entries on next boot.
- **Native 3D Blockbench & Molang Engine (Zero External Dependencies):** Load `.bbmodel`, Bedrock `.geo.json`/`.animation.json`, and Java `.json` models directly for custom mobs/bosses, projectiles, items, 3D armor, BlockEntities, and Curios/Trinkets accessories — no GeckoLib required.
- **Custom Entities, Bosses, Curios & Trinkets:** Build custom mobs, animals, projectiles, vehicles, and bosses with abilities & BossBars; register custom **Curios API (NeoForge)** and **Trinkets (Fabric)** slots with 3D wearable rendering and live Lua callbacks.
- **All-in-One Modpack Toolkit:** Recipes + `modify_result` (e.g., energy-preserving tier upgrades) + Declarative Recipe Schemas, Tags, built-in Loot Engine, live Worldgen DSL (ores/features/structures/dimensions), Villager Trades, Brewing, Fuels, Stages, BlockEntities with FE/Fluid/Inventory capabilities, Full-Screen Animated HUD/Painter v2, Dynamic Menus, Keybinds, Screen Customization, and unified **JEI / REI / EMI** support.
- **Universal Addon Bridge:** Write addons for *any* Java mod or other LuaCore mods via `luacore.java`, `luacore.registries`, `get_capability`, `get_component`/`set_component`, and `luacore.api` — with granular toggles in `config/luacore.toml`.
- **Built-in IDE Autocomplete & Localization:** Generate **LuaLS (`---@meta`)** stubs + `.luarc.json` via `/luacore dump` and single-file offline HTML docs via `/luacore docs`. Native Minecraft UI localization in **English**, **Russian**, and **Chinese**.
- **Safe, Sandboxed Lua VM:** Powered by pure-Java **Cobalt** (CC: Tweaked fork) with instruction-limit infinite-loop watchdog, `pcall`-safe events, deterministic script order, and `/luacore profile`.

## Flagship Showcase Example (`Mini-Tech`)

Try the included showcase mod in [`examples/mini-tech/`](examples/mini-tech/) (or drop `mini-tech.luamod` straight into `luacore/mods/`):
- **3-in-1 Animated 3D Multiblock Tri-Core Reactor** (Solar Canopy + Carnotite Nuclear Fission + Lava/Water Thermo)
- **5-Tier Portable Batteries** in a custom **Curios / Trinkets `battery` slot** with **100% energy-preserving crafting upgrades**
- **3D Energy Armor & 3D Plasma Energy Paxel** that auto-recharge from your Portable Battery or **3D Charging Dock** (GUI + wireless walk-on pad)
- **Full-Left-Edge Shimmering FE HUD** + live FE readout
- **Carnotite Ore** worldgen + **3D Animated Carnotite-Irradiated Zombie** mob

## Building from Source

Requires **Java 21**.

```bash
# Run pure-JVM runtime unit tests
./gradlew :runtime:test

# Build Common, NeoForge & Fabric 1.21.1 JARs
./gradlew build

# Build the VitePress documentation site locally
cd docs && npm ci && npm run docs:build
```

## License & Third-Party Credits

- **LuaCore** is licensed under the **[MIT License](LICENSE)**.
- Bundles **[Cobalt](https://github.com/cc-tweaked/Cobalt)** (`cc.tweaked:cobalt`, BSD-3-Clause) — pure-Java Lua 5.2 VM by SquidDev / CC: Tweaked. Full third-party notices are included in [THIRD_PARTY_LICENSES.txt](THIRD_PARTY_LICENSES.txt) and inside every distributed JAR (`META-INF/THIRD_PARTY_LICENSES.txt`).
