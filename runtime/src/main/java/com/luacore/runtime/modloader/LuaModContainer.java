package com.luacore.runtime.modloader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Runtime container representing a single discovered LuaCore Mod:
 *   - Unpacked folder inside `luacore/mods/<mod>/`
 *   - Packaged `.luamod` or `.zip` archive inside `luacore/mods/<mod>.luamod`
 *   - Or the implicit legacy root workspace `__workspace__` (`./luacore/`)
 *
 * Provides transparent file reading, deterministic SHA-256 content hashing,
 * `.luamod` packaging for export & LAN streaming, and live status/content tracking.
 */
public final class LuaModContainer {

    public enum Status {
        DISABLED("luacore.status.disabled", "Выключен", "Disabled", 0xFF909090),
        ENABLED_NATIVE("luacore.status.enabled_native", "Включён • Native", "Enabled • Native", 0xFF55FF55),
        ENABLED_DYNAMIC("luacore.status.enabled_dynamic", "Включён • Dynamic (перезапуск)", "Enabled • Dynamic (restart for Native)", 0xFFFFCC44),
        ENABLED_SCRIPT_ONLY("luacore.status.enabled_script_only", "Включён • Активен", "Enabled • Active", 0xFF55FFFF),
        MISSING_DEPENDENCY("luacore.status.missing_dependency", "Нет зависимости", "Missing Dependency", 0xFFFF5555),
        CONFLICT("luacore.status.conflict", "Конфликт модов", "Mod Conflict", 0xFFFF5555),
        ERROR("luacore.status.error", "Ошибка загрузки", "Load Error", 0xFFFF4444),
        ISOLATED_REMOTE("luacore.status.isolated_remote", "Изолирован в этом мире", "Isolated in Host World", 0xFFAAAAAA);

        private final String translationKey;
        private final String ruLabel;
        private final String enLabel;
        private final int color;

        Status(String translationKey, String ruLabel, String enLabel, int color) {
            this.translationKey = translationKey;
            this.ruLabel = ruLabel;
            this.enLabel = enLabel;
            this.color = color;
        }

        public String translationKey() { return translationKey; }
        public String ruLabel() { return ruLabel; }
        public String enLabel() { return enLabel; }
        public int color() { return color; }
    }

    private final LuaModManifest manifest;
    private final Path sourcePath;
    private final boolean archive;
    private final boolean legacyWorkspace;
    private final String sha256;
    private final long sizeBytes;
    private final boolean downloadedFromServer;
    private final String archiveRootPrefix; // handles zips where files sit inside a single top folder

    private volatile Status status = Status.DISABLED;
    private volatile boolean enabled = true;
    private volatile boolean loadedAtBoot = false;
    private volatile boolean usesJavaBridge = false;

    private final List<String> missingDependencies = new CopyOnWriteArrayList<>();
    private final List<String> conflictReasons = new CopyOnWriteArrayList<>();
    private final List<String> loadErrors = new CopyOnWriteArrayList<>();
    private final List<String> contentSummary = new CopyOnWriteArrayList<>();
    private final Set<String> registeredContentIds = Collections.synchronizedSet(new LinkedHashSet<>());

    public LuaModContainer(
            LuaModManifest manifest,
            Path sourcePath,
            boolean archive,
            boolean legacyWorkspace,
            String sha256,
            long sizeBytes,
            boolean downloadedFromServer,
            String archiveRootPrefix
    ) {
        this.manifest = manifest;
        this.sourcePath = sourcePath;
        this.archive = archive;
        this.legacyWorkspace = legacyWorkspace;
        this.sha256 = sha256;
        this.sizeBytes = sizeBytes;
        this.downloadedFromServer = downloadedFromServer;
        this.archiveRootPrefix = archiveRootPrefix == null ? "" : archiveRootPrefix;
    }

    public LuaModManifest manifest() { return manifest; }
    public String id() { return manifest.id(); }
    public String name() { return manifest.name(); }
    public String version() { return manifest.version(); }
    public Path sourcePath() { return sourcePath; }
    public boolean isArchive() { return archive; }
    public boolean isLegacyWorkspace() { return legacyWorkspace; }
    public String sha256() { return sha256; }
    public String shortHash() { return sha256.length() >= 6 ? sha256.substring(0, 6) : sha256; }
    public long sizeBytes() { return sizeBytes; }
    public boolean isDownloadedFromServer() { return downloadedFromServer; }

    /**
     * Stable unique key distinguishing two versions or two different mods sharing the same mod ID.
     */
    public String uniqueKey() {
        return legacyWorkspace ? "__workspace__" : (manifest.id() + "#" + shortHash());
    }

    public Status status() { return status; }
    public void setStatus(Status status) { this.status = status; }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public boolean isLoadedAtBoot() { return loadedAtBoot; }
    public void setLoadedAtBoot(boolean loadedAtBoot) { this.loadedAtBoot = loadedAtBoot; }

    public boolean usesJavaBridge() { return usesJavaBridge; }
    public void markUsesJavaBridge() { this.usesJavaBridge = true; }

    public List<String> missingDependencies() { return Collections.unmodifiableList(missingDependencies); }
    public List<String> conflictReasons() { return Collections.unmodifiableList(conflictReasons); }
    public List<String> loadErrors() { return Collections.unmodifiableList(loadErrors); }
    public List<String> contentSummary() { return Collections.unmodifiableList(contentSummary); }
    public Set<String> registeredContentIds() { return Collections.unmodifiableSet(registeredContentIds); }

    public void clearDiagnostics() {
        missingDependencies.clear();
        conflictReasons.clear();
        loadErrors.clear();
    }

    public void clearRegisteredContent() {
        contentSummary.clear();
        registeredContentIds.clear();
    }

    public void addMissingDependency(String msg) { missingDependencies.add(msg); }
    public void addConflictReason(String msg) { conflictReasons.add(msg); }
    public void addLoadError(String msg) { loadErrors.add(msg); }

    public void recordRegisteredContent(String kind, String contentId) {
        if (contentId == null || contentId.isBlank()) return;
        registeredContentIds.add(kind + ":" + contentId);
        contentSummary.add("[" + kind + "] " + contentId);
    }

    public boolean hasContentDefinitions() {
        for (String id : registeredContentIds) {
            if (id.startsWith("item:") || id.startsWith("block:") || id.startsWith("entity:")
                    || id.startsWith("fluid:") || id.startsWith("effect:")) {
                return true;
            }
        }
        return false;
    }

    public boolean hasIntentionalDynamicContent() {
        for (String id : registeredContentIds) {
            if (id.startsWith("dynamic_item:") || id.startsWith("dynamic_block:") || id.startsWith("dynamic_entity:")) {
                return true;
            }
        }
        return false;
    }

    public boolean isRunnable() {
        return status == Status.ENABLED_NATIVE
                || status == Status.ENABLED_DYNAMIC
                || status == Status.ENABLED_SCRIPT_ONLY;
    }

    /**
     * Reads a relative file inside this mod (e.g. `icon.png`, `assets/my_mod/textures/a.png`, `content/kit.lua`).
     */
    public Optional<byte[]> readFileBytes(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) return Optional.empty();
        String norm = normalizeRel(relativePath);
        if (archive) {
            try (ZipFile zf = new ZipFile(sourcePath.toFile())) {
                ZipEntry ze = zf.getEntry(archiveRootPrefix + norm);
                if (ze == null || ze.isDirectory()) return Optional.empty();
                try (InputStream is = zf.getInputStream(ze)) {
                    return Optional.of(is.readAllBytes());
                }
            } catch (IOException e) {
                return Optional.empty();
            }
        } else {
            Path f = sourcePath.resolve(norm).normalize();
            if (!f.startsWith(sourcePath) || !Files.isRegularFile(f)) return Optional.empty();
            try {
                return Optional.of(Files.readAllBytes(f));
            } catch (IOException e) {
                return Optional.empty();
            }
        }
    }

    public Optional<String> readFileString(String relativePath) {
        return readFileBytes(relativePath).map(b -> new String(b, StandardCharsets.UTF_8));
    }

    /**
     * Lists all relative file paths under `subDir` (e.g. `content`, `server_scripts`, `assets`, `data`, `lib`),
     * returned sorted deterministically with forward slashes relative to the mod root.
     */
    public List<String> listFilesUnder(String subDir) {
        String prefix = normalizeRel(subDir);
        if (!prefix.isEmpty() && !prefix.endsWith("/")) prefix = prefix + "/";
        List<String> out = new ArrayList<>();

        if (archive) {
            String fullPrefix = archiveRootPrefix + prefix;
            try (ZipFile zf = new ZipFile(sourcePath.toFile())) {
                Enumeration<? extends ZipEntry> entries = zf.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry ze = entries.nextElement();
                    if (ze.isDirectory()) continue;
                    String name = ze.getName().replace('\\', '/');
                    if (name.startsWith(fullPrefix)) {
                        out.add(name.substring(archiveRootPrefix.length()));
                    }
                }
            } catch (IOException ignored) {
            }
        } else {
            Path targetDir = prefix.isEmpty() ? sourcePath : sourcePath.resolve(prefix);
            if (Files.isDirectory(targetDir)) {
                try (Stream<Path> walk = Files.walk(targetDir)) {
                    walk.filter(Files::isRegularFile).forEach(p -> {
                        String rel = sourcePath.relativize(p).toString().replace('\\', '/');
                        // Never walk into luacore/mods/ when scanning legacy workspace
                        if (legacyWorkspace && (rel.startsWith("mods/") || rel.startsWith("exported/") || rel.startsWith("logs/") || rel.startsWith("local/"))) {
                            return;
                        }
                        out.add(rel);
                    });
                } catch (IOException ignored) {
                }
            }
        }
        Collections.sort(out);
        return out;
    }

    /**
     * Collects every file inside this mod as a deterministic sorted map (relativePath -> bytes).
     */
    public Map<String, byte[]> readAllFiles() {
        Map<String, byte[]> files = new TreeMap<>();
        if (archive) {
            try (ZipFile zf = new ZipFile(sourcePath.toFile())) {
                Enumeration<? extends ZipEntry> entries = zf.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry ze = entries.nextElement();
                    if (ze.isDirectory()) continue;
                    String name = ze.getName().replace('\\', '/');
                    if (!archiveRootPrefix.isEmpty()) {
                        if (!name.startsWith(archiveRootPrefix)) continue;
                        name = name.substring(archiveRootPrefix.length());
                    }
                    if (name.isEmpty()) continue;
                    try (InputStream is = zf.getInputStream(ze)) {
                        files.put(name, is.readAllBytes());
                    }
                }
            } catch (IOException ignored) {
            }
        } else {
            for (String rel : listFilesUnder("")) {
                readFileBytes(rel).ifPresent(b -> files.put(rel, b));
            }
        }
        return files;
    }

    /**
     * Packages this mod cleanly into a deterministic `.luamod` (ZIP) byte array
     * suitable for one-click export or LAN/Server distribution!
     */
    public byte[] exportToLuamodBytes() throws IOException {
        Map<String, byte[]> all = readAllFiles();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            for (Map.Entry<String, byte[]> e : all.entrySet()) {
                ZipEntry ze = new ZipEntry(e.getKey());
                ze.setTime(0L);
                zos.putNextEntry(ze);
                zos.write(e.getValue());
                zos.closeEntry();
            }
        }
        return baos.toByteArray();
    }

    public static String computeFilesSha256(Map<String, byte[]> sortedFiles) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (Map.Entry<String, byte[]> e : sortedFiles.entrySet()) {
                // Ignore hidden server-origin marker when hashing mod content so host and client hashes ALWAYS match!
                if (".luacore_remote_origin".equals(e.getKey())) continue;
                md.update(e.getKey().getBytes(StandardCharsets.UTF_8));
                md.update((byte) 0);
                md.update(e.getValue());
                md.update((byte) 0);
            }
            byte[] dig = md.digest();
            StringBuilder sb = new StringBuilder(dig.length * 2);
            for (byte b : dig) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(sortedFiles.keySet().hashCode());
        }
    }

    private static String normalizeRel(String rel) {
        String s = rel.replace('\\', '/');
        while (s.startsWith("/")) s = s.substring(1);
        return s;
    }
}
