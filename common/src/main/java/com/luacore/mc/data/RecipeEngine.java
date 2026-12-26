package com.luacore.mc.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.content.ContentManager;
import com.luacore.mc.content.LuaCoreDataComponents;
import com.luacore.mc.pack.VirtualPackManager;
import com.luacore.mc.platform.PlatformServices;
import com.luacore.runtime.dsl.IngredientSpec;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.dsl.RecipeSchema;
import com.luacore.runtime.vm.LuaCoreRuntime;
import com.luacore.runtime.vm.LuaValueCodec;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.squiddev.cobalt.*;
import org.squiddev.cobalt.function.LibFunction;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Full-featured Recipe Engine for Minecraft 1.21.1 (`data/<ns>/recipe/<path>.json` singular directory!).
 *
 * Supports:
 *  - All vanilla crafting/cooking/stonecutting/smithing recipes
 *  - Arbitrary `custom(json_table)` recipes
 *  - Declarative Lua & JSON `RecipeSchema` registration + execution (`use_schema`)
 *  - Uniform `#tag` syntax everywhere (never forces `Ingredient.of('#tag')` boilerplate)
 *  - Bulk `remove(filter)`, `replace_input(filter, from, to)`, `replace_output(filter, from, to)`
 *  - Recipe modifiers (`id`, `stage`, `xp`, `time`, `keep`, `damage`, `no_mirror`, `no_shrink`)
 */
public final class RecipeEngine {
    public record RecipeFilter(
            String id,
            String type,
            String mod,
            String input,
            String output,
            boolean matchAll
    ) {}

    public record ReplaceOp(RecipeFilter filter, boolean isInput, String target, String replacement) {}

    public record StagedRecipeRule(String recipeId, String stage) {}

    private final LuaCoreRuntime runtime;
    private final VirtualPackManager virtualPacks;
    private final AtomicInteger autoIdCounter = new AtomicInteger(1);

    private final List<RecipeFilter> removals = new CopyOnWriteArrayList<>();
    private final List<ReplaceOp> replacements = new CopyOnWriteArrayList<>();
    private final List<StagedRecipeRule> stagedRules = new CopyOnWriteArrayList<>();
    private final Map<String, List<String>> keepRules = new LinkedHashMap<>();
    private final Map<String, List<String>> damageRules = new LinkedHashMap<>();
    private final Map<String, JsonObject> generatedRecipes = new LinkedHashMap<>();

    public RecipeEngine(LuaCoreRuntime runtime, VirtualPackManager virtualPacks) {
        this.runtime = runtime;
        this.virtualPacks = virtualPacks;
    }

    public void reset() {
        autoIdCounter.set(1);
        removals.clear();
        replacements.clear();
        stagedRules.clear();
        keepRules.clear();
        damageRules.clear();
        generatedRecipes.clear();
    }

    public List<String> keepIngredientsFor(String recipeId) {
        return keepRules.getOrDefault(ItemSpec.normalizeId(recipeId), List.of());
    }

    public List<String> damageIngredientsFor(String recipeId) {
        return damageRules.getOrDefault(ItemSpec.normalizeId(recipeId), List.of());
    }

    public String requiredStageForRecipe(String recipeId) {
        String norm = ItemSpec.normalizeId(recipeId);
        for (StagedRecipeRule rule : stagedRules) {
            if (rule.recipeId().equals(norm)) {
                return rule.stage();
            }
        }
        return null;
    }

    public List<RecipeFilter> removals() { return removals; }
    public List<ReplaceOp> replacements() { return replacements; }
    public List<StagedRecipeRule> stagedRules() { return stagedRules; }
    public Map<String, JsonObject> generatedRecipes() { return Collections.unmodifiableMap(generatedRecipes); }

    /**
     * Applies LuaCore's recipe removals, input/output replacements, and generated recipes
     * directly onto Minecraft's RecipeManager JSON map (cross-loader, runs on boot & reload!).
     */
    public void applyToRecipeMap(Map<ResourceLocation, JsonElement> recipeMap) {
        if (recipeMap == null) return;

        int removedCount = 0;
        if (!removals.isEmpty()) {
            Iterator<Map.Entry<ResourceLocation, JsonElement>> it = recipeMap.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<ResourceLocation, JsonElement> entry = it.next();
                if (!entry.getValue().isJsonObject()) continue;
                JsonObject obj = entry.getValue().getAsJsonObject();
                String idStr = entry.getKey().toString();
                for (RecipeFilter filter : removals) {
                    if (matchesFilter(idStr, obj, filter)) {
                        it.remove();
                        removedCount++;
                        break;
                    }
                }
            }
        }

        int replacedCount = 0;
        if (!replacements.isEmpty()) {
            for (Map.Entry<ResourceLocation, JsonElement> entry : recipeMap.entrySet()) {
                if (!entry.getValue().isJsonObject()) continue;
                JsonObject obj = entry.getValue().getAsJsonObject();
                String idStr = entry.getKey().toString();
                for (ReplaceOp op : replacements) {
                    if (matchesFilter(idStr, obj, op.filter())) {
                        if (replaceInRecipeJson(obj, op.isInput(), op.target(), op.replacement())) {
                            replacedCount++;
                        }
                    }
                }
            }
        }

        int addedCount = 0;
        for (Map.Entry<String, JsonObject> gen : generatedRecipes.entrySet()) {
            ResourceLocation rl = LuaCoreConstants.parseId(gen.getKey());
            recipeMap.put(rl, gen.getValue().deepCopy());
            addedCount++;
        }

        if (addedCount > 0 || removedCount > 0 || replacedCount > 0) {
            LuaCoreConstants.LOG.info("Applied LuaCore recipes: +{} added, -{} removed, ~{} modified.",
                    addedCount, removedCount, replacedCount);
        }
    }

    private static boolean matchesFilter(String recipeId, JsonObject json, RecipeFilter f) {
        if (f.matchAll()) return true;
        if (f.id() != null && !recipeId.equals(ItemSpec.normalizeId(f.id()))) return false;
        if (f.mod() != null) {
            String ns = recipeId.contains(":") ? recipeId.substring(0, recipeId.indexOf(':')) : "minecraft";
            if (!ns.equalsIgnoreCase(f.mod())) return false;
        }
        if (f.type() != null) {
            String t = json.has("type") ? ItemSpec.normalizeId(json.get("type").getAsString()) : "";
            if (!t.equals(ItemSpec.normalizeId(f.type()))) return false;
        }
        if (f.output() != null) {
            String targetOut = ItemSpec.normalizeId(f.output());
            String outId = extractResultItemId(json);
            if (!targetOut.equals(outId)) return false;
        }
        if (f.input() != null) {
            if (!jsonContainsInput(json, f.input())) return false;
        }
        return true;
    }

    private static String extractResultItemId(JsonObject json) {
        JsonElement res = json.get("result");
        if (res == null) return "";
        if (res.isJsonPrimitive()) return ItemSpec.normalizeId(res.getAsString());
        if (res.isJsonObject()) {
            JsonObject ro = res.getAsJsonObject();
            if (ro.has("id")) return ItemSpec.normalizeId(ro.get("id").getAsString());
            if (ro.has("item")) return ItemSpec.normalizeId(ro.get("item").getAsString());
        }
        return "";
    }

    private static boolean jsonContainsInput(JsonObject json, String token) {
        String norm = token.trim().toLowerCase(Locale.ROOT);
        boolean isTag = norm.startsWith("#");
        String bare = ItemSpec.normalizeId(isTag ? norm.substring(1) : norm);
        for (String key : List.of("ingredient", "ingredients", "key", "base", "addition", "template")) {
            if (json.has(key) && elementMatchesItemOrTag(json.get(key), isTag, bare)) {
                return true;
            }
        }
        return false;
    }

    private static boolean elementMatchesItemOrTag(JsonElement el, boolean isTag, String bareId) {
        if (el == null) return false;
        if (el.isJsonObject()) {
            JsonObject o = el.getAsJsonObject();
            String matchKey = isTag ? "tag" : "item";
            if (o.has(matchKey) && o.get(matchKey).isJsonPrimitive()
                    && ItemSpec.normalizeId(o.get(matchKey).getAsString()).equals(bareId)) {
                return true;
            }
            for (var e : o.entrySet()) {
                if (elementMatchesItemOrTag(e.getValue(), isTag, bareId)) return true;
            }
        } else if (el.isJsonArray()) {
            for (JsonElement child : el.getAsJsonArray()) {
                if (elementMatchesItemOrTag(child, isTag, bareId)) return true;
            }
        }
        return false;
    }

    private static boolean replaceInRecipeJson(JsonObject json, boolean isInput, String target, String replacement) {
        String normT = target.trim().toLowerCase(Locale.ROOT);
        boolean targetTag = normT.startsWith("#");
        String targetBare = ItemSpec.normalizeId(targetTag ? normT.substring(1) : normT);

        String normR = replacement.trim().toLowerCase(Locale.ROOT);
        boolean replTag = normR.startsWith("#");
        String replBare = ItemSpec.normalizeId(replTag ? normR.substring(1) : normR);

        List<String> keys = isInput
                ? List.of("ingredient", "ingredients", "key", "base", "addition", "template")
                : List.of("result", "results");
        boolean changed = false;
        for (String k : keys) {
            if (json.has(k) && replaceRecursive(json.get(k), targetTag, targetBare, replTag, replBare, !isInput)) {
                changed = true;
            }
        }
        return changed;
    }

    private static boolean replaceRecursive(JsonElement el, boolean targetTag, String targetBare,
                                            boolean replTag, String replBare, boolean isResult) {
        if (el == null) return false;
        if (el.isJsonObject()) {
            JsonObject o = el.getAsJsonObject();
            boolean changed = false;
            String oldKey = targetTag ? "tag" : (isResult && o.has("id") ? "id" : "item");
            if (o.has(oldKey) && o.get(oldKey).isJsonPrimitive()
                    && ItemSpec.normalizeId(o.get(oldKey).getAsString()).equals(targetBare)) {
                o.remove(oldKey);
                o.addProperty(replTag ? "tag" : (isResult ? "id" : "item"), replBare);
                changed = true;
            }
            for (var e : o.entrySet()) {
                if (e.getValue().isJsonObject() || e.getValue().isJsonArray()) {
                    if (replaceRecursive(e.getValue(), targetTag, targetBare, replTag, replBare, isResult)) {
                        changed = true;
                    }
                }
            }
            return changed;
        }
        if (el.isJsonArray()) {
            boolean changed = false;
            for (JsonElement child : el.getAsJsonArray()) {
                if (replaceRecursive(child, targetTag, targetBare, replTag, replBare, isResult)) {
                    changed = true;
                }
            }
            return changed;
        }
        return false;
    }

    public void installLuaBindings() {
        LuaTable tbl = new LuaTable();

        // recipes.shaped({ output = "3x minecraft:stone", pattern = {"ABA", " B "}, key = { A = "#c:ingots/iron", B = "minecraft:stick" }, id = "...", stage = "..." })
        // Also supports positional: recipes.shaped(output, pattern, key, [opts])
        tbl.rawset("shaped", LibFunction.createV((s, args) -> {
            String output;
            List<String> pattern;
            Map<String, Object> keyMap;
            LuaTable opts = null;

            if (args.count() == 1 && args.arg(1) instanceof LuaTable cfg) {
                output = cfg.rawget("output").checkString();
                pattern = LuaValueCodec.toStringList(cfg.rawget("pattern"));
                keyMap = LuaValueCodec.tableToMap(cfg.rawget("key").checkTable());
                opts = cfg;
            } else {
                output = args.arg(1).checkString();
                pattern = LuaValueCodec.toStringList(args.arg(2));
                keyMap = LuaValueCodec.tableToMap(args.arg(3).checkTable());
                if (args.count() >= 4 && args.arg(4) instanceof LuaTable o) opts = o;
            }

            JsonObject json = new JsonObject();
            json.addProperty("type", "minecraft:crafting_shaped");
            JsonArray patArr = new JsonArray();
            pattern.forEach(patArr::add);
            json.add("pattern", patArr);

            JsonObject keys = new JsonObject();
            for (Map.Entry<String, Object> entry : keyMap.entrySet()) {
                keys.add(entry.getKey(), encodeIngredientJson(String.valueOf(entry.getValue())));
            }
            json.add("key", keys);
            json.add("result", encodeResultJson(output));

            String id = registerGeneratedRecipe("shaped", json, opts);
            return ValueFactory.valueOf(id);
        }));

        // recipes.shapeless({ output = "...", inputs = {"...", "3x ..."} }) OR positional (output, inputs, [opts])
        tbl.rawset("shapeless", LibFunction.createV((s, args) -> {
            String output;
            List<String> inputs;
            LuaTable opts = null;

            if (args.count() == 1 && args.arg(1) instanceof LuaTable cfg) {
                output = cfg.rawget("output").checkString();
                inputs = LuaValueCodec.toStringList(cfg.rawget("inputs"));
                opts = cfg;
            } else {
                output = args.arg(1).checkString();
                inputs = LuaValueCodec.toStringList(args.arg(2));
                if (args.count() >= 3 && args.arg(3) instanceof LuaTable o) opts = o;
            }

            JsonObject json = new JsonObject();
            json.addProperty("type", "minecraft:crafting_shapeless");
            JsonArray ingArr = new JsonArray();
            for (String raw : inputs) {
                IngredientSpec spec = IngredientSpec.parse(raw);
                for (int c = 0; c < spec.count(); c++) {
                    ingArr.add(encodeIngredientJson(stripCountPrefix(raw)));
                }
            }
            json.add("ingredients", ingArr);
            json.add("result", encodeResultJson(output));

            return ValueFactory.valueOf(registerGeneratedRecipe("shapeless", json, opts));
        }));

        // Cooking family
        tbl.rawset("smelting", createCookingFn("minecraft:smelting", 200));
        tbl.rawset("blasting", createCookingFn("minecraft:blasting", 100));
        tbl.rawset("smoking", createCookingFn("minecraft:smoking", 100));
        tbl.rawset("campfire", createCookingFn("minecraft:campfire_cooking", 600));

        // Stonecutting
        tbl.rawset("stonecutting", LibFunction.createV((s, args) -> {
            String output, input;
            LuaTable opts = null;
            if (args.count() == 1 && args.arg(1) instanceof LuaTable cfg) {
                output = cfg.rawget("output").checkString();
                input = cfg.rawget("input").checkString();
                opts = cfg;
            } else {
                output = args.arg(1).checkString();
                input = args.arg(2).checkString();
                if (args.count() >= 3 && args.arg(3) instanceof LuaTable o) opts = o;
            }
            JsonObject json = new JsonObject();
            json.addProperty("type", "minecraft:stonecutting");
            json.add("ingredient", encodeIngredientJson(input));
            json.add("result", encodeResultJson(output));
            return ValueFactory.valueOf(registerGeneratedRecipe("stonecutting", json, opts));
        }));

        // Smithing (1.21 4-arg transform)
        tbl.rawset("smithing", LibFunction.createV((s, args) -> {
            String output, template, base, addition;
            LuaTable opts = null;
            if (args.count() == 1 && args.arg(1) instanceof LuaTable cfg) {
                output = cfg.rawget("output").checkString();
                template = cfg.rawget("template").checkString();
                base = cfg.rawget("base").checkString();
                addition = cfg.rawget("addition").checkString();
                opts = cfg;
            } else {
                output = args.arg(1).checkString();
                template = args.arg(2).checkString();
                base = args.arg(3).checkString();
                addition = args.arg(4).checkString();
                if (args.count() >= 5 && args.arg(5) instanceof LuaTable o) opts = o;
            }
            JsonObject json = new JsonObject();
            json.addProperty("type", "minecraft:smithing_transform");
            json.add("template", encodeIngredientJson(template));
            json.add("base", encodeIngredientJson(base));
            json.add("addition", encodeIngredientJson(addition));
            json.add("result", encodeResultJson(output));
            return ValueFactory.valueOf(registerGeneratedRecipe("smithing", json, opts));
        }));

        // Raw custom JSON recipe (supports ANY modded datapack recipe!)
        tbl.rawset("custom", LibFunction.createV((s, args) -> {
            LuaTable cfg = args.arg(1).checkTable();
            JsonObject json = LuaValueCodec.toJson(cfg).getAsJsonObject();
            LuaTable opts = args.count() >= 2 && args.arg(2) instanceof LuaTable o ? o : cfg;
            return ValueFactory.valueOf(registerGeneratedRecipe("custom", json, opts));
        }));

        // Declarative Recipe Schema registration right from Lua!
        tbl.rawset("register_schema", LibFunction.create((s, typeVal, defVal) -> {
            String typeId = ItemSpec.normalizeId(typeVal.checkString());
            LuaTable def = defVal.checkTable();
            String desc = LuaValueCodec.optString(def, "description", "");
            List<RecipeSchema.Field> fields = new ArrayList<>();
            LuaTable fieldsTbl = def.rawget("fields").checkTable();
            for (int i = 1; i <= fieldsTbl.length(); i++) {
                LuaTable f = fieldsTbl.rawget(i).checkTable();
                String luaKey = f.rawget("key").checkString();
                String jsonKey = LuaValueCodec.optString(f, "json_key", luaKey);
                RecipeSchema.Role role = RecipeSchema.Role.valueOf(
                        LuaValueCodec.optString(f, "role", "JSON").toUpperCase(Locale.ROOT));
                boolean req = LuaValueCodec.optBool(f, "required", false);
                Object defaultVal = f.rawget("default").isNil() ? null : LuaValueCodec.toJava(f.rawget("default"));
                String fDesc = LuaValueCodec.optString(f, "description", "");
                fields.add(new RecipeSchema.Field(luaKey, jsonKey, role, req, defaultVal, fDesc));
            }
            runtime.recipeSchemas().register(new RecipeSchema(typeId, desc, fields));
            return Constants.TRUE;
        }));

        // Execute a registered declarative schema (`recipes.use_schema("create:crushing", { ... })`)
        tbl.rawset("use_schema", LibFunction.create((s, typeVal, cfgVal) -> {
            String typeId = ItemSpec.normalizeId(typeVal.checkString());
            RecipeSchema schema = runtime.recipeSchemas().get(typeId)
                    .orElseThrow(() -> new LuaError("Unknown recipe schema: " + typeId));
            LuaTable cfg = cfgVal.checkTable();
            JsonObject json = schema.serialize(LuaValueCodec.tableToMap(cfg));
            resolveDynamicOutputsInJson(json);
            return ValueFactory.valueOf(registerGeneratedRecipe(typeId.replace(':', '_'), json, cfg));
        }));

        // Bulk Removal & Replacement
        tbl.rawset("remove", LibFunction.create((s, filterVal) -> {
            parseFilters(filterVal, removals);
            return Constants.TRUE;
        }));
        tbl.rawset("replace_input", LibFunction.create((s, filterVal, fromVal, toVal) -> {
            List<RecipeFilter> fs = new ArrayList<>();
            parseFilters(filterVal, fs);
            for (RecipeFilter f : fs) {
                replacements.add(new ReplaceOp(f, true, fromVal.checkString(), toVal.checkString()));
            }
            return Constants.TRUE;
        }));
        tbl.rawset("replace_output", LibFunction.create((s, filterVal, fromVal, toVal) -> {
            List<RecipeFilter> fs = new ArrayList<>();
            parseFilters(filterVal, fs);
            for (RecipeFilter f : fs) {
                replacements.add(new ReplaceOp(f, false, fromVal.checkString(), toVal.checkString()));
            }
            return Constants.TRUE;
        }));

        // Dynamic crafting result modifier (e.g. preserving FE energy/NBT on tier upgrades!)
        tbl.rawset("modify_result", LibFunction.create((s, idVal, fnVal) -> {
            String fullId = ItemSpec.normalizeId(idVal.checkString());
            runtime.callbackRegistry().register(fullId, "modify_result", runtime.activeLoadingSide(),
                    fnVal.checkFunction(), runtime.activeChunkName());
            return Constants.TRUE;
        }));

        runtime.luacoreTable().rawset("recipes", tbl);
    }

    private LibFunction createCookingFn(String type, int defaultTime) {
        return LibFunction.createV((s, args) -> {
            String output, input;
            double xp = 0.1;
            int time = defaultTime;
            LuaTable opts = null;

            if (args.count() == 1 && args.arg(1) instanceof LuaTable cfg) {
                output = cfg.rawget("output").checkString();
                input = cfg.rawget("input").checkString();
                xp = LuaValueCodec.optDouble(cfg, "xp", 0.1);
                time = LuaValueCodec.optInt(cfg, "time", defaultTime);
                opts = cfg;
            } else {
                output = args.arg(1).checkString();
                input = args.arg(2).checkString();
                if (args.count() >= 3 && args.arg(3).isNumber()) xp = args.arg(3).toDouble();
                if (args.count() >= 4 && args.arg(4).isNumber()) time = args.arg(4).toInteger();
                if (args.count() >= 5 && args.arg(5) instanceof LuaTable o) opts = o;
            }

            JsonObject json = new JsonObject();
            json.addProperty("type", type);
            json.add("ingredient", encodeIngredientJson(input));
            json.add("result", encodeResultJson(output));
            json.addProperty("experience", xp);
            json.addProperty("cookingtime", time);
            return ValueFactory.valueOf(registerGeneratedRecipe(type.substring(type.indexOf(':') + 1), json, opts));
        });
    }

    private String registerGeneratedRecipe(String prefix, JsonObject json, LuaTable opts) throws LuaError {
        String customId = opts != null ? LuaValueCodec.optString(opts, "id", null) : null;
        String fullId = customId != null && !customId.isBlank()
                ? ItemSpec.normalizeId(customId)
                : LuaCoreConstants.MOD_ID + ":" + prefix + "_" + autoIdCounter.getAndIncrement();

        String stage = opts != null ? LuaValueCodec.optString(opts, "stage", null) : null;
        if (stage != null && !stage.isBlank()) {
            stagedRules.add(new StagedRecipeRule(fullId, stage));
        }
        if (opts != null) {
            List<String> keep = LuaValueCodec.toStringList(opts.rawget("keep"));
            if (!keep.isEmpty()) keepRules.put(fullId, keep);
            List<String> dmg = LuaValueCodec.toStringList(opts.rawget("damage"));
            if (!dmg.isEmpty()) damageRules.put(fullId, dmg);
            LuaValue modFn = opts.rawget("modify_result");
            if (!modFn.isNil() && modFn.type() == Constants.TFUNCTION) {
                runtime.callbackRegistry().register(fullId, "modify_result", runtime.activeLoadingSide(),
                        modFn, runtime.activeChunkName());
            }
        }

        // Remove LuaCore-only helper keys from custom JSON if present
        json.remove("id");
        json.remove("stage");
        json.remove("keep");
        json.remove("damage");
        json.remove("modify_result");

        generatedRecipes.put(fullId, json);
        String[] parts = fullId.split(":", 2);
        // MC 1.21 uses singular `recipe/`!
        virtualPacks.putDataJson("data/" + parts[0] + "/recipe/" + parts[1] + ".json", json);
        return fullId;
    }

    private static void parseFilters(LuaValue val, List<RecipeFilter> sink) throws LuaError {
        if (val instanceof LuaTable tbl) {
            if (LuaValueCodec.isSequentialArray(tbl)) {
                for (int i = 1; i <= tbl.length(); i++) {
                    parseFilters(tbl.rawget(i), sink);
                }
                return;
            }
            String id = LuaValueCodec.optString(tbl, "id", null);
            String type = LuaValueCodec.optString(tbl, "type", null);
            String mod = LuaValueCodec.optString(tbl, "mod", null);
            String input = LuaValueCodec.optString(tbl, "input", null);
            String output = LuaValueCodec.optString(tbl, "output", null);
            boolean all = id == null && type == null && mod == null && input == null && output == null;
            sink.add(new RecipeFilter(id, type, mod, input, output, all));
        } else if (val.isString()) {
            sink.add(new RecipeFilter(val.toString(), null, null, null, null, false));
        }
    }

    public static JsonObject encodeIngredientJson(String raw) {
        IngredientSpec spec = IngredientSpec.parse(raw);
        if (spec instanceof IngredientSpec.TagRef tag) {
            JsonObject obj = new JsonObject();
            obj.addProperty("tag", tag.tagId());
            return obj;
        }
        String logicalId = (spec instanceof IngredientSpec.ItemRef item)
                ? item.item().id()
                : ItemSpec.normalizeId(raw);
        ResourceLocation rl = LuaCoreConstants.parseId(logicalId);
        if (BuiltInRegistries.ITEM.containsKey(rl)) {
            JsonObject obj = new JsonObject();
            obj.addProperty("item", logicalId);
            return obj;
        }

        // Dynamic Carrier item (Server Plugin Mode / Zero-Restart) -> emit loader-native Component Ingredient
        // so BOTH crafting matches exact `luacore:dynamic_id` AND JEI displays the real custom icon & name!
        String carrierId = resolveIngredientItemId(logicalId);
        if (!carrierId.equals(logicalId)) {
            JsonObject comps = new JsonObject();
            comps.addProperty("luacore:dynamic_id", logicalId);
            comps.addProperty("minecraft:custom_model_data", ContentManager.computeCustomModelData(logicalId));

            String loader = PlatformServices.INSTANCE.loaderName();
            if ("neoforge".equalsIgnoreCase(loader)) {
                JsonObject obj = new JsonObject();
                obj.addProperty("type", "neoforge:components");
                obj.addProperty("items", carrierId);
                obj.add("components", comps);
                obj.addProperty("strict", false);
                return obj;
            } else if ("fabric".equalsIgnoreCase(loader)) {
                JsonObject obj = new JsonObject();
                obj.addProperty("fabric:type", "fabric:components");
                JsonObject base = new JsonObject();
                base.addProperty("item", carrierId);
                obj.add("base", base);
                obj.add("components", comps);
                return obj;
            }
        }
        JsonObject obj = new JsonObject();
        obj.addProperty("item", carrierId);
        return obj;
    }

    private static String resolveIngredientItemId(String id) {
        ResourceLocation rl = LuaCoreConstants.parseId(id);
        if (BuiltInRegistries.ITEM.containsKey(rl)) {
            return id;
        }
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null) {
            var itemDef = mod.contentManager().getItemDef(id);
            if (itemDef.isPresent()) {
                Item carrier = LuaCoreDataComponents.carrierItemFor(itemDef.get().itemType());
                if (carrier != null) return BuiltInRegistries.ITEM.getKey(carrier).toString();
            }
            if (mod.contentManager().getBlockDef(id).isPresent()) {
                Item carrier = LuaCoreDataComponents.carrierItemFor("basic");
                if (carrier != null) return BuiltInRegistries.ITEM.getKey(carrier).toString();
            }
        }
        return id;
    }

    public static JsonObject encodeResultJson(String raw) {
        ItemSpec spec = ItemSpec.parse(raw);
        ResourceLocation rl = LuaCoreConstants.parseId(spec.id());
        if (!BuiltInRegistries.ITEM.containsKey(rl)) {
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            if (mod != null) {
                ItemStack dyn = mod.contentManager().createDynamicItemStack(spec.id(), spec.count());
                if (!dyn.isEmpty()) {
                    var encoded = ItemStack.CODEC.encodeStart(JsonOps.INSTANCE, dyn).result();
                    if (encoded.isPresent() && encoded.get().isJsonObject()) {
                        return encoded.get().getAsJsonObject();
                    }
                }
            }
        }
        JsonObject obj = new JsonObject();
        obj.addProperty("id", spec.id());
        if (spec.count() > 1) {
            obj.addProperty("count", spec.count());
        }
        return obj;
    }

    private static void resolveDynamicOutputsInJson(JsonElement el) {
        if (el == null) return;
        if (el.isJsonObject()) {
            JsonObject obj = el.getAsJsonObject();
            if (obj.has("id") && obj.get("id").isJsonPrimitive() && !obj.has("components")) {
                String rawId = ItemSpec.normalizeId(obj.get("id").getAsString());
                ResourceLocation rl = LuaCoreConstants.parseId(rawId);
                if (!BuiltInRegistries.ITEM.containsKey(rl)) {
                    LuaCoreMod mod = LuaCoreMod.getOrNull();
                    if (mod != null) {
                        int count = obj.has("count") && obj.get("count").isJsonPrimitive() ? obj.get("count").getAsInt() : 1;
                        ItemStack dyn = mod.contentManager().createDynamicItemStack(rawId, count);
                        if (!dyn.isEmpty()) {
                            var encoded = ItemStack.CODEC.encodeStart(JsonOps.INSTANCE, dyn).result();
                            if (encoded.isPresent() && encoded.get().isJsonObject()) {
                                JsonObject enc = encoded.get().getAsJsonObject();
                                JsonElement savedChance = obj.get("chance");
                                obj.entrySet().clear();
                                for (var entry : enc.entrySet()) {
                                    obj.add(entry.getKey(), entry.getValue());
                                }
                                if (savedChance != null) {
                                    obj.add("chance", savedChance);
                                }
                                return;
                            }
                        }
                    }
                }
            }
            for (var entry : obj.entrySet()) {
                if (entry.getValue().isJsonObject() || entry.getValue().isJsonArray()) {
                    resolveDynamicOutputsInJson(entry.getValue());
                }
            }
        } else if (el.isJsonArray()) {
            for (JsonElement child : el.getAsJsonArray()) {
                resolveDynamicOutputsInJson(child);
            }
        }
    }

    private static String stripCountPrefix(String raw) {
        return raw.trim().replaceFirst("^\\d+\\s*[xX]\\s+", "");
    }
}
