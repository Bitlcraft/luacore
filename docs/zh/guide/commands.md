# 内置命令与性能分析器

所有命令均可通过 `/luacore` 或简写别名 `/lc` 调用。

| 命令 | 权限 | 说明 |
|---|---|---|
| `/luacore reload [scope]` | OP (2) | 无需重启 Minecraft 即可热重载脚本与数据包！可选范围：`all`（默认，同时推送最新服务端资源包并触发客户端材质重载）、`content`、`textures`、`client`、`lang`、`config`。 |
| `/luacore reload_textures [targets]` | OP (2) | 向所有玩家或指定玩家推送最新服务端虚拟资源包（贴图、模型、动态内容定义与 `client_scripts`）并立即强制刷新客户端材质。 |
| `/luacore give <player> <id> [count]` | OP (2) | 给予**任意**原生或零重启载体形式的 LuaCore 物品（例如 `/luacore give @s my_pack:ruby_blade 1`）。 |
| `/luacore summon <entity_id> [pos]` | OP (2) | 生成**任意**原生或零重启载体形式的 LuaCore 自定义实体、Boss、投射物或载具（例如 `/luacore summon my_pack:ember_golem ~ ~ ~`）。 |
| `/luacore encode_texture <asset_path>` | OP (2) | 将 `luacore/assets/` 下的 PNG 编码为可点击复制的 Base64 字符串用于内联 `texture_base64`（同时保存到 `luacore/exported/encoded_texture.txt`）。 |
| `/luacore hand` | 任意玩家 | 检查主手物品，并输出可点击复制的合法 Lua 字面量（`"id"`、`"@mod"`、`"#tags"`）。 |
| `/luacore offhand` | 任意玩家 | 对副手物品执行相同的检查功能。 |
| `/luacore packmode [mode]` | OP (2) | 查看或切换当前生效的 `--@packmode`，并立即重载脚本。 |
| `/luacore dump` | OP (2) | 在 `luacore/` 下生成 LuaLS `---@meta` 类型存根与 `.luarc.json`。 |
| `/luacore docs` | OP (2) | 在 `luacore/exported/luacore-docs.html` 生成可搜索的单文件离线 HTML 文档。 |
| `/luacore profile start` | OP (2) | 启动低开销的逐监听器 Lua 执行性能分析器。 |
| `/luacore profile top` | OP (2) | 打印耗时排名前 10 的 Lua 监听器（总耗时 ms、平均 ms、峰值 ms、调用次数）。 |
| `/luacore profile stop` | OP (2) | 停止分析并输出最终的 Top 10 统计报告。 |
| `/luacore stage add <player> <stage>` | OP (2) | 为玩家授予内置 LuaCore 进度阶段（Stage）并自动同步至客户端。 |
| `/luacore stage remove <player> <stage>` | OP (2) | 移除玩家的指定进度阶段。 |
| `/luacore stage list <player>` | OP (2) | 列出玩家当前拥有的全部进度阶段。 |
| `/luacore help` | 任意玩家 | 显示命令摘要与文档链接。 |

## 使用 `/luacore profile` 定位卡顿脚本

```
/luacore profile start
... 正常游玩约 30 秒 ...
/luacore profile stop
```

示例输出：
```text
=== LuaCore Profiler (Stopped) ===
  14.210 ms total | 0.024 ms avg | 0.890 ms peak | 600 calls — server.tick @ @server_scripts/weather.lua
   1.120 ms total | 0.112 ms avg | 0.310 ms peak |  10 calls — block.right_clicked @ @server_scripts/altar.lua
```
