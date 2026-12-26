# DSL генерации мира (MC 1.21.1)

В отличие от KubeJS (который отказался от скриптовой генерации мира в 1.20.1 и отключил её в 7.0), **LuaCore компилирует чистый Lua DSL генерации мира напрямую в стандартные JSON виртуального датапака MC 1.21.1** (`ConfiguredFeature`, `PlacedFeature`, а также `BiomeModifier` в NeoForge и `BiomeModifications` в Fabric).

## Добавление пользовательских руд (`luacore.worldgen.add_ore`)

```lua
luacore.worldgen.add_ore("my_pack:ruby_ore", {
    block = "my_pack:ruby_ore",
    deepslate_block = "my_pack:deepslate_ruby_ore", -- опциональный автоматический вариант для глубинного сланца!
    replace = "#minecraft:stone_ore_replaceables",
    biomes = { "#minecraft:is_overworld" },
    vein_size = 8,
    count = 6,                  -- количество жил на чанк
    min_y = -48,
    max_y = 32,
    distribution = "triangle",  -- "triangle" (трапеция) или "uniform" (равномерно)
    discard_chance_on_air = 0.0,
    step = "underground_ores",
})
```

### Пример с несколькими целями (Незер / Энд / кастомные заменяемые блоки)

```lua
luacore.worldgen.add_ore("my_pack:nether_orichalcum", {
    targets = {
        { match = "minecraft:netherrack", block = "my_pack:orichalcum_block" },
        { match = "minecraft:blackstone", block = "my_pack:orichalcum_block" },
    },
    biomes = { "#minecraft:is_nether" },
    vein_size = 5,
    count = 4,
    min_y = 10,
    max_y = 110,
    distribution = "uniform",
    step = "underground_decoration",
})
```

## Отключение или удаление существующих структур и руд (Features)

```lua
-- Аккуратно отключить любую ванильную или модовую configured feature через виртуальное переопределение no_op
luacore.worldgen.disable_feature("minecraft:ore_iron")

-- Или удалить конкретные placed features из выбранных биомов
luacore.worldgen.remove_features({
    biomes = { "#minecraft:is_overworld" },
    features = { "minecraft:ore_coal_upper", "minecraft:ore_coal_lower" },
    step = "underground_ores",
})
```

> **Безопасность нескольких `#tag` (`1.0.0-beta.1`+):** передача нескольких тегов биомов (например `biomes = { "#my_pack:crimson", "#my_pack:ossuary" }`) автоматически разбивает NeoForge `biome_modifier` и создаёт составные теги биомов для структур — краш `HolderSet` полностью исключён!

## Нативный DSL структур (`luacore.structures.register` и `level:place_structure`)

LuaCore поддерживает **оба** формата: внешние `.nbt`-шаблоны (`luacore/data/<ns>/structure/<path>.nbt`) **и** inline ASCII-слои прямо в Lua (движок сам компилирует их в настоящий сжатый `.nbt` `StructureTemplate` внутри виртуального датапака!).

### 1. Inline ASCII-структура (без `.nbt`-файлов!)

> **Правила осей и вызова:**
> - Вызывайте `luacore.structures.register(...)` (или `luacore.worldgen.add_structure(...)`) либо на **верхнем уровне `server_scripts/*.lua`**, либо внутри `luacore.events.on("server.generate_data", ...)` — оба варианта работают одинаково.
> - **Порядок осей:** `layers[y][z][x]` (снизу вверх `y = 0..H-1`, строки `z`, символы `x`). Символы вне `palette` (например `"."` и `" "`) пропускаются; задайте `include_air = true`, чтобы вырезать ими воздух.
> - **`start_height` и `heightmap`:** `start_height` — целое число (`absolute` смещение по Y; при `heightmap = "none"` — точная координата Y, например `-20`). `salt` — опциональное целое число; `biomes` поддерживает смешанные ID и `#теги`.

```lua
-- Алиас `luacore.worldgen.add_structure(...)` работает точно так же!
luacore.structures.register("my_pack:blood_altar", {
    biomes = { "#minecraft:is_overworld", "minecraft:dark_forest" }, -- уберите `biomes` (или `worldgen = false`), если структура нужна только для ручного спавна
    step = "surface_structures",
    terrain_adaptation = "beard_thin", -- none, beard_thin, beard_box, bury, encapsulate
    projection = "rigid",              -- rigid, terrain_matching
    heightmap = "WORLD_SURFACE_WG",    -- или "none" для точного Y в `start_height`
    start_height = 0,
    include_air = false,
    spacing = 24,
    separation = 8,
    salt = 4192837,
    layers = {
        { "#####", "#SSS#", "#SGS#", "#SSS#", "#####" }, -- слой Y=0
        { "P...P", ".....", "..A..", ".....", "P...P" }, -- слой Y=1
    },
    palette = {
        ["#"] = "minecraft:deepslate_bricks",
        ["S"] = "minecraft:polished_deepslate",
        ["G"] = "minecraft:gold_block",
        ["P"] = "minecraft:deepslate_brick_wall",
        ["A"] = "minecraft:oak_stairs[facing=north,half=bottom]", -- поддерживаются свойства BlockState!
    },
})
```

### 2. Внешний `.nbt`-шаблон и динамический спавн (`level:place_structure`)

```lua
-- Положите файл в luacore/data/my_pack/structure/my_temple.nbt:
luacore.structures.register("my_pack:blood_temple", {
    template = "my_pack:my_temple",
    biomes = { "#minecraft:is_overworld" },
    spacing = 32,
    separation = 12,
})

-- Спавн из Lua в любой точке мира (ритуалы, босс-арены, команды):
level:place_structure("my_pack:blood_altar", player.pos, {
    rotation = 90,        -- 0, 90, 180, 270
    mirror = "none",      -- "none", "left_right", "front_back"
    centered = true,
    ignore_entities = false,
})
```
