package com.luacore.mc;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Manages the `./luacore/` workspace directory layout.
 */
public final class LuaCoreFolders {
    private final Path root;

    public LuaCoreFolders(Path gameDir) {
        this.root = gameDir.resolve("luacore").toAbsolutePath().normalize();
    }

    public Path root() { return root; }
    public Path modsDir() { return root.resolve("mods"); }
    public Path startupScriptsDir() { return root.resolve("startup_scripts"); }
    public Path contentDir() { return root.resolve("content"); }
    public Path serverScriptsDir() { return root.resolve("server_scripts"); }
    public Path clientScriptsDir() { return root.resolve("client_scripts"); }
    public Path libDir() { return root.resolve("lib"); }
    public Path assetsDir() { return root.resolve("assets"); }
    public Path dataDir() { return root.resolve("data"); }
    public Path configDir() { return root.resolve("config"); }
    public Path localDir() { return root.resolve("local"); }
    public Path localScriptsDir() { return root.resolve("local_scripts"); }
    public Path exportedDir() { return root.resolve("exported"); }
    public Path logsDir() { return root.resolve("logs"); }

    public void ensureCreated() {
        try {
            Files.createDirectories(modsDir());
            Files.createDirectories(configDir());
            Files.createDirectories(localDir());
            Files.createDirectories(exportedDir());
            Files.createDirectories(logsDir());

            Path readme = root.resolve("README.txt");
            if (!Files.exists(readme)) {
                Files.writeString(readme, """
                        === LuaCore Modloader (v2.0) ===
                        - mods/            : Drop LuaCore Mods here (folders, .luamod or .zip archives with luacore.mod.lua)!
                                             Inside each mod: luacore.mod.lua, icon.png, content/, startup_scripts/,
                                             server_scripts/, client_scripts/, lib/, assets/, data/
                                             Manage, toggle, configure & pack mods right from Title Screen -> LuaCore Mods!
                        - config/          : Per-mod configs (mods/<id>.json), enabled_mods.json, luacore.classfilter.txt, packicon.png
                        - local/           : Local runtime caches (not shipped in modpacks)
                        - exported/        : Packed .luamod archives & generated offline HTML docs
                        - logs/            : LuaCore diagnostic logs

                        Main compatibility config: ./config/luacore.toml
                        Run `/luacore dump` in-game to generate VS Code / LuaLS autocomplete definitions!
                        Docs: https://bitlcraft.github.io/luacore/
                        """, StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            LuaCoreConstants.LOG.error("Failed to create LuaCore directories under {}", root, e);
        }
    }
}
