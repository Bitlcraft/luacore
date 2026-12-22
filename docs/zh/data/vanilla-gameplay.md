# 村民交易、酿造、堆肥、燃料与进度阶段

LuaCore 原生内置了过去需要多个外部附属模组（`MoreJS`、`GameStages`、`Recipe Stages`）才能实现的原版游戏玩法注册项定制能力。

## 村民与流浪商人交易

```lua
-- 为 3 级武器匠添加自定义交易
luacore.gameplay.add_villager_trade({
    profession = "minecraft:weaponsmith",
    level = 3,
    cost = "16x minecraft:emerald",
    cost2 = "minecraft:diamond",        -- 可选的第二项消耗物品
    result = "my_pack:ruby_blade",
    max_uses = 4,
    xp = 15,
    price_multiplier = 0.05,
})

-- 清空某个职业的原版交易
luacore.gameplay.clear_villager_trades("minecraft:cleric")

-- 添加流浪商人交易项（rare = true 表示加入稀有交易栏位）
luacore.gameplay.add_wandering_trade({
    rare = true,
    cost = "8x minecraft:emerald",
    result = "my_pack:crystal_berry",
    max_uses = 6,
})
```

## 药水酿造、堆肥、燃料与方块交互

```lua
-- 自定义药水酿造配方
luacore.gameplay.add_brewing("minecraft:awkward", "my_pack:crystal_berry", "minecraft:regeneration")

-- 可堆肥物品与标签（第 3 个参数为 MC 1.21 农民村民 AI 识别标志！）
luacore.gameplay.add_compostable("my_pack:crystal_berry", 0.85, true)
luacore.gameplay.add_compostable("#minecraft:leaves", 0.45, false)
luacore.gameplay.remove_compostable("minecraft:rotten_flesh")

-- 熔炉燃料燃烧时间（单位：刻；煤炭为 1600）
luacore.gameplay.set_fuel("minecraft:blaze_powder", 1200)

-- 斧头去皮与锄头耕地映射
luacore.gameplay.add_strippable("minecraft:oak_log", "minecraft:stripped_oak_log")
luacore.gameplay.add_tillable("minecraft:coarse_dirt", "minecraft:farmland")
```

## 内置进度阶段（Stages）

无需安装外部 GameStages 模组！进度阶段按玩家独立持久化存储、自动同步到客户端，并与配方、战利品规则和物品提示框深度集成：

```lua
luacore.events.on("item.crafted", "minecraft:diamond_pickaxe", function(e)
    if e.player and not e.player:has_stage("diamond_age") then
        e.player:add_stage("diamond_age")
        e.player:tell("<aqua>已解锁阶段：<bold>钻石时代</bold>！</aqua>")
    end
end)

-- 响应进度阶段变化
luacore.events.on("player.stage_added", "diamond_age", function(e)
    e.player:play_sound("minecraft:ui.toast.challenge_complete", 1.0, 1.0)
end)
```
