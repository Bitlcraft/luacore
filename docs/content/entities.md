# Custom Entities, Bosses, Projectiles & Hybrid AI

LuaCore includes a complete, **Dual-Engine Custom Entity Engine** (`luacore.entities.register`) that works on **both NeoForge and Fabric 1.21.1** — natively at boot **and** zero-restart / Server Plugin Mode via pre-registered Dynamic Entity Carriers (`luacore:dynamic_monster`, `luacore:dynamic_boss`, `luacore:dynamic_animal`, `luacore:dynamic_projectile`, `luacore:dynamic_vehicle`, `luacore:dynamic_display`, etc.).

Every custom entity natively supports [3D Blockbench `.bbmodel` / `.geo.json` models and Molang keyframe animations](/content/models-3d) with **zero external dependencies (no GeckoLib required)**.

## Supported Archetypes (11)

Set `archetype` (or `type`) to choose the entity's core Minecraft behavior and carrier:

| Archetype | Class / Base | Built-in Capabilities |
| :--- | :--- | :--- |
| `monster` | `LuaCoreMobEntity` | Hostile melee/ranged AI, targets players |
| `boss` | `LuaCoreMobEntity` | Built-in `ServerBossEvent` BossBar, HP-phase Boss Abilities, knockback/fire options |
| `animal` | `LuaCoreAnimalEntity` | Breeding, tempting, panic, following parents |
| `tamable` | `LuaCoreAnimalEntity` | Right-click taming, sitting toggle, owner-following, owner defense, healing items |
| `passive` | `LuaCoreMobEntity` | Non-hostile wandering creature |
| `npc` / `merchant` | `LuaCoreMobEntity` | Interactive villager trading GUI (`trades = { ... }`) |
| `flying` | `LuaCoreMobEntity` | `FlyingMoveControl`, aerial navigation, no fall damage |
| `aquatic` | `LuaCoreMobEntity` | `WaterBoundPathNavigation`, underwater swimming, water breathing |
| `projectile` | `LuaCoreProjectileEntity` | Gravity, homing, piercing, fire, explosion, trail particles, impact callbacks |
| `vehicle` | `LuaCoreVehicleEntity` | Multi-seat WASD riding, optional flying & swimming, `on_ride_tick` |
| `display` / `area_effect` | `LuaCoreDisplayEntity` | Stationary/floating 3D visual or AoE marker entity |

## Complete Boss Example (3D Model + BossBar + Abilities + Spawn Egg + Biome Spawn)

```lua
-- luacore/content/ember_golem.lua
luacore.entities.register("my_pack:ember_golem", {
    archetype = "boss",
    name = "<red><bold>Ember Golem</bold></red>",
    width = 1.1,
    height = 2.5,
    scale = 1.0,
    fire_immune = true,
    persistent = true,
    xp = 120,
    model = "my_pack:entity/ember_golem.bbmodel", -- auto-resolves .bbmodel / .geo.json / .json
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
        color = "red",        -- pink, blue, red, green, yellow, purple, white
        overlay = "notched_10", -- progress, notched_6, notched_10, notched_12, notched_20
        darken_screen = false,
        create_fog = false,
    },
    spawn_egg = {
        enabled = true, -- auto-registers `my_pack:ember_golem_spawn_egg`!
        primary = "#3D2B2E",
        secondary = "#FF6A00",
    },
    biome_spawns = {
        { biomes = { "#minecraft:is_nether" }, weight = 4, min = 1, max = 1, category = "monster" },
    },
    abilities = {
        {
            id = "ember_volley",
            cooldown = 90,          -- ticks between casts
            windup = 20,            -- telegraph windup ticks before on_cast
            anim = "roar",          -- plays Blockbench animation during telegraph/cast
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
            phase_max_hp = 0.5, -- Only triggers in Phase 2 (below 50% HP)!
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
```

## Custom 3D Homing Projectile & Staff

```lua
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
        explosion_fire = false,
        no_clip = false,
        trail_particle = "minecraft:flame",
        hit_sound = "minecraft:entity.blaze.hurt",
    },
    on_hit_entity = function(ctx)
        if ctx.target then ctx.target:set_on_fire(5) end
    end,
    on_hit_block = function(ctx)
        -- ctx.pos, ctx.level, ctx.entity
    end,
})

-- Any item with `projectile = "..."` launches it automatically on right-click!
luacore.items.register("my_pack:ember_staff", {
    name = "<gold>Ember Scepter</gold>",
    durability = 512,
    projectile = "my_pack:ember_bolt",
})
```

## Hybrid AI DSL (Presets + Declarative Goals + Custom Lua Goals)

By default (`ai.preset = true`), LuaCore equips each archetype with sensible vanilla goals. You can layer extra declarative goals or override the preset completely (`ai.preset = false`), and even write **hot-reloadable custom Lua AI goals** (`type = "custom"`):

```lua
ai = {
    preset = false,
    goals = {
        { type = "float", priority = 0 },
        { type = "melee", priority = 2, speed = 1.15 },
        { type = "stroll", priority = 5, speed = 0.9 },
        { type = "look_at_player", priority = 6, range = 10.0 },
        { type = "random_look", priority = 7 },
        {
            type = "custom",
            id = "leap_strike",
            priority = 1,
            can_use = function(ctx) return ctx.entity.health < 50 end,
            start = function(ctx) ctx.entity:play_animation("roar", false, 0.15) end,
            tick = function(ctx) end,
            stop = function(ctx) end,
        },
    },
    targets = {
        { type = "hurt_by", priority = 1 },
        { type = "nearest_player", priority = 2, must_see = true },
        { type = "nearest_entity", priority = 3, entity = "minecraft:iron_golem" },
    },
}
```

Supported built-in `goals`: `float`, `melee`, `ranged_projectile`, `leap`, `panic`, `stroll`, `water_stroll`, `look_at_player`, `random_look`, `tempt`, `breed`, `follow_parent`, `custom`.
Supported built-in `targets`: `hurt_by`, `nearest_player`, `nearest_entity`, `owner_hurt_by`, `owner_hurt`.

## Tamable Companions, NPC Merchants & Rideable Vehicles

```lua
-- Tamable companion
luacore.entities.register("my_pack:crystal_wisp", {
    archetype = "tamable",
    name = "<aqua>Crystal Wisp</aqua>",
    model = "my_pack:entity/ember_bolt.bbmodel",
    spawn_egg = { enabled = true, primary = "#00D2FF", secondary = "#A8F0FF" },
    tamable = {
        tame_items = { "my_pack:crystal_berry" },
        breed_items = { "my_pack:crystal_berry" },
        heal_items = { "my_pack:crystal_berry" },
        heal_amount = 8.0,
    },
})

-- NPC Merchant with interactive Trade GUI
luacore.entities.register("my_pack:ruby_smith", {
    archetype = "npc",
    name = "<gold>Ruby Master Smith</gold>",
    trades = {
        { cost = "12x minecraft:emerald", result = "my_pack:ruby_blade", max_uses = 8, xp = 10 },
        { cost = "4x minecraft:diamond", cost_b = "4x my_pack:orichalcum_ingot", result = "my_pack:ruby_crown", max_uses = 3, xp = 25 }, -- `cost2` and `cost_b` are interchangeable aliases!
    },
})

-- Rideable Flying Vehicle
luacore.entities.register("my_pack:sky_skiff", {
    archetype = "vehicle",
    name = "Sky Skiff",
    width = 1.6, height = 1.1,
    vehicle = {
        seats = 2,
        speed = 0.45,
        can_fly = true,
        can_swim = true,
        step_height = 1.1,
    },
    on_ride_tick = function(ctx)
        -- ctx.entity, ctx.driver
    end,
})
```

## Live Entity Callbacks & Methods

All callbacks hot-reload cleanly with `/luacore reload`:
`on_spawn`, `on_tick`, `on_client_tick`, `on_hurt`, `on_death`, `on_attack`, `on_interact`, `on_hit_entity`, `on_hit_block`, `on_ride_tick`, `on_tamed`, `on_drop_loot`, `on_animation_event`.

Runtime entity methods available in Lua:
- `entity:play_animation(clipName, speed_or_opts?)` — trigger a Blockbench animation (`speed` number or `{ speed = 1.0, loop = false }`)
- `entity:stop_animation()` — release manual animation lock back to automatic state machine
- `entity:shoot_projectile(projectileId, speed?)` — launch a custom LuaCore projectile
- `entity:add_effect(effectId, durationTicks?, amplifier?)` — apply any vanilla/modded `MobEffect`
- `entity:set_on_fire(seconds)` — ignite entity
- `entity:set_velocity(vx, vy, vz)` — set motion vector
- `level:spawn_entity(entityId, x, y, z)` — spawns both vanilla and custom Dual-Engine entities!
- In-game command: `/luacore summon <entity_id> [pos]`
