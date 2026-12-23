---
layout: home

hero:
  name: "LuaCore"
  text: "面向 Minecraft 1.21.1 的新一代 Lua 脚本引擎"
  tagline: "零重启原型设计物品、方块与 GUI，原生支持 NeoForge + Fabric，内置 LuaLS 自动补全、声明式配方 Schema、战利品、世界生成与 HUD 叠加层——一切皆以简洁、安全的 Lua 编写。"
  actions:
    - theme: brand
      text: 快速开始
      link: /zh/guide/getting-started
    - theme: alt
      text: 零重启双引擎
      link: /zh/content/dual-engine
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
    title: 一站式整合包开发工具箱
    details: 涵盖配方 + Lua/JSON 声明式 Schema、标签、内置 LootJS 级战利品引擎、实时世界生成 DSL、村民交易、酿造、堆肥、燃料、进度阶段（Stages）、方块实体（FE 能量/流体/物品栏）、HUD/Painter v2 以及统一的 JEI/REI/EMI 集成。
  - icon: 🛡️
    title: 安全、地道的纯 Java Lua 虚拟机（Cobalt）
    details: 由 SquidDev 的 Cobalt VM 驱动，内置指令数/超时看门狗以防死循环冻结服务器，提供沙盒化 `require()`、跨操作系统确定性加载顺序，以及 `pcall` 安全事件机制。
  - icon: 🔬
    title: 内置性能分析器与手持物品检查器
    details: 使用 `/luacore profile` 精确测量每个 Lua 监听器的毫秒开销，并通过 `/luacore hand` 直接复制即贴即用的 Lua 字面量与标签。
---

## 快速体验

```lua
-- luacore/content/ruby_blade.lua
-- 在 Minecraft 运行时添加此文件，执行 `/luacore reload`，即可立刻获取并挥舞它！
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
