# 核心概念

## ItemStack 字符串与表 DSL

在 LuaCore 中，凡是接受物品堆（ItemStack）的位置（配方、战利品、`player:give`、村民交易等），你既可以传入简洁的字符串，也可以传入声明式表（table）：

```lua
-- 字符串 DSL（minecraft: 命名空间可省略）
"apple"
"minecraft:diamond_sword"
"3x minecraft:stick"
"my_pack:ruby_blade" -- 同时兼容原生注册物品与零重启载体物品！

-- 表 DSL（原生支持 1.21 数据组件！）
player:give({
    id = "minecraft:diamond_sword",
    count = 1,
    name = "<gold><bold>誓约胜利之剑</bold></gold>",
    lore = {
        "<gray>于远古圣焰中锻造</gray>",
        "<aqua>与持有者灵魂绑定</aqua>",
    },
    damage = 10,
    data = { tier = 3, owner = "Arthur" },
})
```

### ItemStack 属性与方法

| 成员 | 类型 | 说明 |
|---|---|---|
| `stack.id` | `string` | 逻辑 ID（例如 `"my_pack:ruby_blade"`，即使当前由动态载体驱动也保持一致） |
| `stack.raw_id` | `string` | 底层的 Minecraft 注册表 ID |
| `stack.mod` | `string` | 命名空间（`"minecraft"`、`"my_pack"` 等） |
| `stack.count` | `integer` | 可写的堆叠数量（`stack.count = 16`） |
| `stack.damage` / `stack.max_damage` | `integer` | 当前损耗值 / 最大耐久度 |
| `stack.is_dynamic` | `boolean` | 若当前运行在零重启载体（Dynamic Carrier）上则为 `true` |
| `stack.tags` | `string[]` | `"#namespace:path"` 格式的物品标签列表 |
| `stack.data` | `CompoundTag` | 实时关联的 `custom_data` 数据组件代理 |
| `stack:has_tag(tag)` | `boolean` | 检查物品是否包含指定标签（`"#c:ingots/iron"` 或 `"c:ingots/iron"`） |
| `stack:with_count(n)` | `ItemStack` | 返回数量设为 `n` 的副本 |
| `stack:shrink(n)` / `stack:grow(n)` | `ItemStack` | 原地减少或增加物品堆叠数量 |
| `stack:with_name(text)` / `stack:with_lore(lines)` | `ItemStack` | 返回带有自定义名称 / Lore 的副本 |
| `stack:has_enchantment(id)` | `boolean` | 检查是否带有指定的附魔 ID |
| `stack:to_lua_spec()` | `string` | 格式化为可直接复制粘贴的 Lua 字面量 |

## 原料（Ingredient）DSL

在配方、战利品、提示框与过滤器中统一支持的原料语法：

| 语法 | 含义 |
|---|---|
| `"-"` | 空原料（不匹配任何物品） |
| `"*"` | 通配符（匹配任意非空气物品） |
| `"minecraft:iron_ingot"` | 单个物品 ID |
| `"#c:ingots/iron"` | 物品标签（无需再用 `Ingredient.of(...)` 包装！） |
| `"@create"` | 指定模组命名空间下的全部物品 |
| `"/.*_sword$/"` | 针对物品 ID 的正则表达式匹配 |
| `{ "minecraft:coal", "minecraft:charcoal" }` | 数组并集（匹配其中任意一项） |

## 持久化数据（`player.data`、`level.data`、`server.data`、`be.data`）

LuaCore 为 Minecraft 的 `CompoundTag` 持久化存储封装了简洁的 Lua 元表索引——**在 MC 1.21.1 中重现优雅的直接属性读写体验！**

```lua
luacore.events.on("player.logged_in", function(e)
    local d = e.player.data
    if not d.starter_received then
        d.starter_received = true
        d.login_count = 1
        d.tags = { "vip", "beta" }
    else
        d.login_count = (d.login_count or 0) + 1
    end
end)
```

### 显式强类型 NBT 构造器（`luacore.nbt`）

需要精确控制 NBT 原始类型或数组，又不想被 JVM 方法重载折磨？请使用 `luacore.nbt`：

```lua
player.data.small_flag = luacore.nbt.byte(1)
player.data.big_timestamp = luacore.nbt.long(1700000000000)
player.data.scores = luacore.nbt.int_array({ 10, 20, 30 })
player.data.owner_uuid = luacore.nbt.uuid("123e4567-e89b-12d3-a456-426614174000")
```

## 统一文本与 Mini-Tags 富文本标记

所有聊天消息、显示名称、物品提示框、HUD 文本与菜单标题均支持 **Mini-tags** 标记或富文本 Lua 表：

```lua
-- Mini-tags 写法
player:tell("<gold><bold>任务完成！</bold></gold> <#55FF55>+500 经验")

-- 带悬停提示与点击动作的富文本表
player:tell({
    text = "[点击治疗]",
    color = "aqua",
    bold = true,
    hover = "<gray>立即执行 /heal</gray>",
    click_command = "/heal",
})
```

## 跨加载器流体单位（`luacore.fluid_amounts`）

NeoForge 使用 **1000 mB / 桶**，而 Fabric 使用 **81,000 droplets / 桶**。使用 `luacore.fluid_amounts` 可让你的脚本在双端表现完全一致：

```lua
local one_bucket = luacore.fluid_amounts.BUCKET       -- 1000 (NeoForge) / 81000 (Fabric)
local one_ingot  = luacore.fluid_amounts.INGOT        -- 90 / 9000
local custom     = luacore.fluid_amounts.from_mb(250) -- 250 / 20250
```

## 沙盒化文件 I/O 与 JSON（`luacore.io` / `luacore.json`）

脚本可以在 `luacore/config/` 内安全地读写自定义配置与数据（系统会自动拦截 `..` 路径穿越与指向沙盒外部的符号链接）：

```lua
luacore.json.write("my_pack/balance.json", { boss_hp = 500, hard_mode = true })
local cfg = luacore.json.read("my_pack/balance.json")
console.info("已加载 Boss 生命值:", cfg.boss_hp)
```

## 时间常量与 ID 辅助工具

- 全局时间常量（单位为**毫秒**，而非游戏刻！调用 `server:schedule_ticks(ticks, fn)` 时请按 **20 ticks = 1 秒** 计算）：`TICK`（`50` ms）、`SECOND`（`1000` ms）、`MINUTE`（`60000` ms）、`HOUR`（`3600000` ms）。
- ID 辅助工具（100% 遵循 `Locale.ROOT` 安全规范）：`luacore.id.normalize("apple")` → `"minecraft:apple"`、`luacore.id.namespace(id)`、`luacore.id.path(id)`。
