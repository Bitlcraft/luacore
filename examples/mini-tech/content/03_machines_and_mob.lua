-- Mini-Tech: 3-in-1 Animated 3D Tri-Core 3x3x3 Multiblock Reactor (with real 3x3x3 proxy hitboxes!),
-- 3D Charging Dock, Interactive GUIs, and 3D Carnotite-Irradiated Zombie Mob!

local elib = require("energy_lib")

--- Places the 26 invisible solid structural proxy blocks across the 3x3x3 volume
--- (dx = -1..1, dy = 0..2, dz = -1..1, excluding center (0,0,0)) so the entire 3x3x3
--- 3D reactor model has real solid collision & click hitboxes on every cell!
local function ensure_multiblock_hitboxes(level, core_pos)
    for dy = 0, 2 do
        local part_id = (dy == 2) and "mini_tech:tricore_part_top" or "mini_tech:tricore_part"
        for dx = -1, 1 do
            for dz = -1, 1 do
                if not (dx == 0 and dy == 0 and dz == 0) then
                    local p = core_pos:offset(dx, dy, dz)
                    local b = level:get_block(p)
                    if b and (b.is_air or b.id == "minecraft:air" or b.id == "minecraft:cave_air") then
                        level:set_block(p, part_id)
                        local pbe = level:get_block(p).be
                        if pbe then
                            pbe.data.cx = core_pos.x
                            pbe.data.cy = core_pos.y
                            pbe.data.cz = core_pos.z
                            pbe.data.linked = 1
                            pbe:mark_dirty()
                        end
                    elseif b and (b.id == "mini_tech:tricore_part" or b.id == "mini_tech:tricore_part_top") and b.be then
                        if (b.be.data.linked or 0) == 0 then
                            b.be.data.cx = core_pos.x
                            b.be.data.cy = core_pos.y
                            b.be.data.cz = core_pos.z
                            b.be.data.linked = 1
                            b.be:mark_dirty()
                        end
                    end
                end
            end
        end
    end
end

--- Checks whether the 3x3 base directly below core_pos (8 Reactor Casings + Magma/Lava/Casing center)
--- OR built-in cube-assembled thermo mode is active!
local function scan_tricore_multiblock(level, pos, be)
    local casings = 0
    for dx = -1, 1 do
        for dz = -1, 1 do
            if not (dx == 0 and dz == 0) then
                local b = level:get_block(pos:offset(dx, -1, dz))
                if b and b.id == "mini_tech:reactor_casing" then
                    casings = casings + 1
                end
            end
        end
    end
    local cube_assembled = (be and (be.data.cube_assembled or 0) == 1)
    local formed = (casings == 8) or cube_assembled
    if cube_assembled and casings < 8 then
        casings = 8
    end

    -- Thermo source directly below center (0,-1,0) OR stored from 3x3x3 cube assembly
    local thermo_base = 0
    local center_below = level:get_block(pos:below(1))
    if center_below then
        if center_below.id == "minecraft:lava" then
            thermo_base = 120
        elseif center_below.id == "minecraft:magma_block" then
            thermo_base = 80
        elseif center_below.id == "minecraft:fire" or center_below.id == "minecraft:soul_fire" then
            thermo_base = 40
        end
    end
    if thermo_base == 0 and be and (be.data.builtin_thermo or 0) > 0 then
        thermo_base = math.floor(be.data.builtin_thermo)
    end

    local water_cooled = false
    for _, off in ipairs({ {2, -1, 0}, {-2, -1, 0}, {0, -1, 2}, {0, -1, -2}, {2, 0, 0}, {-2, 0, 0}, {0, 0, 2}, {0, 0, -2} }) do
        local nb = level:get_block(pos:offset(off[1], off[2], off[3]))
        if nb and nb.id == "minecraft:water" then
            water_cooled = true
            break
        end
    end
    if water_cooled and thermo_base > 0 then
        thermo_base = math.floor(thermo_base * 1.5)
    end
    return formed, thermo_base, water_cooled, casings
end

-- 0. Invisible Solid Structural Proxy Hitbox Blocks (form the real 3x3x3 physical hitbox!)
local function register_proxy_part(block_id, boxes)
    luacore.blocks.register(block_id, {
        name = "<aqua>Tri-Core Reactor Structure</aqua>",
        hardness = 5.0,
        resistance = 16.0,
        requires_tool = true,
        sound = "metal",
        light = 4,
        opaque = false,
        no_item = true,
        no_drops = true,
        model = "mini_tech:block/empty_hitbox",
        boxes = boxes,
        tags = { "#minecraft:mineable/pickaxe" },
        block_entity = {
            tick_interval = 40,
            default_data = { cx = 0, cy = 0, cz = 0, linked = 0 },
        },
        on_right_click = function(ctx)
            if ctx.is_client or not ctx.be or not ctx.player or not ctx.level then return end
            if (ctx.be.data.linked or 0) == 1 then
                local master_pos = ctx.pos:offset(
                    math.floor(ctx.be.data.cx) - ctx.pos.x,
                    math.floor(ctx.be.data.cy) - ctx.pos.y,
                    math.floor(ctx.be.data.cz) - ctx.pos.z
                )
                local master = ctx.level:get_block(master_pos)
                if master and master.id == "mini_tech:tricore_reactor" then
                    ctx.player:open_menu("mini_tech:tricore_menu", master_pos)
                    return true
                end
            end
        end,
        on_server_tick = function(ctx)
            if not ctx.be or not ctx.level then return end
            if (ctx.be.data.linked or 0) == 1 then
                local master_pos = ctx.pos:offset(
                    math.floor(ctx.be.data.cx) - ctx.pos.x,
                    math.floor(ctx.be.data.cy) - ctx.pos.y,
                    math.floor(ctx.be.data.cz) - ctx.pos.z
                )
                local master = ctx.level:get_block(master_pos)
                if not master or master.id ~= "mini_tech:tricore_reactor" then
                    ctx.level:set_block(ctx.pos, "minecraft:air")
                end
            end
        end,
    })
end

register_proxy_part("mini_tech:tricore_part",     { { 0, 0, 0, 16, 16, 16 } })
register_proxy_part("mini_tech:tricore_part_top", { { 0, 0, 0, 16, 6, 16 } })

-- Cleanly dismantle the entire 3x3x3 reactor + all 26 proxy hitboxes immediately when the controller OR any proxy part is broken!
local function clear_reactor_proxies(level, core_pos)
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

luacore.events.on("block.broken", "mini_tech:tricore_reactor", function(e)
    if e.level and e.pos then
        clear_reactor_proxies(e.level, e.pos)
    end
end)

for _, proxy_id in ipairs({ "mini_tech:tricore_part", "mini_tech:tricore_part_top" }) do
    luacore.events.on("block.broken", proxy_id, function(e)
        if not e.level or not e.pos then return end
        local blk = e.level:get_block(e.pos)
        if blk and blk.be and (blk.be.data.linked or 0) == 1 then
            local master_pos = e.pos:offset(
                math.floor(blk.be.data.cx) - e.pos.x,
                math.floor(blk.be.data.cy) - e.pos.y,
                math.floor(blk.be.data.cz) - e.pos.z
            )
            local master = e.level:get_block(master_pos)
            if master and master.id == "mini_tech:tricore_reactor" then
                e.level:set_block(master_pos, "minecraft:air")
                clear_reactor_proxies(e.level, master_pos)
            end
        end
    end)
end

-- 1. Tri-Core Reactor Interactive Menu (Fuel Slot + Direct Charge Slot + Live Status!)
luacore.menus.register("mini_tech:tricore_menu", {
    title = "<aqua><bold>Tri-Core 3-in-1 Reactor</bold></aqua>",
    width = 176,
    height = 172,
    player_inventory = true,
    panels = {
        { x = 8, y = 16, w = 160, h = 64, color = "#AA0F1522", border = "#FF2A4A7F" },
    },
    slots = {
        { index = 0, x = 40,  y = 36, kind = "input" },
        { index = 1, x = 132, y = 36, kind = "input" },
    },
    bars = {
        { id = "energy", kind = "energy",   x = 14, y = 20, w = 12, h = 54, color = "#00E5FF" },
        { id = "fuel",   kind = "progress", x = 66, y = 40, w = 54, h = 10, color = "#D8FF2A", data_key = "fuel_pct", max_value = 100 },
    },
    labels = {
        { x = 36, y = 21, text = "<yellow>Nuclear Fuel</yellow>", scale = 0.85 },
        { x = 120, y = 21, text = "<aqua>Charge</aqua>", scale = 0.85 },
        { x = 36, y = 60, text = "<gray>Solar + Fission + Thermo</gray>", scale = 0.8 },
    },
    buttons = {
        { id = "inspect", x = 66, y = 55, w = 54, h = 16, label = "Status" },
    },
    on_button = function(ctx)
        if ctx.button_id == "inspect" and ctx.be and ctx.player then
            local d = ctx.be.data
            local formed_str = (d.formed == 1) and "<green>FORMED (3x3x3)</green>" or ("<red>INCOMPLETE (" .. tostring(math.floor(d.casings or 0)) .. "/8 Casings below)</red>")
            ctx.player:tell("<aqua>[Tri-Core]</aqua> " .. formed_str
                .. " | <yellow>Solar:</yellow> " .. tostring(math.floor(d.solar_fe or 0))
                .. " | <green>Nuclear:</green> " .. tostring(math.floor(d.nuclear_fe or 0))
                .. " | <gold>Thermo:</gold> " .. tostring(math.floor(d.thermo_fe or 0))
                .. " FE/t | <aqua>Buffer:</aqua> " .. elib.format_fe(ctx.be.energy) .. " / " .. elib.format_fe(ctx.be.energy_capacity) .. " FE")
        end
    end,
})

-- 2. Tri-Core 3-in-1 Animated 3D Multiblock Reactor Block (Master Core at bottom-center of 3x3x3!)
luacore.blocks.register("mini_tech:tricore_reactor", {
    name = "<aqua><bold>Tri-Core 3-in-1 Reactor</bold></aqua>",
    hardness = 5.0,
    resistance = 16.0,
    requires_tool = true,
    sound = "metal",
    light = 13,
    opaque = false,
    model_3d = "mini_tech:block/tricore_reactor.bbmodel",
    tags = { "#minecraft:mineable/pickaxe", "#minecraft:needs_iron_tool" },
    tab = "mini_tech:main",
    boxes = { { 0, 0, 0, 16, 16, 16 } },
    block_entity = {
        tick_interval = 10,
        inventory_slots = 2,
        energy_capacity = 5000000,
        energy_max_receive = 0,
        energy_max_extract = 64000,
        menu = "mini_tech:tricore_menu",
        default_data = {
            formed = 0, casings = 0, cube_assembled = 0, builtin_thermo = 0,
            fuel_ticks = 0, fuel_max = 1, fuel_pct = 0,
            solar_fe = 0, nuclear_fe = 0, thermo_fe = 0, fe_rate = 0
        },
    },
    on_server_tick = function(ctx)
        local be = ctx.be
        local level = ctx.level
        local pos = ctx.pos
        if not be or not level then return end

        -- Guarantee full 3x3x3 solid proxy hitboxes around this reactor at all times!
        ensure_multiblock_hitboxes(level, pos)

        local formed, thermo_fe, water_cooled, casings = scan_tricore_multiblock(level, pos, be)
        local cfg = (luacore.mod and luacore.mod.config) or {}
        local solar_cfg = cfg.solar_fe_per_tick or 60
        local nuclear_cfg = cfg.nuclear_fe_per_tick or 400
        local thermo_scale = (cfg.thermo_fe_per_tick or 120) / 120.0

        local solar_fe = 0
        local nuclear_fe = 0
        local actual_thermo = math.floor(thermo_fe * thermo_scale)

        if formed then
            -- 1. Solar Canopy check (above the 3x3x3 canopy slab at dy = +3!)
            if level.is_day and not level.is_raining and level:can_see_sky(pos:above(3)) then
                solar_fe = solar_cfg
            end

            -- 2. Nuclear Fission Core check (consumes Carnotite Fuel Rod / Ingot / Raw Carnotite in Slot 0)
            local fuel_ticks = math.floor(be.data.fuel_ticks or 0)
            local fuel_max = math.max(1, math.floor(be.data.fuel_max or 1))
            if fuel_ticks <= 0 then
                local slot0 = be:get_item(0)
                if slot0 and not slot0.is_empty then
                    if slot0.id == "mini_tech:carnotite_fuel_rod" then
                        slot0:shrink(1)
                        fuel_ticks = 4000
                        fuel_max = 4000
                    elseif slot0.id == "mini_tech:carnotite_ingot" or slot0.id == "mini_tech:raw_carnotite" then
                        slot0:shrink(1)
                        fuel_ticks = 900
                        fuel_max = 900
                    end
                end
            end
            if fuel_ticks > 0 then
                fuel_ticks = math.max(0, fuel_ticks - 10)
                nuclear_fe = nuclear_cfg
            end
            be.data.fuel_ticks = fuel_ticks
            be.data.fuel_max = fuel_max
            be.data.fuel_pct = math.floor((fuel_ticks * 100) / fuel_max)
        else
            actual_thermo = 0
        end

        local total_fe_per_tick = solar_fe + nuclear_fe + actual_thermo
        if total_fe_per_tick > 0 then
            -- Use generate_energy (internal generation bypasses cable energy_max_receive = 0!)
            be:generate_energy(total_fe_per_tick * 10)
            be:play_animation("active", 1.0 + math.min(1.5, total_fe_per_tick / 400.0))
        else
            be:play_animation("idle", 0.6)
        end

        -- Direct Charge Slot 1 (charge any Portable Battery / Paxel / Energy Armor dropped in!)
        local charge_item = be:get_item(1)
        if charge_item and not charge_item.is_empty and charge_item.max_energy > 0 and be.energy > 0 then
            local can_take = math.min(be.energy, 64000)
            local accepted = charge_item:receive_energy(can_take)
            if accepted > 0 then
                be:extract_energy(accepted)
            end
        end

        -- Push FE to adjacent Charging Docks & energy machines touching ANY side of the 3x3x3 structure!
        be:push_energy(64000)
        for dy = -1, 0 do
            for dx = -2, 2 do
                for dz = -2, 2 do
                    if be.energy <= 0 then break end
                    if math.abs(dx) == 2 or math.abs(dz) == 2 then
                        local nb = level:get_block(pos:offset(dx, dy, dz))
                        if nb and nb.id == "mini_tech:charging_dock" and nb.be then
                            local sent = nb.be:receive_energy(math.min(be.energy, 64000))
                            if sent > 0 then
                                be:extract_energy(sent)
                            end
                        end
                    end
                end
            end
        end

        be.data.formed = formed and 1 or 0
        be.data.casings = casings
        be.data.solar_fe = solar_fe
        be.data.nuclear_fe = nuclear_fe
        be.data.thermo_fe = actual_thermo
        be.data.fe_rate = total_fe_per_tick
        be:mark_dirty()
    end,
})

-- 3. 3D Charging Dock Menu & BlockEntity (4 GUI Charge Slots + Wireless Walk-On Pad!)
luacore.menus.register("mini_tech:dock_menu", {
    title = "<aqua><bold>Energy Charging Dock</bold></aqua>",
    width = 176,
    height = 166,
    player_inventory = true,
    panels = {
        { x = 8, y = 16, w = 160, h = 58, color = "#AA0F1522", border = "#FF00A8E8" },
    },
    slots = {
        { index = 0, x = 44,  y = 34, kind = "input" },
        { index = 1, x = 68,  y = 34, kind = "input" },
        { index = 2, x = 92,  y = 34, kind = "input" },
        { index = 3, x = 116, y = 34, kind = "input" },
    },
    bars = {
        { id = "energy", kind = "energy", x = 14, y = 20, w = 12, h = 50, color = "#00E5FF" },
    },
    labels = {
        { x = 42, y = 20, text = "<aqua>Drop Batteries, Paxel or Armor</aqua>", scale = 0.85 },
        { x = 42, y = 58, text = "<gray>Or stand on the pad for wireless charge!</gray>", scale = 0.78 },
    },
})

luacore.blocks.register("mini_tech:charging_dock", {
    name = "<aqua><bold>Energy Charging Dock</bold></aqua>",
    hardness = 3.5,
    resistance = 10.0,
    requires_tool = true,
    sound = "metal",
    light = 9,
    opaque = false,
    model_3d = "mini_tech:block/charging_dock.bbmodel",
    tags = { "#minecraft:mineable/pickaxe", "#minecraft:needs_iron_tool" },
    tab = "mini_tech:main",
    boxes = { { 0, 0, 0, 16, 6, 16 } },
    block_entity = {
        tick_interval = 10,
        inventory_slots = 4,
        energy_capacity = 2000000,
        energy_max_receive = 64000,
        energy_max_extract = 64000,
        menu = "mini_tech:dock_menu",
    },
    on_server_tick = function(ctx)
        local be = ctx.be
        if not be or be.energy <= 0 then return end

        for slot = 0, 3 do
            if be.energy <= 0 then break end
            local st = be:get_item(slot)
            if st and not st.is_empty and st.max_energy > 0 then
                local need = st.max_energy - st.energy
                if need > 0 then
                    local give = math.min(need, be.energy, 80000)
                    local acc = st:receive_energy(give)
                    if acc > 0 then
                        be:extract_energy(acc)
                    end
                end
            end
        end
    end,
})

-- 4. Custom 3D Animated Mob: Carnotite-Irradiated Zombie (drops Raw Carnotite!)
luacore.entities.register("mini_tech:carnotite_zombie", {
    archetype = "monster",
    name = "<green><bold>Carnotite-Irradiated Zombie</bold></green>",
    width = 0.65,
    height = 2.0,
    scale = 1.0,
    xp = 12,
    model = "mini_tech:entity/carnotite_zombie.bbmodel",
    attributes = {
        max_health = 32.0,
        movement_speed = 0.25,
        attack_damage = 5.5,
        armor = 3.0,
        follow_range = 28.0,
    },
    spawn_egg = {
        enabled = true,
        primary = "#44663A",
        secondary = "#E0FF2E",
        texture = "mini_tech:item/carnotite_zombie_spawn_egg",
        tab = "mini_tech:main",
    },
    biome_spawns = {
        { biomes = { "#minecraft:is_overworld" }, weight = 22, min = 1, max = 3, category = "monster" },
    },
    loot = {
        { item = "mini_tech:raw_carnotite", chance = 1.0, min = 1, max = 3 },
        { item = "mini_tech:carnotite_fuel_rod", chance = 0.12, min = 1, max = 1 },
    },
    on_attack = function(ctx)
        if ctx.target then
            ctx.target:add_effect("minecraft:glowing", 100, 0)
        end
    end,
})
