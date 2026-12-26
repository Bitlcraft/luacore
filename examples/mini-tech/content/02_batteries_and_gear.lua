-- Mini-Tech: Custom Curios/Trinkets `battery` Slot, 5 Portable Battery Tiers,
-- 3D Energy Paxel (Pickaxe + Axe + Shovel), and 3D Energy Armor!

-- 1. Register dedicated Curios (NeoForge) & Trinkets (Fabric) `battery` slot!
luacore.curios.register_slot("battery", {
    name = "Portable Battery",
    trinket_group = "chest",
    size = 1,
    order = 42,
    icon = "mini_tech:textures/gui/slot_battery.png",
})

-- 2. Register 5 Portable Battery Tiers (Tier 1 -> Tier 5 Quantum)
--    All equip into the custom `battery` Curios/Trinkets slot with a 3D back-mounted pack!
local battery_defs = {
    { id = "mini_tech:battery_t1", name = "<aqua>Basic Portable Battery</aqua>",               cap = 50000,    color = "#00E5FF", rarity = "common",   glow = false, tier_txt = "Tier I · 500 FE/t transfer" },
    { id = "mini_tech:battery_t2", name = "<green>Hardened Portable Battery</green>",          cap = 250000,   color = "#2EE88A", rarity = "uncommon", glow = false, tier_txt = "Tier II · 2,000 FE/t transfer" },
    { id = "mini_tech:battery_t3", name = "<blue><bold>Reinforced Portable Battery</bold></blue>", cap = 1000000, color = "#38A3FF", rarity = "rare",   glow = false, tier_txt = "Tier III · 8,000 FE/t transfer" },
    { id = "mini_tech:battery_t4", name = "<light_purple><bold>Resonant Portable Battery</bold></light_purple>", cap = 4000000, color = "#C77DFF", rarity = "rare", glow = true, tier_txt = "Tier IV · 32,000 FE/t transfer" },
    { id = "mini_tech:battery_t5", name = "<yellow><bold>Carnotite Quantum Battery</bold></yellow>", cap = 16000000, color = "#D8FF2A", rarity = "epic", glow = true, tier_txt = "Tier V · 128,000 FE/t transfer" },
}

for idx, b in ipairs(battery_defs) do
    luacore.items.register(b.id, {
        type = "basic",
        name = b.name,
        rarity = b.rarity,
        glow = b.glow,
        fire_resistant = idx >= 4,
        max_stack_size = 1,
        energy_capacity = b.cap,
        energy_bar_color = b.color,
        texture = "mini_tech:item/battery_t" .. tostring(idx),
        tab = "mini_tech:main",
        tooltips = {
            "<gray>" .. b.tier_txt .. "</gray>",
            "<dark_aqua>Equip in Curios/Trinkets Battery slot to auto-charge armor & paxel.</dark_aqua>",
            "<green>Upgrading on a Crafting Table preserves 100% stored FE!</green>",
        },
        curio = {
            slot = "battery",
            equip_from_use = true,
            drop_rule = "keep",
            render_3d = true,
            model_3d = "mini_tech:item/portable_battery.bbmodel",
            attach_bone = "body",
            offset = { 0.0, 0.24, 0.22 },
            scale = 0.68,
            on_equip = function(ctx)
                if not ctx.is_client and ctx.player then
                    ctx.player:actionbar("<aqua>⚡ Portable Battery online (" .. b.tier_txt .. ")</aqua>")
                end
            end,
        },
    })
end

-- 3. 3D Blockbench Energy Paxel (Pickaxe + Axe + Shovel 3-in-1 powered by FE!)
luacore.items.register("mini_tech:energy_paxel", {
    type = "paxel",
    tier = "mini_tech:energy_tier",
    name = "<aqua><bold>Plasma Energy Paxel</bold></aqua>",
    rarity = "epic",
    fire_resistant = true,
    attack_damage = 9.0,
    attack_speed = -2.4,
    energy_capacity = 500000,
    energy_bar_color = "#00E5FF",
    texture = "mini_tech:item/energy_paxel",
    model_3d = "mini_tech:item/energy_paxel.bbmodel",
    tags = { "#minecraft:pickaxes", "#minecraft:axes", "#minecraft:shovels" },
    tab = "mini_tech:main",
    tooltips = {
        "<aqua>3-in-1 Pickaxe · Axe · Shovel powered by Forge Energy.</aqua>",
        "<gray>Auto-recharges from equipped Portable Battery or Charging Dock.</gray>",
    },
})

-- 4. 3D Blockbench Energy Armor Set (absorbs wear via FE & auto-recharges!)
local armor_pieces = {
    { id = "mini_tech:energy_helmet",     type = "helmet",     name = "<aqua><bold>Aegis Energy Visor</bold></aqua>",       tex = "mini_tech:item/energy_helmet",     extra_attr = { attribute = "minecraft:generic.max_health", amount = 2.0, operation = "add_value", slot = "head" } },
    { id = "mini_tech:energy_chestplate", type = "chestplate", name = "<aqua><bold>Aegis Energy Chestplate</bold></aqua>",  tex = "mini_tech:item/energy_chestplate", extra_attr = { attribute = "minecraft:generic.max_health", amount = 4.0, operation = "add_value", slot = "chest" } },
    { id = "mini_tech:energy_leggings",   type = "leggings",   name = "<aqua><bold>Aegis Energy Leggings</bold></aqua>",    tex = "mini_tech:item/energy_leggings",   extra_attr = { attribute = "minecraft:generic.movement_speed", amount = 0.08, operation = "add_multiplied_base", slot = "legs" } },
    { id = "mini_tech:energy_boots",      type = "boots",      name = "<aqua><bold>Aegis Energy Thruster Boots</bold></aqua>", tex = "mini_tech:item/energy_boots",   extra_attr = { attribute = "minecraft:generic.safe_fall_distance", amount = 6.0, operation = "add_value", slot = "feet" } },
}

for _, p in ipairs(armor_pieces) do
    luacore.items.register(p.id, {
        type = p.type,
        tier = "mini_tech:energy_armor_tier",
        name = p.name,
        rarity = "rare",
        fire_resistant = true,
        energy_capacity = 250000,
        energy_bar_color = "#00E5FF",
        texture = p.tex,
        armor_model = "mini_tech:armor/energy_armor.bbmodel",
        tab = "mini_tech:main",
        attributes = { p.extra_attr },
        tooltips = {
            "<aqua>Powered Titanium Armor — absorbs durability wear using FE.</aqua>",
            "<gray>Auto-recharges from equipped Portable Battery or Charging Dock.</gray>",
        },
    })
end
