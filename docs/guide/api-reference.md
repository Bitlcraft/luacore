# Exhaustive Exact Lua API, Callback Contexts & `.bbmodel` Schema Reference

This page is the **authoritative, exact runtime specification** matching LuaCore's Java bridges (`WorldBridge`, `ItemBridge`, `NbtBridge`, `LuaCoreBlockEntity`, `ContentManager`, `BlockbenchParser`, `ClientSystems`). Every property, method name, argument order, callback `ctx` key, enum constant, and `.bbmodel` JSON key listed here is 100% exact — no guessing or JAR inspection required.

---

## 1. Exact Lua Object Properties & Methods

> **Lua Calling Convention:** Methods use colon syntax (`player:heal(10)`). Properties use dot syntax (`player.health`). All coordinates/indices are numbers unless noted; `be:get_item(slot)` is **0-based** (`0 .. be.slots - 1`).

### `Player` (`ctx.player`, `e.player`)
| Member | Type / Signature | Notes |
| :--- | :--- | :--- |
| `.name` | `string` | Player profile username |
| `.uuid` | `string` | Player UUID string |
| `.is_player` | `boolean` | Always `true` |
| `.is_creative` | `boolean` | Creative mode flag |
| `.is_crouching` / `.is_shifting` | `boolean` | Shift/sneak key state |
| `.x`, `.y`, `.z` | `number` | Current world position |
| `.pos` | `BlockPos` | Current block position |
| `.level` | `Level` | Current dimension/level |
| `.dimension` | `string` | Dimension ID (e.g. `"minecraft:overworld"`) |
| `.health`, `.max_health` | `number` | Current / max HP |
| `.food_level`, `.xp_level` | `integer` | Hunger (0..20) & XP levels |
| `.main_hand`, `.off_hand` | `ItemStack` | Held stacks |
| `.data` | `CompoundTag` | Persistent per-player NBT table (`player.data.key = value`) |
| `:tell(msg)` | `nil` | Chat message (accepts MiniMessage tags `<red><bold>...</bold></red>`) |
| `:actionbar(msg)` | `nil` | Overlay actionbar message (MiniMessage supported) |
| `:give(item_spec)` | `boolean` | Gives item (drops on ground if full); accepts `"2x id"`, table, or `ItemStack` |
| `:heal(amount?)` | `nil` | Heals by `amount` (defaults to `max_health`) |
| `:set_on_fire(seconds)` | `nil` | Ignites player |
| `:add_stage(stage)` / `:remove_stage(stage)` / `:has_stage(stage)` | `boolean` | Built-in synced progression stages |
| `:has_curio(item_id)` / `:has_trinket(item_id)` | `boolean` | Checks equipped Curios (NeoForge) or Trinkets (Fabric) |
| `:count_curio(item_id)` / `:count_trinket(item_id)` | `integer` | Counts total equipped matching accessories |
| `:get_curios(slot?)` / `:get_trinkets(slot?)` | `ItemStack[]` | Lists equipped accessories (all slots or filtered by slot ID) |
| `:send_data(channel, table)` | `nil` | Server→client or client→server custom NBT payload |
| `:hud_set(widget_id, spec)` | `nil` | Syncs a Painter v2 HUD widget to this player |
| `:hud_clear()` | `nil` | Clears all synced HUD widgets |
| `:open_menu(menu_id, pos?)` | `nil` | Opens a zero-restart `luacore.menus` GUI (defaults to player pos) |
| `:run_command(cmd)` | `nil` | Runs command as player (without leading `/`) |
| `:play_sound(sound_id, vol?, pitch?)` | `nil` | Plays sound (`vol=1.0`, `pitch=1.0`) |
| `:reload_textures()` | `boolean` | Pushes latest server pack & triggers client resource reload |
| `:shoot_projectile(proj_id, speed?)` | `Entity\|nil` | Fires a custom LuaCore projectile along look vector |
| `:add_effect(effect_id, ticks?, amp?)` | `nil` | Applies `MobEffect` (`ticks=100`, `amp=0`) |
| `:set_velocity(vx, vy, vz)` | `nil` | Sets motion vector and marks client velocity sync |

### `Entity` (`ctx.entity`, `ctx.target`, `ctx.attacker`, `e.entity`)
| Member | Type / Signature | Notes |
| :--- | :--- | :--- |
| `.type` | `string` | Logical ID (`my_pack:ember_golem` for custom Dual-Engine entities!) |
| `.uuid`, `.name` | `string` | UUID & display name |
| `.x`, `.y`, `.z`, `.pos`, `.level` | `number / BlockPos / Level` | Spatial state |
| `.health`, `.max_health` | `number` | `0.0` for non-living entities |
| `.is_alive`, `.is_player`, `.is_tamed` | `boolean` | State flags (`is_player == false` on non-players) |
| `.owner` | `Entity\|nil` | Tamed entity's owner |
| `.data` | `CompoundTag\|nil` | Persistent NBT table on custom LuaCore entities |
| `:set_health(hp)` | `nil` | Sets living entity health |
| `:set_custom_name(text)` | `nil` | Sets visible custom name (MiniMessage supported) |
| `:set_velocity(vx, vy, vz)` | `nil` | Sets motion vector |
| `:add_effect(effect_id, ticks?, amp?)` | `nil` | Applies `MobEffect` (`ticks=100`, `amp=0`) |
| `:clear_effects()` | `nil` | Removes all active effects |
| `.get_target` / `:set_target(entity\|nil)` | `Entity\|nil` / `nil` | Note: `entity.get_target` is a **property** returning the current `Mob` target (not a method!) |
| `:play_animation(clip, loop?, blend_sec?)` | `boolean` | Plays Blockbench clip on custom LuaCore entities (`loop=false`, `blend_sec=0.15`) |
| `:stop_animation()` | `nil` | Releases manual animation lock back to auto state machine |
| `:shoot_projectile(proj_id, speed?)` | `Entity\|nil` | Fires custom projectile toward target / look direction |
| `:set_on_fire(seconds)`, `:heal(amt)`, `:hurt(amt)`, `:kill()` | `nil` | Combat & life helpers |
| `:teleport(x, y, z)` | `nil` | Teleports entity |
| `:play_sound(sound_id, vol?, pitch?)` | `nil` | Plays sound at entity |
| `:has_curio(id)`, `:count_curio(id)`, `:get_curios(slot?)` | `bool / int / table` | Curios / Trinkets queries (aliases `*_trinket(s)`) |

### `Level` (`ctx.level`, `e.level`, `player.level`)
| Member | Type / Signature | Notes |
| :--- | :--- | :--- |
| `.dimension` | `string` | e.g. `"minecraft:overworld"`, `"minecraft:the_nether"` |
| `.is_client` | `boolean` | `true` on client side, `false` on logical server |
| `.day_time`, `.game_time` | `number` | World time in ticks |
| `.is_raining`, `.is_thundering` | `boolean` | Weather state |
| `.data` | `CompoundTag` | Persistent per-dimension NBT table |
| `:get_block(pos)` or `:get_block(x, y, z)` | `Block` | Returns `Block` handle |
| `:set_block(pos, block_id)` or `:set_block(x, y, z, block_id)` | `boolean` | Sets native block |
| `:explode(x, y, z, radius?, fire?)` | `boolean` | Triggers TNT-style explosion (`radius=3.0`, `fire=false`) |
| `:spawn_entity(entity_id, x, y, z)` | `Entity\|nil` | Spawns **any** vanilla OR custom Dual-Engine LuaCore entity (server only!) |
| `:spawn_projectile(proj_id, x, y, z, vx?, vy?, vz?, speed?)` | `Entity\|nil` | Launches custom projectile from arbitrary coordinates (server only!) |
| `:play_sound(sound_id, x, y, z, vol?, pitch?)` | `nil` | Plays world sound |

### `Server` (`e.server`)
| Member | Type / Signature | Notes |
| :--- | :--- | :--- |
| `.tick_count` | `integer` | Server uptime in ticks |
| `.data` | `CompoundTag` | Global server persistent NBT table |
| `:players()` | `Player[]` | Array (1-based) of online `Player` handles |
| `:tell_all(msg)` | `nil` | Broadcasts MiniMessage chat to all players |
| `:run_command(cmd)` | `nil` | Executes console command (no leading `/`) |
| `:schedule_ticks(ticks, fn)` | `nil` | **Exact method name** (`ticks >= 1`) — executes `fn()` after `ticks` server ticks |
| `:reload_client_textures(player?)` | `boolean` | Pushes server pack & forces texture reload on one player or all players |

### `BlockPos` (`pos`), `Block` (`block`), `BlockEntity` (`be`)
- **`BlockPos`**: `.x`, `.y`, `.z`, `:above(n?)`, `:below(n?)`, `:offset(dx, dy, dz)`, `tostring(pos)` → `"(x, y, z)"`.
- **`Block`**: `.id`, `.pos`, `.x`, `.y`, `.z`, `.is_air`, `:set(block_id)`.
- **`BlockEntity` (`ctx.be`)**:
  - Properties: `.id`, `.data` (persistent `CompoundTag`), `.energy`, `.energy_capacity`, `.fluid_id`, `.fluid_amount`, `.fluid_capacity`, `.slots`.
  - Methods: `:receive_energy(amt) -> int`, `:extract_energy(amt) -> int`, `:fill_fluid(fluid_id, mb) -> int`, `:drain_fluid(mb) -> int`, `:set_fluid(fluid_id, mb)`, `:get_item(slot0) -> ItemStack`, `:set_item(slot0, item_spec)`, `:insert_item(item_spec) -> remainderStack`, `:extract_item(slot0, count?) -> takenStack`, `:play_animation(clip, speed?) -> bool`, `:stop_animation()`, `:mark_dirty()`.

### `ItemStack` (`item`) & `CompoundTag` (`.data`)
- **`ItemStack`**:
  - Read properties: `.id` (logical ID — returns custom ID even for Dynamic Carriers!), `.raw_id`, `.mod`, `.count` (**read/write**), `.max_stack_size`, `.damage` (**read/write**), `.max_damage`, `.is_empty`, `.is_dynamic`, `.display_name`, `.tags` (`string[]`), `.data` (copy of `minecraft:custom_data`).
  - Methods: `:has_tag(tag)`, `:with_count(n)`, `:shrink(n?)`, `:grow(n?)`, `:copy()`, `:with_name(text)`, `:with_lore(lines_or_str)`, `:set_data(tbl)`, `:has_enchantment(ench_id)`, `:to_lua_spec()`.
- **`CompoundTag` (`.data`)**:
  - Direct property read/write: `player.data.kills = (player.data.kills or 0) + 1`, set `nil` to remove!
  - Methods: `:has(key)`, `:remove(key)`, `:keys()`, `:size()`, `:is_empty()`, `:copy()`, `:to_table()`, `:to_snbt()`.
  - Typed constructors: `luacore.nbt.byte(n)`, `.short(n)`, `.int(n)`, `.long(n)`, `.float(n)`, `.double(n)`, `.byte_array(t)`, `.int_array(t)`, `.long_array(t)`, `.uuid(str)`.

---

## 2. Exact Callback `ctx` Table Reference

| Content / Hook | Exact `ctx` Keys | Return Value Effect |
| :--- | :--- | :--- |
| Item `on_use` | `{ level, player, item, hand, is_client }` | Return `true` to mark handled / start `use_duration` |
| Item `on_finish_using` | `{ level, entity, item }` | Optional item spec string/table/stack to replace held item |
| Item `on_release_using` | `{ level, entity, item, charge_ticks, power }` | Ignored |
| Item `on_eat` | `{ level, entity, item }` | Ignored |
| Item `on_hurt_enemy` | `{ item, target, attacker, level }` | Ignored |
| Item `on_mine_block` | `{ item, level, block, entity }` | Ignored |
| Curio `on_tick` / `on_equip` / `on_unequip` | `{ entity, player?, item, slot, index, level, is_client }` | Ignored |
| Curio `can_equip` / `can_unequip` | `{ entity, player?, item, slot, index, level, is_client }` | Return `false` to block equip/unequip |
| Block `on_right_click` | `{ level, pos, block, player, is_client, be? }` | Ignored (skipped if `block_entity.menu` is bound) |
| Block `on_server_tick` / `on_client_tick` | `{ level, pos, block, be, tick }` | Ignored |
| Block `on_step_on` | `{ level, pos, entity }` | Ignored |
| Block `on_random_tick` | `{ level, pos, block }` | Ignored |
| Block `on_neighbor_change` | `{ level, pos, neighbor_pos, powered, be? }` | Ignored (for `type="detector"`, set `ctx.be.data.redstone_power = 0..15`) |
| Menu `on_open` / `on_close` | `{ menu_id, player, pos, be? }` | Ignored |
| Menu `on_slot_changed` | `{ menu_id, slot, item, player, pos, be? }` | Ignored |
| Menu `on_button` | `{ menu_id, button_id, player, pos, be? }` | Ignored |
| Entity `on_spawn` / `on_tick` / `on_client_tick` / `on_death` | `{ entity, level }` | Ignored |
| Entity `on_hurt` | `{ entity, level, amount, attacker? }` | Return `false` to cancel damage |
| Entity `on_attack` | `{ entity, target, level }` | Ignored |
| Entity `on_interact` / `on_tamed` | `{ entity, player, item?, level }` | Ignored |
| Entity `on_ride_tick` | `{ entity, driver, level }` | Ignored |
| Entity `on_animation_event` | `{ entity, event, level }` | Ignored (`event` = timeline string) |
| Projectile `on_hit_entity` | `{ entity, target, owner?, level }` | Ignored |
| Projectile `on_hit_block` | `{ entity, pos, block, owner?, level }` | Ignored |
| Boss Ability `on_windup` / `on_cast` | `{ entity, target?, level, ability_id }` | Ignored |
| Custom AI Goal `can_use/can_continue/start/tick/stop` | `{ entity, target?, level }` | `can_use`/`can_continue` return `boolean` |
| Portal `before_teleport` / `after_teleport` | `{ portal_id, entity, from_dimension, to_dimension }` | `before_teleport` returning `false` cancels teleport |
| Dynamic Tooltip (`luacore.tooltips.dynamic`) | `{ item, player?, shift, ctrl, alt, add(line), clear() }` | Optional string or string[] returned is also appended |
| Keybind `on_press` | `{ key, player }` | Ignored |

---

## 3. Exact `.bbmodel` JSON Schema Accepted by `BlockbenchParser`

If you (or an AI assistant) generate `.bbmodel` files directly, `BlockbenchParser.parseBbmodel(...)` reads **these exact JSON fields**:

```json
{
  "meta": {
    "format_version": "4.10",
    "model_format": "free",
    "box_uv": true
  },
  "name": "my_model",
  "resolution": { "width": 64, "height": 64 },
  "textures": [
    {
      "id": "0",
      "name": "texture.png",
      "width": 64,
      "height": 64,
      "uv_width": 64,
      "uv_height": 64,
      "source": "data:image/png;base64,iVBORw0KGgo..."
    }
  ],
  "elements": [
    {
      "uuid": "cube-torso",
      "name": "torso",
      "type": "cube",
      "from": [-6, 12, -4],
      "to": [6, 26, 4],
      "origin": [0, 19, 0],
      "rotation": [0, 0, 0],
      "inflate": 0,
      "mirror_uv": false,
      "box_uv": true,
      "uv_offset": [0, 16]
    }
  ],
  "outliner": [
    {
      "name": "body",
      "origin": [0, 12, 0],
      "rotation": [0, 0, 0],
      "mirror_uv": false,
      "children": [
        "cube-torso",
        {
          "name": "head",
          "origin": [0, 26, 0],
          "rotation": [0, 0, 0],
          "children": ["cube-head"]
        }
      ]
    }
  ],
  "animations": [
    {
      "name": "idle",
      "loop": "loop",
      "length": 2.0,
      "animators": {
        "body": {
          "name": "body",
          "type": "bone",
          "keyframes": [
            {
              "time": 0.0,
              "channel": "position",
              "interpolation": "linear",
              "data_points": [
                { "x": "0", "y": "math.sin(q.anim_time * 180) * 0.6", "z": "0" }
              ]
            }
          ]
        },
        "effects": {
          "name": "effects",
          "type": "effect",
          "keyframes": [
            { "time": 0.25, "channel": "sound", "data_points": [{ "effect": "minecraft:entity.blaze.shoot" }] },
            { "time": 0.35, "channel": "particle", "data_points": [{ "effect": "minecraft:flame", "locator": "body" }] },
            { "time": 0.50, "channel": "timeline", "data_points": [{ "script": "impact_event" }] }
          ]
        }
      }
    }
  ],
  "display": {
    "gui": { "rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.625, 0.625, 0.625] }
  }
}
```

### Key `.bbmodel` Parser Rules
- **Coordinate System:** 16 units = 1 Minecraft block (`1.0`). Entity origin `[0, 0, 0]` is feet-center; block origin is `[0..16, 0..16, 0..16]` (centered automatically in `DynamicBlockEntityRenderer` around `[8, 0, 8]`).
- **Box UV vs Per-Face UV:**
  - Set `"box_uv": true` and `"uv_offset": [u, v]` (uses standard Minecraft Bedrock box-UV unfolding sized by `resolution.width × height`), **OR**
  - Set `"box_uv": false` and provide `"faces": { "north": { "uv": [u0, v0, u1, v1], "rotation": 0, "texture": 0 }, ... }` for `"north"`, `"south"`, `"east"`, `"west"`, `"up"`, `"down"` (`"texture": null` culls a face).
- **Embedded Textures:** `textures[0].source` accepts `"data:image/png;base64,..."` or raw Base64 PNG; LuaCore decodes and uploads it to OpenGL automatically as a `DynamicTexture` — no separate `.png` required!
- **Animation Loop Values:** `"loop"` (`LOOP`), `"hold"` / `"hold_on_last_frame"` (`HOLD_ON_LAST_FRAME`), `"once"` (`ONCE`).
- **Animation Channels:** `"position"`, `"rotation"`, `"scale"` (all in degrees/pixels; `data_points[0]` is `pre`, optional `data_points[1]` is `post` for discontinuous keyframes).
- **Interpolation Values:** `"linear"`, `"smooth"` / `"catmullrom"`, `"step"`, `"bezier"`.

---

## 4. Exact Valid Enum Constants

- **Item `type`:** `"basic"`, `"sword"`, `"pickaxe"`, `"axe"`, `"shovel"`, `"hoe"`, `"shears"`, `"helmet"`, `"chestplate"`, `"leggings"`, `"boots"`, `"bow"`, `"music_disc"`, `"spawn_egg"`.
- **Item `rarity`:** `"common"`, `"uncommon"`, `"rare"`, `"epic"`.
- **Item `use_animation`:** `"none"`, `"eat"`, `"drink"`, `"block"`, `"bow"`, `"spear"`, `"crossbow"`, `"spyglass"`.
- **Block `type`:** `"basic"`, `"slab"`, `"stairs"`, `"fence"`, `"fence_gate"`, `"pressure_plate"`, `"wall"`, `"button"`, `"falling"`, `"crop"`, `"cardinal"`, `"detector"`.
- **Block `sound`:** `"stone"`, `"wood"`, `"metal"`, `"glass"`, `"wool"`, `"sand"`, `"gravel"`, `"grass"`, `"snow"`, `"amethyst"`, `"deepslate"`, `"slime"`, `"honey"`, `"sculk"`, `"crop"`, `"none"`.
- **Block `render_type`:** `"solid"`, `"cutout"`, `"cutout_mipped"`, `"translucent"`.
- **Entity `archetype`:** `"monster"`, `"boss"`, `"animal"`, `"tamable"`, `"passive"`, `"npc"`, `"merchant"`, `"flying"`, `"aquatic"`, `"projectile"`, `"vehicle"`, `"display"`, `"area_effect"`.
- **BossBar `color`:** `"pink"`, `"blue"`, `"red"`, `"green"`, `"yellow"`, `"purple"`, `"white"`. **BossBar `overlay`:** `"progress"`, `"notched_6"`, `"notched_10"`, `"notched_12"`, `"notched_20"`.
- **HUD `type`:** `"rect"`, `"gradient"`, `"bar"`, `"text"`, `"item"`, `"texture"` (alias `"image"`). **HUD `draw` / `layer`:** `"ingame"`, `"screen"`.
- **Attribute `operation`:** `"add_value"`, `"add_multiplied_base"` (`"multiply_base"`), `"add_multiplied_total"` (`"multiply_total"`).
- **Curios / Trinkets `curio.drop_rule`:** `"default"`, `"keep"`, `"destroy"`, `"always_drop"`.
- **Recipe Schema `role`:** `"INPUT_ITEM"`, `"INPUT_ITEM_LIST"`, `"INPUT_COUNTED_ITEM"`, `"OUTPUT_ITEM"`, `"OUTPUT_CHANCE_LIST"`, `"OUTPUT_WRAPPED_CHANCE_LIST"`, `"INT"`, `"FLOAT"`, `"BOOL"`, `"STRING"`.
