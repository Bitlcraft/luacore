# 示例模组、配方 Schema 与展示

欢迎浏览代码仓库 [`examples/`](https://github.com/Bitlcraft/luacore/tree/main/examples) 目录中的完整示例模组与脚本！

## 旗舰展示模组 — Mini-Tech（`.luamod`）

![100% Lua 打造的三合一 3D 动画多方块反应堆](/showcase/showcase_reactor.gif)

下载专为 **LuaCore `1.0.0-beta.1+`** 打造的精致零 Java 旗舰展示模组（同时原生支持 **NeoForge 1.21.1** 与 **Fabric 1.21.1**）：

- ⚡ **[下载 `mini-tech.luamod`（约 72 KB）](/luacore/examples/mini-tech.luamod){target="_blank" download}**
- 📂 查看完整源码：[`examples/mini-tech/`](https://github.com/Bitlcraft/luacore/tree/main/examples/mini-tech)

**`Mini-Tech` 核心内容：**
- **三合一 3D 动画多方块反应堆（`Tri-Core Reactor`）：** 用 8 个反应堆外壳搭成 3×3 底座（中心可放岩浆/岩浆块），上方放置 3D 反应堆即可同时融合**太阳能**（白天露天 +60 FE/t）、**钾钒铀核裂变**（燃料棒 +400 FE/t）与**热能发电**（底部岩浆 +120 FE/t，邻近水冷 1.5 倍加成）。
- **自定义 Curios / Trinkets `battery` 电池槽 + 5 级便携电池：** 在普通工作台上从**基础级（50k FE）**一路升级到**量子级（16M FE）**，**100% 保留已存能量**并在合成预览槽实时显示！
- **左侧全高流光能量 HUD：** 紧贴屏幕左侧全高的细长动态渐变能量条，垂直居中偏右实时显示剩余 FE 数值。
- **3D 能量护甲与 3D 等离子多功能镐（Paxel）：** 镐/斧/铲三合一（`type = "paxel"`），消耗 FE 替代耐久损耗，并自动从便携电池或 **3D 无线充电坞**（4 格 GUI 充电槽 + 站立无线快充）补充电量。
- **钾钒铀矿石与 3D 辐射僵尸：** 主世界发光矿脉生成 + 夜间刷新的 3D 动画辐射僵尸（击杀掉落粗钾钒铀矿）。
- **快速体验：** 将 `mini-tech.luamod` 直接放入 `luacore/mods/`，进入世界输入 `/minitech` 即可领取完整演示套件！

## 内置新手入门包（`examples/starter-pack/`）

将 `examples/starter-pack/` 复制到 `./luacore/mods/starter_pack/` 可继续学习更多语法：
- `lib/helpers.lua` — 使用 `require("helpers")` 复用模块
- `content/ruby_kit.lua` — 自动晋升武器、自定义食物、方块实体机器与零重启容器 GUI
- `content/entities_and_3d.lua` — 3D Boss（`Ember Golem`）、追踪投射物、自定义流体、传送门与可驯服伙伴
- `server_scripts/` 与 `client_scripts/` — 配方修改、战利品引擎、世界生成 DSL、村民交易、HUD、动态提示框与 JEI/REI/EMI 集成

## 精选模组配方 Schema（`examples/recipe-schemas/popular_mods.lua`）

开箱即用的声明式 Lua 配方 Schema：
- **机械动力（Create）**（`create:crushing`、`create:pressing`）
- **农夫乐事（Farmer's Delight）**（`farmersdelight:cutting`）
- **通用机械（Mekanism）**（`mekanism:enriching`）
- **能量（Powah）**（`powah:energizing`）

## 离线 AI 单文件完整参考（`llms-full.txt`）

想借助 AI 助手基于本 Wiki 快速构建整合包或自定义模组？直接下载：[`/luacore/llms-full.txt`](/luacore/llms-full.txt){target="_blank"}！
