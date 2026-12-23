# Curios API (NeoForge) и Trinkets (Fabric) — 3D-аксессуары

LuaCore нативно интегрируется с **Curios API (NeoForge 1.21.1)** и **Trinkets (Fabric 1.21.1)** **без жёсткой зависимости** — если эти моды не установлены, игра работает без ошибок. Вы пишете **один** Lua-скрипт, и он работает одинаково на обоих загрузчиках, **включая динамические предметы без перезапуска в Server Plugin Mode**!

## 1. Регистрация 3D-аксессуара Curio / Trinket

Добавьте секцию `curio = { ... }` (или алиас `trinket = { ... }`) прямо внутри `luacore.items.register(...)`:

```lua
-- Создать свой или расширить существующий слот Curios / Trinkets (с авто-переводом и inline-иконкой!)
luacore.curios.register_slot("artifact", {
    name = "Артефакт",             -- автогенерация `curios.identifier.artifact` и ключа Trinkets!
    size = 2,
    order = 100,
    group = "chest",               -- группа Trinkets на Fabric
    -- icon = "my_pack:slot/empty_artifact_slot", -- ИЛИ inline `icon_base64` / `icon_pixels`!
    entities = { "minecraft:player" },
})
luacore.curios.register_slot("necklace", { size = 1 })

luacore.items.register("my_pack:ember_amulet", {
    type = "basic",
    name = "<gold><bold>Амулет Ядра Углей</bold></gold>",
    rarity = "epic",
    glow = true,
    fire_resistant = true,
    model_3d = "my_pack:entity/ember_bolt.bbmodel", -- рендерится и в руке, и на груди игрока!
    curio = {
        slot = "necklace",              -- один слот или `slots = { "necklace", "charm" }`
        equip_from_use = true,          -- надевается по ПКМ прямо из руки
        tick_interval = 60,             -- частота вызова `on_tick` в тиках
        drop_rule = "keep",             -- "default", "keep", "destroy", "always_drop"
        makes_piglins_neutral = true,   -- пиглины не атакуют
        walk_on_powdered_snow = false,
        ender_mask = false,
        fortune = 1,                    -- бонус Удачи
        looting = 0,                    -- бонус Добычи

        -- Атрибуты работают ТОЛЬКО пока предмет надет в слоте:
        attributes = {
            { attribute = "minecraft:generic.max_health", amount = 6.0, operation = "add_value" },
        },

        -- Дополнительные слоты Curios (NeoForge):
        -- extra_slots = { ring = 1 },

        -- Нативный 3D-рендер Blockbench прямо на игроке (без GeckoLib!):
        render_3d = true,
        -- model = "my_pack:item/custom_amulet.bbmodel", -- опционально (иначе берётся item `model_3d`)
        attach_bone = "body",           -- "auto", "head", "body", "right_arm", "left_arm", "right_leg", "left_leg"
        offset = { 0.0, 0.22, -0.22 },
        rotation = { 0.0, 0.0, 0.0 },
        scale = 0.42,

        -- Все коллбэки горячо перезагружаются по `/luacore reload`!
        on_equip = function(ctx)
            if not ctx.is_client and ctx.player then
                ctx.player:actionbar("<gold>Амулет Углей активирован!</gold>")
            end
        end,
        on_unequip = function(ctx) end,
        on_tick = function(ctx)
            if not ctx.is_client and ctx.entity then
                ctx.entity:add_effect("minecraft:fire_resistance", 100, 0)
            end
        end,
        can_equip = function(ctx) return true end,
        can_unequip = function(ctx) return true end,
    },
})
```

## 2. Автоматические теги, датапаки и Zero-Restart Dynamic Carriers

Вам **не нужно** вручную писать JSON-файлы слотов Curios или Trinkets:
- Для **нативных предметов** LuaCore сам добавляет теги `#curios:<slot>` и `#trinkets:<group>/<slot>` и генерирует датапаки слотов (`data/luacore/curios/...` и `data/trinkets/...`).
- Для **динамических предметов без перезапуска** (Server Plugin Mode) LuaCore регистрирует собственный предикат `luacore:dynamic_curio` в `CuriosApi` и `TrinketsApi` — предмет можно сразу надеть в нужный слот без рестарта, а обычные динамические предметы в слот не пустятся.

## 3. Автоматическое соответствие слотов Curios ↔ Trinkets

| Слот Curios | Слот Fabric Trinkets | Кость по умолчанию (`attach_bone`) |
| :--- | :--- | :--- |
| `"ring"` | `"hand/ring"` (и `"offhand/ring"`) | `"right_arm"` |
| `"bracelet"` | `"offhand/ring"` | `"left_arm"` |
| `"hands"` / `"glove"` | `"hand/glove"` | `"right_arm"` |
| `"head"` / `"hat"` / `"face"` | `"head/hat"` / `"head/face"` | `"head"` |
| `"necklace"` / `"charm"` | `"chest/necklace"` | `"body"` |
| `"back"` / `"cape"` / `"wings"` | `"chest/cape"` (и `"chest/back"`) | `"body"` |
| `"belt"` | `"legs/belt"` | `"body"` |
| `"feet"` / `"shoes"` | `"feet/shoes"` | `"right_leg"` |

## 4. Проверка надетых аксессуаров в Lua

Работает на `player` и любой живой `entity`:
```lua
if player:has_curio("my_pack:ember_amulet") then
    local count = player:count_curio("my_pack:ember_amulet")
    local equipped = player:get_curios("necklace") -- без аргумента вернёт ВСЕ надетые аксессуары
end
-- Алиасы: player:has_trinket(...), player:count_trinket(...), player:get_trinkets(slot?)
```
