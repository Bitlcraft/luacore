# Recipes & Declarative Schemas

All recipe changes belong in `luacore/server_scripts/` inside a `"server.recipes"` listener (reloads cleanly on `/luacore reload` or `/reload`).

LuaCore writes MC 1.21.1 singular datapack paths (`data/<ns>/recipe/<path>.json`) automatically and accepts `#tag` strings uniformly everywhere!

## Vanilla Recipe Builders

```lua
luacore.events.on("server.recipes", function()
    -- 1. Shaped crafting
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
        stage = "exploration_tier", -- optional built-in stage gating!
    })

    -- 2. Shapeless crafting (supports count prefixes like "3x ...")
    luacore.recipes.shapeless({
        output = "4x minecraft:torch",
        inputs = { "minecraft:coal", "#minecraft:logs" },
    })

    -- 3. Smelting / Blasting / Smoking / Campfire
    luacore.recipes.smelting({ input = "minecraft:rotten_flesh", output = "minecraft:leather", xp = 0.35, time = 200 })
    luacore.recipes.blasting({ input = "minecraft:raw_iron", output = "2x minecraft:iron_ingot", xp = 0.7, time = 80 })
    luacore.recipes.smoking({ input = "minecraft:kelp", output = "2x minecraft:dried_kelp", xp = 0.2, time = 60 })
    luacore.recipes.campfire({ input = "minecraft:potato", output = "minecraft:baked_potato", xp = 0.35, time = 400 })

    -- 4. Stonecutting
    luacore.recipes.stonecutting({ input = "#minecraft:planks", output = "4x minecraft:stick" })

    -- 5. 1.21 Smithing Transform (4 arguments: template, base, addition, output)
    luacore.recipes.smithing({
        template = "minecraft:netherite_upgrade_smithing_template",
        base = "minecraft:iron_sword",
        addition = "minecraft:diamond",
        output = "minecraft:diamond_sword",
    })
end)
```

## Removing & Bulk-Replacing Recipes

```lua
luacore.events.on("server.recipes", function()
    -- Remove by output, input, mod, type, id, or array OR-list
    luacore.recipes.remove({ output = "minecraft:wooden_pickaxe" })
    luacore.recipes.remove({ mod = "some_mod", type = "minecraft:smelting" })
    luacore.recipes.remove({
        { type = "minecraft:smelting", output = "minecraft:iron_ingot" },
        { type = "minecraft:blasting", output = "minecraft:iron_ingot" },
    })

    -- Bulk replace inputs / outputs (#tag works directly — no Ingredient.of boilerplate!)
    luacore.recipes.replace_input({ mod = "minecraft" }, "minecraft:stick", "#c:rods/wooden")
    luacore.recipes.replace_output({}, "minecraft:oak_planks", "minecraft:spruce_planks")
end)
```

## Raw Custom JSON Recipes (`recipes.custom`)

Support **any** modded datapack recipe immediately by passing a Lua table matching its JSON structure:

```lua
luacore.recipes.custom({
    type = "farmersdelight:cutting",
    ingredients = { { item = "minecraft:gravel" } },
    tool = { tag = "c:tools/shovels" },
    result = { { item = "minecraft:flint", count = 2 } },
})
```

## Declarative Recipe Schemas (Zero Java Addons Needed!)

Instead of waiting for 30 third-party Java recipe addons to update to 1.21.1, declare any mod's recipe schema in 10 lines of Lua — complete with chance-output support and bulk `replace_input`/`replace_output`:

```lua
-- Register once (see examples/recipe-schemas/popular_mods.lua for ready-made packs!)
luacore.recipes.register_schema("create:crushing", {
    description = "Create Crushing Wheels",
    fields = {
        { key = "inputs", json_key = "ingredients", role = "INPUT_ITEM_LIST", required = true },
        { key = "outputs", json_key = "results", role = "OUTPUT_CHANCE_LIST", required = true },
        { key = "time", json_key = "processing_time", role = "INT", default = 150 },
    },
})

-- Use cleanly anywhere!
luacore.recipes.use_schema("create:crushing", {
    inputs = { "#c:ores/iron" },
    outputs = {
        { item = "2x minecraft:raw_iron" },
        { item = "minecraft:cobblestone", chance = 0.25 },
    },
    time = 200,
})
```

Supported field roles: `INPUT_ITEM`, `INPUT_ITEM_LIST`, `OUTPUT_ITEM`, `OUTPUT_CHANCE_LIST`, `INPUT_FLUID`, `OUTPUT_FLUID`, `NESTED_RECIPES`, `INT`, `FLOAT`, `BOOL`, `STRING`, `JSON`.
