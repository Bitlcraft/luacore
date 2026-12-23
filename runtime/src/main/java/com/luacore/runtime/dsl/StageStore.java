package com.luacore.runtime.dsl;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Built-in lightweight progression Stage store (no external GameStages mod required!).
 * Tracks per-player stages and fires callbacks on addition/removal.
 */
public final class StageStore {
    private final Map<UUID, Set<String>> playerStages = new ConcurrentHashMap<>();
    private volatile Runnable onChange;

    public void setOnChange(Runnable onChange) {
        this.onChange = onChange;
    }

    private void notifyChanged() {
        Runnable cb = this.onChange;
        if (cb != null) cb.run();
    }

    public boolean add(UUID playerId, String stage) {
        if (playerId == null || stage == null || stage.isBlank()) {
            return false;
        }
        String norm = normalize(stage);
        boolean added = playerStages.computeIfAbsent(playerId, k -> ConcurrentHashMap.newKeySet()).add(norm);
        if (added) notifyChanged();
        return added;
    }

    public boolean remove(UUID playerId, String stage) {
        if (playerId == null || stage == null || stage.isBlank()) {
            return false;
        }
        Set<String> set = playerStages.get(playerId);
        boolean removed = set != null && set.remove(normalize(stage));
        if (removed) notifyChanged();
        return removed;
    }

    public boolean has(UUID playerId, String stage) {
        if (playerId == null || stage == null || stage.isBlank()) {
            return false;
        }
        Set<String> set = playerStages.get(playerId);
        return set != null && set.contains(normalize(stage));
    }

    public Set<String> getAll(UUID playerId) {
        if (playerId == null) {
            return Set.of();
        }
        Set<String> set = playerStages.get(playerId);
        return set == null ? Set.of() : Collections.unmodifiableSet(new LinkedHashSet<>(set));
    }

    public void setAll(UUID playerId, Collection<String> stages) {
        if (playerId == null) {
            return;
        }
        Set<String> set = ConcurrentHashMap.newKeySet();
        if (stages != null) {
            for (String s : stages) {
                if (s != null && !s.isBlank()) {
                    set.add(normalize(s));
                }
            }
        }
        playerStages.put(playerId, set);
        notifyChanged();
    }

    public void loadAllWithoutNotify(Map<UUID, Collection<String>> loaded) {
        playerStages.clear();
        if (loaded == null) return;
        for (Map.Entry<UUID, Collection<String>> e : loaded.entrySet()) {
            Set<String> set = ConcurrentHashMap.newKeySet();
            for (String s : e.getValue()) {
                if (s != null && !s.isBlank()) set.add(normalize(s));
            }
            if (!set.isEmpty()) playerStages.put(e.getKey(), set);
        }
    }

    public Map<UUID, Set<String>> snapshotAll() {
        Map<UUID, Set<String>> out = new LinkedHashMap<>();
        for (Map.Entry<UUID, Set<String>> e : playerStages.entrySet()) {
            if (!e.getValue().isEmpty()) {
                out.put(e.getKey(), new LinkedHashSet<>(e.getValue()));
            }
        }
        return out;
    }

    public void clear(UUID playerId) {
        if (playerId != null && playerStages.remove(playerId) != null) {
            notifyChanged();
        }
    }

    public void clearAll() {
        playerStages.clear();
    }

    private static String normalize(String stage) {
        return stage.trim().toLowerCase(Locale.ROOT);
    }
}
