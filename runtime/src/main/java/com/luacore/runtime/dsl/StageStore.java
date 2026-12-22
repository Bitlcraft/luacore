package com.luacore.runtime.dsl;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Built-in lightweight progression Stage store (no external GameStages mod required!).
 * Tracks per-player stages and fires callbacks on addition/removal.
 */
public final class StageStore {
    private final Map<UUID, Set<String>> playerStages = new ConcurrentHashMap<>();

    public boolean add(UUID playerId, String stage) {
        if (playerId == null || stage == null || stage.isBlank()) {
            return false;
        }
        String norm = normalize(stage);
        return playerStages.computeIfAbsent(playerId, k -> ConcurrentHashMap.newKeySet()).add(norm);
    }

    public boolean remove(UUID playerId, String stage) {
        if (playerId == null || stage == null || stage.isBlank()) {
            return false;
        }
        Set<String> set = playerStages.get(playerId);
        return set != null && set.remove(normalize(stage));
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
    }

    public void clear(UUID playerId) {
        if (playerId != null) {
            playerStages.remove(playerId);
        }
    }

    public void clearAll() {
        playerStages.clear();
    }

    private static String normalize(String stage) {
        return stage.trim().toLowerCase(Locale.ROOT);
    }
}
