# 物品提示框、语言覆写、窗口定制与默认游戏选项

## 1. 声明式物品提示框（`luacore.tooltips`）

可在 `server_scripts/` 或 `client_scripts/` 中声明物品提示框（Tooltip），支持丰富的条件过滤（`shift`、`ctrl`、`alt`、`advanced`、`creative`、`stages`），并且原生支持 `#tag` 标签匹配！

```lua
-- 常驻显示的提示框
luacore.tooltips.add("minecraft:diamond", {
    "<aqua>按住 <yellow>Shift</yellow> 查看合成提示。</aqua>",
})

-- 带触发条件的提示框
luacore.tooltips.modify("#minecraft:swords", {
    when = { shift = true, stages = { starter = true } },
    add = {
        "<gray>可用于红宝石灌注！</gray>",
    },
})

-- 清空、按索引插入或按条件移除提示行
luacore.tooltips.modify("minecraft:stick", {
    clear = true,
    add = { "<gold>传说木棍</gold>" },
    -- insert_at = 1, insert = { "<gray>插入行</gray>" },
    -- remove_line = 2, remove_contains = "关键字", remove_exact = "精确匹配",
})

-- 动态 Lua 提示框回调（悬停时实时计算！）
luacore.tooltips.dynamic("my_pack:ruby_blade", function(ctx)
    ctx.add("<gray>剩余耐久：<gold>" .. tostring(ctx.item.max_damage - ctx.item.damage) .. "</gold></gray>")
    if ctx.shift then
        ctx.add("<red>命中目标后点燃 4 秒！</red>")
    end
end)
```

## 2. 完整语言覆写（`luacore.lang`）

不同于 KubeJS 的 `ClientEvents.lang`（无法覆写已存在翻译的键），`luacore.lang` 可以干净地覆写**新建与已有**的全部原版或模组翻译键：

```lua
-- luacore/client_scripts/lang.lua
luacore.lang.set("en_us", "item.minecraft.stick", "Trusty Wooden Rod")

luacore.lang.set_all("ru_ru", {
    ["item.my_pack.ruby_blade"] = "Рубиновый Клинок Пламени",
    ["block.my_pack.ruby_infuser"] = "Рубиновый Инфузер",
})
```

## 3. 窗口标题与安全窗口图标（`luacore/config/client.json`）

编辑 `luacore/config/client.json`：

```json
{
  "windowTitle": "我的史诗整合包 — 由 LuaCore 驱动",
  "windowIcon": "packicon.png",
  "applyDefaultOptionsOnce": true
}
```

将 `packicon.png`（64×64、128×128 或 256×256）放入 `luacore/config/packicon.png`。
- **安全的 RGBA 自动转换：** 不同于 KubeJS（遇到 24 位 RGB 格式的 `packicon.png` 会导致 JVM 崩溃），LuaCore 会自动且安全地将**任意**色彩深度的 PNG 转换为 32 位 RGBA！

## 4. 首次启动默认游戏选项（`luacore/config/defaultoptions.txt`）

将任意标准 Minecraft `options.txt` 配置项写入 `luacore/config/defaultoptions.txt`：

```text
autoJump:false
advancedItemTooltips:true
maxFps:120
```

LuaCore 仅会在**首次启动时合并一次**这些设置（通过 `luacore/local/.defaultoptions_applied` 追踪状态），因此后续整合包更新绝不会覆盖玩家的个人偏好设置。
