# Единый просмотрщик рецептов (JEI / REI / EMI)

Напишите **один** чистый скрипт с использованием `luacore.recipe_viewer` — он будет работать одновременно с **JEI**, **REI** и **EMI**, причём как из `server_scripts/`, так и из `client_scripts/`!

```lua
-- Добавить пользовательские варианты с Data Components в индекс просмотрщика
luacore.recipe_viewer.add("my_pack:ruby_blade")

-- Скрыть предметы из боковой панели (рецепты остаются доступными для просмотра)
luacore.recipe_viewer.hide("minecraft:wooden_sword")

-- Полностью удалить предметы (из индекса и всех рецептов)
luacore.recipe_viewer.purge("minecraft:barrier")

-- Добавить информационную страницу/вкладку
luacore.recipe_viewer.info("my_pack:ruby_blade", {
    "Выкован с помощью Zero-Restart Dual-Engine в LuaCore.",
    "ПКМ восстанавливает 2 сердца; удары поджигают цель.",
})

-- Скрыть категории или конкретные рецепты
luacore.recipe_viewer.remove_category("minecraft:plugins/tag")
luacore.recipe_viewer.remove_recipe("minecraft:wooden_pickaxe")

-- Сворачиваемые группы (REI; безопасно игнорируется в JEI/EMI)
luacore.recipe_viewer.group("/_pottery_sherd$/", "my_pack:sherds", "Глиняные черепки")

-- Регистрация подтипов по Data Components 1.21 (LuaCore автоматически регистрирует `luacore:dynamic_id`!)
luacore.recipe_viewer.subtypes("my_pack:custom_flask", { "minecraft:custom_data" })
```
