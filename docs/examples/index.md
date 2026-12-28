# Examples, Mod Schemas & Showcase

Explore ready-to-drop example mods and scripts inside the repository's [`examples/`](https://github.com/Bitlcraft/luacore/tree/main/examples) directory!

## Flagship Showcase Mod — Mini-Tech (`.luamod`)

![Tri-Core 3D Animated Multiblock Reactor built 100% in Lua](/showcase/showcase_reactor.gif)

Download our compact, zero-Java flagship showcase mod built natively for **LuaCore `1.0.0-beta.1+`** (works on both **NeoForge 1.21.1** and **Fabric 1.21.1**):

- ⚡ **[Download `mini-tech.luamod` (~72 KB)](/luacore/examples/mini-tech.luamod){target="_blank" download}**
- 📂 Browse full source in [`examples/mini-tech/`](https://github.com/Bitlcraft/luacore/tree/main/examples/mini-tech)

**What's inside `Mini-Tech`:**
- **Tri-Core 3-in-1 Animated 3D Multiblock Reactor:** Build a 3×3 ring of 8 `Reactor Casings` with Lava/Magma in the center pocket and place the animated 3D `Tri-Core Reactor` on top — combines **Solar Canopy** (+60 FE/t under open sky), **Carnotite Nuclear Fission** (+400 FE/t from Carnotite Fuel Rods), and **Thermo Coils** (+120 FE/t from Lava, boosted 1.5× by Water cooling).
- **Custom Curios / Trinkets `battery` Slot + 5 Portable Battery Tiers:** Upgrade from **Basic (50k FE)** → **Hardened (250k)** → **Reinforced (1M)** → **Resonant (4M)** → **Carnotite Quantum (16M FE)** on a normal Crafting Table — **100% of stored FE is preserved** right in the live crafting preview!
- **Full-Left-Edge Shimmering FE HUD:** Thin animated plasma energy bar running down the entire left side of the screen, with a crisp vertically-centered FE counter right beside it.
- **3D Energy Armor & 3D Plasma Energy Paxel:** Pickaxe + Axe + Shovel 3-in-1 tool (`type = "paxel"`) and 3D Blockbench titanium armor that consume FE instead of breaking and auto-recharge from your equipped Portable Battery or the **3D Energy Charging Dock** (4 GUI slots + wireless walk-on charging pad!).
- **Carnotite Ore & 3D Carnotite-Irradiated Zombie:** Overworld glowing ore generation + sculpted 3D animated mob spawning at night and dropping Raw Carnotite.
- **Quick Demo Kit:** Drop `mini-tech.luamod` straight into `luacore/mods/`, launch Minecraft, enter a world, and run `/minitech`!

## Included Starter Pack (`examples/starter-pack/`)

Copy `examples/starter-pack/` into `./luacore/mods/starter_pack/` to explore additional syntax patterns:
- `lib/helpers.lua` — Reusable Lua modules via `require("helpers")`
- `content/ruby_kit.lua` — Auto-Promotion sword, custom food, BlockEntity machine, and zero-restart `DynamicContainerMenu`
- `content/entities_and_3d.lua` — 3D Boss (`Ember Golem`), homing projectile (`Ember Bolt`), custom fluid (`Molten Orichalcum`), custom portal (`Ruby Gate`), and tamable companion
- `server_scripts/` & `client_scripts/` — Bulk recipe modifications, Loot Engine, Worldgen DSL, Villager trades, HUD overlays, dynamic tooltips, keybinds, and unified JEI/REI/EMI info

## Curated Recipe Schemas (`examples/recipe-schemas/popular_mods.lua`)

Ready-to-use declarative Lua Recipe Schemas for:
- **Create** (`create:crushing`, `create:pressing`)
- **Farmer's Delight** (`farmersdelight:cutting`)
- **Mekanism** (`mekanism:enriching`)
- **Powah** (`powah:energizing`)

## Offline AI & Full Single-File Reference (`llms-full.txt`)

Want to build your own LuaCore mod or modpack with an AI assistant using this exact Wiki? Download the auto-generated single-file reference at [`/luacore/llms-full.txt`](/luacore/llms-full.txt){target="_blank"}!
