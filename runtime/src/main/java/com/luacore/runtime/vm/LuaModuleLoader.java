package com.luacore.runtime.vm;

import org.squiddev.cobalt.*;
import org.squiddev.cobalt.compiler.CompileException;
import org.squiddev.cobalt.compiler.LoadState;
import org.squiddev.cobalt.debug.DebugFrame;
import org.squiddev.cobalt.debug.DebugState;
import org.squiddev.cobalt.function.Dispatch;
import org.squiddev.cobalt.function.LuaClosure;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Sandboxed Lua `require("module.path")` loader.
 *
 * Searches strictly within registered script roots (`luacore/lib/` and active script folder),
 * caches loaded module return values per VM lifecycle, and prevents directory traversal (`..`)
 * and circular require infinite loops.
 */
public final class LuaModuleLoader {
    private final List<Path> searchRoots = new ArrayList<>();
    private final Map<String, String> inMemoryModules = new LinkedHashMap<>();
    private final Map<String, LuaValue> cache = new HashMap<>();
    private final Set<String> loadingNow = new HashSet<>();

    public void setInMemoryModules(Map<String, String> modules) {
        inMemoryModules.clear();
        if (modules != null) {
            for (Map.Entry<String, String> e : modules.entrySet()) {
                String k = e.getKey().replace('\\', '/');
                while (k.startsWith("/")) k = k.substring(1);
                inMemoryModules.put(k, e.getValue());
            }
        }
    }

    public void addSearchRoot(Path root) {
        if (root != null) {
            Path norm = root.toAbsolutePath().normalize();
            if (!searchRoots.contains(norm)) {
                searchRoots.add(norm);
            }
        }
    }

    public void clearCache() {
        cache.clear();
        loadingNow.clear();
    }

    public void clearRoots() {
        searchRoots.clear();
        clearCache();
    }

    public LuaValue require(LuaState state, LuaTable env, String moduleName) throws LuaError {
        if (moduleName == null || moduleName.isBlank()) {
            throw new LuaError("require(): module name cannot be empty");
        }
        String normalized = normalizeModuleName(moduleName);
        if (cache.containsKey(normalized)) {
            return cache.get(normalized);
        }
        if (!loadingNow.add(normalized)) {
            throw new LuaError("require(): circular dependency detected while loading '" + normalized + "'");
        }

        DebugState ds = DebugState.get(state);
        DebugFrame savedTop = ds.getStack();
        boolean savedInhook = ds.inhook;
        try {
            String source = resolveInMemory(normalized);
            if (source == null) {
                Path resolved = resolveFile(normalized);
                if (resolved == null) {
                    throw new LuaError("require(): module '" + normalized + "' not found in LuaCore search paths");
                }
                source = Files.readString(resolved, StandardCharsets.UTF_8);
            }
            if (source.startsWith("\uFEFF")) source = source.substring(1);
            LuaClosure closure = LoadState.load(
                    state,
                    new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)),
                    "@lib/" + normalized.replace('.', '/') + ".lua",
                    env
            );
            LuaValue result = Dispatch.call(state, closure);
            LuaValue stored = result.isNil() ? Constants.TRUE : result;
            cache.put(normalized, stored);
            return stored;
        } catch (CompileException e) {
            throw new LuaError("Syntax error in required module '" + normalized + "': " + e.getMessage());
        } catch (IOException e) {
            throw new LuaError("Failed to read required module '" + normalized + "': " + e.getMessage());
        } catch (UnwindThrowable e) {
            throw new LuaError("Unexpected yield inside require('" + normalized + "')");
        } finally {
            LuaCoreRuntime.unwindDebugState(ds, savedTop, savedInhook);
            loadingNow.remove(normalized);
        }
    }

    private String normalizeModuleName(String raw) throws LuaError {
        String s = raw.trim().replace('\\', '/');
        if (s.endsWith(".lua")) {
            s = s.substring(0, s.length() - 4);
        }
        if (s.contains("..") || s.startsWith("/") || s.contains(":")) {
            throw new LuaError("require(): illegal path traversal in module name '" + raw + "'");
        }
        s = s.replace('/', '.');
        if (!s.matches("^[a-zA-Z0-9_.-]+$")) {
            throw new LuaError("require(): invalid characters in module name '" + raw + "'");
        }
        return s;
    }

    private String resolveInMemory(String dottedName) {
        String relPath = dottedName.replace('.', '/');
        for (String suffix : List.of(".lua", "/init.lua")) {
            String src = inMemoryModules.get(relPath + suffix);
            if (src != null) return src;
        }
        return null;
    }

    private Path resolveFile(String dottedName) {
        String relPath = dottedName.replace('.', '/');
        for (Path root : searchRoots) {
            for (String suffix : List.of(".lua", "/init.lua")) {
                Path candidate = root.resolve(relPath + suffix).toAbsolutePath().normalize();
                if (candidate.startsWith(root) && Files.isRegularFile(candidate)) {
                    return candidate;
                }
            }
        }
        return null;
    }
}
