# 目录结构与热重载

LuaCore 会在首次启动时，于你的 Minecraft 游戏目录下创建一个整洁的 `./luacore/` 目录。

## 目录布局

| 目录 | 用途 | 重载方式 |
|---|---|---|
| `luacore/content/` | **自动晋升双引擎** 内容定义（物品、方块、流体、状态效果、菜单、传送门、创造标签页、工具等级）。 | `/luacore reload` 无需重启即可实时激活新物品/方块/菜单并更新所有回调；下次重启时自动将 `auto` 模式的物品/方块晋升为原生注册项。 |
| `luacore/startup_scripts/` | 仅启动阶段执行的初始化钩子与原版内容修改。 | 需要完整重启游戏（顶层回调会在重载时更新）。 |
| `luacore/server_scripts/` | 配方、标签、战利品、世界生成、村民交易、酿造、命令、进度阶段与游戏玩法事件。 | `/luacore reload` 或原版 `/reload`。 |
| `luacore/client_scripts/` | 仅客户端执行的动态物品提示框、HUD、语言覆写、按键绑定与客户端视觉效果。 | `/luacore reload client` 或 `F3 + T`。 |
| `luacore/lib/` | 可复用的 Lua 模块，可在任意位置通过 `require("module.name")` 导入。 | 在 `/luacore reload` 时自动清除缓存并重新加载。 |
| `luacore/assets/` | 强制加载的虚拟资源包（支持直接放入 `.zip` 资源包！）。 | `F3 + T`。 |
| `luacore/data/` | 强制加载的虚拟数据包（支持直接放入 `.zip` 数据包！）。 | `/reload`。 |
| `luacore/config/` | 可随整合包分发的 JSON 配置（`common.json`、`client.json`）、`defaultoptions.txt`、`packicon.png`、`luacore.classfilter.txt`。**是 `luacore.io`/`luacore.json` 唯一允许写入的目录（及存档目录）。** | `/luacore reload config`。 |
| `luacore/local/` | 本地开发者标志（`dev.json`）——避免在发布整合包时误打包！ | `/luacore reload config`。 |
| `luacore/local_scripts/` | 独立服管理员覆写脚本（在整合包更新后保留）。 | `/luacore reload`。 |
| `luacore/exported/` | 离线 HTML 文档（`/luacore docs`）与导出文件。 | 输出目录。 |

## 虚拟包优先级顺序

1. 玩家手动启用的资源包 / 数据包（最高优先级——玩家始终可以覆写整合包材质）
2. 放置在 `luacore/assets/` 或 `luacore/data/` 中的 `.zip` 压缩包
3. 放置在 `luacore/assets/` 或 `luacore/data/` 中的散装文件
4. LuaCore 程序自动生成的资源与数据（`luacore.data.json`、自动生成的模型/配方/世界生成数据）

## 脚本头部指令与跨平台确定性加载

LuaCore 在 Windows、Linux 与 macOS 上均遵循**严格确定性的加载顺序**：
1. `--@priority` 数值越大越先执行（默认为 `0`）。
2. 按路径（统一以 `/` 分隔）忽略大小写的字母顺序排列。

你可以在任意 `.lua` 文件顶部放置可叠加的指令注释：

```lua
--@priority: 20
--@requires: create, farmersdelight
--@packmode: expert
--@ignored: false
```

- `--@priority: <int>` — 控制跨文件的加载顺序。
- `--@requires: <modid> [, <modid2>]` — 除非列出的**所有**模组均已安装，否则跳过该文件（多行 `--@requires` 之间为逻辑与关系）。
- `--@packmode: <mode>` — 仅当 `luacore/config/common.json` 中的 `packMode` 匹配时才加载（可通过 `/luacore packmode <mode>` 实时切换）。
- `--@ignored: true` — 完全跳过此脚本，不予加载。

## 使用 `require()` 编写可复用模块

不同于把一切都塞进可变 `global` 对象的 JS 脚本模组，LuaCore 提供了**沙盒化的 `require()`**：

```lua
-- luacore/lib/utils/colors.lua
local M = {}
M.ACCENT = "<#4F7CFF>"
return M
```

```lua
-- luacore/server_scripts/welcome.lua
local colors = require("utils.colors")
luacore.events.on("player.logged_in", function(e)
    e.player:tell(colors.ACCENT .. "欢迎回来！")
end)
```

## 保存文件自动重载

在 `luacore/config/common.json` 中启用 `"autoReloadOnSave": true` 后，只要你在编辑器中保存了任意 `.lua`、`.json` 或 `.png` 文件，LuaCore 就会在 350 毫秒后自动重载脚本！

## 独立服资源包自动同步（“插件模式”）

LuaCore 在 NeoForge 与 Fabric 独立服务器上开箱即用地支持类似服务端插件的自动分发模式（`luacore/config/common.json` 中默认 `"serverPluginMode": "auto"`）：

- 只需将整个内容包（`content/`、`server_scripts/`、`client_scripts/`、`assets/`、`data/`）放在**服务端**——玩家客户端只需安装 LuaCore 模组 `.jar`（`luacore/` 文件夹可完全为空）！
- 在独立服上，`"serverPluginMode": "auto"` 会让 `auto` 物品与方块保持在预注册的 **动态载体 + `custom_model_data`** 上，使未安装脚本的客户端也能无冲突通过注册表握手。
- 玩家进服时，服务端会自动分块推送经 SHA-256 校验缓存的资源包（所有贴图含 `texture_base64`/`texture_pixels`、模型、动态内容定义、菜单与 `client_scripts/`），客户端自动重载材质。
- 当管理员执行 `/reload`、`/luacore reload`、`/luacore reload_textures [@a]`，或在 Lua 中调用 `server:reload_client_textures()` / `luacore.server.reload_textures()` 时，服务端会自动向全体在线玩家推送更新并实时刷新客户端材质，无需重连！
