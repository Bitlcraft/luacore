# Блоки и BlockEntity (тики, инвентарь, энергия, жидкости)

Регистрируйте пользовательские блоки в `luacore/content/*.lua` с помощью `luacore.blocks.register(id, config)`.

LuaCore унифицирует имена всех свойств как для создания, так и для модификации (`hardness`, `resistance`, `friction`, `light` `0..15`, `requires_tool`), устраняя непоследовательность именования из KubeJS.

## Поддерживаемые типы блоков (`type`)

`"basic"` (по умолчанию), `"slab"`, `"stairs"`, `"fence"`, `"fence_gate"`, `"pressure_plate"`, `"wall"`, `"button"`, `"falling"`, `"crop"`, `"cardinal"`, `"detector"`.

## Полный пример блока с BlockEntity

```lua
luacore.blocks.register("my_pack:arcane_generator", {
    mode = "auto",               -- "auto", "dynamic" или "native"
    type = "basic",
    name = "<light_purple>Арканный генератор</light_purple>",
    hardness = 4.0,
    resistance = 8.0,
    unbreakable = false,
    requires_tool = true,
    sound = "metal",             -- stone, wood, metal, glass, wool, sand, gravel, grass, snow, amethyst, deepslate, slime, honey, sculk, crop, none
    map_color = "metal",
    light = 10,                  -- единое целое число 0..15!
    friction = 0.6,
    speed_factor = 1.0,
    jump_factor = 1.0,
    render_type = "solid",       -- solid, cutout, cutout_mipped, translucent
    opaque = true,
    no_collision = false,
    waterlogged = false,
    redstone_conductor = true,
    no_drops = false,
    no_item = false,
    random_tick = false,
    texture = "my_pack:block/arcane_generator",
    block_tags = { "#minecraft:mineable/pickaxe", "#minecraft:needs_iron_tool" },

    -- Опциональная составная форма VoxelShape (пиксельные координаты 0..16)
    -- boxes = { { 2, 0, 2, 14, 12, 14 } },

    -- Встроенный BlockEntity (заменяет BEJS и базовый PowerfulJS!)
    block_entity = {
        tick_interval = 20,        -- запускать коллбэк тика раз в секунду
        inventory_slots = 4,       -- постоянные слоты SimpleContainer
        energy_capacity = 50000,   -- встроенный буфер энергии FE
        energy_max_receive = 500,
        energy_max_extract = 500,
        fluid_capacity = 8000,     -- встроенный резервуар жидкости в mB
        menu = "my_pack:arcane_menu", -- автоматически открывает это меню без перезапуска по ПКМ!
    },

    -- Чётко разделённые серверные и клиентские тики (без риска забыть проверку стороны!)
    on_server_tick = function(ctx)
        -- ctx: { level, pos, block, be, tick }
        ctx.be:receive_energy(50)
        ctx.be.data.cycles = (ctx.be.data.cycles or 0) + 1
    end,

    on_right_click = function(ctx)
        -- Срабатывает, если к block_entity не привязано `menu`
        if not ctx.is_client then
            ctx.player:tell("Накоплено FE: " .. tostring(ctx.be.energy) .. " / " .. tostring(ctx.be.energy_capacity))
        end
    end,

    on_step_on = function(ctx)
        -- ctx: { level, pos, entity }
    end,

    on_random_tick = function(ctx)
        -- ctx: { level, pos, block }
    end,
})
```

### Хэндл BlockEntity (`ctx.be`)
- `be.id`, `be.data` (постоянная метатаблица `CompoundTag`!), `be.energy`, `be.energy_capacity`, `be.fluid_id`, `be.fluid_amount`, `be.fluid_capacity`
- `be:generate_energy(amount)` / `be:add_energy(amount)` (внутренняя генерация в обход `energy_max_receive`), `be:set_energy(amount)`, `be:receive_energy(amount)`, `be:extract_energy(amount)`, `be:push_energy(max_per_side?)`, `be:fill_fluid(fluid_id, mb)`, `be:drain_fluid(mb)`, `be:set_fluid(fluid_id, amount_mb)`, `be:get_item(slot0)`, `be:set_item(slot0, spec)`, `be:insert_item(spec)`, `be:extract_item(slot0, count?)`, `be:play_animation(clip_name, speed_or_opts?)`, `be:stop_animation()`, `be:mark_dirty()` (значение `be.data.fe_rate` автоматически отображается как `FE/t` в тултипе полосы энергии GUI!)

## Встроенные Base64 и Pixel-Art текстуры блоков (все стороны или по граням!)

Можно не создавать отдельные PNG-файлы! Передайте `texture_base64` или `texture_pixels` либо одной строкой (на все 6 граней), либо таблицей по сторонам (`top`, `bottom`, `side` или `up`, `down`, `north`, `south`, `east`, `west`) — LuaCore сам сгенерирует нужную модель (`cube_all`, `cube_bottom_top` или `cube`) и положит декодированный 32-bit RGBA PNG в виртуальный ресурспак:

```lua
luacore.blocks.register("my_pack:neon_crate", {
    name = "Неоновый ящик",
    hardness = 2.0,
    texture_base64 = {
        top    = "iVBORw0KGgoAAAANSUhEUgAA...",
        bottom = "iVBORw0KGgoAAAANSUhEUgAA...",
        side   = "iVBORw0KGgoAAAANSUhEUgAA...",
    },
})
```

