# Changelog

All notable changes to **LuaCore** are documented in this file.

## [1.0.0-beta.1] — First Public Beta (Minecraft 1.21.1 · NeoForge & Fabric)

### Core Engine & Modloader
- **Full Lua Modloader (`luacore/mods/`):** Load unpacked folders or `.luamod`/`.zip` packages using `luacore.mod.lua` manifests with dependency validation, optional mod checks, per-mod Config GUI (`config_schema`), SHA-256 content fingerprints, and one-click `.luamod` export.
- **In-Game Mod Manager & UI Customization:** Dedicated **LuaCore Mods** button on the Title Screen (custom Lua+Gear icon button), Pause Menu integration, `CreateWorldScreen` **LuaCore Mods** world selector right under `Allow Commands` on the **Game** tab, and full `luacore.screens` API.
- **Per-World Mods & LAN Auto-Download:** Select active LuaCore mods per world and automatically offer & stream missing `.luamod` packages to joining players over LAN/multiplayer with SHA-256 verification and clean session isolation.
- **Native Localization (`en_us`, `ru_ru`, `zh_cn`):** All LuaCore screens, buttons, tooltips, mod statuses, global config options (`config/luacore.toml`), and LAN sync dialogs follow Minecraft's active language natively.

### Dual-Engine Content, 3D Blockbench & Tech Primitives
- **Zero-Restart Auto-Promotion Dual-Engine:** Hot-add items, tools, paxels (`type = "paxel"`), armor, food, blocks, machines, and dynamic container menus live with `/luacore reload`, automatically promoting to 100% native registry entries on next boot.
- **Built-in 3D Blockbench & Molang Engine:** Native `.bbmodel`, Bedrock `.geo.json`/`.animation.json`, and Java `.json` rendering for custom entities/bosses, projectiles, items, wearable 3D armor, animated BlockEntities (including multi-block off-screen rendering), and 3D Curios/Trinkets accessories — zero external animation libraries required.
- **Native Item FE Energy & Crafting Result Modifiers:** Built-in `energy_capacity` / `energy_bar_color` with glowing energy durability bars, `item.energy` / `receive_energy` / `extract_energy` / `set_energy`, BlockEntity `be:push_energy(...)`, and `modify_result` recipe callbacks (live crafting preview + 100% energy preservation on tier upgrades).
- **Curios API (NeoForge) & Trinkets (Fabric) Integration:** Custom slot registration (`luacore.curios.register_slot`), attribute modifiers, 3D attachment rendering, equip/unequip/tick callbacks, and `player:get_curios(slot)`.
- **HUD / Painter v2:** Retained-mode ingame & screen HUD with `rect`, `gradient`, `bar`, vertical `vbar`, relative sizing (`width_pct` / `height_pct`), 60 FPS animated `shimmer` plasma gradients, `text`, `item`, and `texture`.
- **Modpack Data & Universal Addon Bridge:** Recipes, Declarative Recipe Schemas, Tags, Loot Engine, Worldgen DSL (ores, features, structures, custom dimensions), Villager Trades, Brewing, Fuels, Stages, unified **JEI / REI / EMI** integration, and `luacore.java` / `luacore.registries` / `get_capability` / `get_component` universal addon bridge.
- **Fabric Parity:** Full `PackRepositoryMixin` injecting LuaCore's virtual Resource Pack (`luacore_virtual_assets`) and Data Pack (`luacore_virtual_data`) natively on Fabric 1.21.1 alongside NeoForge's `AddPackFindersEvent`.

### Showcase & Tooling
- **Built-in Tooling:** `/luacore dump` (chunked LuaLS `---@meta` stubs + `.luarc.json`), `/luacore docs` (offline single-file HTML reference), `/luacore profile`, and `/luacore hand`.
- **Flagship Showcase Mod (`Mini-Tech`):** Included in `examples/mini-tech/` and downloadable as `mini-tech.luamod` from the Wiki.
- **Licensing:** MIT License + bundled `META-INF/LICENSE.txt` and `META-INF/THIRD_PARTY_LICENSES.txt` (including SquidDev Cobalt BSD-3-Clause).
