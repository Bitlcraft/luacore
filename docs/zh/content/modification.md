# 修改已有原版与模组内容

将内容修改脚本放入 `luacore/startup_scripts/`（或 `luacore/content/`）。LuaCore 在修改内容时使用与注册内容**完全一致的统一字段名**。

## 修改物品（`luacore.items.modify`）

```lua
-- 让末影珍珠可堆叠至 64 且免疫火焰烧毁
luacore.items.modify("minecraft:ender_pearl", {
    max_stack_size = 64,
    fire_resistant = true,
})

-- 提升钻石镐的耐久度与稀有度
luacore.items.modify("minecraft:diamond_pickaxe", {
    durability = 3000,
    rarity = "epic",
})

-- 把钻石变成可食用零食
luacore.items.modify("minecraft:diamond", {
    food = {
        nutrition = 4,
        saturation = 0.5,
        always_edible = true,
        fast = true,
    },
})
```

## 修改方块（`luacore.blocks.modify`）

```lua
-- 加快黑曜石的挖掘速度并使其发出微光
luacore.blocks.modify("minecraft:obsidian", {
    hardness = 12.0,
    resistance = 1200.0,
    light = 5,
    requires_tool = true,
})

-- 让蓝冰更加光滑
luacore.blocks.modify("minecraft:blue_ice", {
    friction = 0.995,
})
```

## 修改模组显示名称

```lua
-- luacore/startup_scripts/branding.lua
luacore.platform.set_mod_name("luacore", "我的专属整合包")
luacore.platform.set_mod_name("minecraft", "原版重生")
```
