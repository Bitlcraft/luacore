# 零重启自动晋升（双引擎）

LuaCore 的标志性特性是 **自动晋升双引擎（Auto-Promotion Dual-Engine）**，它彻底解决了 Minecraft 模组开发中最大的效率瓶颈：每添加或调整一个自定义物品、方块或 GUI 都要苦等 2–5 分钟重启游戏。

## 工作原理

LuaCore 在游戏启动时会预先注册少量多态 **动态载体（Dynamic Carrier）**（如 `luacore:dynamic_basic`、`luacore:dynamic_sword`、`luacore:dynamic_block_solid`、`luacore:dynamic_menu` 等），并配合自定义的 MC 1.21.1 数据组件（`luacore:dynamic_id`）。

`luacore/content/*.lua` 中的每一条内容定义都支持三种 `mode` 模式（默认为 `"auto"`）：

| 模式 | 运行中新增（`/luacore reload`） | 下次重启游戏 / 整合包发布 |
|---|---|---|
| `"auto"` *（推荐）* | 通过动态载体 + 1.21 数据组件实现 **零重启即时生效**！ | 自动晋升为 **100% 原生 `BuiltInRegistries` 注册表项**，开发期产生的物品堆也会无缝自动迁移！ |
| `"dynamic"` | 通过动态载体实现零重启即时生效 | 始终保持为动态载体（轻量级虚拟内容） |
| `"native"` | 回调与资源实时更新；新 ID 需重启后激活 | 100% 原生 `BuiltInRegistries` 注册表项 |

## 哪些内容支持零重启？

| 系统 | 支持零重启新增？ | 支持零重启修改行为 / 回调？ |
|---|---|---|
| **物品、工具、盔甲、食物、唱片** | ✅ 即时生效（`auto` / `dynamic`） | ✅ 始终支持（`LiveCallbackRegistry`） |
| **方块与方块实体（BlockEntity）** | ✅ 即时生效（`auto` / `dynamic`） | ✅ 始终支持（`LiveCallbackRegistry`） |
| **交互式容器菜单（`luacore.menus`）** | ✅ **100% 始终支持** | ✅ **100% 始终支持** |
| **HUD 叠加层（`luacore.hud`）** | ✅ **100% 始终支持** | ✅ **100% 始终支持** |
| **配方、标签、战利品、交易、提示框、事件** | ✅ **100% 始终支持** | ✅ **100% 始终支持** |
| **流体与原生药水状态效果** | ⚠️ 启动时原生注册 | ✅ 回调与资源支持热重载 |

## 实时原型开发工作流

1. 保持 Minecraft 处于测试世界中运行。
2. 新建或编辑 `luacore/mods/my_pack/content/my_weapon.lua`。
3. 将一张 16×16 的贴图放入 `luacore/mods/my_pack/assets/my_pack/textures/item/my_weapon.png`（或使用 `texture_base64` / `texture_pixels`）。
4. 执行 `/luacore reload`（或在 `config/luacore.toml` 中启用 `auto_reload_on_save = true`）。
5. 执行 `/luacore give @s my_pack:my_weapon`——你的全新物品、名称、Lore、耐久度、食物属性以及 `on_use`/`on_hurt_enemy` 回调会立刻生效！
6. 当你正式发布整合包时，所有 `"auto"` 模式的物品与方块都会在启动时自动以原生形式注册，从而与原版 `#tags`、`/give`、世界生成以及 Create、AE2、Mekanism 等模组实现 100% 完美兼容。
