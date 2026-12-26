package com.luacore.mc.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreFolders;
import com.luacore.mc.bridge.TextBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.runtime.dsl.HudWidgetSpec;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.dsl.JeiCategorySpec;
import com.luacore.runtime.dsl.TooltipRuleSpec;
import com.luacore.runtime.script.ScriptSide;
import com.luacore.runtime.vm.LuaCoreRuntime;
import com.luacore.runtime.vm.LuaUtf8;
import com.luacore.runtime.vm.LuaValueCodec;
import org.squiddev.cobalt.Constants;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.ValueFactory;
import org.squiddev.cobalt.function.LibFunction;
import org.squiddev.cobalt.function.LuaFunction;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Shared state & Lua bindings for Client, Tooltips, Unified Recipe Viewers (JEI/REI/EMI),
 * HUD / Painter v2, Lang overrides (with FULL override of existing keys!), Keybinds,
 * Safe Auto-RGBA Window Icon, and One-Time Default Options.
 */
public final class ClientSystems {
    public record KeybindSpec(String id, String category, int defaultKeyCode) {}
    public record ViewerInfoEntry(String entryType, String target, List<String> lines) {}
    public record ViewerGroupEntry(String entryType, String filter, String groupId, String displayName) {}
    public record ViewerSubtypeEntry(String entryType, String itemId, List<String> componentIds) {}

    private final LuaCoreRuntime runtime;
    private final LuaCoreFolders folders;

    // Tooltips separated by owning side so server reloads NEVER wipe client_scripts tooltips!
    private final List<TooltipRuleSpec.Rule> serverTooltipRules = new CopyOnWriteArrayList<>();
    private final List<TooltipRuleSpec.Rule> clientTooltipRules = new CopyOnWriteArrayList<>();

    // Unified Recipe Viewer operations (JEI / REI / EMI)
    private final List<String> viewerAddedItems = new CopyOnWriteArrayList<>();
    private final List<String> viewerHiddenItems = new CopyOnWriteArrayList<>();
    private final List<String> viewerPurgedItems = new CopyOnWriteArrayList<>();
    private final List<String> viewerRemovedCategories = new CopyOnWriteArrayList<>();
    private final List<String> viewerRemovedRecipes = new CopyOnWriteArrayList<>();
    private static final Gson GSON = new GsonBuilder().create();
    private static final Type CAT_LIST_TYPE = new TypeToken<List<JeiCategorySpec.CategoryDef>>() {}.getType();
    private static final Type REC_LIST_TYPE = new TypeToken<List<JeiCategorySpec.CustomRecipeDef>>() {}.getType();

    private final List<ViewerInfoEntry> viewerInfos = new CopyOnWriteArrayList<>();
    private final List<ViewerGroupEntry> viewerGroups = new CopyOnWriteArrayList<>();
    private final List<ViewerSubtypeEntry> viewerSubtypes = new CopyOnWriteArrayList<>();

    // Custom JEI/REI/EMI machine categories & recipes (separated by owning side + remote server sync!)
    private final Map<String, JeiCategorySpec.CategoryDef> serverViewerCategories = new ConcurrentHashMap<>();
    private final Map<String, JeiCategorySpec.CategoryDef> clientViewerCategories = new ConcurrentHashMap<>();
    private final Map<String, JeiCategorySpec.CategoryDef> remoteViewerCategories = new ConcurrentHashMap<>();
    private final List<JeiCategorySpec.CustomRecipeDef> serverViewerRecipes = new CopyOnWriteArrayList<>();
    private final List<JeiCategorySpec.CustomRecipeDef> clientViewerRecipes = new CopyOnWriteArrayList<>();
    private final List<JeiCategorySpec.CustomRecipeDef> remoteViewerRecipes = new CopyOnWriteArrayList<>();

    // Client HUD retained widgets (insertion-ordered so equal-z widgets draw in deterministic registration order)
    private final Map<String, HudWidgetSpec> clientHudWidgets = Collections.synchronizedMap(new LinkedHashMap<>());

    // Lang overrides (locale -> key -> text; overrides existing vanilla/mod keys!)
    private final Map<String, Map<String, String>> langOverrides = new ConcurrentHashMap<>();
    // Auto-generated fallback lang keys (MobEffect names, Curios slot names, etc.) — overridden by langOverrides!
    private final Map<String, String> defaultLangFallbacks = new ConcurrentHashMap<>();

    // Custom keybinds (deduplicated by ID so repeated client reloads never accumulate duplicates!)
    private final Map<String, KeybindSpec> keybinds = Collections.synchronizedMap(new LinkedHashMap<>());
    private volatile Runnable clientScreenResetHook = () -> {};

    public void setClientScreenResetHook(Runnable hook) {
        this.clientScreenResetHook = hook != null ? hook : () -> {};
    }

    public ClientSystems(LuaCoreRuntime runtime, LuaCoreFolders folders) {
        this.runtime = runtime;
        this.folders = folders;
    }

    public void resetServerSyncable() {
        serverTooltipRules.clear();
        serverViewerCategories.clear();
        serverViewerRecipes.clear();
        viewerAddedItems.clear();
        viewerHiddenItems.clear();
        viewerPurgedItems.clear();
        viewerRemovedCategories.clear();
        viewerRemovedRecipes.clear();
        viewerInfos.clear();
        viewerGroups.clear();
        viewerSubtypes.clear();
    }

    public void resetClientOnly() {
        clientTooltipRules.clear();
        clientViewerCategories.clear();
        clientViewerRecipes.clear();
        clientHudWidgets.clear();
        langOverrides.clear();
        keybinds.clear();
        clientScreenResetHook.run();
        viewerAddedItems.clear();
        viewerHiddenItems.clear();
        viewerPurgedItems.clear();
        viewerRemovedCategories.clear();
        viewerRemovedRecipes.clear();
        viewerInfos.clear();
        viewerGroups.clear();
        viewerSubtypes.clear();
    }

    public List<TooltipRuleSpec.Rule> tooltipRules() {
        if (serverTooltipRules.isEmpty()) return clientTooltipRules;
        if (clientTooltipRules.isEmpty()) return serverTooltipRules;
        List<TooltipRuleSpec.Rule> combined = new ArrayList<>(serverTooltipRules.size() + clientTooltipRules.size());
        combined.addAll(serverTooltipRules);
        combined.addAll(clientTooltipRules);
        return combined;
    }

    private List<TooltipRuleSpec.Rule> activeTooltipSink() {
        return runtime.activeLoadingSide() == com.luacore.runtime.script.ScriptSide.CLIENT
                ? clientTooltipRules
                : serverTooltipRules;
    }
    public List<String> viewerAddedItems() { return viewerAddedItems; }
    public List<String> viewerHiddenItems() { return viewerHiddenItems; }
    public List<String> viewerPurgedItems() { return viewerPurgedItems; }
    public List<String> viewerRemovedCategories() { return viewerRemovedCategories; }
    public List<String> viewerRemovedRecipes() { return viewerRemovedRecipes; }
    public List<ViewerInfoEntry> viewerInfos() { return viewerInfos; }
    public List<ViewerGroupEntry> viewerGroups() { return viewerGroups; }
    public List<ViewerSubtypeEntry> viewerSubtypes() { return viewerSubtypes; }

    public Collection<JeiCategorySpec.CategoryDef> allViewerCategories() {
        Map<String, JeiCategorySpec.CategoryDef> merged = new LinkedHashMap<>();
        merged.putAll(serverViewerCategories);
        merged.putAll(clientViewerCategories);
        merged.putAll(remoteViewerCategories);
        return Collections.unmodifiableCollection(merged.values());
    }

    public List<JeiCategorySpec.CustomRecipeDef> viewerRecipesForCategory(String categoryId) {
        String norm = ItemSpec.normalizeId(categoryId);
        List<JeiCategorySpec.CustomRecipeDef> out = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        for (List<JeiCategorySpec.CustomRecipeDef> list : List.of(remoteViewerRecipes, clientViewerRecipes, serverViewerRecipes)) {
            for (JeiCategorySpec.CustomRecipeDef r : list) {
                if (norm.equals(r.categoryId()) && seenIds.add(r.id())) {
                    out.add(r);
                }
            }
        }
        return out;
    }

    public String serializeViewerSnapshotJson() {
        JsonObject root = new JsonObject();
        root.add("categories", GSON.toJsonTree(serverViewerCategories.values()));
        root.add("recipes", GSON.toJsonTree(serverViewerRecipes));
        return GSON.toJson(root);
    }

    public void applyRemoteViewerSnapshotJson(String json) {
        remoteViewerCategories.clear();
        remoteViewerRecipes.clear();
        if (json == null || json.isBlank()) return;
        try {
            JsonObject root = GSON.fromJson(json, JsonObject.class);
            if (root == null) return;
            if (root.has("categories")) {
                List<JeiCategorySpec.CategoryDef> cats = GSON.fromJson(root.get("categories"), CAT_LIST_TYPE);
                if (cats != null) cats.forEach(c -> remoteViewerCategories.put(c.id(), c));
            }
            if (root.has("recipes")) {
                List<JeiCategorySpec.CustomRecipeDef> recs = GSON.fromJson(root.get("recipes"), REC_LIST_TYPE);
                if (recs != null) remoteViewerRecipes.addAll(recs);
            }
        } catch (Exception e) {
            LuaCoreConstants.LOG.warn("[ServerSync] Failed parsing remote JEI categories: {}", e.getMessage());
        }
    }

    public void clearRemoteViewerDefinitions() {
        remoteViewerCategories.clear();
        remoteViewerRecipes.clear();
    }
    public Map<String, HudWidgetSpec> clientHudWidgets() { return clientHudWidgets; }
    public Map<String, String> langOverridesFor(String locale) {
        return langOverrides.getOrDefault(locale.toLowerCase(Locale.ROOT), Map.of());
    }

    public void putDefaultLangFallback(String key, String text) {
        if (key != null && !key.isBlank() && text != null && !text.isBlank()) {
            defaultLangFallbacks.put(key, text);
        }
    }

    public void clearDefaultLangFallbacks() {
        defaultLangFallbacks.clear();
    }

    public String resolveLangOverride(String locale, String key) {
        if (key == null) return null;
        if (!langOverrides.isEmpty()) {
            if (locale != null) {
                Map<String, String> exact = langOverrides.get(locale.toLowerCase(Locale.ROOT));
                if (exact != null) {
                    String v = exact.get(key);
                    if (v != null) return v;
                }
            }
            Map<String, String> wildcard = langOverrides.get("*");
            if (wildcard != null) {
                String v = wildcard.get(key);
                if (v != null) return v;
            }
        }
        return null;
    }

    public String resolveDefaultLangFallback(String key) {
        return key == null ? null : defaultLangFallbacks.get(key);
    }

    public List<KeybindSpec> keybinds() {
        synchronized (keybinds) {
            return List.copyOf(keybinds.values());
        }
    }

    public void replaceClientHudWidgets(List<HudWidgetSpec> widgets, boolean clearFirst) {
        synchronized (clientHudWidgets) {
            if (clearFirst) clientHudWidgets.clear();
            for (HudWidgetSpec w : widgets) {
                if (!w.visible()) {
                    clientHudWidgets.remove(w.id());
                } else {
                    clientHudWidgets.put(w.id(), w);
                }
            }
        }
    }

    public void installLuaBindings() {
        LuaTable lc = runtime.luacoreTable();

        // 1. luacore.tooltips
        LuaTable tt = new LuaTable();
        tt.rawset("add", LibFunction.createV((s, args) -> {
            String filter = LuaUtf8.checkString(args.arg(1));
            List<String> lines = LuaValueCodec.toStringList(args.arg(2));
            TooltipRuleSpec.Requirements reqs = args.count() >= 3 && args.arg(3) instanceof LuaTable rt
                    ? parseRequirements(rt) : TooltipRuleSpec.Requirements.NONE;
            activeTooltipSink().add(new TooltipRuleSpec.Rule(filter, reqs,
                    List.of(new TooltipRuleSpec.Action(TooltipRuleSpec.ActionType.ADD, -1, lines, null, null))));
            return Constants.TRUE;
        }));
        tt.rawset("modify", LibFunction.create((s, filterVal, cfgVal) -> {
            LuaTable cfg = cfgVal.checkTable();
            String filterStr = LuaUtf8.checkString(filterVal);
            TooltipRuleSpec.Requirements reqs = cfg.rawget("when") instanceof LuaTable wt
                    ? parseRequirements(wt) : TooltipRuleSpec.Requirements.NONE;
            List<TooltipRuleSpec.Action> actions = new ArrayList<>();
            if (LuaValueCodec.optBool(cfg, "clear", false)) {
                actions.add(new TooltipRuleSpec.Action(TooltipRuleSpec.ActionType.CLEAR, -1, List.of(), null, null));
            }
            List<String> addLines = LuaValueCodec.toStringList(cfg.rawget("add"));
            if (!addLines.isEmpty()) {
                actions.add(new TooltipRuleSpec.Action(TooltipRuleSpec.ActionType.ADD, -1, addLines, null, null));
            }
            String dynId = LuaValueCodec.optString(cfg, "dynamic", null);
            LuaValue dynFn = cfg.rawget("dynamic");
            if (!dynFn.isNil() && dynFn.type() == Constants.TFUNCTION) {
                dynId = "tooltip_dyn_" + Math.abs((filterStr + System.nanoTime()).hashCode());
                runtime.callbackRegistry().register(dynId, "tooltip", runtime.activeLoadingSide(), dynFn, runtime.activeChunkName());
            }
            if (dynId != null) {
                actions.add(new TooltipRuleSpec.Action(TooltipRuleSpec.ActionType.DYNAMIC, -1, List.of(), null, dynId));
            }
            if (!cfg.rawget("insert_at").isNil() && !cfg.rawget("insert").isNil()) {
                actions.add(new TooltipRuleSpec.Action(TooltipRuleSpec.ActionType.INSERT,
                        cfg.rawget("insert_at").checkInteger(), LuaValueCodec.toStringList(cfg.rawget("insert")), null, null));
            }
            if (!cfg.rawget("remove_line").isNil()) {
                actions.add(new TooltipRuleSpec.Action(TooltipRuleSpec.ActionType.REMOVE_LINE,
                        cfg.rawget("remove_line").checkInteger(), List.of(), null, null));
            }
            if (!cfg.rawget("remove_contains").isNil()) {
                actions.add(new TooltipRuleSpec.Action(TooltipRuleSpec.ActionType.REMOVE_CONTAINS,
                        -1, List.of(), LuaUtf8.checkString(cfg.rawget("remove_contains")), null));
            }
            if (!cfg.rawget("remove_exact").isNil()) {
                actions.add(new TooltipRuleSpec.Action(TooltipRuleSpec.ActionType.REMOVE_EXACT,
                        -1, List.of(), LuaUtf8.checkString(cfg.rawget("remove_exact")), null));
            }
            activeTooltipSink().add(new TooltipRuleSpec.Rule(filterStr, reqs, actions));
            return Constants.TRUE;
        }));
        tt.rawset("dynamic", LibFunction.createV((s, args) -> {
            String filter = LuaUtf8.checkString(args.arg(1));
            LuaFunction fn = args.arg(2).checkFunction();
            TooltipRuleSpec.Requirements reqs = args.count() >= 3 && args.arg(3) instanceof LuaTable rt
                    ? parseRequirements(rt) : TooltipRuleSpec.Requirements.NONE;
            String dynId = "tooltip_dyn_" + Math.abs((filter + "_" + activeTooltipSink().size()).hashCode());
            runtime.callbackRegistry().register(dynId, "tooltip", runtime.activeLoadingSide(), fn, runtime.activeChunkName());
            activeTooltipSink().add(new TooltipRuleSpec.Rule(filter, reqs,
                    List.of(new TooltipRuleSpec.Action(TooltipRuleSpec.ActionType.DYNAMIC, -1, List.of(), null, dynId))));
            return Constants.TRUE;
        }));
        lc.rawset("tooltips", tt);

        // 2. luacore.recipe_viewer (Unified JEI / REI / EMI)
        LuaTable rv = new LuaTable();
        rv.rawset("add", LibFunction.create((s, entryVal) -> {
            viewerAddedItems.addAll(LuaValueCodec.toStringList(entryVal));
            return Constants.TRUE;
        }));
        rv.rawset("hide", LibFunction.create((s, entryVal) -> {
            viewerHiddenItems.addAll(LuaValueCodec.toStringList(entryVal));
            return Constants.TRUE;
        }));
        rv.rawset("purge", LibFunction.create((s, entryVal) -> {
            viewerPurgedItems.addAll(LuaValueCodec.toStringList(entryVal));
            return Constants.TRUE;
        }));
        rv.rawset("remove_category", LibFunction.create((s, catVal) -> {
            viewerRemovedCategories.addAll(LuaValueCodec.toStringList(catVal));
            return Constants.TRUE;
        }));
        rv.rawset("remove_recipe", LibFunction.create((s, recVal) -> {
            viewerRemovedRecipes.addAll(LuaValueCodec.toStringList(recVal));
            return Constants.TRUE;
        }));
        rv.rawset("info", LibFunction.create((s, targetVal, linesVal) -> {
            viewerInfos.add(new ViewerInfoEntry("item", LuaUtf8.checkString(targetVal), LuaValueCodec.toStringList(linesVal)));
            return Constants.TRUE;
        }));
        rv.rawset("group", LibFunction.createV((s, args) -> {
            viewerGroups.add(new ViewerGroupEntry(
                    "item", LuaUtf8.checkString(args.arg(1)), LuaUtf8.checkString(args.arg(2)), LuaUtf8.checkString(args.arg(3))));
            return Constants.TRUE;
        }));
        rv.rawset("subtypes", LibFunction.create((s, itemVal, compsVal) -> {
            viewerSubtypes.add(new ViewerSubtypeEntry("item", LuaUtf8.checkString(itemVal), LuaValueCodec.toStringList(compsVal)));
            return Constants.TRUE;
        }));
        rv.rawset("register_category", LibFunction.create((s, idVal, cfgVal) -> {
            JeiCategorySpec.CategoryDef cat = parseJeiCategoryDef(LuaUtf8.checkString(idVal), cfgVal.checkTable());
            if (runtime.activeLoadingSide() == ScriptSide.CLIENT) {
                clientViewerCategories.put(cat.id(), cat);
            } else {
                serverViewerCategories.put(cat.id(), cat);
            }
            return LuaUtf8.toLua(cat.id());
        }));
        rv.rawset("add_recipe", LibFunction.create((s, catIdVal, recVal) -> {
            JeiCategorySpec.CustomRecipeDef rec = parseJeiCustomRecipe(LuaUtf8.checkString(catIdVal), recVal.checkTable());
            if (runtime.activeLoadingSide() == ScriptSide.CLIENT) {
                clientViewerRecipes.add(rec);
            } else {
                serverViewerRecipes.add(rec);
            }
            return LuaUtf8.toLua(rec.id());
        }));
        lc.rawset("recipe_viewer", rv);

        // 3. luacore.hud (Painter v2 client side)
        LuaTable hud = new LuaTable();
        hud.rawset("set", LibFunction.create((s, idVal, specVal) -> {
            HudWidgetSpec w = WorldBridge.parseHudWidget(LuaUtf8.checkString(idVal), specVal.checkTable());
            clientHudWidgets.put(w.id(), w);
            return Constants.TRUE;
        }));
        hud.rawset("remove", LibFunction.create((s, idVal) -> {
            clientHudWidgets.remove(LuaUtf8.checkString(idVal));
            return Constants.TRUE;
        }));
        hud.rawset("clear", LibFunction.create(s -> {
            clientHudWidgets.clear();
            return Constants.TRUE;
        }));
        lc.rawset("hud", hud);

        // 4. luacore.lang (FULL override of existing and new keys — UTF-8 lossless!)
        LuaTable lang = new LuaTable();
        lang.rawset("set", LibFunction.create((s, localeVal, keyVal, textVal) -> {
            langOverrides
                    .computeIfAbsent(LuaUtf8.checkString(localeVal).toLowerCase(Locale.ROOT), k -> new ConcurrentHashMap<>())
                    .put(LuaUtf8.checkString(keyVal), LuaUtf8.checkString(textVal));
            return Constants.TRUE;
        }));
        lang.rawset("set_all", LibFunction.create((s, localeVal, mapVal) -> {
            Map<String, String> target = langOverrides
                    .computeIfAbsent(LuaUtf8.checkString(localeVal).toLowerCase(Locale.ROOT), k -> new ConcurrentHashMap<>());
            for (Map.Entry<String, Object> e : LuaValueCodec.tableToMap(mapVal.checkTable()).entrySet()) {
                target.put(e.getKey(), String.valueOf(e.getValue()));
            }
            return Constants.TRUE;
        }));
        lc.rawset("lang", lang);

        // 5. luacore.keybinds (deduplicated by ID across reloads!)
        LuaTable kb = new LuaTable();
        kb.rawset("register", LibFunction.create((s, idVal, cfgVal) -> {
            LuaTable cfg = cfgVal.checkTable();
            String id = LuaUtf8.checkString(idVal);
            keybinds.put(id, new KeybindSpec(
                    id,
                    LuaValueCodec.optString(cfg, "category", "key.categories.luacore"),
                    LuaValueCodec.optInt(cfg, "key", 75) // GLFW_KEY_K default
            ));
            LuaValue cb = cfg.rawget("on_press");
            if (!cb.isNil() && cb.type() == Constants.TFUNCTION) {
                runtime.callbackRegistry().register(id, "on_press", runtime.activeLoadingSide(), cb, runtime.activeChunkName());
            }
            return LuaUtf8.toLua(id);
        }));
        lc.rawset("keybinds", kb);
    }

    /**
     * Safely loads `luacore/config/packicon.png` and converts ANY color depth (including 24-bit RGB!)
     * into 32-bit ARGB/RGBA PNG bytes — completely preventing KubeJS's notorious 24-bit JVM crash!
     */
    public Optional<byte[]> loadSafeRgbaWindowIcon(String iconFileName) {
        if (iconFileName == null || iconFileName.isBlank()) return Optional.empty();
        Path iconPath = folders.configDir().resolve(iconFileName);
        if (!Files.isRegularFile(iconPath)) return Optional.empty();
        try {
            BufferedImage src = ImageIO.read(iconPath.toFile());
            if (src == null) return Optional.empty();
            BufferedImage rgba = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = rgba.createGraphics();
            g.drawImage(src, 0, 0, null);
            g.dispose();
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(rgba, "PNG", baos);
            return Optional.of(baos.toByteArray());
        } catch (IOException e) {
            LuaCoreConstants.LOG.warn("Failed reading packicon {}: {}", iconPath, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Applies `luacore/config/defaultoptions.txt` ONCE on first modpack launch (never overwrites user choices later).
     */
    public void applyDefaultOptionsOnce(Path gameDir) {
        Path marker = folders.localDir().resolve(".defaultoptions_applied");
        Path defaultsFile = folders.configDir().resolve("defaultoptions.txt");
        if (Files.exists(marker) || !Files.isRegularFile(defaultsFile)) {
            return;
        }
        try {
            Path mcOptions = gameDir.resolve("options.txt");
            Map<String, String> merged = new LinkedHashMap<>();
            if (Files.isRegularFile(mcOptions)) {
                for (String line : Files.readAllLines(mcOptions, StandardCharsets.UTF_8)) {
                    int idx = line.indexOf(':');
                    if (idx > 0) merged.put(line.substring(0, idx), line.substring(idx + 1));
                }
            }
            for (String line : Files.readAllLines(defaultsFile, StandardCharsets.UTF_8)) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
                int idx = trimmed.indexOf(':');
                if (idx > 0) merged.put(trimmed.substring(0, idx), trimmed.substring(idx + 1));
            }
            List<String> outLines = merged.entrySet().stream().map(e -> e.getKey() + ":" + e.getValue()).toList();
            Files.write(mcOptions, outLines, StandardCharsets.UTF_8);
            Files.writeString(marker, "applied\n", StandardCharsets.UTF_8);
            LuaCoreConstants.LOG.info("Applied luacore/config/defaultoptions.txt for first boot.");
        } catch (IOException e) {
            LuaCoreConstants.LOG.warn("Failed applying defaultoptions.txt: {}", e.getMessage());
        }
    }

    private static TooltipRuleSpec.Requirements parseRequirements(LuaTable t) {
        Boolean shift = t.rawget("shift").isNil() ? null : t.rawget("shift").toBoolean();
        Boolean ctrl = t.rawget("ctrl").isNil() ? null : t.rawget("ctrl").toBoolean();
        Boolean alt = t.rawget("alt").isNil() ? null : t.rawget("alt").toBoolean();
        Boolean adv = t.rawget("advanced").isNil() ? null : t.rawget("advanced").toBoolean();
        Boolean creative = t.rawget("creative").isNil() ? null : t.rawget("creative").toBoolean();
        Map<String, Boolean> stages = new LinkedHashMap<>();
        if (t.rawget("stages") instanceof LuaTable st) {
            try {
                for (Map.Entry<String, Object> e : LuaValueCodec.tableToMap(st).entrySet()) {
                    stages.put(e.getKey(), Boolean.TRUE.equals(e.getValue()));
                }
            } catch (Exception ignored) {
            }
        }
        return new TooltipRuleSpec.Requirements(shift, ctrl, alt, adv, creative, stages);
    }

    private static JeiCategorySpec.CategoryDef parseJeiCategoryDef(String id, LuaTable t) throws org.squiddev.cobalt.LuaError {
        List<JeiCategorySpec.SlotLayout> slots = new ArrayList<>();
        if (t.rawget("slots") instanceof LuaTable st) {
            for (int i = 1; i <= st.length(); i++) {
                if (st.rawget(i) instanceof LuaTable r) {
                    slots.add(new JeiCategorySpec.SlotLayout(
                            LuaValueCodec.optString(r, "id", "slot_" + i),
                            LuaValueCodec.optString(r, "role", "input"),
                            LuaValueCodec.optString(r, "kind", "item"),
                            LuaValueCodec.optInt(r, "x", 0),
                            LuaValueCodec.optInt(r, "y", 0),
                            LuaValueCodec.optInt(r, "fluid_capacity", 1000),
                            LuaValueCodec.optBool(r, "draw_bg", true)
                    ));
                }
            }
        }
        List<JeiCategorySpec.ArrowSpec> arrows = new ArrayList<>();
        if (t.rawget("arrows") instanceof LuaTable at) {
            for (int i = 1; i <= at.length(); i++) {
                if (at.rawget(i) instanceof LuaTable r) {
                    arrows.add(new JeiCategorySpec.ArrowSpec(
                            LuaValueCodec.optString(r, "kind", "arrow"),
                            LuaValueCodec.optInt(r, "x", 64),
                            LuaValueCodec.optInt(r, "y", 22),
                            LuaValueCodec.optInt(r, "duration", 60)
                    ));
                }
            }
        }
        List<JeiCategorySpec.TextLabelSpec> labels = parseTextLabels(t.rawget("labels"));
        List<String> catalysts = LuaValueCodec.toStringList(t.rawget("catalysts"));
        if (catalysts.isEmpty() && !t.rawget("catalyst").isNil()) {
            catalysts = LuaValueCodec.toStringList(t.rawget("catalyst"));
        }
        return new JeiCategorySpec.CategoryDef(
                id,
                LuaValueCodec.optString(t, "title", LuaValueCodec.optString(t, "name", id)),
                LuaValueCodec.optString(t, "icon", catalysts.isEmpty() ? "minecraft:crafting_table" : catalysts.get(0)),
                catalysts,
                LuaValueCodec.optInt(t, "width", 150),
                LuaValueCodec.optInt(t, "height", 64),
                LuaValueCodec.optString(t, "background", null),
                LuaValueCodec.optInt(t, "bg_u", 0),
                LuaValueCodec.optInt(t, "bg_v", 0),
                LuaValueCodec.optInt(t, "bg_tex_width", 256),
                LuaValueCodec.optInt(t, "bg_tex_height", 256),
                slots, arrows, labels
        );
    }

    private static JeiCategorySpec.CustomRecipeDef parseJeiCustomRecipe(String categoryId, LuaTable t) throws org.squiddev.cobalt.LuaError {
        Map<String, List<String>> itemSlots = new LinkedHashMap<>();
        Map<String, JeiCategorySpec.FluidAmount> fluidSlots = new LinkedHashMap<>();
        if (t.rawget("slots") instanceof LuaTable st) {
            LuaValue k = Constants.NIL;
            while (true) {
                var next = st.next(k);
                k = next.first();
                if (k.isNil()) break;
                String slotId = k.toString();
                LuaValue v = next.arg(2);
                if (v instanceof LuaTable vt && !vt.rawget("fluid").isNil()) {
                    fluidSlots.put(slotId, new JeiCategorySpec.FluidAmount(
                            LuaValueCodec.optString(vt, "fluid", "minecraft:water"),
                            LuaValueCodec.optInt(vt, "amount", 1000)
                    ));
                } else {
                    itemSlots.put(slotId, LuaValueCodec.toStringList(v));
                }
            }
        }
        List<String> posIn = LuaValueCodec.toStringList(t.rawget("inputs"));
        List<String> posOut = LuaValueCodec.toStringList(t.rawget("outputs"));
        if (posOut.isEmpty() && !t.rawget("output").isNil()) {
            posOut = LuaValueCodec.toStringList(t.rawget("output"));
        }
        Map<String, String> data = new LinkedHashMap<>();
        if (t.rawget("data") instanceof LuaTable dt) {
            for (var e : LuaValueCodec.tableToMap(dt).entrySet()) {
                data.put(e.getKey(), String.valueOf(e.getValue()));
            }
        }
        for (String shorthand : List.of("energy", "time", "ticks", "xp", "note")) {
            LuaValue v = t.rawget(shorthand);
            if (!v.isNil() && !data.containsKey(shorthand)) {
                data.put(shorthand, v.toString());
            }
        }
        return new JeiCategorySpec.CustomRecipeDef(
                LuaValueCodec.optString(t, "id", null),
                categoryId,
                itemSlots, fluidSlots, posIn, posOut, data,
                parseTextLabels(t.rawget("labels"))
        );
    }

    private static List<JeiCategorySpec.TextLabelSpec> parseTextLabels(LuaValue val) throws org.squiddev.cobalt.LuaError {
        List<JeiCategorySpec.TextLabelSpec> out = new ArrayList<>();
        if (val instanceof LuaTable lt) {
            for (int i = 1; i <= lt.length(); i++) {
                if (lt.rawget(i) instanceof LuaTable r) {
                    out.add(new JeiCategorySpec.TextLabelSpec(
                            LuaValueCodec.optInt(r, "x", 4),
                            LuaValueCodec.optInt(r, "y", 4),
                            LuaValueCodec.optString(r, "text", ""),
                            !r.rawget("color").isNil() ? TextBridge.parseColorInt(r.rawget("color").toString(), 0x404040) : 0,
                            LuaValueCodec.optBool(r, "shadow", false),
                            LuaValueCodec.optBool(r, "centered", false)
                    ));
                }
            }
        }
        return out;
    }
}
