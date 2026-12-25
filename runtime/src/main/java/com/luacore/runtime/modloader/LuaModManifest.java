package com.luacore.runtime.modloader;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.luacore.runtime.vm.LuaUtf8;
import com.luacore.runtime.vm.LuaValueCodec;
import org.squiddev.cobalt.*;
import org.squiddev.cobalt.compiler.LoadState;
import org.squiddev.cobalt.function.Dispatch;
import org.squiddev.cobalt.function.LuaClosure;
import org.squiddev.cobalt.lib.CoreLibraries;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Parsed manifest of a LuaCore Mod (`luacore.mod.lua`, with optional fallback `luacore.mod.json`).
 *
 * Example `luacore.mod.lua`:
 * <pre>
 * return {
 *     id = "sanguis_arcana",
 *     name = "Sanguis Arcana",
 *     version = "1.0.0",
 *     authors = { "Bitlcraft" },
 *     description = "Blood magic expansion powered by LuaCore.",
 *     icon = "icon.png",
 *     prefer_native = true,
 *     dependencies = {
 *         curios = ">=9.0.0",
 *         create = { version = ">=6.0.0", optional = true }
 *     },
 *     conflicts = { "incompatible_mod" },
 *     config_schema = {
 *         { key = "blood_multiplier", type = "float", default = 1.0, min = 0.1, max = 10.0, label = "Blood Multiplier" }
 *     }
 * }
 * </pre>
 */
public record LuaModManifest(
        String id,
        String name,
        String version,
        List<String> authors,
        String description,
        String icon,
        String iconBase64,
        List<String> iconPixels,
        Map<String, String> iconPalette,
        String homepage,
        String sources,
        String license,
        String environment,
        boolean preferNative,
        List<DependencySpec> dependencies,
        List<String> conflicts,
        List<String> javaPackages,
        List<ConfigField> configSchema
) {
    public record DependencySpec(String modId, String versionRange, boolean optional, String reason) {}

    public record ConfigField(
            String key,
            String type,
            Object defaultValue,
            double min,
            double max,
            List<String> options,
            String label,
            String tooltip
    ) {}

    public String authorsString() {
        return authors.isEmpty() ? "Unknown" : String.join(", ", authors);
    }

    public static String sanitizeModId(String raw) {
        if (raw == null || raw.isBlank()) return "unnamed_mod";
        String clean = raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_\\-]", "_");
        while (clean.startsWith("_")) clean = clean.substring(1);
        return clean.isEmpty() ? "unnamed_mod" : clean;
    }

    /**
     * Parses a `luacore.mod.lua` source file inside a tiny locked-down Cobalt sandbox.
     */
    public static LuaModManifest parseLua(String source, String fallbackId) throws Exception {
        String clean = (source != null && source.startsWith("\uFEFF")) ? source.substring(1) : source;
        if (clean == null || clean.isBlank()) {
            throw new IllegalArgumentException("Empty luacore.mod.lua manifest");
        }
        LuaState state = LuaState.builder().build();
        LuaTable globals = CoreLibraries.standardGlobals(state);
        for (String unsafe : List.of("os", "io", "debug", "package", "dofile", "loadfile", "require")) {
            globals.rawset(unsafe, Constants.NIL);
        }
        LuaClosure closure = LoadState.load(
                state,
                new ByteArrayInputStream(clean.getBytes(StandardCharsets.UTF_8)),
                "@luacore.mod.lua",
                globals
        );
        LuaValue result;
        try {
            result = Dispatch.call(state, closure);
        } catch (UnwindThrowable e) {
            throw new IllegalArgumentException("Unexpected yield in luacore.mod.lua");
        }
        if (!(result instanceof LuaTable tbl)) {
            throw new IllegalArgumentException("luacore.mod.lua must return a Lua table");
        }
        return fromLuaTable(tbl, fallbackId);
    }

    public static LuaModManifest parseJson(String jsonSource, String fallbackId) throws Exception {
        String clean = (jsonSource != null && jsonSource.startsWith("\uFEFF")) ? jsonSource.substring(1) : jsonSource;
        JsonObject obj = JsonParser.parseString(clean).getAsJsonObject();
        LuaValue val = LuaValueCodec.jsonToLua(obj);
        if (!(val instanceof LuaTable tbl)) {
            throw new IllegalArgumentException("luacore.mod.json must be a JSON object");
        }
        return fromLuaTable(tbl, fallbackId);
    }

    public static LuaModManifest legacyWorkspaceManifest() {
        return new LuaModManifest(
                "__workspace__",
                "LuaCore Root Workspace",
                "1.0.0",
                List.of("Local Pack"),
                "Legacy flat scripts & assets placed directly inside ./luacore/ (content/, server_scripts/, client_scripts/, assets/, data/).",
                "", "", List.of(), Map.of(), "", "", "", "both", false,
                List.of(), List.of(), List.of(), List.of()
        );
    }

    private static LuaModManifest fromLuaTable(LuaTable tbl, String fallbackId) throws LuaError {
        String id = sanitizeModId(LuaValueCodec.optString(tbl, "id", fallbackId));
        String name = LuaValueCodec.optString(tbl, "name", prettifyId(id));
        String version = LuaValueCodec.optString(tbl, "version", "1.0.0");

        List<String> authors = new ArrayList<>();
        LuaValue aVal = tbl.rawget("authors");
        if (aVal.isNil()) aVal = tbl.rawget("author");
        if (aVal.isString()) {
            String s = LuaUtf8.toJava(aVal).trim();
            if (!s.isEmpty()) authors.add(s);
        } else if (aVal instanceof LuaTable at) {
            for (int i = 1; i <= at.length(); i++) {
                LuaValue entry = at.rawget(i);
                if (entry.isString()) authors.add(LuaUtf8.toJava(entry).trim());
            }
        }

        String description = LuaValueCodec.optString(tbl, "description", "");
        String icon = LuaValueCodec.optString(tbl, "icon", "");
        String iconBase64 = LuaValueCodec.optString(tbl, "icon_base64", "");
        List<String> iconPixels = readStringList(tbl.rawget("icon_pixels"));
        Map<String, String> iconPalette = readStringMap(tbl.rawget("icon_palette"));
        String homepage = LuaValueCodec.optString(tbl, "homepage", "");
        String sources = LuaValueCodec.optString(tbl, "sources", "");
        String license = LuaValueCodec.optString(tbl, "license", "");
        String environment = LuaValueCodec.optString(tbl, "environment", "both").toLowerCase(Locale.ROOT);
        boolean preferNative = LuaValueCodec.optBoolean(tbl, "prefer_native",
                LuaValueCodec.optBoolean(tbl, "requires_restart", false));

        List<DependencySpec> deps = parseDependencies(tbl.rawget("dependencies"));
        if (deps.isEmpty()) {
            deps = parseDependencies(tbl.rawget("requires"));
        }
        List<String> conflicts = readStringList(tbl.rawget("conflicts"));
        List<String> javaPackages = readStringList(tbl.rawget("java_packages"));
        List<ConfigField> configSchema = parseConfigSchema(tbl.rawget("config_schema"));
        if (configSchema.isEmpty()) {
            configSchema = parseConfigSchema(tbl.rawget("config"));
        }

        return new LuaModManifest(
                id, name, version,
                Collections.unmodifiableList(authors),
                description, icon, iconBase64,
                Collections.unmodifiableList(iconPixels),
                Collections.unmodifiableMap(iconPalette),
                homepage, sources, license, environment,
                preferNative,
                Collections.unmodifiableList(deps),
                Collections.unmodifiableList(conflicts),
                Collections.unmodifiableList(javaPackages),
                Collections.unmodifiableList(configSchema)
        );
    }

    private static List<DependencySpec> parseDependencies(LuaValue val) throws LuaError {
        List<DependencySpec> list = new ArrayList<>();
        if (!(val instanceof LuaTable tbl)) return list;
        // Support array form: { "create", { id = "curios", version = ">=9.0", optional = false } }
        // AND map form: { create = ">=6.0", curios = { version = ">=9.0", optional = true } }
        LuaValue k = Constants.NIL;
        while (true) {
            Varargs next = tbl.next(k);
            k = next.arg(1);
            if (k.isNil()) break;
            LuaValue v = next.arg(2);
            if (k.isNumber()) {
                if (v.isString()) {
                    list.add(new DependencySpec(LuaUtf8.toJava(v).trim().toLowerCase(Locale.ROOT), "*", false, ""));
                } else if (v instanceof LuaTable dt) {
                    String depId = LuaValueCodec.optString(dt, "id", LuaValueCodec.optString(dt, "mod", "")).trim().toLowerCase(Locale.ROOT);
                    if (!depId.isEmpty()) {
                        String ver = LuaValueCodec.optString(dt, "version", "*");
                        boolean opt = LuaValueCodec.optBoolean(dt, "optional", false);
                        String reason = LuaValueCodec.optString(dt, "reason", "");
                        list.add(new DependencySpec(depId, ver, opt, reason));
                    }
                }
            } else if (k.isString()) {
                String depId = LuaUtf8.toJava(k).trim().toLowerCase(Locale.ROOT);
                if (v.isString()) {
                    list.add(new DependencySpec(depId, LuaUtf8.toJava(v).trim(), false, ""));
                } else if (v.type() == Constants.TBOOLEAN && v.toBoolean()) {
                    list.add(new DependencySpec(depId, "*", false, ""));
                } else if (v instanceof LuaTable dt) {
                    String ver = LuaValueCodec.optString(dt, "version", "*");
                    boolean opt = LuaValueCodec.optBoolean(dt, "optional", false);
                    String reason = LuaValueCodec.optString(dt, "reason", "");
                    list.add(new DependencySpec(depId, ver, opt, reason));
                }
            }
        }
        return list;
    }

    private static List<ConfigField> parseConfigSchema(LuaValue val) throws LuaError {
        List<ConfigField> fields = new ArrayList<>();
        if (!(val instanceof LuaTable tbl)) return fields;

        LuaValue k = Constants.NIL;
        while (true) {
            Varargs next = tbl.next(k);
            k = next.arg(1);
            if (k.isNil()) break;
            LuaValue v = next.arg(2);
            if (!(v instanceof LuaTable ft)) continue;
            String key = (k.type() == Constants.TSTRING) ? LuaUtf8.toJava(k) : LuaValueCodec.optString(ft, "key", "");
            if (key == null || key.isBlank()) continue;
            String type = LuaValueCodec.optString(ft, "type", "string").toLowerCase(Locale.ROOT);
            Object def = LuaValueCodec.toJava(ft.rawget("default"));
            if (def == null) {
                def = switch (type) {
                    case "bool", "boolean" -> Boolean.FALSE;
                    case "int", "integer", "color" -> 0;
                    case "float", "double", "number" -> 0.0;
                    default -> "";
                };
            }
            double min = LuaValueCodec.optDouble(ft, "min", -1_000_000.0);
            double max = LuaValueCodec.optDouble(ft, "max", 1_000_000.0);
            List<String> options = readStringList(ft.rawget("options"));
            String label = LuaValueCodec.optString(ft, "label", prettifyId(key));
            String tooltip = LuaValueCodec.optString(ft, "tooltip", LuaValueCodec.optString(ft, "description", ""));
            fields.add(new ConfigField(key, type, def, min, max, Collections.unmodifiableList(options), label, tooltip));
        }
        return fields;
    }

    private static List<String> readStringList(LuaValue v) {
        List<String> out = new ArrayList<>();
        if (v instanceof LuaTable t) {
            for (int i = 1; i <= t.length(); i++) {
                LuaValue item = t.rawget(i);
                if (item.isString()) out.add(LuaUtf8.toJava(item).trim());
            }
        }
        return out;
    }

    private static Map<String, String> readStringMap(LuaValue v) throws LuaError {
        Map<String, String> out = new LinkedHashMap<>();
        if (v instanceof LuaTable t) {
            LuaValue k = Constants.NIL;
            while (true) {
                Varargs n = t.next(k);
                k = n.arg(1);
                if (k.isNil()) break;
                if (k.isString() && n.arg(2).isString()) {
                    out.put(LuaUtf8.toJava(k), LuaUtf8.toJava(n.arg(2)));
                }
            }
        }
        return out;
    }

    public static String prettifyId(String id) {
        if (id == null || id.isBlank()) return "Unnamed Mod";
        String[] parts = id.replace('-', '_').split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.toString();
    }
}
