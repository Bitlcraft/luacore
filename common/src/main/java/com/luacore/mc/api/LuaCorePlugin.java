package com.luacore.mc.api;

import com.luacore.runtime.docs.DocModel;
import com.luacore.runtime.dsl.RecipeSchemaRegistry;
import com.luacore.runtime.sandbox.ClassFilter;
import com.luacore.runtime.vm.LuaCoreRuntime;

/**
 * First-class Java/Addon extension interface discovered via `java.util.ServiceLoader`.
 * Allows third-party mods and LuaCore addons to register custom bindings, recipe schemas,
 * event groups, class filter rules, and automatic LuaLS/HTML documentation entries.
 */
public interface LuaCorePlugin {
    default String pluginId() {
        return getClass().getName();
    }

    default void onInit() {}

    default void registerClassFilter(ClassFilter filter) {}

    default void registerBindings(LuaCoreRuntime runtime) {}

    default void registerRecipeSchemas(RecipeSchemaRegistry schemas) {}

    default void contributeDocs(DocModel docModel) {}
}
