-- Mini-Tech: Portable Battery Auto-Charging, Wireless Charging Dock Pad,
-- Full-Left-Edge Shimmering FE HUD, Energy Armor Wear Absorption & `/minitech` Demo Kit!

local elib = require("energy_lib")

local hud_cache = {} -- [player_uuid] = { visible = bool, energy = int, cap = int, tier = int }

--- Transfers FE from a source battery stack into a rechargeable item stack
local function transfer_to_item(battery, target, max_step)
    if not battery or not target or target.is_empty then return 0 end
    if not elib.is_rechargeable_gear(target.id) then return 0 end
    local need = target.max_energy - target.energy
    if need <= 0 or battery.energy <= 0 then return 0 end
    local amt = math.min(need, battery.energy, max_step)
    if amt <= 0 then return 0 end
    local taken = battery:extract_energy(amt)
    if taken > 0 then
        target:receive_energy(taken)
    end
    return taken
end

--- Wireless walk-on Charging Dock pad: checks the block at player feet or 1 block below
local function tick_wireless_dock_pad(player)
    local level = player.level
    if not level then return end
    local pos = player.pos
    local dock_be = nil
    for _, check_pos in ipairs({ pos, pos:below(1) }) do
        local blk = level:get_block(check_pos)
        if blk and blk.id == "mini_tech:charging_dock" and blk.be then
            dock_be = blk.be
            break
        end
    end
    if not dock_be or dock_be.energy <= 0 then return end

    local charged_any = 0
    -- 1. Charge equipped Portable Battery (Curios/Trinkets or inventory)
    local bat = elib.find_player_battery(player)
    if bat and not bat.is_empty and bat.max_energy > bat.energy and dock_be.energy > 0 then
        local give = math.min(bat.max_energy - bat.energy, dock_be.energy, 80000)
        local acc = bat:receive_energy(give)
        if acc > 0 then
            dock_be:extract_energy(acc)
            charged_any = charged_any + acc
        end
    end
    -- 2. Charge equipped Energy Armor
    local armor = player.armor
    if armor then
        for i = 1, #armor do
            if dock_be.energy <= 0 then break end
            local piece = armor[i]
            if piece and not piece.is_empty and elib.is_rechargeable_gear(piece.id) then
                local need = piece.max_energy - piece.energy
                if need > 0 then
                    local acc = piece:receive_energy(math.min(need, dock_be.energy, 25000))
                    if acc > 0 then
                        dock_be:extract_energy(acc)
                        charged_any = charged_any + acc
                    end
                end
            end
        end
    end
    -- 3. Charge Energy Paxel in inventory
    local inv = player.inventory
    if inv then
        for slot = 0, inv.size - 1 do
            if dock_be.energy <= 0 then break end
            local st = inv:get_item(slot)
            if st and not st.is_empty and st.id == "mini_tech:energy_paxel" then
                local need = st.max_energy - st.energy
                if need > 0 then
                    local acc = st:receive_energy(math.min(need, dock_be.energy, 40000))
                    if acc > 0 then
                        dock_be:extract_energy(acc)
                        charged_any = charged_any + acc
                    end
                end
            end
        end
    end

    if charged_any > 0 then
        dock_be:mark_dirty()
        player:actionbar("<aqua>⚡ Charging Dock Pad: +" .. elib.format_fe(charged_any) .. " FE</aqua>")
    end
end

--- Syncs the Full-Left-Edge Shimmering FE HUD + centered right-adjacent FE readout
local function update_battery_hud(player, battery, meta)
    local cfg = (luacore.mod and luacore.mod.config) or {}
    local enabled = (cfg.enable_battery_hud ~= false)
    local uuid = player.uuid
    local prev = hud_cache[uuid]

    if not enabled or not battery or not meta then
        if prev and prev.visible then
            player:hud_remove("mini_tech:battery_rail")
            player:hud_remove("mini_tech:battery_text")
            player:hud_remove("mini_tech:battery_tier")
            hud_cache[uuid] = { visible = false }
        end
        return
    end

    local stored = battery.energy
    local cap = math.max(1, battery.max_energy > 0 and battery.max_energy or meta.cap)
    if prev and prev.visible and prev.energy == stored and prev.cap == cap and prev.tier == meta.tier then
        return
    end

    local ratio = math.max(0.0, math.min(1.0, stored / cap))
    local col_top = meta.top
    local col_bot = meta.bot
    if ratio < 0.15 then
        col_top = "#FFFF4D4D"
        col_bot = "#FFB8002E"
    elseif ratio < 0.35 then
        col_top = "#FFFFD166"
        col_bot = "#FFFF7B00"
    end

    -- 1. Thin shimmering full-height vertical FE rail hugging the ENTIRE left side of the screen!
    player:hud_set("mini_tech:battery_rail", {
        type = "vbar",
        x = 0,
        y = 0,
        w = 5,
        height_pct = 1.0,
        align_x = "left",
        align_y = "top",
        z = 5,
        progress = ratio,
        color = col_top,
        color_bottom = col_bot,
        shimmer = true,
    })

    -- 2. Crisp FE unit readout centered vertically slightly to the right of the strip!
    local pct_int = math.floor(ratio * 100 + 0.5)
    player:hud_set("mini_tech:battery_text", {
        type = "text",
        x = 9,
        y = -8,
        align_x = "left",
        align_y = "center",
        z = 6,
        scale = 0.92,
        shadow = true,
        text = "<aqua><bold>⚡ " .. elib.format_fe(stored) .. "</bold></aqua> <gray>FE</gray>",
    })

    player:hud_set("mini_tech:battery_tier", {
        type = "text",
        x = 9,
        y = 2,
        align_x = "left",
        align_y = "center",
        z = 6,
        scale = 0.72,
        shadow = true,
        text = "<dark_aqua>T" .. tostring(meta.tier) .. " " .. meta.name .. " · " .. tostring(pct_int) .. "%</dark_aqua>",
    })

    hud_cache[uuid] = { visible = true, energy = stored, cap = cap, tier = meta.tier }
end

-- Main Server Tick (every 10 ticks = 2x/sec): Auto-Charge Gear, Wireless Dock Pad & Battery HUD!
luacore.events.on("server.tick", function(e)
    local server = e.server
    if not server or (server.tick_count % 10) ~= 0 then return end

    for _, player in ipairs(server.players) do
        -- 1. Wireless walk-on Charging Dock pad
        tick_wireless_dock_pad(player)

        -- 2. Portable Battery auto-charge -> Energy Armor & Energy Paxel
        local battery, meta = elib.find_player_battery(player)
        if battery and meta and battery.energy > 0 then
            local budget = meta.rate * 10 -- per 10-tick pulse
            local armor = player.armor
            if armor then
                for i = 1, #armor do
                    if budget <= 0 or battery.energy <= 0 then break end
                    budget = budget - transfer_to_item(battery, armor[i], budget)
                end
            end
            local inv = player.inventory
            if inv and budget > 0 and battery.energy > 0 then
                for slot = 0, inv.size - 1 do
                    if budget <= 0 or battery.energy <= 0 then break end
                    local st = inv:get_item(slot)
                    if st and not st.is_empty and st.id == "mini_tech:energy_paxel" then
                        budget = budget - transfer_to_item(battery, st, budget)
                    end
                end
            end
        end

        -- 3. Update Left-Edge Shimmering Battery HUD
        update_battery_hud(player, battery, meta)
    end
end)

-- Energy Armor Durability Absorption: when a player takes damage, spend FE instead of breaking armor!
luacore.events.on("entity.hurt", function(e)
    local ent = e.entity
    if not ent or not ent.is_player then return end
    local armor = ent.armor
    if not armor then return end
    for i = 1, #armor do
        local piece = armor[i]
        if piece and not piece.is_empty and elib.is_rechargeable_gear(piece.id) and piece.energy >= 200 then
            piece:extract_energy(200)
            if piece.damage > 0 then
                piece.damage = 0
            end
        end
    end
end)

-- Clean HUD cache on disconnect
luacore.events.on("player.logged_out", function(e)
    if e.player then
        hud_cache[e.player.uuid] = nil
    end
end)

-- Showcase Helper Command (`/minitech`): gives a ready-to-test starter kit (fully charged Battery T1, Paxel, Armor, Reactor + 8 Casings + Dock + Fuel Rods!)
luacore.commands.basic("minitech", function(e)
    local p = e.player
    if not p then return end
    p:give("mini_tech:tricore_reactor")
    p:give("8x mini_tech:reactor_casing")
    p:give("mini_tech:charging_dock")
    p:give("16x mini_tech:carnotite_fuel_rod")
    p:give({ id = "mini_tech:battery_t1", data = { energy = 38500 } })
    p:give({ id = "mini_tech:energy_paxel", data = { energy = 420000 } })
    p:give({ id = "mini_tech:energy_helmet", data = { energy = 250000 } })
    p:give({ id = "mini_tech:energy_chestplate", data = { energy = 250000 } })
    p:give({ id = "mini_tech:energy_leggings", data = { energy = 250000 } })
    p:give({ id = "mini_tech:energy_boots", data = { energy = 250000 } })
    p:give("mini_tech:carnotite_zombie_spawn_egg")
    p:tell("<aqua><bold>[Mini-Tech]</bold></aqua> <green>Showcase kit granted! Build a 3x3 ring of Reactor Casings with Lava in the center, place the Tri-Core Reactor on top, and equip the Portable Battery!</green>")
end)
