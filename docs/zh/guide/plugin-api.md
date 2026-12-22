# Java 与 Lua 插件 API

LuaCore 从设计之初就支持两种扩展方式：**纯 Lua 扩展**（无需编写或编译 Java 代码！）以及 **Java 模组/附属插件**。

## 1. 纯 Lua 扩展包（无需 Java）

绝大多数内容模组的兼容集成只需要配方 Schema 与工具函数库：
1. 在 `luacore/lib/my_mod_compat.lua` 中创建模块。
2. 通过 `luacore.recipes.register_schema(type_id, {...})` 注册配方 Schema。
3. 在 `server_scripts/` 中通过 `require("my_mod_compat")` 引入并调用。

## 2. Java 插件接口（`LuaCorePlugin`）

面向 NeoForge 或 Fabric 的模组可以实现 `com.luacore.mc.api.LuaCorePlugin`，并在 `META-INF/services/com.luacore.mc.api.LuaCorePlugin` 中注册实现类：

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
        // 只需注册一次强类型 RecipeSchema -> 自动获得 Lua 构建器、replace_input 支持与 LuaLS 文档！
    }

    @Override
    public void registerBindings(LuaCoreRuntime runtime) {
        // 向 runtime.luacoreTable() 挂载自定义表或函数
    }

    @Override
    public void contributeDocs(DocModel docModel) {
        // 自动同时出现在 `/luacore dump`（LuaLS 类型存根）与 `/luacore docs`（离线 HTML）中！
    }
}
```

## 3. 零依赖类过滤器（`luacore.classfilter.txt`）

整合包作者与模组开发者可以直接在 `luacore/config/luacore.classfilter.txt` 中放行或屏蔽指定的 Java 类（完整支持 `#` 与 `//` 注释）：

```text
# 放行安全的模组 API 包
+com.example.mymod.api.

// 屏蔽特定的内部实现类
-com.example.mymod.api.UnsafeHelper
```
