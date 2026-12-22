# Built-in Loot Engine

LuaCore ships a full-featured loot modification engine natively (replacing third-party `LootJS`!). Place loot rules in `luacore/server_scripts/`.

## Target Selectors

| Function | Matches |
|---|---|
| `luacore.loot.on_block(block_id, rule)` | Block loot table (`<ns>:blocks/<path>`) |
| `luacore.loot.on_entity(entity_id, rule)` | Entity loot table (`<ns>:entities/<path>`) |
| `luacore.loot.on_chest(substring, rule)` | Chest loot tables containing substring (e.g. `"dungeon"`, `"village"`) |
| `luacore.loot.on_fishing(rule)` | Fishing gameplay loot tables |
| `luacore.loot.on_archaeology(rule)` | Suspicious sand/gravel archaeology tables |
| `luacore.loot.on_table(table_id, rule)` | Exact loot table ID |
| `luacore.loot.on_regex(regex, rule)` | Any loot table matching Java regex |
| `luacore.loot.on_all(rule)` | Every loot table |

## Examples

```lua
-- Add bonus drops to diamond ore with chance & count range
luacore.loot.on_block("minecraft:diamond_ore", {
    when = { chance = 0.4 },
    add = { item = "my_pack:crystal_berry", min = 1, max = 3, fortune = true },
})

-- Modify zombie drops only when killed by a player with stage "boss_hunter"
luacore.loot.on_entity("minecraft:zombie", {
    when = { killed_by_player = true, stage = "boss_hunter", chance = 0.25 },
    remove = "minecraft:rotten_flesh",
    add = { "minecraft:iron_nugget", { item = "minecraft:gold_nugget", chance = 0.5 } },
})

-- Replace drops globally
luacore.loot.on_all({
    replace = { from = "minecraft:wheat_seeds", to = "my_pack:crystal_berry", chance = 0.1 },
})

-- Clear all drops from a block and supply custom loot
luacore.loot.on_block("minecraft:spawner", {
    clear = true,
    add = "minecraft:diamond",
})
```
