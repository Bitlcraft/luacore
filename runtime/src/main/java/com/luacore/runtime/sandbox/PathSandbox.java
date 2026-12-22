package com.luacore.runtime.sandbox;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Confines script file I/O strictly to explicitly permitted roots (luacore/config and current world dir).
 * Defends against `..` directory traversal and symlink escapes.
 */
public final class PathSandbox {
    private final List<Path> allowedRoots = new ArrayList<>();

    public PathSandbox(Path... roots) {
        for (Path root : roots) {
            addAllowedRoot(root);
        }
    }

    public synchronized void addAllowedRoot(Path root) {
        if (root != null) {
            allowedRoots.add(root.toAbsolutePath().normalize());
        }
    }

    public synchronized void clearRoots() {
        allowedRoots.clear();
    }

    public synchronized Path resolveAllowed(Path root, String relativePath) throws SecurityException {
        if (relativePath == null || relativePath.isBlank()) {
            throw new SecurityException("Empty path is not allowed");
        }
        Path normalizedRoot = root.toAbsolutePath().normalize();
        if (!isUnderAnyAllowedRoot(normalizedRoot)) {
            throw new SecurityException("Root directory is outside LuaCore sandbox: " + normalizedRoot);
        }

        Path candidate = normalizedRoot.resolve(relativePath).toAbsolutePath().normalize();
        if (!candidate.startsWith(normalizedRoot)) {
            throw new SecurityException("Path traversal blocked by LuaCore sandbox: " + relativePath);
        }

        // If target or nearest existing parent exists, verify real path to defeat symlink escapes
        Path probe = candidate;
        while (probe != null && !Files.exists(probe)) {
            probe = probe.getParent();
        }
        if (probe != null && Files.exists(normalizedRoot)) {
            try {
                Path realRoot = normalizedRoot.toRealPath();
                Path realProbe = probe.toRealPath();
                if (!realProbe.startsWith(realRoot)) {
                    throw new SecurityException("Symlink escape blocked by LuaCore sandbox: " + relativePath);
                }
            } catch (IOException e) {
                throw new SecurityException("Unable to verify sandbox path: " + relativePath, e);
            }
        }
        return candidate;
    }

    private boolean isUnderAnyAllowedRoot(Path normalizedPath) {
        for (Path root : allowedRoots) {
            if (normalizedPath.startsWith(root)) {
                return true;
            }
        }
        return false;
    }
}
