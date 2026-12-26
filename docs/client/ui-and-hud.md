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
    draw = "ingame",         -- "ingame" (default), "screen", or "always" (alias: `layer`)
    x = 14,
    y = -44,
    align_x = "left",
    align_y = "bottom",
    text = "<aqua><bold>Mana: 75 / 100</bold></aqua>\nLine 2 wraps cleanly!",
    scale = 0.9,             -- text/item/texture scale factor!
    word_wrap = true,        -- enables automatic wrapping
    max_width = 180,         -- wrap width in pixels
    shadow = true,
})

-- Clear all synced HUD overlays
-- player:hud_clear()
```

Client scripts can also call `luacore.hud.set(id, spec)`, `luacore.hud.remove(id)`, and `luacore.hud.clear()`. Both `w`/`width`, `h`/`height`, and `draw`/`layer` are accepted interchangeably across `luacore.hud`, `luacore.menus`, and `luacore.screens`!

## 2. Zero-Restart Interactive Container Menus (`luacore.menus`)

Define full interactive GUIs — both machine containers AND non-inventory Almanac/Codex screens (`player_inventory = false` automatically hides the vanilla `Inventory` header!) — with `slots`, live server-synced `bars` (`energy`, `fluid`, or custom `be.data` keys), `buttons`, `panels`, scaled/word-wrapped `labels`, and `click_zones`:

> **Static vs Dynamic Per-Player Text in Menus:**
> - `labels` and `panels` declared inside `luacore.menus.register(...)` are static layout elements shared by the menu definition (while `bars` sync live per-BlockEntity `energy`, `fluid`, or `data_key` values automatically!).
> - For **dynamic per-player text** (e.g. flipping pages/chapters in a Codex or showing live LP/mana stats inside an open menu), either pair your menu with `player:hud_set(id, { type = "text", draw = "screen", ... })` (cleared in `on_close` via `player:hud_clear()`), **or** build a client-side standalone screen with `luacore.screens.register(...)`!
> - Both `w`/`width` and `h`/`height` are accepted interchangeably on the menu root, `panels`, `buttons`, `bars`, and `click_zones`.

```lua
luacore.menus.register("my_pack:almanac_menu", {
    title = "<gold>Almanac of Veins</gold>",
    width = 240,                -- alias: w
    height = 166,               -- alias: h
    -- background = "my_pack:textures/gui/almanac.png", -- optional custom texture!
    show_title = true,          -- set false to hide the default top-left title
    player_inventory = false,   -- automatically hides the vanilla `Inventory` title!
    -- show_inventory_title = false, -- explicit override when player_inventory = true
    panels = {
        { id = "card", x = 10, y = 22, w = 220, h = 110, color = "#CC10131C", border_color = "#FF4F7CFF" },
    },
    labels = {
        { id = "chapter", x = 18, y = 28, text = "<gold><bold>Chapter I</bold></gold>\nLong lore text wraps automatically inside max_width!", scale = 0.9, max_width = 204, word_wrap = true },
    },
    click_zones = {
        { id = "tab_lore", x = 10, y = 138, w = 60, h = 18, hover_color = "#33FFFFFF", tooltip = "<aqua>Open Lore Tab</aqua>" },
    },
    buttons = {
        { id = "next_page", x = 176, y = 138, w = 54, h = 18, label = "Next >" },
    },
    on_open = function(ctx) end,
    on_close = function(ctx) end,
    on_slot_changed = function(ctx) end,
    on_button = function(ctx)
        -- Fires for BOTH `buttons` and `click_zones` (`ctx.is_zone == true` for zones!)
        if ctx.button_id == "next_page" or ctx.button_id == "tab_lore" then
            ctx.player:actionbar("<gold>Clicked: " .. ctx.button_id .. "</gold>")
        end
    end,
})
```

## 3. Custom Client Keybinds (`luacore.keybinds`)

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

## 4. Optional GuideME Virtual Books (`luacore.guides.register`)

When **GuideME** is installed, register complete localized Markdown guidebooks directly from Lua (zero external files needed, inert when GuideME is absent!):

- **Where to call:** `client_scripts/` *(recommended — refreshes immediately on `F3 + T` / resource reload!)*, or `content/` / `server_scripts/` (writes to LuaCore's virtual resource pack).
- **Nested page paths:** Keys in `pages` and `locales.<lang>` support subdirectories (e.g. `["chapters/act1"] = "# Act I..."`, automatically normalized to `.md`).
- **GuideME Markdown Components:** Full GuideME 1.21.1 Markdown syntax works inside page strings, including `<RecipeFor id="my_pack:ruby_blade" />`, `<ItemImage id="my_pack:ruby_blade" />`, `<GameScene>`, and relative links `[Next](chapters/act1.md)`.
- **Localized Book Title:** Pass `translate = "item.my_pack.guide_name"` (combined with `luacore.lang`) instead of static `name` to localize the GuideME book item name across languages.

```lua
luacore.guides.register("my_pack:guide", {
    name = "My Modpack Compendium",            -- or use `translate = "item.my_pack.guide"` for localized title
    model = "my_pack:item/almanac",            -- optional item model for the book
    tooltip = { "Complete LuaCore GuideME Book" },
    pages = {
        index = "# Welcome\n\nEverything is generated straight from Lua!\n\nSee [Act I](chapters/act1.md).",
        ["chapters/act1"] = "# Act I\n\n<RecipeFor id=\"my_pack:ruby_blade\" />",
    },
    locales = {
        ru_ru = {
            index = "# Добро пожаловать\n\nПолная поддержка UTF-8 и кириллицы!",
            ["chapters/act1"] = "# Акт I\n\n<RecipeFor id=\"my_pack:ruby_blade\" />",
        },
    },
})
```
