# 目录结构与热重载（v2.0 模组加载器）

首次启动后，LuaCore 会在游戏目录创建整洁的 `./luacore/` 模组加载器结构，并在标准配置目录生成主兼容配置 **`./config/luacore.toml`**。

## 根目录结构

| 路径 | 用途 |
|---|---|
| `config/luacore.toml` | **LuaCore 主配置文件**（所有集成、Mixin、主菜单按钮、LAN 同步与沙盒开关默认均为 `true`，附带冲突模组提示；也可在游戏内 **LuaCore Mods -> LuaCore 设置** 编辑）。 |
| `luacore/mods/` | **所有 LuaCore 模组目录**——将模组文件夹、`.luamod` 或 `.zip` 放入此处！ |
| `luacore/config/` | 单模组配置（`mods/<mod_id>.json`）、`enabled_mods.json`、`luacore.classfilter.txt`、`defaultoptions.txt`、`packicon.png`。 |
| `luacore/exported/` | 一键打包导出的 `.luamod` 与离线 HTML 文档（`/luacore docs`）。 |
| `luacore/local/` | 本地运行时缓存（不会随整合包分发）。 |
| `luacore/logs/` | 诊断日志。 |

## 每个 LuaCore 模组内部结构（`luacore/mods/<my_mod>/` 或 `.luamod`）

| 子路径 | 用途 | 重载方式 |
|---|---|---|
| `luacore.mod.lua` | **标准 Lua 清单**（`id`、`name`、`version`、`authors`、`description`、`icon`、`prefer_native`、`dependencies`、`conflicts`、`config_schema`）。 | **LuaCore Mods** 界面中的 **Hot-Reload** 或 `/luacore reload mods`。 |
| `icon.png` | 显示在模组列表中的图标（也支持 `icon_base64` / `icon_pixels`）。 | **Hot-Reload**。 |
| `content/` | **免重启双引擎内容**（物品、方块、实体、流体、效果、菜单、传送门、创造标签页、Curios 槽位）。 | `/luacore reload` 实时热激活；下次重启自动晋升为原生注册项。 |
| `startup_scripts/` | 启动阶段钩子与原版修改。 | 完整重启游戏。 |
| `server_scripts/` | 配方、标签、战利品、世界生成、结构、交易、命令、进度阶段、`luacore.api` 与事件。 | `/luacore reload` 或 `/reload`。 |
| `client_scripts/` | 界面定制（`luacore.screens`）、动态提示框、HUD、Toast、语言覆写、按键绑定与自定义音效。 | `/luacore reload client` 或 `F3 + T`。 |
| `lib/` | 供 `require("module.name")` 加载的模块（原生支持 `.luamod`/`.zip` 归档内读取）。 | `/luacore reload` 自动刷新。 |
| `assets/` | 虚拟资源包（材质、`.bbmodel` 3D 模型、`.ogg` 音效、GuideME 手册）。 | `F3 + T`。 |
| `data/` | 虚拟数据包（维度、结构、Curios 标签、自定义 JSON）。 | `/reload`。 |

## 快速速查：各项 API 应放在哪个目录（v2.0）

| API / 命名空间 | 推荐目录 | 说明 |
| :--- | :--- | :--- |
| 模组清单、`dependencies`、`conflicts`、`config_schema` | `luacore.mod.lua` | 模组根目录或 `.luamod`/`.zip` 顶层 |
| `items`, `blocks`, `entities`, `fluids`, `effects`, `tool_tiers`, `armor_tiers`, `tabs`, `menus`, `portals`, `curios.register_slot`, `models`, `textures` | `content/` | 启动自动原生注册，运行中热重载免重启激活 |
| `luacore.sounds.register` | `content/`（推荐）或 `client_scripts/` | 放 `content/` 可在启动期注册原生 `SoundEvent`（供 `jukebox_song` 使用） |
| `items.modify`, `blocks.modify`, `startup.init` | `startup_scripts/` | 仅启动阶段运行 |
| `recipes`, `tags`, `loot`, `worldgen`, `structures.register`, `gameplay`, `commands`, `data`, 服务端事件 | `server_scripts/` | `/luacore reload` 或 `/reload` 刷新 |
| `screens.*`, `client.*`, `tooltips`, `hud`, `lang`, `keybinds`, `recipe_viewer`, `guides.register` | `client_scripts/` | `/luacore reload client` 或 `F3 + T` 刷新 |
| `api`, `config`, `mods`, `registries`, `java`, `native.on`, `network` | 任意脚本目录 | 按所属端生效（`native.on` 重载自动注销） |

## 确定性加载顺序与 LAN 同步

- 模组按 `luacore.mod.lua` 中的 `dependencies` 拓扑排序加载；单模组内按 `--@priority` 降序与路径字母序加载。
- 创建世界时可通过 **LuaCore Mods...** 为该世界单独勾选模组（`<world>/luacore_world_mods.json`），开启局域网后自动向加入玩家推送 SHA-256 校验下载，不同版本自动追加 `_XXXXXX.luamod` 防覆盖并隔离玩家多余的本地内容模组。
