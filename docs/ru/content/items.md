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

## Автогенерация моделей и встроенные текстуры (Base64 PNG и Pixel Art!)

В LuaCore есть **три** способа задать иконку предмета — вплоть до **полностью автономных однофайловых скриптов без папки PNG**:

1. **Обычный PNG-файл:** положите PNG в `luacore/assets/<namespace>/textures/item/<path>.png` (JSON модели сгенерируется автоматически).
2. **Встроенный Base64 PNG (`texture_base64`):** вставьте любой PNG прямо в скрипт (чистый Base64 или `data:image/png;base64,...`, поддерживаются многострочные `[[...]]` и безопасная автоконвертация в 32-bit RGBA!). Команда `/luacore encode_texture <путь>` в игре превращает любой PNG в кликабельный Base64 за 1 клик!
   ```lua
   luacore.items.register("my_pack:magic_coin", {
       name = "<gold>Магическая монета</gold>",
       texture_base64 = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAA...",
   })
   ```
3. **Встроенный Pixel Art (`texture_pixels`):** рисуйте чёткие 16×16 (или любого размера) иконки прямо в Lua через палитру цветов (`#RRGGBB`, `#AARRGGBB` или `"transparent"`):
   ```lua
   luacore.items.register("my_pack:ruby_gem", {
       name = "<red>Рубин</red>",
       texture_pixels = {
           palette = { ["."] = "transparent", ["R"] = "#E61C42", ["L"] = "#FF778E", ["D"] = "#8F0E26" },
           rows = {
               "......RR......",
               ".....RLLR.....",
               "....RLLLLR....",
               "...RLLRRLLR...",
               "...RLLRRRRD...",
               "....RRRRRD....",
               ".....RRRD.....",
               "......DD......",
           },
       },
   })
   ```

Также можно регистрировать любые виртуальные текстуры отдельно (для моделей, HUD и GUI):
- `luacore.textures.from_base64("my_pack:item/custom_icon", base64_string)`
- `luacore.textures.from_pixels("my_pack:gui/panel", { palette = {...}, rows = {...} })`

