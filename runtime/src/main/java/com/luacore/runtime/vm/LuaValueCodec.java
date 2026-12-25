package com.luacore.runtime.vm;

import com.google.gson.*;
import org.squiddev.cobalt.*;

import java.util.*;

/**
 * Bidirectional converter between Cobalt LuaValues, standard Java collections, Gson JsonElements,
 * and strongly-typed NBT hints (eliminating JS/Rhino double-vs-int and Java overload pitfalls).
 */
public final class LuaValueCodec {
    public enum NbtKind {
        BYTE, SHORT, INT, LONG, FLOAT, DOUBLE, BYTE_ARRAY, INT_ARRAY, LONG_ARRAY, UUID
    }

    public record NbtTypedValue(NbtKind kind, Object value) {}

    private LuaValueCodec() {}

    public static LuaValue javaToLua(Object value) throws LuaError {
        return toLua(value);
    }

    public static LuaValue toLua(Object value) throws LuaError {
        if (value == null) {
            return Constants.NIL;
        }
        if (value instanceof LuaValue lv) {
            return lv;
        }
        if (value instanceof Boolean b) {
            return ValueFactory.valueOf(b);
        }
        if (value instanceof Integer i) {
            return ValueFactory.valueOf(i);
        }
        if (value instanceof Short s) {
            return ValueFactory.valueOf(s.intValue());
        }
        if (value instanceof Byte b) {
            return ValueFactory.valueOf(b.intValue());
        }
        if (value instanceof Number n) {
            return ValueFactory.valueOf(n.doubleValue());
        }
        if (value instanceof CharSequence cs) {
            return LuaUtf8.toLua(cs.toString());
        }
        if (value instanceof JsonElement je) {
            return jsonToLua(je);
        }
        if (value instanceof Map<?, ?> map) {
            LuaTable table = new LuaTable();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                table.rawset(toLua(entry.getKey()), toLua(entry.getValue()));
            }
            return table;
        }
        if (value instanceof Iterable<?> iter) {
            LuaTable table = new LuaTable();
            int idx = 1;
            for (Object item : iter) {
                table.rawset(idx++, toLua(item));
            }
            return table;
        }
        if (value.getClass().isArray()) {
            LuaTable table = new LuaTable();
            int len = java.lang.reflect.Array.getLength(value);
            for (int i = 0; i < len; i++) {
                table.rawset(i + 1, toLua(java.lang.reflect.Array.get(value, i)));
            }
            return table;
        }
        return ValueFactory.userdataOf(value);
    }

    public static LuaValue jsonToLua(JsonElement el) throws LuaError {
        if (el == null || el.isJsonNull()) {
            return Constants.NIL;
        }
        if (el.isJsonPrimitive()) {
            JsonPrimitive p = el.getAsJsonPrimitive();
            if (p.isBoolean()) return ValueFactory.valueOf(p.getAsBoolean());
            if (p.isNumber()) return ValueFactory.valueOf(p.getAsDouble());
            return LuaUtf8.toLua(p.getAsString());
        }
        if (el.isJsonArray()) {
            LuaTable tbl = new LuaTable();
            JsonArray arr = el.getAsJsonArray();
            for (int i = 0; i < arr.size(); i++) {
                tbl.rawset(i + 1, jsonToLua(arr.get(i)));
            }
            return tbl;
        }
        if (el.isJsonObject()) {
            LuaTable tbl = new LuaTable();
            for (Map.Entry<String, JsonElement> entry : el.getAsJsonObject().entrySet()) {
                tbl.rawset(LuaUtf8.toLua(entry.getKey()), jsonToLua(entry.getValue()));
            }
            return tbl;
        }
        return Constants.NIL;
    }

    public static Object toJava(LuaValue value) throws LuaError {
        if (value == null || value.isNil()) {
            return null;
        }
        return switch (value.type()) {
            case Constants.TBOOLEAN -> value.toBoolean();
            case Constants.TINT -> value.toInteger();
            case Constants.TNUMBER -> {
                double d = value.toDouble();
                if (Double.isFinite(d) && d == Math.rint(d) && d >= Integer.MIN_VALUE && d <= Integer.MAX_VALUE) {
                    yield (int) d;
                }
                yield d;
            }
            case Constants.TSTRING -> LuaUtf8.toJava(value);
            case Constants.TUSERDATA -> ((LuaUserdata) value).toUserdata();
            case Constants.TTABLE -> tableToJava((LuaTable) value);
            default -> value;
        };
    }

    public static Object tableToJava(LuaTable table) throws LuaError {
        if (isSequentialArray(table)) {
            int len = table.length();
            List<Object> list = new ArrayList<>(len);
            for (int i = 1; i <= len; i++) {
                list.add(toJava(table.rawget(i)));
            }
            return list;
        }
        Map<String, Object> map = new LinkedHashMap<>();
        LuaValue key = Constants.NIL;
        while (true) {
            Varargs next = table.next(key);
            key = next.first();
            if (key.isNil()) {
                break;
            }
            map.put(LuaUtf8.toJava(key), toJava(next.arg(2)));
        }
        return map;
    }

    public static List<Object> tableToList(LuaTable table) throws LuaError {
        int len = table.length();
        List<Object> list = new ArrayList<>(len);
        for (int i = 1; i <= len; i++) {
            list.add(toJava(table.rawget(i)));
        }
        return list;
    }

    public static boolean optBoolean(LuaTable table, String key, boolean fallback) {
        return optBool(table, key, fallback);
    }

    public static Map<String, Object> tableToMap(LuaTable table) throws LuaError {
        Map<String, Object> map = new LinkedHashMap<>();
        LuaValue key = Constants.NIL;
        while (true) {
            Varargs next = table.next(key);
            key = next.first();
            if (key.isNil()) {
                break;
            }
            map.put(LuaUtf8.toJava(key), toJava(next.arg(2)));
        }
        return map;
    }

    public static List<String> toStringList(LuaValue value) throws LuaError {
        if (value == null || value.isNil()) {
            return List.of();
        }
        if (value.isString()) {
            return List.of(LuaUtf8.toJava(value));
        }
        if (value instanceof LuaTable tbl) {
            List<String> out = new ArrayList<>();
            int len = tbl.length();
            for (int i = 1; i <= len; i++) {
                LuaValue item = tbl.rawget(i);
                if (!item.isNil()) {
                    out.add(LuaUtf8.toJava(item));
                }
            }
            return out;
        }
        return List.of(LuaUtf8.toJava(value));
    }

    public static JsonElement toJson(LuaValue value) throws LuaError {
        if (value == null || value.isNil()) {
            return JsonNull.INSTANCE;
        }
        return switch (value.type()) {
            case Constants.TBOOLEAN -> new JsonPrimitive(value.toBoolean());
            case Constants.TINT -> new JsonPrimitive(value.toInteger());
            case Constants.TNUMBER -> {
                double d = value.toDouble();
                if (Double.isFinite(d) && d == Math.rint(d) && d >= Long.MIN_VALUE && d <= Long.MAX_VALUE) {
                    yield new JsonPrimitive((long) d);
                }
                yield new JsonPrimitive(d);
            }
            case Constants.TSTRING -> new JsonPrimitive(LuaUtf8.toJava(value));
            case Constants.TTABLE -> {
                LuaTable tbl = (LuaTable) value;
                if (isSequentialArray(tbl)) {
                    JsonArray arr = new JsonArray();
                    int len = tbl.length();
                    for (int i = 1; i <= len; i++) {
                        arr.add(toJson(tbl.rawget(i)));
                    }
                    yield arr;
                }
                JsonObject obj = new JsonObject();
                LuaValue key = Constants.NIL;
                while (true) {
                    Varargs next = tbl.next(key);
                    key = next.first();
                    if (key.isNil()) break;
                    obj.add(LuaUtf8.toJava(key), toJson(next.arg(2)));
                }
                yield obj;
            }
            default -> new JsonPrimitive(LuaUtf8.toJava(value));
        };
    }

    public static boolean isSequentialArray(LuaTable table) throws LuaError {
        int arrayCount = 0;
        int totalCount = 0;
        LuaValue key = Constants.NIL;
        while (true) {
            Varargs next = table.next(key);
            key = next.first();
            if (key.isNil()) {
                break;
            }
            totalCount++;
            if (key.isNumber()) {
                double d = key.toDouble();
                if (d >= 1 && d == Math.rint(d)) {
                    arrayCount++;
                }
            }
        }
        if (totalCount == 0) {
            return false;
        }
        return arrayCount == totalCount && table.length() == totalCount;
    }

    public static String optString(LuaTable tbl, String key, String fallback) {
        LuaValue v = tbl.rawget(key);
        return v.isNil() ? fallback : LuaUtf8.toJava(v);
    }

    public static int optInt(LuaTable tbl, String key, int fallback) {
        LuaValue v = tbl.rawget(key);
        return v.isNumber() ? v.toInteger() : fallback;
    }

    public static double optDouble(LuaTable tbl, String key, double fallback) {
        LuaValue v = tbl.rawget(key);
        return v.isNumber() ? v.toDouble() : fallback;
    }

    public static float optFloat(LuaTable tbl, String key, float fallback) {
        LuaValue v = tbl.rawget(key);
        return v.isNumber() ? (float) v.toDouble() : fallback;
    }

    public static boolean optBool(LuaTable tbl, String key, boolean fallback) {
        LuaValue v = tbl.rawget(key);
        return v.isNil() ? fallback : v.toBoolean();
    }
}
