--@priority: 10
-- Recipes & Tags Starter Script (reloads cleanly on `/luacore reload` or `/reload`)

luacore.events.on("server.recipes", function()
    -- Shaped crafting (idiomatic Lua table config)
    luacore.recipes.shaped({
        id = "my_pack:ruby_blade",
        output = "my_pack:ruby_blade",
        pattern = {
            " R ",
            " R ",
            " S ",
        },
        key = {
            R = "minecraft:diamond",
            S = "minecraft:blaze_rod",
        },
        -- Optional built-in progression stage gating:
        -- stage = "nether_tier",
    })

    -- Shapeless crafting with count prefixes & tags
    luacore.recipes.shapeless({
        output = "4x minecraft:torch",
        inputs = { "minecraft:coal", "#minecraft:logs" },
    })

    -- Blasting recipe
    luacore.recipes.blasting({
        input = "minecraft:raw_iron",
        output = "2x minecraft:iron_ingot",
        xp = 0.7,
        time = 80,
    })

    -- 1.21 4-argument Smithing Transform
    luacore.recipes.smithing({
        template = "minecraft:netherite_upgrade_smithing_template",
        base = "minecraft:diamond_sword",
        addition = "my_pack:orichalcum_ingot",
        output = "my_pack:ruby_blade",
    })

    -- Remove & bulk replace
    luacore.recipes.remove({ output = "minecraft:wooden_sword" })
    luacore.recipes.replace_input({ mod = "minecraft" }, "minecraft:stick", "#c:rods/wooden")
end)

luacore.events.on("server.tags", function()
    luacore.tags.add("item", "c:gems/crystal", "my_pack:crystal_berry")
    luacore.tags.add("block", "minecraft:climbable", "minecraft:tall_grass")
    -- Native regex matching!
    luacore.tags.add_matching("item", "my_pack:all_swords", ".*_sword$")
end)
