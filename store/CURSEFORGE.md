<p align="center">
  <strong>Full Lua Modloader &amp; Modpack Scripting Engine for Minecraft 1.21.1 (NeoForge &amp; Fabric)</strong>
</p>

<p align="center">
  <a href="https://bitlcraft.github.io/luacore/">
    <img src="https://img.shields.io/badge/OFFICIAL%20WIKI%20%26%20EXAMPLES%20(EN%20%7C%20RU%20%7C%20%E4%B8%AD%E6%96%87)-0052CC?style=for-the-badge&logo=gitbook&logoColor=white" alt="LuaCore Wiki" />
  </a>
</p>

---

## What is LuaCore?

**LuaCore** lets modpack makers and mod authors build custom items, 3D Blockbench mobs and machines, GUIs, HUD overlays, recipes, loot, worldgen, and cross-mod addons using clean, sandboxed **Lua** — with **zero-restart hot prototyping** and a built-in **in-game Lua Modloader**.

### Core Highlights
- **Zero-Restart Dual-Engine:** Add items, paxels, armor, food, blocks, machines, and container GUIs while Minecraft is running and run `/luacore reload` — they appear immediately and auto-promote to native registry entries on next boot.
- **Built-in Lua Modloader (`luacore/mods/`):** Drop folders or `.luamod`/`.zip` packs with `luacore.mod.lua`. Toggle mods, inspect dependencies, edit auto-generated mod configs, and pack `.luamod` files right inside Minecraft.
- **Per-World Mod Selector & LAN Auto-Download:** Pick active LuaCore mods per world on the **Create New World** screen and stream missing mods to joining LAN/multiplayer clients with SHA-256 verification.
- **Native 3D Blockbench & Molang:** Load `.bbmodel`, Bedrock `.geo.json`/`.animation.json`, and Java `.json` models directly for mobs, bosses, projectiles, items, 3D armor, BlockEntities, and Curios/Trinkets accessories — no external animation library required.
- **All-in-One Modpack Toolkit:** Recipes + `modify_result` crafting callbacks (preserve FE/NBT across upgrades), Declarative Recipe Schemas, Tags, Loot Engine, Worldgen DSL (ores, structures, dimensions), Villager Trades, Brewing, Fuels, Stages, FE/Fluid BlockEntities, Shimmering HUD/Painter v2, Keybinds, Screen Customization, and unified **JEI / REI / EMI** support.
- **Universal Addon Bridge:** Create addons for any Java mod or other LuaCore mod via `luacore.java`, `luacore.registries`, `get_capability`, `get_component`/`set_component`, and `luacore.api`.
- **Built-in IDE Autocomplete & Localization:** `/luacore dump` generates LuaLS (`---@meta`) stubs for VS Code / Neovim / IntelliJ; UI natively supports **English**, **Russian**, and **Chinese**.

---

## Try the Flagship Example: Mini-Tech

Download **`mini-tech.luamod`** from the [LuaCore Wiki](https://bitlcraft.github.io/luacore/examples/) and drop it into `luacore/mods/` to test:
1. **Tri-Core 3-in-1 Animated 3D Multiblock Reactor** (Solar + Carnotite Nuclear Fission + Lava/Water Thermo)
2. **5-Tier Portable Batteries** in a custom **Curios / Trinkets `battery` slot** with **100% energy-preserving crafting upgrades**
3. **3D Energy Armor & 3D Plasma Paxel** auto-recharging from your Portable Battery or **3D Charging Dock**
4. **Full-Left-Edge Shimmering FE HUD** with live unit counter
5. **Carnotite Ore** worldgen & **3D Carnotite-Irradiated Zombie**

---

## Requirements & Setup

| Loader | Minecraft | Required Dependencies | Optional Integrations |
| :--- | :--- | :--- | :--- |
| **NeoForge 21.1+** | 1.21.1 (Java 21) | None (standalone!) | JEI, REI, EMI, Curios API |
| **Fabric Loader 0.16.14+** | 1.21.1 (Java 21) | Fabric API | JEI, REI, EMI, Trinkets |

1. Place the matching **LuaCore** JAR into your `mods/` folder.
2. Put `.luamod`/`.zip` files or unpacked mod folders inside `luacore/mods/`.
3. Launch Minecraft and open **LuaCore Mods** from the bottom-left icon button on the Title Screen.

---

## Links & Credits

- **Official Wiki (EN / RU / 中文):** https://bitlcraft.github.io/luacore/
- **GitHub & Issue Tracker:** https://github.com/Bitlcraft/luacore
- **License:** MIT License
- **Lua VM:** Powered by [Cobalt](https://github.com/cc-tweaked/Cobalt) (`cc.tweaked:cobalt`, BSD-3-Clause) by SquidDev / CC: Tweaked.
