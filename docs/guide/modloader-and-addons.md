# LuaCore Modloader, Universal Addons & LAN Sync (v2.0)

Starting in **`2.0.0-alpha.1`**, LuaCore operates as a full-featured **Lua Modloader** running cleanly on top of both **NeoForge 1.21.1** and **Fabric 1.21.1** — letting you ship standalone `.luamod` / `.zip` mods, write addons for *any* Java or LuaCore mod, customize Minecraft screens, select mods per-world, and auto-download required mods over LAN with SHA-256 verification.

---

## 1. Packaging LuaCore Mods (`luacore/mods/` + `luacore.mod.lua`)

Drop either an unpacked folder or a packaged `.luamod` / `.zip` archive into `./luacore/mods/`:

```text
luacore/
└── mods/
    ├── my_magic_mod/
    │   ├── luacore.mod.lua        # Canonical Lua manifest (returns a table)
    │   ├── icon.png               # Optional 64x64 / 32x32 PNG icon
    │   ├── content/               # Items, blocks, entities, fluids, effects, menus, portals, boot sounds
    │   ├── startup_scripts/       # Early boot hooks
    │   ├── server_scripts/        # Recipes, loot, worldgen, structures, events, APIs
    │   ├── client_scripts/        # Screen customization, tooltips, HUD, lang, sounds, GuideME
    │   ├── lib/                   # Reusable require() modules
    │   ├── assets/                # Textures, 3D .bbmodel models, .ogg sounds
    │   └── data/                  # Datapacks, dimensions, jukebox_song, custom JSON
    └── create_brass_addon.luamod  # Packaged ZIP archive with the same structure!
```

> All LuaCore mods live strictly inside `./luacore/mods/` (unpacked folders, `.luamod`, or `.zip` archives with `luacore.mod.lua`).

### Complete Canonical Manifest (`luacore.mod.lua`)

```lua
return {
    id = "brass_expansion",
    name = "Brass Expansion",
    version = "1.2.0",
    authors = { "Bitlcraft" },             -- string or string[] (`author` alias also accepted)
    description = "Adds new brass machinery and Create 6.0+ integrations written 100% in Lua.",
    icon = "icon.png",                     -- relative PNG path inside mod; OR use icon_base64 / icon_pixels + icon_palette:
    -- icon_base64 = "data:image/png;base64,iVBORw0KGgo...",
    -- icon_pixels = { "....", ".RR.", ".RR.", "...." },
    -- icon_palette = { ["."] = "transparent", ["R"] = "#FF3355" },
    homepage = "https://example.com",
    sources = "https://github.com/example/brass_expansion",
    license = "MIT",
    environment = "both",                  -- "both" (default) | "client" | "server"
    prefer_native = true,                  -- boolean; advises restart only when running in Dynamic mode
    java_packages = { "com.simibubi.create." }, -- optional extra ClassFilter package allowlist

    -- Dependencies: supports BOTH map form AND array form (works for BOTH Java mods & LuaCore mods!)
    -- Array form: { "sanguis_arcana", { id = "curios", version = ">=9.0.0", optional = true, reason = "Charm slots" } }
    -- Map form:
    dependencies = {
        create = ">=6.0.0",                -- semver: "*", ">=1.0.0", "^1.2", "~1.2.0", "1.0.0 - 2.0.0"
        curios = { version = ">=9.0.0", optional = true, reason = "Enables charm slots" },
        my_core_lib = ">=1.0.0",
    },

    conflicts = { "incompatible_mod_id" }, -- list of Java or LuaCore mod IDs that cannot run alongside this mod

    -- Auto-generates an in-game "Configure" GUI screen inside LuaCore Mods!
    -- Supports BOTH array form (`{ { key = "...", ... } }`) AND keyed map form (`{ my_key = { ... } }`).
    -- Valid `type` values: "boolean" ("bool"), "int" ("integer"), "float" ("double"/"number"), "string", "enum" (uses `options`), "color".
    config_schema = {
        { key = "enable_extra_recipes", type = "boolean", default = true, label = "Extra Recipes", tooltip = "Adds brass pressing recipes." },
        { key = "bonus_damage", type = "int", default = 4, min = 0, max = 50, label = "Bonus Damage", description = "Extra sword damage." },
        { key = "multiplier", type = "float", default = 1.5, min = 0.1, max = 10.0, label = "Speed Multiplier" },
        { key = "greeting", type = "string", default = "Hello!", label = "Greeting Text" },
        { key = "tier", type = "enum", default = "normal", options = { "easy", "normal", "expert" }, label = "Difficulty Tier" },
    },
}
```

### Reading & Writing Per-Mod Configs (`luacore.config`)

Per-mod settings save automatically to `luacore/config/mods/<mod_id>.json` and are read/written anywhere with `luacore.config`:

```lua
-- Explicit mod ID (works from any script or callback):
local dmg = luacore.config.get("brass_expansion", "bonus_damage")
luacore.config.set("brass_expansion", "bonus_damage", 8)
local all_settings = luacore.config.all("brass_expansion")

-- Shorthand during top-level script loading (defaults to the current mod's ID):
local mult = luacore.config.get("multiplier")
```

- Missing required dependencies automatically block the mod with a clear **`Missing Dependency`** status, display a non-blocking **Dependency Warning Screen** on Title Screen (plus a red `(!)` badge on the **LuaCore Mods** button), and never crash Minecraft.
- Active LuaCore mods are **topologically sorted** so base mods always load before addons that depend on them.

---

## 2. In-Game Modloader GUI (`LuaCore Mods`)

Click **LuaCore Mods** on the **Title Screen** (or Pause Screen) to open the built-in Mod Manager:
- Live search by name, ID, author, or status.
- Exact status badges:
  - **Enabled • Native** (all boot-promotable `mode = "auto"` / `"native"` content registered natively at boot; intentional `mode = "dynamic"` items do *not* trigger a false restart warning!)
  - **Enabled • Dynamic (restart for Native)** (new `mode = "auto"` content enabled/hot-reloaded after boot — works immediately via carriers, promotes natively on next restart)
  - **Enabled • Active** (script/addon/UI mod with no native registry items needing restart)
  - **Disabled**, **Missing Dependency**, **Mod Conflict**, **Load Error**, **Isolated in Host World**.
- 4 scrollable inspector tabs with internal right-edge scrollbars: **Description**, **Dependencies**, **Registered Content**, and **Errors**.
- One-click **Enable / Disable**, **Configure** (auto-generated from `config_schema`), **Pack to `.luamod`** (exports to `luacore/exported/`), **Open Mods Folder**, **Hot-Reload Mods**, and **LuaCore Settings** (`config/luacore.toml`).

---

## 3. Universal Addons for ANY Mod (`luacore.java`, `registries`, `capabilities`, `components`, `api`)

### 3.1. Minimal 2-Mod Addon Pattern (`base_mod` + `addon_mod`)

```lua
-- luacore/mods/magic_core/luacore.mod.lua
return { id = "magic_core", name = "Magic Core", version = "1.0.0" }

-- luacore/mods/magic_core/server_scripts/api.lua
local API = {}
function API.cast_spell(player, spell_id)
    player:actionbar("<aqua>Cast " .. spell_id .. "!</aqua>")
    return true
end
luacore.api.export("magic_core", API)
```

```lua
-- luacore/mods/magic_create_addon/luacore.mod.lua
return {
    id = "magic_create_addon",
    name = "Magic Core: Create Addon",
    version = "1.0.0",
    dependencies = {
        magic_core = ">=1.0.0",
        create = { version = ">=6.0.0", optional = true },
    },
}

-- luacore/mods/magic_create_addon/server_scripts/addon.lua
local magic = luacore.api.get("magic_core")
if magic then
    luacore.events.on("item.right_clicked", "minecraft:blaze_rod", function(e)
        magic.cast_spell(e.player, "solar_flare")
    end)
end
```

**`luacore.api` Scope & Reload Rules:**
- LuaCore runs a single shared Cobalt VM per JVM process (in singleplayer, `content/`, `server_scripts/`, and `client_scripts/` share the same `luacore.api` map; on dedicated servers, server and client are separate JVMs).
- `luacore.api` is **not** wiped automatically on `/luacore reload` — re-calling `luacore.api.export("name", tbl)` cleanly replaces the entry in place.
- Methods: `luacore.api.export(name, val)`, `luacore.api.get(name)`, `luacore.api.has(name)`, `luacore.api.list()`.

### 3.2. Universal Java Interop Bridge (`luacore.java`)

```lua
-- Always wrap optional third-party class loads in pcall() — throws a LuaError if missing,
-- blocked by ClassFilter, or disabled during remote LAN sessions!
local ok, Create = pcall(luacore.java.load_class, "com.simibubi.create.Create")
if ok and Create then
    print("Create mod ID:", Create.ID) -- static field / enum / static method
end

-- Constructors: BOTH `Cls.new(...)` AND `Cls(...)` work!
local SB = luacore.java.load_class("java.lang.StringBuilder")
local sb = SB.new("Hello ")    -- or SB("Hello ")
sb:append("LuaCore!")          -- instance methods accept BOTH `sb:append(x)` AND `sb.append(x)`
print(tostring(sb))

-- Dynamic Java interface proxy:
local pred = luacore.java.proxy("java.util.function.Predicate", {
    test = function(x) return x ~= nil end,
})

-- Typed Java arrays, type inspection & deep conversion to Lua tables:
local arr = luacore.java.array("java.lang.String", { "a", "b", "c" })
local isStr = luacore.java.is_instance(sb, "java.lang.CharSequence")
local className = luacore.java.type_of(sb) -- "java.lang.StringBuilder"
local luaTable = luacore.java.to_lua(arr)  -- { "a", "b", "c" }
```

**Default `ClassFilter` Security Policy:**
- **Always allowed by default:** `net.minecraft.*`, `com.mojang.*`, `com.luacore.api.*`, `net.neoforged.neoforge.*`, `net.neoforged.fml.event.*`, `net.fabricmc.fabric.api.*`, `java.util.function.*`, `java.util.Optional`, `java.util.UUID`, `java.util.ArrayList`, `java.util.HashMap`, `java.util.LinkedHashMap`, `java.util.HashSet`, `java.lang.Math`, `String`, `StringBuilder`, and primitive wrappers.
- **Third-party mod packages** (`com.simibubi.create.*`, `mekanism.*`, etc.): auto-allowed when `auto_allow_loaded_mod_packages = true` in `config/luacore.toml` (default `true`), or explicitly whitelisted via `java_packages` in `luacore.mod.lua` / `+pkg.` in `luacore/config/luacore.classfilter.txt`.
- **Always hard-blocked:** `java.lang.Runtime`, `Process`, `ProcessBuilder`, `ClassLoader`, `Class`, `Thread`, `System`, `java.lang.reflect.*`, `java.lang.invoke.*`, `java.io.*`, `java.nio.file.*`, `java.net.*`, `java.security.*`, `javax.script.*`, `sun.*`, `jdk.*`, `org.spongepowered.asm.*`.
- **LAN safety:** Disabled by default for remote LAN-downloaded mods (`allow_java_bridge_for_remote_mods = false` in `config/luacore.toml`).

### 3.3. Registries, DataComponents, Capabilities & Mod Queries

```lua
-- 1. Inspect ANY vanilla or modded Registry (BuiltInRegistries + active dynamic RegistryAccess!)
local regs = luacore.registries.list()
if luacore.registries.contains("minecraft:item", "create:brass_ingot") then
    local keys = luacore.registries.keys("minecraft:enchantment")
    local rawObj = luacore.registries.get("minecraft:item", "create:brass_ingot")
end

-- 2. Read / write / remove ANY mod's MC 1.21.1 DataComponents via Codec + NbtOps!
local data = stack:get_component("minecraft:custom_data")
stack:set_component("minecraft:max_stack_size", 16)
local has = stack:has_component("minecraft:enchantments")
stack:remove_component("minecraft:custom_name")
local allComps = stack:list_components()

-- 3. Cross-loader Block Capabilities (also available as `block:get_capability(kind, side?)`!)
-- Valid `side` strings: "up" ("top"), "down" ("bottom"), "north", "south", "east", "west", or nil
local energy = level:get_capability(pos, "energy", "up") -- "energy" | "fe" | "neoforge:energy"
if energy and energy:can_receive() then
    local stored = energy:get_stored()
    local cap = energy:get_capacity()
    local accepted = energy:insert(500, false) -- (amount, simulate?)
    local taken = energy:extract(100, false)
end

local fluid = level:get_capability(pos, "fluid", "north") -- "fluid" | "fluids" | "neoforge:fluid_handler"
if fluid and fluid:get_tanks() > 0 then
    local info = fluid:get_fluid(0) -- { id = "minecraft:water", amount = 1000, is_empty = false }
    fluid:fill("minecraft:water", 250, false)
    local drained = fluid:drain(100, false) -- { id = "...", amount = ..., is_empty = ... }
end

local inv = level:get_capability(pos, "item", "down") -- "item" | "items" | "neoforge:item_handler"
if inv then
    local slots = inv:get_slots()
    local st = inv:get_stack(0)
    local remainder = inv:insert(0, "4x minecraft:iron_ingot", false)
    local taken = inv:extract(0, 2, false)
end

-- Any custom third-party NeoForge BlockCapability ID returns a wrapped Java object proxy:
local customCap = level:get_capability(pos, "mekanism:chemical_handler", "up")

-- 4. Unified mod queries (Java NeoForge/Fabric mods AND LuaCore mods!)
if luacore.mods.is_loaded("create") then
    print("Create version:", luacore.mods.version("create"))
end
local info = luacore.mods.get("brass_expansion") -- { id, name, version, type, status, sha256, ... }
local allLuaMods = luacore.mods.list("luacore")  -- "all" (default) | "java" | "luacore"
local selfMod = luacore.mods.current()           -- current mod info during script loading
```

---

## 4. Screen Customization (`luacore.screens`), Client Helpers (`luacore.client`) & Custom Sounds (`luacore.sounds`)

### 4.1. Screen Customization & Standalone Lua Screens (`luacore.screens`)

All `luacore.screens.*` calls belong in `client_scripts/`.

**Supported `on_init(pattern, fn)` / `on_render(pattern, fn)` screen patterns:**
- Aliases: `"title"` / `"main_menu"` (`TitleScreen`), `"pause"` (`PauseScreen`), `"create_world"` (`CreateWorldScreen`), `"*"` (every screen).
- Or any screen's simple or full Java class name (case-insensitive substring match, e.g. `"InventoryScreen"`).

```lua
-- Customize TitleScreen branding & splash
luacore.screens.set_title_branding({
    lines = { "<gold><bold>My Modpack v2.0</bold></gold>", "<gray>Powered by LuaCore Modloader</gray>" },
    splash = "<aqua>Now with 0-Java Modding!</aqua>",
    background_tint = "#22000000", -- optional ARGB overlay tint
    hide_realms = true,
})

-- Hook ANY screen's init:
-- `screen` fields: .name, .class_name, .title, .width, .height
-- `screen` methods: :add_button(spec), :add_label(spec), :add_image(spec), :widgets(),
--   :hide_widget(index_or_text), :remove_widget(index_or_text), :move_widget(matcher, x, y, w?), :set_widget_text(matcher, text)
luacore.screens.on_init("title", function(screen)
    screen:add_button({
        x = 10, y = 40, w = 110, h = 20,
        text = "<gold>Open Guide</gold>",
        tooltip = "Opens custom Lua screen",
        on_click = function()
            luacore.screens.open("my_mod:welcome", { page = 1 }) -- works on TitleScreen AND in-world!
        end,
    })
end)

-- Hook ANY screen's post-render pass:
-- `ctx` fields: .name, .class_name, .width, .height, .mouse_x, .mouse_y
-- `ctx` draw helpers: ctx.draw_rect(x,y,w,h,col), ctx.draw_gradient(x,y,w,h,c1,c2),
--   ctx.draw_text(txt,x,y,col?,shadow?), ctx.draw_centered_text(txt,x,y,col?),
--   ctx.draw_texture(tex_id,x,y,w,h), ctx.draw_item(item_spec,x,y)
luacore.screens.on_render("title", function(ctx)
    ctx.draw_rect(6, ctx.height - 20, 140, 14, "#AA121520")
    ctx.draw_text("<aqua>Custom Overlay</aqua>", 10, ctx.height - 17, "#FFFFFFFF", true)
end)

-- Register a completely custom standalone GUI Screen in Lua!
-- Declarative widget `type`s: "button", "input" ("textbox"), "label" ("text"), "image" ("texture"), "item".
-- Coordinates are relative to panel top-left unless `absolute = true`. Both `w`/`width` and `h`/`height` work!
luacore.screens.register("my_mod:welcome", {
    title = "<gold>Welcome Adventurer</gold>",
    width = 300, height = 180,
    background_color = "#E6161822",        -- or `background_texture = "my_mod:textures/gui/bg.png"`
    show_title = true,
    show_close_button = true,
    widgets = {
        { type = "label", x = 150, y = 34, centered = true, text = "Choose your starting kit:" },
        { type = "item", x = 20, y = 58, item = "minecraft:diamond" },
        { type = "image", x = 250, y = 54, w = 24, h = 24, texture = "minecraft:textures/item/nether_star.png" },
        { type = "input", id = "code", x = 80, y = 60, w = 140, h = 20, default = "HERO", max_length = 64 },
        { type = "button", id = "claim", x = 90, y = 95, w = 120, h = 20, text = "<green>Claim</green>",
          tooltip = "Redeem code",
          on_click = function(ctx)
              -- ctx fields: .id, .width, .height, .panel_x, .panel_y, .panel_width, .panel_height, .mouse_x, .mouse_y, .params
              -- ctx helpers: ctx.get_input(id), ctx.set_input(id, val), ctx.close()
              luacore.client.toast({
                  title = "<gold>Claimed!</gold>",
                  subtitle = ctx.get_input("code"),
                  icon = "minecraft:diamond",
                  duration = 4000,
              })
              ctx.close()
          end },
    },
    on_open = function(ctx) end,
    on_render = function(ctx)
        -- Same ctx fields + all `ctx.draw_*` helpers!
    end,
    on_key = function(ctx)
        -- ctx.key, ctx.scan_code, ctx.modifiers; return true to consume key press
    end,
    on_close = function(ctx) end,
})
```

Built-in screen IDs you can open anytime via `luacore.screens.open(id)`:
- `"luacore:mods"` — opens the LuaCore Modloader Manager screen.
- `"luacore:settings"` — opens the in-game `config/luacore.toml` editor.
- Call `luacore.screens.close()` to close the currently open screen.

### 4.2. Client Helpers (`luacore.client`)

- **`luacore.client.toast(opts)`** (or positional `luacore.client.toast(title, subtitle?, icon_spec?)`):
  - `title` (string / MiniMessage / text table)
  - `subtitle` (alias `description`)
  - `icon` (optional item spec string, e.g. `"minecraft:nether_star"`)
  - `duration` (optional milliseconds, default `4500`)
  - *Tip:* To trigger a toast from `server_scripts/`, send a tiny packet with `player:send_data("my_mod:toast", { title = ..., subtitle = ... })` and handle it via `luacore.network.on("my_mod:toast", ...)` in `client_scripts/`!
- **`luacore.client.open_mods_screen()`** — opens the `LuaCore Mods` GUI screen.

### 4.3. Custom Sounds (`luacore.sounds.register`) & `jukebox_song`

Place `.ogg` files in `assets/<ns>/sounds/` and register them:

```lua
-- Register in `content/` (RECOMMENDED) so LuaCore ALSO registers a native boot `SoundEvent`
-- (required for `data/<ns>/jukebox_song/*.json` string sound IDs and `/playsound` autocomplete!).
-- Calling `luacore.sounds.register` in `client_scripts/` also works dynamically for `play_sound`!
luacore.sounds.register("my_mod:arcane_gong", {
    sounds = { "my_mod:arcane_gong" }, -- string or string[] (alias: `sound`)
    subtitle = "Arcane Gong rings",
    stream = false,                    -- set `true` for long music tracks / music discs (.ogg)!
    volume = 1.0,
    pitch = 1.0,
})
```

- Works everywhere: `level:play_sound(...)`, `player:play_sound(...)`, `entity:play_sound(...)`, entity `ambient_sound`/`hurt_sound`/`death_sound`/`step_sound`, Boss `abilities[].sound`, `projectile.hit_sound`, and `.bbmodel` animation timeline sound events!
- **Jukebox Songs (`data/<ns>/jukebox_song/<track>.json`)**:
  - When `luacore.sounds.register("my_mod:disc_theme", { stream = true, ... })` is placed in **`content/`**, the sound is registered natively in `BuiltInRegistries.SOUND_EVENT` at boot, so `"sound_event": "my_mod:disc_theme"` works directly in `jukebox_song` JSON!
  - Alternatively, vanilla MC 1.21.1 also accepts an inline sound object `{ "sound_event": { "sound_id": "my_mod:disc_theme" }, ... }` if the sound was registered dynamically in `client_scripts/`.

---

## 5. Per-World Mod Selection & LAN Auto-Download with SHA-256 Isolation

1. On **Create New World**, click **LuaCore Mods...** to pick the exact LuaCore mods for that world (stored in `<world>/luacore_world_mods.json`). Globally-disabled mods enabled for a specific world activate cleanly via Dual-Engine!
2. When you **Open to LAN** or host a server, joining players receive a verified SHA-256 manifest of the world's required LuaCore mods:
   - Missing or different-hash mods open a **Modal Download Consent Screen** showing authors, sizes, `prefer_native` notices, and live progress bar.
   - Downloaded `.luamod` archives save straight into `luacore/mods/`.
   - **Zero Overwrite Guarantee**: If Player 2 already has a different version (or different mod with the same name/ID), LuaCore compares SHA-256 hashes and saves the host's copy with a 6-character random suffix (e.g. `my_mod_2DC7lf.luamod`)!
   - **Strict Foreign-World Isolation**: Any extra personal LuaCore content mods installed on Player 2 that are NOT in Player 1's world are automatically isolated for the duration of the session so they never interfere with the host's world, then restored cleanly upon disconnect!

---

## 6. Main Compatibility Config (`config/luacore.toml`)

LuaCore generates a richly documented **`config/luacore.toml`** directly in Minecraft's main `config/` folder (also editable in-game via **Title Screen -> LuaCore Mods -> LuaCore Settings**). Every integration, mixin hook, UI button, networking sync, and addon bridge defaults to `true` (except `allow_java_bridge_for_remote_mods = false` for safety), with per-option notes explaining which conflicting third-party mods (FancyMenu, PackMenu, ModMenu, REI/EMI, Accessories, Iris/OptiFine, GeckoLib, FastWorkbench, etc.) each toggle resolves.

---

## 7. Migrating from LuaCore 1.0-alpha to 2.0

1. **Move your pack into `luacore/mods/<my_mod>/`** and add a `luacore.mod.lua` manifest at its root (the legacy flat `./luacore/` workspace was removed in v2.0).
2. **Switch config edits to `config/luacore.toml`** (replaces old `luacore/config/common.json`) and use `config_schema` + `luacore.config.get(mod_id, key)` for per-mod user settings.
3. **Portal `before_teleport` return polarity**: returning `false` (or calling `ctx:cancel()`) cancels teleportation; returning `true` or `nil` allows it.
4. **Native persistence**: `player.data`, `level.data`, `server.data`, and player stages auto-persist via `SavedData` — no manual JSON saving workaround needed.
5. **Component-aware inventory & Curios helpers**: replace manual slot loops with `player:has_item(spec, count?)`, `player:count_item(spec)`, `player:remove_item(spec, count?)`, `player:has_curio(id)`, and `stack:get_component(id)` / `stack:set_component(id, val)`.
6. **Custom sounds**: move `luacore.sounds.register(...)` calls for music discs (`jukebox_song`) into `content/` so they register natively into `SOUND_EVENT` at boot.
