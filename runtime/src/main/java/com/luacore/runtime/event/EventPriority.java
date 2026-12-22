package com.luacore.runtime.event;

import java.util.Locale;

/**
 * Execution priority for LuaCore event listeners (higher runs first).
 */
public enum EventPriority {
    HIGHEST(200),
    HIGH(100),
    NORMAL(0),
    LOW(-100),
    LOWEST(-200);

    private final int weight;

    EventPriority(int weight) {
        this.weight = weight;
    }

    public int weight() {
        return weight;
    }

    public static int parseWeight(String nameOrInt, int fallback) {
        if (nameOrInt == null || nameOrInt.isBlank()) {
            return fallback;
        }
        String norm = nameOrInt.trim().toUpperCase(Locale.ROOT);
        for (EventPriority p : values()) {
            if (p.name().equals(norm)) {
                return p.weight;
            }
        }
        try {
            return Integer.parseInt(norm);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
