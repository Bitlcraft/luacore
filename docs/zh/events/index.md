# 事件系统概览

LuaCore 的 `LuaEventBus` 专为**零额外开销分发**、**确定性优先级排序**以及 **100% `pcall` 安全取消机制** 而设计。

## 注册监听器（`luacore.events.on`）

支持三种简洁的调用形式：

```lua
-- 1. 全局监听器
luacore.events.on("server.tick", function(e)
    -- 每刻执行一次
end)

-- 2. 按目标 ID 过滤的监听器（在进入 Lua 虚拟机前以 O(1) 哈希查找过滤！）
luacore.events.on("block.right_clicked", "minecraft:chest", function(e)
    e.player:actionbar("正在打开箱子！")
end)

-- 3. 同时显式指定目标 ID 与优先级的选项表
luacore.events.on("block.broken", { target = "minecraft:diamond_ore", priority = "high" }, function(e)
    if not e.player:has_stage("mining_tier_2") then
        e.player:actionbar("<red>需要进度阶段：mining_tier_2！</red>")
        e:cancel()
    end
end)
```

## 优先级

支持预设优先级字符串（或任意自定义整数权重——数值越大越先执行）：
- `"highest"`（`200`）、`"high"`（`100`）、`"normal"`（`0`，默认）、`"low"`（`-100`）、`"lowest"`（`-200`）。

## `pcall` 安全的事件结果（`EventResult`）

不同于基于异常抛出的早退机制（一旦外层包了 `pcall` 就会失效），LuaCore 直接在事件上下文上记录结果状态，并干净地中止后续低优先级监听器的执行：
- `e:cancel([value])` — 取消对应的 Minecraft 行为，并停止执行后续监听器。
- `e:success([value])` — 强制标记为成功（可选附带返回值），并停止执行后续监听器。
- `e:exit([value])` — 停止执行后续 Lua 监听器，同时保留 Minecraft 的默认行为。
- `e:is_cancelled()` — 检查是否已有更高优先级的监听器取消了该事件。

## 可热重载的原生加载器事件（`luacore.native.on`）

需要监听内置事件目录尚未涵盖的 NeoForge 或 Fabric 平台原生事件？直接通过 `luacore.native.on` 订阅：

```lua
luacore.native.on("HIGH", "net.neoforged.neoforge.event.entity.living.LivingHealEvent", function(e)
    -- 执行 /luacore reload 时会自动注销并清理，无内存泄漏！
end)
```

## 统一双向网络通信（`luacore.network`）

服务端与客户端共享同一套通道 API：

```lua
-- 服务端脚本：接收来自客户端的数据，并向玩家发回响应
luacore.network.on("my_pack:ping", function(e)
    console.info("收到客户端 ping:", e.data.msg)
    e.player:send_data("my_pack:pong", { reply = "来自服务端的问候！" })
end)

-- 客户端脚本：发送到服务端，并接收响应
luacore.network.on("my_pack:pong", function(e)
    console.info("收到服务端回复:", e.data.reply)
end)
-- luacore.network.send_to_server("my_pack:ping", { msg = "你好！" })
```
