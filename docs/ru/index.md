---
layout: home

hero:
  name: "LuaCore"
  text: "Скриптинг нового поколения на Lua для Minecraft 1.21.1"
  tagline: "Прототипирование предметов, блоков и GUI без перезапуска игры, нативная поддержка NeoForge + Fabric, встроенное автодополнение LuaLS, декларативные схемы рецептов, лут, генерация мира и HUD-оверлеи — всё на чистом и безопасном Lua."
  actions:
    - theme: brand
      text: Начать работу
      link: /ru/guide/getting-started
    - theme: alt
      text: Dual-Engine без перезапуска
      link: /ru/content/dual-engine
    - theme: alt
      text: Пример мода (.zip)
      link: /ru/examples/
    - theme: alt
      text: Репозиторий GitHub
      link: https://github.com/Bitlcraft/luacore

features:
  - icon: ⚡
    title: Горячее прототипирование без перезапуска (Dual-Engine)
    details: Добавляйте совершенно новые предметы, инструменты, еду, блоки и интерактивные GUI-контейнеры прямо во время работы Minecraft и выполняйте `/luacore reload` — они сразу появятся через носители Data Components, а при следующем запуске автоматически перейдут в 100% нативные записи реестра.
  - icon: 🧩
    title: Нативный NeoForge + Fabric (MC 1.21.1)
    details: Спроектирован нативно для NeoForge 21.1 и Fabric 1.21.1 — на NeoForge вообще не требуются сторонние моды-библиотеки.
  - icon: 🧠
    title: Встроенное автодополнение LuaLS и офлайн-документация
    details: Выполните `/luacore dump` для автоматической генерации разбитых на части `---@meta`-стабов и `.luarc.json` для VS Code, Neovim, Zed и IntelliJ — а также `/luacore docs` для создания однофайлового офлайн-справочника вашей сборки в HTML.
  - icon: 📦
    title: Всё в одном для создателей модпаков
    details: Рецепты + декларативные схемы на Lua/JSON, теги, встроенный движок лута уровня LootJS, живой DSL генерации мира, торговля с жителями, зельеварение, компост, топливо, стадии прогрессии, BlockEntity (FE/жидкости/инвентарь), HUD/Painter v2 и единый API для JEI/REI/EMI.
  - icon: 🛡️
    title: Безопасный и идиоматичный pure-Java Lua (Cobalt)
    details: Работает на базе VM Cobalt от SquidDev с вотчдогом по числу инструкций и таймауту (защита сервера от бесконечных циклов), изолированным `require()`, детерминированным порядком загрузки на всех ОС и безопасными событиями с `pcall`.
  - icon: 🔬
    title: Встроенный профайлер и инспектор руки
    details: Измеряйте точное время выполнения каждого Lua-обработчика в миллисекундах через `/luacore profile` и копируйте готовые Lua-литералы и теги прямо из `/luacore hand`.
---

## Быстрый пример

```lua
-- luacore/content/ruby_blade.lua
-- Добавьте этот файл при запущенном Minecraft, выполните `/luacore reload` — и предмет сразу у вас в руках!
luacore.items.register("my_pack:ruby_blade", {
    type = "sword",
    name = "<red><bold>Рубиновый огненный клинок</bold></red>",
    durability = 2048,
    rarity = "epic",
    glow = true,
    on_hurt_enemy = function(ctx)
        ctx.target:set_on_fire(5)
    end,
    on_use = function(ctx)
        if not ctx.is_client then
            ctx.player:heal(4)
        end
        return true
    end,
})
```
