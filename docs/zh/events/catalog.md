# 完整事件目录

以下是 LuaCore 全部内置事件 ID、运行端、可取消性、目标过滤器及载荷字段的完整参考。

## 启动与生命周期事件

| 事件 ID | 运行端 | 可取消 | 目标过滤器 | 载荷字段 |
|---|---|---|---|---|
| `startup.init` | `startup` | 否 | — | — |
| `server.loaded` | `server` | 否 | — | `server` |
| `server.unloaded` | `server` | 否 | — | `server` |
| `server.tick` | `server` | 否 | — | `server`, `tick` |
| `server.recipes` | `server` | 否 | — | *（使用 `luacore.recipes.*`）* |
| `server.after_recipes` | `server` | 否 | — | — |
| `server.tags` | `server` | 否 | — | *（使用 `luacore.tags.*`）* |
| `server.generate_data` | `server` | 否 | — | *（使用 `luacore.data.json`）* |
| `server.basic_command` | `server` | 是 | 命令名称 | `command`, `input`, `player`, `server` |
| `client.reload` | `client` | 否 | — | — |

## 方块事件

| 事件 ID | 运行端 | 可取消 | 目标过滤器 | 载荷字段 |
|---|---|---|---|---|
| `block.broken` | `common` | 是 | 方块 ID | `block`, `player`, `pos` |
| `block.placed` | `common` | 是 | 方块 ID | `block`, `player`, `pos` |
| `block.right_clicked` | `common` | 是 | 方块 ID | `block`, `player`, `item`, `hand` *（默认已按主手去重过滤！）* |
| `block.left_clicked` | `common` | 是 | 方块 ID | `block`, `player`, `item`, `pos` |
| `block.farmland_trampled` | `common` | 是 | 方块 ID | `block`, `entity`, `pos` |

## 物品事件

| 事件 ID | 运行端 | 可取消 | 目标过滤器 | 载荷字段 |
|---|---|---|---|---|
| `item.right_clicked` | `common` | 是 | 物品 ID | `player`, `item`, `hand` |
| `item.entity_interacted` | `common` | 是 | 物品 ID | `player`, `item`, `target`, `hand` |
| `item.crafted` | `common` | 否 | 物品 ID | `player`, `item` |
| `item.smelted` | `common` | 否 | 物品 ID | `player`, `item` |
| `item.food_eaten` | `common` | 是 | 物品 ID | `player`, `item`, `level` |
| `item.dropped` | `common` | 是 | 物品 ID | `player`, `item` |
| `item.picked_up` | `common` | 否 | 物品 ID | `player`, `item` |

## 实体、玩家、世界与网络事件

| 事件 ID | 运行端 | 可取消 | 目标过滤器 | 载荷字段 |
|---|---|---|---|---|
| `entity.spawned` | `server` | 是 | 实体类型 ID | `entity`, `level` |
| `entity.hurt` | `server` | 是 | 实体类型 ID | `entity`, `amount` |
| `entity.death` | `server` | 是 | 实体类型 ID | `entity` |
| `player.logged_in` | `server` | 否 | — | `player`, `server` |
| `player.logged_out` | `server` | 否 | — | `player` |
| `player.respawned` | `server` | 否 | — | `player` |
| `player.tick` | `server` | 否 | — | `player` |
| `player.chat` | `server` | 是 | — | `player`, `message` |
| `player.after_chat` | `server` | 否 | — | `player`, `message` *（可安全立即回复！）* |
| `player.stage_added` | `server` | 否 | 阶段名称 | `player`, `stage` |
| `player.stage_removed` | `server` | 否 | 阶段名称 | `player`, `stage` |
| `level.before_explosion` | `server` | 是 | 维度 ID | `level` |
| `level.after_explosion` | `server` | 否 | 维度 ID | `level` |
| `network.data_received` | `common` | 是 | 通道字符串 | `channel`, `data`, `player` |
