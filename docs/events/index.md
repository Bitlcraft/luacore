# Event System Overview

LuaCore's `LuaEventBus` is engineered for **zero-overhead dispatch**, **deterministic priority ordering**, and **100% `pcall`-safe cancellation**.

## Registering Listeners (`luacore.events.on`)

Three clean call forms:

```lua
-- 1. Global listener
luacore.events.on("server.tick", function(e)
    -- runs every tick
end)

-- 2. Target-ID filtered listener (O(1) hash lookup before entering Lua VM!)
luacore.events.on("block.right_clicked", "minecraft:chest", function(e)
    e.player:actionbar("Opening chest!")
end)

-- 3. Options table with explicit target AND priority
luacore.events.on("block.broken", { target = "minecraft:diamond_ore", priority = "high" }, function(e)
    if not e.player:has_stage("mining_tier_2") then
        e.player:actionbar("<red>Requires stage: mining_tier_2!</red>")
        e:cancel()
    end
end)
```

## Priorities

Supported priority strings (or any custom integer weight — higher runs first):
- `"highest"` (`200`), `"high"` (`100`), `"normal"` (`0`, default), `"low"` (`-100`), `"lowest"` (`-200`).

## `pcall`-Safe Event Results (`EventResult`)

Unlike exception-based early returns (which break if wrapped inside `pcall`), LuaCore records result state directly on the event context and cleanly stops lower-priority listeners:
- `e:cancel([value])` — Cancels the Minecraft action and stops further listeners.
- `e:success([value])` — Forces success (optionally returning a value) and stops further listeners.
- `e:exit([value])` — Stops further Lua listeners while keeping default Minecraft behavior.
- `e:is_cancelled()` — Checks whether a higher-priority listener cancelled the event.

## Reloadable Native Events (`luacore.native.on`)

Need a loader-specific NeoForge or Fabric event not yet in the built-in catalog? Subscribe via `luacore.native.on`:

```lua
luacore.native.on("HIGH", "net.neoforged.neoforge.event.entity.living.LivingHealEvent", function(e)
    -- automatically unregistered & cleaned up on /luacore reload!
end)
```

## Unified Bidirectional Networking (`luacore.network`)

One channel API for both server and client:

```lua
-- Server script: receive from client, send back to player
luacore.network.on("my_pack:ping", function(e)
    console.info("Client pinged:", e.data.msg)
    e.player:send_data("my_pack:pong", { reply = "Hello from server!" })
end)

-- Client script: send to server, receive reply
luacore.network.on("my_pack:pong", function(e)
    console.info("Server replied:", e.data.reply)
end)
-- luacore.network.send_to_server("my_pack:ping", { msg = "Hi!" })
```
