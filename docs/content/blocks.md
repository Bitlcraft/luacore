# Blocks & BlockEntities (Ticks, Inventory, Energy, Fluids)

Register custom blocks inside `luacore/content/*.lua` using `luacore.blocks.register(id, config)`.

LuaCore unifies all property names across creation AND modification (`hardness`, `resistance`, `friction`, `light` `0..15`, `requires_tool`) — eliminating KubeJS's inconsistent naming.

## Supported Block Types (`type`)

`"basic"` (default), `"slab"`, `"stairs"`, `"fence"`, `"fence_gate"`, `"pressure_plate"`, `"wall"`, `"button"`, `"falling"`, `"crop"`, `"cardinal"`, `"detector"`.

## Full Block + BlockEntity Example

```lua
luacore.blocks.register("my_pack:arcane_generator", {
    mode = "auto",               -- "auto", "dynamic", or "native"
    type = "basic",
    name = "<light_purple>Arcane Generator</light_purple>",
    hardness = 4.0,
    resistance = 8.0,
    unbreakable = false,
    requires_tool = true,
    sound = "metal",             -- stone, wood, metal, glass, wool, sand, gravel, grass, snow, amethyst, deepslate, slime, honey, sculk, crop, none
    map_color = "metal",
    light = 10,                  -- unified 0..15 integer!
    friction = 0.6,
    speed_factor = 1.0,
    jump_factor = 1.0,
    render_type = "solid",       -- solid, cutout, cutout_mipped, translucent
    opaque = true,
    no_collision = false,
    waterlogged = false,
    redstone_conductor = true,
    no_drops = false,
    no_item = false,
    random_tick = false,
    texture = "my_pack:block/arcane_generator",
    -- side_textures = { top = "my_pack:block/top", bottom = "...", side = "..." },
    -- model_3d = "my_pack:block/arcane_pedestal.bbmodel", -- native animated 3D Blockbench block!
    -- tint = "#00F5D4",                                   -- block color tint
    block_tags = { "#minecraft:mineable/pickaxe", "#minecraft:needs_iron_tool" },

    -- Optional custom multi-box VoxelShape (0..16 pixel coordinates)
    -- boxes = { { 2, 0, 2, 14, 12, 14 } },

    -- Built-in BlockEntity (real WorldlyContainer + NeoForge FE/Fluid/Item Capabilities!)
    -- Providing a `block_entity = { ... }` table automatically enables the BlockEntity (`enabled = true` is optional).
    block_entity = {
        enabled = true,            -- optional; automatically true when table is provided
        tick_interval = 20,        -- run tick callback once per second
        inventory_slots = 4,       -- persistent WorldlyContainer slots (hoppers & mod pipes work!)
        energy_capacity = 50000,   -- real FE IEnergyStorage capability (Mekanism/Powah/Create compatible!)
        energy_max_receive = 500,
        energy_max_extract = 500,
        fluid_capacity = 8000,     -- real IFluidHandler mB fluid tank!
        default_data = { charges = 0 }, -- initial persistent `be.data` keys
        menu = "my_pack:arcane_menu", -- auto-opens this zero-restart menu on right-click!
    },

    -- Cleanly separated server vs client ticks (no side-check footguns!)
    on_server_tick = function(ctx)
        -- ctx: { level, pos, block, be, tick }
        ctx.be:receive_energy(50)
        ctx.be.data.cycles = (ctx.be.data.cycles or 0) + 1
    end,

    on_right_click = function(ctx)
        -- Fires if no `menu` is bound on block_entity
        if not ctx.is_client then
            ctx.player:tell("Stored FE: " .. tostring(ctx.be.energy) .. " / " .. tostring(ctx.be.energy_capacity))
        end
    end,

    on_step_on = function(ctx)
        -- ctx: { level, pos, entity }
    end,

    on_random_tick = function(ctx)
        -- ctx: { level, pos, block }
    end,
})
```

### BlockEntity Handle (`ctx.be`)
- `be.id`, `be.data` (persistent `CompoundTag` metatable!), `be.energy`, `be.energy_capacity`, `be.fluid_id`, `be.fluid_amount`, `be.fluid_capacity`
- `be:generate_energy(amount)` / `be:add_energy(amount)` (internal generation, bypasses `energy_max_receive`), `be:set_energy(amount)`, `be:receive_energy(amount)`, `be:extract_energy(amount)`, `be:push_energy(max_per_side?)`, `be:set_fluid(fluid_id, amount_mb)`, `be:fill_fluid(fluid_id, mb)`, `be:drain_fluid(mb)` (set `be.data.fe_rate` to customize the live `FE/t` shown in GUI energy bar tooltips!)
- `be:get_item(slot)`, `be:set_item(slot, item_spec)`, `be:insert_item(item_spec)`, `be:extract_item(slot, count)`
- `be:play_animation(clip_name, speed_or_opts?)` (`speed` number or `{ speed = 1.0 }`, for 3D `model_3d` blocks!), `be:stop_animation()`, `be:mark_dirty()`

## Inline Base64 & Pixel-Art Block Textures (All Faces or Per-Face!)

No separate PNG files required! Supply `texture_base64` or `texture_pixels` either as a single texture (all 6 faces) or per-face (`top`, `bottom`, `side`, or `up`, `down`, `north`, `south`, `east`, `west`) — LuaCore automatically generates the matching `cube_all`, `cube_bottom_top`, or `cube` block model JSON and injects the decoded 32-bit RGBA PNG into its virtual resource pack:

```lua
luacore.blocks.register("my_pack:neon_crate", {
    name = "Neon Crate",
    hardness = 2.0,
    texture_base64 = {
        top    = "iVBORw0KGgoAAAANSUhEUgAA...",
        bottom = "iVBORw0KGgoAAAANSUhEUgAA...",
        side   = "iVBORw0KGgoAAAANSUhEUgAA...",
    },
})
```

