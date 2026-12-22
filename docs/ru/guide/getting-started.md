# Введение и установка

**LuaCore** — современный и высокопроизводительный движок Lua-скриптинга и кастомизации модпаков для **Minecraft 1.21.1** на **NeoForge** и **Fabric**.

## Почему LuaCore?

| Возможность | LuaCore v1.0 | Традиционный JS-скриптинг |
|---|---|---|
| **Загрузчики (1.21.1)** | Нативно **NeoForge + Fabric** | Только NeoForge (7.x) |
| **Добавление нового предмета/блока/GUI на лету** | **Без перезапуска** через Auto-Promotion Dual-Engine | Полный перезапуск игры на 2–5 минут |
| **Горячая перезагрузка коллбэков предметов/блоков** | Встроенный `LiveCallbackRegistry` | Требуется прослойка через `global.fn` |
| **Автодополнение в IDE** | Встроенный `/luacore dump` (LuaLS `---@meta`) | Требуется сторонний аддон ProbeJS |
| **Таблицы лута** | Встроенный движок `luacore.loot` | Требуется аддон LootJS |
| **Генерация мира (1.21.1)** | Встроенный DSL `luacore.worldgen` | Отключено / только сырой JSON |
| **Торги жителей / зельеварение / топливо** | Встроенный `luacore.gameplay` | Требуется аддон MoreJS |
| **HUD-оверлеи и GUI-контейнеры** | Встроенные `luacore.hud` + `luacore.menus` | Painter удалён после 1.21; нужен ScreenJS |
| **Синтаксис постоянных данных (1.21.1)** | Метатаблица `player.data.key = value` | Многословные `putBoolean`/`getBoolean` |
| **Защита от бесконечных циклов** | Встроенный вотчдог инструкций Cobalt | Может намертво повесить поток сервера |

## Требования

- **Minecraft:** `1.21.1`
- **Java:** `21`
- **NeoForge:** `21.1.x` (не требует сторонних библиотек!)
- **Fabric:** Fabric Loader `0.16+` + **Fabric API**

## Установка

1. Скачайте подходящий `.jar` (`luacore-neoforge-1.21.1-*.jar` или `luacore-fabric-1.21.1-*.jar`).
2. Поместите его в папку `mods/` вашего инстанса Minecraft.
3. Запустите Minecraft один раз — LuaCore автоматически создаст рабочую директорию `./luacore/` и файлы конфигурации.
4. Зайдите в мир и выполните `/luacore dump`, чтобы сгенерировать определения автодополнения для VS Code / LuaLS.

## Ваш первый скрипт (без перезапуска!)

Создайте файл `luacore/content/hello_item.lua`:

```lua
luacore.items.register("my_pack:spark_wand", {
    name = "<aqua><bold>Искровой жезл</bold></aqua>",
    max_stack_size = 1,
    glow = true,
    on_use = function(ctx)
        if not ctx.is_client then
            ctx.player:actionbar("<gold>Разряд!</gold>")
            ctx.player:play_sound("minecraft:entity.experience_orb.pickup", 1.0, 1.2)
        end
        return true
    end,
})
```

В игре выполните:

```
/luacore reload
/luacore give @s my_pack:spark_wand
```

Перезапуск не нужен! А при следующем перезапуске Minecraft предмет `my_pack:spark_wand` автоматически перейдёт в 100% нативный предмет реестра Minecraft.
