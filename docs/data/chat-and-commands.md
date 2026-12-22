# Chat & Custom Commands

## Chat Events (No 1-Tick Hack Needed!)

In KubeJS, replying synchronously inside `PlayerEvents.chat` printed the bot's reply *before* the player's own message. LuaCore solves this cleanly with two distinct hooks:

```lua
-- 1. Cancellable pre-chat filter
luacore.events.on("player.chat", function(e)
    if e.message == "!secret" then
        e.player:tell("<gold>Secret command triggered!</gold>")
        e:cancel()
    end
end)

-- 2. Post-chat hook: reply ALWAYS prints AFTER the player's own chat line!
luacore.events.on("player.after_chat", function(e)
    if string.lower(e.message) == "creeper" then
        e.player:tell("<green>Aw man!</green>")
    end
end)
```

## Top-Level Custom Basic Commands (`luacore.commands.basic`)

Register clean top-level `/<name> [input]` commands in 4 lines of Lua:

```lua
luacore.commands.basic("heal", function(e)
    if not e.player then return end
    local amount = tonumber(e.input) or 20
    e.player:heal(amount)
    e.player:actionbar("<green>Healed " .. tostring(amount) .. " HP!</green>")
end)
```

## Scheduling Delayed Tasks (`server:schedule_ticks`)

```lua
luacore.commands.basic("countdown", function(e)
    local p = e.player
    if not p then return end
    p:tell("<yellow>3...</yellow>")
    e.server:schedule_ticks(20, function() p:tell("<yellow>2...</yellow>") end)
    e.server:schedule_ticks(40, function() p:tell("<yellow>1...</yellow>") end)
    e.server:schedule_ticks(60, function() p:tell("<green><bold>GO!</bold></green>") end)
end)
```
