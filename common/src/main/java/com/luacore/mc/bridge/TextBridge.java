package com.luacore.mc.bridge;

import com.luacore.runtime.vm.LuaUtf8;
import com.luacore.runtime.vm.LuaValueCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.*;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Unified TextComponent builder supporting:
 *  - Plain strings with optional Mini-tags: "<gold><bold>Hello</bold> <#55FF55>World!"
 *  - Declarative Lua tables: { text = "Click", color = "aqua", bold = true, hover = "Tooltip", click_command = "/help" }
 *  - Arrays of parts (concatenated cleanly)
 */
public final class TextBridge {
    private static final Pattern MINI_TAG = Pattern.compile("<(/?)([a-zA-Z0-9_#-]+)>");

    private TextBridge() {}

    public static MutableComponent fromLua(LuaValue value) throws LuaError {
        if (value == null || value.isNil()) {
            return Component.empty();
        }
        if (value.isString()) {
            return parseMiniString(LuaUtf8.toJava(value));
        }
        if (value instanceof LuaTable tbl) {
            if (LuaValueCodec.isSequentialArray(tbl)) {
                MutableComponent root = Component.empty();
                int len = tbl.length();
                for (int i = 1; i <= len; i++) {
                    root.append(fromLua(tbl.rawget(i)));
                }
                return root;
            }
            String text = LuaValueCodec.optString(tbl, "text", null);
            String translate = LuaValueCodec.optString(tbl, "translate", null);
            MutableComponent comp = translate != null
                    ? Component.translatable(translate)
                    : (text != null ? parseMiniString(text) : Component.empty());

            Style style = comp.getStyle();
            String color = LuaValueCodec.optString(tbl, "color", null);
            if (color != null) {
                TextColor parsed = parseColor(color);
                if (parsed != null) style = style.withColor(parsed);
            }
            if (!tbl.rawget("bold").isNil()) style = style.withBold(tbl.rawget("bold").toBoolean());
            if (!tbl.rawget("italic").isNil()) style = style.withItalic(tbl.rawget("italic").toBoolean());
            if (!tbl.rawget("underlined").isNil()) style = style.withUnderlined(tbl.rawget("underlined").toBoolean());
            if (!tbl.rawget("strikethrough").isNil()) style = style.withStrikethrough(tbl.rawget("strikethrough").toBoolean());
            if (!tbl.rawget("obfuscated").isNil()) style = style.withObfuscated(tbl.rawget("obfuscated").toBoolean());

            LuaValue hover = tbl.rawget("hover");
            if (!hover.isNil()) {
                style = style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, fromLua(hover)));
            }
            String clickCmd = LuaValueCodec.optString(tbl, "click_command", null);
            if (clickCmd != null) {
                style = style.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, clickCmd));
            }
            String clickSuggest = LuaValueCodec.optString(tbl, "click_suggest", null);
            if (clickSuggest != null) {
                style = style.withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, clickSuggest));
            }
            String clickUrl = LuaValueCodec.optString(tbl, "click_url", null);
            if (clickUrl != null) {
                style = style.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, clickUrl));
            }
            String clickCopy = LuaValueCodec.optString(tbl, "click_copy", null);
            if (clickCopy != null) {
                style = style.withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, clickCopy));
            }
            comp.setStyle(style);

            LuaValue extra = tbl.rawget("append");
            if (!extra.isNil()) {
                comp.append(fromLua(extra));
            }
            return comp;
        }
        return Component.literal(LuaUtf8.formatValue(value));
    }

    public static MutableComponent parseMiniString(String input) {
        if (input == null || input.isEmpty()) {
            return Component.empty();
        }
        if (input.indexOf('<') < 0) {
            return Component.literal(input);
        }

        MutableComponent root = Component.empty();
        Style currentStyle = Style.EMPTY;
        Matcher m = MINI_TAG.matcher(input);
        int cursor = 0;

        while (m.find()) {
            if (m.start() > cursor) {
                root.append(Component.literal(input.substring(cursor, m.start())).withStyle(currentStyle));
            }
            boolean closing = "/".equals(m.group(1));
            String tag = m.group(2).toLowerCase(Locale.ROOT);
            if (closing || tag.equals("reset")) {
                currentStyle = Style.EMPTY;
            } else {
                currentStyle = applyTag(currentStyle, tag);
            }
            cursor = m.end();
        }

        if (cursor < input.length()) {
            root.append(Component.literal(input.substring(cursor)).withStyle(currentStyle));
        }
        return root;
    }

    private static Style applyTag(Style style, String tag) {
        return switch (tag) {
            case "b", "bold" -> style.withBold(true);
            case "i", "italic" -> style.withItalic(true);
            case "u", "underline", "underlined" -> style.withUnderlined(true);
            case "s", "strike", "strikethrough" -> style.withStrikethrough(true);
            case "obf", "obfuscated" -> style.withObfuscated(true);
            default -> {
                TextColor color = parseColor(tag);
                yield color != null ? style.withColor(color) : style;
            }
        };
    }

    public static TextColor parseColor(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.startsWith("#") && s.length() == 7) {
            try {
                return TextColor.fromRgb(Integer.parseInt(s.substring(1), 16));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        ChatFormatting fmt = ChatFormatting.getByName(s);
        if (fmt != null && fmt.isColor()) {
            return TextColor.fromLegacyFormat(fmt);
        }
        return null;
    }

    public static int parseColorInt(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.startsWith("#")) {
            try {
                return (int) Long.parseLong(s.substring(1), 16);
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        if (s.startsWith("0x")) {
            try {
                return (int) Long.parseLong(s.substring(2), 16);
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        TextColor c = parseColor(s);
        return c != null ? c.getValue() : fallback;
    }
}
