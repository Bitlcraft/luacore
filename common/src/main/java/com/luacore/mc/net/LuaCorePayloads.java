package com.luacore.mc.net;

import com.luacore.mc.LuaCoreConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Unified MC 1.21.1 CustomPacketPayload definitions shared cleanly between NeoForge and Fabric.
 */
public final class LuaCorePayloads {
    private LuaCorePayloads() {}

    public record CustomDataPayload(String channel, CompoundTag data) implements CustomPacketPayload {
        public static final Type<CustomDataPayload> TYPE = new Type<>(LuaCoreConstants.id("custom_data"));
        public static final StreamCodec<FriendlyByteBuf, CustomDataPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, CustomDataPayload::channel,
                ByteBufCodecs.COMPOUND_TAG, CustomDataPayload::data,
                CustomDataPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record HudSyncPayload(boolean clearFirst, String widgetsJson) implements CustomPacketPayload {
        public static final Type<HudSyncPayload> TYPE = new Type<>(LuaCoreConstants.id("hud_sync"));
        public static final StreamCodec<FriendlyByteBuf, HudSyncPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, HudSyncPayload::clearFirst,
                ByteBufCodecs.STRING_UTF8, HudSyncPayload::widgetsJson,
                HudSyncPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record DynamicContentSyncPayload(String contentJson) implements CustomPacketPayload {
        public static final Type<DynamicContentSyncPayload> TYPE = new Type<>(LuaCoreConstants.id("dynamic_sync"));
        public static final StreamCodec<FriendlyByteBuf, DynamicContentSyncPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, DynamicContentSyncPayload::contentJson,
                DynamicContentSyncPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record StageSyncPayload(String stagesCsv) implements CustomPacketPayload {
        public static final Type<StageSyncPayload> TYPE = new Type<>(LuaCoreConstants.id("stage_sync"));
        public static final StreamCodec<FriendlyByteBuf, StageSyncPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, StageSyncPayload::stagesCsv,
                StageSyncPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Chunked Server->Client compressed pack bundle (assets/ textures & models, dynamic content defs,
     * client_scripts, lang overrides, tooltips, and recipe viewer rules).
     */
    public record ServerPackChunkPayload(
            String syncId,
            String sha256,
            int chunkIndex,
            int totalChunks,
            boolean forceReloadTextures,
            byte[] chunkData
    ) implements CustomPacketPayload {
        public static final Type<ServerPackChunkPayload> TYPE = new Type<>(LuaCoreConstants.id("server_pack_chunk"));
        public static final StreamCodec<FriendlyByteBuf, ServerPackChunkPayload> STREAM_CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeUtf(p.syncId(), 64);
                    buf.writeUtf(p.sha256(), 128);
                    buf.writeVarInt(p.chunkIndex());
                    buf.writeVarInt(p.totalChunks());
                    buf.writeBoolean(p.forceReloadTextures());
                    buf.writeByteArray(p.chunkData());
                },
                buf -> new ServerPackChunkPayload(
                        buf.readUtf(64),
                        buf.readUtf(128),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readBoolean(),
                        buf.readByteArray(262_144)
                )
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Tells a client to immediately reload its resource packs / textures (triggered on /reload or /luacore reload_textures).
     */
    public record ForceTextureReloadPayload(String reason) implements CustomPacketPayload {
        public static final Type<ForceTextureReloadPayload> TYPE = new Type<>(LuaCoreConstants.id("force_texture_reload"));
        public static final StreamCodec<FriendlyByteBuf, ForceTextureReloadPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, ForceTextureReloadPayload::reason,
                ForceTextureReloadPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Server/LAN Host -> Client offer listing the exact required LuaCore mods & SHA-256 hashes of this world.
     * Triggers the modal consent screen on the joining client when mods are missing, mismatched, or local mods need isolation.
     */
    public record WorldModOfferPayload(String sessionId, String hostName, String requiredModsJson) implements CustomPacketPayload {
        public static final Type<WorldModOfferPayload> TYPE = new Type<>(LuaCoreConstants.id("world_mod_offer"));
        public static final StreamCodec<FriendlyByteBuf, WorldModOfferPayload> STREAM_CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeUtf(p.sessionId(), 64);
                    buf.writeUtf(p.hostName(), 128);
                    buf.writeUtf(p.requiredModsJson(), 524_288);
                },
                buf -> new WorldModOfferPayload(
                        buf.readUtf(64),
                        buf.readUtf(128),
                        buf.readUtf(524_288)
                )
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Client -> Server/LAN Host response to {@link WorldModOfferPayload}, requesting only the missing/mismatched mod IDs.
     */
    public record WorldModResponsePayload(String sessionId, boolean accepted, String requestedModIdsJson) implements CustomPacketPayload {
        public static final Type<WorldModResponsePayload> TYPE = new Type<>(LuaCoreConstants.id("world_mod_response"));
        public static final StreamCodec<FriendlyByteBuf, WorldModResponsePayload> STREAM_CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeUtf(p.sessionId(), 64);
                    buf.writeBoolean(p.accepted());
                    buf.writeUtf(p.requestedModIdsJson(), 131_072);
                },
                buf -> new WorldModResponsePayload(
                        buf.readUtf(64),
                        buf.readBoolean(),
                        buf.readUtf(131_072)
                )
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Server/LAN Host -> Client chunked `.luamod` archive stream for one required LuaCore mod.
     */
    public record RemoteModChunkPayload(
            String sessionId,
            String modId,
            String sha256,
            int modIndex,
            int totalMods,
            int chunkIndex,
            int totalChunks,
            byte[] chunkData
    ) implements CustomPacketPayload {
        public static final Type<RemoteModChunkPayload> TYPE = new Type<>(LuaCoreConstants.id("remote_mod_chunk"));
        public static final StreamCodec<FriendlyByteBuf, RemoteModChunkPayload> STREAM_CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeUtf(p.sessionId(), 64);
                    buf.writeUtf(p.modId(), 128);
                    buf.writeUtf(p.sha256(), 128);
                    buf.writeVarInt(p.modIndex());
                    buf.writeVarInt(p.totalMods());
                    buf.writeVarInt(p.chunkIndex());
                    buf.writeVarInt(p.totalChunks());
                    buf.writeByteArray(p.chunkData());
                },
                buf -> new RemoteModChunkPayload(
                        buf.readUtf(64),
                        buf.readUtf(128),
                        buf.readUtf(128),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readByteArray(262_144)
                )
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
