# Fluids, Mob Effects, Tiers, Creative Tabs & Portals

All custom content types live cleanly inside `luacore/content/*.lua` with pure string IDs — **zero `Java.loadClass` boilerplate**.

## Custom Fluids (`luacore.fluids.register`)

```lua
luacore.fluids.register("my_pack:liquid_starlight", {
    preset = "thin",            -- "thin" (water-like) or "thick" (lava-like)
    name = "Liquid Starlight",
    tint = "#77CCFF",
    render_type = "translucent",
    light = 12,                 -- 0..15
    density = 900,
    temperature = 250,
    viscosity = 800,
    tick_rate = 5,
    can_swim = true,
    can_drown = false,
    can_extinguish = true,
    supports_boating = true,
    bucket_fill_sound = "minecraft:item.bucket.fill",
    bucket_empty_sound = "minecraft:item.bucket.empty",
    path_type = "water",        -- clean string ID (never raw ints!)
    tags = { "#c:starlight" },
})
```

## Custom Mob Effects (`luacore.effects.register`)

Includes built-in `tick_interval`, **attribute modifiers (`attributes`)**, automatic localization (`effect.<ns>.<path>` from `name`), and **automatic 18×18 tinted fallback icons** (plus optional `icon`, `texture_base64`, or `texture_pixels` — zero black/purple missing textures!):

```lua
luacore.effects.register("my_pack:radiance", {
    name = "Radiance",
    category = "beneficial",    -- beneficial, harmful, neutral
    color = "#FFDD55",
    instant = false,
    tick_interval = 20,         -- fires once per second
    -- Optional: icon = "my_pack:mob_effect/radiance", texture_base64 = "...", or texture_pixels = { ... }
    attributes = {
        { attribute = "minecraft:generic.armor", amount = 4.0, operation = "add_value" },
    },
    on_tick = function(ctx)
        -- ctx: { entity, level, amplifier }
        if not ctx.level.is_client then
            ctx.entity:heal(1 + ctx.amplifier)
        end
    end,
})
```

## Custom Tool & Armor Tiers

```lua
luacore.tool_tiers.register("my_pack:orichalcum", {
    durability = 2800,
    speed = 10.0,
    attack_damage = 4.5,
    enchantment_value = 18,
    incorrect_blocks_tag = "minecraft:incorrect_for_netherite_tool",
    repair_ingredient = "#c:ingots/orichalcum",
})

luacore.armor_tiers.register("my_pack:orichalcum", {
    durability_multiplier = 40,
    slot_protections = { 3, 6, 8, 3 }, -- { boots, leggings, chestplate, helmet }
    enchantment_value = 18,
    equip_sound = "minecraft:item.armor.equip_netherite",
    repair_ingredient = "#c:ingots/orichalcum",
    toughness = 3.0,
    knockback_resistance = 0.15,
})
```

## Custom Creative Tabs (`luacore.tabs.register`)

```lua
luacore.tabs.register("my_pack:gear", {
    name = "My Modpack Gear",
    icon = "my_pack:ruby_blade",
    items = {
        "my_pack:ruby_blade",
        "my_pack:crystal_berry",
        "my_pack:ruby_infuser",
    },
})
```

## Custom Portals (`luacore.portals.register`)

Build a frame out of `frame_block` (vertical rectangular frame with `flat = false`, or horizontal flat frame with `flat = true`) and right-click inside the frame with `ignition_item` to ignite a real cross-dimension portal with safe landing platform creation and hot-reloadable `before_teleport` / `after_teleport` hooks!

```lua
luacore.portals.register("my_pack:ruby_gate", {
    frame_block = "my_pack:orichalcum_block",
    destination = "minecraft:the_nether",
    return_dimension = "minecraft:overworld",
    ignition_item = "my_pack:ember_staff",
    tint = "#E61C42",
    flat = false,
    before_teleport = function(ctx)
        -- return false to cancel teleportation
    end,
    after_teleport = function(ctx)
        if ctx.entity and ctx.entity.is_player then
            ctx.entity:actionbar("<red>Crossed into " .. ctx.to_dimension .. "!</red>")
        end
    end,
})
```
