package com.luacore.runtime.dsl;

import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-JVM parser for LuaCore's ItemStack string DSL:
 *   "minecraft:apple"
 *   "apple" (implicit minecraft: namespace)
 *   "3x minecraft:stick"
 *   "2x minecraft:diamond_sword[damage=5,rarity='epic']"
 */
public record ItemSpec(
        String namespace,
        String path,
        int count,
        String componentsSnbt,
        double chance
) {
    private static final Pattern COUNT_PREFIX = Pattern.compile("^(\\d+)\\s*[xX]\\s+(.+)$");
    private static final Pattern CHANCE_PREFIX = Pattern.compile("^(\\d+(?:\\.\\d+)?)%\\s+(.+)$");

    public ItemSpec {
        namespace = normalizeSegment(namespace == null || namespace.isBlank() ? "minecraft" : namespace);
        path = normalizeSegment(Objects.requireNonNull(path, "path"));
        if (count < 1) {
            count = 1;
        }
        if (chance <= 0.0 || chance > 1.0) {
            chance = 1.0;
        }
    }

    public String id() {
        return namespace + ":" + path;
    }

    public boolean hasComponents() {
        return componentsSnbt != null && !componentsSnbt.isBlank();
    }

    public ItemSpec withCount(int newCount) {
        return new ItemSpec(namespace, path, newCount, componentsSnbt, chance);
    }

    public ItemSpec withChance(double newChance) {
        return new ItemSpec(namespace, path, count, componentsSnbt, newChance);
    }

    public static ItemSpec parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("ItemSpec cannot be empty");
        }
        String s = raw.trim();
        int count = 1;
        double chance = 1.0;

        // Parse optional chance ("50% ...") and count ("2x ...") in either order
        for (int pass = 0; pass < 2; pass++) {
            Matcher chanceMatcher = CHANCE_PREFIX.matcher(s);
            if (chanceMatcher.matches()) {
                chance = Math.max(0.0001, Math.min(1.0, Double.parseDouble(chanceMatcher.group(1)) / 100.0));
                s = chanceMatcher.group(2).trim();
            }
            Matcher countMatcher = COUNT_PREFIX.matcher(s);
            if (countMatcher.matches()) {
                count = Math.max(1, Integer.parseInt(countMatcher.group(1)));
                s = countMatcher.group(2).trim();
            }
        }

        String components = null;
        int bracketIdx = s.indexOf('[');
        if (bracketIdx >= 0) {
            if (!s.endsWith("]")) {
                throw new IllegalArgumentException("Unclosed data component bracket in ItemSpec: " + raw);
            }
            components = s.substring(bracketIdx);
            s = s.substring(0, bracketIdx).trim();
        }

        String namespace = "minecraft";
        String path = s;
        int colonIdx = s.indexOf(':');
        if (colonIdx >= 0) {
            namespace = s.substring(0, colonIdx);
            path = s.substring(colonIdx + 1);
        }

        return new ItemSpec(namespace, path, count, components, chance);
    }

    public static String normalizeId(String raw) {
        if (raw == null || raw.isBlank()) {
            return "minecraft:air";
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        return trimmed.contains(":") ? trimmed : "minecraft:" + trimmed;
    }

    private static String normalizeSegment(String segment) {
        return segment.trim().toLowerCase(Locale.ROOT);
    }
}
