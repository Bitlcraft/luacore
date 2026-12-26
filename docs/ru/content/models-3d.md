# 3D-модели Blockbench и Molang-анимации

LuaCore поставляется со **встроенным 3D-движком Blockbench и компилятором Molang без единой внешней зависимости** — **GeckoLib не нужен**. Движок одинаково работает на **NeoForge и Fabric 1.21.1**, как локально, так и в **Server Plugin Mode** (все `.bbmodel`, `.geo.json`, `.animation.json` и `.json` из `luacore/assets/` автоматически упаковываются и доставляются клиентам при входе и по `/luacore reload`).

## Поддерживаются все 3 формата нативно

1. **Проект Blockbench (`.bbmodel`)** — единый самодостаточный файл с деревом костей (`outliner`), кубами, Box UV и Per-Face UV, трансформациями `display`, ключевыми анимациями, Molang-выражениями, эффектами таймлайна **и встроенными Base64 PNG текстурами** (дополнительные файлы текстур не требуются!).
2. **Геометрия и анимации Bedrock (`.geo.json` + `.animation.json`)** — поддерживается и новый формат 1.12.0+ `minecraft:geometry`, и старый `geometry.*`, а также отдельные `.animation.json`.
3. **Модели Minecraft Java (`.json`)** — стандартные `elements`, `faces`, `rotation` и `display`.

## Автопоиск моделей и инлайн-регистрация из Lua

Кладите файлы в `luacore/assets/<namespace>/models/`:
- `luacore/assets/my_pack/models/entity/ember_golem.bbmodel`
- `luacore/assets/my_pack/models/block/arcane_pedestal.bbmodel`
- `luacore/assets/my_pack/models/item/ruby_crown.bbmodel`

При указании `model = "my_pack:entity/ember_golem"` (с расширением или без) LuaCore автоматически ищет `.bbmodel` → `.geo.json` → `.json`.

### Соответствие Lua-путей и файлов в `assets/`

| Поле в Lua | Пример значения | Итоговый путь в `assets/` |
| :--- | :--- | :--- |
| `model` / `model_3d` / `armor_model` | `"my_pack:entity/golem.bbmodel"` | `assets/my_pack/models/entity/golem.bbmodel` *(префикс `models/` добавляется сам)* |
| `animations` / `animations_3d` | `"my_pack:animations/golem.animation.json"` | `assets/my_pack/animations/golem.animation.json` *(указывайте префикс `animations/`)* |
| `texture` / `emissive_texture` | `"my_pack:item/blade"` или `"my_pack:textures/entity/glow.png"` | `assets/my_pack/textures/...png` *(нормализуется автоматически)* |
| `icon` (`luacore.mod.lua`) | `"icon.png"` | `<корень_мода>/icon.png` |
| `background` (`menus`) / `background_texture` (`screens`) | `"my_pack:textures/gui/almanac.png"` | `assets/my_pack/textures/gui/almanac.png` |

Также модели можно регистрировать **напрямую из Lua**:

```lua
-- Сырой JSON или Base64-строка .bbmodel прямо в виртуальный ресурспак
luacore.models.register_bbmodel("my_pack:entity/mini_drone.bbmodel", base64OrRawJson)

-- Java / Bedrock JSON модель в виде Lua-таблицы
luacore.models.register_json("my_pack:item/custom_wand", {
    parent = "minecraft:item/handheld",
    textures = { layer0 = "my_pack:item/custom_wand" },
})
```

Предметы, блоки и сущности также принимают поле `model_bbmodel_base64 = "..."` прямо в таблице регистрации!

## 3D-модели для всех 5 типов контента

### 1. Сущности и снаряды
```lua
luacore.entities.register("my_pack:ember_golem", {
    archetype = "boss",
    model = "my_pack:entity/ember_golem.bbmodel",
    -- опционально для .geo.json: animations = "my_pack:animations/ember_golem.animation.json",
    -- опционально свечение: emissive_texture = "my_pack:textures/entity/ember_golem_glow.png",
})
```

### 2. Анимированные 3D-блоки и BlockEntities
```lua
luacore.blocks.register("my_pack:arcane_pedestal", {
    name = "<gold>Арканный Пьедестал</gold>",
    opaque = false,
    light = 12,
    model_3d = "my_pack:block/arcane_pedestal.bbmodel",
    boxes = { { 2, 0, 2, 14, 13, 14 } },
    block_entity = { tick_interval = 20, inventory_slots = 1 },
    on_right_click = function(ctx)
        if not ctx.is_client and ctx.be then
            ctx.be:play_animation("activate", 1.0)
        end
    end,
})
```
Блоки с `model_3d` автоматически рендерятся и **в мире** (`DynamicBlockEntityRenderer`), и **в руке / инвентаре / JEI** (`BlockbenchItemRenderer`).

### 3. 3D-предметы в руке
```lua
luacore.items.register("my_pack:runic_relic", {
    name = "<light_purple>Руническая Реликвия</light_purple>",
    model_3d = "my_pack:item/runic_relic.bbmodel",
})
```

### 4. 3D-броня на игроке и мобах
Миксин `HumanoidArmorLayerMixin` рендерит 3D-броню Blockbench прямо на персонажах, автоматически привязывая кости `head`, `body`, `right_arm`, `left_arm`, `right_leg`, `left_leg` (или `armorHead`, `armorBody` и т. д.) к позе модели игрока!
```lua
luacore.items.register("my_pack:ruby_crown", {
    type = "helmet",
    tier = "my_pack:ruby_armor",
    name = "<gold><bold>Корона Углей</bold></gold>",
    model_3d = "my_pack:item/ruby_crown.bbmodel",
    armor_model = "my_pack:item/ruby_crown.bbmodel",
})
```

## Движок анимаций и справочник Molang

### Автоматическая машина состояний
При наличии именованных клипов `AnimationController` сам выбирает и плавно смешивает (`0.15с` cross-fade) анимации по приоритету:

`death` → `hurt` → `attack` → `fly` → `swim` → `sit` → `run` → `walk` → `idle`

- Если стандартные кости (`head`, `left_arm`, `right_arm`, `left_leg`, `right_leg`) не анимированы ключами, для них автоматически работает **процедурный поворот головы и взмах конечностей при ходьбе**.
- Ручной запуск из Lua:
  - `entity:play_animation("roar", { speed = 1.0, loop = false })`
  - `be:play_animation("spin", 1.0)` (или `be:play_animation("spin", { speed = 1.2 })`)

### Интерполяция ключей
Поддерживаются все режимы Blockbench: `linear`, `catmullrom` / `smooth`, `step` и `bezier`.

### Встроенный Molang
В координатах `x`, `y`, `z` ключей работают полные Molang-выражения (тригонометрия в градусах, как в Blockbench/Bedrock):
- **Запросы (`query.*` / `q.*`)**: `anim_time`, `life_time`, `ground_speed`, `modified_distance_moved`, `modified_move_speed`, `anim_speed`, `health`, `max_health`, `hurt_time`, `head_x_rotation`, `head_y_rotation`, `is_moving`, `is_in_water`, `is_on_ground`, `is_sprinting`, `is_sneaking`, `is_riding`, `is_sitting`, `is_swimming`, `is_alive`.
- **Математика (`math.*`)**: `sin`, `cos`, `tan`, `asin`, `acos`, `atan`, `atan2`, `abs`, `sqrt`, `pow`, `exp`, `ln`, `floor`, `ceil`, `round`, `trunc`, `mod`, `min`, `max`, `clamp`, `lerp`, `lerprotate`, `hermite_blend`, `die_roll`, `random`, `pi`.
- **Операторы и переменные**: `+`, `-`, `*`, `/`, `%`, сравнения, `&&`, `||`, `!`, тернарный оператор `cond ? a : b` и многострочные переменные `v.a = math.sin(q.anim_time * 180); return v.a * 15`.

### Эффекты таймлайна (Звуки, Частицы и Lua-события)
Ключи на дорожке `Effects` в Blockbench (или `sound_effects`, `particle_effects`, `timeline` в Bedrock) срабатывают ровно в заданную секунду:
- **Звук**: проигрывает указанный звук в точке сущности (`minecraft:entity.blaze.shoot`).
- **Частица**: спавнит частицу (`minecraft:flame`).
- **Timeline / Script**: вызывает коллбэк `on_animation_event = function(ctx) ... end` с `ctx.event` и `ctx.entity`.
