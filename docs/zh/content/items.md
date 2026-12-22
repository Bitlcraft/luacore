# 物品、工具、盔甲、食物与音乐唱片

在 `luacore/content/*.lua` 中使用 `luacore.items.register(id, config)` 注册自定义物品。

## 支持的物品类型（`type`）

- `"basic"`（默认）
- 工具：`"sword"`、`"pickaxe"`、`"axe"`、`"shovel"`、`"hoe"`、`"shears"`
- 盔甲：`"helmet"`、`"chestplate"`、`"leggings"`、`"boots"`
- 特殊类型：`"bow"`、`"music_disc"`

## 完整配置参考

```lua
luacore.items.register("my_pack:solar_blade", {
    mode = "auto",              -- "auto"（默认）、"dynamic" 或 "native"
    type = "sword",             -- 物品类型预设
    name = "<gold><bold>烈阳圣剑</bold></gold>",
    max_stack_size = 1,         -- 1..99（当 durability > 0 时自动强制为 1）
    durability = 2500,          -- 最大耐久度
    rarity = "epic",            -- "common", "uncommon", "rare", "epic"
    glow = true,                -- 附魔光效
    fire_resistant = true,      -- 免疫岩浆与火焰烧毁
    burn_time = 0,              -- 熔炉燃烧时间（刻，例如 1600 = 煤炭）
    tier = "diamond",           -- 工具/盔甲等级 ID
    attack_damage = 9.0,
    attack_speed = -2.2,
    texture = "my_pack:item/solar_blade", -- 可选；默认为 <ns>:item/<path>
    parent_model = "minecraft:item/handheld",
    tags = { "#minecraft:swords" },
    tooltips = {
        "<gray>将日光引导化为炽炎。</gray>",
    },
    tab = "luacore:main",
    use_animation = "block",    -- none, eat, drink, block, bow, spear, crossbow, spyglass
    use_duration = 40,          -- 使用持续时间（刻）

    -- 所有回调均支持在不重启 Minecraft 的情况下实时热重载！
    on_use = function(ctx)
        -- ctx: { level, player, item, hand, is_client }
        if not ctx.is_client then
            ctx.player:actionbar("<gold>正在为烈阳圣剑充能...</gold>")
        end
        return true
    end,
    on_finish_using = function(ctx)
        -- ctx: { level, entity, item }；可选返回替换后的物品 spec
        ctx.entity:heal(4)
    end,
    on_hurt_enemy = function(ctx)
        -- ctx: { item, target, attacker, level }
        ctx.target:set_on_fire(6)
    end,
    on_mine_block = function(ctx)
        -- ctx: { item, level, block, entity }
    end,
})
```

## 自定义食物示例

```lua
luacore.items.register("my_pack:mana_apple", {
    name = "<aqua>魔力苹果</aqua>",
    max_stack_size = 16,
    glow = true,
    food = {
        nutrition = 6,
        saturation = 0.8,
        always_edible = true,
        fast = true,
        meat = false,
    },
    on_finish_using = function(ctx)
        if not ctx.level.is_client then
            ctx.entity:heal(6)
        end
    end,
})
```

## 自动生成模型与内联贴图（Base64 PNG 与像素画！）

LuaCore 提供**三种**物品图标定义方式，甚至支持**完全无外部 PNG 文件的单文件脚本**：

1. **标准 PNG 文件：** 将 PNG 放入 `luacore/assets/<namespace>/textures/item/<path>.png`（LuaCore 自动生成物品模型 JSON）。
2. **内联 Base64 PNG（`texture_base64`）：** 直接将 PNG 嵌入 Lua 脚本（支持纯 Base64 或 `data:image/png;base64,...`，支持多行 `[[...]]`，并自动安全转为 32 位 RGBA！）。可在游戏内运行 `/luacore encode_texture <路径>` 一键将任意 PNG 转为 Base64！
   ```lua
   luacore.items.register("my_pack:magic_coin", {
       name = "<gold>魔法硬币</gold>",
       texture_base64 = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAA...",
   })
   ```
3. **内联像素画（`texture_pixels`）：** 直接在 Lua 中通过十六进制调色板（`#RRGGBB`、`#AARRGGBB` 或 `"transparent"`）绘制清晰的 16×16（或任意尺寸）像素贴图：
   ```lua
   luacore.items.register("my_pack:ruby_gem", {
       name = "<red>红宝石</red>",
       texture_pixels = {
           palette = { ["."] = "transparent", ["R"] = "#E61C42", ["L"] = "#FF778E", ["D"] = "#8F0E26" },
           rows = {
               "......RR......",
               ".....RLLR.....",
               "....RLLLLR....",
               "...RLLRRLLR...",
               "...RLLRRRRD...",
               "....RRRRRD....",
               ".....RRRD.....",
               "......DD......",
           },
       },
   })
   ```

你也可以通过独立 API 在任意位置注册虚拟贴图（适用于模型、HUD 或 GUI）：
- `luacore.textures.from_base64("my_pack:item/custom_icon", base64_string)`
- `luacore.textures.from_pixels("my_pack:gui/panel", { palette = {...}, rows = {...} })`

