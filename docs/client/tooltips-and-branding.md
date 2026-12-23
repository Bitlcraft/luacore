# Tooltips, Lang Overrides, Window Branding & Default Options

## 1. Declarative Tooltips (`luacore.tooltips`)

Declare tooltips from `server_scripts/` or `client_scripts/` with rich conditional requirements (`shift`, `ctrl`, `alt`, `advanced`, `creative`, `stages`) — and `#tag` filters work cleanly!

```lua
-- Always-visible tooltip
luacore.tooltips.add("minecraft:diamond", {
    "<aqua>Hold <yellow>Shift</yellow> for crafting hints.</aqua>",
})

-- Conditional tooltip with requirements
luacore.tooltips.modify("#minecraft:swords", {
    when = { shift = true, stages = { starter = true } },
    add = {
        "<gray>Eligible for Ruby Infusion!</gray>",
    },
})

-- Clear existing tooltip lines and replace, insert at index, or remove by index/text
luacore.tooltips.modify("minecraft:stick", {
    clear = true,
    add = { "<gold>Legendary Stick</gold>" },
    -- insert_at = 1, insert = { "<gray>Inserted line</gray>" },
    -- remove_line = 2, remove_contains = "unwanted", remove_exact = "exact text",
})

-- Dynamic Lua tooltip callback (evaluated live on hover!)
luacore.tooltips.dynamic("my_pack:ruby_blade", function(ctx)
    ctx.add("<gray>Durability left: <gold>" .. tostring(ctx.item.max_damage - ctx.item.damage) .. "</gold></gray>")
    if ctx.shift then
        ctx.add("<red>Sets struck targets ablaze for 4s!</red>")
    end
end)
```

## 2. Full Lang Overrides (`luacore.lang`)

Unlike KubeJS's `ClientEvents.lang` (which could not override already-translated keys), `luacore.lang` overrides **both new and existing** vanilla/mod translation keys cleanly:

```lua
-- luacore/client_scripts/lang.lua
luacore.lang.set("en_us", "item.minecraft.stick", "Trusty Wooden Rod")

luacore.lang.set_all("ru_ru", {
    ["item.my_pack.ruby_blade"] = "Рубиновый Клинок Пламени",
    ["block.my_pack.ruby_infuser"] = "Рубиновый Инфузер",
})
```

## 3. Window Title & Safe Window Icon (`luacore/config/client.json`)

Edit `luacore/config/client.json`:

```json
{
  "windowTitle": "My Epic Modpack — Powered by LuaCore",
  "windowIcon": "packicon.png",
  "applyDefaultOptionsOnce": true
}
```

Drop `packicon.png` (64×64, 128×128, or 256×256) into `luacore/config/packicon.png`.
- **Safe RGBA Auto-Conversion:** Unlike KubeJS (which crashes the JVM if `packicon.png` is 24-bit RGB), LuaCore automatically converts **any** PNG color depth to 32-bit RGBA safely!

## 4. First-Boot Default Options (`luacore/config/defaultoptions.txt`)

Place any standard Minecraft `options.txt` entries inside `luacore/config/defaultoptions.txt`:

```text
autoJump:false
advancedItemTooltips:true
maxFps:120
```

LuaCore merges these settings **once on first launch** (tracked via `luacore/local/.defaultoptions_applied`), so future modpack updates never overwrite players' personal settings.
