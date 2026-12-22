# Рецепты и декларативные схемы

Все изменения рецептов размещаются в `luacore/server_scripts/` внутри обработчика `"server.recipes"` (корректно перезагружаются по `/luacore reload` или `/reload`).

LuaCore автоматически записывает пути датапака MC 1.21.1 в единственном числе (`data/<ns>/recipe/<path>.json`) и единообразно принимает строки `#tag` повсюду!

## Ванильные билдеры рецептов

```lua
luacore.events.on("server.recipes", function()
    -- 1. Форменный крафт (Shaped)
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
        stage = "exploration_tier", -- опциональное встроенное ограничение по стадии!
    })

    -- 2. Бесформенный крафт (поддерживает префиксы количества вроде "3x ...")
    luacore.recipes.shapeless({
        output = "4x minecraft:torch",
        inputs = { "minecraft:coal", "#minecraft:logs" },
    })

    -- 3. Плавка в печи / плавильне / коптильне / на костре
    luacore.recipes.smelting({ input = "minecraft:rotten_flesh", output = "minecraft:leather", xp = 0.35, time = 200 })
    luacore.recipes.blasting({ input = "minecraft:raw_iron", output = "2x minecraft:iron_ingot", xp = 0.7, time = 80 })
    luacore.recipes.smoking({ input = "minecraft:kelp", output = "2x minecraft:dried_kelp", xp = 0.2, time = 60 })
    luacore.recipes.campfire({ input = "minecraft:potato", output = "minecraft:baked_potato", xp = 0.35, time = 400 })

    -- 4. Камнерез
    luacore.recipes.stonecutting({ input = "#minecraft:planks", output = "4x minecraft:stick" })

    -- 5. Улучшение на кузнечном столе 1.21 (4 аргумента: template, base, addition, output)
    luacore.recipes.smithing({
        template = "minecraft:netherite_upgrade_smithing_template",
        base = "minecraft:iron_sword",
        addition = "minecraft:diamond",
        output = "minecraft:diamond_sword",
    })
end)
```

## Удаление и массовая замена в рецептах

```lua
luacore.events.on("server.recipes", function()
    -- Удаление по output, input, mod, type, id или списку условий (ИЛИ)
    luacore.recipes.remove({ output = "minecraft:wooden_pickaxe" })
    luacore.recipes.remove({ mod = "some_mod", type = "minecraft:smelting" })
    luacore.recipes.remove({
        { type = "minecraft:smelting", output = "minecraft:iron_ingot" },
        { type = "minecraft:blasting", output = "minecraft:iron_ingot" },
    })

    -- Массовая замена входов/выходов (#tag работает напрямую — без шаблонного Ingredient.of!)
    luacore.recipes.replace_input({ mod = "minecraft" }, "minecraft:stick", "#c:rods/wooden")
    luacore.recipes.replace_output({}, "minecraft:oak_planks", "minecraft:spruce_planks")
end)
```

## Сырые пользовательские JSON-рецепты (`recipes.custom`)

Поддерживайте **любой** модовый рецепт из датапака немедленно, передав таблицу Lua, соответствующую его JSON-структуре:

```lua
luacore.recipes.custom({
    type = "farmersdelight:cutting",
    ingredients = { { item = "minecraft:gravel" } },
    tool = { tag = "c:tools/shovels" },
    result = { { item = "minecraft:flint", count = 2 } },
})
```

## Декларативные схемы рецептов (Java-аддоны не нужны!)

Вместо того чтобы ждать обновления 30 сторонних Java-аддонов для рецептов под 1.21.1, опишите схему рецептов любого мода в 10 строках Lua — сразу с поддержкой вероятностных выходов и массовых `replace_input`/`replace_output`:

```lua
-- Регистрируем один раз (см. готовые наборы в examples/recipe-schemas/popular_mods.lua!)
luacore.recipes.register_schema("create:crushing", {
    description = "Дробильные колёса Create",
    fields = {
        { key = "inputs", json_key = "ingredients", role = "INPUT_ITEM_LIST", required = true },
        { key = "outputs", json_key = "results", role = "OUTPUT_CHANCE_LIST", required = true },
        { key = "time", json_key = "processing_time", role = "INT", default = 150 },
    },
})

-- Используем лаконично в любом месте!
luacore.recipes.use_schema("create:crushing", {
    inputs = { "#c:ores/iron" },
    outputs = {
        { item = "2x minecraft:raw_iron" },
        { item = "minecraft:cobblestone", chance = 0.25 },
    },
    time = 200,
})
```

Поддерживаемые роли полей: `INPUT_ITEM`, `INPUT_ITEM_LIST`, `OUTPUT_ITEM`, `OUTPUT_CHANCE_LIST`, `INPUT_FLUID`, `OUTPUT_FLUID`, `NESTED_RECIPES`, `INT`, `FLOAT`, `BOOL`, `STRING`, `JSON`.
