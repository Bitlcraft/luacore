# Встроенный движок лута

LuaCore поставляется с полнофункциональным встроенным движком модификации таблиц лута (заменяя сторонний `LootJS`!). Размещайте правила лута в `luacore/server_scripts/`.

## Селекторы целей

| Функция | Что выбирает |
|---|---|
| `luacore.loot.on_block(block_id, rule)` | Таблица лута блока (`<ns>:blocks/<path>`) |
| `luacore.loot.on_entity(entity_id, rule)` | Таблица лута сущности (`<ns>:entities/<path>`) |
| `luacore.loot.on_chest(substring, rule)` | Таблицы лута сундуков, содержащие подстроку (например, `"dungeon"`, `"village"`) |
| `luacore.loot.on_fishing(rule)` | Таблицы лута рыбалки |
| `luacore.loot.on_archaeology(rule)` | Археологические таблицы подозрительного песка/гравия |
| `luacore.loot.on_table(table_id, rule)` | Точный ID таблицы лута |
| `luacore.loot.on_regex(regex, rule)` | Любая таблица лута, подходящая под Java-regex |
| `luacore.loot.on_all(rule)` | Все таблицы лута |

## Примеры

```lua
-- Добавить бонусный дроп алмазной руде с шансом и диапазоном количества
luacore.loot.on_block("minecraft:diamond_ore", {
    when = { chance = 0.4 },
    add = { item = "my_pack:crystal_berry", min = 1, max = 3, fortune = true },
})

-- Изменить дроп зомби только при убийстве игроком со стадией "boss_hunter"
luacore.loot.on_entity("minecraft:zombie", {
    when = { killed_by_player = true, stage = "boss_hunter", chance = 0.25 },
    remove = "minecraft:rotten_flesh",
    add = { "minecraft:iron_nugget", { item = "minecraft:gold_nugget", chance = 0.5 } },
})

-- Глобально заменить дроп во всех таблицах
luacore.loot.on_all({
    replace = { from = "minecraft:wheat_seeds", to = "my_pack:crystal_berry", chance = 0.1 },
})

-- Очистить весь дроп блока и задать собственный лут
luacore.loot.on_block("minecraft:spawner", {
    clear = true,
    add = "minecraft:diamond",
})
```
