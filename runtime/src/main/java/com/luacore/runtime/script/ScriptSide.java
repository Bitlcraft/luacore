package com.luacore.runtime.script;

import java.util.Locale;

/**
 * Execution scope for LuaCore scripts.
 */
public enum ScriptSide {
    /**
     * Runs once at game boot for structural registrations and native hooks.
     */
    STARTUP("startup_scripts"),

    /**
     * Unified Auto-Promotion content definitions:
     * - Registered natively during game boot
     * - Hot-registered immediately via Dynamic Carriers on /luacore reload
     * - Behavior callbacks always hot-reload live!
     */
    CONTENT("content"),

    /**
     * Runs on logical server boot and every /reload or /luacore reload.
     */
    SERVER("server_scripts"),

    /**
     * Runs on client resource load (F3+T) and /luacore reload client.
     */
    CLIENT("client_scripts"),

    /**
     * Shared Lua library modules loadable via require("...").
     */
    LIB("lib");

    private final String folderName;

    ScriptSide(String folderName) {
        this.folderName = folderName;
    }

    public String folderName() {
        return folderName;
    }

    public static ScriptSide fromName(String raw) {
        if (raw == null) {
            return null;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        return switch (norm) {
            case "startup", "startup_scripts" -> STARTUP;
            case "content", "content_scripts" -> CONTENT;
            case "server", "server_scripts" -> SERVER;
            case "client", "client_scripts" -> CLIENT;
            case "lib", "libs", "shared" -> LIB;
            default -> null;
        };
    }
}
