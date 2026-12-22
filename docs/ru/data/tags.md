# Теги

Изменяйте теги для **любого** реестра Minecraft 1.21.1 или модов внутри `luacore/server_scripts/` (`"server.tags"`).

LuaCore единообразно принимает необязательный префикс `#` как в целевых, так и в исходных аргументах, и автоматически обрабатывает папки тегов в единственном числе из MC 1.21 (`tags/item`, `tags/block`, `tags/fluid`, `tags/entity_type`, `tags/worldgen/biome`).

## Основной API

```lua
luacore.events.on("server.tags", function()
    -- Добавить одну запись или список записей (автоматически создаёт тег, если его нет!)
    luacore.tags.add("item", "c:gems/ruby", "my_pack:ruby")
    luacore.tags.add("item", "#c:stones", { "#forge:stone", "minecraft:deepslate" })

    -- Игровые теги блоков (делаем высокую траву лазаемой!)
    luacore.tags.add("block", "minecraft:climbable", "minecraft:tall_grass")

    -- Удалить конкретные записи или полностью очистить тег
    luacore.tags.remove("item", "minecraft:planks", "minecraft:oak_planks")
    luacore.tags.remove_all("item", "c:ingots/tin")

    -- Встроенный поиск по регулярному выражению (необязательный 4-й аргумент = regex исключения!)
    local added = luacore.tags.add_matching("item", "my_pack:all_non_wood_swords", ".*_sword$", "wooden_sword")
    console.info("Добавлено мечей в тег:", added)
end)
```

::: tip Важно помнить
- Теги применяются к **ID в реестре**, а не к Data Components/NBT конкретных стеков.
- Рецепты крафта всегда проверяют **предметные** теги (`"item"`), даже когда в крафте используются блоки.
:::
