# HUD Overlays (Painter v2), Dynamic Container Menus & Keybinds

KubeJS removed its Painter API after 1.21 and never shipped interactive Container Menus or Keybinds in core. **LuaCore ships all three natively — with 100% zero-restart hot reload!**

## 1. HUD Overlays — Painter v2 (`luacore.hud` & `player:hud_set`)

Render retained-mode HUD widgets from the **server** (auto-synced over LuaCore's network payload!) or directly from `client_scripts/`:

```lua
-- Server-synced HUD widgets (e.g., inside player.logged_in or boss fight)
player:hud_set("mana_bg", {
    type = "rect",           -- rect, gradient, bar, text, item, texture (or image)
    layer = "ingame",        -- "ingame" (default) or "screen" (renders on top of open GUIs!)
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
    progress = 0.75,         -- 0.0 to 1.0
})

player:hud_set("mana_label", {
    type = "text",
    x = 14,
    y = -44,
    align_x = "left",
    align_y = "bottom",
    text = "<aqua><bold>Mana: 75 / 100</bold></aqua>",
    shadow = true,
})

-- Clear all synced HUD overlays
-- player:hud_clear()
```

Client scripts can also call `luacore.hud.set(id, spec)`, `luacore.hud.remove(id)`, and `luacore.hud.clear()`.

## 2. Zero-Restart Interactive Container Menus (`luacore.menus`)

Define full interactive GUIs with input/output slots, live energy/fluid/progress bars, and clickable buttons — then open them with `player:open_menu(menu_id)` or bind `menu = "..."` on a `block_entity`!

```lua
luacore.menus.register("my_pack:alloy_menu", {
    title = "Arcane Alloy Smelter",
    width = 176,
    height = 166,
    -- background = "my_pack:textures/gui/alloy_smelter.png", -- optional custom texture!
    player_inventory = true,
    slots = {
        { index = 0, x = 38, y = 35, kind = "input", filter = "#c:ingots" },
        { index = 1, x = 58, y = 35, kind = "input" },
        { index = 2, x = 120, y = 35, kind = "output" },
    },
    bars = {
        { id = "energy", kind = "energy", x = 12, y = 18, w = 12, h = 52, color = "#FF4455" },
        { id = "progress", kind = "progress", x = 82, y = 39, w = 30, h = 8, color = "#44FF88", data_key = "progress", max_value = 100 },
    },
    buttons = {
        { id = "smelt", x = 76, y = 56, w = 44, h = 16, label = "Craft" },
    },
    on_open = function(ctx) end,
    on_close = function(ctx) end,
    on_slot_changed = function(ctx) end,
    on_button = function(ctx)
        if ctx.button_id == "smelt" then
            ctx.player:actionbar("<gold>Smelting triggered!</gold>")
        end
    end,
})
```

## 3. Custom Client Keybinds (`luacore.keybinds`)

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
