# 自定义实体、Boss、投射物与混合 AI

LuaCore 内置完整的**双引擎自定义实体系统**（`luacore.entities.register`），同时支持 **NeoForge 与 Fabric 1.21.1** —— 既可在启动时原生注册，也支持通过预注册动态载体（`luacore:dynamic_monster`、`luacore:dynamic_boss`、`luacore:dynamic_animal`、`luacore:dynamic_projectile`、`luacore:dynamic_vehicle`、`luacore:dynamic_display` 等）实现**免重启热添加**与**服务端插件模式**。

所有自定义实体原生支持 [Blockbench `.bbmodel` / `.geo.json` 3D 模型与 Molang 关键帧动画](/zh/content/models-3d)，**零外部依赖（无需 GeckoLib）**。

## 支持的 11 种实体原型 (Archetype)

使用 `archetype`（或 `type`）选择实体的核心行为：

| 原型 | 基类 | 内置特性 |
| :--- | :--- | :--- |
| `monster` | `LuaCoreMobEntity` | 敌对近战/远程 AI，自动索敌玩家 |
| `boss` | `LuaCoreMobEntity` | 内置 `ServerBossEvent` Boss 血条、按血量阶段触发的 Boss 技能 |
| `animal` | `LuaCoreAnimalEntity` | 繁殖、食物引诱、受击惊慌、跟随父母 |
| `tamable` | `LuaCoreAnimalEntity` | 右键驯服、坐下切换、跟随并保护主人、喂食治疗 |
| `passive` | `LuaCoreMobEntity` | 和平漫游生物 |
| `npc` / `merchant` | `LuaCoreMobEntity` | 交互式村民交易界面（`trades = { ... }`） |
| `flying` | `LuaCoreMobEntity` | 飞行控制 (`FlyingMoveControl`)、空中寻路、免疫摔落 |
| `aquatic` | `LuaCoreMobEntity` | 水下寻路 (`WaterBoundPathNavigation`)、水下呼吸 |
| `projectile` | `LuaCoreProjectileEntity` | 重力、追踪 (`homing`)、穿透、点燃、爆炸、尾迹粒子、命中回调 |
| `vehicle` | `LuaCoreVehicleEntity` | 多座位 WASD 驾驶、可选飞行/游泳、`on_ride_tick` 回调 |
| `display` / `area_effect` | `LuaCoreDisplayEntity` | 静态/悬浮 3D 展示体或范围效果标记 |

## 完整 Boss 示例（3D 模型 + 血条 + 阶段技能 + 刷怪蛋 + 群系生成）

```lua
-- luacore/content/ember_golem.lua
luacore.entities.register("my_pack:ember_golem", {
    archetype = "boss",
    name = "<red><bold>余烬傀儡</bold></red>",
    width = 1.1,
    height = 2.5,
    scale = 1.0,
    fire_immune = true,
    persistent = true,
    xp = 120,
    model = "my_pack:entity/ember_golem.bbmodel", -- 自动解析 .bbmodel / .geo.json / .json
    attributes = {
        max_health = 180.0,
        movement_speed = 0.24,
        attack_damage = 11.0,
        armor = 8.0,
        knockback_resistance = 0.85,
        follow_range = 32.0,
    },
    boss_bar = {
        enabled = true,
        title = "<red><bold>余烬傀儡 · 山铜守卫</bold></red>",
        color = "red",          -- pink, blue, red, green, yellow, purple, white
        overlay = "notched_10", -- progress, notched_6, notched_10, notched_12, notched_20
    },
    spawn_egg = {
        enabled = true, -- 自动生成 `my_pack:ember_golem_spawn_egg`！
        primary = "#3D2B2E",
        secondary = "#FF6A00",
    },
    biome_spawns = {
        { biomes = { "#minecraft:is_nether" }, weight = 4, min = 1, max = 1, category = "monster" },
    },
    abilities = {
        {
            id = "ember_volley",
            cooldown = 90,
            windup = 20,
            anim = "roar",
            min_range = 4.0,
            max_range = 24.0,
            sound = "minecraft:entity.blaze.shoot",
            projectile = "my_pack:ember_bolt",
            projectile_speed = 1.5,
            on_cast = function(ctx)
                if ctx.target then
                    ctx.entity:shoot_projectile("my_pack:ember_bolt", 1.7)
                end
            end,
        },
        {
            id = "magma_enrage",
            cooldown = 160,
            windup = 15,
            anim = "roar",
            phase_max_hp = 0.5, -- 仅在二阶段（血量低于 50%）触发！
            range = 16.0,
            sound = "minecraft:entity.ravager.roar",
            on_cast = function(ctx)
                ctx.entity:add_effect("minecraft:speed", 120, 1)
                ctx.entity:add_effect("minecraft:strength", 120, 0)
            end,
        },
    },
    loot = {
        { item = "my_pack:ruby_blade", chance = 1.0, min = 1, max = 1 },
        { item = "my_pack:crystal_berry", chance = 1.0, min = 3, max = 6 },
    },
})
```

## 自定义 3D 追踪投射物与法杖

```lua
luacore.entities.register("my_pack:ember_bolt", {
    archetype = "projectile",
    name = "余烬弹",
    width = 0.45,
    height = 0.45,
    model = "my_pack:entity/ember_bolt.bbmodel",
    projectile = {
        damage = 8.0,
        gravity = 0.01,
        speed = 1.6,
        pierce = 0,
        homing = true,
        homing_strength = 0.14,
        lifespan = 160,
        fire_seconds = 4.0,
        trail_particle = "minecraft:flame",
        hit_sound = "minecraft:entity.blaze.hurt",
    },
    on_hit_entity = function(ctx)
        if ctx.target then ctx.target:set_on_fire(5) end
    end,
})

-- 任何配置了 `projectile = "..."` 的物品右键即可直接发射！
luacore.items.register("my_pack:ember_staff", {
    name = "<gold>余烬权杖</gold>",
    durability = 512,
    projectile = "my_pack:ember_bolt",
})
```

## 混合 AI DSL（预设 + 声明式 Goal + 热重载 Lua Goal）

默认 `ai.preset = true` 会加载该原型的标准 AI；也可以设置 `ai.preset = false` 完全自定义，甚至编写支持 `/luacore reload` 热重载的 **自定义 Lua AI Goal**（`type = "custom"`）：

```lua
ai = {
    preset = false,
    goals = {
        { type = "float", priority = 0 },
        { type = "melee", priority = 2, speed = 1.15 },
        { type = "stroll", priority = 5, speed = 0.9 },
        {
            type = "custom",
            id = "leap_strike",
            priority = 1,
            can_use = function(ctx) return ctx.entity.health < 50 end,
            start = function(ctx) ctx.entity:play_animation("roar", false, 0.15) end,
            tick = function(ctx) end,
            stop = function(ctx) end,
        },
    },
    targets = {
        { type = "hurt_by", priority = 1 },
        { type = "nearest_player", priority = 2, must_see = true },
    },
}
```

内置 `goals`：`float`、`melee`、`ranged_projectile`、`leap`、`panic`、`stroll`、`water_stroll`、`look_at_player`、`random_look`、`tempt`、`breed`、`follow_parent`、`custom`。
内置 `targets`：`hurt_by`、`nearest_player`、`nearest_entity`、`owner_hurt_by`、`owner_hurt`。

## 回调与实体运行时方法

支持热重载的回调：`on_spawn`、`on_tick`、`on_client_tick`、`on_hurt`、`on_death`、`on_attack`、`on_interact`、`on_hit_entity`、`on_hit_block`、`on_ride_tick`、`on_tamed`、`on_drop_loot`、`on_animation_event`。

常用 Lua 方法：
- `entity:play_animation(clipName, loop?, blendSec?)` — 触发平滑混合的 Blockbench 动画
- `entity:shoot_projectile(projectileId, speed?)` — 发射自定义投射物
- `entity:add_effect(effectId, durationTicks?, amplifier?)` — 添加药水效果
- `entity:set_on_fire(seconds)` / `entity:set_velocity(vx, vy, vz)`
- `level:spawn_entity(entityId, x, y, z)` 与游戏内命令 `/luacore summon <entity_id> [pos]`
