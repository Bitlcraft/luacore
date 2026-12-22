package com.luacore.runtime.dsl;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.*;

/**
 * Declarative Recipe Schema IR — loadable from Java, JSON, or Lua scripts!
 *
 * Because each field carries its semantic role (INPUT / OUTPUT / FLUID / CHANCE_OUTPUT / OTHER),
 * LuaCore automatically supports:
 *  - Typed Lua recipe builders (`recipes.custom_type("create:crushing", { ... })`)
 *  - Bulk `replace_input`, `replace_output`, and predicate recipe filtering
 *  - Zero-effort LuaLS (`---@meta`) autocomplete generation for modded recipes!
 */
public final class RecipeSchema {
    public enum Role {
        INPUT_ITEM,
        INPUT_COUNTED_ITEM,
        INPUT_ITEM_LIST,
        OUTPUT_ITEM,
        OUTPUT_CHANCE_LIST,
        OUTPUT_WRAPPED_CHANCE_LIST,
        INPUT_FLUID,
        OUTPUT_FLUID,
        NESTED_RECIPES,
        INT,
        FLOAT,
        BOOL,
        STRING,
        JSON
    }

    public record Field(
            String luaKey,
            String jsonKey,
            Role role,
            boolean required,
            Object defaultValue,
            String description
    ) {
        public Field {
            luaKey = Objects.requireNonNull(luaKey, "luaKey").trim();
            jsonKey = (jsonKey == null || jsonKey.isBlank()) ? luaKey : jsonKey.trim();
            role = Objects.requireNonNull(role, "role");
        }
    }

    private final String recipeTypeId;
    private final String description;
    private final List<Field> fields;
    private final Map<String, Field> byLuaKey;

    public RecipeSchema(String recipeTypeId, String description, List<Field> fields) {
        this.recipeTypeId = ItemSpec.normalizeId(recipeTypeId);
        this.description = description == null ? "" : description;
        this.fields = List.copyOf(fields);
        Map<String, Field> map = new LinkedHashMap<>();
        for (Field f : fields) {
            map.put(f.luaKey(), f);
        }
        this.byLuaKey = Collections.unmodifiableMap(map);
    }

    public String recipeTypeId() {
        return recipeTypeId;
    }

    public String description() {
        return description;
    }

    public List<Field> fields() {
        return fields;
    }

    public Field field(String luaKey) {
        return byLuaKey.get(luaKey);
    }

    /**
     * Compiles a Lua-supplied configuration map into a standard Minecraft datapack Recipe JSON object.
     */
    public JsonObject serialize(Map<String, Object> inputValues) {
        JsonObject root = new JsonObject();
        root.addProperty("type", recipeTypeId);

        for (Field field : fields) {
            Object raw = inputValues.containsKey(field.luaKey())
                    ? inputValues.get(field.luaKey())
                    : field.defaultValue();

            if (raw == null) {
                if (field.required()) {
                    throw new IllegalArgumentException(
                            "Missing required field '" + field.luaKey() + "' for recipe schema '" + recipeTypeId + "'");
                }
                continue;
            }

            root.add(field.jsonKey(), encodeFieldValue(field.role(), raw));
        }
        return root;
    }

    /**
     * Replaces matching item/tag IDs in all INPUT or OUTPUT fields of a recipe JSON governed by this schema.
     */
    public boolean replaceInJson(JsonObject recipeJson, boolean replaceInputs, String targetId, String replacementId) {
        boolean changed = false;
        String normTarget = normalizeMatchToken(targetId);
        String normReplacement = normalizeMatchToken(replacementId);

        for (Field field : fields) {
            boolean matchesSide = replaceInputs
                    ? (field.role() == Role.INPUT_ITEM || field.role() == Role.INPUT_COUNTED_ITEM || field.role() == Role.INPUT_ITEM_LIST)
                    : (field.role() == Role.OUTPUT_ITEM || field.role() == Role.OUTPUT_CHANCE_LIST || field.role() == Role.OUTPUT_WRAPPED_CHANCE_LIST);
            if (!matchesSide || !recipeJson.has(field.jsonKey())) {
                continue;
            }
            if (replaceTokenRecursive(recipeJson.get(field.jsonKey()), normTarget, normReplacement)) {
                changed = true;
            }
        }
        return changed;
    }

    private static boolean replaceTokenRecursive(JsonElement el, String target, String replacement) {
        if (el == null) {
            return false;
        }
        if (el.isJsonObject()) {
            JsonObject obj = el.getAsJsonObject();
            boolean changed = false;
            boolean targetIsTag = target.startsWith("#");
            boolean replIsTag = replacement.startsWith("#");
            String targetBare = targetIsTag ? target.substring(1) : target;
            String replBare = replIsTag ? replacement.substring(1) : replacement;

            for (String key : List.of("item", "id", "tag")) {
                if (obj.has(key) && obj.get(key).isJsonPrimitive()) {
                    String current = ItemSpec.normalizeId(obj.get(key).getAsString());
                    boolean isTagKey = key.equals("tag");
                    if (isTagKey == targetIsTag && current.equals(targetBare)) {
                        obj.remove(key);
                        obj.addProperty(replIsTag ? "tag" : (key.equals("id") ? "id" : "item"), replBare);
                        changed = true;
                    }
                }
            }
            for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
                if (entry.getValue().isJsonObject() || entry.getValue().isJsonArray()) {
                    if (replaceTokenRecursive(entry.getValue(), target, replacement)) {
                        changed = true;
                    }
                }
            }
            return changed;
        }
        if (el.isJsonArray()) {
            boolean changed = false;
            for (JsonElement child : el.getAsJsonArray()) {
                if (replaceTokenRecursive(child, target, replacement)) {
                    changed = true;
                }
            }
            return changed;
        }
        return false;
    }

    private static String normalizeMatchToken(String token) {
        String trimmed = token.trim().toLowerCase(Locale.ROOT);
        if (trimmed.startsWith("#")) {
            return "#" + ItemSpec.normalizeId(trimmed.substring(1));
        }
        return ItemSpec.normalizeId(trimmed);
    }

    @SuppressWarnings("unchecked")
    private static JsonElement encodeFieldValue(Role role, Object value) {
        return switch (role) {
            case INPUT_ITEM -> encodeIngredient(value, false);
            case INPUT_COUNTED_ITEM -> encodeIngredient(value, true);
            case INPUT_ITEM_LIST -> {
                JsonArray arr = new JsonArray();
                if (value instanceof Iterable<?> iter) {
                    for (Object item : iter) {
                        arr.add(encodeIngredient(item, false));
                    }
                } else {
                    arr.add(encodeIngredient(value, false));
                }
                yield arr;
            }
            case OUTPUT_ITEM -> encodeItemStack(value, false, true);
            case OUTPUT_CHANCE_LIST -> {
                JsonArray arr = new JsonArray();
                if (value instanceof Iterable<?> iter) {
                    for (Object item : iter) {
                        arr.add(encodeItemStack(item, true, false));
                    }
                } else {
                    arr.add(encodeItemStack(value, true, false));
                }
                yield arr;
            }
            case OUTPUT_WRAPPED_CHANCE_LIST -> {
                JsonArray arr = new JsonArray();
                if (value instanceof Iterable<?> iter) {
                    for (Object item : iter) {
                        arr.add(encodeWrappedItemStack(item));
                    }
                } else {
                    arr.add(encodeWrappedItemStack(value));
                }
                yield arr;
            }
            case INPUT_FLUID, OUTPUT_FLUID -> encodeFluid(value);
            case NESTED_RECIPES, JSON -> toJsonElement(value);
            case INT -> new JsonPrimitive(((Number) value).intValue());
            case FLOAT -> new JsonPrimitive(((Number) value).doubleValue());
            case BOOL -> new JsonPrimitive(Boolean.TRUE.equals(value));
            case STRING -> new JsonPrimitive(String.valueOf(value));
        };
    }

    private static JsonElement encodeIngredient(Object value, boolean alwaysIncludeCount) {
        if (value instanceof JsonElement je) {
            return je;
        }
        if (value instanceof Map<?, ?> map) {
            return toJsonElement(map);
        }
        IngredientSpec spec = IngredientSpec.parse(String.valueOf(value));
        JsonObject obj = new JsonObject();
        if (spec instanceof IngredientSpec.TagRef tag) {
            obj.addProperty("tag", tag.tagId());
        } else if (spec instanceof IngredientSpec.ItemRef item) {
            obj.addProperty("item", item.item().id());
        } else {
            obj.addProperty("item", ItemSpec.normalizeId(String.valueOf(value)));
        }
        if (alwaysIncludeCount || spec.count() > 1) {
            obj.addProperty("count", spec.count());
        }
        return obj;
    }

    private static JsonElement encodeWrappedItemStack(Object value) {
        JsonObject stack = encodeItemStack(value, false, true).getAsJsonObject();
        JsonObject wrapper = new JsonObject();
        wrapper.add("item", stack);
        if (value instanceof Map<?, ?> map && map.containsKey("chance")) {
            wrapper.addProperty("chance", ((Number) map.get("chance")).doubleValue());
        } else if (!(value instanceof JsonElement) && !(value instanceof Map<?, ?>)) {
            ItemSpec spec = ItemSpec.parse(String.valueOf(value));
            if (spec.chance() < 1.0) {
                wrapper.addProperty("chance", spec.chance());
            }
        }
        return wrapper;
    }

    private static JsonElement encodeItemStack(Object value, boolean allowChance, boolean alwaysIncludeCount) {
        if (value instanceof JsonElement je) {
            return je;
        }
        if (value instanceof Map<?, ?> map) {
            JsonObject obj = new JsonObject();
            Object itemObj = map.containsKey("item") ? map.get("item") : map.get("id");
            if (itemObj != null) {
                ItemSpec spec = ItemSpec.parse(String.valueOf(itemObj));
                obj.addProperty("id", spec.id());
                int count = map.containsKey("count") ? ((Number) map.get("count")).intValue() : spec.count();
                if (alwaysIncludeCount || count > 1) {
                    obj.addProperty("count", count);
                }
            }
            if (allowChance && map.containsKey("chance")) {
                obj.addProperty("chance", ((Number) map.get("chance")).doubleValue());
            }
            return obj;
        }
        ItemSpec spec = ItemSpec.parse(String.valueOf(value));
        JsonObject obj = new JsonObject();
        obj.addProperty("id", spec.id());
        if (alwaysIncludeCount || spec.count() > 1) {
            obj.addProperty("count", spec.count());
        }
        if (allowChance && spec.chance() < 1.0) {
            obj.addProperty("chance", spec.chance());
        }
        return obj;
    }

    private static JsonElement encodeFluid(Object value) {
        if (value instanceof JsonElement je) {
            return je;
        }
        if (value instanceof Map<?, ?> map) {
            JsonObject obj = new JsonObject();
            Object fluidObj = map.containsKey("fluid") ? map.get("fluid") : map.get("id");
            if (fluidObj != null) {
                String str = String.valueOf(fluidObj).trim();
                if (str.startsWith("#")) {
                    obj.addProperty("tag", ItemSpec.normalizeId(str.substring(1)));
                } else {
                    obj.addProperty("id", ItemSpec.normalizeId(str));
                }
            }
            int amount = map.containsKey("amount") ? ((Number) map.get("amount")).intValue() : 1000;
            obj.addProperty("amount", amount);
            return obj;
        }
        JsonObject obj = new JsonObject();
        obj.addProperty("id", ItemSpec.normalizeId(String.valueOf(value)));
        obj.addProperty("amount", 1000);
        return obj;
    }

    public static JsonElement toJsonElement(Object value) {
        if (value == null) {
            return com.google.gson.JsonNull.INSTANCE;
        }
        if (value instanceof JsonElement je) {
            return je;
        }
        if (value instanceof Boolean b) {
            return new JsonPrimitive(b);
        }
        if (value instanceof Number n) {
            return new JsonPrimitive(n);
        }
        if (value instanceof String s) {
            return new JsonPrimitive(s);
        }
        if (value instanceof Map<?, ?> map) {
            JsonObject obj = new JsonObject();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                obj.add(String.valueOf(entry.getKey()), toJsonElement(entry.getValue()));
            }
            return obj;
        }
        if (value instanceof Iterable<?> iter) {
            JsonArray arr = new JsonArray();
            for (Object item : iter) {
                arr.add(toJsonElement(item));
            }
            return arr;
        }
        return new JsonPrimitive(String.valueOf(value));
    }
}
