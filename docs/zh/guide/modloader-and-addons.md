# LuaCore 模组加载器、通用附属与 LAN 自动下载（v2.0）

从 **`2.0.0-alpha.1`** 起，LuaCore 升级为构建在 **NeoForge 1.21.1** 与 **Fabric 1.21.1** 之上的完整 **Lua 模组加载器**：支持在 `luacore/mods/` 中管理独立 `.luamod` / `.zip` / 文件夹模组（使用 `luacore.mod.lua` 清单）、主界面模组管理器、面向任意 Java/LuaCore 模组的通用附属桥、主菜单与界面定制、主配置文件 `config/luacore.toml`、按世界选择模组，以及带 SHA-256 校验与隔离的 LAN 自动下载。

---

## 1. 模组结构与清单（`luacore/mods/` + `luacore.mod.lua`）

将解压文件夹或 `.luamod` / `.zip` 压缩包放入 `./luacore/mods/`：

```lua
-- luacore/mods/brass_expansion/luacore.mod.lua
return {
    id = "brass_expansion",
    name = "Brass Expansion",
    version = "1.2.0",
    authors = { "Bitlcraft" },
    description = "100% 使用 Lua 编写的 Create 6.0+ 附属模组。",
    icon = "icon.png",
    prefer_native = true,
    dependencies = {
        create = ">=6.0.0",
        my_core_lib = ">=1.0.0"
    },
    conflicts = { "incompatible_mod_id" },
    config_schema = {
        { key = "bonus_damage", type = "int", default = 4, min = 0, max = 50, label = "额外伤害" },
        { key = "enable_recipes", type = "boolean", default = true, label = "启用扩展配方" }
    }
}
```

- 缺少必需依赖（支持 Java 模组和其它 LuaCore 模组）时，问题模组会被安全拦截并标记为 **缺少依赖**，在主界面显示非阻塞警告页和红色 `(!)` 徽标，绝不崩溃游戏。
- 模组按依赖拓扑排序加载；`config_schema` 会自动在 **LuaCore Mods** 菜单中生成“配置”界面，并通过 `luacore.config.get(mod_id, key)` 读取。

---

## 2. 通用附属桥（`luacore.java`、`registries`、`capabilities`、`components`、`api`）

```lua
-- 安全 Java 反射桥（受 ClassFilter + 系统黑名单保护；LAN 远端模组默认禁用）
local Create = luacore.java.load_class("com.simibubi.create.Create")
print("Create ID:", Create.ID)

-- 访问任意原版或第三方模组注册表
local hasBrass = luacore.registries.contains("minecraft:item", "create:brass_ingot")

-- 读写任意模组的 MC 1.21.1 DataComponent
local data = stack:get_component("minecraft:custom_data")
stack:set_component("minecraft:max_stack_size", 16)

-- 跨加载器查询方块能力（energy / item / fluid 或第三方 Capability ID）
local energy = level:get_capability(pos, "energy", "up")

-- LuaCore 模组间公共 API 总线
luacore.api.export("magic_core", { cast = function(p, id) return true end })
local magic = luacore.api.get("magic_core")
```

---

## 3. 界面定制、Toast 通知与自定义音效

- `luacore.screens.set_title_branding(...)`：自定义主菜单标语、品牌文本、隐藏 Realms 等。
- `luacore.screens.on_init(pattern, fn)` / `on_render(pattern, fn)`：向任意 Minecraft 界面添加/移动/隐藏按钮、标签与图片。
- `luacore.screens.register(id, spec)` / `open(id)`：纯 Lua 构建独立 GUI 界面。
- `luacore.client.toast({ title, subtitle, icon })`：弹出带物品图标的 Toast 通知。
- `luacore.sounds.register(id, { sounds = {...}, subtitle = "..." })`：免重启注册 `.ogg` 音效。

---

## 4. 按世界选模组与 LAN 自动下载（SHA-256 防冲突 + 隔离）

1. 在**创建新世界**界面点击 **LuaCore Mods...** 为该世界单独勾选模组（保存到 `<world>/luacore_world_mods.json`）。
2. 开启局域网或服务器后，加入的玩家会收到 SHA-256 清单并在缺失/版本不一致时弹出**下载确认窗口**：
   - 下载的 `.luamod` 直接保存到 `luacore/mods/`。
   - 若本地存在同名/同 ID 但 SHA-256 不同的模组，自动追加 6 位随机后缀（如 `my_mod_2DC7lf.luamod`），绝不覆盖本地文件！
   - 玩家本地多余的个人内容模组会在房主世界期间自动隔离，退出后完整恢复。

---

## 5. 主兼容配置（`config/luacore.toml`）

位于 Minecraft 根目录 `config/luacore.toml`（也可在 **LuaCore Mods -> LuaCore 设置** 中可视化修改），所有集成、Mixin 钩子、主界面按钮与网络同步默认均为 `true`（远端 Java 反射 `allow_java_bridge_for_remote_mods` 默认 `false`），每一项均附带功能说明与冲突模组提示（如 FancyMenu、REI/EMI、Accessories、Iris/OptiFine、GeckoLib 等）。
