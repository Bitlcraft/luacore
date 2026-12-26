package com.luacore.mc.net;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.platform.PlatformServices;
import com.luacore.runtime.modloader.LuaModContainer;
import com.luacore.runtime.modloader.LuaModManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Type;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * LAN & Multiplayer Required LuaCore Mod Handshake, SHA-256 Verification, Collision-Safe Saving,
 * and Extra-Local-Mod Isolation Engine!
 *
 * Flow when Player B joins Player A's LAN world or Dedicated Server:
 *  1. Host sends {@link LuaCorePayloads.WorldModOfferPayload} with every active LuaCore mod & its SHA-256.
 *  2. Client B compares hashes against `luacore/mods/`:
 *     - Exact `(id, sha256)` match -> already installed
 *     - Same `id` with different `sha256` -> will be saved as `<id>_<6rand>.luamod` (NEVER overwrites Player B's copy!)
 *     - Missing -> will be downloaded from host into `luacore/mods/`
 *     - Extra local mods on Client B NOT in host's world -> isolated (`ISOLATED_REMOTE`) for the duration of the session!
 *  3. If anything must be downloaded, Client B gets a modal consent & progress screen (`RemoteModsOfferScreen`).
 *  4. On acceptance, Host streams only the requested `.luamod` archives in 180 KB chunks; Client B writes them to
 *     `luacore/mods/`, applies host mod isolation, hot-activates via Dual-Engine, and reloads client resources!
 */
public final class LanModSync {
    private static final Gson GSON = new GsonBuilder().create();
    private static final Type OFFER_LIST_TYPE = new TypeToken<List<OfferedMod>>() {}.getType();
    private static final Type STRING_LIST_TYPE = new TypeToken<List<String>>() {}.getType();
    private static final int CHUNK_SIZE_BYTES = 180 * 1024;

    public record OfferedMod(
            String id,
            String name,
            String version,
            String authors,
            String description,
            String sha256,
            long sizeBytes,
            boolean preferNative,
            boolean usesJavaBridge
    ) {}

    public enum MatchState {
        MATCHED,
        MISSING,
        HASH_MISMATCH_COLLISION
    }

    public record EvaluatedOfferEntry(OfferedMod offered, MatchState matchState, String existingLocalVersion) {}

    public record PendingOfferState(
            String sessionId,
            String hostName,
            List<EvaluatedOfferEntry> entries,
            Map<String, String> requiredIdToSha256,
            int extraLocalModsCount,
            long totalDownloadBytes
    ) {
        public List<String> missingOrMismatchedIds() {
            List<String> out = new ArrayList<>();
            for (EvaluatedOfferEntry e : entries) {
                if (e.matchState() != MatchState.MATCHED) out.add(e.offered().id());
            }
            return out;
        }
    }

    public record DownloadProgress(String currentModId, int modIndex, int totalMods, int chunkIndex, int totalChunks, long bytesReceived) {}

    private static final class IncomingModTransfer {
        final String modId;
        final String sha256;
        final int totalChunks;
        final byte[][] chunks;
        int receivedChunks = 0;

        IncomingModTransfer(String modId, String sha256, int totalChunks) {
            this.modId = modId;
            this.sha256 = sha256;
            this.totalChunks = totalChunks;
            this.chunks = new byte[totalChunks][];
        }
    }

    private static final class ActiveClientDownload {
        final PendingOfferState offer;
        final Map<String, IncomingModTransfer> transfers = new ConcurrentHashMap<>();
        final Map<String, byte[]> completedMods = new ConcurrentHashMap<>();
        final int expectedModCount;
        long totalBytesReceived = 0;

        ActiveClientDownload(PendingOfferState offer, int expectedModCount) {
            this.offer = offer;
            this.expectedModCount = expectedModCount;
        }
    }

    // Server-side: active pending session ID -> list of active LuaModContainers offered to that player
    private static final Map<String, Map<String, LuaModContainer>> SERVER_SESSIONS = new ConcurrentHashMap<>();

    // Client-side: current offer & download state + UI callbacks registered by client initializer
    private static volatile PendingOfferState activeClientOffer = null;
    private static volatile ActiveClientDownload activeClientDownload = null;
    private static volatile Consumer<PendingOfferState> clientOfferScreenOpener = offer -> {};
    private static volatile Consumer<DownloadProgress> clientProgressListener = progress -> {};
    private static volatile Runnable clientOfferScreenCloser = () -> {};

    private LanModSync() {}

    public static void registerClientUiHooks(
            Consumer<PendingOfferState> opener,
            Consumer<DownloadProgress> progressListener,
            Runnable closer
    ) {
        clientOfferScreenOpener = opener != null ? opener : offer -> {};
        clientProgressListener = progressListener != null ? progressListener : p -> {};
        clientOfferScreenCloser = closer != null ? closer : () -> {};
    }

    // ── Server / LAN Host Side ───────────────────────────────────────────────

    public static void onPlayerJoinServer(LuaCoreMod mod, ServerPlayer player) {
        if (player == null || !mod.mainConfig().enableLanModAutoDownload) return;
        MinecraftServer srv = player.getServer();
        if (srv == null) return;
        // Local singleplayer host already owns the world mods
        if (!srv.isDedicatedServer() && srv.isSingleplayerOwner(player.getGameProfile())) return;

        List<OfferedMod> offered = new ArrayList<>();
        Map<String, LuaModContainer> sessionMods = new LinkedHashMap<>();
        for (LuaModContainer c : mod.modManager().activeMods()) {
            if (c.isLegacyWorkspace()) continue;
            offered.add(new OfferedMod(
                    c.id(), c.name(), c.version(), c.manifest().authorsString(),
                    c.manifest().description(), c.sha256(), c.sizeBytes(),
                    c.manifest().preferNative(), c.usesJavaBridge()
            ));
            sessionMods.put(c.id(), c);
        }

        String sessionId = UUID.randomUUID().toString().substring(0, 12);
        SERVER_SESSIONS.put(sessionId, sessionMods);
        String hostName = srv.isDedicatedServer() ? "Server" : srv.getSingleplayerProfile() != null
                ? srv.getSingleplayerProfile().getName() + " (LAN)" : "LAN Host";

        PlatformServices.INSTANCE.sendWorldModOffer(player, new LuaCorePayloads.WorldModOfferPayload(
                sessionId, hostName, GSON.toJson(offered)
        ));
        LuaCoreConstants.LOG.info("[LanModSync] Sent world mod offer {} ({} mod(s)) to {}",
                sessionId, offered.size(), player.getGameProfile().getName());
    }

    public static void handleClientResponseOnServer(LuaCoreMod mod, ServerPlayer player, LuaCorePayloads.WorldModResponsePayload response) {
        Map<String, LuaModContainer> sessionMods = SERVER_SESSIONS.remove(response.sessionId());
        if (!response.accepted()) {
            player.connection.disconnect(Component.translatable("luacore.lan.disconnect.declined"));
            return;
        }
        if (sessionMods == null) return;

        List<String> requestedIds;
        try {
            requestedIds = GSON.fromJson(response.requestedModIdsJson(), STRING_LIST_TYPE);
        } catch (Exception e) {
            requestedIds = List.of();
        }
        if (requestedIds == null || requestedIds.isEmpty()) {
            return;
        }

        List<LuaModContainer> toSend = new ArrayList<>();
        long maxBytes = (long) mod.mainConfig().maxLanDownloadMb * 1024L * 1024L;
        long totalBytes = 0;
        Map<String, byte[]> packed = new LinkedHashMap<>();

        for (String reqId : requestedIds) {
            LuaModContainer c = sessionMods.get(reqId);
            if (c == null) continue;
            try {
                byte[] bytes = c.exportToLuamodBytes();
                totalBytes += bytes.length;
                if (totalBytes > maxBytes) {
                    player.connection.disconnect(Component.translatable(
                            "luacore.lan.disconnect.size_limit", mod.mainConfig().maxLanDownloadMb));
                    return;
                }
                toSend.add(c);
                packed.put(c.id(), bytes);
            } catch (IOException e) {
                LuaCoreConstants.LOG.error("[LanModSync] Failed packing mod {} for LAN stream: {}", c.id(), e.getMessage());
            }
        }

        int totalMods = toSend.size();
        for (int mIdx = 0; mIdx < totalMods; mIdx++) {
            LuaModContainer c = toSend.get(mIdx);
            byte[] data = packed.get(c.id());
            int totalChunks = Math.max(1, (data.length + CHUNK_SIZE_BYTES - 1) / CHUNK_SIZE_BYTES);
            for (int ci = 0; ci < totalChunks; ci++) {
                int start = ci * CHUNK_SIZE_BYTES;
                int end = Math.min(data.length, start + CHUNK_SIZE_BYTES);
                byte[] slice = Arrays.copyOfRange(data, start, end);
                PlatformServices.INSTANCE.sendRemoteModChunk(player, new LuaCorePayloads.RemoteModChunkPayload(
                        response.sessionId(), c.id(), c.sha256(), mIdx, totalMods, ci, totalChunks, slice
                ));
            }
        }
        LuaCoreConstants.LOG.info("[LanModSync] Streamed {} mod(s) ({} KB) to {}",
                totalMods, Math.max(1, totalBytes / 1024), player.getGameProfile().getName());
    }

    // ── Client Side ──────────────────────────────────────────────────────────

    public static void handleOfferOnClient(LuaCorePayloads.WorldModOfferPayload payload) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return;

        List<OfferedMod> offered;
        try {
            offered = GSON.fromJson(payload.requiredModsJson(), OFFER_LIST_TYPE);
        } catch (Exception e) {
            LuaCoreConstants.LOG.error("[LanModSync] Malformed WorldModOfferPayload: {}", e.getMessage());
            return;
        }
        if (offered == null) offered = List.of();

        LuaModManager mm = mod.modManager();
        mm.discoverAndResolve(PlatformServices.INSTANCE::isModLoaded, PlatformServices.INSTANCE::getModVersion);

        List<EvaluatedOfferEntry> evaluated = new ArrayList<>();
        Map<String, String> requiredIdToSha = new LinkedHashMap<>();
        long downloadBytes = 0;
        boolean needsDownload = false;

        for (OfferedMod om : offered) {
            requiredIdToSha.put(om.id(), om.sha256());
            Optional<LuaModContainer> exact = mm.findByIdAndSha(om.id(), om.sha256());
            if (exact.isPresent()) {
                evaluated.add(new EvaluatedOfferEntry(om, MatchState.MATCHED, exact.get().version()));
                continue;
            }
            // Check if a different version/hash with the same ID already exists locally
            String localVer = null;
            for (LuaModContainer local : mm.allMods()) {
                if (!local.isLegacyWorkspace() && local.id().equals(om.id())) {
                    localVer = local.version() + " #" + local.shortHash();
                    break;
                }
            }
            if (localVer != null) {
                evaluated.add(new EvaluatedOfferEntry(om, MatchState.HASH_MISMATCH_COLLISION, localVer));
            } else {
                evaluated.add(new EvaluatedOfferEntry(om, MatchState.MISSING, ""));
            }
            downloadBytes += Math.max(1024L, om.sizeBytes());
            needsDownload = true;
        }

        // Count extra local LuaCore mods on Client B that are NOT part of Host A's world
        int extraLocalMods = 0;
        for (LuaModContainer local : mm.allMods()) {
            if (local.isLegacyWorkspace()) {
                if (local.isRunnable()) extraLocalMods++;
                continue;
            }
            String expectedSha = requiredIdToSha.get(local.id());
            boolean allowed = expectedSha != null && expectedSha.equalsIgnoreCase(local.sha256());
            if (!allowed && local.isRunnable()) {
                extraLocalMods++;
            }
        }

        PendingOfferState offerState = new PendingOfferState(
                payload.sessionId(), payload.hostName(), evaluated, requiredIdToSha, extraLocalMods, downloadBytes
        );
        activeClientOffer = offerState;

        if (!needsDownload) {
            // No files to download — apply host mod isolation immediately if client has extra personal mods!
            if (extraLocalMods > 0 && mod.mainConfig().enforceHostModIsolation) {
                mod.applyRemoteHostModIsolation(requiredIdToSha);
                PlatformServices.INSTANCE.triggerClientResourceReload("Host world mod isolation");
                PlatformServices.INSTANCE.showClientToast(
                        Component.translatable("luacore.lan.toast.isolated.title").withStyle(ChatFormatting.YELLOW),
                        Component.translatable("luacore.lan.toast.isolated.sub", extraLocalMods),
                        new ItemStack(Items.SHIELD)
                );
            }
            PlatformServices.INSTANCE.sendWorldModResponse(new LuaCorePayloads.WorldModResponsePayload(
                    payload.sessionId(), true, "[]"
            ));
            return;
        }

        if (!mod.mainConfig().enableLanModAutoDownload) {
            PlatformServices.INSTANCE.showClientToast(
                    Component.translatable("luacore.lan.toast.disabled.title").withStyle(ChatFormatting.RED),
                    Component.translatable("luacore.lan.toast.disabled.sub"),
                    new ItemStack(Items.BARRIER)
            );
            return;
        }

        // Open modal consent & download screen for Player B!
        clientOfferScreenOpener.accept(offerState);
    }

    public static void acceptPendingOfferOnClient(PendingOfferState offer) {
        List<String> missing = offer.missingOrMismatchedIds();
        activeClientDownload = new ActiveClientDownload(offer, missing.size());
        PlatformServices.INSTANCE.sendWorldModResponse(new LuaCorePayloads.WorldModResponsePayload(
                offer.sessionId(), true, GSON.toJson(missing)
        ));
    }

    public static void declinePendingOfferOnClient(PendingOfferState offer) {
        activeClientOffer = null;
        activeClientDownload = null;
        PlatformServices.INSTANCE.sendWorldModResponse(new LuaCorePayloads.WorldModResponsePayload(
                offer.sessionId(), false, "[]"
        ));
        PlatformServices.INSTANCE.disconnectClientFromServer(
                Component.translatable("luacore.lan.disconnect.client_declined"));
    }

    public static void handleRemoteModChunkOnClient(LuaCorePayloads.RemoteModChunkPayload payload) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        ActiveClientDownload dl = activeClientDownload;
        if (mod == null || dl == null || !dl.offer.sessionId().equals(payload.sessionId())) return;

        long maxBytes = (long) mod.mainConfig().maxLanDownloadMb * 1024L * 1024L;
        dl.totalBytesReceived += payload.chunkData().length;
        if (dl.totalBytesReceived > maxBytes) {
            activeClientDownload = null;
            clientOfferScreenCloser.run();
            PlatformServices.INSTANCE.disconnectClientFromServer(Component.translatable(
                    "luacore.lan.disconnect.client_limit", mod.mainConfig().maxLanDownloadMb));
            return;
        }

        IncomingModTransfer tr = dl.transfers.computeIfAbsent(payload.modId(),
                k -> new IncomingModTransfer(payload.modId(), payload.sha256(), Math.max(1, payload.totalChunks())));
        boolean finishedMod = false;
        synchronized (tr) {
            if (payload.chunkIndex() >= 0 && payload.chunkIndex() < tr.chunks.length && tr.chunks[payload.chunkIndex()] == null) {
                tr.chunks[payload.chunkIndex()] = payload.chunkData();
                tr.receivedChunks++;
            }
            if (tr.receivedChunks >= tr.totalChunks) {
                finishedMod = true;
            }
        }

        clientProgressListener.accept(new DownloadProgress(
                payload.modId(), payload.modIndex(), Math.max(1, payload.totalMods()),
                tr.receivedChunks, tr.totalChunks, dl.totalBytesReceived
        ));

        if (finishedMod) {
            ByteArrayOutputStream combined = new ByteArrayOutputStream();
            for (byte[] part : tr.chunks) {
                if (part != null) combined.writeBytes(part);
            }
            dl.completedMods.put(payload.modId(), combined.toByteArray());
        }

        if (dl.completedMods.size() >= dl.expectedModCount) {
            finalizeClientDownloads(mod, dl);
        }
    }

    private static void finalizeClientDownloads(LuaCoreMod mod, ActiveClientDownload dl) {
        activeClientDownload = null;
        int installedCount = 0;
        int renamedCount = 0;
        boolean anyPreferNative = false;

        for (EvaluatedOfferEntry entry : dl.offer.entries()) {
            if (entry.matchState() == MatchState.MATCHED) continue;
            byte[] bytes = dl.completedMods.get(entry.offered().id());
            if (bytes == null) continue;
            try {
                LuaModManager.InstallResult res = mod.modManager().installDownloadedMod(
                        entry.offered().id(),
                        entry.offered().sha256(),
                        bytes,
                        PlatformServices.INSTANCE::isModLoaded,
                        PlatformServices.INSTANCE::getModVersion
                );
                installedCount++;
                if (res.renamedForCollision()) renamedCount++;
                if (entry.offered().preferNative()) anyPreferNative = true;
            } catch (IOException e) {
                LuaCoreConstants.LOG.error("[LanModSync] Failed saving downloaded mod {}: {}", entry.offered().id(), e.getMessage());
            }
        }

        // Isolate client strictly to host world's mod hashes and reload resources!
        mod.applyRemoteHostModIsolation(dl.offer.requiredIdToSha256());
        PlatformServices.INSTANCE.triggerClientResourceReload("Downloaded LAN LuaCore mods");
        clientOfferScreenCloser.run();

        MutableComponent subtitle = Component.translatable("luacore.lan.toast.installed.sub", installedCount);
        if (renamedCount > 0) {
            subtitle.append(Component.translatable("luacore.lan.toast.installed.renamed", renamedCount));
        }
        if (anyPreferNative) {
            subtitle.append(Component.translatable("luacore.lan.toast.installed.native"));
        }
        PlatformServices.INSTANCE.showClientToast(
                Component.translatable("luacore.lan.toast.installed.title").withStyle(ChatFormatting.GREEN),
                subtitle,
                new ItemStack(Items.EMERALD)
        );
    }

    public static void onClientDisconnect() {
        activeClientOffer = null;
        activeClientDownload = null;
    }
}
