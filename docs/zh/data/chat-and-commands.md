# 聊天事件与自定义命令

## 聊天事件（无需 1-Tick 延迟黑科技！）

在 KubeJS 中，若在 `PlayerEvents.chat` 里同步回复消息，机器人的回复会*抢在*玩家自己的发言之前显示。LuaCore 通过两个职责分明的钩子优雅地解决了这个问题：

```lua
-- 1. 可取消的发言前过滤器
luacore.events.on("player.chat", function(e)
    if e.message == "!secret" then
        e.player:tell("<gold>已触发秘密指令！</gold>")
        e:cancel()
    end
end)

-- 2. 发言后钩子：回复消息永远显示在玩家自身聊天行之后！
luacore.events.on("player.after_chat", function(e)
    if string.lower(e.message) == "creeper" then
        e.player:tell("<green>Aw man!</green>")
    end
end)
```

## 顶层自定义基础命令（`luacore.commands.basic`）

仅需 4 行 Lua 即可注册简洁的顶层 `/<name> [input]` 命令：

```lua
luacore.commands.basic("heal", function(e)
    if not e.player then return end
    local amount = tonumber(e.input) or 20
    e.player:heal(amount)
    e.player:actionbar("<green>已恢复 " .. tostring(amount) .. " 点生命值！</green>")
end)
```

## 延迟定时任务（`server:schedule_ticks`）

```lua
luacore.commands.basic("countdown", function(e)
    local p = e.player
    if not p then return end
    p:tell("<yellow>3...</yellow>")
    e.server:schedule_ticks(20, function() p:tell("<yellow>2...</yellow>") end)
    e.server:schedule_ticks(40, function() p:tell("<yellow>1...</yellow>") end)
    e.server:schedule_ticks(60, function() p:tell("<green><bold>出发！</bold></green>") end)
end)
```
