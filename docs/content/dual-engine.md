# Zero-Restart Auto-Promotion (Dual-Engine)

LuaCore's signature feature is the **Auto-Promotion Dual-Engine**, which solves Minecraft modding's biggest productivity bottleneck: waiting 2–5 minutes restarting the game every time you add or tweak a custom item, block, or GUI.

## How It Works

LuaCore pre-registers a small set of polymorphic **Dynamic Carriers** at startup (`luacore:dynamic_basic`, `luacore:dynamic_sword`, `luacore:dynamic_block_solid`, `luacore:dynamic_menu`, etc.) together with a custom MC 1.21.1 Data Component (`luacore:dynamic_id`).

Every content definition in `luacore/content/*.lua` supports three `mode` values (default `"auto"`):

| Mode | Added While Running (`/luacore reload`) | Next Game Boot / Modpack Release |
|---|---|---|
| `"auto"` *(recommended)* | **Instant zero-restart** via Dynamic Carrier + 1.21 Data Components! | Automatically promoted to a **100% native `BuiltInRegistries` entry**, and dev stacks auto-migrate seamlessly! |
| `"dynamic"` | Instant zero-restart via Dynamic Carrier | Always stays Dynamic Carrier (lightweight virtual content) |
| `"native"` | Callbacks/assets update; new ID activates on restart | 100% native `BuiltInRegistries` entry |

## What Works With Zero Restart?

| System | Zero-Restart Adding? | Zero-Restart Editing Behavior / Callbacks? |
|---|---|---|
| **Items, Tools, Armor, Food, Music Discs** | ✅ Instant (`auto` / `dynamic`) | ✅ Always (`LiveCallbackRegistry`) |
| **Blocks & BlockEntities** | ✅ Instant (`auto` / `dynamic`) | ✅ Always (`LiveCallbackRegistry`) |
| **Interactive Container Menus (`luacore.menus`)** | ✅ **100% Always** | ✅ **100% Always** |
| **HUD Overlays (`luacore.hud`)** | ✅ **100% Always** | ✅ **100% Always** |
| **Recipes, Tags, Loot, Trades, Tooltips, Events** | ✅ **100% Always** | ✅ **100% Always** |
| **Fluids & Native Potion MobEffects** | ⚠️ Native on boot | ✅ Callbacks & assets hot-reload |

## Live Prototyping Workflow

1. Keep Minecraft open in your test world.
2. Create or edit `luacore/mods/my_pack/content/my_weapon.lua`.
3. Drop a 16×16 texture at `luacore/mods/my_pack/assets/my_pack/textures/item/my_weapon.png` (or use `texture_base64` / `texture_pixels`).
4. Run `/luacore reload` (or enable `auto_reload_on_save = true` in `config/luacore.toml`).
5. Run `/luacore give @s my_pack:my_weapon` — your brand-new item, name, lore, durability, food stats, and `on_use`/`on_hurt_enemy` callbacks work immediately!
6. When you ship your modpack, every `"auto"` item and block is registered natively on boot for 100% compatibility with vanilla `#tags`, `/give`, worldgen, Create, AE2, and Mekanism.
