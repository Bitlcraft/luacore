package com.luacore.mc.net;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.platform.PlatformServices;
import com.luacore.runtime.script.ScriptSide;
import net.minecraft.server.level.ServerPlayer;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Server -> Client Dynamic Pack & Texture Synchronization Engine ("Plugin-like Server Mode").
 *
 * Allows a Dedicated Server (or LAN host) to hold the ENTIRE LuaCore pack (`content/`, `assets/`,
 * `client_scripts/`, `server_scripts/`, `data/`), while connecting clients ONLY need `luacore.jar`
 * with an empty `luacore/` folder:
 *  1. On join: streams compressed virtual assets (PNGs, Base64/pixel-art textures, dynamic models),
 *     dynamic content definitions (items, blocks, menus), and `client_scripts/*.lua` in safe 180 KB chunks.
 *  2. Client mounts assets into VirtualPackManager, loads remote defs/scripts, and auto-reloads textures.
 *  3. On `/reload`, `/luacore reload`, `/luacore reload_textures`, or Lua `server:reload_client_textures()`:
 *     re-computes SHA-256 and pushes fresh pack + triggers instant client resource pack reload!
 */
public final class ServerPackSync {
    private static final int CHUNK_SIZE_BYTES = 180 * 1024; // Safe under MC 1.21.1 packet size limits

    public record PackBundle(String sha256, byte[] zipBytes, int assetCount, int clientScriptCount) {}

    private static final class IncomingTransfer {
        final String sha256;
        final int totalChunks;
        final boolean forceReloadTextures;
        final byte[][] chunks;
        int receivedCount = 0;

        IncomingTransfer(String sha256, int totalChunks, boolean forceReloadTextures) {
            this.sha256 = sha256;
            this.totalChunks = totalChunks;
            this.forceReloadTextures = forceReloadTextures;
            this.chunks = new byte[totalChunks][];
        }
    }

    private static final Map<String, IncomingTransfer> INCOMING = new ConcurrentHashMap<>();
    private static volatile String lastAppliedClientSha256 = "";

    private ServerPackSync() {}

    public static PackBundle buildBundle(LuaCoreMod mod) {
        // Ensure carrier model overrides include every registered item & block before snapshotting assets
        mod.contentManager().generateCarrierFallbackModels();

        Map<String, byte[]> entries = new TreeMap<>();

        // 1. Dynamic content snapshot (items, blocks, entities, menus, portals) + custom JEI categories/recipes
        String contentJson = mod.contentManager().serializeDynamicSnapshotJson();
        entries.put("__luacore__/content.json", contentJson.getBytes(StandardCharsets.UTF_8));
        String viewerJson = mod.clientSystems().serializeViewerSnapshotJson();
        entries.put("__luacore__/viewer_categories.json", viewerJson.getBytes(StandardCharsets.UTF_8));

        // 2. All client assets (generated models, decoded Base64/pixel-art PNGs, disk assets/)
        Map<String, byte[]> clientAssets = mod.virtualPacks().collectAllClientAssets();
        entries.putAll(clientAssets);

        // 3. Server's client_scripts/*.lua (both active LuaCore mods + legacy workspace!)
        int clientScriptCount = 0;
        for (var luaMod : mod.modManager().activeMods()) {
            if (luaMod.isLegacyWorkspace()) continue;
            for (String rel : luaMod.listFilesUnder("client_scripts")) {
                if (!rel.toLowerCase(Locale.ROOT).endsWith(".lua")) continue;
                String subRel = rel.substring("client_scripts/".length());
                var bytes = luaMod.readFileBytes(rel);
                if (bytes.isPresent()) {
                    entries.put("__luacore__/client_scripts/" + luaMod.id() + "/" + subRel, bytes.get());
                    clientScriptCount++;
                }
            }
            for (String rel : luaMod.listFilesUnder("lib")) {
                if (!rel.toLowerCase(Locale.ROOT).endsWith(".lua")) continue;
                String subRel = rel.substring("lib/".length());
                var bytes = luaMod.readFileBytes(rel);
                if (bytes.isPresent()) {
                    entries.put("__luacore__/lib/" + subRel, bytes.get());
                }
            }
        }
        Path clientDir = mod.folders().clientScriptsDir();
        if (Files.isDirectory(clientDir)) {
            try (Stream<Path> walk = Files.walk(clientDir)) {
                List<Path> files = walk.filter(Files::isRegularFile)
                        .filter(p -> p.toString().endsWith(".lua"))
                        .sorted()
                        .toList();
                for (Path f : files) {
                    String rel = clientDir.relativize(f).toString().replace('\\', '/');
                    entries.put("__luacore__/client_scripts/" + rel, Files.readAllBytes(f));
                    clientScriptCount++;
                }
            } catch (IOException e) {
                LuaCoreConstants.LOG.warn("Failed collecting client_scripts for server sync: {}", e.getMessage());
            }
        }

        // 4. Shared lib/*.lua so server-pushed client_scripts can require() helpers seamlessly
        Path libDir = mod.folders().libDir();
        if (Files.isDirectory(libDir)) {
            try (Stream<Path> walk = Files.walk(libDir)) {
                List<Path> files = walk.filter(Files::isRegularFile)
                        .filter(p -> p.toString().endsWith(".lua"))
                        .sorted()
                        .toList();
                for (Path f : files) {
                    String rel = libDir.relativize(f).toString().replace('\\', '/');
                    entries.put("__luacore__/lib/" + rel, Files.readAllBytes(f));
                }
            } catch (IOException e) {
                LuaCoreConstants.LOG.warn("Failed collecting lib scripts for server sync: {}", e.getMessage());
            }
        }

        byte[] zipBytes = zipDeterministic(entries);
        String sha256 = sha256Hex(zipBytes);
        return new PackBundle(sha256, zipBytes, clientAssets.size(), clientScriptCount);
    }

    public static void sendBundleToPlayer(ServerPlayer player, PackBundle bundle, boolean forceReloadTextures) {
        byte[] data = bundle.zipBytes();
        int totalChunks = Math.max(1, (data.length + CHUNK_SIZE_BYTES - 1) / CHUNK_SIZE_BYTES);
        String syncId = UUID.randomUUID().toString().substring(0, 12);

        for (int i = 0; i < totalChunks; i++) {
            int start = i * CHUNK_SIZE_BYTES;
            int end = Math.min(data.length, start + CHUNK_SIZE_BYTES);
            byte[] slice = Arrays.copyOfRange(data, start, end);
            PlatformServices.INSTANCE.sendServerPackChunk(player, new LuaCorePayloads.ServerPackChunkPayload(
                    syncId, bundle.sha256(), i, totalChunks, forceReloadTextures, slice));
        }
        LuaCoreConstants.LOG.info("[ServerSync] Sent pack {} ({} KB, {} chunks, {} assets, {} client scripts, forceReload={}) to {}",
                bundle.sha256().substring(0, Math.min(8, bundle.sha256().length())),
                Math.max(1, data.length / 1024), totalChunks, bundle.assetCount(), bundle.clientScriptCount(),
                forceReloadTextures, player.getGameProfile().getName());
    }

    public static void handleChunkOnClient(LuaCorePayloads.ServerPackChunkPayload payload) {
        if (payload.totalChunks() <= 0 || payload.chunkIndex() < 0 || payload.chunkIndex() >= payload.totalChunks()) {
            return;
        }
        IncomingTransfer transfer = INCOMING.computeIfAbsent(payload.syncId(),
                k -> new IncomingTransfer(payload.sha256(), payload.totalChunks(), payload.forceReloadTextures()));
        synchronized (transfer) {
            if (transfer.chunks[payload.chunkIndex()] == null) {
                transfer.chunks[payload.chunkIndex()] = payload.chunkData();
                transfer.receivedCount++;
            }
            if (transfer.receivedCount < transfer.totalChunks) {
                return;
            }
        }
        INCOMING.remove(payload.syncId());

        ByteArrayOutputStream combined = new ByteArrayOutputStream();
        for (byte[] part : transfer.chunks) {
            if (part != null) combined.writeBytes(part);
        }
        applyBundleOnClient(transfer.sha256, combined.toByteArray(), transfer.forceReloadTextures);
    }

    private static void applyBundleOnClient(String sha256, byte[] zipBytes, boolean forceReloadTextures) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return;

        boolean hashChanged = !sha256.equals(lastAppliedClientSha256);
        if (!hashChanged && !forceReloadTextures) {
            LuaCoreConstants.LOG.debug("[ServerSync] Client already has pack {}, skipping redundant reload.", sha256);
            return;
        }

        Map<String, byte[]> remoteAssets = new LinkedHashMap<>();
        Map<String, String> remoteClientScripts = new LinkedHashMap<>();
        Map<String, String> remoteLibs = new LinkedHashMap<>();
        String contentJson = null;
        String viewerJson = null;

        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                String name = entry.getName().replace('\\', '/');
                byte[] bytes = zis.readAllBytes();
                if ("__luacore__/content.json".equals(name)) {
                    contentJson = new String(bytes, StandardCharsets.UTF_8);
                } else if ("__luacore__/viewer_categories.json".equals(name)) {
                    viewerJson = new String(bytes, StandardCharsets.UTF_8);
                } else if (name.startsWith("__luacore__/client_scripts/") && name.endsWith(".lua")) {
                    remoteClientScripts.put(name.substring("__luacore__/client_scripts/".length()),
                            new String(bytes, StandardCharsets.UTF_8));
                } else if (name.startsWith("__luacore__/lib/") && name.endsWith(".lua")) {
                    remoteLibs.put(name.substring("__luacore__/lib/".length()),
                            new String(bytes, StandardCharsets.UTF_8));
                } else if (name.startsWith("assets/")) {
                    remoteAssets.put(name, bytes);
                }
            }
        } catch (IOException e) {
            LuaCoreConstants.LOG.error("[ServerSync] Failed unpacking server pack bundle: {}", e.getMessage());
            return;
        }

        // 1. Apply remote items, blocks, entities, menus, portals & custom JEI categories
        if (contentJson != null) {
            mod.contentManager().applyRemoteSnapshotJson(contentJson);
        }
        if (viewerJson != null) {
            mod.clientSystems().applyRemoteViewerSnapshotJson(viewerJson);
        }

        // 2. Mount remote textures, models, blockstates & dynamic carrier overrides into VirtualPackManager
        mod.virtualPacks().setRemoteServerAssets(remoteAssets);

        // 3. Execute server-pushed client_scripts (tooltips, lang overrides, HUD, JEI rules) cleanly on client
        if (!remoteClientScripts.isEmpty() || !remoteLibs.isEmpty()) {
            mod.applyRemoteClientScripts(remoteLibs, remoteClientScripts);
        }

        lastAppliedClientSha256 = sha256;
        LuaCoreConstants.LOG.info("[ServerSync] Applied server pack {} ({} remote assets, {} client scripts). Reloading client textures...",
                sha256.substring(0, Math.min(8, sha256.length())), remoteAssets.size(), remoteClientScripts.size());

        if (mod.config().common().autoReloadClientTextures || forceReloadTextures) {
            PlatformServices.INSTANCE.triggerClientResourceReload("Server pack sync (" + sha256.substring(0, Math.min(8, sha256.length())) + ")");
        }
    }

    public static void handleForceReloadOnClient(LuaCorePayloads.ForceTextureReloadPayload payload) {
        LuaCoreConstants.LOG.info("[ServerSync] Server requested client texture reload: {}", payload.reason());
        PlatformServices.INSTANCE.triggerClientResourceReload(payload.reason());
    }

    public static void onClientDisconnect() {
        INCOMING.clear();
        lastAppliedClientSha256 = "";
        LanModSync.onClientDisconnect();
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null) {
            boolean hadRemote = mod.virtualPacks().hasRemoteServerAssets()
                    || mod.contentManager().hasRemoteDefinitions()
                    || mod.modManager().isRemoteHostSessionActive();
            mod.virtualPacks().clearRemoteServerAssets();
            mod.contentManager().clearRemoteDefinitions();
            mod.clientSystems().clearRemoteViewerDefinitions();
            mod.clearRemoteClientScripts();
            mod.clearRemoteHostModIsolation();
            if (hadRemote) {
                mod.reloadClientScripts();
                PlatformServices.INSTANCE.triggerClientResourceReload("Disconnected from LuaCore server");
            }
        }
    }

    private static byte[] zipDeterministic(Map<String, byte[]> entries) {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                ZipEntry ze = new ZipEntry(e.getKey());
                ze.setTime(0L); // Deterministic SHA-256 across rebuilds!
                zos.putNextEntry(ze);
                zos.write(e.getValue());
                zos.closeEntry();
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed building server pack zip", e);
        }
        return baos.toByteArray();
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] dig = md.digest(bytes);
            StringBuilder sb = new StringBuilder(dig.length * 2);
            for (byte b : dig) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(Arrays.hashCode(bytes));
        }
    }
}
