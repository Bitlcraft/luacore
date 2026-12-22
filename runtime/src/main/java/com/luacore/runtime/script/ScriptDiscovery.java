package com.luacore.runtime.script;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Discovers Lua scripts deterministically across operating systems.
 *
 * Ordering guarantees (solving KubeJS's pre-7.2 Linux vs Windows drift):
 *   1. Higher --@priority loads first
 *   2. Case-insensitive alphabetical path order (normalized with '/')
 *   3. Exact case tie-breaker
 */
public final class ScriptDiscovery {
    private static final Comparator<DiscoveredScript> DETERMINISTIC_ORDER = Comparator
            .comparingInt((DiscoveredScript s) -> s.header().priority()).reversed()
            .thenComparing(s -> s.relativePath().toLowerCase(Locale.ROOT))
            .thenComparing(DiscoveredScript::relativePath);

    private ScriptDiscovery() {}

    public static List<DiscoveredScript> discover(
            Path rootDir,
            ScriptSide side,
            String activePackMode,
            Predicate<String> isModLoaded
    ) throws IOException {
        Path sideDir = rootDir.resolve(side.folderName());
        if (!Files.isDirectory(sideDir)) {
            return List.of();
        }

        String normalizedPackMode = activePackMode == null ? "default" : activePackMode.toLowerCase(Locale.ROOT);
        List<DiscoveredScript> found = new ArrayList<>();

        try (Stream<Path> walk = Files.walk(sideDir)) {
            List<Path> luaFiles = walk
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".lua"))
                    .toList();

            for (Path file : luaFiles) {
                String rel = sideDir.relativize(file).toString().replace('\\', '/');
                String source = Files.readString(file, StandardCharsets.UTF_8);
                ScriptHeader header = ScriptHeaderParser.parse(source);

                if (header.ignored()) {
                    continue;
                }
                if (!header.matchesPackMode(normalizedPackMode)) {
                    continue;
                }
                boolean allModsPresent = true;
                for (String modId : header.requiredMods()) {
                    if (!isModLoaded.test(modId)) {
                        allModsPresent = false;
                        break;
                    }
                }
                if (!allModsPresent) {
                    continue;
                }

                found.add(new DiscoveredScript(file.toAbsolutePath().normalize(), rel, side, header, source));
            }
        }

        found.sort(DETERMINISTIC_ORDER);
        return found;
    }
}
