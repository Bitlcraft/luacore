# Встроенные команды и профайлер

Все команды доступны через `/luacore` или короткий алиас `/lc`.

| Команда | Права | Описание |
|---|---|---|
| `/luacore reload [scope]` | OP (2) | Горячая перезагрузка скриптов и датапаков без перезапуска Minecraft! Области (`scope`): `all` (по умолчанию, также пушит обновлённый пак и перезагружает текстуры у клиентов), `content`, `textures`, `client`, `lang`, `config`. |
| `/luacore reload_textures [targets]` | OP (2) | Отправляет свежий серверный пак (текстуры, модели, динамические определения, `client_scripts`) и принудительно перезагружает текстуры у всех игроков или выбранных целей. |
| `/luacore give <player> <id> [count]` | OP (2) | Выдаёт **любой** нативный ИЛИ динамический предмет LuaCore без перезапуска (например, `/luacore give @s my_pack:ruby_blade 1`). |
| `/luacore summon <entity_id> [pos]` | OP (2) | Спавнит **любую** нативную ИЛИ динамическую сущность, босса, снаряд или транспорт LuaCore (например, `/luacore summon my_pack:ember_golem ~ ~ ~`). |
| `/luacore encode_texture <asset_path>` | OP (2) | Кодирует PNG из `luacore/assets/` в кликабельный Base64 для встроенного `texture_base64` (и сохраняет в `luacore/exported/encoded_texture.txt`). |
| `/luacore hand` | Любой игрок | Инспектирует предмет в основной руке и выводит кликабельные валидные Lua-литералы для копирования (`"id"`, `"@mod"`, `"#tags"`). |
| `/luacore offhand` | Любой игрок | Тот же инспектор для предмета во второй руке. |
| `/luacore packmode [mode]` | OP (2) | Показывает или переключает активный `--@packmode` и мгновенно перезагружает скрипты. |
| `/luacore dump` | OP (2) | Генерирует стабы типов LuaLS `---@meta` и `.luarc.json` в папке `luacore/`. |
| `/luacore docs` | OP (2) | Генерирует однофайловую офлайн HTML-документацию с поиском по пути `luacore/exported/luacore-docs.html`. |
| `/luacore profile start` | OP (2) | Запускает легковесный профайлер выполнения Lua по каждому обработчику. |
| `/luacore profile top` | OP (2) | Выводит топ-10 самых медленных Lua-обработчиков (общее время, среднее, пик в мс, число вызовов). |
| `/luacore profile stop` | OP (2) | Останавливает профилирование и выводит итоговый топ-10. |
| `/luacore stage add <player> <stage>` | OP (2) | Выдаёт встроенную стадию прогрессии LuaCore и синхронизирует с клиентом. |
| `/luacore stage remove <player> <stage>` | OP (2) | Снимает стадию прогрессии. |
| `/luacore stage list <player>` | OP (2) | Выводит список всех активных стадий игрока. |
| `/luacore help` | Любой игрок | Показывает сводку команд и ссылку на вики. |

## Поиск тормозящих скриптов через `/luacore profile`

```
/luacore profile start
... поиграйте 30 секунд ...
/luacore profile stop
```

Пример вывода:
```text
=== LuaCore Profiler (Stopped) ===
  14.210 ms total | 0.024 ms avg | 0.890 ms peak | 600 calls — server.tick @ @server_scripts/weather.lua
   1.120 ms total | 0.112 ms avg | 0.310 ms peak |  10 calls — block.right_clicked @ @server_scripts/altar.lua
```
