![LuaCore Banner](https://bitlcraft.github.io/luacore/showcase/banner.png)

**LuaCore** is a **zero-restart modpack scripting engine** and **full in-game Lua Modloader** — build custom 3D Blockbench mobs, animated multiblock machines, tools, armor, GUIs, recipes, worldgen, and universal cross-mod addons in clean Lua.

![LuaCore Feature Overview](https://bitlcraft.github.io/luacore/showcase/showcase_architecture.png)

---

## Why LuaCore?

| Capability | What You Get |
| :--- | :--- |
| **Dual-Engine Hot Reload** | Register new items, paxels, armor, blocks, machines & GUIs live via `/luacore reload` — then auto-promote to **100% native Minecraft registry entries** on restart. |
| **In-Game Lua Modloader** | Drop folders or `.luamod`/`.zip` archives into `luacore/mods/`. Toggle mods, check dependencies, edit auto-generated configs, and pack `.luamod` builds right inside Minecraft. |
| **Per-World & LAN Sync** | Pick active LuaCore mods per world on **Create New World** and auto-stream missing mods to joining LAN/multiplayer friends with SHA-256 verification. |
| **Native 3D Models & Molang** | Load `.bbmodel`, Bedrock `.geo.json`/`.animation.json`, and Java `.json` directly for mobs, bosses, projectiles, items, wearable 3D armor, animated BlockEntities, and Curios/Trinkets. |
| **Universal Cross-Mod Addons** | Hook into any installed Java mod or other LuaCore mod via `luacore.java`, `luacore.registries`, `get_capability`, `get_component`/`set_component`, and `luacore.api`. |
| **Instant IDE Autocomplete** | Run `/luacore dump` to generate complete **LuaLS (`---@meta`)** type definitions for every loaded item, block, fluid, entity, sound, event, and API class. |

<details>
<summary><b>Full Modpack &amp; Content API Breakdown</b></summary>

- **Recipes & Upgrades:** Shaped/shapeless/smelting/smithing/stonecutting, declarative custom recipe schemas, and live `modify_result` crafting preview (preserve FE, durability, or NBT across tier upgrades).
- **Machines & Energy:** 32-bit synced FE, Fluid, and Inventory BlockEntities with interactive container GUIs and automatic hover tooltips on energy/fluid/progress bars.
- **World & Progression:** Ore/feature/structure/dimension Worldgen DSL, Tags, Loot Engine, Villager Trades, Brewing, Fuels, Stages, Keybinds, Shimmering HUD overlays, and Title/Pause Screen customization.
- **Recipe Viewers & Accessories:** Unified **JEI / REI / EMI** custom categories, item hiding & info pages, plus custom **Curios** (NeoForge) and **Trinkets** (Fabric) slots with 3D model rendering.
- **Built-in Localization:** In-game LuaCore UI ships in **English**, **Russian**, and **Chinese** automatically matching Minecraft's language.

</details>

---

## Showcase: Mini-Tech (100% Lua Example Mod)

![Mini-Tech 3D Tri-Core Multiblock Reactor](https://bitlcraft.github.io/luacore/showcase/showcase_reactor.png)

Grab **`mini-tech.luamod`** from the [Wiki Examples page](https://bitlcraft.github.io/luacore/examples/) to inspect and play a complete tech mod written purely in Lua:
- **Tri-Core 3-in-1 Animated 3D Multiblock Reactor** — 3×3×3 assembly + solid 3×3×3 hitboxes combining Solar, Carnotite Nuclear, and Lava/Magma Thermo power
- **5-Tier Portable Batteries** — custom Curios/Trinkets `battery` slot with **100% FE-preserving crafting upgrades** and a shimmering edge HUD
- **3D Energy Armor & 3D Plasma Paxel** — auto-recharging from your Portable Battery or **3D Charging Dock** (GUI + wireless walk-on pad)
- **Carnotite Ore** worldgen + animated **3D Carnotite-Irradiated Zombie**

---

## IDE Autocomplete Out of the Box

![LuaCore VS Code LuaLS Autocomplete](https://bitlcraft.github.io/luacore/showcase/showcase_ide.png)

Run `/luacore dump` in-game and open your `luacore/` folder in VS Code (with the **Lua** extension by sumneko) for typed autocomplete, hover docs, and literal ID suggestions across every mod in your pack.

---

## Quick Start

1. Place the **LuaCore** JAR into your `mods/` folder.
2. Drop any `.luamod` / `.zip` archive or unpacked mod folder into `luacore/mods/` inside your Minecraft directory.
3. Launch Minecraft and click the **LuaCore** icon button in the bottom-left corner of the Title Screen to manage mods, configs, and hot-reloads.

```lua
-- luacore/mods/my_mod/content/01_hello.lua
luacore.items.register("my_mod:plasma_ingot", {
    name = "<aqua><bold>Plasma Ingot</bold></aqua>",
    rarity = "rare",
    glow = true,
    energy_capacity = 100000,
})
```

Save the script and run `/luacore reload` in-game — your new item appears immediately without restarting Minecraft!
