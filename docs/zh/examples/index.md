# 示例脚本、模组配方 Schema 与展示

欢迎探索代码仓库中开箱即用的 [`examples/`](https://github.com/Bitlcraft/luacore/tree/main/examples) 示例目录！

## 内置新手入门模组（`examples/starter-pack/`）

将 `examples/starter-pack/` 文件夹直接复制到 `./luacore/mods/starter_pack/`（已内置 `luacore.mod.lua` 清单）即可测试：
- `lib/helpers.lua` — 通过 `require("helpers")` 加载的可复用模块（`register_metal_set`、聊天辅助函数）
- `content/ruby_kit.lua` — 自动晋升宝剑、自定义食物、带 FE 能量与服务端 Tick 的方块实体机器，以及零重启 `DynamicContainerMenu` 容器 GUI
- `content/entities_and_3d.lua` + `assets/my_pack/models/**/*.bbmodel` — 零依赖 **Blockbench 3D 展示套件**：3D 动画 Boss `Ember Golem`（Molang + Boss 血条 + 双阶段技能 + 刷怪蛋）、3D 追踪投射物 `Ember Bolt` 与权杖 `Ember Scepter`、3D 可穿戴皇冠 `Crown of Embers`、3D 动画方块实体 `Arcane Pedestal`、可驯服伙伴 `Crystal Wisp`、`Orichalcum Slab` 台阶、`Molten Orichalcum` 自定义流体、`Ruby Gate` 跨维度传送门与自定义创造标签页
- `server_scripts/recipes_and_tags.lua` — 有序/无序合成、高炉、锻造台升级、配方移除、批量替换以及正则标签匹配
- `server_scripts/loot_worldgen_gameplay.lua` — 内置战利品引擎、世界生成矿物 DSL、村民交易、堆肥、燃料与 `/heal` 命令
- `server_scripts/events_and_hud.lua` — `player.data` 持久化数据、进度阶段、目标索引事件、发言后机器人以及服务端同步 HUD 叠加层
- `client_scripts/tooltips_and_viewer.lua` — 静态与动态 Lua 提示框、自定义按键绑定 (`V`)、统一配方查看器信息页以及语言覆写

## 精选模组配方 Schema（`examples/recipe-schemas/popular_mods.lua`）

开箱即用的声明式 Lua 配方 Schema，涵盖：
- **机械动力（Create）**（`create:crushing`、`create:pressing`）
- **农夫乐事（Farmer's Delight）**（`farmersdelight:cutting`）
- **通用机械（Mekanism）**（`mekanism:enriching`）
- **能量（Powah）**（`powah:energizing`）

## 下载「可运行」完整大型模组示例 — Sanguis Arcana（`.zip`）

想亲自查看一个完全使用 Lua 编写、**0 行 Java 代码**的大型 LuaCore 模组示例？直接从本站下载压缩包即可：

- 📦 **[下载 `sanguis-arcana-example.zip`（约 600 KB）](/luacore/examples/sanguis-arcana-example.zip){target="_blank" download}**

> **原型提示：** 此示例包是引擎压力测试用的原型作品（共 189 个文件：58 个物品、26 个方块、13 个实体、2 种流体、4 个传送门、5 个菜单、2 个自定义维度、104 条配方及 GuideME 手册）。其中的 GUI 排版较为粗糙、包含部分脚本原型 Bug，且 3D 模型仍在打磨阶段——但它非常直观地展示了大型多文件 LuaCore 模组的完整目录组织方式！
>
> **安装方式：** 将 `.zip` 解压到 Minecraft 实例根目录，模组会自动解压到 `luacore/mods/sanguis_arcana/`（含 `luacore.mod.lua` 清单，在主界面 **LuaCore Mods** 中直接可见）。安装 LuaCore `2.0.0-alpha.1+` 后启动即可。

## 离线 AI 与单文件完整参考（`llms-full.txt`）

想借助 AI 助手、基于本 Wiki 直接构建完整的整合包或演示内容？可直接下载自动生成的单文件完整参考：[`/luacore/llms-full.txt`](/luacore/llms-full.txt){target="_blank"}！
