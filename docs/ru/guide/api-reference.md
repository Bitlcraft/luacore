# Полный точный справочник Lua API, контекстов `ctx` и схемы `.bbmodel`

Эта страница — **авторитетная спецификация 1:1 с Java-мостами LuaCore** (`WorldBridge`, `ItemBridge`, `NbtBridge`, `LuaCoreBlockEntity`, `ContentManager`, `BlockbenchParser`, `ClientSystems`). Каждое имя метода, порядок аргументов, ключ контекста `ctx`, допустимое значение enum и поле `.bbmodel` здесь на 100% точны — ни человеку, ни ИИ-ассистенту больше не нужно заглядывать внутрь `.jar`.

---

## 1. Точные свойства и методы Lua-объектов

> **Синтаксис Lua:** методы вызываются через двоеточие (`player:heal(10)`), свойства — через точку (`player.health`). Индексы слотов `be:get_item(slot)` начинаются с **0** (`0 .. be.slots - 1`).

### `Player` (`ctx.player`, `e.player`)
| Член | Тип / Сигнатура | Описание |
| :--- | :--- | :--- |
| `.name`, `.uuid` | `string` | Ник и UUID игрока |
| `.is_player`, `.is_creative`, `.is_crouching`/`.is_shifting` | `boolean` | Флаги состояния (`is_player == true`) |
| `.x`, `.y`, `.z`, `.pos`, `.level`, `.dimension` | `number / BlockPos / Level / string` | Координаты и измерение |
| `.health`, `.max_health`, `.food_level`, `.xp_level` | `number / integer` | Здоровье, голод, уровень опыта |
| `.main_hand`, `.off_hand` | `ItemStack` | Предметы в руках |
| `.inventory` | `PlayerInventory` | Живой инвентарь (`.size`, `.selected_slot`, `:get_item(i)`, `:set_item(i, spec)`, `:has(spec, n?)`, `:count(spec)`, `:remove(spec, n?)`, `:items()`) |
| `.data` | `CompoundTag` | Постоянные NBT-данные игрока (сохраняются на диск через `SavedData`!) |
| `:tell(msg)` / `:actionbar(msg)` | `nil` | Сообщение в чат / actionbar (полный UTF-8 + MiniMessage) |
| `:give(item_spec)` / `:give_or_drop(spec)` | `boolean` | Выдаёт предмет (`"2x id"`, таблица или `ItemStack`) |
| `:has_item(spec, n?)` / `:count_item(spec)` / `:remove_item(spec, n?)` | `bool / int / int` | Поиск, подсчёт и изъятие предметов/тегов/динамических предметов из инвентаря |
| `:heal(amount?)` / `:set_health(hp)` / `:hurt(amt)` / `:kill()` | `nil` | Управление здоровьем и уроном |
| `:teleport(x, y, z \| pos)` / `:distance_to(ent \| pos \| x,y,z)` | `nil / number` | Телепорт и расстояние до сущности или координат |
| `:set_on_fire(seconds)` / `:clear_effects()` | `nil` | Поджог / снятие эффектов |
| `:add_stage(s)` / `:remove_stage(s)` / `:has_stage(s)` | `boolean` | Встроенные стадии прогрессии |
| `:has_curio(id)` / `:count_curio(id)` / `:get_curios(slot?)` | `bool / int / ItemStack[]` | Запросы к Curios / Trinkets (алиасы `*_trinket(s)`) |
| `:send_data(channel, table)` | `nil` | Двусторонняя отправка NBT-пакета |
| `:hud_set(widget_id, spec)` / `:hud_clear()` | `nil` | Синхронизируемый с сервера HUD (Painter v2) |
| `:open_menu(menu_id, pos?)` | `nil` | Открыть GUI `luacore.menus` без перезапуска |
| `:run_command(cmd)` | `nil` | Выполнить команду от лица игрока (без `/`) |
| `:play_sound(sound_id, vol?, pitch?)` | `nil` | Воспроизвести звук (`vol=1.0`, `pitch=1.0`) |
| `:reload_textures()` | `boolean` | Отправить свежий серверный пак и перезагрузить текстуры |
| `:shoot_projectile(proj_id, speed?)` | `Entity\|nil` | Запустить кастомный 3D-снаряд по взгляду |
| `:add_effect(effect_id, ticks?, amp?)` | `nil` | Наложить `MobEffect` (`ticks=100`, `amp=0`) |
| `:set_velocity(vx, vy, vz)` | `nil` | Задать вектор скорости |

### `Entity` (`ctx.entity`, `ctx.target`, `ctx.attacker`, `e.entity`)
- **Свойства:** `.type` (логический ID, для кастомных мобов возвращает `my_pack:...`), `.uuid`, `.name`, `.x`, `.y`, `.z`, `.pos`, `.level`, `.health`, `.max_health`, `.is_alive`, `.is_player` (`false`), `.is_tamed`, `.owner`, `.data` (NBT на кастомных сущностях), `.get_target` (**свойство**, возвращающее текущую цель моба!).
- **Методы:** `:set_health(hp)`, `:set_custom_name(text)`, `:set_velocity(vx, vy, vz)`, `:add_effect(id, ticks?, amp?)`, `:clear_effects()`, `:set_target(entity|nil)`, `:play_animation(clip, speed_or_opts?)`, `:stop_animation()`, `:shoot_projectile(proj_id, speed?)`, `:set_on_fire(sec)`, `:heal(amt)`, `:hurt(amt)`, `:kill()`, `:teleport(x, y, z)`, `:distance_to(ent|pos|x,y,z)`, `:play_sound(id, vol?, pitch?)`, `:has_curio(id)`, `:count_curio(id)`, `:get_curios(slot?)`.

### `Level` (`ctx.level`, `e.level`), `Server` (`e.server`), `BlockPos`, `Block`, `BlockEntity` (`ctx.be`)
- **`Level`**: `.dimension`, `.is_client`, `.day_time`, `.game_time`, `.is_raining`, `.is_thundering`, `.data` (персистентный `SavedData`), `:get_block(pos | x,y,z)`, `:set_block(pos,id | x,y,z,id)`, **`:place_structure(id, pos|x,y,z, opts?)`** (алиас `:place_template`), `:explode(x,y,z, radius?, fire?)`, `:spawn_entity(entity_id, x,y,z)`, `:spawn_projectile(proj_id, x,y,z, vx?,vy?,vz?, speed?)`, `:play_sound(id, x,y,z, vol?, pitch?)`, **`:get_capability(pos|x,y,z, kind, side?)`**, `:get_block_entity(pos|x,y,z)`, `:java_object()`.
- **`Server`**: `.tick_count`, `.data` (`SavedData`), **`.players` / `:players()`** (работают оба стиля!), `:tell_all(msg)`, `:run_command(cmd)`, **`:schedule_ticks(ticks, fn)`**, `:reload_client_textures(player?)`.
- **`BlockPos`**: `.x`, `.y`, `.z`, `:above(n?)`, `:below(n?)`, `:offset(dx, dy, dz)`.
- **`Block`**: `.id`, `.pos`, `.x`, `.y`, `.z`, `.is_air`, `:set(block_id)`, `:get_capability(kind, side?)`, `:get_block_entity()`.
- **`BlockEntity`**: `.id`, `.data`, `.energy`, `.energy_capacity`, `.fluid_id`, `.fluid_amount`, `.fluid_capacity`, `.slots`, `:generate_energy(amt)` / `:add_energy(amt)`, `:set_energy(amt)`, `:receive_energy(amt)`, `:extract_energy(amt)`, `:push_energy(max?)`, `:fill_fluid(id, mb)`, `:drain_fluid(mb)`, `:set_fluid(id, mb)`, `:get_item(slot0)`, `:set_item(slot0, spec)`, `:insert_item(spec)`, `:extract_item(slot0, count?)`, `:play_animation(clip, speed_or_opts?)`, `:stop_animation()`, `:mark_dirty()`.

### Обёртки Capabilities (`level:get_capability` / `block:get_capability`)
Допустимые стороны `side`: `"up"`/`"top"`, `"down"`/`"bottom"`, `"north"`, `"south"`, `"east"`, `"west"` или `nil`.
- **`"energy"` / `"fe"` / `"neoforge:energy"`**: `:get_stored()`, `:get_capacity()`, `:can_receive()`, `:can_extract()`, `:insert(amt, sim?)`, `:extract(amt, sim?)`.
- **`"fluid"` / `"fluids"` / `"neoforge:fluid_handler"`**: `:get_tanks()`, `:get_capacity(tank0?)`, `:get_fluid(tank0?) -> { id, amount, is_empty }`, `:fill(fluid_id, mb, sim?)`, `:drain(mb, sim?) -> { id, amount, is_empty }`.
- **`"item"` / `"items"` / `"neoforge:item_handler"`**: `:get_slots()`, `:get_stack(slot0)`, `:insert(slot0, item_spec, sim?) -> remainder`, `:extract(slot0, amt?, sim?) -> taken`.
- **Сторонний `BlockCapability` ID**: возвращает Java-прокси через `luacore.java` (или `nil`).

### `ItemStack` (`item`), `CompoundTag` (`.data`) и пространства имён v2.0
- **`ItemStack`**: `.id` (логический ID даже для Dynamic Carrier), `.raw_id`, `.mod`, `.count` (R/W), `.max_stack_size`, `.damage` (R/W), `.max_damage`, `.is_empty`, `.is_dynamic`, `.display_name`, `.tags`, `.data`, `:has_tag(tag)`, `:with_count(n)`, `:shrink(n?)`, `:grow(n?)`, `:copy()`, `:with_name(text)`, `:with_lore(lines)`, `:set_data(tbl)`, `:has_enchantment(id)`, `:to_lua_spec()`, **`:get_component(id)`**, **`:set_component(id, val)`**, **`:remove_component(id)`**, **`:has_component(id)`**, **`:list_components()`**.
- **`CompoundTag`**: прямой доступ `obj.data.k = v`, `:has(k)`, `:remove(k)`, `:keys()`, `:size()`, `:is_empty()`, `:copy()`, `:to_table()`, `:to_snbt()`. Конструкторы типов: `luacore.nbt.byte/short/int/long/float/double/byte_array/int_array/long_array/uuid`.
- **Пространства имён модлоадера v2.0:** `luacore.mods` (`.is_loaded`, `.version`, `.get`, `.list`, `.current`), `luacore.config` (`.get`, `.set`, `.all`), `luacore.api` (`.export`, `.get`, `.has`, `.list`), `luacore.registries` (`.list`, `.keys`, `.contains`, `.get`), `luacore.java` (`.load_class`, `.wrap`, `.proxy`, `.array`, `.is_instance`, `.type_of`, `.to_lua`), `luacore.sounds.register`, `luacore.screens` (`.on_init`, `.on_render`, `.set_title_branding`, `.register`, `.open`, `.close`), `luacore.client` (`.toast`, `.open_mods_screen`).

---

## 2. Точные поля `ctx` для всех коллбэков

| Коллбэк | Точные ключи таблицы `ctx` | Возвращаемое значение |
| :--- | :--- | :--- |
| Предмет `on_use` | `{ level, player, item, hand, is_client }` | `true` — обработано / запуск `use_duration` |
| Предмет `on_finish_using` | `{ level, entity, item }` | Опционально: предмет-замена |
| Предмет `on_release_using` | `{ level, entity, item, charge_ticks, power }` | Игнорируется |
| Предмет `on_eat` | `{ level, entity, item }` | Игнорируется |
| Предмет `on_hurt_enemy` | `{ item, target, attacker, level }` | Игнорируется |
| Предмет `on_mine_block` | `{ item, level, block, entity }` | Игнорируется |
| Curio `on_tick` / `on_equip` / `on_unequip` | `{ entity, player?, item, slot, index, level, is_client }` | Игнорируется |
| Curio `can_equip` / `can_unequip` | `{ entity, player?, item, slot, index, level, is_client }` | `false` запрещает действие |
| Блок `on_right_click` | `{ level, pos, block, player, is_client, be? }` | Игнорируется (если нет `block_entity.menu`) |
| Блок `on_server_tick` / `on_client_tick` | `{ level, pos, block, be, tick }` | Игнорируется |
| Блок `on_step_on` / `on_random_tick` | `{ level, pos, entity }` / `{ level, pos, block }` | Игнорируется |
| Блок `on_neighbor_change` | `{ level, pos, neighbor_pos, powered, be? }` | Для `detector`: задавайте `ctx.be.data.redstone_power = 0..15` |
| Меню `on_open` / `on_close` | `{ menu_id, player, pos, be? }` | Игнорируется |
| Меню `on_slot_changed` / `on_button` | `{ menu_id, slot, item, player, pos, be? }` / `{ menu_id, button_id, player, pos, be? }` | Игнорируется |
| Сущность `on_spawn`/`on_tick`/`on_death`/`on_hurt`/`on_attack` | `{ entity, level, is_client, killer?, amount?, damage_type?, attacker?, target? }` | `on_hurt` с `return true` отменяет урон |
| Снаряд `on_hit_entity` / `on_hit_block` | `{ entity, projectile, target, shooter?, level }` / `{ entity, projectile, pos, block, shooter?, level }` | Игнорируется |
| Способность босса `on_windup` / `on_cast` | `{ entity, target?, level, ability }` | Игнорируется |
| Портал `before_teleport` / `after_teleport` | `{ portal, entity, from_dimension, to_dimension, cancel() }` | `before_teleport` с `return false` или `ctx:cancel()` отменяет телепорт |
| Динамический тултип `tooltips.dynamic` | `{ item, player?, shift, ctrl, alt, advanced, lines, add(line), clear() }` | Принимает единую таблицу `ctx` (только главный клиентский поток) |
| Нативное событие `luacore.native.on` (NeoForge) | `{ class_name, is_cancellable, is_canceled(), cancel(), get(method), player?, entity?, level?, pos?, item?, raw }` | `return false` или `ev:cancel()` отменяет `ICancellableEvent`, автоотписка при reload |
| Кейбинд `on_press` | `{ key, player }` | Игнорируется |

---

## 3. Точная JSON-схема `.bbmodel` для `BlockbenchParser`

Парсер `BlockbenchParser.parseBbmodel(...)` читает ровно следующую структуру (единицы: **16 пикселей = 1 блок**, встроенная текстура в `textures[0].source` в Base64 PNG):

```json
{
  "meta": { "format_version": "4.10", "model_format": "free", "box_uv": true },
  "name": "my_model",
  "resolution": { "width": 64, "height": 64 },
  "textures": [
    { "id": "0", "name": "tex.png", "width": 64, "height": 64, "uv_width": 64, "uv_height": 64, "source": "data:image/png;base64,iVBORw0KGgo..." }
  ],
  "elements": [
    {
      "uuid": "cube-1", "name": "torso", "type": "cube",
      "from": [-6, 12, -4], "to": [6, 26, 4], "origin": [0, 19, 0], "rotation": [0, 0, 0],
      "inflate": 0, "mirror_uv": false, "box_uv": true, "uv_offset": [0, 16]
    }
  ],
  "outliner": [
    { "name": "body", "origin": [0, 12, 0], "rotation": [0, 0, 0], "children": ["cube-1"] }
  ],
  "animations": [
    {
      "name": "idle", "loop": "loop", "length": 2.0,
      "animators": {
        "body": {
          "name": "body", "type": "bone",
          "keyframes": [
            { "time": 0.0, "channel": "position", "interpolation": "linear", "data_points": [{ "x": "0", "y": "math.sin(q.anim_time * 180) * 0.6", "z": "0" }] }
          ]
        },
        "effects": {
          "name": "effects", "type": "effect",
          "keyframes": [
            { "time": 0.25, "channel": "sound", "data_points": [{ "effect": "minecraft:entity.blaze.shoot" }] },
            { "time": 0.35, "channel": "particle", "data_points": [{ "effect": "minecraft:flame", "locator": "body" }] },
            { "time": 0.50, "channel": "timeline", "data_points": [{ "script": "impact" }] }
          ]
        }
      }
    }
  ],
  "display": {
    "gui": { "rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.625, 0.625, 0.625] }
  }
}
```

- Для Per-Face UV задайте `"box_uv": false` и `"faces": { "north": { "uv": [u0, v0, u1, v1], "rotation": 0, "texture": 0 }, ... }` (`"texture": null` скрывает грань).
- `loop`: `"loop"` | `"hold"` (`"hold_on_last_frame"`) | `"once"`.
- `channel`: `"position"` | `"rotation"` | `"scale"`; `interpolation`: `"linear"` | `"smooth"` (`"catmullrom"`) | `"step"` | `"bezier"`.
