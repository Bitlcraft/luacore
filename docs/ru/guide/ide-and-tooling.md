# Настройка IDE и встроенное автодополнение LuaLS

В отличие от KubeJS (где приходится устанавливать сторонний аддон `ProbeJS`), **LuaCore поставляется со встроенной генерацией стабов типов для IDE и офлайн HTML-документацией прямо из коробки.**

## Настройка VS Code / Neovim / Zed / IntelliJ (за 60 секунд)

1. Установите расширение **Lua (`sumneko.lua` / LuaLS)** в VS Code (или включите `lua_ls` в Neovim/Zed).
2. Зайдите в мир Minecraft и выполните:
   ```
   /luacore dump
   ```
3. Откройте папку `luacore/` в VS Code.

![Автодополнение LuaCore в VS Code через LuaLS](/showcase/showcase_ide.png)

LuaCore автоматически создаст:
- `luacore/.luarc.json` — предварительно настроенный файл с `runtime.version = "Lua 5.2"`, путями поиска модулей (`lib/?.lua` и `mods/*/lib/?.lua`), глобальными переменными и библиотекой рабочего пространства `.luacore/types`!
- `luacore/.luacore/types/luacore_api.lua` — полные `---@meta` LuaCATS-определения для всех 34 пространств имён `luacore.*`, Spec-таблиц (`ItemRegisterSpec`, `BlockRegisterSpec`, `EntityRegisterSpec`, `MenuRegisterSpec`, `CurioItemSpec`, `HudWidgetSpec`), обёрток рантайма (`Player : Entity`, `BlockEntity`, `ItemStack`, `Level`, `Server`) и типизированных контекстов колбэков (`ctx.be`, `ctx.player`, `ctx.item`).
- `luacore/.luacore/types/luacore_events.lua` — литеральное объединение всех ID событий с метками стороны исполнения.
- `luacore/.luacore/types/alias_*.lua` — разбитые на чанки объединения строковых литералов для каждого активного реестра вашей сборки (`ItemId`, `BlockId`, `FluidId`, `EntityId`, `SoundId`, `MobEffectId`, `TagId`)!

::: tip Зачем нужны разбитые на части алиасы?
Крупные сборки на 400+ модов способны перегрузить TypeScript-серверы (`tsserver`). LuaCore аккуратно ограничивает и разбивает объединения литералов реестра на части, благодаря чему LuaLS остаётся мгновенным даже в огромных модпаках.
:::

## Однофайловая офлайн HTML-документация модпака

Хотите справочник с поиском, отражающий **ваш точный список установленных модов** (включая расширения от плагинов), без открытия редактора кода? Выполните:

```
/luacore docs
```

Команда создаст самодостаточный HTML-файл с тёмной темой по пути `luacore/exported/luacore-docs.html`, который открывается в любом браузере без интернета.

## Вотчдог и безопасная отладка

VM Cobalt в LuaCore подключает вотчдог по числу инструкций и времени выполнения (`max_instructions_per_call` и `max_millis_per_call` в `config/luacore.toml`):
- Случайные бесконечные циклы (`while true do end`) аккуратно прерываются с указанием точного `.lua`-файла и номера строки — **они никогда не подвесят и не уронят ваш сервер Minecraft**.
- Используйте `console.info(...)`, `console.warn(...)`, `console.error(...)` или `print(...)` для чистого вывода в лог.
