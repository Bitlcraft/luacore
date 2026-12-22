package com.luacore.runtime.script;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Debounced background file watcher for automatic hot-reload when editing .lua files.
 */
public final class ScriptFileWatcher implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(ScriptFileWatcher.class);

    private final Path rootDir;
    private final long debounceMs;
    private final Consumer<Path> onChangeCallback;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final Map<WatchKey, Path> keys = new HashMap<>();

    private WatchService watchService;
    private Thread watchThread;
    private ScheduledExecutorService debounceExecutor;
    private ScheduledFuture<?> pendingTrigger;

    public ScriptFileWatcher(Path rootDir, long debounceMs, Consumer<Path> onChangeCallback) {
        this.rootDir = rootDir.toAbsolutePath().normalize();
        this.debounceMs = Math.max(100L, debounceMs);
        this.onChangeCallback = onChangeCallback;
    }

    public void start() throws IOException {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        Files.createDirectories(rootDir);
        this.watchService = FileSystems.getDefault().newWatchService();
        registerTree(rootDir);

        this.debounceExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "LuaCore-FileWatcher-Debounce");
            t.setDaemon(true);
            return t;
        });

        this.watchThread = new Thread(this::pollLoop, "LuaCore-FileWatcher");
        this.watchThread.setDaemon(true);
        this.watchThread.start();
    }

    private void registerTree(Path start) throws IOException {
        Files.walkFileTree(start, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                WatchKey key = dir.register(
                        watchService,
                        StandardWatchEventKinds.ENTRY_CREATE,
                        StandardWatchEventKinds.ENTRY_MODIFY,
                        StandardWatchEventKinds.ENTRY_DELETE
                );
                keys.put(key, dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private void pollLoop() {
        while (running.get()) {
            WatchKey key;
            try {
                key = watchService.take();
            } catch (InterruptedException | ClosedWatchServiceException e) {
                break;
            }

            Path dir = keys.get(key);
            if (dir == null) {
                key.reset();
                continue;
            }

            Path changedLuaOrAsset = null;
            for (WatchEvent<?> event : key.pollEvents()) {
                WatchEvent.Kind<?> kind = event.kind();
                if (kind == StandardWatchEventKinds.OVERFLOW) {
                    continue;
                }
                @SuppressWarnings("unchecked")
                Path name = ((WatchEvent<Path>) event).context();
                Path child = dir.resolve(name);

                if (kind == StandardWatchEventKinds.ENTRY_CREATE && Files.isDirectory(child)) {
                    try {
                        registerTree(child);
                    } catch (IOException ex) {
                        LOG.warn("Failed to watch new directory {}", child, ex);
                    }
                }

                String lower = name.toString().toLowerCase(Locale.ROOT);
                if (lower.endsWith(".lua") || lower.endsWith(".json") || lower.endsWith(".png")) {
                    changedLuaOrAsset = child;
                }
            }

            if (!key.reset()) {
                keys.remove(key);
            }

            if (changedLuaOrAsset != null) {
                scheduleTrigger(changedLuaOrAsset);
            }
        }
    }

    private synchronized void scheduleTrigger(Path changedPath) {
        if (pendingTrigger != null) {
            pendingTrigger.cancel(false);
        }
        pendingTrigger = debounceExecutor.schedule(() -> {
            try {
                onChangeCallback.accept(changedPath);
            } catch (Throwable t) {
                LOG.error("Error running auto-reload callback for {}", changedPath, t);
            }
        }, debounceMs, TimeUnit.MILLISECONDS);
    }

    @Override
    public void close() {
        if (!running.compareAndSet(true, false)) {
            return;
        }
        if (watchService != null) {
            try {
                watchService.close();
            } catch (IOException ignored) {
            }
        }
        if (debounceExecutor != null) {
            debounceExecutor.shutdownNow();
        }
        if (watchThread != null) {
            watchThread.interrupt();
        }
    }
}
