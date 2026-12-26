# HUD-оверлеи (Painter v2), динамические меню-контейнеры и горячие клавиши

KubeJS удалил свой Painter API после 1.21 и никогда не включал интерактивные меню-контейнеры или горячие клавиши в ядро. **LuaCore поставляет все три возможности нативно — со 100% горячей перезагрузкой без перезапуска!**

## 1. HUD-оверлеи — Painter v2 (`luacore.hud` и `player:hud_set`)

Отображайте виджеты HUD в режиме удержания состояния (retained-mode) с **сервера** (автосинхронизация по сети LuaCore!) или напрямую из `client_scripts/`:

```lua
-- Синхронизируемые с сервера виджеты HUD (например, в player.logged_in или во время боя с боссом)
player:hud_set("mana_bg", {
    type = "rect",           -- rect, gradient, bar, text, item
    x = 10,
    y = -32,
    w = 120,
    h = 12,
    align_x = "left",        -- left, center, right
    align_y = "bottom",      -- top, center, bottom
    color = "#CC11141C",
})

player:hud_set("mana_bar", {
    type = "bar",
    x = 10,
    y = -32,
    w = 120,
    h = 12,
    align_x = "left",
    align_y = "bottom",
    color = "#FF4F7CFF",
    progress = 0.75,         -- от 0.0 до 1.0
})

player:hud_set("mana_label", {
    type = "text",
    draw = "ingame",         -- "ingame" (по умолчанию), "screen" или "always" (алиас: `layer`)
    x = 14,
    y = -44,
    align_x = "left",
    align_y = "bottom",
    text = "<aqua><bold>Мана: 75 / 100</bold></aqua>\nПоддерживаются переносы строк и scale!",
    scale = 0.9,
    word_wrap = true,
    max_width = 180,
    shadow = true,
})

-- Очистить все синхронизированные HUD-оверлеи
-- player:hud_clear()
```

Клиентские скрипты также могут вызывать `luacore.hud.set(id, spec)`, `luacore.hud.remove(id)` и `luacore.hud.clear()`. Поддерживаются алиасы `w`/`width`, `h`/`height` и `draw`/`layer`.

## 2. Интерактивные меню-контейнеры и экраны без перезапуска (`luacore.menus`)

Поддерживаются как контейнеры механизмов со слотами/полосами энергии, так и чистые неинвентарные экраны вроде Альманахов/Кодексов (`player_inventory = false` **автоматически скрывает** ванильный заголовок `Inventory`!), плюс `show_title`, `panels`, `labels` (с `scale` и `word_wrap`) и `click_zones`.

> **Статический и динамический текст в меню:** `labels` и `panels` задаются статически в описании меню (при этом `bars` синхронизируются с сервера в реальном времени по `energy`, `fluid` или `data_key`). Для динамического текста под конкретного игрока (например, смена страниц в Альманахе) комбинируйте меню с `player:hud_set(id, { type = "text", draw = "screen", ... })` (очищайте в `on_close`) либо используйте клиентский экран `luacore.screens.register(...)`. Во всех меню, HUD и экранах `w`/`width` и `h`/`height` взаимозаменяемы!

```lua
luacore.menus.register("my_pack:almanac_menu", {
    title = "<gold>Альманах Жилы</gold>",
    width = 240,                -- алиас: w
    height = 166,               -- алиас: h
    show_title = true,          -- false скрывает стандартный заголовок
    player_inventory = false,   -- автоматически скрывает заголовок `Inventory`!
    panels = {
        { id = "card", x = 10, y = 22, w = 220, h = 110, color = "#CC10131C", border_color = "#FF4F7CFF" },
    },
    labels = {
        { id = "chapter", x = 18, y = 28, text = "<gold><bold>Глава I</bold></gold>\nДлинный русский текст сам переносится по ширине max_width!", scale = 0.9, max_width = 204, word_wrap = true },
    },
    click_zones = {
        { id = "tab_lore", x = 10, y = 138, w = 60, h = 18, hover_color = "#33FFFFFF", tooltip = "<aqua>Открыть главу</aqua>" },
    },
    buttons = {
        { id = "next_page", x = 176, y = 138, w = 54, h = 18, label = "Далее >" },
    },
    on_button = function(ctx)
        -- Срабатывает и на `buttons`, и на `click_zones` (`ctx.is_zone == true` для зон!)
        ctx.player:actionbar("<gold>Нажато: " .. ctx.button_id .. "</gold>")
    end,
})
```

## 3. Пользовательские горячие клавиши клиента (`luacore.keybinds`)

```lua
-- luacore/client_scripts/keys.lua
luacore.keybinds.register("my_pack:open_codex", {
    category = "key.categories.luacore",
    key = 75, -- GLFW_KEY_K
    on_press = function(ctx)
        luacore.network.send_to_server("my_pack:open_codex", {})
    end,
})
```

## 4. Опциональные книги GuideME (`luacore.guides.register`)

Если установлен мод **GuideME**, генерируйте многоязычные Markdown-книги прямо из Lua (без внешних файлов; безопасно игнорируется, если GuideME не установлен). Вызывайте в `client_scripts/` *(рекомендуется — обновляется по `F3 + T`)*, либо в `content/` / `server_scripts/`. Поддерживаются вложенные пути страниц (`["chapters/act1"]`), теги GuideME (`<RecipeFor id="..."/>`, `<ItemImage id="..."/>`) и локализуемое название книги через `translate = "item.my_pack.guide"`:

```lua
luacore.guides.register("my_pack:guide", {
    name = "Справочник модпака",
    model = "my_pack:item/almanac",
    tooltip = { "Книга GuideME, сгенерированная из LuaCore" },
    pages = {
        index = "# Welcome\n\nGenerated directly from LuaCore!",
    },
    locales = {
        ru_ru = {
            index = "# Добро пожаловать\n\nПолная поддержка UTF-8 и кириллицы!",
        },
    },
})
```
