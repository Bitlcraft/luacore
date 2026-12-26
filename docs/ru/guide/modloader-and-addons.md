# Модлоадер LuaCore, универсальные аддоны и авто-докачка по LAN (v2.0)

Начиная с **`2.0.0-alpha.1`**, LuaCore работает как полноценный **Lua-модлоадер** поверх **NeoForge 1.21.1** и **Fabric 1.21.1** — с отдельными модами в `luacore/mods/` (`.luamod` / `.zip` / папки), манифестом `luacore.mod.lua`, менеджером модов в главном меню, универсальным мостом к любым Java- и LuaCore-модам, кастомизацией экранов, главным конфигом `config/luacore.toml`, выбором модов при создании мира и авто-докачкой по LAN с проверкой SHA-256.

---

## 1. Формат LuaCore-модов (`luacore/mods/` + `luacore.mod.lua`)

Положите распакованную папку или архив `.luamod` / `.zip` в `./luacore/mods/`:

```text
luacore/
└── mods/
    ├── my_magic_mod/
    │   ├── luacore.mod.lua        # Каноничный Lua-манифест (возвращает таблицу)
    │   ├── icon.png               # Необязательная иконка PNG
    │   ├── content/               # Предметы, блоки, сущности, жидкости, эффекты, меню, порталы, звуки
    │   ├── startup_scripts/       # Скрипты раннего запуска
    │   ├── server_scripts/        # Рецепты, лут, генерация, структуры, события, API
    │   ├── client_scripts/        # Кастомизация меню, тултипы, HUD, переводы, звуки, GuideME
    │   ├── lib/                   # Модули для require()
    │   ├── assets/                # Текстуры, 3D-модели .bbmodel, звуки .ogg
    │   └── data/                  # Датапаки, измерения, jukebox_song, кастомные JSON
    └── create_brass_addon.luamod  # Упакованный ZIP-архив с той же структурой!
```

> Все LuaCore-моды хранятся строго внутри `./luacore/mods/` (распакованные папки, архивы `.luamod` или `.zip` с манифестом `luacore.mod.lua`).

### Полный каноничный манифест `luacore.mod.lua`

```lua
return {
    id = "brass_expansion",
    name = "Brass Expansion",
    version = "1.2.0",
    authors = { "Bitlcraft" },             -- строка или массив строк (алиас `author`)
    description = "Добавляет латунные механизмы и аддон к Create 6.0+ полностью на Lua.",
    icon = "icon.png",                     -- путь к PNG внутри мода; ИЛИ icon_base64 / icon_pixels + icon_palette:
    -- icon_base64 = "data:image/png;base64,iVBORw0KGgo...",
    -- icon_pixels = { "....", ".RR.", ".RR.", "...." },
    -- icon_palette = { ["."] = "transparent", ["R"] = "#FF3355" },
    homepage = "https://example.com",
    sources = "https://github.com/example/brass_expansion",
    license = "MIT",
    environment = "both",                  -- "both" (по умолчанию) | "client" | "server"
    prefer_native = true,                  -- boolean; показывает подсказку о перезапуске только если мод в Dynamic-режиме
    java_packages = { "com.simibubi.create." }, -- доп. пакеты для ClassFilter

    -- Зависимости: поддерживаются И словарь, И массив (и Java-моды, и другие LuaCore-моды!)
    -- Массив: { "sanguis_arcana", { id = "curios", version = ">=9.0.0", optional = true, reason = "Слоты" } }
    -- Словарь:
    dependencies = {
        create = ">=6.0.0",                -- semver: "*", ">=1.0.0", "^1.2", "~1.2.0", "1.0.0 - 2.0.0"
        curios = { version = ">=9.0.0", optional = true, reason = "Слоты амулетов" },
        my_core_lib = ">=1.0.0",
    },

    conflicts = { "incompatible_mod_id" },

    -- Автоматически генерирует GUI «Настроить» внутри LuaCore Mods!
    -- Поддерживаются И массив `{ { key = "...", ... } }`, И словарь `{ my_key = { ... } }`.
    -- Допустимые `type`: "boolean" ("bool"), "int" ("integer"), "float" ("double"/"number"), "string", "enum" (`options`), "color".
    config_schema = {
        { key = "enable_extra_recipes", type = "boolean", default = true, label = "Доп. рецепты", tooltip = "Добавляет рецепты пресса." },
        { key = "bonus_damage", type = "int", default = 4, min = 0, max = 50, label = "Бонусный урон", description = "Доп. урон меча." },
        { key = "multiplier", type = "float", default = 1.5, min = 0.1, max = 10.0, label = "Множитель скорости" },
        { key = "greeting", type = "string", default = "Привет!", label = "Приветствие" },
        { key = "tier", type = "enum", default = "normal", options = { "easy", "normal", "expert" }, label = "Сложность" },
    },
}
```

### Чтение и запись конфига мода (`luacore.config`)

Настройки автоматически сохраняются в `luacore/config/mods/<mod_id>.json`:

```lua
local dmg = luacore.config.get("brass_expansion", "bonus_damage")
luacore.config.set("brass_expansion", "bonus_damage", 8)
local all = luacore.config.all("brass_expansion")
-- Короткая форма при загрузке скрипта (берёт ID текущего мода):
local mult = luacore.config.get("multiplier")
```

- При отсутствии обязательной зависимости мод блокируется со статусом **`Нет зависимости`**, при входе на главный экран показывается неблокирующий **экран предупреждения** (и красный бейдж `(!)` на кнопке **LuaCore Mods**), игра не крашится.
- Моды сортируются топологически: базовые библиотеки всегда грузятся раньше аддонов.

---

## 2. Меню модлоадера (`LuaCore Mods`)

Кнопка **LuaCore Mods** на **главном экране** (и в меню паузы) открывает полноценный менеджер модов:
- Живой поиск по названию, ID, автору и статусу.
- Точные цветные статусы:
  - **Включён • Native** (весь `mode = "auto"`/`"native"` контент нативно зарегистрирован при запуске; явные `mode = "dynamic"` предметы не вызывают ложной пометки о перезапуске!)
  - **Включён • Dynamic (перезапуск)** (новый `auto`-контент активирован через Hot-Reload — работает сразу, при перезапуске станет Native)
  - **Включён • Активен**, **Выключен**, **Нет зависимости**, **Конфликт модов**, **Ошибка загрузки**, **Изолирован в этом мире**.
- 4 вкладки справа с внутренним перетаскиваемым скроллбаром и точной границей прокрутки: **Описание**, **Зависимости**, **Контент**, **Ошибки**.
- Кнопки: **Включить / Выключить**, **Настроить** (`config_schema`), **В `.luamod`** (в `luacore/exported/`), **Настройки LuaCore** (`config/luacore.toml`), **Папка модов**, **Hot-Reload модов**.

---

## 3. Универсальные аддоны для ЛЮБОГО мода

### 3.1. Минимальная связка двух LuaCore-модов (`base_mod` + `addon_mod`)

```lua
-- luacore/mods/magic_core/luacore.mod.lua
return { id = "magic_core", name = "Magic Core", version = "1.0.0" }

-- luacore/mods/magic_core/server_scripts/api.lua
luacore.api.export("magic_core", {
    cast_spell = function(player, spell_id)
        player:actionbar("<aqua>Заклинание: " .. spell_id .. "</aqua>")
        return true
    end,
})
```

```lua
-- luacore/mods/magic_create_addon/luacore.mod.lua
return {
    id = "magic_create_addon",
    name = "Magic Core: Create Addon",
    version = "1.0.0",
    dependencies = { magic_core = ">=1.0.0", create = { version = ">=6.0.0", optional = true } },
}

-- luacore/mods/magic_create_addon/server_scripts/addon.lua
local magic = luacore.api.get("magic_core")
if magic then
    luacore.events.on("item.right_clicked", "minecraft:blaze_rod", function(e)
        magic.cast_spell(e.player, "solar_flare")
    end)
end
```

- **Область видимости `luacore.api`:** единая общая Cobalt VM в рамках процесса (в одиночке `content/`, `server_scripts/` и `client_scripts/` видят одну и ту же шину; на выделенном сервере клиент и сервер — разные JVM). При `/luacore reload` таблица `luacore.api` **не очищается** — повторный `export(name, tbl)` аккуратно обновляет значение. Методы: `.export(name, val)`, `.get(name)`, `.has(name)`, `.list()`.

### 3.2. Универсальный Java-мост (`luacore.java`)

```lua
-- Оборачивайте опциональные классы в pcall(): при отсутствии класса, блокировке ClassFilter или LAN-ограничении бросается LuaError!
local ok, Create = pcall(luacore.java.load_class, "com.simibubi.create.Create")
if ok and Create then print("Create ID:", Create.ID) end

-- Конструкторы: работают ОБА варианта — `Cls.new(...)` и `Cls(...)`!
local SB = luacore.java.load_class("java.lang.StringBuilder")
local sb = SB.new("Hello ")   -- или SB("Hello ")
sb:append("LuaCore!")         -- методы экземпляра работают и через `:`, и через `.`

-- Динамическая реализация Java-интерфейса:
local pred = luacore.java.proxy("java.util.function.Predicate", {
    test = function(x) return x ~= nil end,
})
local arr = luacore.java.array("java.lang.String", { "a", "b" })
local is_cs = luacore.java.is_instance(sb, "java.lang.CharSequence")
local cls_name = luacore.java.type_of(sb)
local tbl = luacore.java.to_lua(arr)
```

- **Политика `ClassFilter` по умолчанию:** разрешены `net.minecraft.*`, `com.mojang.*`, `com.luacore.api.*`, `net.neoforged.neoforge.*`, `net.neoforged.fml.event.*`, `net.fabricmc.fabric.api.*`, `java.util.function.*`, `Optional`, `UUID`, `ArrayList`, `HashMap`, `HashSet`, `Math`, `String`, `StringBuilder`; пакеты сторонних модов разрешены при `auto_allow_loaded_mod_packages = true` в `config/luacore.toml` (по умолчанию `true`) или через `java_packages` / `luacore.classfilter.txt`. Системные классы JVM (`Runtime`, `Process`, `ClassLoader`, `System`, `java.io.*`, `java.nio.file.*`, `java.net.*`, `java.lang.reflect.*`, `sun.*`, `asm.*`) жёстко заблокированы. Для LAN-модов мост отключён по умолчанию (`allow_java_bridge_for_remote_mods = false`).

### 3.3. Реестры, DataComponents, Capabilities и проверка модов

```lua
-- Реестры (BuiltInRegistries + динамические датапак-реестры)
local regs = luacore.registries.list()
if luacore.registries.contains("minecraft:item", "create:brass_ingot") then
    local keys = luacore.registries.keys("minecraft:enchantment")
    local raw = luacore.registries.get("minecraft:item", "create:brass_ingot")
end

-- Любые DataComponents MC 1.21.1 через Codec + NbtOps
local comp = stack:get_component("minecraft:custom_data")
stack:set_component("minecraft:max_stack_size", 16)
local has = stack:has_component("minecraft:enchantments")
stack:remove_component("minecraft:custom_name")
local names = stack:list_components()

-- Кросс-лоадерные Capabilities (`level:get_capability(pos, kind, side?)` и `block:get_capability(kind, side?)`)
-- Допустимые `side`: "up"/"top", "down"/"bottom", "north", "south", "east", "west", nil
local energy = level:get_capability(pos, "energy", "up") -- :get_stored(), :get_capacity(), :can_receive(), :can_extract(), :insert(amt, sim?), :extract(amt, sim?)
local fluid = level:get_capability(pos, "fluid", "north") -- :get_tanks(), :get_capacity(tank?), :get_fluid(tank?), :fill(id, mb, sim?), :drain(mb, sim?)
local inv = level:get_capability(pos, "item", "down")     -- :get_slots(), :get_stack(slot0), :insert(slot0, spec, sim?), :extract(slot0, amt?, sim?)

-- Единый список Java- и LuaCore-модов
if luacore.mods.is_loaded("create") then print(luacore.mods.version("create")) end
local luaMods = luacore.mods.list("luacore") -- "all" | "java" | "luacore"
```

---

## 4. Кастомизация экранов (`luacore.screens`), `luacore.client` и звуки (`luacore.sounds`)

- **Алиасы экранов в `on_init(pattern, fn)` / `on_render(pattern, fn)`:** `"title"` / `"main_menu"`, `"pause"`, `"create_world"`, `"*"`, либо имя Java-класса экрана (подстрока без учёта регистра).
- **Методы `screen` в `on_init`:** `.name`, `.class_name`, `.title`, `.width`, `.height`, `:add_button(spec)`, `:add_label(spec)`, `:add_image(spec)`, `:widgets()`, `:hide_widget(m)`, `:remove_widget(m)`, `:move_widget(m, x, y, w?)`, `:set_widget_text(m, txt)`.
- **Хелперы отрисовки в `on_render(ctx)`:** `ctx.draw_rect`, `ctx.draw_gradient`, `ctx.draw_text`, `ctx.draw_centered_text`, `ctx.draw_texture`, `ctx.draw_item`.
- **Виджеты в `luacore.screens.register(id, spec)`:** `"button"`, `"input"` (`"textbox"`), `"label"` (`"text"`), `"image"` (`"texture"`), `"item"`. Поля `ctx`: `.id`, `.width`, `.height`, `.panel_x/y/width/height`, `.mouse_x/y`, `.params`, `.get_input(id)`, `.set_input(id, val)`, `.close()`. Поддерживает `on_open`, `on_render`, `on_key`, `on_close`. `luacore.screens.open(id, params?)` работает и в главном меню, и в мире (встроенные ID: `"luacore:mods"`, `"luacore:settings"`).
- **`luacore.client`:**
  - `luacore.client.toast({ title, subtitle?, description?, icon?, duration? })` (или `toast(title, subtitle?, icon?)`; `duration` по умолчанию `4500` мс; с сервера вызывайте через `player:send_data` → `luacore.network.on`).
  - `luacore.client.open_mods_screen()`.
- **Кастомные звуки `luacore.sounds.register(id, spec)`:**
  - Параметры: `sounds` (или `sound`), `subtitle`, `stream = true` (для длинных пластинок `.ogg`!), `volume`, `pitch`.
  - **Рекомендуется регистрировать в `content/`**: тогда LuaCore регистрирует нативный `SoundEvent` при запуске — работают и `data/<ns>/jukebox_song/*.json` со строковым `"sound_event": "ns:track"`, и `/playsound`, и `abilities[].sound`, и `projectile.hit_sound`! Вызов из `client_scripts/` тоже работает динамически для `play_sound` (а для `jukebox_song` без нативного `SoundEvent` можно использовать inline `{ "sound_id": "ns:track" }`).

---

## 5. Выбор модов мира, LAN-докачка и `config/luacore.toml`

1. На экране **Создать новый мир** кнопка **LuaCore Mods...** сохраняет моды мира в `<world>/luacore_world_mods.json`.
2. При **Open to LAN** или на сервере игрокам приходит модальное окно докачки с проверкой SHA-256, суффиксом `_XXXXXX.luamod` при совпадении имени с другой версией и автоматической изоляцией лишних локальных модов клиента.
3. Главный конфиг **`config/luacore.toml`** (и GUI **Настройки LuaCore**) содержит переключатели всех интеграций и подсказки по конфликтам с модами (FancyMenu, REI/EMI, Accessories, Iris/OptiFine, GeckoLib и др.).

---

## 6. Миграция с LuaCore 1.0-alpha на 2.0

1. Перенесите скрипты и ассеты в `luacore/mods/<my_mod>/` и добавьте `luacore.mod.lua` (устаревшая плоская корневая папка `./luacore/` удалена в v2.0).
2. Перейдите с `luacore/config/common.json` на `config/luacore.toml`, а настройки самого мода вынесите в `config_schema` + `luacore.config.get(mod_id, key)`.
3. Портал `before_teleport`: возврат `false` или `ctx:cancel()` **отменяет** телепорт (`true`/`nil` — разрешает).
4. `player.data`, `level.data`, `server.data` и стадии теперь автоматически сохраняются через `SavedData`.
5. Используйте `player:has_item` / `count_item` / `remove_item`, `player:has_curio`, `stack:get_component` / `set_component` вместо ручных циклов по слотам.
6. Перенесите `luacore.sounds.register(...)` для пластинок (`jukebox_song`) в `content/` для нативной регистрации `SoundEvent`.
