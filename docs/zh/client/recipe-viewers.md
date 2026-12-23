# 统一配方查看器集成（JEI / REI / EMI）

使用 `luacore.recipe_viewer` 只需编写**一份**简洁的脚本，即可在 **JEI**、**REI** 与 **EMI** 上统一生效，且无论写在 `server_scripts/` 还是 `client_scripts/` 中均可正常工作！

```lua
-- 将自定义数据组件变体添加到查看器物品列表中
luacore.recipe_viewer.add("my_pack:ruby_blade")

-- 从侧边栏索引中隐藏物品（仍可查询相关配方）
luacore.recipe_viewer.hide("minecraft:wooden_sword")

-- 彻底清除物品（同时从索引与配方中移除）
luacore.recipe_viewer.purge("minecraft:barrier")

-- 添加物品说明信息页 / 标签页
luacore.recipe_viewer.info("my_pack:ruby_blade", {
    "由 LuaCore 零重启双引擎锻造而成。",
    "右键可恢复 2 颗心；攻击命中将点燃目标。",
})

-- 隐藏配方分类或特定配方
luacore.recipe_viewer.remove_category("minecraft:plugins/tag")
luacore.recipe_viewer.remove_recipe("minecraft:wooden_pickaxe")

-- 折叠分组（REI 支持；在 JEI/EMI 下安全忽略）
luacore.recipe_viewer.group("/_pottery_sherd$/", "my_pack:sherds", "陶片合集")

-- 注册 1.21 数据组件子类型（LuaCore 已自动注册 `luacore:dynamic_id`！）
luacore.recipe_viewer.subtypes("my_pack:custom_flask", { "minecraft:custom_data" })
```

## 为自定义工作台与机器创建专属 JEI 配方分类

使用 `luacore.menus.register` 制作了自定义工作台、祭坛或方块实体机器（例如 `my_pack:ruby_infuser`）？现在可以直接为它注册**完整的交互式 JEI 配方分页**，支持可点击物品/流体槽位、动画箭头与火焰、催化方块（按 `U` 直接打开配方页）、`{energy}`/`{time}` 文本模板、**服务端插件模式自动同步**与 `/luacore reload` 实时热更新：

```lua
luacore.recipe_viewer.register_category("my_pack:ruby_infuser", {
    title = "<red><bold>红宝石灌注</bold></red>",
    icon = "my_pack:ruby_infuser",
    catalysts = { "my_pack:ruby_infuser" },
    width = 148,
    height = 60,
    slots = {
        { id = "in_a", role = "input",  kind = "item", x = 18,  y = 18 },
        { id = "in_b", role = "input",  kind = "item", x = 40,  y = 18 },
        { id = "out",  role = "output", kind = "item", x = 112, y = 18 },
    },
    arrows = {
        { kind = "arrow", x = 72, y = 19, duration = 60 }, -- "arrow" | "flame" | "plus"
    },
    labels = {
        { x = 74, y = 46, text = "<gold>{energy} FE</gold>  <gray>({time}s)</gray>", centered = true },
    },
})

luacore.recipe_viewer.add_recipe("my_pack:ruby_infuser", {
    id = "my_pack:infuse_ruby_blade",
    slots = {
        in_a = "minecraft:diamond_sword",
        in_b = "4x my_pack:crystal_berry",
        out  = "my_pack:ruby_blade",
    },
    data = { energy = "2,500", time = "3.0" },
})
```
