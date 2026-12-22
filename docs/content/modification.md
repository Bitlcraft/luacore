# Modifying Existing Vanilla & Modded Content

Place modifications in `luacore/startup_scripts/` (or `luacore/content/`). LuaCore uses the **exact same unified field names** as content registration.

## Modifying Items (`luacore.items.modify`)

```lua
-- Make ender pearls stack to 64 and become fire-resistant
luacore.items.modify("minecraft:ender_pearl", {
    max_stack_size = 64,
    fire_resistant = true,
})

-- Boost diamond pickaxe durability and rarity
luacore.items.modify("minecraft:diamond_pickaxe", {
    durability = 3000,
    rarity = "epic",
})

-- Turn a diamond into an edible snack
luacore.items.modify("minecraft:diamond", {
    food = {
        nutrition = 4,
        saturation = 0.5,
        always_edible = true,
        fast = true,
    },
})
```

## Modifying Blocks (`luacore.blocks.modify`)

```lua
-- Make obsidian faster to mine and emit soft light
luacore.blocks.modify("minecraft:obsidian", {
    hardness = 12.0,
    resistance = 1200.0,
    light = 5,
    requires_tool = true,
})

-- Make ice extra slippery
luacore.blocks.modify("minecraft:blue_ice", {
    friction = 0.995,
})
```

## Changing Mod Display Names

```lua
-- luacore/startup_scripts/branding.lua
luacore.platform.set_mod_name("luacore", "My Custom Modpack")
luacore.platform.set_mod_name("minecraft", "Vanilla Reborn")
```
