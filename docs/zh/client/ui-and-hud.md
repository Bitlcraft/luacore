# HUD 叠加层（Painter v2）、动态容器菜单与按键绑定

KubeJS 在 1.21 后移除了 Painter API，且核心从未内置交互式容器菜单或按键绑定。**LuaCore 原生内置了这全部三项能力——并且 100% 支持零重启热重载！**

## 1. HUD 叠加层 — Painter v2（`luacore.hud` 与 `player:hud_set`）

从**服务端**渲染保留模式（Retained-mode）HUD 控件（通过 LuaCore 网络通道自动同步到客户端！），或直接在 `client_scripts/` 中绘制：

```lua
-- 服务端同步的 HUD 控件（例如在 player.logged_in 或 Boss 战期间）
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
    progress = 0.75,         -- 0.0 到 1.0
})

player:hud_set("mana_label", {
    type = "text",
    draw = "ingame",         -- "ingame" / "screen" / "always"（别名 `layer`）
    x = 14,
    y = -44,
    align_x = "left",
    align_y = "bottom",
    text = "<aqua><bold>魔力值: 75 / 100</bold></aqua>\n支持自动换行与缩放！",
    scale = 0.9,
    word_wrap = true,
    max_width = 180,
    shadow = true,
})

-- 清除所有服务端同步的 HUD 叠加层
-- player:hud_clear()
```

客户端脚本也可以直接调用 `luacore.hud.set(id, spec)`、`luacore.hud.remove(id)` 以及 `luacore.hud.clear()`。字段同时兼容 `w`/`width`、`h`/`height` 与 `draw`/`layer`。

## 2. 零重启交互式容器菜单与自定义界面（`luacore.menus`）

不仅支持机械容器（槽位、实时同步的 `energy`/`fluid`/`data_key` 进度条），也支持无背包栏的典籍/手册界面（设置 `player_inventory = false` 会**自动隐藏**原版 `Inventory` 标题！），并内置 `show_title`、`panels`、`labels`（支持 `scale` 与 `word_wrap`）和 `click_zones`。注意：`labels` 为静态布局文本，如需按玩家实时翻页/更新动态文本，请配合 `player:hud_set(..., { draw = "screen" })` 或改用客户端独立界面 `luacore.screens.register(...)`；`w`/`width` 与 `h`/`height` 在菜单、HUD 与界面中完全互通：

```lua
luacore.menus.register("my_pack:almanac_menu", {
    title = "<gold>秘术典籍</gold>",
    width = 240,
    height = 166,
    show_title = true,
    player_inventory = false,   -- 自动隐藏原版 Inventory 标题！
    panels = {
        { id = "card", x = 10, y = 22, w = 220, h = 110, color = "#CC10131C", border_color = "#FF4F7CFF" },
    },
    labels = {
        { id = "chapter", x = 18, y = 28, text = "<gold><bold>第一章</bold></gold>\n长段中文文本会自动按 max_width 换行！", scale = 0.9, max_width = 204, word_wrap = true },
    },
    click_zones = {
        { id = "tab_lore", x = 10, y = 138, w = 60, h = 18, hover_color = "#33FFFFFF", tooltip = "<aqua>打开章节</aqua>" },
    },
    buttons = {
        { id = "next_page", x = 176, y = 138, w = 54, h = 18, label = "下一页" },
    },
    on_button = function(ctx)
        ctx.player:actionbar("<gold>点击: " .. ctx.button_id .. "</gold>")
    end,
})
```

## 3. 自定义客户端按键绑定（`luacore.keybinds`）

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

## 4. 可选 GuideME 虚拟手册（`luacore.guides.register`）

安装 **GuideME** 时，可直接从 Lua 生成多语言 Markdown 指南手册（推荐放在 `client_scripts/`，也支持 `content/` 与 `server_scripts/`；支持子目录页面如 `["chapters/act1"]`、`<RecipeFor id="..."/>` 与 `translate` 本地化标题；未安装 GuideME 时安全静默跳过）：

```lua
luacore.guides.register("my_pack:guide", {
    name = "整合包百科手册",
    model = "my_pack:item/almanac",
    tooltip = { "由 LuaCore 自动生成的 GuideME 手册" },
    pages = {
        index = "# Welcome\n\nGenerated directly from LuaCore!",
    },
    locales = {
        zh_cn = {
            index = "# 欢迎使用\n\n完整支持 UTF-8 中文内容！",
        },
    },
})
```
