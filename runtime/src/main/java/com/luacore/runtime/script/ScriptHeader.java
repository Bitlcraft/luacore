package com.luacore.runtime.script;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Parsed metadata directives from the top of a Lua script file.
 *
 * Supported headers:
 *   --@priority: 10
 *   --@requires: create
 *   --@requires: farmersdelight
 *   --@packmode: expert
 *   --@ignored: true
 */
public record ScriptHeader(
        int priority,
        List<String> requiredMods,
        String packMode,
        boolean ignored
) {
    public static final ScriptHeader DEFAULT = new ScriptHeader(0, List.of(), null, false);

    public ScriptHeader {
        requiredMods = requiredMods == null ? List.of() : Collections.unmodifiableList(List.copyOf(requiredMods));
    }

    public boolean matchesPackMode(String activePackMode) {
        if (packMode == null || packMode.isBlank()) {
            return true;
        }
        return Objects.equals(packMode, activePackMode);
    }
}
