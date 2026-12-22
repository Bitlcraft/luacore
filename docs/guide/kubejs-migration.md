# Migrating from KubeJS to LuaCore

Coming from **KubeJS**? You'll feel right at home — just with cleaner syntax, zero restarts while prototyping content, native Fabric + NeoForge support, and far fewer external addons.

## Side-by-Side Comparison

| Concept | KubeJS (JS) | LuaCore (Lua) |
|---|---|---|
| Script header | `// priority: 10` | `--@priority: 10` |
| Mod requirement | `// requires: create` | `--@requires: create` |
| Shared modules | `global.myHelper = ...` | `local h = require("my_helper")` |
| Register item | `StartupEvents.registry('item', e => e.create('x').maxStackSize(16))` *(restart required)* | `luacore.items.register("my:x", { max_stack_size = 16 })` *(zero restart via Dual-Engine!)* |
| Recipe event | `ServerEvents.recipes(e => { e.shaped(...) })` | `luacore.events.on("server.recipes", function() luacore.recipes.shaped({...}) end)` |
| Tag replacement (1.21) | `e.replaceInput({}, '#tag', Ingredient.of('#new'))` | `luacore.recipes.replace_input({}, "#tag", "#new")` |
| Persistent Data (1.21) | `p.persistentData.putBoolean('k', true)` | `p.data.k = true` |
| NBT Int Array | `nbt['putIntArray(java.lang.String,int[])']('a', [1,2])` | `p.data.a = luacore.nbt.int_array({ 1, 2 })` |
| Event listener | `BlockEvents.rightClicked('minecraft:chest', e => e.cancel())` | `luacore.events.on("block.right_clicked", "minecraft:chest", function(e) e:cancel() end)` |
| Reply after chat | `e.server.scheduleInTicks(1, ...)` workaround | `luacore.events.on("player.after_chat", fn)` |
| Loot tables | Requires **LootJS** addon | Built-in `luacore.loot.*` |
| Worldgen (1.21) | Disabled / raw JSON | Built-in `luacore.worldgen.*` |
| Villager trades / brewing | Requires **MoreJS** addon | Built-in `luacore.gameplay.*` |
| HUD overlays | Removed post-1.21 | Built-in `luacore.hud.*` / `player:hud_set(...)` |
| IDE autocomplete | Requires **ProbeJS** (`/probejs dump`) | Built-in `/luacore dump` (LuaLS) |
| Hand inspector | `/kjs hand` | `/luacore hand` |
