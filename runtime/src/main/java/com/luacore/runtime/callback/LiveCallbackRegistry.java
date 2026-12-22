package com.luacore.runtime.callback;

import com.luacore.runtime.script.ScriptSide;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hot-swappable behavior callback registry.
 *
 * Both Native registry objects (registered at boot) and Dynamic Carrier objects (hot-added without restart)
 * dispatch gameplay callbacks (on_use, on_hurt_enemy, on_right_click, on_server_tick, on_eat, etc.)
 * through this registry by content ID + hook name.
 *
 * When `/luacore reload` runs, callbacks atomically swap in place — zero Minecraft restart needed!
 */
public final class LiveCallbackRegistry {
    public record CallbackKey(String contentId, String hookName) {
        public CallbackKey {
            contentId = contentId.trim().toLowerCase(Locale.ROOT);
            hookName = hookName.trim().toLowerCase(Locale.ROOT);
        }
    }

    public record CallbackEntry(
            CallbackKey key,
            ScriptSide ownerSide,
            Object callable,
            String sourceLocation
    ) {}

    private final Map<CallbackKey, CallbackEntry> callbacks = new ConcurrentHashMap<>();

    public void register(String contentId, String hookName, ScriptSide side, Object callable, String sourceLocation) {
        if (callable == null) {
            return;
        }
        CallbackKey key = new CallbackKey(contentId, hookName);
        callbacks.put(key, new CallbackEntry(key, side, callable, sourceLocation == null ? "<lua>" : sourceLocation));
    }

    public Optional<CallbackEntry> get(String contentId, String hookName) {
        if (contentId == null || hookName == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(callbacks.get(new CallbackKey(contentId, hookName)));
    }

    public boolean has(String contentId, String hookName) {
        return contentId != null && hookName != null
                && callbacks.containsKey(new CallbackKey(contentId, hookName));
    }

    public void clearSide(ScriptSide side) {
        callbacks.entrySet().removeIf(e -> e.getValue().ownerSide() == side);
    }

    public void clearContent(String contentId) {
        String norm = contentId.trim().toLowerCase(Locale.ROOT);
        callbacks.entrySet().removeIf(e -> e.getKey().contentId().equals(norm));
    }

    public void clearAll() {
        callbacks.clear();
    }

    public int size() {
        return callbacks.size();
    }
}
