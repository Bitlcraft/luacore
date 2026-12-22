package com.luacore.runtime.script;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses leading directive comments at the top of a Lua script.
 * Stops parsing once the first non-blank, non-comment code line is encountered.
 */
public final class ScriptHeaderParser {
    // Matches: --@key: value, -- @key: value, -- key: value
    private static final Pattern DIRECTIVE = Pattern.compile("^--\\s*@?([a-zA-Z_-]+)\\s*:\\s*(.+?)\\s*$");

    private ScriptHeaderParser() {}

    public static ScriptHeader parse(String source) {
        if (source == null || source.isEmpty()) {
            return ScriptHeader.DEFAULT;
        }

        int priority = 0;
        List<String> requires = new ArrayList<>();
        String packMode = null;
        boolean ignored = false;

        String[] lines = source.split("\\R");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty()) {
                continue;
            }
            if (!line.startsWith("--")) {
                break;
            }
            Matcher matcher = DIRECTIVE.matcher(line);
            if (!matcher.matches()) {
                continue;
            }
            String key = matcher.group(1).toLowerCase(Locale.ROOT);
            String value = matcher.group(2).trim();
            switch (key) {
                case "priority" -> {
                    try {
                        priority = Integer.parseInt(value);
                    } catch (NumberFormatException ignoredEx) {
                        // Keep default priority on malformed number
                    }
                }
                case "requires", "require", "mod" -> {
                    for (String mod : value.split("[,\\s]+")) {
                        String trimmed = mod.trim().toLowerCase(Locale.ROOT);
                        if (!trimmed.isEmpty()) {
                            requires.add(trimmed);
                        }
                    }
                }
                case "packmode", "pack_mode" -> packMode = value.toLowerCase(Locale.ROOT);
                case "ignored", "ignore", "disabled" -> ignored = Boolean.parseBoolean(value.toLowerCase(Locale.ROOT));
                default -> {
                    // Ignore unknown directive comments (e.g., LuaLS annotations)
                }
            }
        }

        return new ScriptHeader(priority, requires, packMode, ignored);
    }
}
