# 世界生成 DSL (MC 1.21.1)

不同于 KubeJS（在 1.20.1 放弃了脚本化世界生成并在 7.0 中彻底禁用），**LuaCore 将简洁的 Lua 世界生成 DSL 直接编译为标准的 MC 1.21.1 虚拟数据包 JSON**（`ConfiguredFeature`、`PlacedFeature`，以及 NeoForge `BiomeModifier` + Fabric `BiomeModifications`）。

## 添加自定义矿物（`luacore.worldgen.add_ore`）

```lua
luacore.worldgen.add_ore("my_pack:ruby_ore", {
    block = "my_pack:ruby_ore",
    deepslate_block = "my_pack:deepslate_ruby_ore", -- 可选：自动匹配深板岩替换目标！
    replace = "#minecraft:stone_ore_replaceables",
    biomes = { "#minecraft:is_overworld" },
    vein_size = 8,
    count = 6,                  -- 每个区块的矿脉数量
    min_y = -48,
    max_y = 32,
    distribution = "triangle",  -- "triangle"（三角/梯形分布）或 "uniform"（均匀分布）
    discard_chance_on_air = 0.0,
    step = "underground_ores",
})
```

### 多目标替换示例（下界 / 末地 / 自定义可替换方块）

```lua
luacore.worldgen.add_ore("my_pack:nether_orichalcum", {
    targets = {
        { match = "minecraft:netherrack", block = "my_pack:orichalcum_block" },
        { match = "minecraft:blackstone", block = "my_pack:orichalcum_block" },
    },
    biomes = { "#minecraft:is_nether" },
    vein_size = 5,
    count = 4,
    min_y = 10,
    max_y = 110,
    distribution = "uniform",
    step = "underground_decoration",
})
```

## 禁用或移除已有地物（Feature）

```lua
-- 通过虚拟 no_op 覆写干净地禁用任意原版或模组已配置地物（ConfiguredFeature）
luacore.worldgen.disable_feature("minecraft:ore_iron")

-- 或从指定生物群系中移除特定的放置地物（PlacedFeature）
luacore.worldgen.remove_features({
    biomes = { "#minecraft:is_overworld" },
    features = { "minecraft:ore_coal_upper", "minecraft:ore_coal_lower" },
    step = "underground_ores",
})
```
