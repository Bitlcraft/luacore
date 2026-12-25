# Примеры, схемы модов и витрина

Изучите готовые к использованию примеры скриптов в директории [`examples/`](https://github.com/Bitlcraft/luacore/tree/main/examples) репозитория!

## Встроенный стартовый мод (`examples/starter-pack/`)

Скопируйте папку `examples/starter-pack/` в `./luacore/mods/starter_pack/` (внутри уже лежит готовый манифест `luacore.mod.lua`!), чтобы опробовать:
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

## Скачать пример «рабочего» крупного мода — Sanguis Arcana (`.zip`)

Хотите вживую посмотреть на масштабный мод на **0 строк Java-кода**, полностью написанный на Lua поверх LuaCore? Скачайте готовый архив напрямую с сайта:

- 📦 **[Скачать `sanguis-arcana-example.zip` (~600 КБ)](/luacore/examples/sanguis-arcana-example.zip){target="_blank" download}**

> **Важно (прототип):** «рабочий» здесь в кавычках — это реальный стресс-тест движка (~189 файлов: 58 предметов, 26 блоков, 13 сущностей, 2 жидкости, 4 портала, 5 меню, 2 кастомных измерения, 104 рецепта и книга GuideME). GUI в нём ещё сыроват, встречаются баги самого пака, а 3D-модели черновые — зато это отличный живой референс того, как устроен крупный многофайловый проект на LuaCore!
>
> **Как запустить:** распакуйте архив в корень инстанса Minecraft — мод сразу установится в `luacore/mods/sanguis_arcana/` с готовым манифестом `luacore.mod.lua` и появится в меню **LuaCore Mods**. Поставьте LuaCore `2.0.0-alpha.1+` и запускайте игру!

## Офлайн-ИИ и полный справочник в одном файле (`llms-full.txt`)

Хотите собрать целый модпак или демонстрационный мод с ИИ-ассистентом на основе именно этой вики? Скачайте автогенерируемый однофайловый справочник по ссылке [`/luacore/llms-full.txt`](/luacore/llms-full.txt){target="_blank"}!
