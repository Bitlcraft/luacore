package com.luacore.runtime.docs;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared documentation Intermediate Representation (IR) that powers BOTH:
 *  1. Built-in LuaLS (`---@meta`) EmmyLua/LuaCATS type stub generation (`/luacore dump`)
 *  2. Built-in self-contained Offline HTML pack reference (`/luacore docs`)
 */
public final class DocModel {
    public record ParamDoc(String name, String type, boolean optional, String description) {}

    public record FunctionDoc(
            String name,
            String description,
            List<ParamDoc> params,
            String returnType,
            boolean isMethod
    ) {}

    public record FieldDoc(String name, String type, String description) {}

    public record ClassDoc(
            String name,
            String description,
            List<FieldDoc> fields,
            List<FunctionDoc> methods
    ) {}

    public record EventDoc(
            String id,
            String side,
            boolean cancellable,
            String targetType,
            String payloadClass,
            String description
    ) {}

    private final Map<String, List<String>> literalAliases = new LinkedHashMap<>();
    private final List<ClassDoc> classes = new ArrayList<>();
    private final List<EventDoc> events = new ArrayList<>();
    private final Map<String, String> globals = new LinkedHashMap<>();

    public void addLiteralAlias(String aliasName, List<String> stringLiterals) {
        literalAliases.put(aliasName, List.copyOf(stringLiterals));
    }

    public void addClass(ClassDoc classDoc) {
        classes.add(classDoc);
    }

    public void addEvent(EventDoc eventDoc) {
        events.add(eventDoc);
    }

    public void addGlobal(String name, String type) {
        globals.put(name, type);
    }

    public Map<String, List<String>> literalAliases() {
        return literalAliases;
    }

    public List<ClassDoc> classes() {
        return classes;
    }

    public List<EventDoc> events() {
        return events;
    }

    public Map<String, String> globals() {
        return globals;
    }
}
