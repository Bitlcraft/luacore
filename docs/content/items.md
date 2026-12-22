# Items, Tools, Armor, Food & Music Discs

Register custom items inside `luacore/content/*.lua` using `luacore.items.register(id, config)`.

## Supported Item Types (`type`)

- `"basic"` (default)
- Tools: `"sword"`, `"pickaxe"`, `"axe"`, `"shovel"`, `"hoe"`, `"shears"`
- Armor: `"helmet"`, `"chestplate"`, `"leggings"`, `"boots"`
- Special: `"bow"`, `"music_disc"`

## Full Configuration Reference

```lua
luacore.items.register("my_pack:solar_blade", {
    mode = "auto",              -- "auto" (default), "dynamic", or "native"
    type = "sword",             -- item type preset
    name = "<gold><bold>Solar Blade</bold></gold>",
    max_stack_size = 1,         -- 1..99 (auto-forced to 1 when durability > 0)
    durability = 2500,          -- max damage
    rarity = "epic",            -- "common", "uncommon", "rare", "epic"
    glow = true,                -- enchantment glint
    fire_resistant = true,      -- immune to lava/fire
    burn_time = 0,              -- furnace fuel ticks (e.g. 1600 = coal)
    tier = "diamond",           -- tool/armor tier ID
    attack_damage = 9.0,
    attack_speed = -2.2,
    texture = "my_pack:item/solar_blade", -- optional; defaults to <ns>:item/<path>
    parent_model = "minecraft:item/handheld",
    tags = { "#minecraft:swords" },
    tooltips = {
        "<gray>Channels daylight into fire.</gray>",
    },
    tab = "luacore:main",
    use_animation = "block",    -- none, eat, drink, block, bow, spear, crossbow, spyglass
    use_duration = 40,          -- ticks

    -- ALL callbacks hot-reload live without restarting Minecraft!
    on_use = function(ctx)
        -- ctx: { level, player, item, hand, is_client }
        if not ctx.is_client then
            ctx.player:actionbar("<gold>Charging Solar Blade...</gold>")
        end
        return true
    end,
    on_finish_using = function(ctx)
        -- ctx: { level, entity, item }; optionally return replacement item spec
        ctx.entity:heal(4)
    end,
    on_hurt_enemy = function(ctx)
        -- ctx: { item, target, attacker, level }
        ctx.target:set_on_fire(6)
    end,
    on_mine_block = function(ctx)
        -- ctx: { item, level, block, entity }
    end,
})
```

## Custom Food Example

```lua
luacore.items.register("my_pack:mana_apple", {
    name = "<aqua>Mana Apple</aqua>",
    max_stack_size = 16,
    glow = true,
    food = {
        nutrition = 6,
        saturation = 0.8,
        always_edible = true,
        fast = true,
        meat = false,
    },
    on_finish_using = function(ctx)
        if not ctx.level.is_client then
            ctx.entity:heal(6)
        end
    end,
})
```

## Auto-Generated Models & Textures

LuaCore automatically generates the item model JSON inside its virtual resource pack pointing to `luacore/assets/<namespace>/textures/item/<path>.png`. Drop your PNG there and you're done — or override `parent_model` / `texture` cleanly in the table!
