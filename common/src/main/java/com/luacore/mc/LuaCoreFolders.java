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
            Files.createDirectories(startupScriptsDir());
            Files.createDirectories(contentDir());
            Files.createDirectories(serverScriptsDir());
            Files.createDirectories(clientScriptsDir());
            Files.createDirectories(libDir());
            Files.createDirectories(assetsDir());
            Files.createDirectories(dataDir());
            Files.createDirectories(configDir());
            Files.createDirectories(localDir());
            Files.createDirectories(localScriptsDir());
            Files.createDirectories(exportedDir());
            Files.createDirectories(logsDir());

            Path readme = root.resolve("README.txt");
            if (!Files.exists(readme)) {
                Files.writeString(readme, """
                        === LuaCore Workspace ===
                        - content/         : Auto-Promotion custom items, blocks, fluids, effects & GUIs!
                                             Add a new file here and run /luacore reload to test instantly without restarting!
                        - startup_scripts/ : Boot-only startup hooks & vanilla content modifications
                        - server_scripts/  : Recipes, tags, loot, worldgen, trades, commands & gameplay events (/reload)
                        - client_scripts/  : Dynamic tooltips, HUD, lang, keybinds & client visuals (F3+T)
                        - lib/             : Reusable Lua modules loaded with require("my_module")
                        - assets/          : Virtual Resource Pack (also supports dropping .zip packs inside!)
                        - data/            : Virtual Data Pack (also supports dropping .zip packs inside!)
                        - config/          : Pack JSON configs, defaultoptions.txt, packicon.png
                        - local/           : Developer-only flags (dev.json) — not shipped in modpacks
                        - local_scripts/   : Dedicated server admin override scripts
                        - exported/        : Generated offline HTML docs & dumps

                        Run `/luacore dump` in-game to generate VS Code / LuaLS autocomplete definitions!
                        Docs: https://bitlcraft.github.io/luacore/
                        """, StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            LuaCoreConstants.LOG.error("Failed to create LuaCore directories under {}", root, e);
        }
    }
}
