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
