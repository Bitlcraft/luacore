# Жидкости, эффекты, тиры, творческие вкладки и порталы

Все пользовательские типы контента аккуратно описываются в `luacore/content/*.lua` с помощью обычных строковых ID — **никакого шаблонного кода `Java.loadClass`**.

## Пользовательские жидкости (`luacore.fluids.register`)

```lua
luacore.fluids.register("my_pack:liquid_starlight", {
    preset = "thin",            -- "thin" (как вода) или "thick" (как лава)
    name = "Жидкий звёздный свет",
    tint = "#77CCFF",
    render_type = "translucent",
    light = 12,                 -- 0..15
    density = 900,
    temperature = 250,
    viscosity = 800,
    tick_rate = 5,
    can_swim = true,
    can_drown = false,
    can_extinguish = true,
    supports_boating = true,
    bucket_fill_sound = "minecraft:item.bucket.fill",
    bucket_empty_sound = "minecraft:item.bucket.empty",
    path_type = "water",        -- понятный строковый ID (никаких сырых чисел!)
    tags = { "#c:starlight" },
})
```

## Пользовательские эффекты мобов (`luacore.effects.register`)

Включает встроенный `tick_interval`, **модификаторы атрибутов (`attributes`)**, автолокализацию `effect.<ns>.<path>` из `name` и **автоматическую генерацию тонированной иконки 18×18** (или кастомные `icon`, `texture_base64`, `texture_pixels` — никаких чёрно-розовых квадратов!):

```lua
luacore.effects.register("my_pack:radiance", {
    name = "Сияние",
    category = "beneficial",    -- beneficial, harmful, neutral
    color = "#FFDD55",
    instant = false,
    tick_interval = 20,         -- срабатывает раз в секунду
    -- Опционально: icon = "...", texture_base64 = "...", texture_pixels = { ... }
    attributes = {
        { attribute = "minecraft:generic.armor", amount = 4.0, operation = "add_value" },
    },
    on_tick = function(ctx)
        -- ctx: { entity, level, amplifier }
        if not ctx.level.is_client then
            ctx.entity:heal(1 + ctx.amplifier)
        end
    end,
})
```

## Пользовательские тиры инструментов и брони

```lua
luacore.tool_tiers.register("my_pack:orichalcum", {
    durability = 2800,
    speed = 10.0,
    attack_damage = 4.5,
    enchantment_value = 18,
    incorrect_blocks_tag = "minecraft:incorrect_for_netherite_tool",
    repair_ingredient = "#c:ingots/orichalcum",
})

luacore.armor_tiers.register("my_pack:orichalcum", {
    durability_multiplier = 40,
    slot_protections = { 3, 6, 8, 3 }, -- { ботинки, поножи, нагрудник, шлем }
    enchantment_value = 18,
    equip_sound = "minecraft:item.armor.equip_netherite",
    repair_ingredient = "#c:ingots/orichalcum",
    toughness = 3.0,
    knockback_resistance = 0.15,
})
```

## Пользовательские творческие вкладки (`luacore.tabs.register`)

```lua
luacore.tabs.register("my_pack:gear", {
    name = "Снаряжение модпака",
    icon = "my_pack:ruby_blade",
    items = {
        "my_pack:ruby_blade",
        "my_pack:crystal_berry",
        "my_pack:ruby_infuser",
    },
})
```

## Пользовательские порталы (`luacore.portals.register`)

```lua
luacore.portals.register("my_pack:sky_portal", {
    frame_block = "minecraft:glowstone",
    destination = "minecraft:the_end",
    return_dimension = "minecraft:overworld",
    ignition_item = "my_pack:ruby_blade",
    tint = "#55CCFF",
    flat = false,
    before_teleport = function(ctx)
        -- необязательный хук
    end,
})
```
