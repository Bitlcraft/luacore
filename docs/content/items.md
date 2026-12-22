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

## Auto-Generated Models & Inline Textures (Base64 PNG & Pixel Art!)

LuaCore gives you **three** ways to supply item icons — including **zero-file self-contained scripts**:

1. **Standard PNG file:** Drop a PNG at `luacore/assets/<namespace>/textures/item/<path>.png` (LuaCore auto-generates the item model JSON).
2. **Inline Base64 PNG (`texture_base64`):** Embed any PNG (raw Base64 or `data:image/png;base64,...`, multi-line `[[...]]` supported, safely auto-converted to 32-bit RGBA!). Use `/luacore encode_texture <path>` in-game to convert any PNG to Base64 in one click!
   ```lua
   luacore.items.register("my_pack:magic_coin", {
       name = "<gold>Magic Coin</gold>",
       texture_base64 = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAA...",
   })
   ```
3. **Inline Crisp Pixel Art (`texture_pixels`):** Draw 16×16 (or any N×N) icons directly in Lua using a hex palette (`#RRGGBB`, `#AARRGGBB`, or `"transparent"`):
   ```lua
   luacore.items.register("my_pack:ruby_gem", {
       name = "<red>Ruby Gem</red>",
       texture_pixels = {
           palette = { ["."] = "transparent", ["R"] = "#E61C42", ["L"] = "#FF778E", ["D"] = "#8F0E26" },
           rows = {
               "......RR......",
               ".....RLLR.....",
               "....RLLLLR....",
               "...RLLRRLLR...",
               "...RLLRRRRD...",
               "....RRRRRD....",
               ".....RRRD.....",
               "......DD......",
           },
       },
   })
   ```

You can also register standalone virtual textures anywhere (for custom models, HUDs, or GUIs) via:
- `luacore.textures.from_base64("my_pack:item/custom_icon", base64_string)`
- `luacore.textures.from_pixels("my_pack:gui/panel", { palette = {...}, rows = {...} })`

