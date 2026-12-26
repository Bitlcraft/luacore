package com.luacore.mc;

import com.luacore.mc.api.LuaCorePlugin;
import com.luacore.mc.bridge.AddonBridge;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.TextBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.mc.client.ClientSystems;
import com.luacore.mc.content.ContentManager;
import com.luacore.mc.data.GuideEngine;
import com.luacore.mc.data.LootEngine;
import com.luacore.mc.data.LuaCoreSavedData;
import com.luacore.mc.data.RecipeEngine;
import com.luacore.mc.data.StructureEngine;
import com.luacore.mc.data.TagEngine;
import com.luacore.mc.data.VanillaGameplayEngine;
import com.luacore.mc.data.WorldModsStorage;
import com.luacore.mc.data.WorldgenEngine;
import com.luacore.mc.pack.VirtualPackManager;
import com.luacore.mc.platform.PlatformServices;
import com.luacore.runtime.config.LuaCoreMainConfig;
import com.luacore.runtime.docs.DocModel;
import com.luacore.runtime.docs.LuaLSStubGenerator;
import com.luacore.runtime.docs.OfflineHtmlDocGenerator;
import com.luacore.runtime.event.EventPriority;
import com.luacore.runtime.modloader.LuaModContainer;
import com.luacore.runtime.modloader.LuaModManager;
import com.luacore.runtime.script.ScriptFileWatcher;
import com.luacore.runtime.script.ScriptSide;
import com.luacore.runtime.vm.LuaCoreRuntime;
import com.luacore.runtime.vm.LuaUtf8;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.squiddev.cobalt.*;
import org.squiddev.cobalt.function.LibFunction;
import org.squiddev.cobalt.function.LuaFunction;

import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Central platform-independent coordinator for LuaCore (MC 1.21.1 NeoForge & Fabric).
 */
public final class LuaCoreMod {
    private static volatile LuaCoreMod instance;

    private record ScheduledTask(int ticksRemaining, LuaFunction callback) {}

    private final LuaCoreFolders folders;
    private final LuaCoreMainConfig mainConfig;
    private final LuaCoreConfig config;
    private final LuaModManager modManager;
    private final WorldModsStorage worldModsStorage;
    private final VirtualPackManager virtualPacks;
    private final LuaCoreRuntime runtime;
    private final ContentManager contentManager;
    private final AddonBridge addonBridge;
    private final RecipeEngine recipeEngine;
    private final TagEngine tagEngine;
    private final LootEngine lootEngine;
    private final WorldgenEngine worldgenEngine;
    private final StructureEngine structureEngine;
    private final GuideEngine guideEngine;
    private final VanillaGameplayEngine vanillaGameplay;
    private final ClientSystems clientSystems;
    private final List<LuaCorePlugin> plugins = new ArrayList<>();
    private final List<ScheduledTask> scheduledTasks = new CopyOnWriteArrayList<>();
    private final Set<String> registeredBasicCommands = Collections.synchronizedSet(new LinkedHashSet<>());

    private ScriptFileWatcher fileWatcher;
    private volatile MinecraftServer activeServer;
    private volatile boolean serverScriptsLoadedOnce = false;
    private volatile boolean skipNextPackOpenReload = false;
    private volatile Path activeRemoteScriptsRoot = null;
    private volatile String lastLocalAssetSha256 = "";

    private LuaCoreMod() {
        PlatformServices platform = PlatformServices.INSTANCE;
        this.folders = new LuaCoreFolders(platform.gameDir());
        this.folders.ensureCreated();

        this.mainConfig = new LuaCoreMainConfig(platform.gameDir());
        this.mainConfig.loadOrCreate();

        this.config = new LuaCoreConfig(folders);
        this.config.loadOrCreate();
        this.config.syncFromMainConfig(mainConfig);

        this.modManager = new LuaModManager(folders.root());
        this.worldModsStorage = new WorldModsStorage();
        this.virtualPacks = new VirtualPackManager(folders);
        this.runtime = new LuaCoreRuntime(folders.configDir(), platform.isFabricFluidDroplets());

        this.contentManager = new ContentManager(runtime, virtualPacks);
        this.contentManager.bindModManager(modManager);
        ItemBridge.bindContentManager(contentManager);
        this.addonBridge = new AddonBridge(runtime, modManager, virtualPacks);

        this.recipeEngine = new RecipeEngine(runtime, virtualPacks);
        this.tagEngine = new TagEngine(runtime, virtualPacks);
        this.lootEngine = new LootEngine(runtime);
        this.worldgenEngine = new WorldgenEngine(runtime, virtualPacks);
        this.structureEngine = new StructureEngine(runtime, virtualPacks, contentManager);
        this.guideEngine = new GuideEngine(runtime, virtualPacks);
        this.vanillaGameplay = new VanillaGameplayEngine(runtime);
        this.clientSystems = new ClientSystems(runtime, folders);

        applyMainConfigLive();
        configureJavaBridgeSecurity();

        installCoreLuaApi();
        discoverAndInitPlugins();

        if (platform.isClientSide() && mainConfig.applyDefaultOptionsOnce) {
            clientSystems.applyDefaultOptionsOnce(platform.gameDir());
        }
        if (mainConfig.profileOnBoot) {
            runtime.profiler().start();
        }
    }

    public void applyMainConfigLive() {
        config.syncFromMainConfig(mainConfig);
        runtime.watchdog().setLimits(mainConfig.maxInstructionsPerCall, mainConfig.maxMillisPerCall);
        runtime.eventBus().setCircuitBreakerThreshold(mainConfig.eventErrorCircuitBreakerLimit);
        runtime.classFilter().setAutoAllowModClasses(mainConfig.autoAllowLoadedModPackages);
        modManager.configure(
                mainConfig.enableLuaModsFolder,
                mainConfig.checkModDependencies,
                PlatformServices.INSTANCE.isClientSide()
        );
    }

    private void configureJavaBridgeSecurity() {
        runtime.javaBridge().setSecurityGate(() -> {
            if (!mainConfig.enableJavaReflectionBridge) {
                return "disabled in config/luacore.toml (addon_bridge_and_sandbox.enable_java_reflection_bridge = false)";
            }
            LuaModContainer active = modManager.activeModContext();
            if (active != null && active.isDownloadedFromServer() && !mainConfig.allowJavaBridgeForRemoteMods) {
                return "remote/LAN mod '" + active.id() + "' is not permitted to use luacore.java (enable networking_and_lan.allow_java_bridge_for_remote_mods in config/luacore.toml if you trust this host)";
            }
            if (modManager.isRemoteHostSessionActive() && !mainConfig.allowJavaBridgeForRemoteMods) {
                return "luacore.java is disabled during remote LAN/server sessions for safety";
            }
            return null;
        });
        runtime.javaBridge().setUsageRecorder(cls -> {
            LuaModContainer active = modManager.activeModContext();
            if (active != null) active.markUsesJavaBridge();
        });
    }

    public static synchronized LuaCoreMod init() {
        if (instance == null) {
            instance = new LuaCoreMod();
            instance.runStartupScripts();
        }
        return instance;
    }

    public static LuaCoreMod get() {
        if (instance == null) {
            return init();
        }
        return instance;
    }

    @Nullable
    public static LuaCoreMod getOrNull() {
        return instance;
    }

    private void installCoreLuaApi() {
        contentManager.installLuaBindings();
        addonBridge.installLuaBindings();
        recipeEngine.installLuaBindings();
        tagEngine.installLuaBindings();
        lootEngine.installLuaBindings();
        worldgenEngine.installLuaBindings();
        structureEngine.installLuaBindings();
        guideEngine.installLuaBindings();
        vanillaGameplay.installLuaBindings();
        clientSystems.installLuaBindings();

        LuaTable lc = runtime.luacoreTable();

        // luacore.platform
        LuaTable plat = new LuaTable();
        plat.rawset("loader", LuaUtf8.toLua(PlatformServices.INSTANCE.loaderName()));
        plat.rawset("is_client", ValueFactory.valueOf(PlatformServices.INSTANCE.isClientSide()));
        plat.rawset("is_mod_loaded", LibFunction.create((s, modId) ->
                ValueFactory.valueOf(PlatformServices.INSTANCE.isModLoaded(LuaUtf8.checkString(modId)))));
        plat.rawset("set_mod_name", LibFunction.create((s, modId, name) -> {
            PlatformServices.INSTANCE.setModDisplayName(LuaUtf8.checkString(modId), LuaUtf8.checkString(name));
            return Constants.TRUE;
        }));
        plat.rawset("get_mod_name", LibFunction.create((s, modId) ->
                LuaUtf8.toLua(PlatformServices.INSTANCE.getModDisplayName(LuaUtf8.checkString(modId)))));
        lc.rawset("platform", plat);

        // luacore.commands
        LuaTable cmds = new LuaTable();
        cmds.rawset("basic", LibFunction.create((s, nameVal, fnVal) -> {
            String cmd = LuaUtf8.checkString(nameVal).trim().toLowerCase(Locale.ROOT);
            registeredBasicCommands.add(cmd);
            runtime.registerLuaEventListener("server.basic_command", cmd, EventPriority.NORMAL.weight(), fnVal.checkFunction());
            return Constants.TRUE;
        }));
        lc.rawset("commands", cmds);

        // luacore.network (unified bidirectional channel!)
        LuaTable net = new LuaTable();
        net.rawset("on", LibFunction.create((s, channelVal, fnVal) -> {
            runtime.registerLuaEventListener("network.data_received", LuaUtf8.checkString(channelVal),
                    EventPriority.NORMAL.weight(), fnVal.checkFunction());
            return Constants.TRUE;
        }));
        net.rawset("send_to_server", LibFunction.create((s, channelVal, dataVal) -> {
            PlatformServices.INSTANCE.sendCustomDataToServer(LuaUtf8.checkString(channelVal),
                    com.luacore.mc.bridge.NbtBridge.luaTableToCompound(dataVal));
            return Constants.TRUE;
        }));
        lc.rawset("network", net);

        // luacore.native (reloadable loader native events escape hatch!)
        LuaTable nativeTbl = new LuaTable();
        nativeTbl.rawset("on", LibFunction.createV((s, args) -> {
            if (!mainConfig.enableNativeEventBridge) return Constants.FALSE;
            String cls;
            String prio = "NORMAL";
            LuaFunction fn;
            if (args.count() == 2) {
                cls = LuaUtf8.checkString(args.arg(1));
                fn = args.arg(2).checkFunction();
            } else {
                prio = LuaUtf8.checkString(args.arg(1));
                cls = LuaUtf8.checkString(args.arg(2));
                fn = args.arg(3).checkFunction();
            }
            boolean ok = PlatformServices.INSTANCE.registerNativeEvent(cls, prio, fn, runtime.activeLoadingSide());
            return ValueFactory.valueOf(ok);
        }));
        lc.rawset("native", nativeTbl);

        // luacore.text (quick builder helper)
        LuaTable textTbl = new LuaTable();
        textTbl.rawset("of", LibFunction.create((s, v) -> ValueFactory.userdataOf(TextBridge.fromLua(v))));
        lc.rawset("text", textTbl);

        // luacore.data (virtual datapack / resourcepack JSON generators)
        LuaTable dataTbl = new LuaTable();
        dataTbl.rawset("json", LibFunction.create((s, pathVal, tblVal) -> {
            virtualPacks.putDataJson(LuaUtf8.checkString(pathVal), com.luacore.runtime.vm.LuaValueCodec.toJson(tblVal));
            return Constants.TRUE;
        }));
        dataTbl.rawset("asset_json", LibFunction.create((s, pathVal, tblVal) -> {
            virtualPacks.putAssetJson(LuaUtf8.checkString(pathVal), com.luacore.runtime.vm.LuaValueCodec.toJson(tblVal));
            return Constants.TRUE;
        }));
        lc.rawset("data", dataTbl);

        // luacore.server (server-wide pack & texture reload helpers)
        LuaTable srvTbl = new LuaTable();
        srvTbl.rawset("reload_textures", LibFunction.createV((s, args) -> {
            MinecraftServer srv = activeServer;
            if (srv == null) return Constants.FALSE;
            if (args.count() >= 1 && args.arg(1) instanceof LuaUserdata ud && ud.toUserdata() instanceof ServerPlayer sp) {
                syncServerPackToPlayer(sp, true);
            } else {
                syncServerPackToAll(srv, true);
            }
            return Constants.TRUE;
        }));
        lc.rawset("server", srvTbl);
    }

    private void discoverAndInitPlugins() {
        for (LuaCorePlugin plugin : ServiceLoader.load(LuaCorePlugin.class)) {
            plugins.add(plugin);
            plugin.onInit();
            plugin.registerClassFilter(runtime.classFilter());
            plugin.registerRecipeSchemas(runtime.recipeSchemas());
            plugin.registerBindings(runtime);
            LuaCoreConstants.LOG.info("Loaded LuaCore plugin: {}", plugin.pluginId());
        }
        // Also load optional user classfilter file in luacore/config/luacore.classfilter.txt
        Path filterFile = folders.configDir().resolve("luacore.classfilter.txt");
        if (Files.isRegularFile(filterFile)) {
            try {
                runtime.classFilter().parseFilterText(Files.readString(filterFile));
            } catch (IOException e) {
                LuaCoreConstants.LOG.warn("Failed to read luacore.classfilter.txt: {}", e.getMessage());
            }
        }
    }

    public void runStartupScripts() {
        String mode = mainConfig.packMode;
        var isLoaded = (java.util.function.Predicate<String>) PlatformServices.INSTANCE::isModLoaded;
        var modVer = (java.util.function.Function<String, String>) PlatformServices.INSTANCE::getModVersion;

        modManager.discoverAndResolve(isLoaded, modVer);
        for (LuaModContainer m : modManager.activeMods()) {
            m.clearRegisteredContent();
            for (String pkg : m.manifest().javaPackages()) {
                runtime.classFilter().allow(pkg);
            }
        }
        mountActiveModPacks();

        contentManager.generateCarrierFallbackModels();
        var startupRes = runtime.loadModScripts(folders.root(), ScriptSide.STARTUP, modManager, mode, isLoaded);
        var contentRes = runtime.loadModScripts(folders.root(), ScriptSide.CONTENT, modManager, mode, isLoaded);
        contentManager.generateCarrierFallbackModels();
        flushContentTagsIntoTagEngine();
        contentManager.populateDefaultLangFallbacks(clientSystems);
        contentManager.generateBlockLootTables();
        addonBridge.rebuildAllSoundsJson();

        runtime.dispatchLuaEvent("startup.init", null, false, new LuaTable());
        if (mainConfig.logDiscoveredMods) {
            LuaCoreConstants.LOG.info("LuaCore Modloader discovered {} LuaCore mod(s) ({} active, {} with dependency/load issues).",
                    modManager.allMods().size(), modManager.activeMods().size(), modManager.problemMods().size());
            for (LuaModContainer c : modManager.allMods()) {
                LuaCoreConstants.LOG.info("  - {} v{} [{}] #{} ({})",
                        c.id(), c.version(), c.status().enLabel(), c.shortHash(), c.sourcePath().getFileName());
            }
        }
        LuaCoreConstants.LOG.info("LuaCore startup complete: {} startup scripts, {} content scripts ({} items, {} blocks, {} entities, {} fluids, {} portals, {} menus).",
                startupRes.scriptsLoaded(), contentRes.scriptsLoaded(),
                contentManager.allItems().size(), contentManager.allBlocks().size(),
                contentManager.allEntities().size(), contentManager.allFluids().size(),
                contentManager.allPortals().size(), contentManager.allMenus().size());
    }

    public void mountActiveModPacks() {
        Map<String, byte[]> modAssets = modManager.collectActivePackFiles("assets");
        Map<String, byte[]> modData = modManager.collectActivePackFiles("data");
        virtualPacks.setModPackFiles(modAssets, modData);
    }

    public void onBootRegistriesFinished() {
        contentManager.finishBootPhase();
        modManager.markBootCompleted(contentManager.allNativeBootIds());
    }

    private void flushContentTagsIntoTagEngine() {
        for (var item : contentManager.allItems()) {
            for (String tag : item.tags()) {
                tagEngine.addDirect("item", tag, item.id());
            }
        }
        for (var block : contentManager.allBlocks()) {
            for (String tag : block.blockTags()) {
                tagEngine.addDirect("block", tag, block.id());
            }
            for (String tag : block.itemTags()) {
                tagEngine.addDirect("item", tag, block.id());
            }
        }
        contentManager.generateCurioDatapacks(tagEngine);
    }

    public void onServerStarting(MinecraftServer server) {
        this.activeServer = server;
        LuaCoreSavedData saved = LuaCoreSavedData.attach(server, runtime.stageStore());
        if (saved != null) {
            WorldBridge.attachSavedData(saved);
        }
        onBootRegistriesFinished();
        worldModsStorage.attachToWorld(server, modManager);
        modManager.resolveStatusesAndOrder(PlatformServices.INSTANCE::isModLoaded, PlatformServices.INSTANCE::getModVersion);
        mountActiveModPacks();
        reloadServerScripts(server);
        if (PlatformServices.INSTANCE.isClientSide() && modManager.hasWorldModOverride()) {
            reloadClientScripts();
        }
        startFileWatcherIfEnabled();

        LuaTable payload = new LuaTable();
        payload.rawset("server", WorldBridge.wrapServer(server));
        runtime.dispatchLuaEvent("server.loaded", null, false, payload);
    }

    public void onServerStarted(MinecraftServer server) {
        this.activeServer = server;
        if (!WorldBridge.hasAttachedSavedData()) {
            LuaCoreSavedData saved = LuaCoreSavedData.attach(server, runtime.stageStore());
            if (saved != null) {
                WorldBridge.attachSavedData(saved);
            }
        }
    }

    public void onServerStopping(MinecraftServer server) {
        LuaTable payload = new LuaTable();
        payload.rawset("server", WorldBridge.wrapServer(server));
        runtime.dispatchLuaEvent("server.unloaded", null, false, payload);
        WorldBridge.detachSavedData();
        worldModsStorage.detachFromWorld(modManager);
        modManager.resolveStatusesAndOrder(PlatformServices.INSTANCE::isModLoaded, PlatformServices.INSTANCE::getModVersion);
        mountActiveModPacks();
        if (fileWatcher != null) {
            fileWatcher.close();
            fileWatcher = null;
        }
        this.activeServer = null;
    }

    public void onServerTick(MinecraftServer server) {
        if (!scheduledTasks.isEmpty()) {
            List<ScheduledTask> next = new ArrayList<>();
            for (ScheduledTask task : scheduledTasks) {
                if (task.ticksRemaining() <= 1) {
                    try {
                        runtime.invokeFunction(task.callback());
                    } catch (Exception e) {
                        reportScriptError("Scheduled task", e);
                    }
                } else {
                    next.add(new ScheduledTask(task.ticksRemaining() - 1, task.callback()));
                }
            }
            scheduledTasks.clear();
            scheduledTasks.addAll(next);
        }

        if (runtime.eventBus().hasListeners("server.tick")) {
            LuaTable payload = new LuaTable();
            payload.rawset("server", WorldBridge.wrapServer(server));
            payload.rawset("tick", ValueFactory.valueOf(server.getTickCount()));
            runtime.dispatchLuaEvent("server.tick", null, false, payload);
        }

        // Cross-loader `player.tick` event (zero-allocation fast-path when no listener registered!)
        if (runtime.eventBus().hasListeners("player.tick") && server.getPlayerList() != null) {
            int tick = server.getTickCount();
            for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
                LuaTable pPayload = new LuaTable();
                pPayload.rawset("player", WorldBridge.wrapPlayer(sp));
                pPayload.rawset("level", WorldBridge.wrapLevel(sp.level()));
                pPayload.rawset("tick", ValueFactory.valueOf(tick));
                runtime.dispatchLuaEvent("player.tick", null, false, pPayload);
            }
        }
    }

    public void scheduleTicks(int ticks, LuaFunction fn) {
        scheduledTasks.add(new ScheduledTask(Math.max(1, ticks), fn));
    }

    public synchronized void onDatapackPackOpen() {
        if (skipNextPackOpenReload) {
            skipNextPackOpenReload = false;
            return;
        }
        if (!serverScriptsLoadedOnce || activeServer != null) {
            reloadServerScripts(activeServer);
        }
    }

    public synchronized void ensureServerScriptsLoadedForDatapack() {
        if (!serverScriptsLoadedOnce) {
            reloadServerScripts(activeServer);
        }
    }

    public synchronized void reloadServerScripts(@Nullable MinecraftServer server) {
        serverScriptsLoadedOnce = true;
        PlatformServices.INSTANCE.clearNativeEvents(ScriptSide.SERVER);
        virtualPacks.clearGeneratedData();
        recipeEngine.reset();
        tagEngine.reset();
        lootEngine.reset();
        worldgenEngine.reset();
        structureEngine.reset();
        guideEngine.reset();
        vanillaGameplay.reset();
        clientSystems.resetServerSyncable();

        String mode = mainConfig.packMode;
        var isLoaded = (java.util.function.Predicate<String>) PlatformServices.INSTANCE::isModLoaded;

        // Reload content scripts across all active mods in Hot-Reload mode!
        contentManager.clearDynamicOnlyDefinitions();
        addonBridge.clearCustomSounds();
        for (LuaModContainer m : modManager.activeMods()) {
            m.clearRegisteredContent();
        }
        runtime.loadModScripts(folders.root(), ScriptSide.CONTENT, modManager, mode, isLoaded);
        contentManager.generateCarrierFallbackModels();
        flushContentTagsIntoTagEngine();
        contentManager.populateDefaultLangFallbacks(clientSystems);
        contentManager.generateBlockLootTables();
        contentManager.generateEntityBiomeSpawns();
        addonBridge.rebuildAllSoundsJson();
        var serverRes = runtime.loadModScripts(folders.root(), ScriptSide.SERVER, modManager, mode, isLoaded);
        modManager.refreshRuntimeStatuses(contentManager.allNativeBootIds());

        // Fire data generation events
        runtime.dispatchLuaEvent("server.recipes", null, false, new LuaTable());
        runtime.dispatchLuaEvent("server.after_recipes", null, false, new LuaTable());
        runtime.dispatchLuaEvent("server.tags", null, false, new LuaTable());
        runtime.dispatchLuaEvent("server.generate_data", null, false, new LuaTable());

        // Apply compostable recipes directly to vanilla ComposterBlock.COMPOSTABLES!
        vanillaGameplay.applyCompostablesLive();

        if (server != null) {
            final boolean shouldPushTextures = config.common().autoReloadClientTextures;
            server.execute(() -> {
                com.luacore.mc.command.LuaCoreCommands.syncBasicCommandsLive(server);
                if (config.common().autoSyncServerPack) {
                    syncServerPackToAll(server, shouldPushTextures);
                } else {
                    String dynJson = contentManager.serializeDynamicSnapshotJson();
                    if (server.getPlayerList() != null) {
                        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                            PlatformServices.INSTANCE.syncDynamicContentToPlayer(player, dynJson);
                            PlatformServices.INSTANCE.syncTooltipsToPlayer(player, clientSystems.tooltipRules());
                        }
                    }
                }
            });
        }
        LuaCoreConstants.LOG.info("Reloaded {} server scripts ({} recipes generated, {} loot rules, {} ores).",
                serverRes.scriptsLoaded(), recipeEngine.generatedRecipes().size(),
                lootEngine.rules().size(), worldgenEngine.ores().size());
    }

    public void reloadClientScripts() {
        PlatformServices.INSTANCE.clearNativeEvents(ScriptSide.CLIENT);
        clientSystems.resetClientOnly();
        String mode = mainConfig.packMode;
        var res = runtime.loadModScripts(folders.root(), ScriptSide.CLIENT, modManager, mode, PlatformServices.INSTANCE::isModLoaded);
        int totalLoaded = res.scriptsLoaded();
        Path remoteRoot = activeRemoteScriptsRoot;
        if (remoteRoot != null && Files.isDirectory(remoteRoot)) {
            var remoteRes = runtime.loadScriptsForSide(remoteRoot, ScriptSide.CLIENT, mode, PlatformServices.INSTANCE::isModLoaded);
            totalLoaded += remoteRes.scriptsLoaded();
        }
        runtime.dispatchLuaEvent("client.reload", null, false, new LuaTable());
        if (mainConfig.enableJeiIntegration) {
            com.luacore.mc.compat.jei.LuaCoreJeiBridge.refreshIfLoaded();
        }
        LuaCoreConstants.LOG.info("Reloaded {} client scripts.", totalLoaded);
    }

    /**
     * Re-scans `luacore/mods/`, resolves dependencies, mounts active mod assets/data,
     * hot-reloads content & client scripts, and refreshes resources (invoked from LuaModsScreen!).
     */
    public synchronized void reloadAllModsFromGui() {
        mainConfig.loadOrCreate();
        applyMainConfigLive();
        modManager.discoverAndResolve(PlatformServices.INSTANCE::isModLoaded, PlatformServices.INSTANCE::getModVersion);
        mountActiveModPacks();
        contentManager.clearDynamicOnlyDefinitions();
        addonBridge.clearCustomSounds();
        for (LuaModContainer m : modManager.activeMods()) {
            m.clearRegisteredContent();
        }
        runtime.loadModScripts(folders.root(), ScriptSide.CONTENT, modManager, mainConfig.packMode, PlatformServices.INSTANCE::isModLoaded);
        contentManager.generateCarrierFallbackModels();
        contentManager.populateDefaultLangFallbacks(clientSystems);
        addonBridge.rebuildAllSoundsJson();
        modManager.refreshRuntimeStatuses(contentManager.allNativeBootIds());
        if (PlatformServices.INSTANCE.isClientSide()) {
            reloadClientScripts();
            PlatformServices.INSTANCE.triggerClientResourceReload("LuaCore Mods reloaded");
        }
    }

    /**
     * Isolates the client strictly to the host world's required LuaCore mods + SHA-256 hashes
     * so extra personal content mods on Client B NEVER bleed into Client A's LAN world!
     */
    public synchronized void applyRemoteHostModIsolation(Map<String, String> requiredIdToSha256) {
        if (mainConfig.enforceHostModIsolation) {
            modManager.activateRemoteHostSession(requiredIdToSha256);
            virtualPacks.setRemoteIsolationActive(true);
        }
        modManager.discoverAndResolve(PlatformServices.INSTANCE::isModLoaded, PlatformServices.INSTANCE::getModVersion);
        mountActiveModPacks();
        contentManager.clearDynamicOnlyDefinitions();
        addonBridge.clearCustomSounds();
        runtime.loadModScripts(folders.root(), ScriptSide.CONTENT, modManager, mainConfig.packMode, PlatformServices.INSTANCE::isModLoaded);
        contentManager.generateCarrierFallbackModels();
        contentManager.populateDefaultLangFallbacks(clientSystems);
        addonBridge.rebuildAllSoundsJson();
        modManager.refreshRuntimeStatuses(contentManager.allNativeBootIds());
        if (PlatformServices.INSTANCE.isClientSide()) {
            reloadClientScripts();
        }
    }

    public synchronized void clearRemoteHostModIsolation() {
        if (!modManager.isRemoteHostSessionActive()) return;
        modManager.clearRemoteHostSession();
        virtualPacks.setRemoteIsolationActive(false);
        modManager.discoverAndResolve(PlatformServices.INSTANCE::isModLoaded, PlatformServices.INSTANCE::getModVersion);
        mountActiveModPacks();
        contentManager.clearDynamicOnlyDefinitions();
        addonBridge.clearCustomSounds();
        runtime.loadModScripts(folders.root(), ScriptSide.CONTENT, modManager, mainConfig.packMode, PlatformServices.INSTANCE::isModLoaded);
        contentManager.generateCarrierFallbackModels();
        contentManager.populateDefaultLangFallbacks(clientSystems);
        addonBridge.rebuildAllSoundsJson();
        modManager.refreshRuntimeStatuses(contentManager.allNativeBootIds());
    }

    public void applyRemoteClientScripts(Map<String, String> remoteLibs, Map<String, String> remoteClientScripts) {
        try {
            Path cacheRoot = folders.localDir().resolve("remote_pack");
            deleteDirectoryQuietly(cacheRoot);
            Files.createDirectories(cacheRoot.resolve("client_scripts"));
            Files.createDirectories(cacheRoot.resolve("lib"));
            for (Map.Entry<String, String> e : remoteLibs.entrySet()) {
                Path target = cacheRoot.resolve("lib").resolve(e.getKey()).normalize();
                if (target.startsWith(cacheRoot)) {
                    Files.createDirectories(target.getParent());
                    Files.writeString(target, e.getValue(), java.nio.charset.StandardCharsets.UTF_8);
                }
            }
            for (Map.Entry<String, String> e : remoteClientScripts.entrySet()) {
                Path target = cacheRoot.resolve("client_scripts").resolve(e.getKey()).normalize();
                if (target.startsWith(cacheRoot)) {
                    Files.createDirectories(target.getParent());
                    Files.writeString(target, e.getValue(), java.nio.charset.StandardCharsets.UTF_8);
                }
            }
            this.activeRemoteScriptsRoot = cacheRoot;
            reloadClientScripts();
        } catch (IOException e) {
            LuaCoreConstants.LOG.warn("[ServerSync] Failed caching remote client scripts: {}", e.getMessage());
        }
    }

    public void clearRemoteClientScripts() {
        this.activeRemoteScriptsRoot = null;
    }

    private static void deleteDirectoryQuietly(Path dir) {
        if (!Files.exists(dir)) return;
        try (var walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try { Files.deleteIfExists(p); } catch (IOException ignored) {}
            });
        } catch (IOException ignored) {}
    }

    public void syncServerPackToPlayer(ServerPlayer player, boolean forceReloadTextures) {
        if (player == null) return;
        MinecraftServer srv = player.getServer();
        if (isLocalSingleplayerHost(srv, player)) {
            if (forceReloadTextures) {
                PlatformServices.INSTANCE.triggerClientResourceReload("Server texture reload");
            }
            return;
        }
        var bundle = com.luacore.mc.net.ServerPackSync.buildBundle(this);
        com.luacore.mc.net.ServerPackSync.sendBundleToPlayer(player, bundle, forceReloadTextures);
    }

    public void syncServerPackToAll(MinecraftServer server, boolean forceReloadTextures) {
        if (server == null) return;
        var bundle = com.luacore.mc.net.ServerPackSync.buildBundle(this);
        boolean assetHashChanged = !bundle.sha256().equals(lastLocalAssetSha256);
        boolean firstBundle = lastLocalAssetSha256.isEmpty();
        lastLocalAssetSha256 = bundle.sha256();
        if (server.getPlayerList() == null) return;

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (isLocalSingleplayerHost(server, player)) {
                // On singleplayer host: reload textures when assets actually changed OR explicitly forced!
                if (forceReloadTextures || (!firstBundle && assetHashChanged)) {
                    PlatformServices.INSTANCE.triggerClientResourceReload("LuaCore pack reload");
                }
            } else {
                com.luacore.mc.net.ServerPackSync.sendBundleToPlayer(player, bundle, forceReloadTextures || assetHashChanged);
            }
        }
    }

    private static boolean isLocalSingleplayerHost(@Nullable MinecraftServer server, ServerPlayer player) {
        return server != null && !server.isDedicatedServer() && server.isSingleplayerOwner(player.getGameProfile());
    }

    public String hotReload(MinecraftServer server, String scope) {
        String norm = scope == null ? "all" : scope.trim().toLowerCase(Locale.ROOT);
        long t0 = System.currentTimeMillis();
        switch (norm) {
            case "config" -> {
                mainConfig.loadOrCreate();
                applyMainConfigLive();
            }
            case "mods" -> {
                reloadAllModsFromGui();
                if (server != null) reloadServerScripts(server);
            }
            case "content" -> {
                runtime.loadModScripts(folders.root(), ScriptSide.CONTENT, modManager, mainConfig.packMode, PlatformServices.INSTANCE::isModLoaded);
                contentManager.generateCarrierFallbackModels();
                modManager.refreshRuntimeStatuses(contentManager.allNativeBootIds());
                syncServerPackToAll(server, true);
            }
            case "textures", "assets", "resources" -> {
                contentManager.generateCarrierFallbackModels();
                syncServerPackToAll(server, true);
            }
            case "client", "lang" -> reloadClientScripts();
            default -> {
                mainConfig.loadOrCreate();
                applyMainConfigLive();
                modManager.discoverAndResolve(PlatformServices.INSTANCE::isModLoaded, PlatformServices.INSTANCE::getModVersion);
                mountActiveModPacks();
                reloadServerScripts(server);
                if (PlatformServices.INSTANCE.isClientSide()) {
                    reloadClientScripts();
                }
                // Trigger Minecraft datapack reload so RecipeManagerMixin & tags update immediately in-game!
                if (server != null) {
                    skipNextPackOpenReload = true;
                    server.reloadResources(server.getPackRepository().getSelectedIds());
                }
            }
        }
        long elapsed = System.currentTimeMillis() - t0;
        int dynamicOnlyCount = 0;
        for (var i : contentManager.allItems()) {
            if (!BuiltInRegistries.ITEM.containsKey(LuaCoreConstants.parseId(i.id()))) dynamicOnlyCount++;
        }
        for (var b : contentManager.allBlocks()) {
            if (!BuiltInRegistries.BLOCK.containsKey(LuaCoreConstants.parseId(b.id()))) dynamicOnlyCount++;
        }
        String dynNotice = dynamicOnlyCount > 0
                ? " [Dual-Engine: " + dynamicOnlyCount
                        + " dynamic item(s)/block(s) active via carriers — 1 restart promotes them natively for modded JSON recipes, data_maps & worldgen]"
                : "";
        return "[LuaCore] Hot-reloaded '" + norm + "' in " + elapsed + " ms ("
                + contentManager.allItems().size() + " items, "
                + contentManager.allBlocks().size() + " blocks, "
                + contentManager.allEntities().size() + " entities, "
                + contentManager.allMenus().size() + " menus, "
                + structureEngine.allStructures().size() + " structures, "
                + recipeEngine.generatedRecipes().size() + " recipes)." + dynNotice;
    }

    public void setPackMode(String mode, MinecraftServer server) {
        config.common().packMode = mode.trim().toLowerCase(Locale.ROOT);
        config.saveCommon();
        hotReload(server, "all");
    }

    public void onPlayerJoin(ServerPlayer player) {
        // Auto-migrate any dev dynamic carrier stacks if they were promoted to native items on restart!
        if (config.common().migrateDynamicOnPromotion) {
            var inv = player.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                var stack = inv.getItem(i);
                var migrated = contentManager.migrateStackIfPromoted(stack);
                if (migrated != stack) {
                    inv.setItem(i, migrated);
                }
            }
        }

        // LAN / Server required LuaCore mods handshake & extra-local-mod isolation!
        com.luacore.mc.net.LanModSync.onPlayerJoinServer(this, player);

        if (mainConfig.enableServerPackSync) {
            syncServerPackToPlayer(player, false);
        } else {
            PlatformServices.INSTANCE.syncDynamicContentToPlayer(player, contentManager.serializeDynamicSnapshotJson());
            PlatformServices.INSTANCE.syncTooltipsToPlayer(player, clientSystems.tooltipRules());
        }
        PlatformServices.INSTANCE.syncStagesToPlayer(player, runtime.stageStore().getAll(player.getUUID()));

        LuaTable payload = new LuaTable();
        payload.rawset("player", WorldBridge.wrapPlayer(player));
        payload.rawset("server", WorldBridge.wrapServer(player.getServer()));
        runtime.dispatchLuaEvent("player.logged_in", null, false, payload);
    }

    public DocModel buildLiveDocModel() {
        DocModel model = new DocModel();
        model.addLiteralAlias("ItemId", BuiltInRegistries.ITEM.keySet().stream().map(Object::toString).sorted().toList());
        model.addLiteralAlias("BlockId", BuiltInRegistries.BLOCK.keySet().stream().map(Object::toString).sorted().toList());
        model.addLiteralAlias("FluidId", BuiltInRegistries.FLUID.keySet().stream().map(Object::toString).sorted().toList());
        model.addLiteralAlias("EntityId", BuiltInRegistries.ENTITY_TYPE.keySet().stream().map(Object::toString).sorted().toList());
        model.addLiteralAlias("SoundId", BuiltInRegistries.SOUND_EVENT.keySet().stream().map(Object::toString).sorted().toList());
        model.addLiteralAlias("MobEffectId", BuiltInRegistries.MOB_EFFECT.keySet().stream().map(Object::toString).sorted().toList());

        model.addGlobal("luacore", "LuaCore");
        model.addGlobal("console", "LuaCoreConsole");
        model.addGlobal("log", "LuaCoreConsole");

        model.addClass(new DocModel.ClassDoc("LuaCore", "Root LuaCore namespace",
                List.of(
                        new DocModel.FieldDoc("items", "LuaCoreItems", "Item registration & modification (Auto-Promotion Dual-Engine)"),
                        new DocModel.FieldDoc("blocks", "LuaCoreBlocks", "Block & BlockEntity registration & modification"),
                        new DocModel.FieldDoc("entities", "LuaCoreEntities", "Custom mobs, bosses, NPCs, animals, projectiles, vehicles & displays (Dual-Engine + AI + Abilities)"),
                        new DocModel.FieldDoc("models", "LuaCoreModels", "3D Blockbench (.bbmodel / .geo.json / .animation.json / .json) registration"),
                        new DocModel.FieldDoc("fluids", "LuaCoreFluids", "Real FlowingFluid + LiquidBlock + BucketItem registration"),
                        new DocModel.FieldDoc("portals", "LuaCorePortals", "Custom vertical & flat cross-dimension portals"),
                        new DocModel.FieldDoc("effects", "LuaCoreEffects", "MobEffect registration"),
                        new DocModel.FieldDoc("tool_tiers", "LuaCoreToolTiers", "Custom tool material tiers"),
                        new DocModel.FieldDoc("armor_tiers", "LuaCoreArmorTiers", "Custom armor material tiers"),
                        new DocModel.FieldDoc("tabs", "LuaCoreTabs", "Custom Creative Mode tabs"),
                        new DocModel.FieldDoc("menus", "LuaCoreMenus", "Zero-restart Dynamic Container Menus"),
                        new DocModel.FieldDoc("textures", "LuaCoreTextures", "Inline Base64 PNG & Pixel-Art virtual textures"),
                        new DocModel.FieldDoc("keybinds", "LuaCoreKeybinds", "Custom client keybinds"),
                        new DocModel.FieldDoc("recipes", "LuaCoreRecipes", "Vanilla, custom & schema-driven recipes"),
                        new DocModel.FieldDoc("tags", "LuaCoreTags", "Registry tag manipulation"),
                        new DocModel.FieldDoc("loot", "LuaCoreLoot", "Built-in LootJS-grade loot engine"),
                        new DocModel.FieldDoc("worldgen", "LuaCoreWorldgen", "Live Worldgen DSL (ores, feature removal & structures)"),
                        new DocModel.FieldDoc("structures", "LuaCoreStructures", "Native Structures DSL (.nbt + inline ASCII layers, worldgen & level:place_structure)"),
                        new DocModel.FieldDoc("guides", "LuaCoreGuides", "Optional GuideME virtual book & localized Markdown generator"),
                        new DocModel.FieldDoc("gameplay", "LuaCoreGameplay", "Trades, brewing, compostables, fuels, strippables"),
                        new DocModel.FieldDoc("events", "LuaCoreEvents", "Target-indexed priority EventBus"),
                        new DocModel.FieldDoc("tooltips", "LuaCoreTooltips", "Server-synced & dynamic tooltips"),
                        new DocModel.FieldDoc("recipe_viewer", "LuaCoreRecipeViewer", "Unified JEI/REI/EMI API (including custom machine categories!)"),
                        new DocModel.FieldDoc("curios", "LuaCoreCurios", "Optional Curios API (NeoForge) & Trinkets (Fabric) slot registration"),
                        new DocModel.FieldDoc("trinkets", "LuaCoreCurios", "Alias for luacore.curios"),
                        new DocModel.FieldDoc("hud", "LuaCoreHud", "Painter v2 HUD overlays"),
                        new DocModel.FieldDoc("java", "LuaCoreJava", "Universal safe Java mod addon reflection bridge (ClassFilter + LAN sandbox)"),
                        new DocModel.FieldDoc("api", "LuaCoreApi", "LuaCore-to-LuaCore cross-mod addon API bus (export/get/has/list)"),
                        new DocModel.FieldDoc("registries", "LuaCoreRegistries", "Universal registry inspector & accessor for any vanilla or modded registry"),
                        new DocModel.FieldDoc("mods", "LuaCoreMods", "Query all installed Java and LuaCore mods, versions, hashes and statuses"),
                        new DocModel.FieldDoc("config", "LuaCoreModConfig", "Read/write per-mod schema configuration (luacore/config/mods/<id>.json)"),
                        new DocModel.FieldDoc("sounds", "LuaCoreSounds", "Zero-restart custom .ogg sound registration (sounds.json)"),
                        new DocModel.FieldDoc("screens", "LuaCoreScreens", "Modloader-grade GUI screen customization (TitleScreen, PauseScreen, custom screens)"),
                        new DocModel.FieldDoc("client", "LuaCoreClient", "Client toast notifications and LuaCore Mods screen launcher")
                ), List.of()));

        model.addClass(new DocModel.ClassDoc("LuaCoreCurios", "Optional Curios API (NeoForge) & Trinkets (Fabric) slot & accessory registration",
                List.of(), List.of(
                        new DocModel.FunctionDoc("register_slot", "Register or expand a Curios/Trinkets slot on players",
                                List.of(new DocModel.ParamDoc("slot_id", "string", false, "Slot ID (e.g. 'ring', 'artifact', 'chest/amulet')"),
                                        new DocModel.ParamDoc("spec", "table", false, "{ size, order, group, icon, entities }")),
                                "string", false)
                )));

        model.addClass(new DocModel.ClassDoc("LuaCoreRecipeViewer", "Unified JEI/REI/EMI API including custom machine categories",
                List.of(), List.of(
                        new DocModel.FunctionDoc("register_category", "Register a custom JEI recipe category for a custom crafting station or machine",
                                List.of(new DocModel.ParamDoc("id", "string", false, "Category ID (e.g. 'my_pack:ruby_infuser')"),
                                        new DocModel.ParamDoc("spec", "table", false, "{ title, icon, catalysts, width, height, background, slots, arrows, labels }")),
                                "string", false),
                        new DocModel.FunctionDoc("add_recipe", "Add a recipe entry to a custom JEI recipe category (hot-reloads live!)",
                                List.of(new DocModel.ParamDoc("category_id", "string", false, "Registered category ID"),
                                        new DocModel.ParamDoc("recipe", "table", false, "{ id, slots, inputs, outputs, data, labels }")),
                                "string", false),
                        new DocModel.FunctionDoc("info", "Add a JEI information tab for an item or tag",
                                List.of(new DocModel.ParamDoc("target", "IngredientLike", false, "Target item/tag"),
                                        new DocModel.ParamDoc("lines", "table|string", false, "MiniMessage description lines")),
                                "boolean", false),
                        new DocModel.FunctionDoc("hide", "Hide items from JEI search",
                                List.of(new DocModel.ParamDoc("target", "IngredientLike", false, "Item/tag filter")), "boolean", false),
                        new DocModel.FunctionDoc("remove_category", "Hide a JEI recipe category by ID",
                                List.of(new DocModel.ParamDoc("category_id", "string", false, "Category ResourceLocation")), "boolean", false),
                        new DocModel.FunctionDoc("remove_recipe", "Hide a specific recipe in JEI by ID",
                                List.of(new DocModel.ParamDoc("recipe_id", "string", false, "Recipe ResourceLocation")), "boolean", false)
                )));

        model.addClass(new DocModel.ClassDoc("LuaCoreEntities", "Custom Entity registration (Dual-Engine, 11 archetypes, Hybrid AI, Boss Abilities, 3D Blockbench)",
                List.of(), List.of(
                        new DocModel.FunctionDoc("register", "Register a custom mob, boss, NPC, animal, tamable, projectile, vehicle, or display entity",
                                List.of(new DocModel.ParamDoc("id", "string", false, "Namespaced entity ID"),
                                        new DocModel.ParamDoc("spec", "table", false, "Entity definition table (archetype, model, attributes, ai, abilities, boss_bar, spawn_egg, biome_spawns, projectile, vehicle, tamable, trades, loot, callbacks)")),
                                "string", false),
                        new DocModel.FunctionDoc("list", "List all registered custom entity IDs", List.of(), "string[]", false)
                )));

        model.addClass(new DocModel.ClassDoc("LuaCoreModels", "Native 3D Blockbench (.bbmodel / .geo.json / .animation.json / .json) registration",
                List.of(), List.of(
                        new DocModel.FunctionDoc("register_bbmodel", "Register an inline raw JSON or Base64 .bbmodel file into the virtual resource pack",
                                List.of(new DocModel.ParamDoc("ref", "string", false, "Model reference, e.g. 'my_pack:entity/drake.bbmodel'"),
                                        new DocModel.ParamDoc("data", "string", false, "Raw .bbmodel JSON or Base64 string")),
                                "string", false),
                        new DocModel.FunctionDoc("register_json", "Register a custom Java/Bedrock JSON model table into the virtual resource pack",
                                List.of(new DocModel.ParamDoc("ref", "string", false, "Model reference"),
                                        new DocModel.ParamDoc("model", "table", false, "JSON model structure")),
                                "string", false)
                )));

        model.addClass(new DocModel.ClassDoc("LuaCoreItems", "Custom Item registration & modification (2D, Base64/Pixel-Art, 3D Blockbench, Armor, Tools, Bows, Staffs)",
                List.of(), List.of(
                        new DocModel.FunctionDoc("register", "Register a custom item",
                                List.of(new DocModel.ParamDoc("id", "string", false, "Namespaced item ID"),
                                        new DocModel.ParamDoc("spec", "table", false, "Item spec (type, name, durability, tier, food, attributes, model_3d, armor_model, projectile, texture_base64, texture_pixels, callbacks)")),
                                "string", false),
                        new DocModel.FunctionDoc("modify", "Patch properties of an existing item",
                                List.of(new DocModel.ParamDoc("id", "ItemId", false, "Target item ID"),
                                        new DocModel.ParamDoc("patch", "table", false, "Patch properties (burn_time, etc.)")),
                                "boolean", false),
                        new DocModel.FunctionDoc("list_dynamic", "List dynamic carrier items active without restart", List.of(), "string[]", false)
                )));

        model.addClass(new DocModel.ClassDoc("LuaCoreBlocks", "Custom Block & BlockEntity registration (all block types, 3D Blockbench, FE/Fluid/Inventory machines)",
                List.of(), List.of(
                        new DocModel.FunctionDoc("register", "Register a custom block or BlockEntity",
                                List.of(new DocModel.ParamDoc("id", "string", false, "Namespaced block ID"),
                                        new DocModel.ParamDoc("spec", "table", false, "Block spec (type, hardness, light, model_3d, side_textures, tint, boxes, block_entity, callbacks)")),
                                "string", false),
                        new DocModel.FunctionDoc("modify", "Patch properties of an existing block",
                                List.of(new DocModel.ParamDoc("id", "BlockId", false, "Target block ID"),
                                        new DocModel.ParamDoc("patch", "table", false, "Patch properties")),
                                "boolean", false)
                )));

        model.addClass(new DocModel.ClassDoc("LuaCoreFluids", "Real FlowingFluid + LiquidBlock + BucketItem registration",
                List.of(), List.of(
                        new DocModel.FunctionDoc("register", "Register a real custom fluid with source, flowing, block, and bucket",
                                List.of(new DocModel.ParamDoc("id", "string", false, "Namespaced fluid ID"),
                                        new DocModel.ParamDoc("spec", "table", false, "Fluid spec (preset, tint, light, temperature, viscosity, density, tick_rate)")),
                                "string", false)
                )));

        model.addClass(new DocModel.ClassDoc("LuaCorePortals", "Custom vertical & flat cross-dimension portal registration",
                List.of(), List.of(
                        new DocModel.FunctionDoc("register", "Register a custom dimension portal",
                                List.of(new DocModel.ParamDoc("id", "string", false, "Namespaced portal ID"),
                                        new DocModel.ParamDoc("spec", "table", false, "Portal spec (frame_block, ignition_item, destination, return_dimension, tint, flat, before_teleport, after_teleport)")),
                                "string", false)
                )));

        model.addClass(new DocModel.ClassDoc("LuaCoreTabs", "Custom Creative Mode tab registration",
                List.of(), List.of(
                        new DocModel.FunctionDoc("register", "Register a custom Creative tab",
                                List.of(new DocModel.ParamDoc("id", "string", false, "Namespaced tab ID"),
                                        new DocModel.ParamDoc("spec", "table", false, "Tab spec (name, icon, items)")),
                                "string", false)
                )));

        model.addClass(new DocModel.ClassDoc("LuaCoreKeybinds", "Client keybind registration",
                List.of(), List.of(
                        new DocModel.FunctionDoc("register", "Register a client keybind",
                                List.of(new DocModel.ParamDoc("id", "string", false, "Keybind ID"),
                                        new DocModel.ParamDoc("spec", "table", false, "Keybind spec (key, category, on_press)")),
                                "boolean", false)
                )));

        model.addClass(new DocModel.ClassDoc("LuaCoreTooltips", "Server-synced static & client dynamic tooltips",
                List.of(), List.of(
                        new DocModel.FunctionDoc("add", "Append tooltip lines to matching items",
                                List.of(new DocModel.ParamDoc("target", "IngredientLike", false, "Item/tag selector"),
                                        new DocModel.ParamDoc("lines", "table|string", false, "MiniMessage lines")),
                                "nil", false),
                        new DocModel.FunctionDoc("dynamic", "Register a live Lua tooltip callback receiving a context table (ctx.item, ctx.player, ctx.shift, ctx.ctrl, ctx.alt, ctx.advanced, ctx.lines, ctx:add(line), ctx:clear())",
                                List.of(new DocModel.ParamDoc("target", "IngredientLike", false, "Item/tag selector"),
                                        new DocModel.ParamDoc("fn", "function", false, "Callback(ctx)")),
                                "nil", false),
                        new DocModel.FunctionDoc("clear", "Clear existing tooltip lines for matching items",
                                List.of(new DocModel.ParamDoc("target", "IngredientLike", false, "Item/tag selector")),
                                "nil", false)
                )));

        model.addClass(new DocModel.ClassDoc("Entity", "Live Minecraft or custom LuaCore entity wrapper",
                List.of(
                        new DocModel.FieldDoc("id", "string", "Logical entity ID (custom ID for LuaCore entities)"),
                        new DocModel.FieldDoc("uuid", "string", "Entity UUID"),
                        new DocModel.FieldDoc("x", "number", "X position"),
                        new DocModel.FieldDoc("y", "number", "Y position"),
                        new DocModel.FieldDoc("z", "number", "Z position"),
                        new DocModel.FieldDoc("health", "number", "Current health (living entities)"),
                        new DocModel.FieldDoc("max_health", "number", "Max health (living entities)"),
                        new DocModel.FieldDoc("is_player", "boolean", "Whether this entity is a player")
                ), List.of(
                        new DocModel.FunctionDoc("play_animation", "Trigger a Blockbench keyframe animation on this custom entity",
                                List.of(new DocModel.ParamDoc("name", "string", false, "Animation name"),
                                        new DocModel.ParamDoc("loop", "boolean", true, "Loop animation"),
                                        new DocModel.ParamDoc("blend_sec", "number", true, "Cross-fade seconds")),
                                "boolean", true),
                        new DocModel.FunctionDoc("shoot_projectile", "Fire a custom LuaCore projectile from this entity's look direction",
                                List.of(new DocModel.ParamDoc("projectile_id", "string", false, "Custom projectile entity ID"),
                                        new DocModel.ParamDoc("speed", "number", true, "Launch speed")),
                                "Entity|nil", true),
                        new DocModel.FunctionDoc("add_effect", "Apply a MobEffect to this entity",
                                List.of(new DocModel.ParamDoc("effect_id", "MobEffectId", false, "Effect ID"),
                                        new DocModel.ParamDoc("duration_ticks", "integer", true, "Duration in ticks"),
                                        new DocModel.ParamDoc("amplifier", "integer", true, "Amplifier (0 = level I)")),
                                "boolean", true),
                        new DocModel.FunctionDoc("set_on_fire", "Ignite this entity for the given seconds",
                                List.of(new DocModel.ParamDoc("seconds", "number", false, "Seconds")),
                                "nil", true),
                        new DocModel.FunctionDoc("set_velocity", "Set entity velocity vector (vx, vy, vz)",
                                List.of(new DocModel.ParamDoc("vx", "number", false, "X velocity"),
                                        new DocModel.ParamDoc("vy", "number", false, "Y velocity"),
                                        new DocModel.ParamDoc("vz", "number", false, "Z velocity")),
                                "nil", true)
                )));

        model.addClass(new DocModel.ClassDoc("BlockEntity", "LuaCore BlockEntity wrapper (FE energy, fluid tank, inventory, persistent data, 3D animations)",
                List.of(
                        new DocModel.FieldDoc("data", "table", "Persistent NBT table (call :mark_dirty() after edits)"),
                        new DocModel.FieldDoc("energy", "integer", "Stored FE energy"),
                        new DocModel.FieldDoc("energy_capacity", "integer", "Max FE energy"),
                        new DocModel.FieldDoc("fluid_amount", "integer", "Stored fluid mB"),
                        new DocModel.FieldDoc("fluid_capacity", "integer", "Max fluid mB")
                ), List.of(
                        new DocModel.FunctionDoc("mark_dirty", "Persist data changes and sync to nearby clients", List.of(), "nil", true),
                        new DocModel.FunctionDoc("play_animation", "Play a Blockbench animation on this 3D BlockEntity",
                                List.of(new DocModel.ParamDoc("name", "string", false, "Animation name"),
                                        new DocModel.ParamDoc("loop", "boolean", true, "Loop"),
                                        new DocModel.ParamDoc("blend_sec", "number", true, "Cross-fade seconds")),
                                "nil", true),
                        new DocModel.FunctionDoc("get_item", "Read ItemStack in inventory slot (0-based)",
                                List.of(new DocModel.ParamDoc("slot", "integer", false, "Slot index")), "ItemStack", true),
                        new DocModel.FunctionDoc("set_item", "Write ItemStack into inventory slot (0-based)",
                                List.of(new DocModel.ParamDoc("slot", "integer", false, "Slot index"),
                                        new DocModel.ParamDoc("item", "ItemStackLike", false, "Item to set")), "nil", true)
                )));

        for (String[] ev : List.of(
                new String[]{"startup.init", "startup", "false", "", "Early startup hook"},
                new String[]{"server.loaded", "server", "false", "", "Server loaded"},
                new String[]{"server.unloaded", "server", "false", "", "Server unloading"},
                new String[]{"server.tick", "server", "false", "", "Every server tick (20 Hz)"},
                new String[]{"server.recipes", "server", "false", "", "Recipe registration & removal"},
                new String[]{"server.tags", "server", "false", "", "Tag modification"},
                new String[]{"server.basic_command", "server", "true", "string", "Top-level basic command handler"},
                new String[]{"block.broken", "common", "true", "BlockId", "Fired when a block is broken"},
                new String[]{"block.placed", "common", "true", "BlockId", "Fired when a block is placed"},
                new String[]{"block.right_clicked", "common", "true", "BlockId", "Fired on block right-click"},
                new String[]{"block.left_clicked", "common", "true", "BlockId", "Fired on block left-click"},
                new String[]{"item.right_clicked", "common", "true", "ItemId", "Fired on item air right-click"},
                new String[]{"item.crafted", "common", "false", "ItemId", "Fired when an item is crafted"},
                new String[]{"item.food_eaten", "common", "true", "ItemId", "Fired when food is eaten"},
                new String[]{"entity.hurt", "server", "true", "EntityId", "Fired when a living entity is hurt"},
                new String[]{"entity.death", "server", "true", "EntityId", "Fired when a living entity dies"},
                new String[]{"entity.spawned", "server", "true", "EntityId", "Fired when an entity spawns"},
                new String[]{"player.logged_in", "server", "false", "", "Player joined server"},
                new String[]{"player.logged_out", "server", "false", "", "Player disconnected"},
                new String[]{"player.respawned", "server", "false", "", "Player respawned"},
                new String[]{"player.tick", "server", "false", "", "Per-player server tick"},
                new String[]{"player.chat", "server", "true", "", "Player chat message (cancellable)"},
                new String[]{"player.after_chat", "server", "false", "", "Post-chat hook (reply prints AFTER player message!)"},
                new String[]{"player.stage_added", "server", "false", "string", "Player gained a stage"},
                new String[]{"player.stage_removed", "server", "false", "string", "Player lost a stage"},
                new String[]{"level.before_explosion", "server", "true", "string", "Cancellable explosion hook"},
                new String[]{"network.data_received", "common", "true", "string", "Unified bidirectional custom data packet"}
        )) {
            model.addEvent(new DocModel.EventDoc(ev[0], ev[1], Boolean.parseBoolean(ev[2]), ev[3], "table", ev[4]));
        }

        for (LuaCorePlugin plugin : plugins) {
            plugin.contributeDocs(model);
        }
        return model;
    }

    public Path dumpLuaLSTypes() throws IOException {
        DocModel model = buildLiveDocModel();
        LuaLSStubGenerator.generate(model, folders.root());
        return folders.root().resolve(".luacore/types");
    }

    public Path generateOfflineHtmlDocs() throws IOException {
        DocModel model = buildLiveDocModel();
        return OfflineHtmlDocGenerator.generate(model, folders.exportedDir().resolve("luacore-docs.html"));
    }

    private void startFileWatcherIfEnabled() {
        if (!config.common().autoReloadOnSave || fileWatcher != null) {
            return;
        }
        fileWatcher = new ScriptFileWatcher(folders.modsDir(), 350L, changedPath -> {
            MinecraftServer srv = activeServer;
            if (srv != null) {
                srv.execute(() -> {
                    String msg = hotReload(srv, "all");
                    LuaCoreConstants.LOG.info("[AutoReload] {} -> {}", changedPath.getFileName(), msg);
                });
            }
        });
        try {
            fileWatcher.start();
        } catch (IOException e) {
            LuaCoreConstants.LOG.warn("Could not start auto-reload watcher: {}", e.getMessage());
        }
    }

    public void reportScriptError(String context, Throwable t) {
        LuaCoreConstants.LOG.error("[LuaCore Error] {}: {}", context, t.getMessage());
    }

    public LuaCoreFolders folders() { return folders; }
    public LuaCoreMainConfig mainConfig() { return mainConfig; }
    public LuaCoreConfig config() { return config; }
    public LuaModManager modManager() { return modManager; }
    public WorldModsStorage worldModsStorage() { return worldModsStorage; }
    public AddonBridge addonBridge() { return addonBridge; }
    @Nullable public MinecraftServer activeServer() { return activeServer; }
    public VirtualPackManager virtualPacks() { return virtualPacks; }
    public LuaCoreRuntime runtime() { return runtime; }
    public ContentManager contentManager() { return contentManager; }
    public RecipeEngine recipeEngine() { return recipeEngine; }
    public TagEngine tagEngine() { return tagEngine; }
    public LootEngine lootEngine() { return lootEngine; }
    public WorldgenEngine worldgenEngine() { return worldgenEngine; }
    public StructureEngine structureEngine() { return structureEngine; }
    public GuideEngine guideEngine() { return guideEngine; }
    public VanillaGameplayEngine vanillaGameplay() { return vanillaGameplay; }
    public ClientSystems clientSystems() { return clientSystems; }
    public Set<String> registeredBasicCommands() { return registeredBasicCommands; }
}
