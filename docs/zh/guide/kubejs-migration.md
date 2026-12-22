# 从 KubeJS 迁移至 LuaCore

如果你曾使用过 **KubeJS**，上手 LuaCore 会非常自然——而且语法更清爽、原型开发内容无需重启游戏、原生兼容 Fabric 与 NeoForge，需要额外安装的扩展模组也少得多。

## 并排对比

| 概念 | KubeJS (JS) | LuaCore (Lua) |
|---|---|---|
| 脚本头部优先级 | `// priority: 10` | `--@priority: 10` |
| 模组依赖声明 | `// requires: create` | `--@requires: create` |
| 共享模块 | `global.myHelper = ...` | `local h = require("my_helper")` |
| 注册自定义物品 | `StartupEvents.registry('item', e => e.create('x').maxStackSize(16))` *(需重启)* | `luacore.items.register("my:x", { max_stack_size = 16 })` *(双引擎零重启！)* |
| 配方事件 | `ServerEvents.recipes(e => { e.shaped(...) })` | `luacore.events.on("server.recipes", function() luacore.recipes.shaped({...}) end)` |
| 替换标签原料 (1.21) | `e.replaceInput({}, '#tag', Ingredient.of('#new'))` | `luacore.recipes.replace_input({}, "#tag", "#new")` |
| 持久化数据 (1.21) | `p.persistentData.putBoolean('k', true)` | `p.data.k = true` |
| NBT 整型数组 | `nbt['putIntArray(java.lang.String,int[])']('a', [1,2])` | `p.data.a = luacore.nbt.int_array({ 1, 2 })` |
| 事件监听 | `BlockEvents.rightClicked('minecraft:chest', e => e.cancel())` | `luacore.events.on("block.right_clicked", "minecraft:chest", function(e) e:cancel() end)` |
| 聊天后回复 | `e.server.scheduleInTicks(1, ...)` 变通写法 | `luacore.events.on("player.after_chat", fn)` |
| 战利品表 | 需要 **LootJS** 扩展 | 内置 `luacore.loot.*` |
| 世界生成 (1.21) | 已禁用 / 仅手写 JSON | 内置 `luacore.worldgen.*` |
| 村民交易 / 酿造 | 需要 **MoreJS** 扩展 | 内置 `luacore.gameplay.*` |
| HUD 叠加层 | 1.21 后已移除 | 内置 `luacore.hud.*` / `player:hud_set(...)` |
| IDE 自动补全 | 需要 **ProbeJS**（`/probejs dump`） | 内置 `/luacore dump`（LuaLS） |
| 手持物品检查器 | `/kjs hand` | `/luacore hand` |
