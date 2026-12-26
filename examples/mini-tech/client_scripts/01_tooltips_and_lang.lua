-- Mini-Tech Client: Live Dynamic FE Tooltips & Unified JEI/REI/EMI Info Pages

local elib = require("energy_lib")

-- Dynamic live FE charge tooltip for ALL 5 Portable Batteries, Energy Paxel & Energy Armor!
local energy_items = {
    "mini_tech:battery_t1",
    "mini_tech:battery_t2",
    "mini_tech:battery_t3",
    "mini_tech:battery_t4",
    "mini_tech:battery_t5",
    "mini_tech:energy_paxel",
    "mini_tech:energy_helmet",
    "mini_tech:energy_chestplate",
    "mini_tech:energy_leggings",
    "mini_tech:energy_boots",
}

for _, item_id in ipairs(energy_items) do
    luacore.tooltips.dynamic(item_id, function(ctx)
        local st = ctx.item
        if not st or st.max_energy <= 0 then return {} end
        local stored = st.energy
        local cap = st.max_energy
        local pct = math.floor((stored * 100) / math.max(1, cap) + 0.5)
        local color = pct < 15 and "red" or (pct < 35 and "gold" or "aqua")
        return {
            "<" .. color .. ">⚡ Energy: " .. elib.format_fe(stored) .. " / " .. elib.format_fe(cap) .. " FE (" .. tostring(pct) .. "%)</" .. color .. ">",
        }
    end)
end

-- Static helpful tooltips for machines
luacore.tooltips.add("mini_tech:tricore_reactor", {
    "<aqua>3-in-1 Animated 3x3x3 Multiblock Generator:</aqua>",
    "<yellow>· Solar Canopy:</yellow> <gray>+60 FE/t under open daytime sky</gray>",
    "<green>· Nuclear Fission:</green> <gray>+400 FE/t from Carnotite Fuel Rods</gray>",
    "<gold>· Thermo Coils:</gold> <gray>+120 FE/t over Lava / +80 over Magma (+1.5x with Water)</gray>",
    "<dark_aqua>Multiblock Assembly:</dark_aqua> <gray>Build a 3x3x3 Reactor Casing cube (Magma/Lava center) and right-click!</gray>",
})

luacore.tooltips.add("mini_tech:charging_dock", {
    "<aqua>Charges Batteries, Energy Paxel & Energy Armor at 8,000 FE/t.</aqua>",
    "<gray>Drop items in the GUI OR simply stand on the glowing pad!</gray>",
})

-- Unified JEI / REI / EMI Info Pages
luacore.recipe_viewer.info("mini_tech:tricore_reactor", {
    "Tri-Core 3-in-1 3x3x3 Multiblock Reactor",
    "Assembly Method 1 (True Multiblock): Build a 3x3x3 cube of Tri-Core Reactor Casings with Magma or Lava in the center, then right-click any casing!",
    "Assembly Method 2 (3x3 Base Ring): Build a flat 3x3 ring of 8 Reactor Casings with Magma or Lava in the center and right-click it.",
    "Generates Solar FE by day, Nuclear FE from Carnotite Fuel Rods, and Thermo FE from Lava/Magma (+1.5x with Water cooling).",
})

luacore.recipe_viewer.info("mini_tech:raw_carnotite", {
    "Raw Carnotite is mined from Carnotite Ore underground (Y -58 to 56)",
    "or dropped by Carnotite-Irradiated Zombies spawning at night in the Overworld.",
})
