-- =============================================================================
-- LuaCore 3D Blockbench Models, Custom Entities, Boss Abilities, Fluids & Portals!
-- Zero external dependencies (no GeckoLib required!) — works natively AND in Server Plugin Mode!
-- =============================================================================

-- 1. Custom Armor Tier + 3D Blockbench Wearable Crown (`ruby_crown.bbmodel`)
luacore.armor_tiers.register("my_pack:ruby_armor", {
    durability_multiplier = 35,
    slot_protections = { 3, 6, 8, 4 }, -- boots, leggings, chestplate, helmet
    toughness = 2.5,
    knockback_resistance = 0.1,
})

luacore.items.register("my_pack:ruby_crown", {
    type = "helmet",
    tier = "my_pack:ruby_armor",
    name = "<gold><bold>Crown of Embers</bold></gold>",
    rarity = "epic",
    glow = true,
    fire_resistant = true,
    model_3d = "my_pack:item/ruby_crown.bbmodel",
    armor_model = "my_pack:item/ruby_crown.bbmodel",
    tab = "my_pack:showcase_tab",
    tooltips = {
        "<gray>3D Blockbench wearable armor rendered natively by LuaCore.</gray>",
    },
    attributes = {
        { attribute = "minecraft:generic.max_health", amount = 4.0, operation = "add_value", slot = "head" },
    },
})

-- 2. Custom 3D Homing Fire Projectile (`ember_bolt.bbmodel`)
luacore.entities.register("my_pack:ember_bolt", {
    archetype = "projectile",
    name = "Ember Bolt",
    width = 0.45,
    height = 0.45,
    model = "my_pack:entity/ember_bolt.bbmodel",
    projectile = {
        damage = 8.0,
        gravity = 0.01,
        speed = 1.6,
        pierce = 0,
        homing = true,
        homing_strength = 0.14,
        lifespan = 160,
        fire_seconds = 4.0,
        explosion_radius = 0.0,
        trail_particle = "minecraft:flame",
        hit_sound = "minecraft:entity.blaze.hurt",
    },
    on_hit_entity = function(ctx)
        if ctx.target then
            ctx.target:set_on_fire(5)
        end
    end,
})

-- 3. Staff that fires our 3D `my_pack:ember_bolt` projectile on right-click!
luacore.items.register("my_pack:ember_staff", {
    type = "basic",
    name = "<gold><bold>Ember Scepter</bold></gold>",
    durability = 512,
    rarity = "rare",
    glow = true,
    projectile = "my_pack:ember_bolt",
    tab = "my_pack:showcase_tab",
    texture_pixels = {
        palette = { ["."] = "transparent", ["O"] = "#FF6A00", ["Y"] = "#FFE066", ["W"] = "#5C3A21", ["G"] = "#D4AF37" },
        rows = {
            "............OO..",
            "...........OYYO.",
            "..........OYYYO.",
            "...........OYYO.",
            "..........GGGO..",
            ".........GW.G...",
            "........GW......",
            ".......GW.......",
            "......GW........",
            ".....GW.........",
            "....GW..........",
            "...GW...........",
            "..GW............",
            ".GG.............",
            "................",
            "................",
        },
    },
    tooltips = {
        "<gold>Right-click to launch a homing 3D Ember Bolt!</gold>",
        "<gray>Also ignites Ruby Gate portals made of Orichalcum Blocks.</gray>",
    },
})

-- 4. Custom 3D Animated Boss Mob (`ember_golem.bbmodel`) with Molang + BossBar + Abilities + Spawn Egg!
luacore.entities.register("my_pack:ember_golem", {
    archetype = "boss",
    name = "<red><bold>Ember Golem</bold></red>",
    width = 1.1,
    height = 2.5,
    scale = 1.0,
    fire_immune = true,
    persistent = true,
    xp = 120,
    model = "my_pack:entity/ember_golem.bbmodel",
    attributes = {
        max_health = 180.0,
        movement_speed = 0.24,
        attack_damage = 11.0,
        armor = 8.0,
        knockback_resistance = 0.85,
        follow_range = 32.0,
    },
    boss_bar = {
        enabled = true,
        title = "<red><bold>Ember Golem, Warden of Orichalcum</bold></red>",
        color = "red",
        overlay = "notched_10",
    },
    spawn_egg = {
        enabled = true,
        primary = "#3D2B2E",
        secondary = "#FF6A00",
    },
    biome_spawns = {
        { biomes = { "#minecraft:is_nether" }, weight = 4, min = 1, max = 1, category = "monster" },
    },
    abilities = {
        {
            id = "ember_volley",
            cooldown = 90,
            windup = 20,
            anim = "roar",
            min_range = 4.0,
            max_range = 24.0,
            sound = "minecraft:entity.blaze.shoot",
            projectile = "my_pack:ember_bolt",
            projectile_speed = 1.5,
            on_cast = function(ctx)
                if ctx.target then
                    ctx.entity:shoot_projectile("my_pack:ember_bolt", 1.7)
                end
            end,
        },
        {
            id = "magma_enrage",
            cooldown = 160,
            windup = 15,
            anim = "roar",
            phase_max_hp = 0.5, -- Phase 2 only (below 50% HP)!
            range = 16.0,
            sound = "minecraft:entity.ravager.roar",
            on_cast = function(ctx)
                ctx.entity:add_effect("minecraft:speed", 120, 1)
                ctx.entity:add_effect("minecraft:strength", 120, 0)
            end,
        },
    },
    loot = {
        { item = "my_pack:ruby_blade", chance = 1.0, min = 1, max = 1 },
        { item = "my_pack:crystal_berry", chance = 1.0, min = 3, max = 6 },
    },
})

-- 5. Custom Tamable Companion Animal (`crystal_wisp`)
luacore.entities.register("my_pack:crystal_wisp", {
    archetype = "tamable",
    name = "<aqua>Crystal Wisp</aqua>",
    width = 0.6,
    height = 0.8,
    model = "my_pack:entity/ember_bolt.bbmodel",
    attributes = {
        max_health = 30.0,
        movement_speed = 0.30,
        attack_damage = 5.0,
    },
    spawn_egg = {
        enabled = true,
        primary = "#00D2FF",
        secondary = "#A8F0FF",
    },
    tamable = {
        tame_items = { "my_pack:crystal_berry" },
        breed_items = { "my_pack:crystal_berry" },
        heal_items = { "my_pack:crystal_berry" },
        heal_amount = 8.0,
    },
})

-- 6. Custom 3D Animated BlockEntity (`arcane_pedestal.bbmodel` with floating Molang crystal!)
luacore.blocks.register("my_pack:arcane_pedestal", {
    name = "<gold>Arcane Pedestal</gold>",
    hardness = 3.0,
    resistance = 8.0,
    sound = "amethyst",
    light = 12,
    opaque = false,
    model_3d = "my_pack:block/arcane_pedestal.bbmodel",
    tab = "my_pack:showcase_tab",
    boxes = { { 2, 0, 2, 14, 13, 14 } },
    block_entity = {
        tick_interval = 40,
        inventory_slots = 1,
        energy_capacity = 25000,
        default_data = { charges = 0 },
    },
    on_right_click = function(ctx)
        if not ctx.is_client and ctx.be then
            local charges = (ctx.be.data.charges or 0) + 1
            ctx.be.data.charges = charges
            ctx.be:mark_dirty()
            ctx.player:actionbar("<gold>Arcane Pedestal resonance: " .. tostring(charges) .. "</gold>")
        end
    end,
})

-- 7. Real Custom Slab Block
luacore.blocks.register("my_pack:orichalcum_slab", {
    type = "slab",
    name = "Orichalcum Slab",
    hardness = 4.0,
    resistance = 6.0,
    sound = "metal",
    texture = "my_pack:block/orichalcum_block",
    tab = "my_pack:showcase_tab",
})

-- 8. Real Custom Fluid (`FlowingFluid` + `LiquidBlock` + `BucketItem` on NeoForge & Fabric!)
luacore.fluids.register("my_pack:molten_orichalcum", {
    preset = "thick",
    name = "Molten Orichalcum",
    tint = "#00F5D4",
    light = 14,
    temperature = 1400,
    viscosity = 4000,
    tick_rate = 20,
})

-- 9. Real Custom Cross-Dimension Portal (Build a frame of Orichalcum Blocks, ignite with Ember Scepter!)
luacore.portals.register("my_pack:ruby_gate", {
    frame_block = "my_pack:orichalcum_block",
    ignition_item = "my_pack:ember_staff",
    destination = "minecraft:the_nether",
    return_dimension = "minecraft:overworld",
    tint = "#E61C42",
    flat = false,
    after_teleport = function(ctx)
        if ctx.entity and ctx.entity.is_player then
            ctx.entity:actionbar("<red>Crossed the Ruby Gate into " .. ctx.to_dimension .. "!</red>")
        end
    end,
})

-- 10. Optional Curios API (NeoForge) / Trinkets (Fabric) 3D Wearable Accessory!
luacore.curios.register_slot("necklace", { size = 1 })

luacore.items.register("my_pack:ember_amulet", {
    type = "basic",
    name = "<gold><bold>Amulet of the Ember Core</bold></gold>",
    rarity = "epic",
    glow = true,
    fire_resistant = true,
    model_3d = "my_pack:entity/ember_bolt.bbmodel",
    tab = "my_pack:showcase_tab",
    tooltips = {
        "<gold>Equip in a Curios / Trinkets Necklace slot!</gold>",
        "<gray>Grants +6 Max Health, Piglin neutrality, Fortune +1, and periodic Fire Resistance.</gray>",
    },
    curio = {
        slot = "necklace",
        equip_from_use = true,
        tick_interval = 60,
        drop_rule = "keep",
        makes_piglins_neutral = true,
        fortune = 1,
        render_3d = true,
        attach_bone = "body",
        offset = { 0.0, 0.22, -0.22 },
        scale = 0.42,
        attributes = {
            { attribute = "minecraft:generic.max_health", amount = 6.0, operation = "add_value" },
        },
        on_equip = function(ctx)
            if not ctx.is_client and ctx.player then
                ctx.player:actionbar("<gold>Ember Amulet attuned!</gold>")
            end
        end,
        on_tick = function(ctx)
            if not ctx.is_client and ctx.entity then
                ctx.entity:add_effect("minecraft:fire_resistance", 100, 0)
            end
        end,
    },
})

-- 11. Custom Creative Tab collecting all 3D & Entity showcase items!
luacore.tabs.register("my_pack:showcase_tab", {
    name = "<gold>LuaCore 3D Showcase</gold>",
    icon = "my_pack:ember_staff",
    items = {
        "my_pack:ruby_crown",
        "my_pack:ember_staff",
        "my_pack:ember_amulet",
        "my_pack:arcane_pedestal",
        "my_pack:orichalcum_slab",
        "my_pack:ember_golem_spawn_egg",
        "my_pack:crystal_wisp_spawn_egg",
        "my_pack:molten_orichalcum_bucket",
    },
})
