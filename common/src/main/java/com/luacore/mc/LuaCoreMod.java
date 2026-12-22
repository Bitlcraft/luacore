package com.luacore.mc;

import com.luacore.mc.api.LuaCorePlugin;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.TextBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.mc.client.ClientSystems;
import com.luacore.mc.content.ContentManager;
import com.luacore.mc.data.LootEngine;
import com.luacore.mc.data.RecipeEngine;
import com.luacore.mc.data.TagEngine;
import com.luacore.mc.data.VanillaGameplayEngine;
import com.luacore.mc.data.WorldgenEngine;
import com.luacore.mc.pack.VirtualPackManager;
import com.luacore.mc.platform.PlatformServices;
import com.luacore.runtime.docs.DocModel;
import com.luacore.runtime.docs.LuaLSStubGenerator;
import com.luacore.runtime.docs.OfflineHtmlDocGenerator;
import com.luacore.runtime.event.EventPriority;
import com.luacore.runtime.script.ScriptFileWatcher;
import com.luacore.runtime.script.ScriptSide;
import com.luacore.runtime.vm.LuaCoreRuntime;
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
    private final LuaCoreConfig config;
    private final VirtualPackManager virtualPacks;
    private final LuaCoreRuntime runtime;
    private final ContentManager contentManager;
    private final RecipeEngine recipeEngine;
    private final TagEngine tagEngine;
    private final LootEngine lootEngine;
    private final WorldgenEngine worldgenEngine;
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

        this.config = new LuaCoreConfig(folders);
        this.config.loadOrCreate();

        this.virtualPacks = new VirtualPackManager(folders);
        this.runtime = new LuaCoreRuntime(folders.configDir(), platform.isFabricFluidDroplets());
        this.runtime.watchdog().setLimits(
                config.common().maxInstructionsPerCall,
                config.common().maxMillisPerCall
        );

        this.contentManager = new ContentManager(runtime, virtualPacks);
        ItemBridge.bindContentManager(contentManager);

        this.recipeEngine = new RecipeEngine(runtime, virtualPacks);
        this.tagEngine = new TagEngine(runtime, virtualPacks);
        this.lootEngine = new LootEngine(runtime);
        this.worldgenEngine = new WorldgenEngine(runtime, virtualPacks);
        this.vanillaGameplay = new VanillaGameplayEngine(runtime);
        this.clientSystems = new ClientSystems(runtime, folders);

        installCoreLuaApi();
        discoverAndInitPlugins();

        if (platform.isClientSide() && config.client().applyDefaultOptionsOnce) {
            clientSystems.applyDefaultOptionsOnce(platform.gameDir());
        }
        if (config.dev().profileOnBoot) {
            runtime.profiler().start();
        }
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
        recipeEngine.installLuaBindings();
        tagEngine.installLuaBindings();
        lootEngine.installLuaBindings();
        worldgenEngine.installLuaBindings();
        vanillaGameplay.installLuaBindings();
        clientSystems.installLuaBindings();

        LuaTable lc = runtime.luacoreTable();

        // luacore.platform
        LuaTable plat = new LuaTable();
        plat.rawset("loader", ValueFactory.valueOf(PlatformServices.INSTANCE.loaderName()));
        plat.rawset("is_client", ValueFactory.valueOf(PlatformServices.INSTANCE.isClientSide()));
        plat.rawset("is_mod_loaded", LibFunction.create((s, modId) ->
                ValueFactory.valueOf(PlatformServices.INSTANCE.isModLoaded(modId.checkString()))));
        plat.rawset("set_mod_name", LibFunction.create((s, modId, name) -> {
            PlatformServices.INSTANCE.setModDisplayName(modId.checkString(), name.checkString());
            return Constants.TRUE;
        }));
        plat.rawset("get_mod_name", LibFunction.create((s, modId) ->
                ValueFactory.valueOf(PlatformServices.INSTANCE.getModDisplayName(modId.checkString()))));
        lc.rawset("platform", plat);

        // luacore.commands
        LuaTable cmds = new LuaTable();
        cmds.rawset("basic", LibFunction.create((s, nameVal, fnVal) -> {
            String cmd = nameVal.checkString().trim().toLowerCase(Locale.ROOT);
            registeredBasicCommands.add(cmd);
            runtime.registerLuaEventListener("server.basic_command", cmd, EventPriority.NORMAL.weight(), fnVal.checkFunction());
            return Constants.TRUE;
        }));
        lc.rawset("commands", cmds);

        // luacore.network (unified bidirectional channel!)
        LuaTable net = new LuaTable();
        net.rawset("on", LibFunction.create((s, channelVal, fnVal) -> {
            runtime.registerLuaEventListener("network.data_received", channelVal.checkString(),
                    EventPriority.NORMAL.weight(), fnVal.checkFunction());
            return Constants.TRUE;
        }));
        net.rawset("send_to_server", LibFunction.create((s, channelVal, dataVal) -> {
            PlatformServices.INSTANCE.sendCustomDataToServer(channelVal.checkString(),
                    com.luacore.mc.bridge.NbtBridge.luaTableToCompound(dataVal));
            return Constants.TRUE;
        }));
        lc.rawset("network", net);

        // luacore.native (reloadable loader native events escape hatch!)
        LuaTable nativeTbl = new LuaTable();
        nativeTbl.rawset("on", LibFunction.createV((s, args) -> {
            String cls;
            String prio = "NORMAL";
            LuaFunction fn;
            if (args.count() == 2) {
                cls = args.arg(1).checkString();
                fn = args.arg(2).checkFunction();
            } else {
                prio = args.arg(1).checkString();
                cls = args.arg(2).checkString();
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
            virtualPacks.putDataJson(pathVal.checkString(), com.luacore.runtime.vm.LuaValueCodec.toJson(tblVal));
            return Constants.TRUE;
        }));
        dataTbl.rawset("asset_json", LibFunction.create((s, pathVal, tblVal) -> {
            virtualPacks.putAssetJson(pathVal.checkString(), com.luacore.runtime.vm.LuaValueCodec.toJson(tblVal));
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
        String mode = config.common().packMode;
        var isLoaded = (java.util.function.Predicate<String>) PlatformServices.INSTANCE::isModLoaded;

        contentManager.generateCarrierFallbackModels();
        var startupRes = runtime.loadScriptsForSide(folders.root(), ScriptSide.STARTUP, mode, isLoaded);
        var contentRes = runtime.loadScriptsForSide(folders.root(), ScriptSide.CONTENT, mode, isLoaded);
        contentManager.generateCarrierFallbackModels();
        flushContentTagsIntoTagEngine();
        contentManager.generateBlockLootTables();

        runtime.dispatchLuaEvent("startup.init", null, false, new LuaTable());
        LuaCoreConstants.LOG.info("LuaCore startup complete: {} startup scripts, {} content scripts ({} items, {} blocks, {} menus).",
                startupRes.scriptsLoaded(), contentRes.scriptsLoaded(),
                contentManager.allItems().size(), contentManager.allBlocks().size(), contentManager.allMenus().size());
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
    }

    public void onServerStarting(MinecraftServer server) {
        this.activeServer = server;
        contentManager.finishBootPhase();
        reloadServerScripts(server);
        startFileWatcherIfEnabled();

        LuaTable payload = new LuaTable();
        payload.rawset("server", WorldBridge.wrapServer(server));
        runtime.dispatchLuaEvent("server.loaded", null, false, payload);
    }

    public void onServerStopping(MinecraftServer server) {
        LuaTable payload = new LuaTable();
        payload.rawset("server", WorldBridge.wrapServer(server));
        runtime.dispatchLuaEvent("server.unloaded", null, false, payload);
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
        vanillaGameplay.reset();
        clientSystems.resetServerSyncable();

        String mode = config.common().packMode;
        var isLoaded = (java.util.function.Predicate<String>) PlatformServices.INSTANCE::isModLoaded;

        // Reload content scripts in Hot-Reload mode (updates ALL callbacks + activates any newly added dynamic items/blocks/menus!)
        runtime.loadScriptsForSide(folders.root(), ScriptSide.CONTENT, mode, isLoaded);
        contentManager.generateCarrierFallbackModels();
        flushContentTagsIntoTagEngine();
        contentManager.generateBlockLootTables();
        var serverRes = runtime.loadScriptsForSide(folders.root(), ScriptSide.SERVER, mode, isLoaded);

        // Fire data generation events
        runtime.dispatchLuaEvent("server.recipes", null, false, new LuaTable());
        runtime.dispatchLuaEvent("server.after_recipes", null, false, new LuaTable());
        runtime.dispatchLuaEvent("server.tags", null, false, new LuaTable());
        runtime.dispatchLuaEvent("server.generate_data", null, false, new LuaTable());

        // Apply compostable recipes directly to vanilla ComposterBlock.COMPOSTABLES!
        applyLiveCompostables();

        if (server != null) {
            final boolean shouldPushTextures = config.common().autoReloadClientTextures;
            server.execute(() -> {
                com.luacore.mc.command.LuaCoreCommands.syncBasicCommandsLive(server);
                if (config.common().autoSyncServerPack) {
                    syncServerPackToAll(server, shouldPushTextures);
                } else {
                    String dynJson = contentManager.serializeDynamicSnapshotJson();
                    for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                        PlatformServices.INSTANCE.syncDynamicContentToPlayer(player, dynJson);
                        PlatformServices.INSTANCE.syncTooltipsToPlayer(player, clientSystems.tooltipRules());
                    }
                }
            });
        }
        LuaCoreConstants.LOG.info("Reloaded {} server scripts ({} recipes generated, {} loot rules, {} ores).",
                serverRes.scriptsLoaded(), recipeEngine.generatedRecipes().size(),
                lootEngine.rules().size(), worldgenEngine.ores().size());
    }

    private void applyLiveCompostables() {
        for (String remId : vanillaGameplay.removedCompostables()) {
            var rl = LuaCoreConstants.parseId(remId);
            if (BuiltInRegistries.ITEM.containsKey(rl)) {
                net.minecraft.world.level.block.ComposterBlock.COMPOSTABLES.removeFloat(BuiltInRegistries.ITEM.get(rl));
            }
        }
        for (var spec : vanillaGameplay.compostables()) {
            var ing = ItemBridge.fromIngredientSpec(com.luacore.runtime.dsl.IngredientSpec.parse(spec.itemOrTag()));
            for (var stack : ing.getItems()) {
                net.minecraft.world.level.block.ComposterBlock.COMPOSTABLES.put(stack.getItem(), spec.chance());
            }
        }
    }

    public void reloadClientScripts() {
        PlatformServices.INSTANCE.clearNativeEvents(ScriptSide.CLIENT);
        clientSystems.resetClientOnly();
        String mode = config.common().packMode;
        var res = runtime.loadScriptsForSide(folders.root(), ScriptSide.CLIENT, mode, PlatformServices.INSTANCE::isModLoaded);
        int totalLoaded = res.scriptsLoaded();
        Path remoteRoot = activeRemoteScriptsRoot;
        if (remoteRoot != null && Files.isDirectory(remoteRoot)) {
            var remoteRes = runtime.loadScriptsForSide(remoteRoot, ScriptSide.CLIENT, mode, PlatformServices.INSTANCE::isModLoaded);
            totalLoaded += remoteRes.scriptsLoaded();
        }
        runtime.dispatchLuaEvent("client.reload", null, false, new LuaTable());
        com.luacore.mc.compat.jei.LuaCoreJeiBridge.refreshIfLoaded();
        LuaCoreConstants.LOG.info("Reloaded {} client scripts.", totalLoaded);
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
                config.loadOrCreate();
                runtime.watchdog().setLimits(config.common().maxInstructionsPerCall, config.common().maxMillisPerCall);
            }
            case "content" -> {
                runtime.loadScriptsForSide(folders.root(), ScriptSide.CONTENT, config.common().packMode, PlatformServices.INSTANCE::isModLoaded);
                contentManager.generateCarrierFallbackModels();
                syncServerPackToAll(server, true);
            }
            case "textures", "assets", "resources" -> {
                contentManager.generateCarrierFallbackModels();
                syncServerPackToAll(server, true);
            }
            case "client", "lang" -> reloadClientScripts();
            default -> {
                config.loadOrCreate();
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
        return "[LuaCore] Hot-reloaded '" + norm + "' in " + elapsed + " ms ("
                + contentManager.allItems().size() + " items, "
                + contentManager.allBlocks().size() + " blocks, "
                + contentManager.allMenus().size() + " menus, "
                + recipeEngine.generatedRecipes().size() + " recipes).";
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

        if (config.common().autoSyncServerPack) {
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
                        new DocModel.FieldDoc("fluids", "LuaCoreFluids", "Fluid registration"),
                        new DocModel.FieldDoc("effects", "LuaCoreEffects", "MobEffect registration"),
                        new DocModel.FieldDoc("menus", "LuaCoreMenus", "Zero-restart Dynamic Container Menus"),
                        new DocModel.FieldDoc("textures", "LuaCoreTextures", "Inline Base64 PNG & Pixel-Art virtual textures"),
                        new DocModel.FieldDoc("recipes", "LuaCoreRecipes", "Vanilla, custom & schema-driven recipes"),
                        new DocModel.FieldDoc("tags", "LuaCoreTags", "Registry tag manipulation"),
                        new DocModel.FieldDoc("loot", "LuaCoreLoot", "Built-in LootJS-grade loot engine"),
                        new DocModel.FieldDoc("worldgen", "LuaCoreWorldgen", "Live Worldgen DSL"),
                        new DocModel.FieldDoc("gameplay", "LuaCoreGameplay", "Trades, brewing, compostables, fuels, strippables"),
                        new DocModel.FieldDoc("events", "LuaCoreEvents", "Target-indexed priority EventBus"),
                        new DocModel.FieldDoc("tooltips", "LuaCoreTooltips", "Server-synced & dynamic tooltips"),
                        new DocModel.FieldDoc("recipe_viewer", "LuaCoreRecipeViewer", "Unified JEI/REI/EMI API"),
                        new DocModel.FieldDoc("hud", "LuaCoreHud", "Painter v2 HUD overlays")
                ), List.of()));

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
        fileWatcher = new ScriptFileWatcher(folders.root(), 350L, changedPath -> {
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
    public LuaCoreConfig config() { return config; }
    public VirtualPackManager virtualPacks() { return virtualPacks; }
    public LuaCoreRuntime runtime() { return runtime; }
    public ContentManager contentManager() { return contentManager; }
    public RecipeEngine recipeEngine() { return recipeEngine; }
    public TagEngine tagEngine() { return tagEngine; }
    public LootEngine lootEngine() { return lootEngine; }
    public WorldgenEngine worldgenEngine() { return worldgenEngine; }
    public VanillaGameplayEngine vanillaGameplay() { return vanillaGameplay; }
    public ClientSystems clientSystems() { return clientSystems; }
    public Set<String> registeredBasicCommands() { return registeredBasicCommands; }
}
