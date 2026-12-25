return {
    id = "starter_pack",
    name = "LuaCore Starter Showcase",
    version = "2.0.0",
    authors = { "Bitlcraft" },
    description = "Full showcase mod demonstrating 3D Blockbench bosses, projectiles, armor, BlockEntities, fluids, portals, menus, HUD overlays, recipes, loot, and worldgen on LuaCore 2.0.",
    license = "MIT",
    environment = "both",
    prefer_native = true,
    dependencies = {
        curios = { version = ">=9.0.0", optional = true, reason = "Optional Ember Amulet Curios slot" }
    },
    config_schema = {
        { key = "enable_welcome_toast", type = "boolean", default = true, label = "Welcome Toast", tooltip = "Show a toast notification on client load." }
    }
}
