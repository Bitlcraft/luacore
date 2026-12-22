# 配方与声明式 Schema

所有配方改动均应放在 `luacore/server_scripts/` 下的 `"server.recipes"` 事件监听器内（可通过 `/luacore reload` 或 `/reload` 干净重载）。

LuaCore 会自动按 MC 1.21.1 的单数数据包路径格式（`data/<ns>/recipe/<path>.json`）输出配方，并在所有位置统一支持 `#tag` 标签字符串！

## 原版配方构建器

```lua
luacore.events.on("server.recipes", function()
    -- 1. 有序合成
    luacore.recipes.shaped({
        id = "my_pack:diamond_compass",
        output = "minecraft:compass",
        pattern = {
            " D ",
            "DRD",
            " D ",
        },
        key = {
            D = "#c:gems/diamond",
            R = "minecraft:redstone",
        },
        stage = "exploration_tier", -- 可选：内置进度阶段解锁限制！
    })

    -- 2. 无序合成（支持 "3x ..." 数量前缀）
    luacore.recipes.shapeless({
        output = "4x minecraft:torch",
        inputs = { "minecraft:coal", "#minecraft:logs" },
    })

    -- 3. 熔炉烧炼 / 高炉 / 烟熏炉 / 营火
    luacore.recipes.smelting({ input = "minecraft:rotten_flesh", output = "minecraft:leather", xp = 0.35, time = 200 })
    luacore.recipes.blasting({ input = "minecraft:raw_iron", output = "2x minecraft:iron_ingot", xp = 0.7, time = 80 })
    luacore.recipes.smoking({ input = "minecraft:kelp", output = "2x minecraft:dried_kelp", xp = 0.2, time = 60 })
    luacore.recipes.campfire({ input = "minecraft:potato", output = "minecraft:baked_potato", xp = 0.35, time = 400 })

    -- 4. 切石机
    luacore.recipes.stonecutting({ input = "#minecraft:planks", output = "4x minecraft:stick" })

    -- 5. 1.21 锻造台升级（4 个参数：模板 template、基底 base、升级材料 addition、产物 output）
    luacore.recipes.smithing({
        template = "minecraft:netherite_upgrade_smithing_template",
        base = "minecraft:iron_sword",
        addition = "minecraft:diamond",
        output = "minecraft:diamond_sword",
    })
end)
```

## 移除与批量替换配方

```lua
luacore.events.on("server.recipes", function()
    -- 按产物、原料、模组、配方类型、ID 或数组逻辑“或”条件移除
    luacore.recipes.remove({ output = "minecraft:wooden_pickaxe" })
    luacore.recipes.remove({ mod = "some_mod", type = "minecraft:smelting" })
    luacore.recipes.remove({
        { type = "minecraft:smelting", output = "minecraft:iron_ingot" },
        { type = "minecraft:blasting", output = "minecraft:iron_ingot" },
    })

    -- 批量替换原料 / 产物（直接使用 #tag——告别 Ingredient.of 样板代码！）
    luacore.recipes.replace_input({ mod = "minecraft" }, "minecraft:stick", "#c:rods/wooden")
    luacore.recipes.replace_output({}, "minecraft:oak_planks", "minecraft:spruce_planks")
end)
```

## 原始自定义 JSON 配方（`recipes.custom`）

传入与目标 JSON 结构一致的 Lua 表，即可立即支持**任意**模组数据包配方：

```lua
luacore.recipes.custom({
    type = "farmersdelight:cutting",
    ingredients = { { item = "minecraft:gravel" } },
    tool = { tag = "c:tools/shovels" },
    result = { { item = "minecraft:flint", count = 2 } },
})
```

## 声明式配方 Schema（无需 Java 附属模组！）

再也不用苦等 30 个第三方 Java 配方联动模组更新到 1.21.1——只需 10 行 Lua 即可声明任意模组的配方 Schema，并自动支持概率副产物以及批量 `replace_input`/`replace_output`：

```lua
-- 只需注册一次（完整现成模板见 examples/recipe-schemas/popular_mods.lua！）
luacore.recipes.register_schema("create:crushing", {
    description = "机械动力（Create）粉碎轮",
    fields = {
        { key = "inputs", json_key = "ingredients", role = "INPUT_ITEM_LIST", required = true },
        { key = "outputs", json_key = "results", role = "OUTPUT_CHANCE_LIST", required = true },
        { key = "time", json_key = "processing_time", role = "INT", default = 150 },
    },
})

-- 在任意位置优雅调用！
luacore.recipes.use_schema("create:crushing", {
    inputs = { "#c:ores/iron" },
    outputs = {
        { item = "2x minecraft:raw_iron" },
        { item = "minecraft:cobblestone", chance = 0.25 },
    },
    time = 200,
})
```

支持的字段角色（`role`）：`INPUT_ITEM`、`INPUT_ITEM_LIST`、`OUTPUT_ITEM`、`OUTPUT_CHANCE_LIST`、`INPUT_FLUID`、`OUTPUT_FLUID`、`NESTED_RECIPES`、`INT`、`FLOAT`、`BOOL`、`STRING`、`JSON`。
