# Кастомные сущности, боссы, снаряды и Hybrid AI

В LuaCore встроен полноценный **Dual-Engine движок сущностей** (`luacore.entities.register`), который одинаково работает на **NeoForge и Fabric 1.21.1** — как нативно при старте, так и **без перезапуска / в Server Plugin Mode** через предзарегистрированные динамические носители (`luacore:dynamic_monster`, `luacore:dynamic_boss`, `luacore:dynamic_animal`, `luacore:dynamic_projectile`, `luacore:dynamic_vehicle`, `luacore:dynamic_display` и др.).

Каждая сущность нативно поддерживает [3D-модели Blockbench `.bbmodel` / `.geo.json` и ключевые Molang-анимации](/ru/content/models-3d) **без внешних зависимостей (GeckoLib не нужен)**.

## Поддерживаемые архетипы (11)

Поле `archetype` (или `type`) задаёт базовое поведение сущности:

| Архетип | Базовый класс | Встроенные возможности |
| :--- | :--- | :--- |
| `monster` | `LuaCoreMobEntity` | Враждебный ближний/дальний бой, охота на игроков |
| `boss` | `LuaCoreMobEntity` | Встроенный `ServerBossEvent` BossBar, фазовые способности по HP |
| `animal` | `LuaCoreAnimalEntity` | Размножение, приманивание, бегство при ударе, следование за родителем |
| `tamable` | `LuaCoreAnimalEntity` | Приручение ПКМ, команда «сидеть», следование и защита владельца, лечение |
| `passive` | `LuaCoreMobEntity` | Мирный блуждающий моб |
| `npc` / `merchant` | `LuaCoreMobEntity` | Интерактивный интерфейс торговли (`trades = { ... }`) |
| `flying` | `LuaCoreMobEntity` | Полёт (`FlyingMoveControl`), воздушная навигация, нет урона от падения |
| `aquatic` | `LuaCoreMobEntity` | Подводная навигация (`WaterBoundPathNavigation`), дыхание под водой |
| `projectile` | `LuaCoreProjectileEntity` | Гравитация, самонаведение (`homing`), пробитие, поджог, взрыв, шлейф частиц |
| `vehicle` | `LuaCoreVehicleEntity` | Многоместный транспорт с WASD-управлением, полётом/плаванием и `on_ride_tick` |
| `display` / `area_effect` | `LuaCoreDisplayEntity` | Статичная/парящая 3D-декорация или зона эффекта |

## Полный пример босса (3D-модель + BossBar + способности + яйцо призыва + спавн)

```lua
-- luacore/content/ember_golem.lua
luacore.entities.register("my_pack:ember_golem", {
    archetype = "boss",
    name = "<red><bold>Ember Golem</bold></red>",
    width = 1.1,
    height = 2.5,
    scale = 1.0,
    fire_immune = true,
    persistent = true,
    xp = 120,
    model = "my_pack:entity/ember_golem.bbmodel", -- автопоиск .bbmodel / .geo.json / .json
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
        title = "<red><bold>Ember Golem, Страж Орихалка</bold></red>",
        color = "red",          -- pink, blue, red, green, yellow, purple, white
        overlay = "notched_10", -- progress, notched_6, notched_10, notched_12, notched_20
        darken_screen = false,
        create_fog = false,
    },
    spawn_egg = {
        enabled = true, -- автоматически создаёт `my_pack:ember_golem_spawn_egg`!
        primary = "#3D2B2E",
        secondary = "#FF6A00",
    },
    biome_spawns = {
        { biomes = { "#minecraft:is_nether" }, weight = 4, min = 1, max = 1, category = "monster" },
    },
    abilities = {
        {
            id = "ember_volley",
            cooldown = 90,          -- перезарядка в тиках
            windup = 20,            -- замах/телеграф перед кастом
            anim = "roar",          -- проигрывает Blockbench-анимацию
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
            phase_max_hp = 0.5, -- Срабатывает только во 2-й фазе (ниже 50% HP)!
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

## Кастомный 3D-снаряд с самонаведением и посох

```lua
luacore.entities.register("my_pack:ember_bolt", {
    archetype = "projectile",
    name = "Огненный снаряд",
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
        explosion_radius = 0.0,
        explosion_fire = false,
        no_clip = false,
        trail_particle = "minecraft:flame",
        hit_sound = "minecraft:entity.blaze.hurt",
    },
    on_hit_entity = function(ctx)
        if ctx.target then ctx.target:set_on_fire(5) end
    end,
    on_hit_block = function(ctx)
        -- ctx.pos, ctx.level, ctx.entity
    end,
})

-- Любой предмет с полем `projectile = "..."` сам запускает снаряд на ПКМ!
luacore.items.register("my_pack:ember_staff", {
    name = "<gold>Скипетр Углей</gold>",
    durability = 512,
    projectile = "my_pack:ember_bolt",
})
```

## Hybrid AI DSL (пресеты + декларативные цели + кастомные Lua-цели)

По умолчанию (`ai.preset = true`) архетип получает готовый набор целей. Вы можете добавить свои цели поверх или полностью отключить пресет (`ai.preset = false`) и описать **горячо-перезагружаемые Lua-цели** (`type = "custom"`):

```lua
ai = {
    preset = false,
    goals = {
        { type = "float", priority = 0 },
        { type = "melee", priority = 2, speed = 1.15 },
        { type = "stroll", priority = 5, speed = 0.9 },
        { type = "look_at_player", priority = 6, range = 10.0 },
        { type = "random_look", priority = 7 },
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
        { type = "nearest_entity", priority = 3, entity = "minecraft:iron_golem" },
    },
}
```

Встроенные `goals`: `float`, `melee`, `ranged_projectile`, `leap`, `panic`, `stroll`, `water_stroll`, `look_at_player`, `random_look`, `tempt`, `breed`, `follow_parent`, `custom`.
Встроенные `targets`: `hurt_by`, `nearest_player`, `nearest_entity`, `owner_hurt_by`, `owner_hurt`.

## Приручаемые питомцы, NPC-торговцы и транспорт

```lua
-- Приручаемый компаньон
luacore.entities.register("my_pack:crystal_wisp", {
    archetype = "tamable",
    name = "<aqua>Кристальный Огонёк</aqua>",
    model = "my_pack:entity/ember_bolt.bbmodel",
    spawn_egg = { enabled = true, primary = "#00D2FF", secondary = "#A8F0FF" },
    tamable = {
        tame_items = { "my_pack:crystal_berry" },
        breed_items = { "my_pack:crystal_berry" },
        heal_items = { "my_pack:crystal_berry" },
        heal_amount = 8.0,
    },
})

-- NPC-торговец с GUI торговли
luacore.entities.register("my_pack:ruby_smith", {
    archetype = "npc",
    name = "<gold>Рубиновый Кузнец</gold>",
    trades = {
        { cost = "12x minecraft:emerald", result = "my_pack:ruby_blade", max_uses = 8, xp = 10 },
        { cost = "4x minecraft:diamond", cost_b = "4x my_pack:orichalcum_ingot", result = "my_pack:ruby_crown", max_uses = 3, xp = 25 }, -- `cost_b` и `cost2` — взаимозаменяемые алиасы!
    },
})

-- Летающий транспорт
luacore.entities.register("my_pack:sky_skiff", {
    archetype = "vehicle",
    name = "Небесный Скиф",
    width = 1.6, height = 1.1,
    vehicle = {
        seats = 2,
        speed = 0.45,
        can_fly = true,
        can_swim = true,
        step_height = 1.1,
    },
    on_ride_tick = function(ctx)
        -- ctx.entity, ctx.driver
    end,
})
```

## Коллбэки и методы сущностей

Все коллбэки горячо обновляются по `/luacore reload`:
`on_spawn`, `on_tick`, `on_client_tick`, `on_hurt`, `on_death`, `on_attack`, `on_interact`, `on_hit_entity`, `on_hit_block`, `on_ride_tick`, `on_tamed`, `on_drop_loot`, `on_animation_event`.

Методы `entity` в Lua:
- `entity:play_animation(clipName, speed_or_opts?)` — запустить Blockbench-анимацию (`speed` или `{ speed = 1.0, loop = false }`)
- `entity:stop_animation()` — вернуть управление автоматической машине состояний
- `entity:shoot_projectile(projectileId, speed?)` — выпустить кастомный снаряд LuaCore
- `entity:add_effect(effectId, durationTicks?, amplifier?)` — наложить любой `MobEffect`
- `entity:set_on_fire(seconds)` — поджечь сущность
- `entity:set_velocity(vx, vy, vz)` — задать вектор скорости
- `level:spawn_entity(entityId, x, y, z)` — спавнит и ванильных, и кастомных Dual-Engine сущностей
- Команда в игре: `/luacore summon <entity_id> [pos]`
