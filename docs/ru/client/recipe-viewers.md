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

## Свои категории JEI для кастомных столов крафта и механизмов

Создали свой кастомный стол крафта, алтарь или механизм на `luacore.menus.register` (например, `my_pack:ruby_infuser`)? Добавьте ему **собственную интерактивную вкладку в JEI** с кликабельными слотами предметов и жидкостей, анимированными стрелками/пламенем, катализатором (нажатие `U` по блоку откроет его рецепты!), подстановкой `{energy}`/`{time}`, **синхронизацией в Server Plugin Mode** и **обновлением рецептов на лету через `/luacore reload`**:

```lua
-- 1. Регистрация категории (работает из content/, server_scripts/ и client_scripts/)
luacore.recipe_viewer.register_category("my_pack:ruby_infuser", {
    title = "<red><bold>Рубиновая Инфузия</bold></red>",
    icon = "my_pack:ruby_infuser",
    catalysts = { "my_pack:ruby_infuser" }, -- предметы/блоки, по которым клавиша U открывает вкладку
    width = 148,
    height = 60,
    -- Опциональный фон: background = "my_pack:textures/gui/ruby_infuser_jei.png", bg_u = 0, bg_v = 0,
    slots = {
        { id = "in_a", role = "input",  kind = "item", x = 18,  y = 18, draw_bg = true },
        { id = "in_b", role = "input",  kind = "item", x = 40,  y = 18, draw_bg = true },
        -- Жидкостные слоты: { id = "tank", role = "input", kind = "fluid", x = 4, y = 18, fluid_capacity = 4000 },
        { id = "out",  role = "output", kind = "item", x = 112, y = 18, draw_bg = true },
    },
    arrows = {
        { kind = "arrow", x = 72, y = 19, duration = 60 }, -- "arrow", "flame" или "plus"
    },
    labels = {
        { x = 74, y = 46, text = "<gold>{energy} FE</gold>  <gray>({time}s)</gray>", centered = true },
    },
})

-- 2. Добавление рецептов (по именам слотов ИЛИ позиционно через inputs / outputs)
luacore.recipe_viewer.add_recipe("my_pack:ruby_infuser", {
    id = "my_pack:infuse_ruby_blade",
    slots = {
        in_a = "minecraft:diamond_sword",
        in_b = "4x my_pack:crystal_berry",
        out  = "my_pack:ruby_blade",
    },
    data = { energy = "2,500", time = "3.0" },
})

luacore.recipe_viewer.add_recipe("my_pack:ruby_infuser", {
    id = "my_pack:infuse_ember_amulet",
    inputs = { "minecraft:gold_ingot", "2x my_pack:orichalcum_ingot" },
    outputs = { "my_pack:ember_amulet" },
    data = { energy = "5,000", time = "5.0" },
})
```
