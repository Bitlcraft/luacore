# Worldgen DSL (MC 1.21.1)

Unlike KubeJS (which abandoned scripted worldgen in 1.20.1 and disabled it in 7.0), **LuaCore compiles a clean Lua Worldgen DSL directly into standard MC 1.21.1 virtual datapack JSONs** (`ConfiguredFeature`, `PlacedFeature`, and NeoForge `BiomeModifier`s + Fabric `BiomeModifications`).

## Adding Custom Ores (`luacore.worldgen.add_ore`)

```lua
luacore.worldgen.add_ore("my_pack:ruby_ore", {
    block = "my_pack:ruby_ore",
    deepslate_block = "my_pack:deepslate_ruby_ore", -- optional automatic deepslate target!
    replace = "#minecraft:stone_ore_replaceables",
    biomes = { "#minecraft:is_overworld" },
    vein_size = 8,
    count = 6,                  -- veins per chunk
    min_y = -48,
    max_y = 32,
    distribution = "triangle",  -- "triangle" (trapezoid) or "uniform"
    discard_chance_on_air = 0.0,
    step = "underground_ores",
})
```

### Multi-Target Example (Nether / End / Custom Replaceables)

```lua
luacore.worldgen.add_ore("my_pack:nether_orichalcum", {
    targets = {
        { match = "minecraft:netherrack", block = "my_pack:orichalcum_block" },
        { match = "minecraft:blackstone", block = "my_pack:orichalcum_block" },
    },
    biomes = { "#minecraft:is_nether" },
    vein_size = 5,
    count = 4,
    min_y = 10,
    max_y = 110,
    distribution = "uniform",
    step = "underground_decoration",
})
```

## Disabling or Removing Existing Features

```lua
-- Cleanly disable any vanilla or modded configured feature via virtual no_op override
luacore.worldgen.disable_feature("minecraft:ore_iron")

-- Or remove specific placed features from chosen biomes
luacore.worldgen.remove_features({
    biomes = { "#minecraft:is_overworld" },
    features = { "minecraft:ore_coal_upper", "minecraft:ore_coal_lower" },
    step = "underground_ores",
})
```

> **Multi-`#tag` Safety (`1.0.0-beta.1`+):** Passing multiple biome tags (e.g., `biomes = { "#my_pack:crimson", "#my_pack:ossuary" }`) automatically splits NeoForge biome modifiers and emits composite biome tags for structures so MC 1.21.1 `HolderSet` codecs NEVER fail!

## Native Structures DSL (`luacore.structures.register` & `level:place_structure`)

LuaCore supports **both** external `.nbt` templates (`luacore/data/<ns>/structure/<path>.nbt`) **and** inline Lua ASCII-layer builders (automatically compiled into real gzipped MC 1.21.1 `.nbt` `StructureTemplate`s inside the virtual datapack!).

### 1. Inline ASCII Structure (Zero `.nbt` Files Needed!)

> **Call Location & Axis Rules:**
> - Call `luacore.structures.register(...)` (or `luacore.worldgen.add_structure(...)`) either at the **top level of `server_scripts/*.lua`** OR inside `luacore.events.on("server.generate_data", ...)` — **both work identically!**
> - **Axis order:** `layers[y][z][x]` — outer array is height `y = 0 .. H-1` (bottom to top), each row is `z`, each character in a row is `x`.
> - **Air / skipped cells:** Any character **not** in `palette` (such as `"."` or `" "`) is left unchanged when placing (`include_air = false`, default). Set `include_air = true` (or map `["."] = "minecraft:air"`) to explicitly carve air blocks.
> - **`start_height` & `heightmap`:** `start_height` is an **integer** (`absolute` Y offset; e.g. `start_height = 0` with `heightmap = "WORLD_SURFACE_WG"`, or `heightmap = "none"` with `start_height = -20` for exact underground Y=-20 placement).
> - **`salt` & `biomes`:** Pass a custom positive integer `salt` (otherwise auto-derived deterministically from `id` via CRC32). `biomes` safely accepts mixed biome IDs and `#tags` (e.g. `{ "minecraft:dark_forest", "#minecraft:is_nether" }`).

```lua
-- Alias `luacore.worldgen.add_structure(...)` also works identically!
luacore.structures.register("my_pack:blood_altar", {
    biomes = { "#minecraft:is_overworld", "minecraft:dark_forest" }, -- omit `biomes` (or `worldgen = false`) for dynamic-only structures!
    step = "surface_structures",
    terrain_adaptation = "beard_thin", -- none, beard_thin, beard_box, bury, encapsulate
    projection = "rigid",              -- rigid, terrain_matching
    heightmap = "WORLD_SURFACE_WG",    -- or "none" to place at exact `start_height` Y!
    start_height = 0,                  -- integer absolute Y / offset above heightmap
    include_air = false,               -- true = carve air for "." and " "
    spacing = 24,
    separation = 8,
    salt = 4192837,                    -- optional deterministic salt (auto CRC32 if omitted)
    layers = {
        -- Layer 0 (bottom, y = 0)
        {
            "#####",
            "#SSS#",
            "#SGS#",
            "#SSS#",
            "#####",
        },
        -- Layer 1 (y = 1)
        {
            "P...P",
            ".....",
            "..A..",
            ".....",
            "P...P",
        },
    },
    palette = {
        ["#"] = "minecraft:deepslate_bricks",
        ["S"] = "minecraft:polished_deepslate",
        ["G"] = "minecraft:gold_block",
        ["P"] = "minecraft:deepslate_brick_wall",
        ["A"] = "minecraft:oak_stairs[facing=north,half=bottom]", -- full blockstate properties supported!
    },
})
```

### 2. External `.nbt` Template Structure

Drop `my_temple.nbt` into `luacore/data/my_pack/structure/my_temple.nbt`:

```lua
luacore.structures.register("my_pack:blood_temple", {
    template = "my_pack:my_temple",
    biomes = { "#minecraft:is_overworld" },
    spacing = 32,
    separation = 12,
    terrain_adaptation = "beard_box",
})
```

### 3. Dynamic Runtime Placement (`level:place_structure`)

Spawn any registered structure (`.nbt`, inline ASCII — even with Dynamic Carrier blocks! — or vanilla structure template) from rituals, commands, or boss fights:

```lua
level:place_structure("my_pack:blood_altar", player.pos, {
    rotation = 90,        -- 0, 90, 180, 270
    mirror = "none",      -- "none", "left_right", "front_back"
    centered = true,      -- centers X/Z on the target position
    ignore_entities = false,
})
-- Alias: level:place_template("minecraft:igloo/top", x, y, z, { rotation = 180 })
```
