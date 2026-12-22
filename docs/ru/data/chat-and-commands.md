# Чат и пользовательские команды

## События чата (без костыля с задержкой на 1 тик!)

В KubeJS синхронный ответ внутри `PlayerEvents.chat` выводил сообщение бота *раньше*, чем сообщение самого игрока. LuaCore решает эту задачу чисто с помощью двух раздельных хуков:

```lua
-- 1. Отменяемый фильтр до отправки сообщения в чат
luacore.events.on("player.chat", function(e)
    if e.message == "!secret" then
        e.player:tell("<gold>Сработала секретная команда!</gold>")
        e:cancel()
    end
end)

-- 2. Хук после чата: ответ ВСЕГДА выводится ПОСЛЕ строки игрока!
luacore.events.on("player.after_chat", function(e)
    if string.lower(e.message) == "creeper" then
        e.player:tell("<green>Aw man!</green>")
    end
end)
```

## Пользовательские команды верхнего уровня (`luacore.commands.basic`)

Регистрируйте аккуратные команды верхнего уровня `/<name> [input]` всего в 4 строках Lua:

```lua
luacore.commands.basic("heal", function(e)
    if not e.player then return end
    local amount = tonumber(e.input) or 20
    e.player:heal(amount)
    e.player:actionbar("<green>Восстановлено " .. tostring(amount) .. " HP!</green>")
end)
```

## Планирование отложенных задач (`server:schedule_ticks`)

```lua
luacore.commands.basic("countdown", function(e)
    local p = e.player
    if not p then return end
    p:tell("<yellow>3...</yellow>")
    e.server:schedule_ticks(20, function() p:tell("<yellow>2...</yellow>") end)
    e.server:schedule_ticks(40, function() p:tell("<yellow>1...</yellow>") end)
    e.server:schedule_ticks(60, function() p:tell("<green><bold>ПОЕХАЛИ!</bold></green>") end)
end)
```
