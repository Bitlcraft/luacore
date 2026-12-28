![LuaCore](https://bitlcraft.github.io/luacore/showcase/banner.png)

**LuaCore** is a **zero-restart modpack scripting engine** and **in-game Lua Modloader**. Write custom items, 3D animated Blockbench mobs and multiblocks, armor, GUIs, recipes, worldgen, and universal cross-mod addons in clean Lua — without restarting Minecraft while prototyping.

![Tri-Core 3D Animated Multiblock Reactor built 100% in Lua](https://bitlcraft.github.io/luacore/showcase/showcase_reactor.gif)

*Shown above: the **Tri-Core 3-in-1 Reactor** from **`mini-tech.luamod`** (available on the [Wiki Examples page](https://bitlcraft.github.io/luacore/examples/)) — animated Blockbench `.bbmodel`, Molang animations, solid 3×3×3 hitboxes, and FE generation written 100% in Lua.*

---

## Core Highlights

- **Zero-Restart Dual-Engine:** Register new items, paxels, armor, blocks, machines, and interactive menus live via `/luacore reload` — they work immediately and automatically promote to **100% native Minecraft registries** on next boot.
- **Built-In Lua Modloader (`luacore/mods/`):** Drop folders or `.luamod`/`.zip` archives with a `luacore.mod.lua` manifest. Toggle mods, inspect dependencies, edit auto-generated configs, and pack `.luamod` builds right inside Minecraft.
- **Per-World Mods & LAN Auto-Sync:** Choose active LuaCore mods per world on **Create New World** and stream missing mods to joining LAN/multiplayer friends with SHA-256 verification.
- **Native 3D Blockbench & Molang:** Load `.bbmodel`, Bedrock `.geo.json`/`.animation.json`, and Java `.json` directly for mobs, bosses, projectiles, items, wearable 3D armor, animated BlockEntities, and Curios/Trinkets accessories.
- **Universal Cross-Mod Addons:** Bridge into installed Java mods or other LuaCore mods via `luacore.java`, `luacore.registries`, `get_capability`, `get_component`/`set_component`, and `luacore.api`.
- **Built-In IDE Autocomplete:** Run `/luacore dump` to generate complete **LuaLS (`---@meta`)** type definitions and `.luarc.json` for Zed, VS Code, Neovim, and IntelliJ.

<details>
<summary><b>Full Modpack &amp; Content API Breakdown</b></summary>

- **Recipes & Upgrades:** Shaped/shapeless/smelting/smithing/stonecutting, declarative recipe schemas, and live `modify_result` crafting preview (preserve FE, durability, or NBT across upgrades).
- **Machines & Energy:** 32-bit synced FE, Fluid, and Inventory BlockEntities with interactive container menus and automatic hover tooltips on energy, fluid, and progress bars.
- **World & Progression:** Ore/feature/structure/dimension Worldgen DSL, Tags, Loot Engine, Villager Trades, Brewing, Fuels, Stages, Keybinds, Shimmering HUD overlays, and Screen customization.
- **Recipe Viewers & Accessories:** Unified **JEI / REI / EMI** custom categories, item hiding & info pages, plus custom **Curios** (NeoForge) and **Trinkets** (Fabric) slots with 3D wearable rendering.
- **Localized In-Game UI:** Ships with **English**, **Russian**, and **Chinese** translations matching Minecraft's language automatically.

</details>

---

## In-Game LuaCore Modloader

![LuaCore Modloader UI](https://bitlcraft.github.io/luacore/showcase/showcase_modloader.png)

Manage every LuaCore mod directly from the Title Screen or Pause Menu — inspect Native/Dynamic status, dependencies, descriptions, auto-generated Config GUIs, and export `.luamod` packages in one click.

---

## Native IDE Autocomplete (`/luacore dump`)

![Live LuaLS Autocomplete in Zed](https://bitlcraft.github.io/luacore/showcase/showcase_ide.png)

Run `/luacore dump` in-game and open your `luacore/` folder in **Zed**, **VS Code**, **Neovim**, or **IntelliJ** (with LuaLS) for live typed autocomplete, hover docs, and registry literal IDs for every loaded vanilla, modded, and LuaCore item, block, and entity.

---

## Quick Start

1. Place the **LuaCore** JAR into your `mods/` folder.
2. Drop any `.luamod` / `.zip` package or unpacked mod folder into `luacore/mods/`.
3. Launch Minecraft and open **LuaCore Mods** from the bottom-left icon button on the Title Screen.

```lua
-- luacore/mods/my_mod/content/01_hello.lua
luacore.items.register("my_mod:plasma_ingot", {
    name = "<aqua><bold>Plasma Ingot</bold></aqua>",
    rarity = "rare",
    glow = true,
    energy_capacity = 100000,
})
```

Save the file and run `/luacore reload` in-game — your item is immediately usable with zero restarts.
