-- Shared helper module loaded anywhere via: local helpers = require("helpers")
local M = {}

M.MODPACK_PREFIX = "<gold>[LuaCore Pack]</gold> "

function M.announce(player, message)
    player:tell(M.MODPACK_PREFIX .. message)
end

function M.register_metal_set(metal_id, display_name)
    luacore.items.register("my_pack:" .. metal_id .. "_ingot", {
        name = display_name .. " Ingot",
        rarity = "uncommon",
        tags = { "#c:ingots", "#c:ingots/" .. metal_id },
    })

    luacore.blocks.register("my_pack:" .. metal_id .. "_block", {
        name = "Block of " .. display_name,
        hardness = 5.0,
        resistance = 6.0,
        requires_tool = true,
        sound = "metal",
        map_color = "metal",
        block_tags = { "#minecraft:mineable/pickaxe", "#minecraft:needs_iron_tool" },
    })
end

return M
