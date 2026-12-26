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

-- =============================================================================
-- Tri-Core 3x3x3 Multiblock Auto-Assembly (Right-click 3x3x3 Casing Cube OR 3x3 Ring!)
-- + Clean 3x3x3 Proxy Hitbox Teardown when ANY part is broken!
-- =============================================================================
local function clear_3x3x3_proxies(level, core_pos)
    for dy = 0, 2 do
        for dx = -1, 1 do
            for dz = -1, 1 do
                if not (dx == 0 and dy == 0 and dz == 0) then
                    local p = core_pos:offset(dx, dy, dz)
                    local b = level:get_block(p)
                    if b and (b.id == "mini_tech:tricore_part" or b.id == "mini_tech:tricore_part_top") then
                        level:set_block(p, "minecraft:air")
                    end
                end
            end
        end
    end
end

local function spawn_3x3x3_reactor_at(level, core_pos, cube_assembled, builtin_thermo, player)
    -- Clear 3x3x3 volume and install master core + 26 solid proxy hitboxes!
    for dy = 0, 2 do
        local part_id = (dy == 2) and "mini_tech:tricore_part_top" or "mini_tech:tricore_part"
        for dx = -1, 1 do
            for dz = -1, 1 do
                local p = core_pos:offset(dx, dy, dz)
                if dx == 0 and dy == 0 and dz == 0 then
                    level:set_block(p, "mini_tech:tricore_reactor")
                else
                    level:set_block(p, part_id)
                    local pbe = level:get_block(p).be
                    if pbe then
                        pbe.data.cx = core_pos.x
                        pbe.data.cy = core_pos.y
                        pbe.data.cz = core_pos.z
                        pbe.data.linked = 1
                        pbe:mark_dirty()
                    end
                end
            end
        end
    end
    local mbe = level:get_block(core_pos).be
    if mbe then
        mbe.data.cube_assembled = cube_assembled and 1 or 0
        mbe.data.builtin_thermo = builtin_thermo or 0
        mbe.data.formed = 1
        mbe:mark_dirty()
    end
    if player then
        player:play_sound("minecraft:block.beacon.activate", 1.0, 1.15)
        player:actionbar("<aqua><bold>⚡ Tri-Core 3x3x3 Multiblock Reactor Assembled!</bold></aqua>")
    end
end

--- Checks if a 3x3x3 Reactor Casing cube (26 outer casings + REQUIRED Magma/Lava core) contains `clicked_pos`
local function try_assemble_3x3x3_cube(level, clicked_pos, player, holding_empty)
    -- Search candidate bottom-center positions (cx, y0, cz) within [-1..1, -2..0, -1..1] of clicked_pos
    for ox = -1, 1 do
        for oy = -2, 0 do
            for oz = -1, 1 do
                local base_center = clicked_pos:offset(ox, oy, oz)
                local valid_shell = true
                local thermo = 0
                local has_thermo_core = false
                for dy = 0, 2 do
                    for dx = -1, 1 do
                        for dz = -1, 1 do
                            local b = level:get_block(base_center:offset(dx, dy, dz))
                            if dx == 0 and dy == 1 and dz == 0 then
                                -- Center of the 3x3x3 cube MUST be Magma or Lava (or Casing ONLY if bottom-center is Magma/Lava)
                                if not b then valid_shell = false; break end
                                if b.id == "minecraft:lava" then
                                    thermo = math.max(thermo, 120)
                                    has_thermo_core = true
                                elseif b.id == "minecraft:magma_block" then
                                    thermo = math.max(thermo, 80)
                                    has_thermo_core = true
                                elseif b.id ~= "mini_tech:reactor_casing" and not b.is_air and b.id ~= "minecraft:air" then
                                    valid_shell = false; break
                                end
                            elseif dx == 0 and dy == 0 and dz == 0 then
                                -- Bottom center can be Casing, Magma, or Lava
                                if not b then valid_shell = false; break end
                                if b.id == "minecraft:lava" then
                                    thermo = math.max(thermo, 120)
                                    has_thermo_core = true
                                elseif b.id == "minecraft:magma_block" then
                                    thermo = math.max(thermo, 80)
                                    has_thermo_core = true
                                elseif b.id ~= "mini_tech:reactor_casing" then
                                    valid_shell = false; break
                                end
                            else
                                if not b or b.id ~= "mini_tech:reactor_casing" then
                                    valid_shell = false; break
                                end
                            end
                        end
                        if not valid_shell then break end
                    end
                    if not valid_shell then break end
                end
                if valid_shell then
                    if has_thermo_core then
                        spawn_3x3x3_reactor_at(level, base_center, true, thermo, player)
                        return true
                    elseif holding_empty and player then
                        player:actionbar("<yellow>3x3x3 Reactor Casing cube needs a Magma Block or Lava in the center!</yellow>")
                        return true
                    end
                end
            end
        end
    end
    return false
end

--- Checks if a flat 3x3 ring (8 Reactor Casings + REQUIRED Magma/Lava center) contains `clicked_pos`,
--- and auto-assembles the 3x3x3 Tri-Core Reactor directly on top of the ring!
--- Only triggers when holding empty hand or Tri-Core Reactor (never while placing Casings/blocks!).
local function try_assemble_flat_ring(level, clicked_pos, player, held_item)
    local is_empty = (not held_item) or held_item.is_empty
    local is_reactor = held_item and (not held_item.is_empty) and held_item.id == "mini_tech:tricore_reactor"
    if not is_empty and not is_reactor then
        return false
    end

    for ox = -1, 1 do
        for oz = -1, 1 do
            local ring_center = clicked_pos:offset(ox, 0, oz)
            local cb = level:get_block(ring_center)
            -- Center of flat 3x3 ring MUST be Magma Block or Lava (NEVER Reactor Casing!)
            if cb and (cb.id == "minecraft:magma_block" or cb.id == "minecraft:lava") then
                local casings = 0
                for dx = -1, 1 do
                    for dz = -1, 1 do
                        if not (dx == 0 and dz == 0) then
                            local nb = level:get_block(ring_center:offset(dx, 0, dz))
                            if nb and nb.id == "mini_tech:reactor_casing" then
                                casings = casings + 1
                            end
                        end
                    end
                end
                if casings == 8 then
                    -- Ensure 3x3x3 space directly above the ring is clear (air)
                    local core_pos = ring_center:above(1)
                    local clear = true
                    for dy = 0, 2 do
                        for dx = -1, 1 do
                            for dz = -1, 1 do
                                local ab = level:get_block(core_pos:offset(dx, dy, dz))
                                if ab and not (ab.is_air or ab.id == "minecraft:air" or ab.id == "minecraft:cave_air") then
                                    clear = false; break
                                end
                            end
                            if not clear then break end
                        end
                        if not clear then break end
                    end
                    if clear then
                        -- In survival requires holding/having Tri-Core Reactor; in creative empty hand or reactor works!
                        local can_build = is_reactor or player.is_creative or player:has_item("mini_tech:tricore_reactor", 1)
                        if can_build then
                            if not player.is_creative then
                                player:remove_item("mini_tech:tricore_reactor", 1)
                            end
                            local thermo = (cb.id == "minecraft:lava") and 120 or 80
                            spawn_3x3x3_reactor_at(level, core_pos, false, thermo, player)
                            return true
                        else
                            player:actionbar("<yellow>3x3 Reactor Base detected! Hold a Tri-Core Reactor and right-click (or build a 3x3x3 Casing cube with Magma inside).</yellow>")
                            return true
                        end
                    end
                end
            end
        end
    end
    return false
end

-- Right-click Reactor Casing OR center Magma Block to auto-assemble the 3x3x3 Tri-Core Reactor!
for _, target_blk in ipairs({ "mini_tech:reactor_casing", "minecraft:magma_block" }) do
    luacore.events.on("block.right_clicked", target_blk, function(e)
        if not e.player or not e.block then return end
        local level = e.player.level
        if not level or level.is_client then return end
        local holding_empty = (not e.item) or e.item.is_empty
        if try_assemble_3x3x3_cube(level, e.block.pos, e.player, holding_empty) then
            e:cancel()
            return
        end
        if try_assemble_flat_ring(level, e.block.pos, e.player, e.item) then
            e:cancel()
            return
        end
    end)
end

-- Cleanly disassemble ALL 26 proxy hitboxes when breaking the master core OR any proxy part!
luacore.events.on("block.broken", "mini_tech:tricore_reactor", function(e)
    if not e.player or not e.pos then return end
    local level = e.player.level
    if level and not level.is_client then
        clear_3x3x3_proxies(level, e.pos)
    end
end)

for _, part_id in ipairs({ "mini_tech:tricore_part", "mini_tech:tricore_part_top" }) do
    luacore.events.on("block.broken", part_id, function(e)
        if not e.player or not e.pos then return end
        local level = e.player.level
        if not level or level.is_client then return end
        local b = level:get_block(e.pos)
        if b and b.be and (b.be.data.linked or 0) == 1 then
            local master_pos = e.pos:offset(
                math.floor(b.be.data.cx) - e.pos.x,
                math.floor(b.be.data.cy) - e.pos.y,
                math.floor(b.be.data.cz) - e.pos.z
            )
            clear_3x3x3_proxies(level, master_pos)
            local master = level:get_block(master_pos)
            if master and master.id == "mini_tech:tricore_reactor" then
                level:set_block(master_pos, "minecraft:air")
                if not e.player.is_creative then
                    e.player:give("mini_tech:tricore_reactor")
                end
            end
        end
    end)
end

-- Showcase Helper Command (`/minitech`): gives a ready-to-test starter kit (fully charged Battery T1, Paxel, Armor, 26 Reactor Casings + Magma for 3x3x3 Multiblock, Dock & Fuel Rods!)
luacore.commands.basic("minitech", function(e)
    local p = e.player
    if not p then return end
    p:give("26x mini_tech:reactor_casing")
    p:give("minecraft:magma_block")
    p:give("mini_tech:tricore_reactor")
    p:give("mini_tech:charging_dock")
    p:give("16x mini_tech:carnotite_fuel_rod")
    p:give({ id = "mini_tech:battery_t1", data = { energy = 38500 } })
    p:give({ id = "mini_tech:energy_paxel", data = { energy = 420000 } })
    p:give({ id = "mini_tech:energy_helmet", data = { energy = 250000 } })
    p:give({ id = "mini_tech:energy_chestplate", data = { energy = 250000 } })
    p:give({ id = "mini_tech:energy_leggings", data = { energy = 250000 } })
    p:give({ id = "mini_tech:energy_boots", data = { energy = 250000 } })
    p:give("mini_tech:carnotite_zombie_spawn_egg")
    p:tell("<aqua><bold>[Mini-Tech]</bold></aqua> <green>Showcase kit granted! Build a 3x3x3 Reactor Casing cube with Magma inside (or a flat 3x3 ring) and right-click to assemble the Tri-Core Reactor!</green>")
end)
