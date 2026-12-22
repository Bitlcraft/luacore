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
