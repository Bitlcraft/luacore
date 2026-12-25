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
    │   ├── content/               # Items, blocks, entities, fluids, effects, menus, portals
    │   ├── startup_scripts/       # Early boot hooks
    │   ├── server_scripts/        # Recipes, loot, worldgen, structures, events, APIs
    │   ├── client_scripts/        # Screen customization, tooltips, HUD, lang, sounds
    │   ├── lib/                   # Reusable require() modules
    │   ├── assets/                # Textures, 3D .bbmodel models, .ogg sounds
    │   └── data/                  # Datapacks, dimensions, custom JSON
    └── create_brass_addon.luamod  # Packaged ZIP archive with the same structure!
```

> Legacy flat folders directly under `./luacore/` (`content/`, `server_scripts/`, etc.) continue working as the implicit **LuaCore Root Workspace** mod (`__workspace__`), toggleable in `config/luacore.toml`.

### Canonical Manifest (`luacore.mod.lua`)

```lua
return {
    id = "brass_expansion",
    name = "Brass Expansion",
    version = "1.2.0",
    authors = { "Bitlcraft" },
    description = "Adds new brass machinery and Create 6.0+ integrations written 100% in Lua.",
    icon = "icon.png",          -- or icon_base64 / icon_pixels + icon_palette
    license = "MIT",
    environment = "both",       -- "both" | "client" | "server"
    prefer_native = true,       -- advises restart after hot-install for full Native registration

    -- Strict dependency enforcement (both Java NeoForge/Fabric mods AND other LuaCore mods!)
    dependencies = {
        create = ">=6.0.0",
        curios = { version = ">=9.0.0", optional = true, reason = "Enables charm slots" },
        my_core_lib = ">=1.0.0"
    },

    conflicts = { "incompatible_mod_id" },

    -- Automatically generates an in-game "Configure" GUI screen inside LuaCore Mods!
    config_schema = {
        { key = "enable_extra_recipes", type = "boolean", default = true, label = "Extra Recipes", tooltip = "Adds brass pressing recipes." },
        { key = "bonus_damage", type = "int", default = 4, min = 0, max = 50, label = "Bonus Damage" },
        { key = "multiplier", type = "float", default = 1.5, min = 0.1, max = 10.0, label = "Speed Multiplier" },
        { key = "tier", type = "enum", default = "normal", options = { "easy", "normal", "expert" }, label = "Difficulty Tier" }
    }
}
```

- Missing required dependencies automatically block the mod with a clear **`Missing Dependency`** status, display a non-blocking **Dependency Warning Screen** on Title Screen (plus a red `(!)` badge on the **LuaCore Mods** button), and never crash Minecraft.
- Dependencies are topologically sorted so base LuaCore mods always load before addons that depend on them.
- Per-mod settings save to `luacore/config/mods/<mod_id>.json` and are read anywhere via:
  ```lua
  local dmg = luacore.config.get("brass_expansion", "bonus_damage")
  luacore.config.set("brass_expansion", "bonus_damage", 8)
  ```

---

## 2. In-Game Modloader GUI (`LuaCore Mods`)

Click **LuaCore Mods** on the **Title Screen** (or Pause Screen) to open the built-in Mod Manager:
- Live search by name, ID, author, or status.
- Exact status badges:
  - **Enabled • Native** (fully registered in native Minecraft registries at boot)
  - **Enabled • Dynamic (restart for Native)** (active immediately via Dual-Engine carriers)
  - **Enabled • Active** (script/addon/UI mod with no registry items needing restart)
  - **Disabled**, **Missing Dependency**, **Mod Conflict**, **Load Error**, **Isolated in Host World**.
- 4 inspector tabs: **Description**, **Dependencies**, **Registered Content**, and **Errors**.
- One-click **Enable / Disable**, **Configure** (auto-generated from `config_schema`), **Pack to `.luamod`** (exports to `luacore/exported/`), **Open Mods Folder**, **Hot-Reload Mods**, and **LuaCore Settings** (`config/luacore.toml`).

---

## 3. Universal Addons for ANY Mod (`luacore.java`, `registries`, `capabilities`, `components`, `api`)

Write full-powered addons for Create, Mekanism, Botania, Ars Nouveau, AE2, or any other Java or LuaCore mod:

```lua
-- 1. Universal Java Bridge (safe ClassFilter + hard JVM system blacklist; disabled for remote LAN mods by default)
local Create = luacore.java.load_class("com.simibubi.create.Create")
print("Loaded Create mod ID:", Create.ID)

-- Implement any Java interface callback dynamically:
local pred = luacore.java.proxy("java.util.function.Predicate", {
    test = function(x) return x ~= nil end
})

-- 2. Inspect & query ANY vanilla or modded Registry
if luacore.registries.contains("minecraft:item", "create:brass_ingot") then
    local keys = luacore.registries.keys("minecraft:enchantment")
end

-- 3. Read / write ANY mod's MC 1.21.1 DataComponents via Codec + NbtOps!
local data = stack:get_component("minecraft:custom_data")
stack:set_component("minecraft:max_stack_size", 16)
local allComps = stack:list_components()

-- 4. Query cross-loader Block Capabilities (energy / item / fluid or any third-party BlockCapability ID)
local energy = level:get_capability(pos, "energy", "up")
if energy then
    local stored = energy:get_stored()
    energy:insert(500, false)
end

-- 5. LuaCore-to-LuaCore Cross-Mod API Bus
-- In base mod:
luacore.api.export("magic_core", {
    cast_spell = function(player, id) return true end
})
-- In addon mod (depends on magic_core):
local magic = luacore.api.get("magic_core")
magic.cast_spell(player, "fireball")

-- 6. Unified mod list & versions (both Java and LuaCore mods!)
if luacore.mods.is_loaded("create") then
    print("Create version:", luacore.mods.version("create"))
end
```

---

## 4. Screen Customization, Custom Screens, Toasts & Custom Sounds

### Customize Vanilla/Mod Screens (`luacore.screens`)

```lua
-- Customize TitleScreen branding & splash (client_scripts/)
luacore.screens.set_title_branding({
    lines = { "<gold><bold>My Modpack v2.0</bold></gold>", "<gray>Powered by LuaCore Modloader</gray>" },
    splash = "<aqua>Now with 0-Java Modding!</aqua>",
    hide_realms = true
})

-- Hook ANY screen's init & render
luacore.screens.on_init("title", function(screen)
    screen:add_button({
        x = 10, y = 40, w = 110, h = 20,
        text = "<gold>Open Guide</gold>",
        tooltip = "Opens custom Lua screen",
        on_click = function()
            luacore.screens.open("my_mod:welcome")
        end
    })
end)

-- Register a completely custom standalone GUI Screen in Lua!
luacore.screens.register("my_mod:welcome", {
    title = "<gold>Welcome Adventurer</gold>",
    width = 300, height = 180,
    widgets = {
        { type = "label", x = 150, y = 34, centered = true, text = "Choose your starting kit:" },
        { type = "input", id = "code", x = 80, y = 60, w = 140, h = 20, default = "HERO" },
        { type = "button", x = 90, y = 95, w = 120, h = 20, text = "<green>Claim</green>",
          on_click = function(ctx)
              luacore.client.toast({ title = "<gold>Claimed!</gold>", subtitle = ctx.get_input("code"), icon = "minecraft:diamond" })
              ctx.close()
          end }
    }
})
```

### Zero-Restart Custom Sounds (`luacore.sounds`)

Place `.ogg` files in `assets/<ns>/sounds/` and register:

```lua
luacore.sounds.register("my_mod:arcane_gong", {
    sounds = { "my_mod:arcane_gong" },
    subtitle = "Arcane Gong rings",
    volume = 1.0,
    pitch = 1.0
})
-- Play anywhere (even without restarting!):
level:play_sound("my_mod:arcane_gong", x, y, z, 1.0, 1.0)
```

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
