# 简介与安装

**LuaCore** 是一款面向 **Minecraft 1.21.1** 的现代化高性能 Lua 脚本与整合包定制引擎，同时原生支持 **NeoForge** 与 **Fabric**。

## 为什么选择 LuaCore？

| 能力 | LuaCore v1.0 | 传统 JS 脚本模组 |
|---|---|---|
| **加载器支持 (1.21.1)** | 原生支持 **NeoForge + Fabric** | 仅支持 NeoForge (7.x) |
| **实时新增物品 / 方块 / GUI** | 通过自动晋升双引擎实现 **零重启** | 需完整重启游戏（2–5 分钟） |
| **热重载自定义物品 / 方块回调** | 内置 `LiveCallbackRegistry` | 需通过 `global.fn` 间接转发 |
| **IDE 自动补全** | 内置 `/luacore dump`（LuaLS `---@meta`） | 需安装外部 ProbeJS 扩展 |
| **战利品表** | 内置 `luacore.loot` 引擎 | 需安装 LootJS 扩展 |
| **世界生成 (1.21.1)** | 内置 `luacore.worldgen` DSL | 已禁用 / 仅支持手写原生 JSON |
| **村民交易 / 酿造 / 燃料** | 内置 `luacore.gameplay` | 需安装 MoreJS 扩展 |
| **HUD 叠加层与容器菜单** | 内置 `luacore.hud` + `luacore.menus` | 1.21 后移除了 Painter；需 ScreenJS |
| **持久化数据语法 (1.21.1)** | `player.data.key = value` 元表直写 | 繁琐的 `putBoolean`/`getBoolean` |
| **死循环保护** | 内置 Cobalt 指令看门狗 | 可能导致服务端主线程卡死 |

## 环境要求

- **Minecraft：** `1.21.1`
- **Java：** `21`
- **NeoForge：** `21.1.x`（无需任何前置库模组！）
- **Fabric：** Fabric Loader `0.16+` + **Fabric API**

## 安装步骤

1. 下载对应加载器的 `.jar` 文件（`luacore-neoforge-1.21.1-*.jar` 或 `luacore-fabric-1.21.1-*.jar`）。
2. 将其放入 Minecraft 实例的 `mods/` 目录。
3. 启动一次 Minecraft——LuaCore 会自动生成 `./luacore/` 工作目录与默认配置。
4. 进入世界并运行 `/luacore dump`，生成 VS Code / LuaLS 自动补全定义文件。

## 你的第一个脚本（无需重启！）

创建文件 `luacore/content/hello_item.lua`：

```lua
luacore.items.register("my_pack:spark_wand", {
    name = "<aqua><bold>星火法杖</bold></aqua>",
    max_stack_size = 1,
    glow = true,
    on_use = function(ctx)
        if not ctx.is_client then
            ctx.player:actionbar("<gold>滋啦！</gold>")
            ctx.player:play_sound("minecraft:entity.experience_orb.pickup", 1.0, 1.2)
        end
        return true
    end,
})
```

在游戏中运行：

```
/luacore reload
/luacore give @s my_pack:spark_wand
```

全程无需重启游戏！并且在你下次重启 Minecraft 时，`my_pack:spark_wand` 会自动晋升为 100% 原生的 Minecraft 注册表物品。
