package com.luacore.runtime.modloader;

import java.util.ArrayList;
import java.util.List;

/**
 * Lightweight, fault-tolerant Semver comparator for LuaCore mod dependencies.
 *
 * Supports:
 *   - `*` or empty -> always matches
 *   - `>=1.2.0`, `<=2.0.0`, `>1.0`, `<3.0`, `=1.2.3`, `==1.2.3`, `1.2.3`
 *   - `^1.2.3` (>=1.2.3 and <2.0.0), `~1.2.3` (>=1.2.3 and <1.3.0)
 *   - Compound ranges separated by space or comma (e.g. `>=1.0.0 <2.0.0` or `>=6.0, <7.0`)
 *   - Real Minecraft/NeoForge/Fabric versions such as `21.1.268`, `9.5.1+1.21.1`, `2.0.0-alpha.1`
 */
public final class SemverMatcher {
    private SemverMatcher() {}

    public record Version(int major, int minor, int patch, String prerelease) implements Comparable<Version> {
        @Override
        public int compareTo(Version o) {
            int c = Integer.compare(this.major, o.major);
            if (c != 0) return c;
            c = Integer.compare(this.minor, o.minor);
            if (c != 0) return c;
            c = Integer.compare(this.patch, o.patch);
            if (c != 0) return c;
            // Release (empty prerelease) is higher than prerelease of same x.y.z
            boolean aPre = this.prerelease != null && !this.prerelease.isEmpty();
            boolean bPre = o.prerelease != null && !o.prerelease.isEmpty();
            if (!aPre && !bPre) return 0;
            if (!aPre) return 1;
            if (!bPre) return -1;
            return comparePrerelease(this.prerelease, o.prerelease);
        }

        private static int comparePrerelease(String a, String b) {
            String[] ap = a.split("[.\\-]");
            String[] bp = b.split("[.\\-]");
            int len = Math.max(ap.length, bp.length);
            for (int i = 0; i < len; i++) {
                if (i >= ap.length) return -1;
                if (i >= bp.length) return 1;
                Integer ai = tryParseInt(ap[i]);
                Integer bi = tryParseInt(bp[i]);
                int cmp;
                if (ai != null && bi != null) {
                    cmp = Integer.compare(ai, bi);
                } else {
                    cmp = ap[i].compareToIgnoreCase(bp[i]);
                }
                if (cmp != 0) return cmp;
            }
            return 0;
        }
    }

    public static Version parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return new Version(0, 0, 0, "");
        }
        String s = raw.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1);
        int plusIdx = s.indexOf('+');
        if (plusIdx >= 0) s = s.substring(0, plusIdx);

        String pre = "";
        int dashIdx = s.indexOf('-');
        if (dashIdx >= 0) {
            pre = s.substring(dashIdx + 1).trim();
            s = s.substring(0, dashIdx);
        }

        String[] parts = s.split("\\.");
        int major = parts.length > 0 ? parseLeadingInt(parts[0]) : 0;
        int minor = parts.length > 1 ? parseLeadingInt(parts[1]) : 0;
        int patch = parts.length > 2 ? parseLeadingInt(parts[2]) : 0;
        return new Version(major, minor, patch, pre);
    }

    public static boolean matches(String installedVersion, String constraint) {
        if (constraint == null || constraint.isBlank() || "*".equals(constraint.trim())) {
            return true;
        }
        if (installedVersion == null || installedVersion.isBlank()) {
            return false;
        }
        Version installed = parse(installedVersion);
        // Support OR clauses separated by ||
        String[] orClauses = constraint.split("\\|\\|");
        for (String orClause : orClauses) {
            if (matchesAndClause(installed, orClause.trim())) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesAndClause(Version installed, String clause) {
        if (clause.isEmpty() || "*".equals(clause)) return true;
        // Normalize spaces around operators so ">= 1.0, < 2.0" works smoothly
        String normalized = clause.replace(",", " ").replaceAll("(>=|<=|==|>|<|=|\\^|~)\\s+", "$1");
        List<String> tokens = new ArrayList<>();
        for (String tok : normalized.split("\\s+")) {
            if (!tok.isBlank()) tokens.add(tok.trim());
        }
        for (String tok : tokens) {
            if (!matchesSingleToken(installed, tok)) {
                return false;
            }
        }
        return true;
    }

    private static boolean matchesSingleToken(Version installed, String tok) {
        if (tok.equals("*")) return true;
        if (tok.startsWith(">=")) {
            return installed.compareTo(parse(tok.substring(2))) >= 0;
        }
        if (tok.startsWith("<=")) {
            return installed.compareTo(parse(tok.substring(2))) <= 0;
        }
        if (tok.startsWith(">")) {
            return installed.compareTo(parse(tok.substring(1))) > 0;
        }
        if (tok.startsWith("<")) {
            return installed.compareTo(parse(tok.substring(1))) < 0;
        }
        if (tok.startsWith("==")) {
            return installed.compareTo(parse(tok.substring(2))) == 0;
        }
        if (tok.startsWith("=")) {
            return installed.compareTo(parse(tok.substring(1))) == 0;
        }
        if (tok.startsWith("^")) {
            Version min = parse(tok.substring(1));
            Version upper = min.major() > 0
                    ? new Version(min.major() + 1, 0, 0, "")
                    : new Version(0, min.minor() + 1, 0, "");
            return installed.compareTo(min) >= 0 && installed.compareTo(upper) < 0;
        }
        if (tok.startsWith("~")) {
            Version min = parse(tok.substring(1));
            Version upper = new Version(min.major(), min.minor() + 1, 0, "");
            return installed.compareTo(min) >= 0 && installed.compareTo(upper) < 0;
        }
        return installed.compareTo(parse(tok)) >= 0;
    }

    private static int parseLeadingInt(String s) {
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isDigit(c)) digits.append(c);
            else break;
        }
        if (digits.isEmpty()) return 0;
        try {
            return Integer.parseInt(digits.toString());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static Integer tryParseInt(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
