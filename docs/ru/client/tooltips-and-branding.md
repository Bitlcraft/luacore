# Подсказки, переопределения локализации, брендинг окна и настройки по умолчанию

## 1. Декларативные подсказки (`luacore.tooltips`)

Объявляйте подсказки из `server_scripts/` или `client_scripts/` с гибкими условиями отображения (`shift`, `ctrl`, `alt`, `advanced`, `creative`, `stages`) — фильтры по `#tag` тоже работают из коробки!

```lua
-- Всегда видимая подсказка
luacore.tooltips.add("minecraft:diamond", {
    "<aqua>Зажмите <yellow>Shift</yellow> для подсказок по крафту.</aqua>",
})

-- Условная подсказка с требованиями
luacore.tooltips.modify("#minecraft:swords", {
    when = { shift = true, stages = { starter = true } },
    add = {
        "<gray>Подходит для рубиновой инфузии!</gray>",
    },
})

-- Очистить, вставить по индексу или удалить строки подсказки
luacore.tooltips.modify("minecraft:stick", {
    clear = true,
    add = { "<gold>Легендарная палка</gold>" },
    -- insert_at = 1, insert = { "<gray>Вставленная строка</gray>" },
    -- remove_line = 2, remove_contains = "текст", remove_exact = "точная строка",
})

-- Динамическая подсказка (вычисляется в Lua при каждом наведении!)
luacore.tooltips.dynamic("my_pack:ruby_blade", function(ctx)
    ctx.add("<gray>Осталось прочности: <gold>" .. tostring(ctx.item.max_damage - ctx.item.damage) .. "</gold></gray>")
    if ctx.shift then
        ctx.add("<red>Поджигает цель на 4 сек!</red>")
    end
end)
```

## 2. Полные переопределения локализации (`luacore.lang`)

В отличие от `ClientEvents.lang` в KubeJS (который не умел переопределять уже переведённые ключи), `luacore.lang` аккуратно переопределяет **как новые, так и существующие** ванильные и модовые ключи локализации:

```lua
-- luacore/client_scripts/lang.lua
luacore.lang.set("en_us", "item.minecraft.stick", "Trusty Wooden Rod")

luacore.lang.set_all("ru_ru", {
    ["item.my_pack.ruby_blade"] = "Рубиновый Клинок Пламени",
    ["block.my_pack.ruby_infuser"] = "Рубиновый Инфузер",
})
```

## 3. Заголовок окна и безопасная иконка (`luacore/config/client.json`)

Отредактируйте `luacore/config/client.json`:

```json
{
  "windowTitle": "Мой эпичный модпак — на базе LuaCore",
  "windowIcon": "packicon.png",
  "applyDefaultOptionsOnce": true
}
```

Поместите `packicon.png` (64×64, 128×128 или 256×256) в `luacore/config/packicon.png`.
- **Безопасная автоконвертация в RGBA:** в отличие от KubeJS (который роняет JVM, если `packicon.png` сохранён в 24-битном RGB), LuaCore автоматически и безопасно преобразует **любую** глубину цвета PNG в 32-битный RGBA!

## 4. Настройки по умолчанию при первом запуске (`luacore/config/defaultoptions.txt`)

Поместите любые стандартные строки из `options.txt` Minecraft в `luacore/config/defaultoptions.txt`:

```text
autoJump:false
advancedItemTooltips:true
maxFps:120
```

LuaCore объединяет эти настройки **один раз при первом запуске** (отслеживается файлом `luacore/local/.defaultoptions_applied`), поэтому будущие обновления модпака никогда не перезапишут личные настройки игроков.
