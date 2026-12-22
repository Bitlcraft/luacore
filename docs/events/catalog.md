# Full Event Catalog

Complete reference of LuaCore's event IDs, execution sides, cancellability, and optional/required target IDs.

## Startup & Lifecycle Events

| Event ID | Side | Cancellable | Target Filter | Payload Fields |
|---|---|---|---|---|
| `startup.init` | `startup` | No | — | — |
| `server.loaded` | `server` | No | — | `server` |
| `server.unloaded` | `server` | No | — | `server` |
| `server.tick` | `server` | No | — | `server`, `tick` |
| `server.recipes` | `server` | No | — | *(use `luacore.recipes.*`)* |
| `server.after_recipes` | `server` | No | — | — |
| `server.tags` | `server` | No | — | *(use `luacore.tags.*`)* |
| `server.generate_data` | `server` | No | — | *(use `luacore.data.json`)* |
| `server.basic_command` | `server` | Yes | Command name | `command`, `input`, `player`, `server` |
| `client.reload` | `client` | No | — | — |

## Block Events

| Event ID | Side | Cancellable | Target Filter | Payload Fields |
|---|---|---|---|---|
| `block.broken` | `common` | Yes | Block ID | `block`, `player`, `pos` |
| `block.placed` | `common` | Yes | Block ID | `block`, `player`, `pos` |
| `block.right_clicked` | `common` | Yes | Block ID | `block`, `player`, `item`, `hand` *(main-hand filtered by default!)* |
| `block.left_clicked` | `common` | Yes | Block ID | `block`, `player`, `item`, `pos` |
| `block.farmland_trampled` | `common` | Yes | Block ID | `block`, `entity`, `pos` |

## Item Events

| Event ID | Side | Cancellable | Target Filter | Payload Fields |
|---|---|---|---|---|
| `item.right_clicked` | `common` | Yes | Item ID | `player`, `item`, `hand` |
| `item.entity_interacted` | `common` | Yes | Item ID | `player`, `item`, `target`, `hand` |
| `item.crafted` | `common` | No | Item ID | `player`, `item` |
| `item.smelted` | `common` | No | Item ID | `player`, `item` |
| `item.food_eaten` | `common` | Yes | Item ID | `player`, `item`, `level` |
| `item.dropped` | `common` | Yes | Item ID | `player`, `item` |
| `item.picked_up` | `common` | No | Item ID | `player`, `item` |

## Entity, Player, Level & Network Events

| Event ID | Side | Cancellable | Target Filter | Payload Fields |
|---|---|---|---|---|
| `entity.spawned` | `server` | Yes | Entity Type ID | `entity`, `level` |
| `entity.hurt` | `server` | Yes | Entity Type ID | `entity`, `amount` |
| `entity.death` | `server` | Yes | Entity Type ID | `entity` |
| `player.logged_in` | `server` | No | — | `player`, `server` |
| `player.logged_out` | `server` | No | — | `player` |
| `player.respawned` | `server` | No | — | `player` |
| `player.tick` | `server` | No | — | `player` |
| `player.chat` | `server` | Yes | — | `player`, `message` |
| `player.after_chat` | `server` | No | — | `player`, `message` *(safe for immediate replies!)* |
| `player.stage_added` | `server` | No | Stage name | `player`, `stage` |
| `player.stage_removed` | `server` | No | Stage name | `player`, `stage` |
| `level.before_explosion` | `server` | Yes | Dimension ID | `level` |
| `level.after_explosion` | `server` | No | Dimension ID | `level` |
| `network.data_received` | `common` | Yes | Channel string | `channel`, `data`, `player` |
