# Core Concepts

## ItemStack String & Table DSL

Anywhere LuaCore expects an item stack (recipes, loot, `player:give`, trades), pass either a concise string or a declarative table:

```lua
-- String DSL (minecraft: namespace is optional)
"apple"
"minecraft:diamond_sword"
"3x minecraft:stick"
"my_pack:ruby_blade" -- works for BOTH native and zero-restart dynamic items!

-- Table DSL (with 1.21 Data Components!)
player:give({
    id = "minecraft:diamond_sword",
    count = 1,
    name = "<gold><bold>Excalibur</bold></gold>",
    lore = {
        "<gray>Forged in ancient flame</gray>",
        "<aqua>Bound to the wielder</aqua>",
    },
    damage = 10,
    data = { tier = 3, owner = "Arthur" },
})
```

### ItemStack Properties & Methods

| Member | Type | Description |
|---|---|---|
| `stack.id` | `string` | Logical ID (`"my_pack:ruby_blade"`, even when backed by a Dynamic Carrier) |
| `stack.raw_id` | `string` | Underlying Minecraft registry ID |
| `stack.mod` | `string` | Namespace (`"minecraft"`, `"my_pack"`) |
| `stack.count` | `integer` | Writable stack size (`stack.count = 16`) |
| `stack.damage` / `stack.max_damage` | `integer` | Current / maximum durability |
| `stack.is_dynamic` | `boolean` | `true` if currently running on a zero-restart Dynamic Carrier |
| `stack.tags` | `string[]` | List of `"#namespace:path"` item tags |
| `stack.data` | `CompoundTag` | Live `custom_data` component proxy |
| `stack:has_tag(tag)` | `boolean` | Checks item tag (`"#c:ingots/iron"` or `"c:ingots/iron"`) |
| `stack:with_count(n)` | `ItemStack` | Returns copy with count `n` |
| `stack:shrink(n)` / `stack:grow(n)` | `ItemStack` | Mutates stack count in place |
| `stack:with_name(text)` / `stack:with_lore(lines)` | `ItemStack` | Returns copy with custom name/lore |
| `stack:has_enchantment(id)` | `boolean` | Checks whether enchantment ID is present |
| `stack:to_lua_spec()` | `string` | Formats copy-pasteable Lua literal |

## Ingredient DSL

Supported uniformly across recipes, loot, tooltips, and filters:

| Syntax | Meaning |
|---|---|
| `"-"` | Empty ingredient (matches nothing) |
| `"*"` | Wildcard (matches any non-air item) |
| `"minecraft:iron_ingot"` | Single item ID |
| `"#c:ingots/iron"` | Item tag (no `Ingredient.of(...)` wrapper ever needed!) |
| `"@create"` | Every item from a mod namespace |
| `"/.*_sword$/"` | Regex match against item IDs |
| `{ "minecraft:coal", "minecraft:charcoal" }` | Array union (matches any) |

## Persistent Data (`player.data`, `level.data`, `server.data`, `be.data`)

LuaCore exposes Minecraft `CompoundTag` persistent storage with clean Lua metatable indexing — **restoring ergonomic property access in MC 1.21.1**!

```lua
luacore.events.on("player.logged_in", function(e)
    local d = e.player.data
    if not d.starter_received then
        d.starter_received = true
        d.login_count = 1
        d.tags = { "vip", "beta" }
    else
        d.login_count = (d.login_count or 0) + 1
    end
end)
```

### Explicit Typed NBT Constructors (`luacore.nbt`)

Need exact NBT primitives or arrays without JVM overload headaches? Use `luacore.nbt`:

```lua
player.data.small_flag = luacore.nbt.byte(1)
player.data.big_timestamp = luacore.nbt.long(1700000000000)
player.data.scores = luacore.nbt.int_array({ 10, 20, 30 })
player.data.owner_uuid = luacore.nbt.uuid("123e4567-e89b-12d3-a456-426614174000")
```

## Unified Text & Mini-Tags

Every message, display name, tooltip, HUD text, and menu title accepts **Mini-tags** OR rich Lua tables:

```lua
-- Mini-tags
player:tell("<gold><bold>Quest Complete!</bold></gold> <#55FF55>+500 XP")

-- Rich table with hover & click actions
player:tell({
    text = "[Click to Heal]",
    color = "aqua",
    bold = true,
    hover = "<gray>Runs /heal immediately</gray>",
    click_command = "/heal",
})
```

## Cross-Loader Fluid Units (`luacore.fluid_amounts`)

NeoForge uses **1000 mB / bucket** while Fabric uses **81,000 droplets / bucket**. Use `luacore.fluid_amounts` so your scripts work identically on both loaders:

```lua
local one_bucket = luacore.fluid_amounts.BUCKET      -- 1000 (NeoForge) / 81000 (Fabric)
local one_ingot  = luacore.fluid_amounts.INGOT       -- 90 / 9000
local custom     = luacore.fluid_amounts.from_mb(250) -- 250 / 20250
```

## Sandboxed File I/O & JSON (`luacore.io` / `luacore.json`)

Scripts can safely persist custom config/data inside `luacore/config/` (path traversal `..` and symlinks outside the sandbox are blocked):

```lua
luacore.json.write("my_pack/balance.json", { boss_hp = 500, hard_mode = true })
local cfg = luacore.json.read("my_pack/balance.json")
console.info("Loaded boss HP:", cfg.boss_hp)
```

## Time Constants & ID Helpers

- Global time constants *(in **milliseconds** — NOT game ticks! For `server:schedule_ticks(ticks, fn)`, use **20 ticks = 1 second**)*: `TICK` (`50` ms), `SECOND` (`1000` ms), `MINUTE` (`60000` ms), `HOUR` (`3600000` ms).
- ID helpers (100% `Locale.ROOT`-safe): `luacore.id.normalize("apple")` → `"minecraft:apple"`, `luacore.id.namespace(id)`, `luacore.id.path(id)`.
