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
    │   ├── content/               # Предметы, блоки, сущности, жидкости, эффекты, меню, порталы
    │   ├── startup_scripts/       # Скрипты раннего запуска
    │   ├── server_scripts/        # Рецепты, лут, генерация, структуры, события, API
    │   ├── client_scripts/        # Кастомизация меню, тултипы, HUD, переводы, звуки
    │   ├── lib/                   # Модули для require()
    │   ├── assets/                # Текстуры, 3D-модели .bbmodel, звуки .ogg
    │   └── data/                  # Датапаки, измерения, кастомные JSON
    └── create_brass_addon.luamod  # Упакованный ZIP-архив с той же структурой!
```

> Старая плоская структура прямо в `./luacore/` продолжает полностью работать как встроенный мод **LuaCore Root Workspace** (`__workspace__`), который можно отключить в `config/luacore.toml`.

### Манифест `luacore.mod.lua`

```lua
return {
    id = "brass_expansion",
    name = "Brass Expansion",
    version = "1.2.0",
    authors = { "Bitlcraft" },
    description = "Добавляет латунные механизмы и аддон к Create 6.0+ полностью на Lua.",
    icon = "icon.png",          -- или icon_base64 / icon_pixels + icon_palette
    license = "MIT",
    environment = "both",       -- "both" | "client" | "server"
    prefer_native = true,       -- подсказывает игроку перезапустить игру для полной Native-инициализации

    -- Обязательные и опциональные зависимости (поддерживаются И Java-моды, И другие LuaCore-моды!)
    dependencies = {
        create = ">=6.0.0",
        curios = { version = ">=9.0.0", optional = true, reason = "Слоты амулетов" },
        my_core_lib = ">=1.0.0"
    },

    conflicts = { "incompatible_mod_id" },

    -- Автоматически генерирует экран настроек «Настроить» прямо в меню LuaCore Mods!
    config_schema = {
        { key = "enable_extra_recipes", type = "boolean", default = true, label = "Доп. рецепты", tooltip = "Добавляет рецепты пресса." },
        { key = "bonus_damage", type = "int", default = 4, min = 0, max = 50, label = "Бонусный урон" },
        { key = "multiplier", type = "float", default = 1.5, min = 0.1, max = 10.0, label = "Множитель скорости" },
        { key = "tier", type = "enum", default = "normal", options = { "easy", "normal", "expert" }, label = "Сложность" }
    }
}
```

- При отсутствии обязательной зависимости мод автоматически блокируется со статусом **`Нет зависимости`**, при входе на главный экран показывается неблокирующий **экран предупреждения** (и красный бейдж `(!)` на кнопке **LuaCore Mods**), игра при этом не крашится.
- Моды сортируются топологически: базовые библиотеки всегда грузятся раньше аддонов.
- Настройки сохраняются в `luacore/config/mods/<mod_id>.json` и доступны из скриптов через `luacore.config.get(mod_id, key)` / `luacore.config.set(mod_id, key, val)`.

---

## 2. Меню модлоадера (`LuaCore Mods`)

Кнопка **LuaCore Mods** на **главном экране** (и в меню паузы) открывает полноценный менеджер модов:
- Живой поиск по названию, ID, автору и статусу.
- Точные цветные статусы: **Включён • Native**, **Включён • Dynamic (перезапуск)**, **Включён • Активен**, **Выключен**, **Нет зависимости**, **Конфликт модов**, **Ошибка загрузки**, **Изолирован в этом мире**.
- 4 вкладки справа: **Описание**, **Зависимости**, **Контент**, **Ошибки**.
- Кнопки: **Включить / Выключить**, **Настроить** (для модов с `config_schema`), **Упаковать в `.luamod`** (в `luacore/exported/`), **Настройки LuaCore** (`config/luacore.toml`), **Папка модов**, **Hot-Reload модов**.

---

## 3. Универсальные аддоны для ЛЮБОГО мода

```lua
-- 1. Безопасный Java-мост к любым установленным модам (Create, Mekanism, Botania, Ars Nouveau...)
-- Системные классы JVM (Runtime, Process, io, ClassLoader) жёстко заблокированы; для скачанных по LAN модов мост отключён по умолчанию.
local Create = luacore.java.load_class("com.simibubi.create.Create")
print("Create mod ID:", Create.ID)

-- Реализация любого Java-интерфейса на Lua:
local pred = luacore.java.proxy("java.util.function.Predicate", {
    test = function(x) return x ~= nil end
})

-- 2. Универсальный доступ ко ВСЕМ реестрам игры и сторонних модов
if luacore.registries.contains("minecraft:item", "create:brass_ingot") then
    local keys = luacore.registries.keys("minecraft:enchantment")
end

-- 3. Чтение/запись ЛЮБЫХ DataComponents MC 1.21.1 любых модов (Codec + NbtOps)
local comp = stack:get_component("minecraft:custom_data")
stack:set_component("minecraft:max_stack_size", 16)
local names = stack:list_components()

-- 4. Кросс-лоадерные Capabilities (energy / item / fluid или любой сторонний ID capability)
local energy = level:get_capability(pos, "energy", "up")
if energy then
    local stored = energy:get_stored()
    energy:insert(500, false)
end

-- 5. Межмодовый Lua-API (аддоны для других LuaCore-модов)
luacore.api.export("magic_core", { cast = function(p, id) return true end })
local magic = luacore.api.get("magic_core")

-- 6. Список и версии всех модов (Java + LuaCore)
if luacore.mods.is_loaded("create") then
    print("Версия Create:", luacore.mods.version("create"))
end
```

---

## 4. Кастомизация меню (`luacore.screens`), тосты и звуки

```lua
-- Брендинг главного меню (client_scripts/)
luacore.screens.set_title_branding({
    lines = { "<gold><bold>Моя сборка v2.0</bold></gold>", "<gray>На базе LuaCore Modloader</gray>" },
    splash = "<aqua>100% на Lua!</aqua>",
    hide_realms = true
})

-- Изменение любого экрана Minecraft (title, pause, create_world, имя класса или "*")
luacore.screens.on_init("title", function(screen)
    screen:add_button({
        x = 10, y = 40, w = 120, h = 20,
        text = "<gold>Открыть меню</gold>",
        on_click = function() luacore.screens.open("my_mod:guide") end
    })
end)

-- Полностью свой GUI-экран + тост-уведомление
luacore.screens.register("my_mod:guide", {
    title = "<gold>Справочник</gold>",
    width = 300, height = 180,
    widgets = {
        { type = "label", x = 150, y = 36, centered = true, text = "Добро пожаловать!" },
        { type = "button", x = 90, y = 80, w = 120, h = 20, text = "<green>Уведомление</green>",
          on_click = function(ctx)
              luacore.client.toast({ title = "<gold>Готово!</gold>", subtitle = "Тост из Lua", icon = "minecraft:emerald" })
              ctx.close()
          end }
    }
})

-- Регистрация кастомного звука (.ogg из assets/<ns>/sounds/) без перезапуска!
luacore.sounds.register("my_mod:gong", { sounds = { "my_mod:gong" }, subtitle = "Звучит гонг" })
```

---

## 5. Выбор модов мира и авто-докачка по LAN (SHA-256 + изоляция)

1. На экране **Создать новый мир** нажмите кнопку **LuaCore Mods...** — выберите нужные моды именно для этого мира (сохраняется в `<world>/luacore_world_mods.json`, с живой проверкой зависимостей; глобально выключенные моды активируются для этого мира мгновенно через Dual-Engine).
2. Когда мир открыт для сети (**Open to LAN**) или запущен на сервере, подключающемуся второму игроку приходит список обязательных модов мира с их SHA-256:
   - Если каких-то модов не хватает или версии отличаются — открывается модальный экран **«Требуются LuaCore-моды мира»** с авторами, размерами и прогресс-баром загрузки.
   - Скачанные `.luamod` сохраняются прямо в `luacore/mods/` (чтобы при `prefer_native = true` они были готовы к полной Native-инициализации).
   - **Защита от перезаписи**: если у второго игрока уже стоит другая версия или другой мод с тем же именем/ID (другой SHA-256), скачанный от хоста файл автоматически сохраняется с 6-символьным суффиксом (например `my_mod_2DC7lf.luamod`)!
   - **Жёсткая изоляция лишних модов**: личные контент-моды второго игрока, которых нет в мире хоста, временно изолируются на время сессии и автоматически возвращаются после отключения.

---

## 6. Главный конфиг совместимости (`config/luacore.toml`)

В основной папке `config/luacore.toml` (а также через кнопку **Настройки LuaCore** в меню модов) находятся все переключатели интеграций, миксинов, UI-кнопок, сетевой синхронизации и лимитов VM. По умолчанию все интеграции включены (`true`, кроме `allow_java_bridge_for_remote_mods = false`), а у каждого пункта есть подробное описание, за что он отвечает и при конфликте с какими модами (FancyMenu, PackMenu, ModMenu, REI/EMI, Accessories, Iris/OptiFine, GeckoLib, FastWorkbench и др.) его лучше отключить.
