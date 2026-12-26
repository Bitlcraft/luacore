-- Mini-Tech: Carnotite Ores, Materials, Reactor Casing, Tool/Armor Tiers & Creative Tab

luacore.tool_tiers.register("mini_tech:energy_tier", {
    uses = 4096,
    speed = 12.0,
    attack_damage_bonus = 4.0,
    enchantment_value = 18,
    repair_ingredient = "mini_tech:carnotite_ingot",
})

luacore.armor_tiers.register("mini_tech:energy_armor_tier", {
    durability_multiplier = 42,
    slot_protections = { 3, 6, 8, 4 }, -- boots, leggings, chestplate, helmet
    toughness = 3.0,
    knockback_resistance = 0.15,
    enchantment_value = 18,
    repair_ingredient = "mini_tech:carnotite_ingot",
})

-- 1. Carnotite Ores (glowing uranium-vanadium crystals!)
luacore.blocks.register("mini_tech:carnotite_ore", {
    name = "<yellow>Carnotite Ore</yellow>",
    hardness = 3.2,
    resistance = 4.5,
    requires_tool = true,
    sound = "stone",
    light = 5,
    texture = "mini_tech:block/carnotite_ore",
    tags = { "#minecraft:mineable/pickaxe", "#minecraft:needs_iron_tool", "#c:ores" },
    item_tags = { "#c:ores", "#c:ores/carnotite" },
    tab = "mini_tech:main",
})

luacore.blocks.register("mini_tech:deepslate_carnotite_ore", {
    name = "<yellow>Deepslate Carnotite Ore</yellow>",
    hardness = 4.6,
    resistance = 5.5,
    requires_tool = true,
    sound = "deepslate",
    light = 5,
    texture = "mini_tech:block/deepslate_carnotite_ore",
    tags = { "#minecraft:mineable/pickaxe", "#minecraft:needs_iron_tool", "#c:ores" },
    item_tags = { "#c:ores", "#c:ores/carnotite" },
    tab = "mini_tech:main",
})

-- 2. Reactor Casing (3x3 multiblock frame block for Tri-Core Reactor!)
luacore.blocks.register("mini_tech:reactor_casing", {
    name = "<aqua>Tri-Core Reactor Casing</aqua>",
    hardness = 4.5,
    resistance = 12.0,
    requires_tool = true,
    sound = "metal",
    light = 3,
    texture = "mini_tech:block/reactor_casing",
    tags = { "#minecraft:mineable/pickaxe", "#minecraft:needs_iron_tool" },
    tab = "mini_tech:main",
})

-- 3. Carnotite Materials
luacore.items.register("mini_tech:raw_carnotite", {
    name = "<yellow>Raw Carnotite</yellow>",
    rarity = "uncommon",
    texture = "mini_tech:item/raw_carnotite",
    tags = { "#c:raw_materials", "#c:raw_materials/carnotite" },
    tab = "mini_tech:main",
    tooltips = {
        "<gray>Radioactive uranium-vanadium mineral mined from Carnotite Ore</gray>",
        "<gray>or dropped by Carnotite-Irradiated Zombies.</gray>",
    },
})

luacore.items.register("mini_tech:carnotite_ingot", {
    name = "<yellow><bold>Carnotite Ingot</bold></yellow>",
    rarity = "uncommon",
    texture = "mini_tech:item/carnotite_ingot",
    tags = { "#c:ingots", "#c:ingots/carnotite" },
    tab = "mini_tech:main",
})

luacore.items.register("mini_tech:carnotite_fuel_rod", {
    name = "<green><bold>Carnotite Fuel Rod</bold></green>",
    rarity = "rare",
    glow = true,
    burn_time = 6400,
    texture = "mini_tech:item/carnotite_fuel_rod",
    tab = "mini_tech:main",
    tooltips = {
        "<green>High-density nuclear fission fuel for the Tri-Core Reactor.</green>",
        "<gray>Burns for 4,000 ticks at +400 FE/t (+1.6M FE total).</gray>",
    },
})

-- 4. Dedicated Mini-Tech Creative Tab
luacore.tabs.register("mini_tech:main", {
    name = "<aqua><bold>Mini-Tech</bold></aqua>",
    icon = "mini_tech:tricore_reactor",
    items = {
        "mini_tech:tricore_reactor",
        "mini_tech:reactor_casing",
        "mini_tech:charging_dock",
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
        "mini_tech:carnotite_ore",
        "mini_tech:deepslate_carnotite_ore",
        "mini_tech:raw_carnotite",
        "mini_tech:carnotite_ingot",
        "mini_tech:carnotite_fuel_rod",
        "mini_tech:carnotite_zombie_spawn_egg",
    },
})
