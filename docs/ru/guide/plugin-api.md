# Java и Lua Plugin API

LuaCore спроектирован так, чтобы его можно было расширять как на **чистом Lua** (без компиляции Java!), так и с помощью **Java-модов и аддонов**.

## 1. Пакеты расширений на чистом Lua (Java не нужна)

Для большинства интеграций с контент-модами достаточно схем рецептов и вспомогательных библиотек:
1. Поместите модуль в `luacore/lib/my_mod_compat.lua`.
2. Зарегистрируйте схемы через `luacore.recipes.register_schema(type_id, {...})`.
3. Подключите и вызовите модуль из `server_scripts/` через `require("my_mod_compat")`.

## 2. Java-интерфейс плагина (`LuaCorePlugin`)

Моды под NeoForge или Fabric могут реализовать `com.luacore.mc.api.LuaCorePlugin` и зарегистрировать свой класс в `META-INF/services/com.luacore.mc.api.LuaCorePlugin`:

```java
package com.example.myaddon;

import com.luacore.mc.api.LuaCorePlugin;
import com.luacore.runtime.docs.DocModel;
import com.luacore.runtime.dsl.RecipeSchemaRegistry;
import com.luacore.runtime.sandbox.ClassFilter;
import com.luacore.runtime.vm.LuaCoreRuntime;

public final class MyAddonPlugin implements LuaCorePlugin {
    @Override
    public String pluginId() {
        return "my_addon";
    }

    @Override
    public void registerClassFilter(ClassFilter filter) {
        filter.allow("com.example.myaddon.api.");
    }

    @Override
    public void registerRecipeSchemas(RecipeSchemaRegistry schemas) {
        // Зарегистрируйте типизированные RecipeSchema один раз -> автоматические Lua-билдеры, replace_input и документация LuaLS!
    }

    @Override
    public void registerBindings(LuaCoreRuntime runtime) {
        // Прикрепите собственные таблицы/функции внутри runtime.luacoreTable()
    }

    @Override
    public void contributeDocs(DocModel docModel) {
        // Автоматически появится и в `/luacore dump` (LuaLS), и в `/luacore docs` (офлайн HTML)!
    }
}
```

## 3. Фильтр классов без зависимостей (`luacore.classfilter.txt`)

Авторы модпаков и моды могут разрешать или запрещать Java-классы в `luacore/config/luacore.classfilter.txt` (с полной поддержкой комментариев `#` и `//`):

```text
# Разрешить безопасный API-пакет мода
+com.example.mymod.api.

// Заблокировать конкретный внутренний класс
-com.example.mymod.api.UnsafeHelper
```
