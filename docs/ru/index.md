---
layout: home

hero:
  name: "LuaCore"
  text: "Полноценный Lua-модлоадер и движок аддонов для Minecraft 1.21.1"
  tagline: "Отдельные .luamod-моды в luacore/mods/ с менеджером в главном меню, универсальный мост к любым Java- и LuaCore-модам, кастомизация экранов, выбор модов мира, авто-докачка по LAN с SHA-256 и Dual-Engine без перезапуска — нативно на NeoForge и Fabric."
  actions:
    - theme: brand
      text: Начать работу
      link: /ru/guide/getting-started
    - theme: alt
      text: Модлоадер и аддоны (v2.0)
      link: /ru/guide/modloader-and-addons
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
    title: Модлоадер, выбор модов мира и авто-докачка по LAN
    details: Кладите папки или `.luamod`/`.zip` в `luacore/mods/` с манифестом `luacore.mod.lua`, проверяйте зависимости, настраивайте моды через авто-GUI, меняйте любые экраны (`luacore.screens`), выбирайте моды при создании мира и докачивайте их по LAN с проверкой SHA-256 и изоляцией.
  - icon: 🔌
    title: Аддоны к ЛЮБЫМ модам + главный config/luacore.toml
    details: Пишите аддоны для Create, Mekanism, Botania, Curios, GuideME и других LuaCore-модов через `luacore.java`, `luacore.registries`, `get_capability`, `get/set_component` и `luacore.api` — а любую интеграцию можно отключить в `config/luacore.toml`.
  - icon: 🔬
    title: Встроенный профайлер и инспектор руки
    details: Измеряйте точное время выполнения каждого Lua-обработчика в миллисекундах через `/luacore profile` и копируйте готовые Lua-литералы и теги прямо из `/luacore hand`.
---

## Быстрый пример

```lua
-- luacore/mods/my_pack/content/ruby_blade.lua
-- Добавьте этот файл в ваш LuaCore-мод при запущенном Minecraft, выполните `/luacore reload` — и предмет сразу у вас в руках!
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
