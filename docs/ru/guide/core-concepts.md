# Основные концепции

## Строковый и табличный DSL для ItemStack

Везде, где LuaCore ожидает стек предметов (рецепты, лут, `player:give`, торговля), можно передать либо краткую строку, либо декларативную таблицу:

```lua
-- Строковый DSL (пространство имён minecraft: необязательно)
"apple"
"minecraft:diamond_sword"
"3x minecraft:stick"
"my_pack:ruby_blade" -- работает и для нативных, и для динамических предметов без перезапуска!

-- Табличный DSL (с Data Components 1.21!)
player:give({
    id = "minecraft:diamond_sword",
    count = 1,
    name = "<gold><bold>Экскалибур</bold></gold>",
    lore = {
        "<gray>Выкован в древнем пламени</gray>",
        "<aqua>Привязан к владельцу</aqua>",
    },
    damage = 10,
    data = { tier = 3, owner = "Arthur" },
})
```

### Свойства и методы ItemStack

| Член | Тип | Описание |
|---|---|---|
| `stack.id` | `string` | Логический ID (`"my_pack:ruby_blade"`, даже если предмет работает на Dynamic Carrier) |
| `stack.raw_id` | `string` | Фактический ID в реестре Minecraft |
| `stack.mod` | `string` | Пространство имён (`"minecraft"`, `"my_pack"`) |
| `stack.count` | `integer` | Изменяемый размер стека (`stack.count = 16`) |
| `stack.damage` / `stack.max_damage` | `integer` | Текущий урон / максимальная прочность |
| `stack.is_dynamic` | `boolean` | `true`, если предмет сейчас работает через Dynamic Carrier без перезапуска |
| `stack.tags` | `string[]` | Список тегов предмета в формате `"#namespace:path"` |
| `stack.data` | `CompoundTag` | Живой прокси компонента `custom_data` |
| `stack:has_tag(tag)` | `boolean` | Проверяет наличие тега предмета (`"#c:ingots/iron"` или `"c:ingots/iron"`) |
| `stack:with_count(n)` | `ItemStack` | Возвращает копию с количеством `n` |
| `stack:shrink(n)` / `stack:grow(n)` | `ItemStack` | Изменяет размер стека на месте |
| `stack:with_name(text)` / `stack:with_lore(lines)` | `ItemStack` | Возвращает копию с кастомным именем/описанием |
| `stack:has_enchantment(id)` | `boolean` | Проверяет наличие зачарования с указанным ID |
| `stack:to_lua_spec()` | `string` | Форматирует готовый для вставки Lua-литерал |

## DSL ингредиентов

Единообразно поддерживается в рецептах, луте, подсказках и фильтрах:

| Синтаксис | Значение |
|---|---|
| `"-"` | Пустой ингредиент (ничему не соответствует) |
| `"*"` | Маска (подходит любой предмет, кроме воздуха) |
| `"minecraft:iron_ingot"` | Один конкретный ID предмета |
| `"#c:ingots/iron"` | Тег предметов (обёртка `Ingredient.of(...)` больше никогда не нужна!) |
| `"@create"` | Любой предмет из указанного пространства имён мода |
| `"/.*_sword$/"` | Проверка ID предмета по регулярному выражению |
| `{ "minecraft:coal", "minecraft:charcoal" }` | Объединение массивом (подходит любой из элементов) |

## Постоянные данные (`player.data`, `level.data`, `server.data`, `be.data`)

LuaCore предоставляет доступ к постоянному хранилищу Minecraft `CompoundTag` через удобную индексацию метатаблиц Lua — **возвращая эргономичный доступ к свойствам в MC 1.21.1**!

```lua
luacore.events.on("player.logged_in", function(e)
    local d = e.player.data
    if not d.starter_received then
        d.starter_received = true
        d.login_count = 1
        d.tags = { "vip", "beta" }
    else
        d.login_count = (d.login_count or 0) + 1
    end
end)
```

### Явные типизированные конструкторы NBT (`luacore.nbt`)

Нужны точные NBT-примитивы или массивы без проблем с перегрузками JVM? Используйте `luacore.nbt`:

```lua
player.data.small_flag = luacore.nbt.byte(1)
player.data.big_timestamp = luacore.nbt.long(1700000000000)
player.data.scores = luacore.nbt.int_array({ 10, 20, 30 })
player.data.owner_uuid = luacore.nbt.uuid("123e4567-e89b-12d3-a456-426614174000")
```

## Единый формат текста и мини-теги

Любое сообщение, отображаемое имя, подсказка, текст HUD и заголовок меню принимают **мини-теги** ИЛИ структурированные Lua-таблицы:

```lua
-- Мини-теги
player:tell("<gold><bold>Квест выполнен!</bold></gold> <#55FF55>+500 XP")

-- Расширенная таблица с действиями при наведении и клике
player:tell({
    text = "[Нажмите для лечения]",
    color = "aqua",
    bold = true,
    hover = "<gray>Мгновенно выполняет /heal</gray>",
    click_command = "/heal",
})
```

## Кросс-загрузчиковые единицы жидкостей (`luacore.fluid_amounts`)

NeoForge использует **1000 mB на ведро**, тогда как Fabric — **81 000 дроплетов на ведро**. Используйте `luacore.fluid_amounts`, чтобы ваши скрипты работали одинаково на обоих загрузчиках:

```lua
local one_bucket = luacore.fluid_amounts.BUCKET       -- 1000 (NeoForge) / 81000 (Fabric)
local one_ingot  = luacore.fluid_amounts.INGOT        -- 90 / 9000
local custom     = luacore.fluid_amounts.from_mb(250) -- 250 / 20250
```

## Изолированный файловый ввод-вывод и JSON (`luacore.io` / `luacore.json`)

Скрипты могут безопасно сохранять собственные конфиги и данные внутри `luacore/config/` (обход путей через `..` и символические ссылки за пределы песочницы заблокированы):

```lua
luacore.json.write("my_pack/balance.json", { boss_hp = 500, hard_mode = true })
local cfg = luacore.json.read("my_pack/balance.json")
console.info("Загружено HP босса:", cfg.boss_hp)
```

## Константы времени и хелперы ID

- Глобальные константы времени *(в **миллисекундах**, НЕ в игровых тиках! Для `server:schedule_ticks(ticks, fn)` используйте **20 тиков = 1 секунда**)*: `TICK` (`50` мс), `SECOND` (`1000` мс), `MINUTE` (`60000` мс), `HOUR` (`3600000` мс).
- Хелперы ID (на 100% безопасны относительно `Locale.ROOT`): `luacore.id.normalize("apple")` → `"minecraft:apple"`, `luacore.id.namespace(id)`, `luacore.id.path(id)`.
