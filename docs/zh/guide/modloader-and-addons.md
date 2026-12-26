# LuaCore 模组加载器、通用附属与 LAN 自动下载（v2.0）

从 **`2.0.0-alpha.1`** 起，LuaCore 升级为构建在 **NeoForge 1.21.1** 与 **Fabric 1.21.1** 之上的完整 **Lua 模组加载器**：支持在 `luacore/mods/` 中管理独立 `.luamod` / `.zip` / 文件夹模组（使用 `luacore.mod.lua` 清单）、主界面模组管理器、面向任意 Java/LuaCore 模组的通用附属桥、主菜单与界面定制、主配置文件 `config/luacore.toml`、按世界选择模组，以及带 SHA-256 校验与隔离的 LAN 自动下载。

---

## 1. 完整清单规范（`luacore/mods/<id>/luacore.mod.lua`）

```lua
return {
    id = "brass_expansion",
    name = "Brass Expansion",
    version = "1.2.0",
    authors = { "Bitlcraft" },
    description = "100% 使用 Lua 编写的 Create 6.0+ 附属模组。",
    icon = "icon.png", -- 也支持 icon_base64 或 icon_pixels + icon_palette
    license = "MIT",
    environment = "both", -- "both" | "client" | "server"
    prefer_native = true,
    java_packages = { "com.simibubi.create." },
    -- dependencies 支持字典格式与数组格式（同时支持 Java 模组与 LuaCore 模组！）
    dependencies = {
        create = ">=6.0.0",
        curios = { version = ">=9.0.0", optional = true, reason = "启用饰品槽位" },
        my_core_lib = ">=1.0.0",
    },
    conflicts = { "incompatible_mod_id" },
    -- config_schema 支持数组或键值字典；type 可选: boolean/bool, int/integer, float/double/number, string, enum(options), color
    config_schema = {
        { key = "bonus_damage", type = "int", default = 4, min = 0, max = 50, label = "额外伤害", tooltip = "额外近战伤害" },
        { key = "enable_recipes", type = "boolean", default = true, label = "启用扩展配方" },
        { key = "tier", type = "enum", default = "normal", options = { "easy", "normal", "expert" }, label = "难度等级" },
    },
}
```

- 模组配置自动保存至 `luacore/config/mods/<mod_id>.json`，通过 `luacore.config.get(mod_id, key)` / `set(mod_id, key, val)` / `all(mod_id)` 读写。
- 仅当存在未在启动期晋升的 `mode = "auto"` 内容时才显示“Dynamic（建议重启）”；作者显式声明的 `mode = "dynamic"` 物品不会误触发重启提示！

---

## 2. 通用附属桥与双模组协作（`api`、`java`、`registries`、`capabilities`、`components`）

```lua
-- 跨 LuaCore 模组公共 API（单进程共享 VM；/luacore reload 不清空，再次 export 即覆盖更新）
luacore.api.export("magic_core", { cast = function(p, id) return true end })
local magic = luacore.api.get("magic_core") -- .has(name), .list()

-- 安全 Java 反射桥（受 ClassFilter 保护；缺失或被拦截时抛出 LuaError，建议配合 pcall 使用！）
local ok, Create = pcall(luacore.java.load_class, "com.simibubi.create.Create")
local SB = luacore.java.load_class("java.lang.StringBuilder")
local sb = SB.new("Hi ") -- 构造函数支持 Cls.new(...) 与 Cls(...)；实例方法支持 : 与 .
sb:append("LuaCore")
local pred = luacore.java.proxy("java.util.function.Predicate", { test = function(x) return x ~= nil end })
local arr = luacore.java.array("java.lang.String", { "a", "b" })
-- 另有 luacore.java.is_instance(obj, cls)、type_of(obj)、to_lua(obj)、wrap(obj)

-- 注册表、DataComponent 与方块 Capability（side: "up"/"down"/"north"/"south"/"east"/"west"/nil）
local hasBrass = luacore.registries.contains("minecraft:item", "create:brass_ingot") -- .list(), .keys(r), .get(r, k)
local data = stack:get_component("minecraft:custom_data") -- :set_component, :remove_component, :has_component, :list_components
local energy = level:get_capability(pos, "energy", "up")  -- :get_stored(), :get_capacity(), :can_receive(), :can_extract(), :insert(amt,sim?), :extract(amt,sim?)
local fluid = level:get_capability(pos, "fluid", "north") -- :get_tanks(), :get_capacity(t?), :get_fluid(t?), :fill(id,mb,sim?), :drain(mb,sim?)
local inv = level:get_capability(pos, "item", "down")     -- :get_slots(), :get_stack(s0), :insert(s0,spec,sim?), :extract(s0,amt?,sim?)
```

---

## 3. 界面定制（`luacore.screens`）、`luacore.client` 与自定义音效（`luacore.sounds`）

- `luacore.screens.on_init(pattern, fn)` / `on_render(pattern, fn)` 支持 `"title"`/`"main_menu"`、`"pause"`、`"create_world"`、`"*"` 或屏幕类名；`screen` 提供 `:add_button`/`:add_label`/`:add_image`/`:widgets`/`:hide_widget`/`:remove_widget`/`:move_widget`/`:set_widget_text`，`on_render(ctx)` 提供 `draw_rect`/`draw_gradient`/`draw_text`/`draw_centered_text`/`draw_texture`/`draw_item`。
- `luacore.screens.register(id, spec)` 支持 `"button"`、`"input"`(`"textbox"`)、`"label"`(`"text"`)、`"image"`(`"texture"`)、`"item"`，`ctx` 含 `.id`/`.width`/`.height`/`.panel_x/y/width/height`/`.mouse_x/y`/`.params`/`.get_input(id)`/`.set_input(id,v)`/`.close()`，支持 `on_open`/`on_render`/`on_key`/`on_close`；`luacore.screens.open(id, params?)` 可在主界面与世界内使用（内置 `"luacore:mods"`、`"luacore:settings"`）。
- `luacore.client.toast({ title, subtitle?, description?, icon?, duration? })`（默认 `4500` ms）与 `luacore.client.open_mods_screen()`。
- `luacore.sounds.register(id, { sounds, subtitle?, stream?, volume?, pitch? })`：**推荐在 `content/` 中注册**，启动期自动原生注册为 `SoundEvent`（直接支持 `jukebox_song` 字符串 ID 与 `/playsound`，音乐唱片请设置 `stream = true`！）；在 `client_scripts/` 中也可免重启动态注册。

---

## 4. 按世界选模组、LAN 隔离与从 1.0 迁移到 2.0

1. 创建世界时点击 **LuaCore Mods...** 保存至 `<world>/luacore_world_mods.json`；LAN/联机自动推送 SHA-256 确认下载，版本冲突自动追加 `_XXXXXX.luamod` 且隔离多余本地模组。
2. **1.0 → 2.0 迁移清单**：迁入 `luacore/mods/<id>/` + `luacore.mod.lua`；主配置改用 `config/luacore.toml`；`before_teleport` 返回 `false` 或 `ctx:cancel()` 取消传送；`player.data`/`level.data`/`server.data` 已自动 `SavedData` 持久化；善用 `player:has_item`、`player:has_curio`、`stack:get_component` 与 `content/` 中的 `luacore.sounds.register`。
