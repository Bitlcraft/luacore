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
    x = 14,
    y = -44,
    align_x = "left",
    align_y = "bottom",
    text = "<aqua><bold>Мана: 75 / 100</bold></aqua>",
    shadow = true,
})

-- Очистить все синхронизированные HUD-оверлеи
-- player:hud_clear()
```

Клиентские скрипты также могут вызывать `luacore.hud.set(id, spec)`, `luacore.hud.remove(id)` и `luacore.hud.clear()`.

## 2. Интерактивные меню-контейнеры без перезапуска (`luacore.menus`)

Описывайте полноценные интерактивные GUI со слотами входа/выхода, живыми полосами энергии/жидкости/прогресса и кликабельными кнопками — а затем открывайте их через `player:open_menu(menu_id)` или привязывайте `menu = "..."` к `block_entity`!

```lua
luacore.menus.register("my_pack:alloy_menu", {
    title = "Арканная плавильня сплавов",
    width = 176,
    height = 166,
    player_inventory = true,
    slots = {
        { index = 0, x = 38, y = 35, kind = "input" },
        { index = 1, x = 58, y = 35, kind = "input" },
        { index = 2, x = 120, y = 35, kind = "output" },
    },
    bars = {
        { id = "energy", kind = "energy", x = 12, y = 18, w = 12, h = 52, color = "#FF4455" },
        { id = "progress", kind = "progress", x = 82, y = 39, w = 30, h = 8, color = "#44FF88", data_key = "progress", max_value = 100 },
    },
    buttons = {
        { id = "smelt", x = 76, y = 56, w = 44, h = 16, label = "Создать" },
    },
    on_button = function(ctx)
        if ctx.button_id == "smelt" then
            ctx.player:actionbar("<gold>Запущена плавка!</gold>")
        end
    end,
})
```

## 3. Пользовательские горячие клавиши клиента (`luacore.keybinds`)

```lua
-- luacore/client_scripts/keys.lua
luacore.keybinds.register("my_pack:open_Codex", {
    category = "key.categories.luacore",
    key = 75, -- GLFW_KEY_K
    on_press = function(ctx)
        luacore.network.send_to_server("my_pack:open_codex", {})
    end,
})
```
