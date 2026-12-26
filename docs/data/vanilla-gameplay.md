# Trades, Brewing, Compostables, Fuels & Progression Stages

LuaCore builds in the vanilla gameplay registries that previously required external addons (`MoreJS`, `GameStages`, `Recipe Stages`).

## Villager & Wandering Trader Trades

```lua
-- Add a custom trade to Weaponsmith level 3
luacore.gameplay.add_villager_trade({
    profession = "minecraft:weaponsmith",
    level = 3,
    cost = "16x minecraft:emerald",
    cost2 = "minecraft:diamond",        -- optional second cost item (`cost_b` and `cost2` are interchangeable aliases!)
    result = "my_pack:ruby_blade",
    max_uses = 4,
    xp = 15,
    price_multiplier = 0.05,
})

-- Clear vanilla trades for a profession
luacore.gameplay.clear_villager_trades("minecraft:cleric")

-- Add a Wandering Trader offer (rare = true for the rare trade slot)
luacore.gameplay.add_wandering_trade({
    rare = true,
    cost = "8x minecraft:emerald",
    result = "my_pack:crystal_berry",
    max_uses = 6,
})
```

## Potion Brewing, Compostables, Fuels & Block Interactions

```lua
-- Custom potion brewing
luacore.gameplay.add_brewing("minecraft:awkward", "my_pack:crystal_berry", "minecraft:regeneration")

-- Compostable items & tags (3rd arg = MC 1.21 farmer villager AI flag!)
luacore.gameplay.add_compostable("my_pack:crystal_berry", 0.85, true)
luacore.gameplay.add_compostable("#minecraft:leaves", 0.45, false)
luacore.gameplay.remove_compostable("minecraft:rotten_flesh")

-- Furnace fuel burn times (in ticks; coal = 1600)
luacore.gameplay.set_fuel("minecraft:blaze_powder", 1200)

-- Axe strippables & Hoe tillables
luacore.gameplay.add_strippable("minecraft:oak_log", "minecraft:stripped_oak_log")
luacore.gameplay.add_tillable("minecraft:coarse_dirt", "minecraft:farmland")
```

## Built-in Progression Stages

No external GameStages mod required! Stages are stored per player, auto-synced to the client, and integrated into recipes, loot rules, and tooltips:

```lua
luacore.events.on("item.crafted", "minecraft:diamond_pickaxe", function(e)
    if e.player and not e.player:has_stage("diamond_age") then
        e.player:add_stage("diamond_age")
        e.player:tell("<aqua>Unlocked stage: <bold>Diamond Age</bold>!</aqua>")
    end
end)

-- React to stage changes
luacore.events.on("player.stage_added", "diamond_age", function(e)
    e.player:play_sound("minecraft:ui.toast.challenge_complete", 1.0, 1.0)
end)
```
