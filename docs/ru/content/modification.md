# Модификация существующего ванильного и модового контента

Размещайте модификации в `luacore/startup_scripts/` (или `luacore/content/`). LuaCore использует **точно такие же унифицированные имена полей**, как и при регистрации нового контента.

## Модификация предметов (`luacore.items.modify`)

```lua
-- Сделать эндер-жемчуг стакающимся до 64 и огнестойким
luacore.items.modify("minecraft:ender_pearl", {
    max_stack_size = 64,
    fire_resistant = true,
})

-- Увеличить прочность и редкость алмазной кирки
luacore.items.modify("minecraft:diamond_pickaxe", {
    durability = 3000,
    rarity = "epic",
})

-- Превратить алмаз в съедобную закуску
luacore.items.modify("minecraft:diamond", {
    food = {
        nutrition = 4,
        saturation = 0.5,
        always_edible = true,
        fast = true,
    },
})
```

## Модификация блоков (`luacore.blocks.modify`)

```lua
-- Ускорить добычу обсидиана и добавить ему мягкое свечение
luacore.blocks.modify("minecraft:obsidian", {
    hardness = 12.0,
    resistance = 1200.0,
    light = 5,
    requires_tool = true,
})

-- Сделать синий лёд сверхскользким
luacore.blocks.modify("minecraft:blue_ice", {
    friction = 0.995,
})
```

## Изменение отображаемых названий модов

```lua
-- luacore/startup_scripts/branding.lua
luacore.platform.set_mod_name("luacore", "Мой кастомный модпак")
luacore.platform.set_mod_name("minecraft", "Vanilla Reborn")
```
