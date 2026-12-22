# Java & Lua Plugin API

LuaCore is designed to be extensible both from **pure Lua** (no Java compilation needed!) and from **Java mods/addons**.

## 1. Pure-Lua Extension Packs (Zero Java Needed)

Most content-mod integrations only need recipe schemas and helper libraries:
1. Put a module in `luacore/lib/my_mod_compat.lua`.
2. Register schemas via `luacore.recipes.register_schema(type_id, {...})`.
3. Import and call it from `server_scripts/` with `require("my_mod_compat")`.

## 2. Java Plugin Interface (`LuaCorePlugin`)

Mods targeting NeoForge or Fabric can implement `com.luacore.mc.api.LuaCorePlugin` and register their class in `META-INF/services/com.luacore.mc.api.LuaCorePlugin`:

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
        // Register typed RecipeSchemas once -> automatic Lua builders, replace_input, and LuaLS docs!
    }

    @Override
    public void registerBindings(LuaCoreRuntime runtime) {
        // Attach custom tables/functions under runtime.luacoreTable()
    }

    @Override
    public void contributeDocs(DocModel docModel) {
        // Automatically appears in BOTH `/luacore dump` (LuaLS) AND `/luacore docs` (Offline HTML)!
    }
}
```

## 3. Zero-Dependency Class Filter (`luacore.classfilter.txt`)

Modpack authors and mods can whitelist or block Java classes in `luacore/config/luacore.classfilter.txt` (with full `#` and `//` comment support):

```text
# Allow safe mod API package
+com.example.mymod.api.

// Block specific internal class
-com.example.mymod.api.UnsafeHelper
```
