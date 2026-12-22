-- Built-in Loot Engine, Live Worldgen DSL, Villager Trades, Brewing, Compostables & Basic Commands

-- 1. Built-in Loot Engine (replaces LootJS!)
luacore.loot.on_block("minecraft:diamond_ore", {
    when = { chance = 0.35 },
    add = { item = "my_pack:crystal_berry", min = 1, max = 2, fortune = true },
})

luacore.loot.on_entity("minecraft:zombie", {
    when = { killed_by_player = true, chance = 0.25 },
    add = "minecraft:iron_nugget",
})

-- 2. Live Worldgen DSL (compiles to 1.21 ConfiguredFeature + PlacedFeature + BiomeModifiers!)
luacore.worldgen.add_ore("my_pack:orichalcum_ore", {
    block = "my_pack:orichalcum_block",
    replace = "#minecraft:stone_ore_replaceables",
    biomes = { "#minecraft:is_overworld" },
    vein_size = 6,
    count = 5,
    min_y = -48,
    max_y = 32,
    distribution = "triangle",
})

-- 3. Built-in Vanilla Gameplay Hooks (replaces MoreJS!)
luacore.gameplay.add_villager_trade({
    profession = "minecraft:weaponsmith",
    level = 3,
    cost = "16x minecraft:emerald",
    result = "my_pack:ruby_blade",
    max_uses = 4,
    xp = 15,
})

luacore.gameplay.add_compostable("my_pack:crystal_berry", 0.85, true)
luacore.gameplay.set_fuel("minecraft:blaze_powder", 1200)

-- 4. Top-level basic command (`/heal`)
luacore.commands.basic("heal", function(e)
    if e.player then
        e.player:heal(20)
        e.player:actionbar("<green>Fully healed via LuaCore!</green>")
    end
end)
