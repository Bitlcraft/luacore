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

> **多 `#tag` 安全保障（`1.0.0-beta.1`+）：** 传入多个生物群系标签（如 `biomes = { "#my_pack:crimson", "#my_pack:ossuary" }`）会自动拆分为合法的 NeoForge 生物群系修改器，并为结构自动生成组合生物群系标签，彻底杜绝 `HolderSet` 解析崩溃！

## 原生结构 DSL（`luacore.structures.register` 与 `level:place_structure`）

LuaCore 同时支持外部 `.nbt` 模板（`luacore/data/<ns>/structure/<path>.nbt`）以及**内联 Lua ASCII 分层矩阵**（自动编译为标准 MC 1.21.1 `.nbt` `StructureTemplate`，同时适用于世界生成与动态放置！）。可在 `server_scripts/*.lua` 顶层或 `server.generate_data` 中调用；坐标轴顺序为 `layers[y][z][x]`，未在 `palette` 中映射的字符（如 `"."`/`" "`）默认跳过（设 `include_air = true` 则替换为空气）；`start_height` 为整数（配合 `heightmap = "none"` 可精确指定 Y 高度）；支持自定义 `salt` 与混合群系 ID / `#标签`：

```lua
luacore.structures.register("my_pack:blood_altar", {
    biomes = { "#minecraft:is_overworld", "#minecraft:is_forest" },
    step = "surface_structures",
    terrain_adaptation = "beard_thin",
    spacing = 24,
    separation = 8,
    layers = {
        { "#####", "#SSS#", "#SGS#", "#SSS#", "#####" },
        { "P...P", ".....", "..A..", ".....", "P...P" },
    },
    palette = {
        ["#"] = "minecraft:deepslate_bricks",
        ["S"] = "minecraft:polished_deepslate",
        ["G"] = "minecraft:gold_block",
        ["P"] = "minecraft:deepslate_brick_wall",
        ["A"] = "minecraft:oak_stairs[facing=north,half=bottom]",
    },
})

-- 从 Lua 动态放置结构（仪式、Boss 竞技场、命令）：
level:place_structure("my_pack:blood_altar", player.pos, {
    rotation = 90,
    mirror = "none",
    centered = true,
})
```
