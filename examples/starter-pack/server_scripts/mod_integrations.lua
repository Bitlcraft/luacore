-- Cross-Mod Recipe Schema Integrations (ZERO Java addons required!)
-- Automatically registers real recipes for Farmer's Delight, Mekanism, Create, and Powah
-- whenever those mods are installed, PLUS tests MoreJS hooks & Recipe Stage gating!

local popular = require("popular_mods")

luacore.events.on("server.recipes", function()
    popular.register_all()

    -- 1. Farmer's Delight: Cutting Board (cut Diamond Block with any knife -> 4x Crystal Berry + 2x Diamond!)
    if luacore.platform.is_mod_loaded("farmersdelight") then
        luacore.recipes.use_schema("farmersdelight:cutting", {
            id = "my_pack:fd_cut_diamond_block",
            inputs = { "minecraft:diamond_block" },
            tool = "#c:tools/knife",
            outputs = { "4x my_pack:crystal_berry", "2x minecraft:diamond" },
        })
    end

    -- 2. Mekanism: Enrichment Chamber (enrich Amethyst Shard -> Orichalcum Ingot!)
    if luacore.platform.is_mod_loaded("mekanism") then
        luacore.recipes.use_schema("mekanism:enriching", {
            id = "my_pack:mek_enrich_orichalcum",
            input = "minecraft:amethyst_shard",
            output = "my_pack:orichalcum_ingot",
        })
    end

    -- 3. Create: Mechanical Press & Crushing Wheels
    if luacore.platform.is_mod_loaded("create") then
        luacore.recipes.use_schema("create:pressing", {
            id = "my_pack:create_press_orichalcum",
            inputs = { "minecraft:coal_block" },
            outputs = { "my_pack:orichalcum_ingot" },
        })
        luacore.recipes.use_schema("create:crushing", {
            id = "my_pack:create_crush_gold",
            inputs = { "minecraft:raw_gold" },
            outputs = { "2x my_pack:orichalcum_ingot", "50% my_pack:crystal_berry" },
            time = 120,
        })
    end

    -- 4. Powah: Energizing Orb
    if luacore.platform.is_mod_loaded("powah") then
        luacore.recipes.use_schema("powah:energizing", {
            id = "my_pack:powah_energize_orichalcum",
            inputs = { "minecraft:iron_ingot", "minecraft:redstone" },
            energy = 5000,
            output = "my_pack:orichalcum_ingot",
        })
    end

    -- 5. Recipe Stage Gating test (`stage = "master_smith"` blocks crafting until `/luacore stage add @s master_smith`)
    luacore.recipes.shaped({
        id = "my_pack:staged_diamond_block",
        output = "minecraft:diamond_block",
        pattern = {
            "BB",
            "BB",
        },
        key = {
            B = "minecraft:copper_ingot",
        },
        stage = "master_smith",
    })
end)

-- 6. Extra MoreJS Gameplay Hooks (Axe Stripping + Potion Brewing!)
luacore.gameplay.add_strippable("minecraft:cobblestone", "minecraft:stone")
luacore.gameplay.add_brewing("minecraft:awkward", "my_pack:crystal_berry", "minecraft:strong_regeneration")
