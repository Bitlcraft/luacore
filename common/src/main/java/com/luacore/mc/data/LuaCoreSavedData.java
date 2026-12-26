package com.luacore.mc.data;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.runtime.dsl.StageStore;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cross-loader Minecraft 1.21.1 {@link SavedData} backing persistent LuaCore state:
 *  - `player.data` (per-UUID CompoundTag)
 *  - `level.data`  (per-dimension CompoundTag)
 *  - `server.data` (global world CompoundTag)
 *  - `StageStore`  (per-UUID progression stages)
 *
 * Stored in the Overworld's `data/luacore_persistent_data.dat`, automatically marked dirty
 * on any mutation via {@link com.luacore.mc.bridge.NbtBridge} and {@link StageStore},
 * and cleanly detached on server stop so Singleplayer world switches never leak state!
 */
public final class LuaCoreSavedData extends SavedData {
    public static final String DATA_NAME = "luacore_persistent_data";

    public static final SavedData.Factory<LuaCoreSavedData> FACTORY =
            new SavedData.Factory<>(LuaCoreSavedData::new, LuaCoreSavedData::load, null);

    private final Map<UUID, CompoundTag> playerData = new ConcurrentHashMap<>();
    private final Map<String, CompoundTag> levelData = new ConcurrentHashMap<>();
    private CompoundTag serverData = new CompoundTag();
    private volatile @Nullable StageStore boundStageStore;

    public LuaCoreSavedData() {}

    @Nullable
    public static LuaCoreSavedData attach(MinecraftServer server, StageStore stageStore) {
        if (server == null) return null;
        ServerLevel overworld = server.overworld();
        if (overworld == null) return null;
        LuaCoreSavedData data = overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
        data.bindStageStore(stageStore);
        return data;
    }

    private void bindStageStore(StageStore stageStore) {
        this.boundStageStore = stageStore;
        if (stageStore != null) {
            if (!pendingLoadedStages.isEmpty()) {
                stageStore.loadAllWithoutNotify(pendingLoadedStages);
                pendingLoadedStages.clear();
            }
            stageStore.setOnChange(this::setDirty);
        }
    }

    public void detach() {
        setDirty();
        if (boundStageStore != null) {
            boundStageStore.setOnChange(null);
            boundStageStore = null;
        }
    }

    private final Map<UUID, Collection<String>> pendingLoadedStages = new LinkedHashMap<>();

    public CompoundTag getOrCreatePlayerData(UUID uuid) {
        return playerData.computeIfAbsent(uuid, k -> new CompoundTag());
    }

    public CompoundTag getOrCreateLevelData(String dimensionId) {
        return levelData.computeIfAbsent(dimensionId, k -> new CompoundTag());
    }

    public CompoundTag getServerData() {
        return serverData;
    }

    public static LuaCoreSavedData load(CompoundTag root, HolderLookup.Provider registries) {
        LuaCoreSavedData data = new LuaCoreSavedData();
        if (root.contains("players", Tag.TAG_COMPOUND)) {
            CompoundTag playersTag = root.getCompound("players");
            for (String key : playersTag.getAllKeys()) {
                try {
                    UUID uuid = UUID.fromString(key);
                    data.playerData.put(uuid, playersTag.getCompound(key).copy());
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        if (root.contains("levels", Tag.TAG_COMPOUND)) {
            CompoundTag levelsTag = root.getCompound("levels");
            for (String dim : levelsTag.getAllKeys()) {
                data.levelData.put(dim, levelsTag.getCompound(dim).copy());
            }
        }
        if (root.contains("server", Tag.TAG_COMPOUND)) {
            data.serverData = root.getCompound("server").copy();
        }
        if (root.contains("stages", Tag.TAG_COMPOUND)) {
            CompoundTag stagesTag = root.getCompound("stages");
            for (String key : stagesTag.getAllKeys()) {
                try {
                    UUID uuid = UUID.fromString(key);
                    ListTag list = stagesTag.getList(key, Tag.TAG_STRING);
                    List<String> parsed = new ArrayList<>(list.size());
                    for (int i = 0; i < list.size(); i++) {
                        parsed.add(list.getString(i));
                    }
                    if (!parsed.isEmpty()) {
                        data.pendingLoadedStages.put(uuid, parsed);
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        LuaCoreConstants.LOG.info("Loaded LuaCore persistent SavedData ({} players, {} levels, {} staged players).",
                data.playerData.size(), data.levelData.size(), data.pendingLoadedStages.size());
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        CompoundTag playersTag = new CompoundTag();
        for (Map.Entry<UUID, CompoundTag> e : playerData.entrySet()) {
            if (!e.getValue().isEmpty()) {
                playersTag.put(e.getKey().toString(), e.getValue().copy());
            }
        }
        root.put("players", playersTag);

        CompoundTag levelsTag = new CompoundTag();
        for (Map.Entry<String, CompoundTag> e : levelData.entrySet()) {
            if (!e.getValue().isEmpty()) {
                levelsTag.put(e.getKey(), e.getValue().copy());
            }
        }
        root.put("levels", levelsTag);

        root.put("server", serverData.copy());

        CompoundTag stagesTag = new CompoundTag();
        StageStore store = this.boundStageStore;
        if (store != null) {
            for (Map.Entry<UUID, Set<String>> e : store.snapshotAll().entrySet()) {
                ListTag list = new ListTag();
                for (String s : e.getValue()) {
                    list.add(StringTag.valueOf(s));
                }
                stagesTag.put(e.getKey().toString(), list);
            }
        } else {
            for (Map.Entry<UUID, Collection<String>> e : pendingLoadedStages.entrySet()) {
                ListTag list = new ListTag();
                for (String s : e.getValue()) {
                    list.add(StringTag.valueOf(s));
                }
                stagesTag.put(e.getKey().toString(), list);
            }
        }
        root.put("stages", stagesTag);
        return root;
    }
}
