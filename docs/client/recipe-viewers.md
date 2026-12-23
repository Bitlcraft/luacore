# Unified Recipe Viewer (JEI / REI / EMI)

Write **one** clean script using `luacore.recipe_viewer` — works across **JEI**, **REI**, and **EMI** from either `server_scripts/` or `client_scripts/`!

```lua
-- Add custom Data Component variants to the viewer index
luacore.recipe_viewer.add("my_pack:ruby_blade")

-- Hide items from the sidebar index (keeps recipes inspectable)
luacore.recipe_viewer.hide("minecraft:wooden_sword")

-- Purge items completely (index + recipes)
luacore.recipe_viewer.purge("minecraft:barrier")

-- Add an information page/tab
luacore.recipe_viewer.info("my_pack:ruby_blade", {
    "Forged with LuaCore's Zero-Restart Dual-Engine.",
    "Right-click to heal 2 hearts; hits ignite targets.",
})

-- Hide categories or specific recipes
luacore.recipe_viewer.remove_category("minecraft:plugins/tag")
luacore.recipe_viewer.remove_recipe("minecraft:wooden_pickaxe")

-- Collapsible groups (REI; graceful no-op on JEI/EMI)
luacore.recipe_viewer.group("/_pottery_sherd$/", "my_pack:sherds", "Pottery Sherds")

-- Register 1.21 Data Component subtypes (LuaCore auto-registers `luacore:dynamic_id`!)
luacore.recipe_viewer.subtypes("my_pack:custom_flask", { "minecraft:custom_data" })
```

## Custom JEI Recipe Categories for Custom Crafting Tables & Machines

Built a custom crafting station, altar, or `BlockEntity` machine with `luacore.menus.register` (like `my_pack:ruby_infuser`)? Give it its own **real interactive JEI tab** with clickable item/fluid slots, animated arrows/flames, catalysts (pressing `U` on your machine opens its recipes!), dynamic `{key}` text labels, **Server Plugin Mode sync**, and **live `/luacore reload` updates**:

```lua
-- 1. Register the custom JEI category (callable from content/, server_scripts/, or client_scripts/)
luacore.recipe_viewer.register_category("my_pack:ruby_infuser", {
    title = "<red><bold>Ruby Infusion</bold></red>",
    icon = "my_pack:ruby_infuser",
    catalysts = { "my_pack:ruby_infuser" }, -- blocks/items that open this tab on `U`!
    width = 148,
    height = 60,
    -- Optional custom GUI texture:
    -- background = "my_pack:textures/gui/ruby_infuser_jei.png",
    -- bg_u = 0, bg_v = 0, bg_tex_width = 256, bg_tex_height = 256,
    slots = {
        { id = "in_a", role = "input",  kind = "item", x = 18,  y = 18, draw_bg = true },
        { id = "in_b", role = "input",  kind = "item", x = 40,  y = 18, draw_bg = true },
        -- Fluid slots work too: { id = "tank", role = "input", kind = "fluid", x = 4, y = 18, fluid_capacity = 4000 },
        { id = "out",  role = "output", kind = "item", x = 112, y = 18, draw_bg = true },
    },
    arrows = {
        { kind = "arrow", x = 72, y = 19, duration = 60 }, -- kind: "arrow", "flame", or "plus"
    },
    labels = {
        { x = 74, y = 46, text = "<gold>{energy} FE</gold>  <gray>({time}s)</gray>", centered = true, shadow = false },
    },
})

-- 2. Add recipes (by named slot map OR shorthand positional `inputs`/`outputs`)!
luacore.recipe_viewer.add_recipe("my_pack:ruby_infuser", {
    id = "my_pack:infuse_ruby_blade",
    slots = {
        in_a = "minecraft:diamond_sword",
        in_b = "4x my_pack:crystal_berry",
        out  = "my_pack:ruby_blade",
        -- For fluid slots: tank = { fluid = "minecraft:lava", amount = 1000 }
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
