# Торговля, зельеварение, компост, топливо и стадии прогрессии

LuaCore встраивает ванильные игровые реестры, для которых раньше требовались внешние аддоны (`MoreJS`, `GameStages`, `Recipe Stages`).

## Торги жителей и странствующего торговца

```lua
-- Добавить пользовательскую сделку оружейнику 3-го уровня
luacore.gameplay.add_villager_trade({
    profession = "minecraft:weaponsmith",
    level = 3,
    cost = "16x minecraft:emerald",
    cost2 = "minecraft:diamond",        -- опциональный второй предмет оплаты
    result = "my_pack:ruby_blade",
    max_uses = 4,
    xp = 15,
    price_multiplier = 0.05,
})

-- Очистить ванильные торги для профессии
luacore.gameplay.clear_villager_trades("minecraft:cleric")

-- Добавить предложение странствующему торговцу (rare = true для слота редкой сделки)
luacore.gameplay.add_wandering_trade({
    rare = true,
    cost = "8x minecraft:emerald",
    result = "my_pack:crystal_berry",
    max_uses = 6,
})
```

## Зельеварение, компост, топливо и взаимодействия с блоками

```lua
-- Пользовательский рецепт зельеварения
luacore.gameplay.add_brewing("minecraft:awkward", "my_pack:crystal_berry", "minecraft:regeneration")

-- Компостируемые предметы и теги (3-й аргумент = флаг ИИ жителя-фермера из MC 1.21!)
luacore.gameplay.add_compostable("my_pack:crystal_berry", 0.85, true)
luacore.gameplay.add_compostable("#minecraft:leaves", 0.45, false)
luacore.gameplay.remove_compostable("minecraft:rotten_flesh")

-- Время горения топлива в печи (в тиках; уголь = 1600)
luacore.gameplay.set_fuel("minecraft:blaze_powder", 1200)

-- Обтёсывание топором и вспашка мотыгой
luacore.gameplay.add_strippable("minecraft:oak_log", "minecraft:stripped_oak_log")
luacore.gameplay.add_tillable("minecraft:coarse_dirt", "minecraft:farmland")
```

## Встроенные стадии прогрессии

Внешний мод GameStages больше не нужен! Стадии хранятся на каждого игрока, автоматически синхронизируются с клиентом и интегрированы в рецепты, правила лута и подсказки:

```lua
luacore.events.on("item.crafted", "minecraft:diamond_pickaxe", function(e)
    if e.player and not e.player:has_stage("diamond_age") then
        e.player:add_stage("diamond_age")
        e.player:tell("<aqua>Открыта стадия: <bold>Алмазная эра</bold>!</aqua>")
    end
end)

-- Реакция на изменение стадий
luacore.events.on("player.stage_added", "diamond_age", function(e)
    e.player:play_sound("minecraft:ui.toast.challenge_complete", 1.0, 1.0)
end)
```
