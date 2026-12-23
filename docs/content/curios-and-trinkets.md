# Curios API (NeoForge) & Trinkets (Fabric) — 3D Accessories

LuaCore natively bridges **Curios API (NeoForge 1.21.1)** and **Trinkets (Fabric 1.21.1)** with **zero hard dependency** — if neither mod is installed, LuaCore skips the bridge gracefully. Write **one** unified Lua script and it works identically across both loaders, **including zero-restart Dynamic Carrier items in Server Plugin Mode**!

## 1. Registering a 3D Wearable Curio / Trinket Item

Add a `curio = { ... }` (or alias `trinket = { ... }`) block directly inside `luacore.items.register(...)`:

```lua
-- Register or expand any Curios / Trinkets slot (including custom slot IDs with auto-translation & inline pixel/base64 icons!)
luacore.curios.register_slot("artifact", {
    name = "Artifact",             -- auto-generates `curios.identifier.artifact` & Trinkets lang key!
    size = 2,
    order = 100,
    group = "chest",               -- Trinkets group on Fabric
    -- icon = "my_pack:slot/empty_artifact_slot", -- OR inline `icon_base64` / `icon_pixels`!
    entities = { "minecraft:player" },
})
luacore.curios.register_slot("necklace", { size = 1 })

luacore.items.register("my_pack:ember_amulet", {
    type = "basic",
    name = "<gold><bold>Amulet of the Ember Core</bold></gold>",
    rarity = "epic",
    glow = true,
    fire_resistant = true,
    model_3d = "my_pack:entity/ember_bolt.bbmodel", -- renders in hand AND on the player's chest!
    tooltips = {
        "<gold>Equip in a Curios / Trinkets Necklace slot!</gold>",
    },
    curio = {
        slot = "necklace",              -- single slot string OR `slots = { "necklace", "charm" }`
        equip_from_use = true,          -- right-click equips directly into slot!
        tick_interval = 60,             -- calls `on_tick` every 60 ticks (3 seconds)
        drop_rule = "keep",             -- "default", "keep", "destroy", "always_drop"
        makes_piglins_neutral = true,   -- Curios built-in Piglin neutrality
        walk_on_powdered_snow = false,
        ender_mask = false,
        fortune = 1,                    -- bonus Fortune level while worn
        looting = 0,                    -- bonus Looting level while worn

        -- Attributes active ONLY while worn in a Curio / Trinket slot:
        attributes = {
            { attribute = "minecraft:generic.max_health", amount = 6.0, operation = "add_value" },
        },

        -- Bonus Curios slots granted while worn (NeoForge Curios):
        -- extra_slots = { ring = 1 },

        -- Native 3D Blockbench rendering on the wearer (NO GeckoLib required!):
        render_3d = true,
        -- model = "my_pack:item/custom_amulet.bbmodel", -- optional override (defaults to item `model_3d`)
        attach_bone = "body",           -- "auto", "head", "body", "right_arm", "left_arm", "right_leg", "left_leg"
        offset = { 0.0, 0.22, -0.22 },  -- { x, y, z } translation on the bone
        rotation = { 0.0, 0.0, 0.0 },   -- { rx, ry, rz } degrees
        scale = 0.42,

        -- All callbacks hot-reload live with `/luacore reload`!
        on_equip = function(ctx)
            -- ctx: { entity, player?, item, slot, index, level, is_client }
            if not ctx.is_client and ctx.player then
                ctx.player:actionbar("<gold>Ember Amulet attuned!</gold>")
            end
        end,
        on_unequip = function(ctx) end,
        on_tick = function(ctx)
            if not ctx.is_client and ctx.entity then
                ctx.entity:add_effect("minecraft:fire_resistance", 100, 0)
            end
        end,
        can_equip = function(ctx)
            return true -- return false to forbid equipping (e.g. stage-gating!)
        end,
        can_unequip = function(ctx)
            return true -- return false for cursed/bound relics!
        end,
    },
})
```

## 2. Automatic Tags, Datapacks & Zero-Restart Dynamic Support

You **never** need to hand-write Curios or Trinkets JSON files:
- For **native items**, LuaCore automatically generates `#curios:<slot>` and `#trinkets:<group>/<slot>` item tags + entity slot bindings (`data/luacore/curios/...` and `data/trinkets/...`).
- For **zero-restart Dynamic Carrier items** (Server Plugin Mode), LuaCore registers a custom predicate `luacore:dynamic_curio` in both `CuriosApi.registerCurioPredicate` and `TrinketsApi.registerTrinketPredicate` — allowing dynamic items to be equipped into matching slots immediately without restarting Minecraft while blocking non-curio dynamic items!

## 3. Automatic Curios ↔ Trinkets Slot Mapping

When using standard slot names, LuaCore automatically maps Curios slot IDs to Trinkets `group/slot` pairs:

| Curios `slot` | Fabric Trinkets `group/slot` | Default `attach_bone` |
| :--- | :--- | :--- |
| `"ring"` | `"hand/ring"` (also matches `"offhand/ring"`) | `"right_arm"` |
| `"bracelet"` | `"offhand/ring"` | `"left_arm"` |
| `"hands"` / `"glove"` | `"hand/glove"` | `"right_arm"` |
| `"head"` / `"hat"` | `"head/hat"` | `"head"` |
| `"face"` | `"head/face"` | `"head"` |
| `"necklace"` / `"charm"` | `"chest/necklace"` | `"body"` |
| `"back"` / `"cape"` / `"wings"` | `"chest/cape"` (also matches `"chest/back"`) | `"body"` |
| `"belt"` | `"legs/belt"` | `"body"` |
| `"feet"` / `"shoes"` | `"feet/shoes"` | `"right_leg"` |
| `"custom_group/custom_slot"` | Exact `"custom_group/custom_slot"` | `"body"` |

## 4. Querying Equipped Curios / Trinkets in Lua

Available on **both** `player` and any living `entity`:

```lua
if player:has_curio("my_pack:ember_amulet") then
    local total = player:count_curio("my_pack:ember_amulet")
    local rings = player:get_curios("ring") -- omit slot arg to list ALL equipped accessories!
    for _, stack in ipairs(rings) do
        console.info("Equipped: " .. stack.id)
    end
end
-- Aliases `player:has_trinket(...)`, `player:count_trinket(...)`, `player:get_trinkets(slot?)` work identically!
```
