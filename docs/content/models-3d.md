# 3D Blockbench Models & Molang Keyframe Animations

LuaCore includes a **built-in, zero-dependency 3D Blockbench & Molang Engine** — **no GeckoLib or external animation library is required**. It runs identically on **NeoForge and Fabric 1.21.1**, works natively **and** in **Server Plugin Mode** (all `.bbmodel`, `.geo.json`, `.animation.json`, and `.json` files inside `luacore/assets/` are automatically bundled and streamed to joining clients and refreshed on `/luacore reload`!).

## Supported Formats (All 3 Natively)

1. **Blockbench Project (`.bbmodel`)** — single self-contained file containing outliner bone hierarchy, cubes, Box UV & Per-Face UV, display transforms, keyframe animations, Molang expressions, timeline sound/particle/script effects, **and embedded Base64 PNG textures** (zero extra texture files needed!).
2. **Minecraft Bedrock Geometry & Animations (`.geo.json` + `.animation.json`)** — supports both 1.12.0+ `minecraft:geometry` and legacy `geometry.*` files, plus companion `.animation.json` clips.
3. **Minecraft Java Block/Item Models (`.json`)** — standard `elements`, `faces`, `rotation`, and `display` transforms.

## Model Auto-Discovery & Inline Lua Registration

Place model files anywhere under `luacore/assets/<namespace>/models/`:
- `luacore/assets/my_pack/models/entity/ember_golem.bbmodel`
- `luacore/assets/my_pack/models/block/arcane_pedestal.bbmodel`
- `luacore/assets/my_pack/models/item/ruby_crown.bbmodel`

When referencing `model = "my_pack:entity/ember_golem"` (with or without extension), LuaCore automatically checks `.bbmodel` → `.geo.json` → `.json`.

### Exact Asset Path Mapping Table (`Lua String -> assets/...`)

| Lua Field | Example Value | Resolved Virtual / Disk Asset Path |
| :--- | :--- | :--- |
| `model` / `model_3d` / `armor_model` | `"my_pack:entity/golem.bbmodel"` | `assets/my_pack/models/entity/golem.bbmodel` *(auto-adds `models/` if omitted)* |
| `animations` / `animations_3d` | `"my_pack:animations/golem.animation.json"` | `assets/my_pack/animations/golem.animation.json` *(include `animations/` prefix for Bedrock `.animation.json`)* |
| `texture` (2D item/block) | `"my_pack:item/blade"` | `assets/my_pack/textures/item/blade.png` *(auto-adds `textures/` and `.png`)* |
| `texture` / `emissive_texture` (3D entity/block) | `"my_pack:textures/entity/golem_glow.png"` or `"my_pack:entity/golem_glow"` | `assets/my_pack/textures/entity/golem_glow.png` *(normalized automatically!)* |
| `icon` (`luacore.mod.lua`) | `"icon.png"` | `<mod_root>/icon.png` *(relative to the mod folder/archive root)* |
| `icon` (`luacore.curios.register_slot`) | `"my_pack:slot/empty_ring"` | `assets/my_pack/textures/slot/empty_ring.png` |
| `background` (`luacore.menus.register`) / `background_texture` (`luacore.screens.register`) | `"my_pack:textures/gui/almanac.png"` | `assets/my_pack/textures/gui/almanac.png` |

You can also register models **directly inline from Lua** (great for single-file packs or Base64 sharing):

```lua
-- Register raw .bbmodel JSON or Base64-encoded .bbmodel directly in virtual assets
luacore.models.register_bbmodel("my_pack:entity/mini_drone.bbmodel", base64OrRawJson)

-- Register a Java/Bedrock JSON model table
luacore.models.register_json("my_pack:item/custom_wand", {
    parent = "minecraft:item/handheld",
    textures = { layer0 = "my_pack:item/custom_wand" },
})
```

Items, blocks, and entities also accept `model_bbmodel_base64 = "..."` directly on their definition table!

## Using 3D Models Across All 5 Content Types

### 1. Custom Entities & Projectiles
```lua
luacore.entities.register("my_pack:ember_golem", {
    archetype = "boss",
    model = "my_pack:entity/ember_golem.bbmodel",
    -- optional companion Bedrock animations if using .geo.json:
    -- animations = "my_pack:animations/ember_golem.animation.json",
    -- optional full-bright glow overlay texture:
    -- emissive_texture = "my_pack:textures/entity/ember_golem_glow.png",
})
```

### 2. 3D Animated Blocks & BlockEntities
```lua
luacore.blocks.register("my_pack:arcane_pedestal", {
    name = "<gold>Arcane Pedestal</gold>",
    opaque = false,
    light = 12,
    model_3d = "my_pack:block/arcane_pedestal.bbmodel",
    boxes = { { 2, 0, 2, 14, 13, 14 } },
    block_entity = { tick_interval = 20, inventory_slots = 1 },
    on_right_click = function(ctx)
        if not ctx.is_client and ctx.be then
            ctx.be:play_animation("activate", 1.0)
        end
    end,
})
```
Blocks with `model_3d` automatically render both **in-world** (via `DynamicBlockEntityRenderer`) and **in hand / inventory / JEI** (via `BlockbenchItemRenderer`).

### 3. 3D Handheld Items
```lua
luacore.items.register("my_pack:runic_relic", {
    name = "<light_purple>Runic Relic</light_purple>",
    model_3d = "my_pack:item/runic_relic.bbmodel",
})
```

### 4. 3D Wearable Armor (Helmet / Chestplate / Leggings / Boots)
LuaCore's `HumanoidArmorLayerMixin` renders 3D Blockbench armor directly on players and mobs, automatically binding bones named `head`, `body`, `right_arm`, `left_arm`, `right_leg`, `left_leg` (or `armorHead`, `armorBody`, etc.) to the wearer's live skeletal pose!
```lua
luacore.items.register("my_pack:ruby_crown", {
    type = "helmet",
    tier = "my_pack:ruby_armor",
    name = "<gold><bold>Crown of Embers</bold></gold>",
    model_3d = "my_pack:item/ruby_crown.bbmodel",
    armor_model = "my_pack:item/ruby_crown.bbmodel",
})
```

## Animation Engine & Molang Reference

### Automatic Entity State Machine
When an entity's model has named animation clips, `AnimationController` automatically selects and smooth-blends (`0.15s` cross-fade) in priority order:

`death` → `hurt` → `attack` → `fly` → `swim` → `sit` → `run` → `walk` → `idle`

- Any un-animated standard bones (`head`, `left_arm`, `right_arm`, `left_leg`, `right_leg`) receive **automatic procedural head-tracking & walk-cycle limb swing**!
- Trigger manual clips anytime from Lua:
  - `entity:play_animation("roar", { speed = 1.0, loop = false })`
  - `be:play_animation("spin", 1.0)` (or `be:play_animation("spin", { speed = 1.2 })`)

### Keyframe Interpolation Modes
Supports `linear`, `catmullrom` / `smooth`, `step`, and `bezier` easing curves directly from Blockbench keyframes.

### Built-in Molang Expressions
All degree-based Bedrock/Blockbench math & queries work out of the box inside keyframe `x`, `y`, `z` expressions:
- **Queries (`query.*` or `q.*`)**: `anim_time`, `life_time`, `ground_speed`, `modified_distance_moved`, `modified_move_speed`, `anim_speed`, `health`, `max_health`, `hurt_time`, `head_x_rotation`, `head_y_rotation`, `is_moving`, `is_in_water`, `is_on_ground`, `is_sprinting`, `is_sneaking`, `is_riding`, `is_sitting`, `is_swimming`, `is_alive`.
- **Math (`math.*`)**: `sin`, `cos`, `tan`, `asin`, `acos`, `atan`, `atan2`, `abs`, `sqrt`, `pow`, `exp`, `ln`, `floor`, `ceil`, `round`, `trunc`, `mod`, `min`, `max`, `clamp`, `lerp`, `lerprotate`, `hermite_blend`, `die_roll`, `random`, `pi`.
- **Operators & Statements**: `+`, `-`, `*`, `/`, `%`, comparisons (`<`, `<=`, `>`, `>=`, `==`, `!=`), logical (`&&`, `||`, `!`), ternary (`cond ? a : b`), and multi-statement variables (`v.a = math.sin(q.anim_time * 180); return v.a * 15`).

### Timeline Sound, Particle & Script Events
Keyframes on Blockbench's `Effects` track (or Bedrock `sound_effects`, `particle_effects`, `timeline`) fire automatically at their exact timestamp:
- **Sound**: plays the sound event at the entity's position (e.g. `minecraft:entity.blaze.shoot`).
- **Particle**: spawns the particle effect at the entity's location (e.g. `minecraft:flame`).
- **Timeline / Script**: invokes `on_animation_event = function(ctx) ... end` on the entity with `ctx.event` and `ctx.entity`!
