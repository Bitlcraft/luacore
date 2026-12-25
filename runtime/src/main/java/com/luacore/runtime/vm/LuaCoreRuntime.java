package com.luacore.runtime.vm;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.dsl.FluidAmounts;
import com.luacore.runtime.dsl.IngredientSpec;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.dsl.RecipeSchemaRegistry;
import com.luacore.runtime.dsl.StageStore;
import com.luacore.runtime.event.EventDispatchContext;
import com.luacore.runtime.event.EventPriority;
import com.luacore.runtime.event.EventResult;
import com.luacore.runtime.event.LuaEventBus;
import com.luacore.runtime.interop.JavaInteropBridge;
import com.luacore.runtime.modloader.LuaModContainer;
import com.luacore.runtime.modloader.LuaModManager;
import com.luacore.runtime.profiler.LuaProfiler;
import com.luacore.runtime.sandbox.ClassFilter;
import com.luacore.runtime.sandbox.PathSandbox;
import com.luacore.runtime.script.DiscoveredScript;
import com.luacore.runtime.script.ScriptDiscovery;
import com.luacore.runtime.script.ScriptSide;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.squiddev.cobalt.*;
import org.squiddev.cobalt.compiler.CompileException;
import org.squiddev.cobalt.compiler.LoadState;
import org.squiddev.cobalt.debug.DebugFrame;
import org.squiddev.cobalt.debug.DebugState;
import org.squiddev.cobalt.function.Dispatch;
import org.squiddev.cobalt.function.LibFunction;
import org.squiddev.cobalt.function.LuaClosure;
import org.squiddev.cobalt.function.LuaFunction;
import org.squiddev.cobalt.lib.CoreLibraries;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/**
 * Self-contained pure-JVM LuaCore VM Engine built on SquidDev's Cobalt (Lua 5.2).
 *
 * Features:
 *  - Hardened sandbox (strips unsafe os/io/debug/dofile/loadfile; confines file IO to PathSandbox)
 *  - Instruction + timeout ExecutionWatchdog preventing infinite loops from freezing MC
 *  - Sandboxed `require()` module loader with cycle protection
 *  - Target-indexed, priority-ordered, pcall-safe LuaEventBus + LiveCallbackRegistry
 *  - Built-in JSON, NBT type helpers, ID/Ingredient helpers, and Profiler
 */
public final class LuaCoreRuntime {
    private static final Logger LOG = LoggerFactory.getLogger(LuaCoreRuntime.class);
    private static final Gson PRETTY_GSON = new GsonBuilder().setPrettyPrinting().create();

    public record ScriptLoadResult(int scriptsLoaded, List<String> errors) {
        public boolean ok() {
            return errors.isEmpty();
        }
    }

    private final LuaState state;
    private final LuaTable globals;
    private final LuaTable luacoreTable;
    private final LuaTable sharedTable;
    private final ExecutionWatchdog watchdog;
    private final LuaModuleLoader moduleLoader;
    private final LuaProfiler profiler;
    private final LuaEventBus eventBus;
    private final LiveCallbackRegistry callbackRegistry;
    private final RecipeSchemaRegistry recipeSchemas;
    private final StageStore stageStore;
    private final PathSandbox pathSandbox;
    private final ClassFilter classFilter;
    private final JavaInteropBridge javaBridge;
    private final Map<String, LuaValue> exportedApis = new LinkedHashMap<>();
    private final FluidAmounts fluidAmounts;

    private volatile ScriptSide activeLoadingSide = ScriptSide.SERVER;
    private volatile String activeChunkName = "<boot>";
    private volatile Path configRoot;
    private volatile BiConsumer<String, String> logSink = (level, msg) -> {
        switch (level) {
            case "ERROR" -> LOG.error("[LuaCore] {}", msg);
            case "WARN" -> LOG.warn("[LuaCore] {}", msg);
            case "DEBUG" -> LOG.debug("[LuaCore] {}", msg);
            default -> LOG.info("[LuaCore] {}", msg);
        }
    };

    public LuaCoreRuntime(Path configRoot, boolean fabricDroplets) {
        this.configRoot = configRoot == null ? null : configRoot.toAbsolutePath().normalize();
        this.profiler = new LuaProfiler();
        this.eventBus = new LuaEventBus(profiler);
        this.callbackRegistry = new LiveCallbackRegistry();
        this.recipeSchemas = new RecipeSchemaRegistry();
        this.stageStore = new StageStore();
        this.pathSandbox = new PathSandbox();
        if (this.configRoot != null) {
            this.pathSandbox.addAllowedRoot(this.configRoot);
        }
        this.classFilter = new ClassFilter();
        this.fluidAmounts = new FluidAmounts(fabricDroplets);
        this.watchdog = new ExecutionWatchdog();
        this.moduleLoader = new LuaModuleLoader();

        this.state = LuaState.builder().build();
        this.watchdog.attach(state);

        try {
            this.globals = CoreLibraries.standardGlobals(state);
        } catch (LuaError e) {
            throw new IllegalStateException("Failed to initialize Cobalt standard globals", e);
        }

        this.javaBridge = new JavaInteropBridge(this, this.classFilter);
        hardenSandbox();
        this.sharedTable = new LuaTable();
        this.luacoreTable = new LuaTable();
        installBuiltinGlobals();
    }

    private void hardenSandbox() {
        for (String unsafe : List.of("os", "io", "debug", "package", "dofile", "loadfile")) {
            globals.rawset(unsafe, Constants.NIL);
        }
    }

    private void installBuiltinGlobals() {
        // Time constants (milliseconds)
        globals.rawset("TICK", ValueFactory.valueOf(50));
        globals.rawset("SECOND", ValueFactory.valueOf(1000));
        globals.rawset("MINUTE", ValueFactory.valueOf(60_000));
        globals.rawset("HOUR", ValueFactory.valueOf(3_600_000));

        // Clean sandboxed require()
        globals.rawset("require", LibFunction.create((LuaState s, LuaValue arg) ->
                moduleLoader.require(s, globals, LuaUtf8.checkString(arg))));

        // print(...) -> LuaCore logger
        globals.rawset("print", LibFunction.createV((LuaState s, Varargs args) -> {
            logSink.accept("INFO", joinVarargs(args));
            return Constants.NONE;
        }));

        // console / log table
        LuaTable consoleTbl = new LuaTable();
        consoleTbl.rawset("log", LibFunction.createV((s, args) -> {
            logSink.accept("INFO", joinVarargs(args));
            return Constants.NONE;
        }));
        consoleTbl.rawset("info", LibFunction.createV((s, args) -> {
            logSink.accept("INFO", joinVarargs(args));
            return Constants.NONE;
        }));
        consoleTbl.rawset("warn", LibFunction.createV((s, args) -> {
            logSink.accept("WARN", joinVarargs(args));
            return Constants.NONE;
        }));
        consoleTbl.rawset("error", LibFunction.createV((s, args) -> {
            logSink.accept("ERROR", joinVarargs(args));
            return Constants.NONE;
        }));
        consoleTbl.rawset("debug", LibFunction.createV((s, args) -> {
            logSink.accept("DEBUG", joinVarargs(args));
            return Constants.NONE;
        }));
        globals.rawset("console", consoleTbl);
        globals.rawset("log", consoleTbl);

        // luacore.shared (cross-script constants)
        luacoreTable.rawset("shared", sharedTable);
        luacoreTable.rawset("version", LuaUtf8.toLua("2.0.0-alpha.1"));

        // luacore.java (universal safe Java mod addon reflection bridge!)
        luacoreTable.rawset("java", javaBridge.buildLuaTable());

        // luacore.api (LuaCore-to-LuaCore cross-mod addon API bus!)
        LuaTable apiTbl = new LuaTable();
        apiTbl.rawset("export", LibFunction.create((s, nameVal, value) -> {
            String key = LuaUtf8.checkString(nameVal).trim().toLowerCase(Locale.ROOT);
            if (key.isEmpty()) throw new LuaError("luacore.api.export(): name cannot be empty");
            exportedApis.put(key, value);
            return Constants.TRUE;
        }));
        apiTbl.rawset("get", LibFunction.create((s, nameVal) -> {
            String key = LuaUtf8.checkString(nameVal).trim().toLowerCase(Locale.ROOT);
            return exportedApis.getOrDefault(key, Constants.NIL);
        }));
        apiTbl.rawset("has", LibFunction.create((s, nameVal) -> {
            String key = LuaUtf8.checkString(nameVal).trim().toLowerCase(Locale.ROOT);
            return ValueFactory.valueOf(exportedApis.containsKey(key));
        }));
        apiTbl.rawset("list", LibFunction.create(s -> {
            LuaTable out = new LuaTable();
            int i = 1;
            for (String k : exportedApis.keySet()) out.rawset(i++, LuaUtf8.toLua(k));
            return out;
        }));
        luacoreTable.rawset("api", apiTbl);

        // luacore.fluid_amounts
        LuaTable fa = new LuaTable();
        fa.rawset("BUCKET", ValueFactory.valueOf((double) fluidAmounts.bucket()));
        fa.rawset("B", ValueFactory.valueOf((double) fluidAmounts.bucket()));
        fa.rawset("BOTTLE", ValueFactory.valueOf((double) fluidAmounts.bottle()));
        fa.rawset("INGOT", ValueFactory.valueOf((double) fluidAmounts.ingot()));
        fa.rawset("METAL_BLOCK", ValueFactory.valueOf((double) fluidAmounts.metalBlock()));
        fa.rawset("NUGGET", ValueFactory.valueOf((double) fluidAmounts.nugget()));
        fa.rawset("MB", ValueFactory.valueOf((double) fluidAmounts.millibucket()));
        fa.rawset("from_mb", LibFunction.create((s, v) ->
                ValueFactory.valueOf((double) fluidAmounts.fromMillibuckets(v.checkLong()))));
        luacoreTable.rawset("fluid_amounts", fa);

        // luacore.id helpers (Locale.ROOT safe!)
        LuaTable idTbl = new LuaTable();
        idTbl.rawset("normalize", LibFunction.create((s, v) ->
                LuaUtf8.toLua(ItemSpec.normalizeId(LuaUtf8.checkString(v)))));
        idTbl.rawset("namespace", LibFunction.create((s, v) -> {
            String norm = ItemSpec.normalizeId(LuaUtf8.checkString(v));
            return LuaUtf8.toLua(norm.substring(0, norm.indexOf(':')));
        }));
        idTbl.rawset("path", LibFunction.create((s, v) -> {
            String norm = ItemSpec.normalizeId(LuaUtf8.checkString(v));
            return LuaUtf8.toLua(norm.substring(norm.indexOf(':') + 1));
        }));
        luacoreTable.rawset("id", idTbl);

        // luacore.nbt typed constructors (eliminates JS double/overload ambiguity)
        LuaTable nbtTbl = new LuaTable();
        nbtTbl.rawset("byte", LibFunction.create((s, v) ->
                ValueFactory.userdataOf(new LuaValueCodec.NbtTypedValue(LuaValueCodec.NbtKind.BYTE, (byte) v.checkInteger()))));
        nbtTbl.rawset("short", LibFunction.create((s, v) ->
                ValueFactory.userdataOf(new LuaValueCodec.NbtTypedValue(LuaValueCodec.NbtKind.SHORT, (short) v.checkInteger()))));
        nbtTbl.rawset("int", LibFunction.create((s, v) ->
                ValueFactory.userdataOf(new LuaValueCodec.NbtTypedValue(LuaValueCodec.NbtKind.INT, v.checkInteger()))));
        nbtTbl.rawset("long", LibFunction.create((s, v) ->
                ValueFactory.userdataOf(new LuaValueCodec.NbtTypedValue(LuaValueCodec.NbtKind.LONG, v.checkLong()))));
        nbtTbl.rawset("float", LibFunction.create((s, v) ->
                ValueFactory.userdataOf(new LuaValueCodec.NbtTypedValue(LuaValueCodec.NbtKind.FLOAT, (float) v.checkDouble()))));
        nbtTbl.rawset("double", LibFunction.create((s, v) ->
                ValueFactory.userdataOf(new LuaValueCodec.NbtTypedValue(LuaValueCodec.NbtKind.DOUBLE, v.checkDouble()))));
        nbtTbl.rawset("byte_array", LibFunction.create((s, v) -> {
            LuaTable tbl = v.checkTable();
            byte[] arr = new byte[tbl.length()];
            for (int i = 0; i < arr.length; i++) arr[i] = (byte) tbl.rawget(i + 1).checkInteger();
            return ValueFactory.userdataOf(new LuaValueCodec.NbtTypedValue(LuaValueCodec.NbtKind.BYTE_ARRAY, arr));
        }));
        nbtTbl.rawset("int_array", LibFunction.create((s, v) -> {
            LuaTable tbl = v.checkTable();
            int[] arr = new int[tbl.length()];
            for (int i = 0; i < arr.length; i++) arr[i] = tbl.rawget(i + 1).checkInteger();
            return ValueFactory.userdataOf(new LuaValueCodec.NbtTypedValue(LuaValueCodec.NbtKind.INT_ARRAY, arr));
        }));
        nbtTbl.rawset("long_array", LibFunction.create((s, v) -> {
            LuaTable tbl = v.checkTable();
            long[] arr = new long[tbl.length()];
            for (int i = 0; i < arr.length; i++) arr[i] = tbl.rawget(i + 1).checkLong();
            return ValueFactory.userdataOf(new LuaValueCodec.NbtTypedValue(LuaValueCodec.NbtKind.LONG_ARRAY, arr));
        }));
        nbtTbl.rawset("uuid", LibFunction.create((s, v) ->
                ValueFactory.userdataOf(new LuaValueCodec.NbtTypedValue(
                        LuaValueCodec.NbtKind.UUID, UUID.fromString(v.checkString())))));
        luacoreTable.rawset("nbt", nbtTbl);

        // luacore.json (encode, decode, sandboxed read/write in config/)
        LuaTable jsonTbl = new LuaTable();
        jsonTbl.rawset("encode", LibFunction.create((s, v) ->
                LuaUtf8.toLua(PRETTY_GSON.toJson(LuaValueCodec.toJson(v)))));
        jsonTbl.rawset("decode", LibFunction.create((s, v) -> {
            JsonElement parsed = JsonParser.parseString(LuaUtf8.checkString(v));
            return LuaValueCodec.jsonToLua(parsed);
        }));
        jsonTbl.rawset("read", LibFunction.create((s, v) -> {
            Path target = resolveConfigPath(LuaUtf8.checkString(v));
            if (!Files.isRegularFile(target)) return Constants.NIL;
            try {
                String text = Files.readString(target, StandardCharsets.UTF_8);
                return LuaValueCodec.jsonToLua(JsonParser.parseString(text));
            } catch (IOException e) {
                throw new LuaError("json.read failed: " + e.getMessage());
            }
        }));
        jsonTbl.rawset("write", LibFunction.create((s, pathVal, dataVal) -> {
            Path target = resolveConfigPath(LuaUtf8.checkString(pathVal));
            try {
                Files.createDirectories(target.getParent());
                Files.writeString(target, PRETTY_GSON.toJson(LuaValueCodec.toJson(dataVal)), StandardCharsets.UTF_8);
                return Constants.TRUE;
            } catch (IOException e) {
                throw new LuaError("json.write failed: " + e.getMessage());
            }
        }));
        luacoreTable.rawset("json", jsonTbl);

        // luacore.io (strictly sandboxed to configRoot)
        LuaTable ioTbl = new LuaTable();
        ioTbl.rawset("read", LibFunction.create((s, pathVal) -> {
            Path target = resolveConfigPath(LuaUtf8.checkString(pathVal));
            if (!Files.isRegularFile(target)) return Constants.NIL;
            try {
                return LuaUtf8.toLua(Files.readString(target, StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw new LuaError("io.read failed: " + e.getMessage());
            }
        }));
        ioTbl.rawset("write", LibFunction.create((s, pathVal, contentVal) -> {
            Path target = resolveConfigPath(LuaUtf8.checkString(pathVal));
            try {
                Files.createDirectories(target.getParent());
                Files.writeString(target, LuaUtf8.checkString(contentVal), StandardCharsets.UTF_8);
                return Constants.TRUE;
            } catch (IOException e) {
                throw new LuaError("io.write failed: " + e.getMessage());
            }
        }));
        ioTbl.rawset("exists", LibFunction.create((s, pathVal) ->
                ValueFactory.valueOf(Files.exists(resolveConfigPath(LuaUtf8.checkString(pathVal))))));
        luacoreTable.rawset("io", ioTbl);

        // luacore.events — core event registration API
        // Supports:
        //   luacore.events.on("block.right_clicked", fn)
        //   luacore.events.on("block.right_clicked", "minecraft:chest", fn)
        //   luacore.events.on("block.right_clicked", { target = "minecraft:chest", priority = "high" }, fn)
        LuaTable eventsTbl = new LuaTable();
        eventsTbl.rawset("on", LibFunction.createV((s, args) -> {
            String eventId = LuaUtf8.checkString(args.arg(1));
            String target = null;
            int priority = EventPriority.NORMAL.weight();
            LuaFunction fn;

            if (args.count() == 2) {
                fn = args.arg(2).checkFunction();
            } else if (args.count() >= 3) {
                LuaValue second = args.arg(2);
                if (second.isString()) {
                    target = LuaUtf8.toJava(second);
                } else if (second instanceof LuaTable opts) {
                    target = LuaValueCodec.optString(opts, "target", null);
                    LuaValue pVal = opts.rawget("priority");
                    if (pVal.isNumber()) {
                        priority = pVal.toInteger();
                    } else if (pVal.isString()) {
                        priority = EventPriority.parseWeight(LuaUtf8.toJava(pVal), EventPriority.NORMAL.weight());
                    }
                }
                fn = args.arg(3).checkFunction();
            } else {
                throw new LuaError("luacore.events.on(event_id, [target_or_opts,] callback) requires at least 2 arguments");
            }

            long listenerId = registerLuaEventListener(eventId, target, priority, fn);
            return ValueFactory.valueOf((double) listenerId);
        }));
        luacoreTable.rawset("events", eventsTbl);

        // luacore.ingredient helper (pure-JVM parse verification)
        LuaTable ingTbl = new LuaTable();
        ingTbl.rawset("parse", LibFunction.create((s, v) ->
                ValueFactory.userdataOf(IngredientSpec.parse(LuaUtf8.checkString(v)))));
        luacoreTable.rawset("ingredient", ingTbl);

        globals.rawset("luacore", luacoreTable);
    }

    public long registerLuaEventListener(String eventId, String target, int priority, LuaFunction fn) {
        ScriptSide side = this.activeLoadingSide;
        String loc = this.activeChunkName;
        return eventBus.register(eventId, target, side, priority, loc, (ctx, payload) -> {
            LuaTable eventTable = buildEventContextTable(ctx, payload);
            invokeFunction(fn, eventTable);
        });
    }

    private LuaTable buildEventContextTable(EventDispatchContext ctx, Object payload) throws LuaError {
        LuaTable tbl = payload instanceof LuaTable existing ? existing : new LuaTable();
        tbl.rawset("event_id", ValueFactory.valueOf(ctx.eventId()));
        if (ctx.targetId() != null) {
            tbl.rawset("target_id", ValueFactory.valueOf(ctx.targetId()));
        }
        tbl.rawset("cancel", LibFunction.createV((s, args) -> {
            Object val = args.count() >= 2 ? LuaValueCodec.toJava(args.arg(2)) : null;
            ctx.cancel(val);
            return Constants.FALSE;
        }));
        tbl.rawset("success", LibFunction.createV((s, args) -> {
            Object val = args.count() >= 2 ? LuaValueCodec.toJava(args.arg(2)) : null;
            ctx.success(val);
            return Constants.TRUE;
        }));
        tbl.rawset("exit", LibFunction.createV((s, args) -> {
            Object val = args.count() >= 2 ? LuaValueCodec.toJava(args.arg(2)) : null;
            ctx.exit(val);
            return Constants.NIL;
        }));
        tbl.rawset("is_cancelled", LibFunction.create(s -> ValueFactory.valueOf(ctx.result().isCancelled())));
        return tbl;
    }

    public synchronized LuaValue eval(String chunkName, String source, ScriptSide side) throws LuaError {
        ScriptSide prevSide = this.activeLoadingSide;
        String prevChunk = this.activeChunkName;
        this.activeLoadingSide = side;
        this.activeChunkName = chunkName;
        String cleanSource = (source != null && source.startsWith("\uFEFF")) ? source.substring(1) : source;
        DebugState ds = DebugState.get(state);
        DebugFrame savedTop = ds.getStack();
        boolean savedInhook = ds.inhook;
        watchdog.beginExecution();
        try {
            LuaClosure closure = LoadState.load(
                    state,
                    new ByteArrayInputStream(cleanSource.getBytes(StandardCharsets.UTF_8)),
                    chunkName,
                    globals
            );
            return Dispatch.call(state, closure);
        } catch (CompileException e) {
            throw new LuaError("Syntax error in " + chunkName + ": " + e.getMessage());
        } catch (UnwindThrowable e) {
            throw new LuaError("Unexpected coroutine yield at top level in " + chunkName);
        } finally {
            unwindDebugState(ds, savedTop, savedInhook);
            watchdog.endExecution();
            this.activeLoadingSide = prevSide;
            this.activeChunkName = prevChunk;
        }
    }

    public synchronized LuaValue invokeFunction(LuaFunction fn, LuaValue... args) throws LuaError {
        DebugState ds = DebugState.get(state);
        DebugFrame savedTop = ds.getStack();
        boolean savedInhook = ds.inhook;
        watchdog.beginExecution();
        try {
            return switch (args.length) {
                case 0 -> Dispatch.call(state, fn);
                case 1 -> Dispatch.call(state, fn, args[0]);
                case 2 -> Dispatch.call(state, fn, args[0], args[1]);
                case 3 -> Dispatch.call(state, fn, args[0], args[1], args[2]);
                default -> Dispatch.invoke(state, fn, ValueFactory.varargsOf(args)).first();
            };
        } catch (UnwindThrowable e) {
            throw new LuaError("Unexpected coroutine yield inside callback");
        } finally {
            unwindDebugState(ds, savedTop, savedInhook);
            watchdog.endExecution();
        }
    }

    /**
     * Unwinds Cobalt's {@link DebugState} stack & {@code javaCount} after any uncaught {@link LuaError}
     * (preventing permanent VM poisoning / {@code stack overflow} after 198 errors!).
     */
    static void unwindDebugState(DebugState ds, DebugFrame savedTop, boolean savedInhook) {
        if (ds == null) return;
        int guard = 0;
        while (ds.getStack() != savedTop && ds.getStack() != null && guard++ < 4096) {
            ds.popInfo();
        }
        ds.inhook = savedInhook;
        ds.shrinkStackIfError();
    }

    /**
     * Loads scripts discovered across all active LuaCore Mods (folders & .luamod/.zip archives)
     * in strict dependency topological order, attributing every content registration and error
     * to its owning {@link LuaModContainer}.
     */
    public synchronized ScriptLoadResult loadModScripts(
            Path luacoreRootDir,
            ScriptSide side,
            LuaModManager modManager,
            String activePackMode,
            Predicate<String> isAnyModLoaded
    ) {
        eventBus.clearSide(side);
        callbackRegistry.clearSide(side);
        moduleLoader.clearCache();
        moduleLoader.addSearchRoot(luacoreRootDir.resolve(ScriptSide.LIB.folderName()));
        moduleLoader.addSearchRoot(luacoreRootDir.resolve(side.folderName()));
        moduleLoader.setInMemoryModules(modManager.collectActiveLibModules());

        List<String> errors = new ArrayList<>();
        int loaded = 0;

        List<LuaModManager.ModScript> scripts = modManager.discoverActiveScripts(side, activePackMode, isAnyModLoaded);
        for (LuaModManager.ModScript ms : scripts) {
            LuaModContainer mod = ms.mod();
            DiscoveredScript script = ms.script();
            modManager.setActiveModContext(mod);
            try {
                eval(script.chunkName(), script.source(), side);
                loaded++;
            } catch (Throwable t) {
                String msg = "[" + mod.id() + "] Error loading " + script.chunkName() + ": " + t.getMessage();
                errors.add(msg);
                mod.addLoadError(msg);
                logSink.accept("ERROR", msg);
            } finally {
                modManager.setActiveModContext(null);
            }
        }
        return new ScriptLoadResult(loaded, errors);
    }

    public synchronized ScriptLoadResult loadScriptsForSide(
            Path luacoreRootDir,
            ScriptSide side,
            String activePackMode,
            Predicate<String> isModLoaded
    ) {
        eventBus.clearSide(side);
        callbackRegistry.clearSide(side);
        moduleLoader.clearCache();
        moduleLoader.addSearchRoot(luacoreRootDir.resolve(ScriptSide.LIB.folderName()));
        moduleLoader.addSearchRoot(luacoreRootDir.resolve(side.folderName()));

        List<String> errors = new ArrayList<>();
        int loaded = 0;

        List<DiscoveredScript> scripts;
        try {
            scripts = ScriptDiscovery.discover(luacoreRootDir, side, activePackMode, isModLoaded);
        } catch (IOException e) {
            errors.add("Failed to scan " + side.folderName() + ": " + e.getMessage());
            return new ScriptLoadResult(0, errors);
        }

        for (DiscoveredScript script : scripts) {
            try {
                eval(script.chunkName(), script.source(), side);
                loaded++;
            } catch (Throwable t) {
                String msg = "Error loading " + script.chunkName() + ": " + t.getMessage();
                errors.add(msg);
                logSink.accept("ERROR", msg);
            }
        }
        return new ScriptLoadResult(loaded, errors);
    }

    public EventResult dispatchLuaEvent(String eventId, String targetId, boolean cancellable, LuaTable payload) {
        return eventBus.dispatch(eventId, targetId, cancellable, payload);
    }

    private Path resolveConfigPath(String relPath) throws LuaError {
        if (configRoot == null) {
            throw new LuaError("No config directory configured for LuaCore sandbox");
        }
        try {
            return pathSandbox.resolveAllowed(configRoot, relPath);
        } catch (SecurityException e) {
            throw new LuaError(e.getMessage());
        }
    }

    private static String joinVarargs(Varargs args) {
        StringBuilder sb = new StringBuilder();
        int n = args.count();
        for (int i = 1; i <= n; i++) {
            if (i > 1) sb.append('\t');
            sb.append(LuaUtf8.formatValue(args.arg(i)));
        }
        return sb.toString();
    }

    public LuaState state() { return state; }
    public LuaTable globals() { return globals; }
    public LuaTable luacoreTable() { return luacoreTable; }
    public LuaTable sharedTable() { return sharedTable; }
    public ExecutionWatchdog watchdog() { return watchdog; }
    public LuaModuleLoader moduleLoader() { return moduleLoader; }
    public LuaProfiler profiler() { return profiler; }
    public LuaEventBus eventBus() { return eventBus; }
    public LiveCallbackRegistry callbackRegistry() { return callbackRegistry; }
    public RecipeSchemaRegistry recipeSchemas() { return recipeSchemas; }
    public StageStore stageStore() { return stageStore; }
    public PathSandbox pathSandbox() { return pathSandbox; }
    public ClassFilter classFilter() { return classFilter; }
    public JavaInteropBridge javaBridge() { return javaBridge; }
    public Map<String, LuaValue> exportedApis() { return exportedApis; }
    public FluidAmounts fluidAmounts() { return fluidAmounts; }
    public ScriptSide activeLoadingSide() { return activeLoadingSide; }
    public String activeChunkName() { return activeChunkName; }

    public void setLogSink(BiConsumer<String, String> sink) {
        if (sink != null) {
            this.logSink = sink;
        }
    }
}
