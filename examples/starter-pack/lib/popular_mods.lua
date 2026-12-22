-- Curated Declarative Recipe Schemas for Popular Mods!
-- Drop this file into `luacore/server_scripts/` (or `lib/`) to get clean, typed Lua recipe builders
-- AND bulk `replace_input` / `replace_output` support for third-party mods with ZERO Java addons!

local M = {}

function M.register_all()
    -- Create: Crushing
    luacore.recipes.register_schema("create:crushing", {
        description = "Create Crushing Wheels recipe",
        fields = {
            { key = "inputs", json_key = "ingredients", role = "INPUT_ITEM_LIST", required = true },
            { key = "outputs", json_key = "results", role = "OUTPUT_CHANCE_LIST", required = true },
            { key = "time", json_key = "processing_time", role = "INT", default = 150 },
        },
    })

    -- Create: Pressing
    luacore.recipes.register_schema("create:pressing", {
        description = "Create Mechanical Press recipe",
        fields = {
            { key = "inputs", json_key = "ingredients", role = "INPUT_ITEM_LIST", required = true },
            { key = "outputs", json_key = "results", role = "OUTPUT_CHANCE_LIST", required = true },
        },
    })

    -- Farmer's Delight: Cutting Board (MC 1.21.1 wrapped `item` result format!)
    luacore.recipes.register_schema("farmersdelight:cutting", {
        description = "Farmer's Delight Cutting Board recipe",
        fields = {
            { key = "inputs", json_key = "ingredients", role = "INPUT_ITEM_LIST", required = true },
            { key = "tool", json_key = "tool", role = "INPUT_ITEM", required = true },
            { key = "outputs", json_key = "result", role = "OUTPUT_WRAPPED_CHANCE_LIST", required = true },
        },
    })

    -- Mekanism: Enriching (MC 1.21.1 counted input format!)
    luacore.recipes.register_schema("mekanism:enriching", {
        description = "Mekanism Enrichment Chamber recipe",
        fields = {
            { key = "input", json_key = "input", role = "INPUT_COUNTED_ITEM", required = true },
            { key = "output", json_key = "output", role = "OUTPUT_ITEM", required = true },
        },
    })

    -- Powah: Energizing Orb
    luacore.recipes.register_schema("powah:energizing", {
        description = "Powah Energizing Orb recipe",
        fields = {
            { key = "inputs", json_key = "ingredients", role = "INPUT_ITEM_LIST", required = true },
            { key = "energy", json_key = "energy", role = "INT", default = 10000 },
            { key = "output", json_key = "result", role = "OUTPUT_ITEM", required = true },
        },
    })
end

return M
