package com.luacore.runtime.event;

import com.luacore.runtime.profiler.LuaProfiler;
import com.luacore.runtime.script.ScriptSide;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;

/**
 * Target-ID indexed, priority-ordered Event Bus with zero-allocation fast-path guards.
 *
 * Key properties:
 *  - O(1) hasListeners(eventId, targetId) check before creating event payloads or entering Lua VM
 *  - Per-listener priority ordering across scripts
 *  - Clean side-scoped clearing on /luacore reload (zero stale closures)
 *  - Integrated optional profiling
 */
public final class LuaEventBus {
    private static final Logger LOG = LoggerFactory.getLogger(LuaEventBus.class);

    @FunctionalInterface
    public interface ListenerHandler<P> {
        void handle(EventDispatchContext ctx, P payload) throws Exception;
    }

    public static final int DEFAULT_CIRCUIT_BREAKER_THRESHOLD = 25;
    public static final int MAX_CONSECUTIVE_LOGGED_ERRORS = 5;

    public record RegisteredListener(
            long id,
            String eventId,
            String targetId,
            ScriptSide side,
            int priority,
            String sourceLocation,
            ListenerHandler<Object> handler,
            AtomicInteger consecutiveErrors,
            AtomicBoolean circuitMuted
    ) {
        public RegisteredListener(
                long id, String eventId, String targetId, ScriptSide side,
                int priority, String sourceLocation, ListenerHandler<Object> handler
        ) {
            this(id, eventId, targetId, side, priority, sourceLocation, handler,
                    new AtomicInteger(0), new AtomicBoolean(false));
        }
    }

    private static final class EventChannel {
        final List<RegisteredListener> globalListeners = new ArrayList<>();
        final Map<String, List<RegisteredListener>> targetedListeners = new HashMap<>();

        synchronized void add(RegisteredListener listener) {
            List<RegisteredListener> bucket = listener.targetId() == null
                    ? globalListeners
                    : targetedListeners.computeIfAbsent(listener.targetId(), k -> new ArrayList<>());
            bucket.add(listener);
            bucket.sort(Comparator.comparingInt(RegisteredListener::priority).reversed()
                    .thenComparingLong(RegisteredListener::id));
        }

        synchronized boolean hasAny(String targetId) {
            if (!globalListeners.isEmpty()) {
                return true;
            }
            if (targetId != null) {
                List<RegisteredListener> targeted = targetedListeners.get(targetId);
                return targeted != null && !targeted.isEmpty();
            }
            return false;
        }

        synchronized boolean hasAnyAtAll() {
            if (!globalListeners.isEmpty()) {
                return true;
            }
            for (List<RegisteredListener> list : targetedListeners.values()) {
                if (!list.isEmpty()) {
                    return true;
                }
            }
            return false;
        }

        synchronized List<RegisteredListener> collectFor(String targetId) {
            List<RegisteredListener> targeted = targetId == null ? null : targetedListeners.get(targetId);
            if (globalListeners.isEmpty()) {
                return targeted == null ? List.of() : List.copyOf(targeted);
            }
            if (targeted == null || targeted.isEmpty()) {
                return List.copyOf(globalListeners);
            }
            List<RegisteredListener> merged = new ArrayList<>(globalListeners.size() + targeted.size());
            merged.addAll(globalListeners);
            merged.addAll(targeted);
            merged.sort(Comparator.comparingInt(RegisteredListener::priority).reversed()
                    .thenComparingLong(RegisteredListener::id));
            return merged;
        }

        synchronized void clearSide(ScriptSide side) {
            globalListeners.removeIf(l -> l.side() == side);
            targetedListeners.values().forEach(list -> list.removeIf(l -> l.side() == side));
            targetedListeners.entrySet().removeIf(e -> e.getValue().isEmpty());
        }

        synchronized int count() {
            int total = globalListeners.size();
            for (List<RegisteredListener> list : targetedListeners.values()) {
                total += list.size();
            }
            return total;
        }
    }

    private final Map<String, EventChannel> channels = new ConcurrentHashMap<>();
    private final AtomicLong nextListenerId = new AtomicLong(1);
    private final LuaProfiler profiler;
    private volatile int circuitBreakerThreshold = DEFAULT_CIRCUIT_BREAKER_THRESHOLD;
    private volatile BiConsumer<RegisteredListener, Throwable> errorReporter =
            (listener, err) -> LOG.error("Error in Lua event '{}' ({}): {}",
                    listener.eventId(), listener.sourceLocation(), err.getMessage(), err);
    private volatile BiConsumer<RegisteredListener, Integer> circuitBreakerReporter =
            (listener, count) -> LOG.error(
                    "[LuaCore] Circuit breaker tripped: muted failing listener '{}' on event '{}' after {} consecutive errors. Fix the script and run /luacore reload.",
                    listener.sourceLocation(), listener.eventId(), count);

    public LuaEventBus(LuaProfiler profiler) {
        this.profiler = profiler;
    }

    public BiConsumer<RegisteredListener, Throwable> errorReporter() {
        return errorReporter;
    }

    public void setErrorReporter(BiConsumer<RegisteredListener, Throwable> reporter) {
        if (reporter != null) {
            this.errorReporter = reporter;
        }
    }

    public void setCircuitBreakerReporter(BiConsumer<RegisteredListener, Integer> reporter) {
        if (reporter != null) {
            this.circuitBreakerReporter = reporter;
        }
    }

    public void setCircuitBreakerThreshold(int threshold) {
        this.circuitBreakerThreshold = Math.max(0, threshold);
    }

    @SuppressWarnings("unchecked")
    public <P> long register(
            String eventId,
            String targetId,
            ScriptSide side,
            int priority,
            String sourceLocation,
            ListenerHandler<P> handler
    ) {
        String normalizedEvent = normalizeKey(eventId);
        String normalizedTarget = targetId == null || targetId.isBlank() ? null : normalizeTarget(targetId);
        long id = nextListenerId.getAndIncrement();
        RegisteredListener listener = new RegisteredListener(
                id,
                normalizedEvent,
                normalizedTarget,
                side,
                priority,
                sourceLocation == null ? "<unknown>" : sourceLocation,
                (ListenerHandler<Object>) handler
        );
        channels.computeIfAbsent(normalizedEvent, k -> new EventChannel()).add(listener);
        return id;
    }

    public boolean hasListeners(String eventId) {
        EventChannel channel = channels.get(normalizeKey(eventId));
        return channel != null && channel.hasAnyAtAll();
    }

    public boolean hasListeners(String eventId, String targetId) {
        EventChannel channel = channels.get(normalizeKey(eventId));
        if (channel == null) {
            return false;
        }
        return channel.hasAny(targetId == null ? null : normalizeTarget(targetId));
    }

    public <P> EventResult dispatch(String eventId, String targetId, boolean cancellable, P payload) {
        String normalizedEvent = normalizeKey(eventId);
        EventChannel channel = channels.get(normalizedEvent);
        if (channel == null) {
            return EventResult.PASS;
        }
        String normalizedTarget = targetId == null || targetId.isBlank() ? null : normalizeTarget(targetId);
        List<RegisteredListener> listeners = channel.collectFor(normalizedTarget);
        if (listeners.isEmpty()) {
            return EventResult.PASS;
        }

        EventDispatchContext ctx = new EventDispatchContext(normalizedEvent, normalizedTarget, cancellable);
        boolean profiling = profiler != null && profiler.isEnabled();

        for (RegisteredListener listener : listeners) {
            if (listener.circuitMuted().get()) {
                continue;
            }
            long start = profiling ? System.nanoTime() : 0L;
            try {
                listener.handler().handle(ctx, payload);
                listener.consecutiveErrors().set(0);
            } catch (Throwable t) {
                int errs = listener.consecutiveErrors().incrementAndGet();
                if (errs <= MAX_CONSECUTIVE_LOGGED_ERRORS) {
                    errorReporter.accept(listener, t);
                }
                int limit = this.circuitBreakerThreshold;
                if (limit > 0 && errs >= limit && listener.circuitMuted().compareAndSet(false, true)) {
                    circuitBreakerReporter.accept(listener, errs);
                }
            } finally {
                if (profiling) {
                    profiler.record(normalizedEvent + " @ " + listener.sourceLocation(), System.nanoTime() - start);
                }
            }
            if (ctx.result().isInterrupted()) {
                break;
            }
        }
        return ctx.result();
    }

    public void clearSide(ScriptSide side) {
        channels.values().forEach(c -> c.clearSide(side));
    }

    public void clearAll() {
        channels.clear();
    }

    public int totalListenerCount() {
        int sum = 0;
        for (EventChannel channel : channels.values()) {
            sum += channel.count();
        }
        return sum;
    }

    public int mutedListenerCount() {
        int sum = 0;
        for (EventChannel channel : channels.values()) {
            synchronized (channel) {
                for (RegisteredListener l : channel.globalListeners) {
                    if (l.circuitMuted().get()) sum++;
                }
                for (List<RegisteredListener> list : channel.targetedListeners.values()) {
                    for (RegisteredListener l : list) {
                        if (l.circuitMuted().get()) sum++;
                    }
                }
            }
        }
        return sum;
    }

    private static String normalizeKey(String key) {
        return Objects.requireNonNull(key, "eventId").trim().toLowerCase(Locale.ROOT);
    }

    private static String normalizeTarget(String target) {
        return target.trim().toLowerCase(Locale.ROOT);
    }
}
