package com.luacore.runtime.event;

import java.util.Objects;

/**
 * 100% pcall-safe event outcome for LuaCore's EventBus.
 *
 * Unlike KubeJS's exception-based early exit (which breaks if a user wraps code in pcall),
 * LuaCore records result state directly on the EventContext and cleanly halts lower-priority
 * listeners once interrupted.
 */
public final class EventResult {
    public enum Type {
        /** Continue normal Minecraft and listener execution. */
        PASS,
        /** Cancel/deny the Minecraft action and stop further listeners. */
        CANCEL,
        /** Force-succeed the Minecraft action (optionally with a return value) and stop further listeners. */
        SUCCESS,
        /** Stop further Lua listeners while keeping default Minecraft behavior. */
        EXIT
    }

    public static final EventResult PASS = new EventResult(Type.PASS, null);
    public static final EventResult CANCEL = new EventResult(Type.CANCEL, null);
    public static final EventResult EXIT = new EventResult(Type.EXIT, null);

    private final Type type;
    private final Object value;

    private EventResult(Type type, Object value) {
        this.type = Objects.requireNonNull(type, "type");
        this.value = value;
    }

    public static EventResult cancel() {
        return CANCEL;
    }

    public static EventResult cancel(Object value) {
        return value == null ? CANCEL : new EventResult(Type.CANCEL, value);
    }

    public static EventResult success() {
        return new EventResult(Type.SUCCESS, null);
    }

    public static EventResult success(Object value) {
        return new EventResult(Type.SUCCESS, value);
    }

    public static EventResult exit() {
        return EXIT;
    }

    public static EventResult exit(Object value) {
        return value == null ? EXIT : new EventResult(Type.EXIT, value);
    }

    public Type type() {
        return type;
    }

    public Object value() {
        return value;
    }

    public boolean isInterrupted() {
        return type != Type.PASS;
    }

    public boolean isCancelled() {
        return type == Type.CANCEL;
    }

    public boolean isSuccess() {
        return type == Type.SUCCESS;
    }
}
