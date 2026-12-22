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
