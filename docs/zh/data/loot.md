# 内置战利品引擎

LuaCore 原生内置了一套功能完备的战利品表修改引擎（无需第三方 `LootJS` 扩展！）。将战利品规则脚本放入 `luacore/server_scripts/` 即可。

## 目标选择器

| 函数 | 匹配范围 |
|---|---|
| `luacore.loot.on_block(block_id, rule)` | 方块战利品表（`<ns>:blocks/<path>`） |
| `luacore.loot.on_entity(entity_id, rule)` | 实体战利品表（`<ns>:entities/<path>`） |
| `luacore.loot.on_chest(substring, rule)` | 路径包含指定子串的箱子战利品表（例如 `"dungeon"`、`"village"`） |
| `luacore.loot.on_fishing(rule)` | 钓鱼玩法战利品表 |
| `luacore.loot.on_archaeology(rule)` | 可疑的沙子 / 沙砾考古战利品表 |
| `luacore.loot.on_table(table_id, rule)` | 精确匹配的战利品表 ID |
| `luacore.loot.on_regex(regex, rule)` | 匹配 Java 正则表达式的任意战利品表 |
| `luacore.loot.on_all(rule)` | 全部战利品表 |

## 使用示例

```lua
-- 为钻石矿石添加带概率与数量区间的额外掉落（受时运加成）
luacore.loot.on_block("minecraft:diamond_ore", {
    when = { chance = 0.4 },
    add = { item = "my_pack:crystal_berry", min = 1, max = 3, fortune = true },
})

-- 仅当僵尸被拥有 "boss_hunter" 进度阶段的玩家击杀时修改掉落物
luacore.loot.on_entity("minecraft:zombie", {
    when = { killed_by_player = true, stage = "boss_hunter", chance = 0.25 },
    remove = "minecraft:rotten_flesh",
    add = { "minecraft:iron_nugget", { item = "minecraft:gold_nugget", chance = 0.5 } },
})

-- 全局替换掉落物
luacore.loot.on_all({
    replace = { from = "minecraft:wheat_seeds", to = "my_pack:crystal_berry", chance = 0.1 },
})

-- 清空方块原有掉落并提供自定义战利品
luacore.loot.on_block("minecraft:spawner", {
    clear = true,
    add = "minecraft:diamond",
})
```
