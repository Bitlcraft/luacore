package com.luacore.mc.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.pack.VirtualPackManager;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.vm.LuaCoreRuntime;
import com.luacore.runtime.vm.LuaUtf8;
import com.luacore.runtime.vm.LuaValueCodec;
import org.squiddev.cobalt.Constants;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.function.LibFunction;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Zero-dependency GuideME integration (`luacore.guides.register(...)`).
 *
 * Emits authentic GuideME 1.21.1 JSON + UTF-8 Markdown assets into LuaCore's virtual resource pack:
 *  - `assets/<ns>/guideme_guides/<path>.json`
 *  - `assets/<ns>/guides/<ns>/<path>/<page>.md`
 *  - `assets/<ns>/guides/<ns>/<path>/_<locale>/<page>.md`
 *
 * Completely safe if GuideME is not installed (inert virtual JSON/MD files with zero hard class dependency),
 * and automatically picked up by GuideME when installed — including in Server Plugin Mode!
 */
public final class GuideEngine {
    public record GuideDef(
            String id,
            String displayName,
            String translationKey,
            String model,
            List<String> tooltipLines,
            Map<String, String> pages,
            Map<String, Map<String, String>> localizedPages
    ) {}

    private final LuaCoreRuntime runtime;
    private final VirtualPackManager virtualPacks;
    private final Map<String, GuideDef> guides = new ConcurrentHashMap<>();

    public GuideEngine(LuaCoreRuntime runtime, VirtualPackManager virtualPacks) {
        this.runtime = runtime;
        this.virtualPacks = virtualPacks;
    }

    public void reset() {
        guides.clear();
    }

    public Collection<GuideDef> allGuides() {
        return Collections.unmodifiableCollection(guides.values());
    }

    public void installLuaBindings() {
        LuaTable tbl = new LuaTable();
        tbl.rawset("register", LibFunction.create((s, idVal, cfgVal) -> {
            GuideDef def = parseGuideDef(LuaUtf8.checkString(idVal), cfgVal.checkTable());
            registerGuide(def);
            return LuaUtf8.toLua(def.id());
        }));
        tbl.rawset("list", LibFunction.create(s -> {
            LuaTable out = new LuaTable();
            int i = 1;
            for (String id : guides.keySet()) out.rawset(i++, LuaUtf8.toLua(id));
            return out;
        }));
        runtime.luacoreTable().rawset("guides", tbl);
    }

    public void registerGuide(GuideDef def) {
        var mod = com.luacore.mc.LuaCoreMod.getOrNull();
        if (mod != null && !mod.mainConfig().enableGuideMeIntegration) return;
        guides.put(def.id(), def);
        String[] parts = def.id().split(":", 2);
        String ns = parts[0];
        String path = parts[1];

        // 1. GuideME descriptor JSON: `assets/<ns>/guideme_guides/<path>.json`
        JsonObject root = new JsonObject();
        JsonObject itemSettings = new JsonObject();
        JsonObject dispName = new JsonObject();
        if (def.translationKey() != null && !def.translationKey().isBlank()) {
            dispName.addProperty("type", "translatable");
            dispName.addProperty("translate", def.translationKey());
        } else {
            dispName.addProperty("text", def.displayName());
        }
        itemSettings.add("display_name", dispName);

        if (!def.tooltipLines().isEmpty()) {
            JsonArray tt = new JsonArray();
            for (String line : def.tooltipLines()) {
                JsonObject lineObj = new JsonObject();
                lineObj.addProperty("text", line);
                lineObj.addProperty("color", "gray");
                tt.add(lineObj);
            }
            itemSettings.add("tooltip_lines", tt);
        }
        if (def.model() != null && !def.model().isBlank()) {
            itemSettings.addProperty("model", def.model());
        }
        root.add("item_settings", itemSettings);
        virtualPacks.putAssetJson("assets/" + ns + "/guideme_guides/" + path + ".json", root);

        // 2. Default Markdown pages: `assets/<ns>/guides/<ns>/<path>/<page>.md`
        String baseDir = "assets/" + ns + "/guides/" + ns + "/" + path + "/";
        for (Map.Entry<String, String> entry : def.pages().entrySet()) {
            String pageFile = normalizeMdPath(entry.getKey());
            virtualPacks.putAssetBytes(baseDir + pageFile, entry.getValue().getBytes(StandardCharsets.UTF_8));
        }

        // 3. Localized Markdown pages: `assets/<ns>/guides/<ns>/<path>/_<locale>/<page>.md`
        for (Map.Entry<String, Map<String, String>> locEntry : def.localizedPages().entrySet()) {
            String locale = locEntry.getKey().trim().toLowerCase(Locale.ROOT);
            if (!locale.startsWith("_")) locale = "_" + locale;
            for (Map.Entry<String, String> pageEntry : locEntry.getValue().entrySet()) {
                String pageFile = normalizeMdPath(pageEntry.getKey());
                virtualPacks.putAssetBytes(baseDir + locale + "/" + pageFile,
                        pageEntry.getValue().getBytes(StandardCharsets.UTF_8));
            }
        }
        LuaCoreConstants.LOG.debug("[Guides] Registered GuideME book '{}' ({} pages, {} locales).",
                def.id(), def.pages().size(), def.localizedPages().size());
    }

    private static String normalizeMdPath(String raw) {
        String s = raw.trim().replace('\\', '/');
        while (s.startsWith("/")) s = s.substring(1);
        if (!s.endsWith(".md")) s = s + ".md";
        return s;
    }

    private static GuideDef parseGuideDef(String rawId, LuaTable t) throws LuaError {
        String id = ItemSpec.normalizeId(rawId);
        String name = LuaValueCodec.optString(t, "name", LuaValueCodec.optString(t, "title", id));
        String translate = LuaValueCodec.optString(t, "translate", LuaValueCodec.optString(t, "translation_key", null));
        String model = LuaValueCodec.optString(t, "model", LuaValueCodec.optString(t, "icon_model", null));
        List<String> tooltips = LuaValueCodec.toStringList(t.rawget("tooltip"));
        if (tooltips.isEmpty()) tooltips = LuaValueCodec.toStringList(t.rawget("tooltips"));

        Map<String, String> pages = new LinkedHashMap<>();
        if (t.rawget("pages") instanceof LuaTable pt) {
            for (Map.Entry<String, Object> e : LuaValueCodec.tableToMap(pt).entrySet()) {
                pages.put(e.getKey(), String.valueOf(e.getValue()));
            }
        }
        if (pages.isEmpty() && !t.rawget("index").isNil()) {
            pages.put("index", LuaUtf8.checkString(t.rawget("index")));
        }

        Map<String, Map<String, String>> locales = new LinkedHashMap<>();
        if (t.rawget("locales") instanceof LuaTable lt) {
            LuaValue k = Constants.NIL;
            while (true) {
                var next = lt.next(k);
                k = next.first();
                if (k.isNil()) break;
                if (next.arg(2) instanceof LuaTable sub) {
                    Map<String, String> locPages = new LinkedHashMap<>();
                    for (Map.Entry<String, Object> e : LuaValueCodec.tableToMap(sub).entrySet()) {
                        locPages.put(e.getKey(), String.valueOf(e.getValue()));
                    }
                    locales.put(LuaUtf8.toJava(k), locPages);
                }
            }
        }
        return new GuideDef(id, name, translate, model, tooltips, pages, locales);
    }
}
