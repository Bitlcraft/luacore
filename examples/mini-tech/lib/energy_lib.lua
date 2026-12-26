-- Mini-Tech shared FE energy helpers & tier definitions
local M = {}

M.BATTERY_TIERS = {
    ["mini_tech:battery_t1"] = { tier = 1, name = "Basic",     cap = 50000,    rate = 500,   top = "#FF00E5FF", bot = "#FF0077FF" },
    ["mini_tech:battery_t2"] = { tier = 2, name = "Hardened",  cap = 250000,   rate = 2000,  top = "#FF2EE88A", bot = "#FF00A896" },
    ["mini_tech:battery_t3"] = { tier = 3, name = "Reinforced",cap = 1000000,  rate = 8000,  top = "#FF38A3FF", bot = "#FF3A0CA3" },
    ["mini_tech:battery_t4"] = { tier = 4, name = "Resonant",  cap = 4000000,  rate = 32000, top = "#FFC77DFF", bot = "#FF7B2CBF" },
    ["mini_tech:battery_t5"] = { tier = 5, name = "Quantum",   cap = 16000000, rate = 128000,top = "#FFD8FF2A", bot = "#FF00E5FF" },
}

M.GEAR_CAPS = {
    ["mini_tech:energy_paxel"]      = 500000,
    ["mini_tech:energy_helmet"]     = 250000,
    ["mini_tech:energy_chestplate"] = 250000,
    ["mini_tech:energy_leggings"]   = 250000,
    ["mini_tech:energy_boots"]      = 250000,
}

function M.is_battery(id)
    return M.BATTERY_TIERS[id] ~= nil
end

function M.is_rechargeable_gear(id)
    return M.GEAR_CAPS[id] ~= nil
end

function M.is_any_energy_item(id)
    return M.BATTERY_TIERS[id] ~= nil or M.GEAR_CAPS[id] ~= nil
end

function M.format_fe(n)
    n = math.floor(n or 0)
    if n >= 1000000 then
        return string.format("%.2fM", n / 1000000)
    elseif n >= 10000 then
        return string.format("%.1fk", n / 1000)
    end
    local s = tostring(n)
    local out = s:reverse():gsub("(%d%d%d)", "%1,"):reverse():gsub("^,", "")
    return out
end

--- Finds the highest-tier Portable Battery equipped in the Curios/Trinkets `battery` slot,
--- or falls back to scanning the player's inventory if Curios/Trinkets is not installed.
function M.find_player_battery(player)
    if not player then return nil, nil end

    -- 1. Prefer dedicated Curios / Trinkets `battery` slot!
    if player.get_curios then
        local ok, curios = pcall(function() return player:get_curios("battery") end)
        if ok and curios then
            for i = 1, #curios do
                local st = curios[i]
                if st and not st.is_empty and M.BATTERY_TIERS[st.id] then
                    return st, M.BATTERY_TIERS[st.id]
                end
            end
        end
    end

    -- 2. Graceful fallback: check hotbar/inventory if Curios/Trinkets isn't installed
    local inv = player.inventory
    if inv then
        local bestStack, bestMeta = nil, nil
        for i = 0, inv.size - 1 do
            local st = inv:get_item(i)
            if st and not st.is_empty then
                local meta = M.BATTERY_TIERS[st.id]
                if meta and (not bestMeta or meta.tier > bestMeta.tier) then
                    bestStack = st
                    bestMeta = meta
                end
            end
        end
        if bestStack then
            return bestStack, bestMeta
        end
    end
    return nil, nil
end

return M
