# Обзор системы событий

`LuaEventBus` в LuaCore спроектирован для **диспетчеризации с нулевыми накладными расходами**, **детерминированного порядка по приоритетам** и **100% безопасной для `pcall` отмены событий**.

## Регистрация обработчиков (`luacore.events.on`)

Три удобные формы вызова:

```lua
-- 1. Глобальный обработчик
luacore.events.on("server.tick", function(e)
    -- выполняется каждый тик
end)

-- 2. Обработчик с фильтром по ID цели (поиск по хэшу за O(1) ещё до входа в Lua VM!)
luacore.events.on("block.right_clicked", "minecraft:chest", function(e)
    e.player:actionbar("Открываем сундук!")
end)

-- 3. Таблица параметров с явным target И priority
luacore.events.on("block.broken", { target = "minecraft:diamond_ore", priority = "high" }, function(e)
    if not e.player:has_stage("mining_tier_2") then
        e.player:actionbar("<red>Требуется стадия: mining_tier_2!</red>")
        e:cancel()
    end
end)
```

## Приоритеты

Поддерживаемые строки приоритетов (или любой собственный целочисленный вес — большее значение выполняется раньше):
- `"highest"` (`200`), `"high"` (`100`), `"normal"` (`0`, по умолчанию), `"low"` (`-100`), `"lowest"` (`-200`).

## Безопасные для `pcall` результаты событий (`EventResult`)

В отличие от досрочного возврата через исключения (который ломается внутри `pcall`), LuaCore записывает состояние результата напрямую в контекст события и корректно останавливает обработчики с более низким приоритетом:
- `e:cancel([value])` — отменяет действие Minecraft и останавливает дальнейшие обработчики.
- `e:success([value])` — принудительно помечает событие успешным (опционально с возвращаемым значением) и останавливает дальнейшие обработчики.
- `e:exit([value])` — останавливает дальнейшие Lua-обработчики, сохраняя стандартное поведение Minecraft.
- `e:is_cancelled()` — проверяет, отменил ли событие обработчик с более высоким приоритетом.

## Перезагружаемые нативные события (`luacore.native.on`)

Нужно специфичное для загрузчика событие NeoForge или Fabric, которого ещё нет во встроенном каталоге? Подпишитесь через `luacore.native.on`:

```lua
luacore.native.on("HIGH", "net.neoforged.neoforge.event.entity.living.LivingHealEvent", function(e)
    -- автоматически отписывается и очищается при /luacore reload!
end)
```

## Единый двунаправленный сетевой обмен (`luacore.network`)

Один API каналов для сервера и клиента:

```lua
-- Серверный скрипт: получаем пакет от клиента и отвечаем игроку
luacore.network.on("my_pack:ping", function(e)
    console.info("Клиент прислал ping:", e.data.msg)
    e.player:send_data("my_pack:pong", { reply = "Привет от сервера!" })
end)

-- Клиентский скрипт: отправляем на сервер и принимаем ответ
luacore.network.on("my_pack:pong", function(e)
    console.info("Сервер ответил:", e.data.reply)
end)
-- luacore.network.send_to_server("my_pack:ping", { msg = "Привет!" })
```
