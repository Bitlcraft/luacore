package com.luacore.runtime.script;

import java.nio.file.Path;

/**
 * A discovered and load-eligible Lua script file.
 */
public record DiscoveredScript(
        Path absolutePath,
        String relativePath,
        ScriptSide side,
        ScriptHeader header,
        String source
) {
    /**
     * Chunk display name used in Lua stack traces and profiler entries.
     */
    public String chunkName() {
        return "@" + side.folderName() + "/" + relativePath;
    }
}
