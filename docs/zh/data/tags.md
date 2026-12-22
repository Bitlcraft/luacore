# 标签（Tags）

在 `luacore/server_scripts/`（`"server.tags"` 事件内）修改**任意** Minecraft 1.21.1 原版或模组注册表的标签。

LuaCore 在目标标签与来源条目参数中均统一兼容可选的 `#` 前缀，并自动处理 MC 1.21 的单数标签目录格式（`tags/item`、`tags/block`、`tags/fluid`、`tags/entity_type`、`tags/worldgen/biome`）。

## 核心 API

```lua
luacore.events.on("server.tags", function()
    -- 添加单个条目或条目列表（若标签不存在则自动创建！）
    luacore.tags.add("item", "c:gems/ruby", "my_pack:ruby")
    luacore.tags.add("item", "#c:stones", { "#forge:stone", "minecraft:deepslate" })

    -- 游戏玩法相关的方块标签（让高草丛可攀爬！）
    luacore.tags.add("block", "minecraft:climbable", "minecraft:tall_grass")

    -- 移除特定条目或彻底清空整个标签
    luacore.tags.remove("item", "minecraft:planks", "minecraft:oak_planks")
    luacore.tags.remove_all("item", "c:ingots/tin")

    -- 内置正则批量匹配（可选的第 4 个参数为排除正则！）
    local added = luacore.tags.add_matching("item", "my_pack:all_non_wood_swords", ".*_sword$", "wooden_sword")
    console.info("已添加到标签的剑数量:", added)
end)
```

::: tip 请记住
- 标签作用于**注册表 ID**，而非单个物品堆的数据组件 / NBT。
- 合成配方始终检查**物品**标签（`"item"`），即便配方使用的是方块也是如此。
:::
