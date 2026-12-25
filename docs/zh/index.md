---
layout: home

hero:
  name: "LuaCore"
  text: "面向 Minecraft 1.21.1 的完整 Lua 模组加载器与通用附属引擎"
  tagline: "支持 luacore/mods/ 独立 .luamod 模组与内置模组管理器、通用 Java/LuaCore 附属桥、界面定制、按世界选模组、SHA-256 校验 LAN 自动下载与零重启双引擎——原生支持 NeoForge & Fabric。"
  actions:
    - theme: brand
      text: 快速开始
      link: /zh/guide/getting-started
    - theme: alt
      text: 模组加载器与附属 (v2.0)
      link: /zh/guide/modloader-and-addons
    - theme: alt
      text: 示例模组 (.zip)
      link: /zh/examples/
    - theme: alt
      text: GitHub 仓库
      link: https://github.com/Bitlcraft/luacore

features:
  - icon: ⚡
    title: 零重启热原型开发（双引擎）
    details: 在 Minecraft 运行期间直接添加全新的物品、工具、食物、方块和交互式容器 GUI，只需执行 `/luacore reload`——它们会通过数据组件载体（Data Component Carrier）立即生效，并在下次启动时自动晋升为 100% 原生注册表项。
  - icon: 🧩
    title: 原生支持 NeoForge + Fabric (MC 1.21.1)
    details: 原生面向 NeoForge 21.1 与 Fabric 1.21.1 构建，在 NeoForge 端无需安装任何外部运行时前置库模组。
  - icon: 🧠
    title: 内置 LuaLS 自动补全与离线文档
    details: 运行 `/luacore dump` 即可为 VS Code、Neovim、Zed 与 IntelliJ 自动生成分块 `---@meta` 类型存根与 `.luarc.json`；运行 `/luacore docs` 可生成单文件离线 HTML 整合包参考文档。
  - icon: 📦
    title: 完整模组加载器、按世界选模组与 LAN 自动下载
    details: 将文件夹或 `.luamod`/`.zip` 放入 `luacore/mods/`（配 `luacore.mod.lua`），自动强依赖检测与配置界面生成、`luacore.screens` 界面定制、创建世界按世界选模组，以及带 SHA-256 防覆盖与本地隔离的 LAN 自动下载。
  - icon: 🔌
    title: 面向任意模组的通用附属 + config/luacore.toml
    details: 通过 `luacore.java`、`luacore.registries`、`get_capability`、`get/set_component` 与 `luacore.api` 为 Create、Mekanism、Curios、GuideME 或其它 LuaCore 模组编写附属，所有集成均可在 `config/luacore.toml` 中按需开关。
  - icon: 🔬
    title: 内置性能分析器与手持物品检查器
    details: 使用 `/luacore profile` 精确测量每个 Lua 监听器的毫秒开销，并通过 `/luacore hand` 直接复制即贴即用的 Lua 字面量与标签。
---

## 快速体验

```lua
-- luacore/mods/my_pack/content/ruby_blade.lua
-- 在 Minecraft 运行时添加到你的 LuaCore 模组中，执行 `/luacore reload`，即可立刻获取并挥舞它！
luacore.items.register("my_pack:ruby_blade", {
    type = "sword",
    name = "<red><bold>红宝石烈焰剑</bold></red>",
    durability = 2048,
    rarity = "epic",
    glow = true,
    on_hurt_enemy = function(ctx)
        ctx.target:set_on_fire(5)
    end,
    on_use = function(ctx)
        if not ctx.is_client then
            ctx.player:heal(4)
        end
        return true
    end,
})
```
