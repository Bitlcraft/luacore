# Предметы, инструменты, броня, еда и пластинки

Регистрируйте пользовательские предметы в `luacore/content/*.lua` с помощью `luacore.items.register(id, config)`.

## Поддерживаемые типы предметов (`type`)

- `"basic"` (по умолчанию)
- Инструменты: `"sword"`, `"pickaxe"`, `"axe"`, `"shovel"`, `"hoe"`, `"shears"`
- Броня: `"helmet"`, `"chestplate"`, `"leggings"`, `"boots"`
- Особые: `"bow"`, `"music_disc"`

## Полный справочник конфигурации

```lua
luacore.items.register("my_pack:solar_blade", {
    mode = "auto",              -- "auto" (по умолчанию), "dynamic" или "native"
    type = "sword",             -- пресет типа предмета
    name = "<gold><bold>Солнечный клинок</bold></gold>",
    max_stack_size = 1,         -- 1..99 (принудительно ставится 1, если durability > 0)
    durability = 2500,          -- максимальная прочность
    rarity = "epic",            -- "common", "uncommon", "rare", "epic"
    glow = true,                -- свечение зачарования
    fire_resistant = true,      -- не сгорает в лаве и огне
    burn_time = 0,              -- время горения в печи в тиках (например, 1600 = уголь)
    tier = "diamond",           -- ID тира инструмента/брони
    attack_damage = 9.0,
    attack_speed = -2.2,
    texture = "my_pack:item/solar_blade", -- необязательно; по умолчанию <ns>:item/<path>
    parent_model = "minecraft:item/handheld",
    tags = { "#minecraft:swords" },
    tooltips = {
        "<gray>Обращает дневной свет в пламя.</gray>",
    },
    tab = "luacore:main",
    use_animation = "block",    -- none, eat, drink, block, bow, spear, crossbow, spyglass
    use_duration = 40,          -- в тиках

    -- ВСЕ коллбэки горячо перезагружаются без перезапуска Minecraft!
    on_use = function(ctx)
        -- ctx: { level, player, item, hand, is_client }
        if not ctx.is_client then
            ctx.player:actionbar("<gold>Зарядка Солнечного клинка...</gold>")
        end
        return true
    end,
    on_finish_using = function(ctx)
        -- ctx: { level, entity, item }; опционально верните спецификацию предмета-замены
        ctx.entity:heal(4)
    end,
    on_hurt_enemy = function(ctx)
        -- ctx: { item, target, attacker, level }
        ctx.target:set_on_fire(6)
    end,
    on_mine_block = function(ctx)
        -- ctx: { item, level, block, entity }
    end,
})
```

## Пример пользовательской еды

```lua
luacore.items.register("my_pack:mana_apple", {
    name = "<aqua>Мана-яблоко</aqua>",
    max_stack_size = 16,
    glow = true,
    food = {
        nutrition = 6,
        saturation = 0.8,
        always_edible = true,
        fast = true,
        meat = false,
    },
    on_finish_using = function(ctx)
        if not ctx.level.is_client then
            ctx.entity:heal(6)
        end
    end,
})
```

## Автогенерация моделей и текстур

LuaCore автоматически генерирует JSON модели предмета внутри своего виртуального ресурспака, указывая на `luacore/assets/<namespace>/textures/item/<path>.png`. Просто положите туда ваш PNG — и всё готово! При необходимости легко переопределить `parent_model` или `texture` прямо в таблице.
