<p align="center">
  <strong>Write full Minecraft mods, custom 3D mobs, machines, GUIs, recipes, and universal mod addons in clean Lua — with zero-restart hot prototyping and native NeoForge + Fabric 1.21.1 support.</strong>
</p>

<p align="center">
  <a href="https://bitlcraft.github.io/luacore/">
    <img src="https://img.shields.io/badge/READ%20THE%20OFFICIAL%20WIKI%20(EN%20%7C%20RU%20%7C%20%E4%B8%AD%E6%96%87)-0052CC?style=for-the-badge&logo=gitbook&logoColor=white" alt="LuaCore Official Wiki" />
  </a>
</p>

---

## Why LuaCore?

**LuaCore** is both a **modpack customization engine** and a **full in-game Lua Modloader** built from the ground up for Minecraft **1.21.1** (NeoForge & Fabric).

- ⚡ **Zero-Restart Hot Prototyping (Auto-Promotion Dual-Engine):** Add brand-new items, paxels, tools, armor, blocks, machines, and interactive container GUIs while Minecraft is running and run `/luacore reload` — they appear immediately via Data Component carriers and automatically promote to **100% native registry entries** on next restart.
- 📦 **Built-in Lua Modloader (`luacore/mods/`):** Drop folders or `.luamod`/`.zip` packages with a `luacore.mod.lua` manifest. Manage mods from the in-game **LuaCore Mods** screen (enable/disable, dependencies, auto-generated Config GUI, `.luamod` packaging, live reload).
- 🌐 **Per-World Mod Selection & LAN Auto-Download:** Choose which LuaCore mods are enabled per world right from the **Create New World** screen, and automatically offer & stream missing mods to joining LAN/multiplayer friends with SHA-256 verification.
- 🎨 **Native 3D Blockbench & Molang (No GeckoLib Needed):** Load `.bbmodel` and Bedrock `.geo.json`/`.animation.json` models directly for custom mobs, bosses, projectiles, items, wearable 3D armor, animated BlockEntities, and Curios/Trinkets accessories.
- 🔋 **Complete Modpack & Tech Toolkit:** Recipes with live `modify_result` crafting preview (preserve FE/NBT across upgrades!), Declarative Recipe Schemas, Tags, Loot Engine, Worldgen DSL (ores, structures, custom dimensions), Villager Trades, Brewing, Fuels, Stages, FE/Fluid/Inventory BlockEntities, Full-Screen Animated HUD/Painter v2, Custom GUIs, Keybinds, and unified **JEI / REI / EMI** support.
- 🔌 **Universal Addons for Any Mod:** Hook into Create, Mekanism, Curios, Trinkets, or any other Java/LuaCore mod via `luacore.java`, `luacore.registries`, `get_capability`, `get_component`/`set_component`, and `luacore.api`.
- 🧠 **Zero-Addon IDE Autocomplete:** Run `/luacore dump` to generate **LuaLS (`---@meta`)** type stubs + `.luarc.json` for VS Code / Neovim / IntelliJ, or `/luacore docs` for an offline single-file HTML reference.
- 🌍 **Native UI Localization:** Built-in **English**, **Russian**, and **Chinese** translations that switch automatically with Minecraft's language setting.

---

## Showcase Example: Mini-Tech

Want to see what a clean LuaCore mod looks like? Download **`mini-tech.luamod`** from the [Official Wiki Examples Page](https://bitlcraft.github.io/luacore/examples/) and drop it straight into `luacore/mods/`:
- **Tri-Core 3-in-1 Animated 3D Multiblock Reactor** (Solar Canopy + Carnotite Nuclear Fission + Lava/Water Thermo)
- **5-Tier Portable Batteries** in a custom **Curios / Trinkets `battery` slot** with **100% energy-preserving crafting table upgrades**
- **3D Energy Armor & 3D Plasma Energy Paxel** that auto-recharge from your Portable Battery or **3D Charging Dock** (GUI + wireless walk-on pad)
- **Full-Left-Edge Shimmering FE HUD** with live charge readout
- **Carnotite Ore** worldgen + **3D Animated Carnotite-Irradiated Zombie**

*(Upload your 5–6 in-game screenshots in the Modrinth **Gallery** tab!)*

---

## Installation

### Requirements
- **Minecraft:** `1.21.1` (Java 21)
- **NeoForge:** `21.1+` *(no external library mods required!)*
- **Fabric:** Fabric Loader `0.16.14+` + **Fabric API**
- **Optional Integrations:** JEI, REI, EMI, Curios API (NeoForge), Trinkets (Fabric)

### Quick Start
1. Put the **LuaCore** JAR for your loader into `mods/`.
2. Drop any `.luamod` / `.zip` archive or unpacked LuaCore mod folder into `luacore/mods/` in your Minecraft instance directory.
3. Launch Minecraft and click the **LuaCore** icon button in the bottom-left corner of the Title Screen to manage mods, configs, and hot-reloads!

---

## Documentation, Source & Credits

- 📖 **Official Wiki (EN / RU / 中文):** https://bitlcraft.github.io/luacore/
- 💻 **Source Code & Issue Tracker:** https://github.com/Bitlcraft/luacore
- ⚖️ **License:** MIT License
- 🙏 **Powered by [Cobalt](https://github.com/cc-tweaked/Cobalt)** (`cc.tweaked:cobalt`, BSD-3-Clause) — pure-Java Lua 5.2 VM by SquidDev / CC: Tweaked.
