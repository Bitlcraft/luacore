package com.luacore.mc.pack;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreFolders;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;

import org.jetbrains.annotations.Nullable;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Virtual forced Resource Pack (`luacore/assets/`) and Data Pack (`luacore/data/`)
 * plus in-memory programmatically generated JSONs (models, blockstates, lang, recipes, worldgen, loot).
 *
 * Layering order (respecting KubeJS 6.1's fixed precedence):
 *   User-selected packs > Dropped .zip packs in assets/ or data/ > LuaCore virtual folder & generated files
 */
public final class VirtualPackManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final LuaCoreFolders folders;
    private final Map<String, byte[]> generatedData = new ConcurrentHashMap<>();
    private final Map<String, byte[]> generatedAssets = new ConcurrentHashMap<>();
    private final Map<String, byte[]> modData = new ConcurrentHashMap<>();
    private final Map<String, byte[]> modAssets = new ConcurrentHashMap<>();
    private final Map<String, byte[]> remoteServerAssets = new ConcurrentHashMap<>();
    private volatile boolean remoteIsolationActive = false;

    public VirtualPackManager(LuaCoreFolders folders) {
        this.folders = folders;
    }

    public void setModPackFiles(Map<String, byte[]> assets, Map<String, byte[]> data) {
        modAssets.clear();
        if (assets != null) {
            for (Map.Entry<String, byte[]> e : assets.entrySet()) {
                modAssets.put(normalizePackPath(e.getKey(), "assets/"), e.getValue());
            }
        }
        modData.clear();
        if (data != null) {
            for (Map.Entry<String, byte[]> e : data.entrySet()) {
                modData.put(normalizePackPath(e.getKey(), "data/"), e.getValue());
            }
        }
    }

    public void setRemoteIsolationActive(boolean active) {
        this.remoteIsolationActive = active;
    }

    public void clearGeneratedData() {
        generatedData.clear();
    }

    public void clearGeneratedAssets() {
        generatedAssets.clear();
    }

    public void setRemoteServerAssets(Map<String, byte[]> assets) {
        remoteServerAssets.clear();
        if (assets != null) {
            for (Map.Entry<String, byte[]> e : assets.entrySet()) {
                remoteServerAssets.put(normalizePackPath(e.getKey(), "assets/"), e.getValue());
            }
        }
    }

    public void clearRemoteServerAssets() {
        remoteServerAssets.clear();
    }

    public boolean hasRemoteServerAssets() {
        return !remoteServerAssets.isEmpty();
    }

    /**
     * Reads a client asset by pack path (e.g. `assets/my_pack/models/entity/boss.bbmodel`),
     * honoring LuaCore's priority: remote server-synced assets > on-disk `luacore/assets/` > generated in-memory assets.
     */
    public Optional<byte[]> readClientAsset(String path) {
        if (path == null || path.isBlank()) return Optional.empty();
        String norm = normalizePackPath(path, "assets/");
        byte[] remote = remoteServerAssets.get(norm);
        if (remote != null) {
            return Optional.of(remote);
        }
        byte[] modFile = modAssets.get(norm);
        if (modFile != null) {
            return Optional.of(modFile);
        }
        if (!remoteIsolationActive) {
            String rel = norm.substring("assets/".length());
            Path diskFile = folders.assetsDir().resolve(rel);
            if (Files.isRegularFile(diskFile)) {
                try {
                    return Optional.of(Files.readAllBytes(diskFile));
                } catch (IOException e) {
                    LuaCoreConstants.LOG.warn("Failed reading client asset {}: {}", diskFile, e.getMessage());
                }
            }
        }
        byte[] gen = generatedAssets.get(norm);
        return Optional.ofNullable(gen);
    }

    /**
     * Collects ALL client-side assets (both programmatically generated models/Base64/pixel-art PNGs,
     * active LuaCore mod assets/, and legacy disk files in `luacore/assets/`) for server sync.
     */
    public Map<String, byte[]> collectAllClientAssets() {
        Map<String, byte[]> all = new TreeMap<>(generatedAssets);
        all.putAll(modAssets);
        Path assetsDir = folders.assetsDir();
        if (Files.isDirectory(assetsDir)) {
            try (Stream<Path> walk = Files.walk(assetsDir)) {
                walk.filter(Files::isRegularFile).forEach(file -> {
                    try {
                        String rel = assetsDir.relativize(file).toString().replace('\\', '/');
                        all.put("assets/" + rel, Files.readAllBytes(file));
                    } catch (IOException e) {
                        LuaCoreConstants.LOG.warn("Failed reading asset file for server sync {}: {}", file, e.getMessage());
                    }
                });
            } catch (IOException e) {
                LuaCoreConstants.LOG.warn("Failed walking assets dir for server sync: {}", e.getMessage());
            }
        }
        return all;
    }

    public void putDataJson(String path, JsonElement json) {
        putDataBytes(path, GSON.toJson(json).getBytes(StandardCharsets.UTF_8));
    }

    public void putDataBytes(String path, byte[] bytes) {
        generatedData.put(normalizePackPath(path, "data/"), bytes);
    }

    public void putAssetJson(String path, JsonElement json) {
        putAssetBytes(path, GSON.toJson(json).getBytes(StandardCharsets.UTF_8));
    }

    public void putAssetBytes(String path, byte[] bytes) {
        generatedAssets.put(normalizePackPath(path, "assets/"), bytes);
    }

    public Map<String, byte[]> generatedDataSnapshot() {
        return Collections.unmodifiableMap(generatedData);
    }

    public Map<String, byte[]> generatedAssetsSnapshot() {
        return Collections.unmodifiableMap(generatedAssets);
    }

    /**
     * Registers LuaCore's virtual pack into Minecraft's PackRepository (called by NeoForge & Fabric pack finders).
     */
    public void registerPacks(PackType type, Consumer<Pack> consumer) {
        var mod = com.luacore.mc.LuaCoreMod.getOrNull();
        if (mod != null) {
            if (type == PackType.SERVER_DATA && !mod.mainConfig().enableVirtualDataPack) return;
            if (type == PackType.CLIENT_RESOURCES && !mod.mainConfig().enableVirtualResourcePack) return;
        }
        String id = type == PackType.SERVER_DATA ? "luacore_virtual_data" : "luacore_virtual_assets";
        Component title = Component.literal(type == PackType.SERVER_DATA ? "LuaCore Virtual Data" : "LuaCore Virtual Assets");
        PackLocationInfo info = new PackLocationInfo(id, title, PackSource.BUILT_IN, Optional.empty());
        Pack.ResourcesSupplier supplier = new Pack.ResourcesSupplier() {
            @Override
            public PackResources openPrimary(PackLocationInfo location) {
                return new VirtualLuaCorePackResources(location, type);
            }

            @Override
            public PackResources openFull(PackLocationInfo location, Pack.Metadata metadata) {
                if (type == PackType.SERVER_DATA) {
                    com.luacore.mc.LuaCoreMod mod = com.luacore.mc.LuaCoreMod.getOrNull();
                    if (mod != null) {
                        mod.onDatapackPackOpen();
                    }
                }
                return new VirtualLuaCorePackResources(location, type);
            }
        };

        PackSelectionConfig selection = new PackSelectionConfig(true, Pack.Position.TOP, false);
        Pack pack = Pack.readMetaAndCreate(info, supplier, type, selection);
        if (pack != null) {
            consumer.accept(pack);
        }
    }

    private static String normalizePackPath(String path, String expectedPrefix) {
        String norm = path.replace('\\', '/');
        while (norm.startsWith("/")) norm = norm.substring(1);
        if (!norm.startsWith(expectedPrefix)) {
            norm = expectedPrefix + norm;
        }
        return norm;
    }

    private final class VirtualLuaCorePackResources implements PackResources {
        private final PackLocationInfo location;
        private final PackType packType;
        private final Path diskDir;
        private final Map<String, byte[]> memoryMap;
        private final Map<String, byte[]> modMap;
        private final String prefix;

        VirtualLuaCorePackResources(PackLocationInfo location, PackType packType) {
            this.location = location;
            this.packType = packType;
            this.diskDir = packType == PackType.SERVER_DATA ? folders.dataDir() : folders.assetsDir();
            this.memoryMap = packType == PackType.SERVER_DATA ? generatedData : generatedAssets;
            this.modMap = packType == PackType.SERVER_DATA ? modData : modAssets;
            this.prefix = packType == PackType.SERVER_DATA ? "data/" : "assets/";
        }

        @Nullable
        @Override
        public IoSupplier<InputStream> getRootResource(String... elements) {
            if (elements.length == 1 && "pack.mcmeta".equals(elements[0])) {
                int format = packType == PackType.SERVER_DATA ? 48 : 34;
                String meta = "{\"pack\":{\"pack_format\":" + format + ",\"description\":\"LuaCore Virtual Pack\"}}";
                byte[] bytes = meta.getBytes(StandardCharsets.UTF_8);
                return () -> new ByteArrayInputStream(bytes);
            }
            return null;
        }

        @Nullable
        @Override
        public IoSupplier<InputStream> getResource(PackType type, ResourceLocation loc) {
            if (type != packType) {
                return null;
            }
            String fullKey = prefix + loc.getNamespace() + "/" + loc.getPath();
            // Remote server-pushed assets take top priority when connected to a LuaCore server!
            if (packType == PackType.CLIENT_RESOURCES && !remoteServerAssets.isEmpty()) {
                byte[] remote = remoteServerAssets.get(fullKey);
                if (remote != null) {
                    return () -> new ByteArrayInputStream(remote);
                }
            }
            // Active LuaCore mod files (folders + .luamod/.zip archives)
            byte[] modBytes = modMap.get(fullKey);
            if (modBytes != null) {
                return () -> new ByteArrayInputStream(modBytes);
            }
            // Disk files override programmatically generated defaults (suppressed during remote isolation)
            if (!(packType == PackType.CLIENT_RESOURCES && remoteIsolationActive)) {
                Path diskFile = diskDir.resolve(loc.getNamespace()).resolve(loc.getPath());
                if (Files.isRegularFile(diskFile)) {
                    return () -> Files.newInputStream(diskFile);
                }
            }
            byte[] mem = memoryMap.get(fullKey);
            if (mem != null) {
                return () -> new ByteArrayInputStream(mem);
            }
            return null;
        }

        @Override
        public void listResources(PackType type, String namespace, String pathPrefix, ResourceOutput output) {
            if (type != packType) {
                return;
            }
            String searchPrefix = prefix + namespace + "/" + (pathPrefix.isEmpty() ? "" : pathPrefix + "/");
            // 1. In-memory generated entries
            for (Map.Entry<String, byte[]> entry : memoryMap.entrySet()) {
                if (entry.getKey().startsWith(searchPrefix)) {
                    String rel = entry.getKey().substring((prefix + namespace + "/").length());
                    ResourceLocation loc = ResourceLocation.tryBuild(namespace, rel);
                    if (loc != null) {
                        byte[] data = entry.getValue();
                        output.accept(loc, () -> new ByteArrayInputStream(data));
                    }
                }
            }
            // 1b. Active LuaCore mod files
            for (Map.Entry<String, byte[]> entry : modMap.entrySet()) {
                if (entry.getKey().startsWith(searchPrefix)) {
                    String rel = entry.getKey().substring((prefix + namespace + "/").length());
                    ResourceLocation loc = ResourceLocation.tryBuild(namespace, rel);
                    if (loc != null) {
                        byte[] data = entry.getValue();
                        output.accept(loc, () -> new ByteArrayInputStream(data));
                    }
                }
            }
            // 2. On-disk folder entries (take precedence over generated; skipped during remote host isolation)
            if (!(packType == PackType.CLIENT_RESOURCES && remoteIsolationActive)) {
                Path nsDir = diskDir.resolve(namespace);
                Path start = pathPrefix.isEmpty() ? nsDir : nsDir.resolve(pathPrefix);
                if (Files.isDirectory(start)) {
                    try (Stream<Path> walk = Files.walk(start)) {
                        walk.filter(Files::isRegularFile).forEach(file -> {
                            String rel = nsDir.relativize(file).toString().replace('\\', '/');
                            ResourceLocation loc = ResourceLocation.tryBuild(namespace, rel);
                            if (loc != null) {
                                output.accept(loc, () -> Files.newInputStream(file));
                            }
                        });
                    } catch (IOException e) {
                        LuaCoreConstants.LOG.warn("Failed walking virtual pack dir {}", start, e);
                    }
                }
            }
            // 3. Remote server-pushed assets (highest precedence while connected to a server!)
            if (packType == PackType.CLIENT_RESOURCES && !remoteServerAssets.isEmpty()) {
                for (Map.Entry<String, byte[]> entry : remoteServerAssets.entrySet()) {
                    if (entry.getKey().startsWith(searchPrefix)) {
                        String rel = entry.getKey().substring((prefix + namespace + "/").length());
                        ResourceLocation loc = ResourceLocation.tryBuild(namespace, rel);
                        if (loc != null) {
                            byte[] data = entry.getValue();
                            output.accept(loc, () -> new ByteArrayInputStream(data));
                        }
                    }
                }
            }
        }

        @Override
        public Set<String> getNamespaces(PackType type) {
            if (type != packType) {
                return Set.of();
            }
            Set<String> namespaces = new LinkedHashSet<>();
            namespaces.add(LuaCoreConstants.MOD_ID);
            namespaces.add("minecraft");
            for (String key : memoryMap.keySet()) {
                if (key.startsWith(prefix)) {
                    String rest = key.substring(prefix.length());
                    int slash = rest.indexOf('/');
                    if (slash > 0) {
                        namespaces.add(rest.substring(0, slash));
                    }
                }
            }
            for (String key : modMap.keySet()) {
                if (key.startsWith(prefix)) {
                    String rest = key.substring(prefix.length());
                    int slash = rest.indexOf('/');
                    if (slash > 0) {
                        namespaces.add(rest.substring(0, slash));
                    }
                }
            }
            if (packType == PackType.CLIENT_RESOURCES) {
                for (String key : remoteServerAssets.keySet()) {
                    if (key.startsWith(prefix)) {
                        String rest = key.substring(prefix.length());
                        int slash = rest.indexOf('/');
                        if (slash > 0) {
                            namespaces.add(rest.substring(0, slash));
                        }
                    }
                }
            }
            if (Files.isDirectory(diskDir)) {
                try (Stream<Path> dirs = Files.list(diskDir)) {
                    dirs.filter(Files::isDirectory).forEach(p -> namespaces.add(p.getFileName().toString()));
                } catch (IOException ignored) {
                }
            }
            return namespaces;
        }

        @Nullable
        @Override
        public <T> T getMetadataSection(MetadataSectionSerializer<T> deserializer) throws IOException {
            IoSupplier<InputStream> supplier = getRootResource("pack.mcmeta");
            if (supplier == null) {
                return null;
            }
            try (InputStream in = supplier.get()) {
                return net.minecraft.server.packs.AbstractPackResources.getMetadataFromStream(deserializer, in);
            }
        }

        @Override
        public PackLocationInfo location() {
            return location;
        }

        @Override
        public void close() {}
    }
}
