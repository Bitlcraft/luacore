package com.luacore.runtime.event;

/**
 * Mutable per-dispatch event control context passed to listeners.
 */
public final class EventDispatchContext {
    private final String eventId;
    private final String targetId;
    private final boolean cancellable;
    private EventResult result = EventResult.PASS;

    public EventDispatchContext(String eventId, String targetId, boolean cancellable) {
        this.eventId = eventId;
        this.targetId = targetId;
        this.cancellable = cancellable;
    }

    public String eventId() {
        return eventId;
    }

    public String targetId() {
        return targetId;
    }

    public boolean isCancellable() {
        return cancellable;
    }

    public EventResult result() {
        return result;
    }

    public EventResult cancel() {
        return cancel(null);
    }

    public EventResult cancel(Object value) {
        if (!cancellable) {
            throw new IllegalStateException("Event '" + eventId + "' is not cancellable");
        }
        this.result = EventResult.cancel(value);
        return this.result;
    }

    public EventResult success() {
        return success(null);
    }

    public EventResult success(Object value) {
        if (!cancellable) {
            throw new IllegalStateException("Event '" + eventId + "' does not support EventResult.success()");
        }
        this.result = EventResult.success(value);
        return this.result;
    }

    public EventResult exit() {
        return exit(null);
    }

    public EventResult exit(Object value) {
        this.result = EventResult.exit(value);
        return this.result;
    }
}
