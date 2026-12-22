# Миграция с KubeJS на LuaCore

Переходите с **KubeJS**? Вы почувствуете себя как дома — только с более чистым синтаксисом, без перезапусков при прототипировании контента, с нативной поддержкой Fabric + NeoForge и куда меньшим количеством сторонних аддонов.

## Сравнение бок о бок

| Концепция | KubeJS (JS) | LuaCore (Lua) |
|---|---|---|
| Заголовок скрипта | `// priority: 10` | `--@priority: 10` |
| Требование мода | `// requires: create` | `--@requires: create` |
| Общие модули | `global.myHelper = ...` | `local h = require("my_helper")` |
| Регистрация предмета | `StartupEvents.registry('item', e => e.create('x').maxStackSize(16))` *(нужен перезапуск)* | `luacore.items.register("my:x", { max_stack_size = 16 })` *(без перезапуска через Dual-Engine!)* |
| Событие рецептов | `ServerEvents.recipes(e => { e.shaped(...) })` | `luacore.events.on("server.recipes", function() luacore.recipes.shaped({...}) end)` |
| Замена тега (1.21) | `e.replaceInput({}, '#tag', Ingredient.of('#new'))` | `luacore.recipes.replace_input({}, "#tag", "#new")` |
| Постоянные данные (1.21) | `p.persistentData.putBoolean('k', true)` | `p.data.k = true` |
| NBT Int Array | `nbt['putIntArray(java.lang.String,int[])']('a', [1,2])` | `p.data.a = luacore.nbt.int_array({ 1, 2 })` |
| Обработчик события | `BlockEvents.rightClicked('minecraft:chest', e => e.cancel())` | `luacore.events.on("block.right_clicked", "minecraft:chest", function(e) e:cancel() end)` |
| Ответ после сообщения в чат | Обходной путь `e.server.scheduleInTicks(1, ...)` | `luacore.events.on("player.after_chat", fn)` |
| Таблицы лута | Требуется аддон **LootJS** | Встроенный `luacore.loot.*` |
| Генерация мира (1.21) | Отключено / сырой JSON | Встроенный `luacore.worldgen.*` |
| Торги жителей / зельеварение | Требуется аддон **MoreJS** | Встроенный `luacore.gameplay.*` |
| HUD-оверлеи | Удалены после 1.21 | Встроенные `luacore.hud.*` / `player:hud_set(...)` |
| Автодополнение в IDE | Требуется **ProbeJS** (`/probejs dump`) | Встроенный `/luacore dump` (LuaLS) |
| Инспектор руки | `/kjs hand` | `/luacore hand` |
