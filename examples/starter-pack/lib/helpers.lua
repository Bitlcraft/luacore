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
        texture_pixels = {
            palette = { ["."] = "transparent", ["D"] = "#2C6B5E", ["M"] = "#4FD1B5", ["L"] = "#B5FFF0" },
            rows = {
                "................",
                "................",
                "................",
                "................",
                "......MMMMMM....",
                "....MMLLLLLLM...",
                "...MLLMMMMMLMD..",
                "..MLMMMMMMMMMD..",
                "..MMMMMMMMMMMD..",
                "..DMMMMMMMMMDD..",
                "...DDDDDDDDDD...",
                "................",
                "................",
                "................",
                "................",
                "................",
            },
        },
    })

    luacore.blocks.register("my_pack:" .. metal_id .. "_block", {
        name = "Block of " .. display_name,
        hardness = 5.0,
        resistance = 6.0,
        requires_tool = true,
        sound = "metal",
        map_color = "metal",
        block_tags = { "#minecraft:mineable/pickaxe", "#minecraft:needs_iron_tool" },
        texture_pixels = {
            palette = { ["D"] = "#22574C", ["M"] = "#45BFA6", ["L"] = "#A3F7E5" },
            rows = {
                "LLLLLLLLLLLLLLLD",
                "LMMMMMMMMMMMMMMD",
                "LMLLLLLLLLLLLMDD",
                "LMLMMMMMMMMMLMDD",
                "LMLMDDDDDDMMLMDD",
                "LMLMDMMMMDMMLMDD",
                "LMLMDMLLMDMMLMDD",
                "LMLMDMLLMDMMLMDD",
                "LMLMDMMMMDMMLMDD",
                "LMLMDDDDDDMMLMDD",
                "LMLMMMMMMMMMLMDD",
                "LMLLLLLLLLLLLMDD",
                "LMMMMMMMMMMMMMDD",
                "LMMMMMMMMMMMMMDD",
                "LMMMMMMMMMMMMMDD",
                "DDDDDDDDDDDDDDDD",
            },
        },
    })

    luacore.blocks.register("my_pack:" .. metal_id .. "_ore", {
        name = display_name .. " Ore",
        hardness = 3.5,
        resistance = 3.5,
        requires_tool = true,
        sound = "stone",
        map_color = "stone",
        block_tags = { "#minecraft:mineable/pickaxe", "#minecraft:needs_iron_tool" },
        texture_pixels = {
            palette = { ["S"] = "#7A7A7A", ["D"] = "#5E5E5E", ["L"] = "#929292", ["M"] = "#45BFA6", ["B"] = "#A3F7E5" },
            rows = {
                "SDSSLSSSDSSLSSSD",
                "DSSSLSDSSSSDSSLS",
                "SSLMBSDSSSDSSLSD",
                "SDMMBMDSSLSSSDSS",
                "SSSDMDSSSSSDSSLS",
                "DSSSSDSSSSLBMDSS",
                "SSLSSSSSDMMBMSSD",
                "SDSSSSLSSDMMDSSS",
                "SSSDSSSSSDSSSLSD",
                "DSSLBMDSSSSDSSSS",
                "SSMMBMSSSLSSSDSS",
                "SDDMDDSSSSSDSSLS",
                "SSSSSSDLSSSDMMBD",
                "DSSSLSSSSSDMMBMS",
                "SSLSDSSSDSSDMDSD",
                "SDSSSDSSLSSSSSDS",
            },
        },
    })
end

return M
