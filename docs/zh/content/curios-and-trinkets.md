# Curios API (NeoForge) 与 Trinkets (Fabric) — 3D 饰品集成

LuaCore 原生桥接 **Curios API (NeoForge 1.21.1)** 与 **Trinkets (Fabric 1.21.1)**，**零强依赖**（未安装时安全跳过）。只需编写**一份** Lua 脚本，即可在两大加载器下通用，且**同时支持服务端插件模式下的免重启热添加动态饰品**！

## 注册 3D 可穿戴饰品

在 `luacore.items.register(...)` 中直接添加 `curio = { ... }`（或别名 `trinket = { ... }`）：

```lua
-- 注册自定义或扩展现有 Curios / Trinkets 槽位（支持自动本地化与内联 icon_base64 / icon_pixels 图标！）
luacore.curios.register_slot("artifact", {
    name = "圣物",
    size = 2,
    order = 100,
    group = "chest",
    entities = { "minecraft:player" },
})
luacore.curios.register_slot("necklace", { size = 1 })

luacore.items.register("my_pack:ember_amulet", {
    type = "basic",
    name = "<gold><bold>余烬核心护符</bold></gold>",
    rarity = "epic",
    glow = true,
    model_3d = "my_pack:entity/ember_bolt.bbmodel",
    curio = {
        slot = "necklace",              -- 或 slots = { "necklace", "charm" }
        equip_from_use = true,
        tick_interval = 60,
        drop_rule = "keep",             -- "default" | "keep" | "destroy" | "always_drop"
        makes_piglins_neutral = true,
        fortune = 1,
        render_3d = true,
        attach_bone = "body",           -- "auto" | "head" | "body" | "right_arm" | "left_arm" | "right_leg" | "left_leg"
        offset = { 0.0, 0.22, -0.22 },
        scale = 0.42,
        attributes = {
            { attribute = "minecraft:generic.max_health", amount = 6.0, operation = "add_value" },
        },
        on_equip = function(ctx)
            if not ctx.is_client and ctx.player then
                ctx.player:actionbar("<gold>余烬护符已激活！</gold>")
            end
        end,
        on_tick = function(ctx)
            if not ctx.is_client and ctx.entity then
                ctx.entity:add_effect("minecraft:fire_resistance", 100, 0)
            end
        end,
    },
})
```

## 自动标签、数据包与动态验证器

- 原生物品自动生成 `#curios:<slot>` 与 `#trinkets:<group>/<slot>` 标签及玩家槽位数据包。
- 动态载体物品自动通过内置 `luacore:dynamic_curio` 验证器支持免重启穿戴，且支持 `player:has_curio(id)`、`player:count_curio(id)` 与 `player:get_curios(slot?)`（别名 `*_trinket(s)`）。
