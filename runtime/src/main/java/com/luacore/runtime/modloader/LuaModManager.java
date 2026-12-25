package com.luacore.runtime.modloader;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.luacore.runtime.script.DiscoveredScript;
import com.luacore.runtime.script.ScriptHeader;
import com.luacore.runtime.script.ScriptHeaderParser;
import com.luacore.runtime.script.ScriptSide;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * Core LuaCore Modloader Engine:
 *  - Discovers unpacked folders and `.luamod` / `.zip` archives inside `luacore/mods/`
 *  - Parses canonical `luacore.mod.lua` (with `luacore.mod.json` fallback)
 *  - Computes deterministic SHA-256 hashes per mod
 *  - Resolves dependencies (both Java mods and other LuaCore mods) + conflicts + topological load order
 *  - Manages Enable/Disable state (`luacore/config/enabled_mods.json`) and Per-Mod Configs (`luacore/config/mods/<id>.json`)
 *  - Supports Per-World Mod Scoping (`worldModOverride`) and Foreign Host/LAN Mod Isolation (`remoteHostAllowlist`)
 *  - Installs LAN-downloaded `.luamod` archives safely into `luacore/mods/` with `_XXXXXX` collision suffix when hashes differ
 */
public final class LuaModManager {
    private static final Logger LOG = LoggerFactory.getLogger(LuaModManager.class);
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String SUFFIX_ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private static final SecureRandom RNG = new SecureRandom();

    public record ModScript(LuaModContainer mod, DiscoveredScript script) {}

    public record InstallResult(LuaModContainer container, Path savedPath, boolean alreadyExisted, boolean renamedForCollision) {}

    private final Path workspaceRoot;
    private final Path modsDir;
    private final Path configDir;
    private final Path enabledStateFile;
    private final Path remoteOriginIndexFile;

    private final List<LuaModContainer> discoveredMods = new ArrayList<>();
    private final Map<String, LuaModContainer> byUniqueKey = new LinkedHashMap<>();
    private final Map<String, Boolean> enabledOverrides = new LinkedHashMap<>();
    private final Set<String> remoteOriginFiles = new LinkedHashSet<>();
    private final Map<String, Map<String, Object>> modConfigs = new ConcurrentHashMap<>();

    // Optional per-world override (uniqueKey OR modId -> enabled)
    private volatile Set<String> worldActiveKeys = null;
    // Optional remote host allowlist (modId -> required sha256) when connected to a foreign LAN/server
    private volatile Map<String, String> remoteHostAllowlist = null;

    private volatile boolean includeLegacyWorkspace = true;
    private volatile boolean includeModsFolder = true;
    private volatile boolean enforceDependencies = true;
    private volatile boolean clientSide = true;
    private volatile String activeModContextId = "__workspace__";
    private volatile LuaModContainer activeModContext = null;

    public LuaModManager(Path workspaceRoot) {
        this.workspaceRoot = workspaceRoot.toAbsolutePath().normalize();
        this.modsDir = this.workspaceRoot.resolve("mods");
        this.configDir = this.workspaceRoot.resolve("config");
        this.enabledStateFile = this.configDir.resolve("enabled_mods.json");
        this.remoteOriginIndexFile = this.configDir.resolve("remote_downloaded_mods.json");
    }

    public Path modsDir() { return modsDir; }
    public Path workspaceRoot() { return workspaceRoot; }

    public void configure(boolean includeLegacyWorkspace, boolean includeModsFolder, boolean enforceDependencies, boolean clientSide) {
        this.includeLegacyWorkspace = includeLegacyWorkspace;
        this.includeModsFolder = includeModsFolder;
        this.enforceDependencies = enforceDependencies;
        this.clientSide = clientSide;
    }

    public String activeModContextId() { return activeModContextId; }
    public LuaModContainer activeModContext() { return activeModContext; }

    public void setActiveModContext(LuaModContainer mod) {
        this.activeModContext = mod;
        this.activeModContextId = mod != null ? mod.id() : "__workspace__";
    }

    public synchronized void discoverAndResolve(
            Predicate<String> isJavaModLoaded,
            Function<String, String> javaModVersion
    ) {
        ensureDirectories();
        loadEnabledState();
        loadRemoteOriginIndex();

        // Remember which mods were booted natively so we can preserve Status.ENABLED_NATIVE across hot-reloads
        Map<String, Boolean> prevBooted = new HashMap<>();
        for (LuaModContainer c : discoveredMods) {
            prevBooted.put(c.uniqueKey(), c.isLoadedAtBoot());
        }

        discoveredMods.clear();
        byUniqueKey.clear();

        if (includeLegacyWorkspace && hasAnyLegacyWorkspaceFiles()) {
            LuaModContainer legacy = buildLegacyContainer();
            if (prevBooted.getOrDefault(legacy.uniqueKey(), false)) legacy.setLoadedAtBoot(true);
            discoveredMods.add(legacy);
            byUniqueKey.put(legacy.uniqueKey(), legacy);
        }

        if (includeModsFolder && Files.isDirectory(modsDir)) {
            List<Path> entries = new ArrayList<>();
            try (Stream<Path> s = Files.list(modsDir)) {
                s.sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)))
                        .forEach(entries::add);
            } catch (IOException e) {
                LOG.warn("[LuaModManager] Failed listing {}: {}", modsDir, e.getMessage());
            }

            for (Path entry : entries) {
                Optional<LuaModContainer> loaded = Optional.empty();
                if (Files.isDirectory(entry)) {
                    loaded = inspectFolderMod(entry);
                } else if (Files.isRegularFile(entry)) {
                    String lower = entry.getFileName().toString().toLowerCase(Locale.ROOT);
                    if (lower.endsWith(".luamod") || lower.endsWith(".zip")) {
                        loaded = inspectArchiveMod(entry);
                    }
                }
                loaded.ifPresent(container -> {
                    if (prevBooted.getOrDefault(container.uniqueKey(), false)) {
                        container.setLoadedAtBoot(true);
                    }
                    // Guard against identical uniqueKey (exact duplicate copy)
                    if (!byUniqueKey.containsKey(container.uniqueKey())) {
                        discoveredMods.add(container);
                        byUniqueKey.put(container.uniqueKey(), container);
                    }
                });
            }
        }

        // Assign default enabled state: if multiple mods share the same ID (different hashes),
        // only auto-enable the first non-remote one unless user explicitly configured enabled_mods.json.
        Set<String> autoEnabledIds = new HashSet<>();
        for (LuaModContainer c : discoveredMods) {
            Boolean explicit = enabledOverrides.get(c.uniqueKey());
            if (explicit == null && !c.isLegacyWorkspace()) {
                explicit = enabledOverrides.get(c.id());
            }
            if (explicit != null) {
                c.setEnabled(explicit);
            } else {
                boolean defaultOn = !autoEnabledIds.contains(c.id()) && !c.isDownloadedFromServer();
                if (defaultOn) autoEnabledIds.add(c.id());
                c.setEnabled(defaultOn);
            }
            loadPerModConfig(c);
        }

        resolveStatusesAndOrder(isJavaModLoaded, javaModVersion);
    }

    public synchronized void resolveStatusesAndOrder(
            Predicate<String> isJavaModLoaded,
            Function<String, String> javaModVersion
    ) {
        Map<String, String> remoteAllow = this.remoteHostAllowlist;
        Set<String> worldKeys = this.worldActiveKeys;

        // 1. Determine candidate active set for current session (Remote Host Isolation > Per-World Override > Global Enabled)
        Map<String, LuaModContainer> activeById = new LinkedHashMap<>();
        List<LuaModContainer> candidates = new ArrayList<>();

        for (LuaModContainer c : discoveredMods) {
            c.clearDiagnostics();
            if (remoteAllow != null) {
                String expectedSha = remoteAllow.get(c.id());
                if (expectedSha != null && expectedSha.equalsIgnoreCase(c.sha256())) {
                    candidates.add(c);
                    activeById.put(c.id(), c);
                } else {
                    c.setStatus(LuaModContainer.Status.ISOLATED_REMOTE);
                }
            } else if (worldKeys != null) {
                boolean selected = worldKeys.contains(c.uniqueKey()) || worldKeys.contains(c.id());
                if (selected) {
                    candidates.add(c);
                    activeById.putIfAbsent(c.id(), c);
                } else {
                    c.setStatus(LuaModContainer.Status.DISABLED);
                }
            } else {
                if (c.isEnabled()) {
                    // Check duplicate ID among globally enabled mods
                    if (activeById.containsKey(c.id())) {
                        LuaModContainer other = activeById.get(c.id());
                        c.addConflictReason("Duplicate mod ID '" + c.id() + "' already active (" + other.version() + " #" + other.shortHash() + ")");
                        c.setStatus(LuaModContainer.Status.CONFLICT);
                    } else {
                        candidates.add(c);
                        activeById.put(c.id(), c);
                    }
                } else {
                    c.setStatus(LuaModContainer.Status.DISABLED);
                }
            }
        }

        // 2. Iteratively validate dependencies & conflicts until fixed-point (if A depends on B and B is blocked, A is also blocked)
        Set<LuaModContainer> validSet = new LinkedHashSet<>(candidates);
        if (enforceDependencies) {
            boolean changed = true;
            while (changed) {
                changed = false;
                for (LuaModContainer c : new ArrayList<>(validSet)) {
                    c.clearDiagnostics();
                    boolean failed = false;

                    // Check environment
                    String env = c.manifest().environment();
                    if ("client".equals(env) && !clientSide) {
                        validSet.remove(c);
                        c.setStatus(LuaModContainer.Status.DISABLED);
                        continue;
                    }

                    // Check conflicts
                    for (String conflictId : c.manifest().conflicts()) {
                        String norm = conflictId.toLowerCase(Locale.ROOT);
                        if (isJavaModLoaded.test(norm) || isModInSet(validSet, norm)) {
                            c.addConflictReason("Incompatible with active mod '" + norm + "'");
                            c.setStatus(LuaModContainer.Status.CONFLICT);
                            failed = true;
                        }
                    }

                    // Check required dependencies
                    for (LuaModManifest.DependencySpec dep : c.manifest().dependencies()) {
                        if (dep.optional()) continue;
                        String depId = dep.modId();
                        if ("luacore".equals(depId) || "minecraft".equals(depId)) continue;

                        boolean foundJava = isJavaModLoaded.test(depId);
                        LuaModContainer foundLua = findModInSet(validSet, depId);

                        if (foundJava) {
                            String ver = javaModVersion.apply(depId);
                            if (!SemverMatcher.matches(ver, dep.versionRange())) {
                                c.addMissingDependency(depId + " (" + dep.versionRange() + ") — installed " + ver);
                                failed = true;
                            }
                        } else if (foundLua != null) {
                            if (!SemverMatcher.matches(foundLua.version(), dep.versionRange())) {
                                c.addMissingDependency(depId + " (" + dep.versionRange() + ") — installed " + foundLua.version());
                                failed = true;
                            }
                        } else {
                            // Check if it exists locally but is disabled or blocked
                            LuaModContainer disabledLua = findAnyById(depId);
                            if (disabledLua != null && !disabledLua.isEnabled()) {
                                c.addMissingDependency(depId + " (" + dep.versionRange() + ") — LuaCore mod is DISABLED");
                            } else if (disabledLua != null) {
                                c.addMissingDependency(depId + " (" + dep.versionRange() + ") — LuaCore mod failed/blocked");
                            } else {
                                c.addMissingDependency(depId + " (" + dep.versionRange() + ") — NOT INSTALLED");
                            }
                            failed = true;
                        }
                    }

                    if (failed) {
                        if (c.status() != LuaModContainer.Status.CONFLICT) {
                            c.setStatus(LuaModContainer.Status.MISSING_DEPENDENCY);
                        }
                        validSet.remove(c);
                        changed = true;
                    }
                }
            }
        }

        // 3. Assign active status for every valid mod
        for (LuaModContainer c : validSet) {
            if (!c.loadErrors().isEmpty()) {
                c.setStatus(LuaModContainer.Status.ERROR);
            } else if (c.isLoadedAtBoot()) {
                c.setStatus(c.hasContentDefinitions()
                        ? LuaModContainer.Status.ENABLED_NATIVE
                        : LuaModContainer.Status.ENABLED_SCRIPT_ONLY);
            } else {
                c.setStatus(c.hasContentDefinitions() || c.manifest().preferNative()
                        ? LuaModContainer.Status.ENABLED_DYNAMIC
                        : LuaModContainer.Status.ENABLED_SCRIPT_ONLY);
            }
        }

        // 4. Topologically sort discoveredMods so active dependencies always precede their addons
        List<LuaModContainer> sortedActive = topologicalSort(new ArrayList<>(validSet));
        List<LuaModContainer> inactive = new ArrayList<>();
        for (LuaModContainer c : discoveredMods) {
            if (!validSet.contains(c)) inactive.add(c);
        }
        discoveredMods.clear();
        discoveredMods.addAll(sortedActive);
        discoveredMods.addAll(inactive);
    }

    public synchronized void markBootCompleted(Set<String> nativeBootContentIds) {
        for (LuaModContainer c : discoveredMods) {
            if (c.isRunnable()) {
                c.setLoadedAtBoot(true);
                refreshContainerRuntimeStatus(c, nativeBootContentIds);
            }
        }
    }

    public synchronized void refreshRuntimeStatuses(Set<String> nativeBootContentIds) {
        for (LuaModContainer c : discoveredMods) {
            if (c.isRunnable() || c.status() == LuaModContainer.Status.ERROR) {
                refreshContainerRuntimeStatus(c, nativeBootContentIds);
            }
        }
    }

    private void refreshContainerRuntimeStatus(LuaModContainer c, Set<String> nativeBootContentIds) {
        if (!c.loadErrors().isEmpty()) {
            c.setStatus(LuaModContainer.Status.ERROR);
            return;
        }
        if (!c.hasContentDefinitions()) {
            c.setStatus(LuaModContainer.Status.ENABLED_SCRIPT_ONLY);
            return;
        }
        boolean allNative = true;
        for (String tagged : c.registeredContentIds()) {
            int sep = tagged.indexOf(':');
            if (sep <= 0) continue;
            String kind = tagged.substring(0, sep);
            String id = tagged.substring(sep + 1);
            if ("item".equals(kind) || "block".equals(kind) || "entity".equals(kind)) {
                if (!nativeBootContentIds.contains(id)) {
                    allNative = false;
                    break;
                }
            }
        }
        c.setStatus(allNative ? LuaModContainer.Status.ENABLED_NATIVE : LuaModContainer.Status.ENABLED_DYNAMIC);
    }

    public synchronized List<LuaModContainer> allMods() {
        return List.copyOf(discoveredMods);
    }

    public synchronized List<LuaModContainer> activeMods() {
        List<LuaModContainer> out = new ArrayList<>();
        for (LuaModContainer c : discoveredMods) {
            if (c.isRunnable()) out.add(c);
        }
        return out;
    }

    public synchronized List<LuaModContainer> problemMods() {
        List<LuaModContainer> out = new ArrayList<>();
        for (LuaModContainer c : discoveredMods) {
            if (c.status() == LuaModContainer.Status.MISSING_DEPENDENCY
                    || c.status() == LuaModContainer.Status.CONFLICT
                    || c.status() == LuaModContainer.Status.ERROR) {
                out.add(c);
            }
        }
        return out;
    }

    public synchronized Optional<LuaModContainer> findByUniqueKey(String key) {
        return Optional.ofNullable(byUniqueKey.get(key));
    }

    public synchronized Optional<LuaModContainer> findActiveById(String modId) {
        String norm = modId.toLowerCase(Locale.ROOT);
        for (LuaModContainer c : discoveredMods) {
            if (c.isRunnable() && c.id().equals(norm)) return Optional.of(c);
        }
        return Optional.empty();
    }

    public synchronized Optional<LuaModContainer> findByIdAndSha(String modId, String sha256) {
        String norm = modId.toLowerCase(Locale.ROOT);
        for (LuaModContainer c : discoveredMods) {
            if (c.id().equals(norm) && c.sha256().equalsIgnoreCase(sha256)) return Optional.of(c);
        }
        return Optional.empty();
    }

    public synchronized boolean isLuaModActive(String modId) {
        return findActiveById(modId).isPresent();
    }

    public synchronized void setModEnabled(String uniqueKey, boolean enabled) {
        enabledOverrides.put(uniqueKey, enabled);
        LuaModContainer c = byUniqueKey.get(uniqueKey);
        if (c != null) {
            c.setEnabled(enabled);
        }
        saveEnabledState();
    }

    // ── Per-World Mod Scoping & Foreign Host Isolation ───────────────────────

    public synchronized void setWorldModOverride(Collection<String> activeKeys) {
        if (activeKeys == null) {
            this.worldActiveKeys = null;
        } else {
            this.worldActiveKeys = new LinkedHashSet<>(activeKeys);
        }
    }

    public synchronized void clearWorldModOverride() {
        this.worldActiveKeys = null;
    }

    public synchronized boolean hasWorldModOverride() {
        return this.worldActiveKeys != null;
    }

    public synchronized void activateRemoteHostSession(Map<String, String> requiredIdToSha256) {
        this.remoteHostAllowlist = requiredIdToSha256 == null ? null : new LinkedHashMap<>(requiredIdToSha256);
    }

    public synchronized void clearRemoteHostSession() {
        this.remoteHostAllowlist = null;
    }

    public synchronized boolean isRemoteHostSessionActive() {
        return this.remoteHostAllowlist != null;
    }

    /**
     * Installs a `.luamod` archive downloaded from a LAN host or server straight into `luacore/mods/`:
     *  - If a mod with the exact same `id` AND `sha256` already exists -> reuses it (no duplicate).
     *  - If a file/folder with the same base name or same `id` already exists with a DIFFERENT `sha256` ->
     *    appends a random 6-character alphanumeric suffix (e.g. `my_mod_2DC7lf.luamod`) so the player's
     *    existing version is NEVER overwritten!
     */
    public synchronized InstallResult installDownloadedMod(
            String modId,
            String expectedSha256,
            byte[] luamodBytes,
            Predicate<String> isJavaModLoaded,
            Function<String, String> javaModVersion
    ) throws IOException {
        ensureDirectories();
        String safeId = LuaModManifest.sanitizeModId(modId);

        // 1. Check if we already have this exact mod + hash
        Optional<LuaModContainer> existingExact = findByIdAndSha(safeId, expectedSha256);
        if (existingExact.isPresent()) {
            return new InstallResult(existingExact.get(), existingExact.get().sourcePath(), true, false);
        }

        // 2. Check collision by mod ID or base filename
        Path preferred = modsDir.resolve(safeId + ".luamod");
        boolean collision = Files.exists(preferred)
                || Files.exists(modsDir.resolve(safeId + ".zip"))
                || Files.exists(modsDir.resolve(safeId))
                || findAnyById(safeId) != null;

        Path target = preferred;
        boolean renamed = false;
        if (collision) {
            renamed = true;
            do {
                target = modsDir.resolve(safeId + "_" + randomSuffix(6) + ".luamod");
            } while (Files.exists(target));
        }

        Files.write(target, luamodBytes);
        remoteOriginFiles.add(target.getFileName().toString());
        saveRemoteOriginIndex();

        // Rescan so the newly installed mod is immediately visible in LuaModManager & LuaModsScreen
        discoverAndResolve(isJavaModLoaded, javaModVersion);

        final Path normalizedTarget = target.toAbsolutePath().normalize();
        LuaModContainer installed = findByIdAndSha(safeId, expectedSha256)
                .orElseGet(() -> {
                    for (LuaModContainer c : discoveredMods) {
                        if (c.sourcePath().equals(normalizedTarget)) return c;
                    }
                    return null;
                });
        return new InstallResult(installed, target, false, renamed);
    }

    public static String randomSuffix(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(SUFFIX_ALPHABET.charAt(RNG.nextInt(SUFFIX_ALPHABET.length())));
        }
        return sb.toString();
    }

    // ── Script Discovery across Active LuaCore Mods ──────────────────────────

    public synchronized List<ModScript> discoverActiveScripts(
            ScriptSide side,
            String activePackMode,
            Predicate<String> isAnyModLoaded
    ) {
        String normalizedPackMode = activePackMode == null ? "default" : activePackMode.toLowerCase(Locale.ROOT);
        Comparator<DiscoveredScript> scriptOrder = Comparator
                .comparingInt((DiscoveredScript s) -> s.header().priority()).reversed()
                .thenComparing(s -> s.relativePath().toLowerCase(Locale.ROOT))
                .thenComparing(DiscoveredScript::relativePath);

        List<ModScript> all = new ArrayList<>();
        for (LuaModContainer mod : activeMods()) {
            List<DiscoveredScript> perMod = new ArrayList<>();
            String subDir = side.folderName();
            String prefix = subDir + "/";
            for (String relFromMod : mod.listFilesUnder(subDir)) {
                if (!relFromMod.toLowerCase(Locale.ROOT).endsWith(".lua")) continue;
                String relInSide = relFromMod.startsWith(prefix) ? relFromMod.substring(prefix.length()) : relFromMod;
                Optional<String> sourceOpt = mod.readFileString(relFromMod);
                if (sourceOpt.isEmpty()) continue;
                String source = sourceOpt.get();
                ScriptHeader header = ScriptHeaderParser.parse(source);
                if (header.ignored()) continue;
                if (!header.matchesPackMode(normalizedPackMode)) continue;

                boolean allRequiredPresent = true;
                for (String reqMod : header.requiredMods()) {
                    if (!isAnyModLoaded.test(reqMod) && !isLuaModActive(reqMod)) {
                        allRequiredPresent = false;
                        break;
                    }
                }
                if (!allRequiredPresent) continue;

                String displayRel = mod.isLegacyWorkspace() ? relInSide : (mod.id() + "/" + relInSide);
                perMod.add(new DiscoveredScript(
                        mod.sourcePath().resolve(relFromMod),
                        displayRel,
                        side,
                        header,
                        source
                ));
            }
            perMod.sort(scriptOrder);
            for (DiscoveredScript ds : perMod) {
                all.add(new ModScript(mod, ds));
            }
        }
        return all;
    }

    /**
     * Collects `lib/*.lua` modules across all active LuaCore mods so `require("...")` works seamlessly
     * from both unpacked folders and `.luamod`/`.zip` archives!
     */
    public synchronized Map<String, String> collectActiveLibModules() {
        Map<String, String> libs = new LinkedHashMap<>();
        for (LuaModContainer mod : activeMods()) {
            for (String rel : mod.listFilesUnder("lib")) {
                if (!rel.toLowerCase(Locale.ROOT).endsWith(".lua")) continue;
                String key = rel.substring("lib/".length());
                mod.readFileString(rel).ifPresent(src -> libs.put(key, src));
            }
        }
        return libs;
    }

    /**
     * Collects all virtual `assets/` or `data/` files from all active LuaCore mods (in dependency load order).
     */
    public synchronized Map<String, byte[]> collectActivePackFiles(String rootSubDir) {
        Map<String, byte[]> files = new LinkedHashMap<>();
        for (LuaModContainer mod : activeMods()) {
            // Legacy workspace assets/ and data/ are already read directly by VirtualPackManager from disk
            if (mod.isLegacyWorkspace()) continue;
            for (String rel : mod.listFilesUnder(rootSubDir)) {
                mod.readFileBytes(rel).ifPresent(bytes -> files.put(rel, bytes));
            }
        }
        return files;
    }

    // ── Per-Mod Config API ───────────────────────────────────────────────────

    public Map<String, Object> getModConfigMap(String modId) {
        return modConfigs.computeIfAbsent(LuaModManifest.sanitizeModId(modId), k -> new LinkedHashMap<>());
    }

    public Object getModConfigValue(String modId, String key) {
        return getModConfigMap(modId).get(key);
    }

    public void setModConfigValue(String modId, String key, Object value) {
        String id = LuaModManifest.sanitizeModId(modId);
        getModConfigMap(id).put(key, value);
        savePerModConfig(id);
    }

    public void resetModConfig(LuaModContainer mod) {
        Map<String, Object> cfg = getModConfigMap(mod.id());
        cfg.clear();
        for (LuaModManifest.ConfigField field : mod.manifest().configSchema()) {
            cfg.put(field.key(), field.defaultValue());
        }
        savePerModConfig(mod.id());
    }

    private void loadPerModConfig(LuaModContainer mod) {
        Map<String, Object> cfg = getModConfigMap(mod.id());
        for (LuaModManifest.ConfigField field : mod.manifest().configSchema()) {
            cfg.putIfAbsent(field.key(), field.defaultValue());
        }
        Path file = configDir.resolve("mods").resolve(mod.id() + ".json");
        if (Files.isRegularFile(file)) {
            try {
                JsonObject obj = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
                for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
                    JsonElement el = e.getValue();
                    if (el.isJsonPrimitive()) {
                        var p = el.getAsJsonPrimitive();
                        if (p.isBoolean()) cfg.put(e.getKey(), p.getAsBoolean());
                        else if (p.isNumber()) {
                            double d = p.getAsDouble();
                            if (d == Math.rint(d) && d >= Integer.MIN_VALUE && d <= Integer.MAX_VALUE) {
                                cfg.put(e.getKey(), (int) d);
                            } else {
                                cfg.put(e.getKey(), d);
                            }
                        } else {
                            cfg.put(e.getKey(), p.getAsString());
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        } else if (!mod.manifest().configSchema().isEmpty()) {
            savePerModConfig(mod.id());
        }
    }

    public void savePerModConfig(String modId) {
        String id = LuaModManifest.sanitizeModId(modId);
        Path file = configDir.resolve("mods").resolve(id + ".json");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(getModConfigMap(id)), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }

    // ── Mod Inspection Internals ─────────────────────────────────────────────

    private Optional<LuaModContainer> inspectFolderMod(Path folder) {
        String fallbackId = LuaModManifest.sanitizeModId(folder.getFileName().toString());
        LuaModManifest manifest = null;
        String parseError = null;

        Path luaManifest = folder.resolve("luacore.mod.lua");
        Path jsonManifest = folder.resolve("luacore.mod.json");
        try {
            if (Files.isRegularFile(luaManifest)) {
                manifest = LuaModManifest.parseLua(Files.readString(luaManifest, StandardCharsets.UTF_8), fallbackId);
            } else if (Files.isRegularFile(jsonManifest)) {
                manifest = LuaModManifest.parseJson(Files.readString(jsonManifest, StandardCharsets.UTF_8), fallbackId);
            } else if (hasStandardLuaFolders(folder)) {
                manifest = new LuaModManifest(fallbackId, LuaModManifest.prettifyId(fallbackId), "1.0.0",
                        List.of("Unknown"), "Unpackaged LuaCore mod folder (missing luacore.mod.lua).",
                        "", "", List.of(), Map.of(), "", "", "", "both", false,
                        List.of(), List.of(), List.of(), List.of());
            } else {
                return Optional.empty();
            }
        } catch (Exception e) {
            parseError = "Manifest error in " + folder.getFileName() + ": " + e.getMessage();
            manifest = new LuaModManifest(fallbackId, LuaModManifest.prettifyId(fallbackId), "0.0.0",
                    List.of("Unknown"), parseError,
                    "", "", List.of(), Map.of(), "", "", "", "both", false,
                    List.of(), List.of(), List.of(), List.of());
        }

        Map<String, byte[]> files = new TreeMap<>();
        long totalBytes = 0;
        try (Stream<Path> walk = Files.walk(folder)) {
            for (Path p : walk.filter(Files::isRegularFile).sorted().toList()) {
                String rel = folder.relativize(p).toString().replace('\\', '/');
                byte[] b = Files.readAllBytes(p);
                files.put(rel, b);
                totalBytes += b.length;
            }
        } catch (IOException ignored) {
        }

        String sha = LuaModContainer.computeFilesSha256(files);
        boolean remote = remoteOriginFiles.contains(folder.getFileName().toString());
        LuaModContainer container = new LuaModContainer(
                manifest, folder.toAbsolutePath().normalize(), false, false, sha, totalBytes, remote, ""
        );
        if (parseError != null) {
            container.addLoadError(parseError);
        }
        return Optional.of(container);
    }

    private Optional<LuaModContainer> inspectArchiveMod(Path archiveFile) {
        String fileName = archiveFile.getFileName().toString();
        String baseName = fileName.replaceAll("\\.(luamod|zip)$", "");
        String fallbackId = LuaModManifest.sanitizeModId(baseName);

        String rootPrefix = "";
        Map<String, byte[]> files = new TreeMap<>();
        long sizeBytes = 0;
        try {
            sizeBytes = Files.size(archiveFile);
            try (ZipFile zf = new ZipFile(archiveFile.toFile())) {
                List<String> names = new ArrayList<>();
                Enumeration<? extends ZipEntry> en = zf.entries();
                while (en.hasMoreElements()) {
                    ZipEntry ze = en.nextElement();
                    if (!ze.isDirectory()) names.add(ze.getName().replace('\\', '/'));
                }
                rootPrefix = detectArchiveRootPrefix(names);
                en = zf.entries();
                while (en.hasMoreElements()) {
                    ZipEntry ze = en.nextElement();
                    if (ze.isDirectory()) continue;
                    String name = ze.getName().replace('\\', '/');
                    if (!rootPrefix.isEmpty() && name.startsWith(rootPrefix)) {
                        name = name.substring(rootPrefix.length());
                    }
                    if (name.isEmpty()) continue;
                    try (InputStream is = zf.getInputStream(ze)) {
                        files.put(name, is.readAllBytes());
                    }
                }
            }
        } catch (IOException e) {
            LOG.warn("[LuaModManager] Failed reading archive {}: {}", archiveFile, e.getMessage());
            return Optional.empty();
        }

        LuaModManifest manifest;
        String parseError = null;
        try {
            if (files.containsKey("luacore.mod.lua")) {
                manifest = LuaModManifest.parseLua(new String(files.get("luacore.mod.lua"), StandardCharsets.UTF_8), fallbackId);
            } else if (files.containsKey("luacore.mod.json")) {
                manifest = LuaModManifest.parseJson(new String(files.get("luacore.mod.json"), StandardCharsets.UTF_8), fallbackId);
            } else {
                manifest = new LuaModManifest(fallbackId, LuaModManifest.prettifyId(fallbackId), "1.0.0",
                        List.of("Unknown"), "Packaged LuaCore archive (missing luacore.mod.lua).",
                        "", "", List.of(), Map.of(), "", "", "", "both", false,
                        List.of(), List.of(), List.of(), List.of());
            }
        } catch (Exception e) {
            parseError = "Manifest error in " + fileName + ": " + e.getMessage();
            manifest = new LuaModManifest(fallbackId, LuaModManifest.prettifyId(fallbackId), "0.0.0",
                    List.of("Unknown"), parseError,
                    "", "", List.of(), Map.of(), "", "", "", "both", false,
                    List.of(), List.of(), List.of(), List.of());
        }

        String sha = LuaModContainer.computeFilesSha256(files);
        boolean remote = remoteOriginFiles.contains(fileName);
        LuaModContainer container = new LuaModContainer(
                manifest, archiveFile.toAbsolutePath().normalize(), true, false, sha, sizeBytes, remote, rootPrefix
        );
        if (parseError != null) {
            container.addLoadError(parseError);
        }
        return Optional.of(container);
    }

    private static String detectArchiveRootPrefix(List<String> entryNames) {
        for (String name : entryNames) {
            if ("luacore.mod.lua".equals(name) || "luacore.mod.json".equals(name)
                    || name.startsWith("content/") || name.startsWith("server_scripts/") || name.startsWith("client_scripts/")) {
                return "";
            }
        }
        for (String name : entryNames) {
            if (name.endsWith("/luacore.mod.lua")) {
                return name.substring(0, name.length() - "luacore.mod.lua".length());
            }
            if (name.endsWith("/luacore.mod.json")) {
                return name.substring(0, name.length() - "luacore.mod.json".length());
            }
        }
        return "";
    }

    private boolean hasStandardLuaFolders(Path folder) {
        return Files.isDirectory(folder.resolve("content"))
                || Files.isDirectory(folder.resolve("startup_scripts"))
                || Files.isDirectory(folder.resolve("server_scripts"))
                || Files.isDirectory(folder.resolve("client_scripts"))
                || Files.isDirectory(folder.resolve("assets"))
                || Files.isDirectory(folder.resolve("data"));
    }

    private boolean hasAnyLegacyWorkspaceFiles() {
        for (String sub : List.of("content", "startup_scripts", "server_scripts", "client_scripts", "local_scripts")) {
            Path dir = workspaceRoot.resolve(sub);
            if (Files.isDirectory(dir)) {
                try (Stream<Path> walk = Files.walk(dir)) {
                    if (walk.anyMatch(p -> Files.isRegularFile(p) && p.toString().toLowerCase(Locale.ROOT).endsWith(".lua"))) {
                        return true;
                    }
                } catch (IOException ignored) {
                }
            }
        }
        return false;
    }

    private LuaModContainer buildLegacyContainer() {
        Map<String, byte[]> files = new TreeMap<>();
        long size = 0;
        for (String sub : List.of("content", "startup_scripts", "server_scripts", "client_scripts", "lib")) {
            Path dir = workspaceRoot.resolve(sub);
            if (!Files.isDirectory(dir)) continue;
            try (Stream<Path> walk = Files.walk(dir)) {
                for (Path p : walk.filter(Files::isRegularFile).sorted().toList()) {
                    byte[] b = Files.readAllBytes(p);
                    files.put(workspaceRoot.relativize(p).toString().replace('\\', '/'), b);
                    size += b.length;
                }
            } catch (IOException ignored) {
            }
        }
        String sha = LuaModContainer.computeFilesSha256(files);
        return new LuaModContainer(LuaModManifest.legacyWorkspaceManifest(), workspaceRoot, false, true, sha, size, false, "");
    }

    private List<LuaModContainer> topologicalSort(List<LuaModContainer> mods) {
        Map<String, LuaModContainer> byId = new LinkedHashMap<>();
        for (LuaModContainer m : mods) byId.put(m.id(), m);

        List<LuaModContainer> result = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        Set<String> visiting = new HashSet<>();

        for (LuaModContainer m : mods) {
            topoVisit(m, byId, visited, visiting, result);
        }
        return result;
    }

    private void topoVisit(
            LuaModContainer mod,
            Map<String, LuaModContainer> byId,
            Set<String> visited,
            Set<String> visiting,
            List<LuaModContainer> result
    ) {
        if (visited.contains(mod.id()) || visiting.contains(mod.id())) return;
        visiting.add(mod.id());
        for (LuaModManifest.DependencySpec dep : mod.manifest().dependencies()) {
            LuaModContainer target = byId.get(dep.modId());
            if (target != null && target != mod) {
                topoVisit(target, byId, visited, visiting, result);
            }
        }
        visiting.remove(mod.id());
        visited.add(mod.id());
        result.add(mod);
    }

    private static boolean isModInSet(Set<LuaModContainer> set, String id) {
        return findModInSet(set, id) != null;
    }

    private static LuaModContainer findModInSet(Set<LuaModContainer> set, String id) {
        for (LuaModContainer c : set) {
            if (c.id().equals(id)) return c;
        }
        return null;
    }

    private LuaModContainer findAnyById(String id) {
        for (LuaModContainer c : discoveredMods) {
            if (c.id().equals(id)) return c;
        }
        return null;
    }

    private void ensureDirectories() {
        try {
            Files.createDirectories(modsDir);
            Files.createDirectories(configDir.resolve("mods"));
        } catch (IOException ignored) {
        }
    }

    private void loadEnabledState() {
        enabledOverrides.clear();
        if (!Files.isRegularFile(enabledStateFile)) return;
        try {
            JsonObject obj = JsonParser.parseString(Files.readString(enabledStateFile, StandardCharsets.UTF_8)).getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
                if (e.getValue().isJsonPrimitive()) {
                    enabledOverrides.put(e.getKey(), e.getValue().getAsBoolean());
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void saveEnabledState() {
        try {
            Files.createDirectories(enabledStateFile.getParent());
            Files.writeString(enabledStateFile, GSON.toJson(enabledOverrides), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }

    private void loadRemoteOriginIndex() {
        remoteOriginFiles.clear();
        if (!Files.isRegularFile(remoteOriginIndexFile)) return;
        try {
            var arr = JsonParser.parseString(Files.readString(remoteOriginIndexFile, StandardCharsets.UTF_8)).getAsJsonArray();
            for (JsonElement el : arr) {
                if (el.isJsonPrimitive()) remoteOriginFiles.add(el.getAsString());
            }
        } catch (Exception ignored) {
        }
    }

    private void saveRemoteOriginIndex() {
        try {
            Files.createDirectories(remoteOriginIndexFile.getParent());
            Files.writeString(remoteOriginIndexFile, GSON.toJson(remoteOriginFiles), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }
}
