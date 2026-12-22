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
