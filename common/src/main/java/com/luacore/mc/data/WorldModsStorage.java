package com.luacore.mc.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.luacore.mc.LuaCoreConstants;
import com.luacore.runtime.modloader.LuaModContainer;
import com.luacore.runtime.modloader.LuaModManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Manages Per-World LuaCore Mod Selection (`<world>/luacore_world_mods.json`).
 *
 * When creating a new world on `CreateWorldScreen`, the user can open "LuaCore Mods..."
 * to customize which LuaCore mods are enabled for that specific world. When the world boots:
 *  - If a pending selection exists from `CreateWorldScreen`, it is persisted to `<world>/luacore_world_mods.json`.
 *  - If an existing world already has `luacore_world_mods.json`, those exact mods are activated for that world.
 *  - When opened to LAN or hosted on a Dedicated Server, this exact active mod list is offered to joining players!
 */
public final class WorldModsStorage {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = "luacore_world_mods.json";

    private volatile @Nullable Set<String> pendingCreateWorldKeys = null;
    private volatile @Nullable Path activeWorldFile = null;

    public void setPendingCreateWorldSelection(@Nullable Collection<String> uniqueKeys) {
        this.pendingCreateWorldKeys = uniqueKeys == null ? null : new LinkedHashSet<>(uniqueKeys);
    }

    @Nullable
    public Set<String> pendingCreateWorldSelection() {
        return pendingCreateWorldKeys == null ? null : Collections.unmodifiableSet(pendingCreateWorldKeys);
    }

    public void clearPendingCreateWorldSelection() {
        this.pendingCreateWorldKeys = null;
    }

    /**
     * Loads or initializes `<world>/luacore_world_mods.json` when a world/server starts,
     * applying the per-world mod override to {@link LuaModManager} when appropriate.
     */
    public void attachToWorld(MinecraftServer server, LuaModManager modManager) {
        Path worldRoot = server.getWorldPath(LevelResource.ROOT);
        Path file = worldRoot.resolve(FILE_NAME);
        this.activeWorldFile = file;

        Set<String> pending = this.pendingCreateWorldKeys;
        this.pendingCreateWorldKeys = null;

        if (pending != null) {
            modManager.setWorldModOverride(pending);
            saveWorldModKeys(file, pending, modManager);
            LuaCoreConstants.LOG.info("[WorldMods] Saved {} selected LuaCore mod(s) for new world at {}", pending.size(), file);
            return;
        }

        if (Files.isRegularFile(file)) {
            Set<String> loaded = readWorldModKeys(file);
            if (loaded != null) {
                modManager.setWorldModOverride(loaded);
                LuaCoreConstants.LOG.info("[WorldMods] Loaded {} LuaCore mod(s) from {}", loaded.size(), file);
                return;
            }
        }

        // Default: inherit currently globally-enabled mods (and persist snapshot so LAN peers get the exact list)
        modManager.clearWorldModOverride();
    }

    public void detachFromWorld(LuaModManager modManager) {
        this.activeWorldFile = null;
        modManager.clearWorldModOverride();
    }

    public void saveCurrentActiveModsToWorld(LuaModManager modManager) {
        Path file = this.activeWorldFile;
        if (file == null) return;
        Set<String> keys = new LinkedHashSet<>();
        for (LuaModContainer c : modManager.activeMods()) {
            if (!c.isLegacyWorkspace()) keys.add(c.uniqueKey());
            else keys.add("__workspace__");
        }
        saveWorldModKeys(file, keys, modManager);
    }

    private static void saveWorldModKeys(Path file, Set<String> keys, LuaModManager modManager) {
        JsonObject root = new JsonObject();
        root.addProperty("schema", 1);
        JsonArray arr = new JsonArray();
        for (String key : keys) {
            JsonObject entry = new JsonObject();
            entry.addProperty("key", key);
            modManager.findByUniqueKey(key).ifPresent(c -> {
                entry.addProperty("id", c.id());
                entry.addProperty("name", c.name());
                entry.addProperty("version", c.version());
                entry.addProperty("sha256", c.sha256());
            });
            arr.add(entry);
        }
        root.add("mods", arr);
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LuaCoreConstants.LOG.warn("[WorldMods] Failed saving {}: {}", file, e.getMessage());
        }
    }

    @Nullable
    private static Set<String> readWorldModKeys(Path file) {
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            if (!root.has("mods") || !root.get("mods").isJsonArray()) return null;
            Set<String> keys = new LinkedHashSet<>();
            for (JsonElement el : root.getAsJsonArray("mods")) {
                if (el.isJsonPrimitive()) {
                    keys.add(el.getAsString());
                } else if (el.isJsonObject()) {
                    JsonObject obj = el.getAsJsonObject();
                    if (obj.has("key")) keys.add(obj.get("key").getAsString());
                    else if (obj.has("id")) keys.add(obj.get("id").getAsString());
                }
            }
            return keys;
        } catch (Exception e) {
            LuaCoreConstants.LOG.warn("[WorldMods] Failed reading {}: {}", file, e.getMessage());
            return null;
        }
    }
}
