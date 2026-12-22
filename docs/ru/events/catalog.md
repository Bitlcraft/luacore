# Полный каталог событий

Полный справочник ID событий LuaCore, сторон их выполнения, возможности отмены и необязательных/обязательных фильтров целей.

## События запуска и жизненного цикла

| ID события | Сторона | Отменяемое | Фильтр цели | Поля контекста |
|---|---|---|---|---|
| `startup.init` | `startup` | Нет | — | — |
| `server.loaded` | `server` | Нет | — | `server` |
| `server.unloaded` | `server` | Нет | — | `server` |
| `server.tick` | `server` | Нет | — | `server`, `tick` |
| `server.recipes` | `server` | Нет | — | *(используйте `luacore.recipes.*`)* |
| `server.after_recipes` | `server` | Нет | — | — |
| `server.tags` | `server` | Нет | — | *(используйте `luacore.tags.*`)* |
| `server.generate_data` | `server` | Нет | — | *(используйте `luacore.data.json`)* |
| `server.basic_command` | `server` | Да | Имя команды | `command`, `input`, `player`, `server` |
| `client.reload` | `client` | Нет | — | — |

## События блоков

| ID события | Сторона | Отменяемое | Фильтр цели | Поля контекста |
|---|---|---|---|---|
| `block.broken` | `common` | Да | ID блока | `block`, `player`, `pos` |
| `block.placed` | `common` | Да | ID блока | `block`, `player`, `pos` |
| `block.right_clicked` | `common` | Да | ID блока | `block`, `player`, `item`, `hand` *(по умолчанию фильтруется по основной руке!)* |
| `block.left_clicked` | `common` | Да | ID блока | `block`, `player`, `item`, `pos` |
| `block.farmland_trampled` | `common` | Да | ID блока | `block`, `entity`, `pos` |

## События предметов

| ID события | Сторона | Отменяемое | Фильтр цели | Поля контекста |
|---|---|---|---|---|
| `item.right_clicked` | `common` | Да | ID предмета | `player`, `item`, `hand` |
| `item.entity_interacted` | `common` | Да | ID предмета | `player`, `item`, `target`, `hand` |
| `item.crafted` | `common` | Нет | ID предмета | `player`, `item` |
| `item.smelted` | `common` | Нет | ID предмета | `player`, `item` |
| `item.food_eaten` | `common` | Да | ID предмета | `player`, `item`, `level` |
| `item.dropped` | `common` | Да | ID предмета | `player`, `item` |
| `item.picked_up` | `common` | Нет | ID предмета | `player`, `item` |

## События сущностей, игроков, мира и сети

| ID события | Сторона | Отменяемое | Фильтр цели | Поля контекста |
|---|---|---|---|---|
| `entity.spawned` | `server` | Да | ID типа сущности | `entity`, `level` |
| `entity.hurt` | `server` | Да | ID типа сущности | `entity`, `amount` |
| `entity.death` | `server` | Да | ID типа сущности | `entity` |
| `player.logged_in` | `server` | Нет | — | `player`, `server` |
| `player.logged_out` | `server` | Нет | — | `player` |
| `player.respawned` | `server` | Нет | — | `player` |
| `player.tick` | `server` | Нет | — | `player` |
| `player.chat` | `server` | Да | — | `player`, `message` |
| `player.after_chat` | `server` | Нет | — | `player`, `message` *(безопасно для мгновенного ответа!)* |
| `player.stage_added` | `server` | Нет | Имя стадии | `player`, `stage` |
| `player.stage_removed` | `server` | Нет | Имя стадии | `player`, `stage` |
| `level.before_explosion` | `server` | Да | ID измерения | `level` |
| `level.after_explosion` | `server` | Нет | ID измерения | `level` |
| `network.data_received` | `common` | Да | Строка канала | `channel`, `data`, `player` |
