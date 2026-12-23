-- Client-side Tooltips (Static & Dynamic), Unified Recipe Viewer (JEI/REI/EMI), Keybinds, and Full Lang Overrides

-- 1. Declarative Tooltips (supports Shift/Ctrl/Alt/Advanced/Creative/Stages)
luacore.tooltips.add("minecraft:diamond", {
    "<aqua>Tip: Hold Shift to inspect LuaCore crafting hints.</aqua>",
})

luacore.tooltips.modify("minecraft:diamond", {
    when = { shift = true },
    add = {
        "<gold>Used to forge the Ruby Flameblade!</gold>",
    },
})

-- Dynamic live-computed tooltip callback!
luacore.tooltips.dynamic("my_pack:ruby_blade", function(ctx)
    if ctx.shift then
        ctx.add("<red>Live Durability: " .. tostring(ctx.item.max_damage - ctx.item.damage) .. " / " .. tostring(ctx.item.max_damage) .. "</red>")
    else
        ctx.add("<dark_gray>Hold [Shift] for live stats</dark_gray>")
    end
end)

-- 2. Unified Recipe Viewer (works on JEI, REI, and EMI from one API!)
luacore.recipe_viewer.info("my_pack:ruby_blade", {
    "<red><bold>Ruby Flameblade</bold></red>",
    "Crafted in a Crafting Table or Smithing Table.",
    "Ignites targets for 5 seconds and heals on right-click.",
})
luacore.recipe_viewer.info("my_pack:ember_staff", {
    "<gold><bold>Ember Scepter</bold></gold>",
    "Fires a homing 3D Blockbench Ember Bolt projectile.",
    "Right-click an Orichalcum Block frame to ignite a Ruby Gate portal!",
})
luacore.recipe_viewer.hide("minecraft:wooden_hoe")

-- Custom JEI Category for our LuaCore BlockEntity machine (`my_pack:ruby_infuser`)!
luacore.recipe_viewer.register_category("my_pack:ruby_infuser", {
    title = "<red><bold>Ruby Infusion</bold></red>",
    icon = "my_pack:ruby_infuser",
    catalysts = { "my_pack:ruby_infuser" },
    width = 148,
    height = 60,
    slots = {
        { id = "in_a", role = "input",  x = 18,  y = 18 },
        { id = "in_b", role = "input",  x = 40,  y = 18 },
        { id = "out",  role = "output", x = 112, y = 18 },
    },
    arrows = {
        { kind = "arrow", x = 72, y = 19, duration = 60 },
    },
    labels = {
        { x = 74, y = 46, text = "<gold>{energy} FE</gold>  <gray>({time}s)</gray>", centered = true },
    },
})

luacore.recipe_viewer.add_recipe("my_pack:ruby_infuser", {
    id = "my_pack:infuse_ruby_blade",
    slots = {
        in_a = "minecraft:diamond_sword",
        in_b = "4x my_pack:crystal_berry",
        out  = "my_pack:ruby_blade",
    },
    data = { energy = "2,500", time = "3.0" },
})

luacore.recipe_viewer.add_recipe("my_pack:ruby_infuser", {
    id = "my_pack:infuse_ember_amulet",
    inputs = { "minecraft:gold_ingot", "2x my_pack:orichalcum_ingot" },
    outputs = { "my_pack:ember_amulet" },
    data = { energy = "5,000", time = "5.0" },
})

-- 3. Custom Client Keybind (`V` = GLFW 86)
luacore.keybinds.register("key.my_pack.inspect_status", {
    key = 86,
    category = "key.categories.luacore",
    on_press = function(ctx)
        ctx.player:actionbar("<aqua>[LuaCore Keybind] Ready! HP: " .. tostring(math.floor(ctx.player.health)) .. "</aqua>")
    end,
})

-- 4. Full Lang Overrides (overrides BOTH new and existing vanilla/mod translation keys!)
luacore.lang.set("en_us", "item.minecraft.stick", "Trusty Wooden Rod")
