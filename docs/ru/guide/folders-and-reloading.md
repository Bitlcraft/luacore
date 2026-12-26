# Структура папок и перезагрузка (Модлоадер v2.0)

При первом запуске LuaCore создаёт чистую структуру **модлоадера** в `./luacore/` и главный конфиг совместимости **`./config/luacore.toml`**.

## Корневая структура

| Путь | Назначение |
|---|---|
| `config/luacore.toml` | **Главный конфиг LuaCore** (переключатели всех интеграций, миксинов, UI-кнопок, LAN-синхронизации и песочницы — все интеграции включены по умолчанию с подписями о возможных конфликтах с модами; редактируется и прямо из игры: **LuaCore Mods -> Настройки LuaCore**). |
| `luacore/mods/` | **Все LuaCore-моды** — сюда кладутся распакованные папки модов, архивы `.luamod` или `.zip`! |
| `luacore/config/` | Пер-модовые конфиги (`mods/<mod_id>.json`), `enabled_mods.json`, `luacore.classfilter.txt`, `defaultoptions.txt`, `packicon.png`. **Единственная папка (+ папка мира), доступная на запись для `luacore.io`/`luacore.json`.** |
| `luacore/exported/` | Упакованные из меню архивы `.luamod` и офлайн HTML-документация (`/luacore docs`). |
| `luacore/local/` | Локальные кэши (не распространяются в сборках). |
| `luacore/logs/` | Логи диагностики LuaCore. |

## Структура внутри каждого LuaCore-мода (`luacore/mods/<my_mod>/` или `.luamod`)

| Подпапка / файл | Назначение | Как перезагрузить |
|---|---|---|
| `luacore.mod.lua` | **Каноничный Lua-манифест** (`id`, `name`, `version`, `authors`, `description`, `icon`, `prefer_native`, `dependencies`, `conflicts`, `config_schema`). | Кнопка **Hot-Reload модов** в `LuaCore Mods` или `/luacore reload mods`. |
| `icon.png` | Иконка мода в менеджере **LuaCore Mods** (или `icon_base64` / `icon_pixels`). | **Hot-Reload модов**. |
| `content/` | Определения **Auto-Promotion Dual-Engine** (предметы, блоки, сущности, жидкости, эффекты, меню, порталы, вкладки, тиры, слоты Curios). | `/luacore reload` активирует новый контент сразу через носители; перезапуск переводит в нативный реестр. |
| `startup_scripts/` | Ранние хуки запуска и патчи ванильных объектов. | Полный перезапуск игры. |
| `server_scripts/` | Рецепты, теги, лут, генерация, структуры, торги, зельеварение, команды, стадии, `luacore.api` и игровые события. | `/luacore reload` или `/reload`. |
| `client_scripts/` | Кастомизация экранов (`luacore.screens`), тултипы, HUD, тосты, переводы, кейбинды, кастомные звуки. | `/luacore reload client` или `F3 + T`. |
| `lib/` | Переиспользуемые Lua-модули для `require("module.name")` (работает и внутри `.luamod`/`.zip` архивов!). | Автоматически очищается при `/luacore reload`. |
| `assets/` | Виртуальный ресурспак (текстуры, 3D `.bbmodel`, звуки `.ogg`, книги GuideME). | `F3 + T`. |
| `data/` | Виртуальный датапак (кастомные JSON, измерения, структуры, теги Curios). | `/reload`. |

## Сводная таблица: где что регистрировать (v2.0)

| API / Пространство имён | Рекомендуемая папка | Примечание |
| :--- | :--- | :--- |
| Метаданные мода, `dependencies`, `conflicts`, `config_schema` | `luacore.mod.lua` | В корне папки мода или `.luamod`/`.zip` |
| `items`, `blocks`, `entities`, `fluids`, `effects`, `tool_tiers`, `armor_tiers`, `tabs`, `menus`, `portals`, `curios.register_slot`, `models`, `textures` | `content/` | Автопромоушен в Native при старте; горячая перезагрузка через носители |
| `luacore.sounds.register` | `content/` *(рекомендуется)* или `client_scripts/` | В `content/` дополнительно регистрируется нативный `SoundEvent` (нужно для `jukebox_song`) |
| `items.modify`, `blocks.modify`, ранний `startup.init` | `startup_scripts/` | Выполняется только при запуске игры |
| `recipes`, `tags`, `loot`, `worldgen`, `structures.register`, `gameplay`, `commands`, `data`, серверные события | `server_scripts/` | `/luacore reload` или `/reload`; структуры работают и на верхнем уровне, и в `server.generate_data` |
| `screens.*`, `client.*`, `tooltips`, `hud`, `lang`, `keybinds`, `recipe_viewer`, `guides.register` | `client_scripts/` | `/luacore reload client` или `F3 + T` (`guides.register` также работает в `content/` и `server_scripts/`) |
| `api`, `config`, `mods`, `registries`, `java`, `native.on`, `network` | Любая папка | Учитывают текущую сторону (`native.on` авто-отписывается при reload) |

## Детерминированный порядок загрузки

1. **Порядок модов**: топологическая сортировка по `dependencies` из `luacore.mod.lua` (базовые библиотеки всегда грузятся раньше аддонов).
2. **Порядок скриптов внутри мода**:
   - Более высокий `--@priority` выполняется первым (по умолчанию `0`).
   - Алфавитный порядок путей без учёта регистра (с нормализацией `/`) одинаково на Windows, Linux и macOS.

```lua
--@priority: 20
--@requires: create, farmersdelight
--@packmode: expert
--@ignored: false
```

## Переиспользуемые модули через `require()`

```lua
-- luacore/mods/my_pack/lib/utils/colors.lua
local M = {}
M.ACCENT = "<#4F7CFF>"
return M
```

```lua
-- luacore/mods/my_pack/server_scripts/welcome.lua
local colors = require("utils.colors")
luacore.events.on("player.logged_in", function(e)
    e.player:tell(colors.ACCENT .. "С возвращением!")
end)
```

## Автоперезагрузка при сохранении

Включите `auto_reload_on_save = true` в `config/luacore.toml`, чтобы LuaCore автоматически перезагружал `luacore/mods/` через 350 мс после сохранения любого `.lua`, `.json` или `.png` файла!

## Выбор модов мира, LAN-докачка и серверный синк

- При **создании мира** кнопка **LuaCore Mods...** сохраняет выбранный набор модов в `<world>/luacore_world_mods.json`.
- При открытии мира для сети (**Open to LAN**) или на сервере подключающемуся игроку приходит окно докачки недостающих `.luamod` прямо в `luacore/mods/` с проверкой SHA-256, суффиксом `_XXXXXX.luamod` при совпадении имени с другой версией и автоматической изоляцией лишних локальных модов клиента!
