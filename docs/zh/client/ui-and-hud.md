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
    x = 14,
    y = -44,
    align_x = "left",
    align_y = "bottom",
    text = "<aqua><bold>魔力值: 75 / 100</bold></aqua>",
    shadow = true,
})

-- 清除所有服务端同步的 HUD 叠加层
-- player:hud_clear()
```

客户端脚本也可以直接调用 `luacore.hud.set(id, spec)`、`luacore.hud.remove(id)` 以及 `luacore.hud.clear()`。

## 2. 零重启交互式容器菜单（`luacore.menus`）

定义包含输入/输出槽位、实时能量/流体/进度条以及可点击按钮的完整交互式 GUI——随后只需调用 `player:open_menu(menu_id)` 或在 `block_entity` 上绑定 `menu = "..."` 即可打开！

```lua
luacore.menus.register("my_pack:alloy_menu", {
    title = "奥术合金熔炉",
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
        { id = "smelt", x = 76, y = 56, w = 44, h = 16, label = "冶炼" },
    },
    on_button = function(ctx)
        if ctx.button_id == "smelt" then
            ctx.player:actionbar("<gold>已启动冶炼！</gold>")
        end
    end,
})
```

## 3. 自定义客户端按键绑定（`luacore.keybinds`）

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
