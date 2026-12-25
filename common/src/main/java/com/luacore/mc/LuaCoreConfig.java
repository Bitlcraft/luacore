package com.luacore.mc;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Clean JSON configuration split into distributable pack config (`luacore/config/*.json`)
 * and local developer flags (`luacore/local/dev.json`), preventing accidental dev-flag shipping.
 */
public final class LuaCoreConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static final class CommonConfig {
        public String packMode = "default";
        public boolean autoReloadOnSave = false;
        public long maxInstructionsPerCall = 5_000_000L;
        public long maxMillisPerCall = 3_000L;
        public boolean enableDynamicHotAdd = true;
        public boolean enableAutoPromotion = true;
        public boolean migrateDynamicOnPromotion = true;
        /**
         * "auto"   = dedicated servers stay in 100% Dynamic Carrier mode so clients with empty luacore/ connect seamlessly;
         *            singleplayer auto-promotes to native registries.
         * "always" = always use Dynamic Carriers everywhere.
         * "never"  = always register natively at boot (requires matching scripts on both client and server).
         */
        public String serverPluginMode = "auto";
        public boolean autoSyncServerPack = true;
        public boolean autoReloadClientTextures = true;
    }

    public static final class ClientConfig {
        public String windowTitle = "";
        public String windowIcon = "packicon.png";
        public boolean applyDefaultOptionsOnce = true;
    }

    public static final class DevConfig {
        public boolean debugLogging = false;
        public boolean verboseRecipeErrors = false;
        public boolean dumpTypesOnBoot = false;
        public boolean profileOnBoot = false;
    }

    private final LuaCoreFolders folders;
    private CommonConfig common = new CommonConfig();
    private ClientConfig client = new ClientConfig();
    private DevConfig dev = new DevConfig();

    public LuaCoreConfig(LuaCoreFolders folders) {
        this.folders = folders;
    }

    public void loadOrCreate() {
        this.common = loadFile(folders.configDir().resolve("common.json"), CommonConfig.class, new CommonConfig());
        this.client = loadFile(folders.configDir().resolve("client.json"), ClientConfig.class, new ClientConfig());
        this.dev = loadFile(folders.localDir().resolve("dev.json"), DevConfig.class, new DevConfig());
    }

    public void saveCommon() {
        writeFile(folders.configDir().resolve("common.json"), common);
    }

    public void syncFromMainConfig(com.luacore.runtime.config.LuaCoreMainConfig main) {
        if (main == null) return;
        common.packMode = main.packMode;
        common.autoReloadOnSave = main.autoReloadOnSave;
        common.maxInstructionsPerCall = main.maxInstructionsPerCall;
        common.maxMillisPerCall = main.maxMillisPerCall;
        common.enableDynamicHotAdd = main.enableDynamicHotAdd;
        common.enableAutoPromotion = main.enableAutoPromotion;
        common.migrateDynamicOnPromotion = main.migrateDynamicOnPromotion;
        common.serverPluginMode = main.serverPluginMode;
        common.autoSyncServerPack = main.enableServerPackSync;
        common.autoReloadClientTextures = main.autoReloadClientTextures;
        client.windowTitle = main.windowTitle;
        client.windowIcon = main.windowIcon;
        client.applyDefaultOptionsOnce = main.applyDefaultOptionsOnce;
        dev.debugLogging = main.debugLogging;
        dev.verboseRecipeErrors = main.verboseRecipeErrors;
        dev.dumpTypesOnBoot = main.dumpTypesOnBoot;
        dev.profileOnBoot = main.profileOnBoot;
    }

    public CommonConfig common() { return common; }
    public ClientConfig client() { return client; }
    public DevConfig dev() { return dev; }

    private static <T> T loadFile(Path path, Class<T> type, T fallback) {
        try {
            if (!Files.exists(path)) {
                writeFile(path, fallback);
                return fallback;
            }
            String text = Files.readString(path, StandardCharsets.UTF_8);
            T loaded = GSON.fromJson(text, type);
            return loaded != null ? loaded : fallback;
        } catch (Exception e) {
            LuaCoreConstants.LOG.warn("Failed to read config {}, using defaults: {}", path, e.getMessage());
            return fallback;
        }
    }

    private static void writeFile(Path path, Object data) {
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(data), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LuaCoreConstants.LOG.warn("Failed to write config {}: {}", path, e.getMessage());
        }
    }
}
