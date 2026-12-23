package com.luacore.runtime.vm;

import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaString;
import org.squiddev.cobalt.LuaValue;

import java.nio.charset.StandardCharsets;

/**
 * UTF-8 safe boundary between Java {@link String} and Cobalt 0.9.3 {@link LuaString}.
 *
 * Cobalt's default {@code LuaString.decode()} widens bytes via ISO-8859-1 and
 * {@code LuaString.encode()} replaces any char {@code >= 256} with {@code '?'}.
 * Routing all Java <-> Lua string conversions through this helper guarantees 100% lossless
 * UTF-8 round-tripping for Cyrillic, CJK, em-dashes, guillemets, emoji, and chat matching.
 */
public final class LuaUtf8 {
    private LuaUtf8() {}

    /**
     * Encodes a Java String into a Cobalt {@link LuaString} preserving full UTF-8 bytes
     * (matching the raw UTF-8 bytes compiled into Lua string literals by {@code LoadState.load}).
     */
    public static LuaString toLua(String s) {
        if (s == null || s.isEmpty()) {
            return LuaString.valueOf("");
        }
        return LuaString.valueOf(s.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Decodes a Cobalt {@link LuaValue} to a Java String using UTF-8 when it is a {@link LuaString}.
     * Returns {@code null} for {@code null} or {@code nil}.
     */
    public static String toJava(LuaValue value) {
        if (value == null || value.isNil()) {
            return null;
        }
        if (value instanceof LuaString ls) {
            return decodeLuaString(ls);
        }
        return value.toString();
    }

    /**
     * Strict UTF-8 equivalent of {@link LuaValue#checkString()}.
     */
    public static String checkString(LuaValue value) throws LuaError {
        if (value instanceof LuaString ls) {
            return decodeLuaString(ls);
        }
        return decodeLuaString(value.checkLuaString());
    }

    /**
     * UTF-8 equivalent of {@link LuaValue#optString(String)}.
     */
    public static String optString(LuaValue value, String fallback) throws LuaError {
        if (value == null || value.isNil()) {
            return fallback;
        }
        return checkString(value);
    }

    /**
     * Formats any {@link LuaValue} for logging / {@code print()}, decoding {@link LuaString} as UTF-8.
     */
    public static String formatValue(LuaValue value) {
        if (value == null || value.isNil()) {
            return "nil";
        }
        if (value instanceof LuaString ls) {
            return decodeLuaString(ls);
        }
        return value.toString();
    }

    public static String decodeLuaString(LuaString ls) {
        int len = ls.length();
        if (len == 0) {
            return "";
        }
        byte[] bytes = new byte[len];
        ls.copyTo(bytes, 0);
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
