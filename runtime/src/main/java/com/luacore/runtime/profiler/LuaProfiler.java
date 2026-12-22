package com.luacore.runtime.profiler;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * Low-overhead runtime profiler backing `/luacore profile`.
 * Tracks execution counts, total time, and peak spike time per Lua hook/event.
 */
public final class LuaProfiler {
    public record ProfileSample(
            String key,
            long calls,
            double totalMs,
            double avgMs,
            double maxMs
    ) {}

    private static final class Bucket {
        final LongAdder calls = new LongAdder();
        final LongAdder totalNanos = new LongAdder();
        final AtomicLong maxNanos = new AtomicLong(0);

        void record(long nanos) {
            calls.increment();
            totalNanos.add(nanos);
            maxNanos.accumulateAndGet(nanos, Math::max);
        }

        ProfileSample snapshot(String key) {
            long c = calls.sum();
            long total = totalNanos.sum();
            long max = maxNanos.get();
            double totalMs = total / 1_000_000.0;
            double avgMs = c == 0 ? 0.0 : totalMs / c;
            double maxMs = max / 1_000_000.0;
            return new ProfileSample(key, c, totalMs, avgMs, maxMs);
        }
    }

    private final AtomicBoolean enabled = new AtomicBoolean(false);
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();
    private volatile long startedAtNanos = 0L;

    public boolean isEnabled() {
        return enabled.get();
    }

    public void start() {
        buckets.clear();
        startedAtNanos = System.nanoTime();
        enabled.set(true);
    }

    public List<ProfileSample> stopAndSnapshot(int limit) {
        enabled.set(false);
        return snapshot(limit);
    }

    public long elapsedMillis() {
        if (startedAtNanos == 0L) {
            return 0L;
        }
        return (System.nanoTime() - startedAtNanos) / 1_000_000L;
    }

    public void record(String key, long durationNanos) {
        if (!enabled.get()) {
            return;
        }
        buckets.computeIfAbsent(key, ignored -> new Bucket()).record(durationNanos);
    }

    public List<ProfileSample> snapshot(int limit) {
        return buckets.entrySet().stream()
                .map(e -> e.getValue().snapshot(e.getKey()))
                .sorted(Comparator.comparingDouble(ProfileSample::totalMs).reversed())
                .limit(Math.max(1, limit))
                .toList();
    }

    public void clear() {
        buckets.clear();
        startedAtNanos = 0L;
    }
}
