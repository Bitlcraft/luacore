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
