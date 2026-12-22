# 示例脚本、模组配方 Schema 与展示

欢迎探索代码仓库中开箱即用的 [`examples/`](https://github.com/Bitlcraft/luacore/tree/main/examples) 示例目录！

## 内置新手入门包（`examples/starter-pack/`）

将 `examples/starter-pack/` 中的内容直接复制到你的 `./luacore/` 目录即可测试以下全部特性：
- `lib/helpers.lua` — 通过 `require("helpers")` 加载的可复用模块（`register_metal_set`、聊天辅助函数）
- `content/ruby_kit.lua` — 自动晋升宝剑、自定义食物、带 FE 能量与服务端 Tick 的方块实体机器，以及零重启 `DynamicContainerMenu` 容器 GUI
- `server_scripts/recipes_and_tags.lua` — 有序/无序合成、高炉、锻造台升级、配方移除、批量替换以及正则标签匹配
- `server_scripts/loot_worldgen_gameplay.lua` — 内置战利品引擎、世界生成矿物 DSL、村民交易、堆肥、燃料与 `/heal` 命令
- `server_scripts/events_and_hud.lua` — `player.data` 持久化数据、进度阶段、目标索引事件、发言后机器人以及服务端同步 HUD 叠加层
- `client_scripts/tooltips_and_viewer.lua` — 条件提示框、统一配方查看器信息页以及语言覆写

## 精选模组配方 Schema（`examples/recipe-schemas/popular_mods.lua`）

开箱即用的声明式 Lua 配方 Schema，涵盖：
- **机械动力（Create）**（`create:crushing`、`create:pressing`）
- **农夫乐事（Farmer's Delight）**（`farmersdelight:cutting`）
- **通用机械（Mekanism）**（`mekanism:enriching`）
- **能量（Powah）**（`powah:energizing`）

## 离线 AI 与单文件完整参考（`llms-full.txt`）

想借助 AI 助手、基于本 Wiki 直接构建完整的整合包或演示内容？可直接下载自动生成的单文件完整参考：[`/llms-full.txt`](/llms-full.txt)！

## 社区作品展示位

> **v1.0 正式版即将上线：** 直接基于本 Wiki 构建的完整演示整合包 `.zip` 与截图画廊，将在 Modrinth 与 CurseForge 发布前于此处亮相！
