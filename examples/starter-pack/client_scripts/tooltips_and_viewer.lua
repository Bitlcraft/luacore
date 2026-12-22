-- Client-side Tooltips, Unified Recipe Viewer (JEI/REI/EMI), and Full Lang Overrides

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

-- 2. Unified Recipe Viewer (works on JEI, REI, and EMI from one API!)
luacore.recipe_viewer.info("my_pack:ruby_blade", {
    "Crafted in a Crafting Table or Smithing Table.",
    "Ignites targets for 5 seconds and heals on right-click.",
})

-- 3. Full Lang Overrides (overrides BOTH new and existing vanilla/mod translation keys!)
luacore.lang.set("en_us", "item.minecraft.stick", "Trusty Wooden Rod")
