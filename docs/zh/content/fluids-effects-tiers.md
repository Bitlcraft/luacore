# 流体、状态效果、等级、创造标签页与传送门

所有自定义内容类型都整洁地放在 `luacore/content/*.lua` 中，全程使用纯字符串 ID——**无需任何 `Java.loadClass` 样板代码**。

## 自定义流体（`luacore.fluids.register`）

```lua
luacore.fluids.register("my_pack:liquid_starlight", {
    preset = "thin",            -- "thin"（类水流体）或 "thick"（类岩浆流体）
    name = "液态星辉",
    tint = "#77CCFF",
    render_type = "translucent",
    light = 12,                 -- 0..15
    density = 900,
    temperature = 250,
    viscosity = 800,
    tick_rate = 5,
    can_swim = true,
    can_drown = false,
    can_extinguish = true,
    supports_boating = true,
    bucket_fill_sound = "minecraft:item.bucket.fill",
    bucket_empty_sound = "minecraft:item.bucket.empty",
    path_type = "water",        -- 清晰的字符串 ID（绝不使用魔法整数！）
    tags = { "#c:starlight" },
})
```

## 自定义状态效果（`luacore.effects.register`）

内置 `tick_interval`、**属性修改器（`attributes`）**、基于 `name` 的自动本地化（`effect.<ns>.<path>`）以及 **自动生成的 18×18 着色图标**（也支持 `icon`、`texture_base64`、`texture_pixels`，彻底告别紫黑缺失贴图！）：

```lua
luacore.effects.register("my_pack:radiance", {
    name = "圣光庇佑",
    category = "beneficial",    -- beneficial, harmful, neutral
    color = "#FFDD55",
    instant = false,
    tick_interval = 20,         -- 每秒触发一次
    attributes = {
        { attribute = "minecraft:generic.armor", amount = 4.0, operation = "add_value" },
    },
    on_tick = function(ctx)
        -- ctx: { entity, level, amplifier }
        if not ctx.level.is_client then
            ctx.entity:heal(1 + ctx.amplifier)
        end
    end,
})
```

## 自定义工具与盔甲等级

```lua
luacore.tool_tiers.register("my_pack:orichalcum", {
    durability = 2800,
    speed = 10.0,
    attack_damage = 4.5,
    enchantment_value = 18,
    incorrect_blocks_tag = "minecraft:incorrect_for_netherite_tool",
    repair_ingredient = "#c:ingots/orichalcum",
})

luacore.armor_tiers.register("my_pack:orichalcum", {
    durability_multiplier = 40,
    slot_protections = { 3, 6, 8, 3 }, -- { 靴子, 护腿, 胸甲, 头盔 }
    enchantment_value = 18,
    equip_sound = "minecraft:item.armor.equip_netherite",
    repair_ingredient = "#c:ingots/orichalcum",
    toughness = 3.0,
    knockback_resistance = 0.15,
})
```

## 自定义创造模式物品栏标签页（`luacore.tabs.register`）

```lua
luacore.tabs.register("my_pack:gear", {
    name = "我的整合包装备",
    icon = "my_pack:ruby_blade",
    items = {
        "my_pack:ruby_blade",
        "my_pack:crystal_berry",
        "my_pack:ruby_infuser",
    },
})
```

## 自定义传送门（`luacore.portals.register`）

```lua
luacore.portals.register("my_pack:sky_portal", {
    frame_block = "minecraft:glowstone",
    destination = "minecraft:the_end",
    return_dimension = "minecraft:overworld",
    ignition_item = "my_pack:ruby_blade",
    tint = "#55CCFF",
    flat = false,
    before_teleport = function(ctx)
        -- 可选的传送前钩子
    end,
})
```
