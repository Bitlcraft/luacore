return {
    id = "mini_tech",
    name = "Mini-Tech",
    version = "1.0.0",
    authors = { "Bitlcraft" },
    description = "Compact flagship LuaCore showcase mod: 3-in-1 animated 3D Tri-Core Multiblock Reactor (Solar + Carnotite Nuclear + Thermo), 5-tier energy-preserving Portable Batteries in a custom Curios/Trinkets slot, full-left shimmering FE HUD, 3D Energy Armor & Paxel, 3D Charging Dock, Carnotite Ore, and 3D Irradiated Zombie.",
    license = "MIT",
    environment = "both",
    prefer_native = true,
    dependencies = {
        curios = { version = ">=9.0.0", optional = true, reason = "Dedicated Portable Battery Curios slot (falls back to inventory if absent)" },
        trinkets = { version = ">=3.10.0", optional = true, reason = "Dedicated Portable Battery Trinkets slot on Fabric" }
    },
    config_schema = {
        { key = "enable_battery_hud", type = "boolean", default = true, label = "Left-Edge Battery HUD", tooltip = "Show the animated shimmering full-height FE bar on the left side of the screen." },
        { key = "solar_fe_per_tick", type = "int", default = 60, min = 10, max = 500, label = "Solar FE/t", tooltip = "Base daytime sky generation for the Tri-Core Reactor." },
        { key = "nuclear_fe_per_tick", type = "int", default = 400, min = 50, max = 4000, label = "Nuclear FE/t", tooltip = "Carnotite Fuel Rod fission output for the Tri-Core Reactor." },
        { key = "thermo_fe_per_tick", type = "int", default = 120, min = 20, max = 1000, label = "Thermo FE/t", tooltip = "Lava thermal generation under the Tri-Core Reactor (1.5x with water cooling)." }
    }
}
