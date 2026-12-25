# Введение и установка

**LuaCore v2.0** — полноценный **Lua-модлоадер и универсальный движок аддонов** для **Minecraft 1.21.1**, работающий нативно на **NeoForge** и **Fabric**.

## Почему LuaCore?

| Возможность | LuaCore v2.0 | Традиционный JS-скриптинг |
|---|---|---|
| **Загрузчики (1.21.1)** | Нативно **NeoForge + Fabric** | Только NeoForge (7.x) |
| **Упакованные Lua-моды** | `luacore/mods/` (папки, `.luamod`, `.zip` + `luacore.mod.lua` + менеджер в меню игры) | Только россыпь скриптов |
| **Аддоны к ЛЮБЫМ модам** | `luacore.java`, `luacore.registries`, `get_capability`, `get/set_component`, `luacore.api` | Ограничено / нужны Java-аддоны |
| **Выбор модов мира и LAN-докачка** | Кнопка при создании мира + SHA-256 авто-докачка по LAN и изоляция лишних модов | Только ручная установка |
| **Кастомизация экранов и конфиги** | `luacore.screens`, авто-GUI по `config_schema`, главный `config/luacore.toml` | Нужны FancyMenu / отдельные моды |
| **Добавление контента на лету** | **Без перезапуска** через Auto-Promotion Dual-Engine | Полный перезапуск игры |
| **3D-модели Blockbench и сущности** | Нативные `.bbmodel` / Molang для мобов, боссов, брони, предметов и блоков (без GeckoLib!) | Нужны внешние Java-моды |
| **Автодополнение в IDE** | Встроенный `/luacore dump` (LuaLS `---@meta`) | Нужен внешний ProbeJS |
| **Лут, генерация, структуры, торги** | Всё из коробки (`luacore.loot`, `worldgen`, `structures`, `gameplay`, `guides`) | Нужны LootJS / MoreJS / датапаки |
| **Защита VM и от бесконечных циклов** | Вотчдог Cobalt + раскрутка стека + предохранитель событий | Может повесить сервер |

## Требования

- **Minecraft:** `1.21.1`
- **Java:** `21`
- **NeoForge:** `21.1.x` (не требует сторонних библиотек!)
- **Fabric:** Fabric Loader `0.16+` + **Fabric API**

## Установка

1. Скачайте подходящий `.jar` (`luacore-neoforge-1.21.1-*.jar` или `luacore-fabric-1.21.1-*.jar`).
2. Поместите его в папку `mods/` вашего инстанса Minecraft.
3. Запустите Minecraft — LuaCore создаст `./luacore/mods/` и `./config/luacore.toml`, а на главном экране появится кнопка **LuaCore Mods**.
4. В мире выполните `/luacore dump`, чтобы сгенерировать автодополнение LuaLS для VS Code.

## Ваш первый LuaCore-мод (без перезапуска!)

1. Создайте `luacore/mods/my_pack/luacore.mod.lua`:

```lua
return {
    id = "my_pack",
    name = "Мой первый Lua-мод",
    version = "1.0.0",
    authors = { "Вы" },
    description = "Добавляет Искровой жезл без единой строчки Java."
}
```

2. Создайте `luacore/mods/my_pack/content/hello_item.lua`:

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

3. В игре выполните `/luacore reload` (или нажмите **Hot-Reload модов** в **LuaCore Mods**) и `/luacore give @s my_pack:spark_wand` — предмет заработает сразу, а при следующем перезапуске станет 100% нативным предметом реестра!
