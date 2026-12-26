-- Mini-Tech: Recipes (with Energy-Preserving Battery Tier Upgrades!), Worldgen Ores & Loot

-- 1. Worldgen: Carnotite Ore Veins (Stone & Deepslate across Overworld)
luacore.worldgen.add_ore("mini_tech:carnotite_ore_stone", {
    block = "mini_tech:carnotite_ore",
    replace = "#minecraft:stone_ore_replaceables",
    biomes = { "#minecraft:is_overworld" },
    vein_size = 7,
    count = 8,
    min_y = 0,
    max_y = 56,
    distribution = "triangle",
})

luacore.worldgen.add_ore("mini_tech:carnotite_ore_deepslate", {
    block = "mini_tech:deepslate_carnotite_ore",
    replace = "#minecraft:deepslate_ore_replaceables",
    biomes = { "#minecraft:is_overworld" },
    vein_size = 9,
    count = 10,
    min_y = -58,
    max_y = 8,
    distribution = "triangle",
})

-- 2. Loot Tables: Carnotite Ores drop Raw Carnotite (with Fortune support!)
luacore.loot.on_block("mini_tech:carnotite_ore", {
    clear = true,
    add = { item = "mini_tech:raw_carnotite", min = 1, max = 3, fortune = true },
})

luacore.loot.on_block("mini_tech:deepslate_carnotite_ore", {
    clear = true,
    add = { item = "mini_tech:raw_carnotite", min = 2, max = 4, fortune = true },
})

-- 3. Smelting & Blasting: Raw Carnotite -> Carnotite Ingot
luacore.recipes.smelting({
    id = "mini_tech:smelt_carnotite",
    input = "mini_tech:raw_carnotite",
    output = "mini_tech:carnotite_ingot",
    xp = 0.8,
    time = 200,
})

luacore.recipes.blasting({
    id = "mini_tech:blast_carnotite",
    input = "mini_tech:raw_carnotite",
    output = "mini_tech:carnotite_ingot",
    xp = 0.8,
    time = 100,
})

-- 4. Core Components & Machines
luacore.recipes.shaped({
    id = "mini_tech:carnotite_fuel_rod",
    output = "2x mini_tech:carnotite_fuel_rod",
    pattern = {
        " I ",
        " C ",
        " I ",
    },
    key = {
        I = "minecraft:iron_ingot",
        C = "mini_tech:carnotite_ingot",
    },
})

luacore.recipes.shaped({
    id = "mini_tech:reactor_casing",
    output = "4x mini_tech:reactor_casing",
    pattern = {
        "ICI",
        "CRC",
        "ICI",
    },
    key = {
        I = "minecraft:iron_ingot",
        C = "mini_tech:carnotite_ingot",
        R = "minecraft:redstone",
    },
})

luacore.recipes.shaped({
    id = "mini_tech:tricore_reactor",
    output = "mini_tech:tricore_reactor",
    pattern = {
        "DDD",
        "CFC",
        "HCH",
    },
    key = {
        D = "minecraft:daylight_detector",
        C = "mini_tech:reactor_casing",
        F = "mini_tech:carnotite_fuel_rod",
        H = "minecraft:copper_block",
    },
})

luacore.recipes.shaped({
    id = "mini_tech:charging_dock",
    output = "mini_tech:charging_dock",
    pattern = {
        "RCR",
        "DBD",
        "III",
    },
    key = {
        R = "minecraft:redstone_block",
        C = "mini_tech:carnotite_ingot",
        D = "minecraft:diamond",
        B = "mini_tech:reactor_casing",
        I = "minecraft:iron_ingot",
    },
})

-- 5. Portable Battery Tier 1 + Energy-Preserving Upgrades Tier 2 -> Tier 5!
--    When upgrading a battery on a Crafting Table, 100% of stored FE transfers directly into the new tier!
local function preserve_battery_energy(ctx)
    local total_fe = 0
    if ctx.grid then
        for i = 1, #ctx.grid do
            local st = ctx.grid[i]
            if st and not st.is_empty and st.energy > 0 then
                total_fe = total_fe + st.energy
            end
        end
    end
    if total_fe > 0 and ctx.result then
        ctx.result:set_energy(total_fe)
    end
    return ctx.result
end

luacore.recipes.shaped({
    id = "mini_tech:battery_t1",
    output = "mini_tech:battery_t1",
    pattern = {
        " R ",
        "ICI",
        "IRI",
    },
    key = {
        R = "minecraft:redstone",
        I = "minecraft:iron_ingot",
        C = "mini_tech:carnotite_ingot",
    },
})

luacore.recipes.shaped({
    id = "mini_tech:battery_t2_upgrade",
    output = "mini_tech:battery_t2",
    pattern = {
        "GCG",
        "GBG",
        "GCG",
    },
    key = {
        G = "minecraft:gold_ingot",
        C = "mini_tech:carnotite_ingot",
        B = "mini_tech:battery_t1",
    },
    modify_result = preserve_battery_energy,
})

luacore.recipes.shaped({
    id = "mini_tech:battery_t3_upgrade",
    output = "mini_tech:battery_t3",
    pattern = {
        "DCD",
        "DBD",
        "DCD",
    },
    key = {
        D = "minecraft:diamond",
        C = "mini_tech:carnotite_ingot",
        B = "mini_tech:battery_t2",
    },
    modify_result = preserve_battery_energy,
})

luacore.recipes.shaped({
    id = "mini_tech:battery_t4_upgrade",
    output = "mini_tech:battery_t4",
    pattern = {
        "AFA",
        "EBE",
        "AFA",
    },
    key = {
        A = "minecraft:amethyst_shard",
        F = "mini_tech:carnotite_fuel_rod",
        E = "minecraft:ender_pearl",
        B = "mini_tech:battery_t3",
    },
    modify_result = preserve_battery_energy,
})

luacore.recipes.shaped({
    id = "mini_tech:battery_t5_upgrade",
    output = "mini_tech:battery_t5",
    pattern = {
        "NFN",
        "FBF",
        "NSN",
    },
    key = {
        N = "minecraft:netherite_ingot",
        F = "mini_tech:carnotite_fuel_rod",
        S = "minecraft:nether_star",
        B = "mini_tech:battery_t4",
    },
    modify_result = preserve_battery_energy,
})

-- 6. 3D Energy Paxel & 3D Energy Armor Recipes
luacore.recipes.shaped({
    id = "mini_tech:energy_paxel",
    output = "mini_tech:energy_paxel",
    pattern = {
        "PAS",
        " B ",
        " C ",
    },
    key = {
        P = "minecraft:diamond_pickaxe",
        A = "minecraft:diamond_axe",
        S = "minecraft:diamond_shovel",
        B = "mini_tech:battery_t1",
        C = "mini_tech:carnotite_ingot",
    },
})

luacore.recipes.shaped({
    id = "mini_tech:energy_helmet",
    output = "mini_tech:energy_helmet",
    pattern = { "CIC", "I I" },
    key = { C = "mini_tech:carnotite_ingot", I = "minecraft:diamond" },
})

luacore.recipes.shaped({
    id = "mini_tech:energy_chestplate",
    output = "mini_tech:energy_chestplate",
    pattern = { "I I", "CBC", "III" },
    key = { C = "mini_tech:carnotite_ingot", I = "minecraft:diamond", B = "mini_tech:battery_t1" },
})

luacore.recipes.shaped({
    id = "mini_tech:energy_leggings",
    output = "mini_tech:energy_leggings",
    pattern = { "CIC", "I I", "I I" },
    key = { C = "mini_tech:carnotite_ingot", I = "minecraft:diamond" },
})

luacore.recipes.shaped({
    id = "mini_tech:energy_boots",
    output = "mini_tech:energy_boots",
    pattern = { "I I", "C C" },
    key = { C = "mini_tech:carnotite_ingot", I = "minecraft:diamond" },
})
