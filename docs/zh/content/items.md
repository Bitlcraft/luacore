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

## 自动生成模型与材质

LuaCore 会自动在虚拟资源包中生成物品模型 JSON，并指向 `luacore/assets/<namespace>/textures/item/<path>.png`。你只需将 PNG 贴图放入对应路径即可——或者在配置表中直接通过 `parent_model` / `texture` 覆写！
