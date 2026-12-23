package com.luacore.runtime.sandbox;

import java.util.ArrayList;
import java.util.List;

/**
 * Security filter for optional Java interop (`luacore.java.load_class`).
 *
 * Supports `luacore.classfilter.txt` files from mods/config with `+prefix` / `-prefix` lines
 * AND full support for `#` and `//` comments (fixing KubeJS's no-comment pitfall).
 */
public final class ClassFilter {
    private record Rule(boolean allow, String prefix) {}

    private static final List<String> DEFAULT_DENY_PREFIXES = List.of(
            "java.lang.Runtime",
            "java.lang.Process",
            "java.lang.ProcessBuilder",
            "java.lang.ClassLoader",
            "java.lang.Thread",
            "java.lang.System",
            "java.lang.reflect.",
            "java.lang.invoke.",
            "java.io.",
            "java.nio.file.",
            "java.net.",
            "java.security.",
            "javax.script.",
            "javax.naming.",
            "sun.",
            "com.sun.",
            "jdk.",
            "org.spongepowered.asm.",
            "cpw.mods.",
            "net.fabricmc.loader.impl."
    );

    private static final List<String> DEFAULT_ALLOW_PREFIXES = List.of(
            "net.minecraft.",
            "com.mojang.",
            "com.luacore.api.",
            "net.neoforged.neoforge.event.",
            "net.neoforged.fml.event."
    );

    private final List<Rule> customRules = new ArrayList<>();

    public void allow(String prefix) {
        if (prefix != null && !prefix.isBlank()) {
            customRules.add(new Rule(true, prefix.trim()));
        }
    }

    public void deny(String prefix) {
        if (prefix != null && !prefix.isBlank()) {
            customRules.add(new Rule(false, prefix.trim()));
        }
    }

    /**
     * Parses a classfilter text file (`+pkg.Class` / `-pkg.Class`, ignores blank lines and `#` or `//` comments).
     */
    public void parseFilterText(String content) {
        if (content == null || content.isBlank()) {
            return;
        }
        for (String rawLine : content.split("\\R")) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) {
                continue;
            }
            int inlineComment = line.indexOf("//");
            if (inlineComment >= 0) {
                line = line.substring(0, inlineComment).trim();
            }
            if (line.startsWith("+")) {
                allow(line.substring(1));
            } else if (line.startsWith("-")) {
                deny(line.substring(1));
            }
        }
    }

    public boolean isAllowed(String className) {
        if (className == null || className.isBlank()) {
            return false;
        }
        String target = className.trim();

        // Explicit custom rules take highest precedence (last matching rule wins)
        Boolean customDecision = null;
        for (Rule rule : customRules) {
            if (matchesPrefix(target, rule.prefix())) {
                customDecision = rule.allow();
            }
        }
        if (customDecision != null) {
            return customDecision;
        }

        // Default hard denies
        for (String denied : DEFAULT_DENY_PREFIXES) {
            if (matchesPrefix(target, denied)) {
                return false;
            }
        }

        // Default safe allows
        for (String allowed : DEFAULT_ALLOW_PREFIXES) {
            if (matchesPrefix(target, allowed)) {
                return true;
            }
        }

        // Default-deny unknown JVM/system classes unless explicitly whitelisted
        return false;
    }

    private static boolean matchesPrefix(String className, String prefix) {
        if (prefix.endsWith(".")) {
            return className.startsWith(prefix);
        }
        return className.equals(prefix) || className.startsWith(prefix + ".") || className.startsWith(prefix + "$");
    }
}
