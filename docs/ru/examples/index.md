# Примеры, схемы модов и витрина

Изучите готовые к использованию примеры скриптов в директории [`examples/`](https://github.com/Bitlcraft/luacore/tree/main/examples) репозитория!

## Встроенный стартовый набор (`examples/starter-pack/`)

Скопируйте содержимое `examples/starter-pack/` прямо в вашу папку `./luacore/`, чтобы опробовать:
- `lib/helpers.lua` — переиспользуемый модуль, подключаемый через `require("helpers")` (`register_metal_set`, помощник чата)
- `content/ruby_kit.lua` — меч с Auto-Promotion, кастомная еда, механизм с BlockEntity, энергией FE и серверным тиком, а также GUI `DynamicContainerMenu` без перезапуска
- `content/entities_and_3d.lua` + `assets/my_pack/models/**/*.bbmodel` — полная **3D Blockbench витрина без GeckoLib**: 3D-босс `Ember Golem` (Molang + BossBar + 2 способности + яйцо призыва), 3D-самонаводящийся снаряд `Ember Bolt` и посох `Ember Scepter`, 3D-корона `Crown of Embers`, 3D-анимированный BlockEntity `Arcane Pedestal`, приручаемый `Crystal Wisp`, плита `Orichalcum Slab`, реальная жидкость `Molten Orichalcum`, портал `Ruby Gate` и своя вкладка Creative
- `server_scripts/recipes_and_tags.lua` — форменный, бесформенный, плавильный и кузнечный крафт, удаления, массовые замены и теги по регулярным выражениям
- `server_scripts/loot_worldgen_gameplay.lua` — встроенный движок лута, DSL генерации руд, торги жителей, компост, топливо и команда `/heal`
- `server_scripts/events_and_hud.lua` — постоянные данные `player.data`, стадии прогрессии, события с индексацией по цели, пост-чат бот и синхронизируемый с сервера HUD-оверлей
- `client_scripts/tooltips_and_viewer.lua` — статические и динамические подсказки, кейбинд (`V`), информационные вкладки единого Recipe Viewer и переопределения локализации

## Подборка схем рецептов (`examples/recipe-schemas/popular_mods.lua`)

Готовые декларативные Lua-схемы рецептов для популярных модов:
- **Create** (`create:crushing`, `create:pressing`)
- **Farmer's Delight** (`farmersdelight:cutting`)
- **Mekanism** (`mekanism:enriching`)
- **Powah** (`powah:energizing`)

## Офлайн-ИИ и полный справочник в одном файле (`llms-full.txt`)

Хотите собрать целый модпак или демонстрационный мод с ИИ-ассистентом на основе именно этой вики? Скачайте автогенерируемый однофайловый справочник по ссылке [`/llms-full.txt`](/llms-full.txt)!

## Витрина сообщества

> **Скоро в релизе v1.0:** наш полноценный демонстрационный модпак в `.zip` и галерея скриншотов, собранные напрямую по этой вики, появятся прямо здесь перед релизом на Modrinth и CurseForge!
