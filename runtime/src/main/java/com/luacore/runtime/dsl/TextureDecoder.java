package com.luacore.runtime.dsl;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.*;
import java.util.List;

/**
 * Pure-JVM procedural & inline texture decoder for LuaCore!
 *
 * Allows completely self-contained single-file Lua scripts with ZERO external PNG files:
 *  1. Base64 PNG (`texture_base64 = "iVBORw0KGgo..."` or `"data:image/png;base64,..."`)
 *     — automatically normalized to 32-bit RGBA PNG so Minecraft's NativeImage never crashes.
 *  2. Crisp ASCII Pixel Art (`texture_pixels = { palette = { ... }, rows = { ... } }`)
 *     — ideal for both humans and AI-generated LuaCore mods!
 */
public final class TextureDecoder {
    private static final int MAX_TEXTURE_DIM = 1024;

    private TextureDecoder() {}

    /**
     * Decodes a Base64 string (raw or data URI, whitespace/newlines ignored) and normalizes it
     * into a validated 32-bit ARGB/RGBA PNG byte array.
     */
    public static byte[] decodeBase64Png(String rawInput) {
        if (rawInput == null || rawInput.isBlank()) {
            throw new IllegalArgumentException("Base64 texture string cannot be empty");
        }
        String cleaned = rawInput.trim();
        int commaIdx = cleaned.indexOf(',');
        if (cleaned.startsWith("data:") && commaIdx >= 0) {
            cleaned = cleaned.substring(commaIdx + 1);
        }
        // Strip all whitespace/newlines so multi-line Lua [[...]] strings work seamlessly
        cleaned = cleaned.replaceAll("\\s+", "");

        byte[] rawBytes;
        try {
            rawBytes = Base64.getDecoder().decode(cleaned);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid Base64 texture payload: " + e.getMessage(), e);
        }

        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(rawBytes));
            if (src == null) {
                throw new IllegalArgumentException("Decoded Base64 payload is not a valid image (PNG/BMP/GIF/JPEG expected)");
            }
            if (src.getWidth() <= 0 || src.getHeight() <= 0
                    || src.getWidth() > MAX_TEXTURE_DIM || src.getHeight() > MAX_TEXTURE_DIM) {
                throw new IllegalArgumentException("Texture dimensions out of bounds (1.." + MAX_TEXTURE_DIM + "): "
                        + src.getWidth() + "x" + src.getHeight());
            }
            BufferedImage rgba = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = rgba.createGraphics();
            g.drawImage(src, 0, 0, null);
            g.dispose();
            return encodeBufferedImageToPng(rgba);
        } catch (IOException e) {
            throw new IllegalArgumentException("Failed to decode Base64 image: " + e.getMessage(), e);
        }
    }

    /**
     * Renders an ASCII pixel grid with a hex color palette into a crisp 32-bit RGBA PNG!
     *
     * Palette color formats:
     *   - "transparent" / "none" / "" -> 0x00000000
     *   - "#RRGGBB"                   -> opaque 0xFFRRGGBB
     *   - "#AARRGGBB"                 -> full alpha 0xAARRGGBB
     *   - "0xRRGGBB" / "0xAARRGGBB"
     */
    public static byte[] renderPixelArtPng(Map<String, String> palette, List<String> rows) {
        if (rows == null || rows.isEmpty()) {
            throw new IllegalArgumentException("Pixel art 'rows' cannot be empty");
        }
        int height = rows.size();
        int width = rows.stream().mapToInt(String::length).max().orElse(0);
        if (width <= 0 || width > MAX_TEXTURE_DIM || height > MAX_TEXTURE_DIM) {
            throw new IllegalArgumentException("Invalid pixel art dimensions: " + width + "x" + height);
        }

        Map<Character, Integer> resolvedPalette = new HashMap<>();
        resolvedPalette.put('.', 0x00000000);
        resolvedPalette.put(' ', 0x00000000);
        if (palette != null) {
            for (Map.Entry<String, String> entry : palette.entrySet()) {
                if (entry.getKey() != null && !entry.getKey().isEmpty()) {
                    resolvedPalette.put(entry.getKey().charAt(0), parseArgbColor(entry.getValue()));
                }
            }
        }

        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            String row = rows.get(y);
            for (int x = 0; x < width; x++) {
                char ch = x < row.length() ? row.charAt(x) : ' ';
                int argb = resolvedPalette.getOrDefault(ch, 0x00000000);
                img.setRGB(x, y, argb);
            }
        }
        return encodeBufferedImageToPng(img);
    }

    public static String encodePngToBase64(byte[] pngBytes) {
        return Base64.getEncoder().encodeToString(pngBytes);
    }

    /**
     * Generates a clean, crisp tinted pixel-art emblem PNG (e.g. 18x18 MobEffect icon or 16x16 Curios slot icon)
     * so custom effects and slots NEVER display Minecraft's black-and-magenta missing texture!
     */
    public static byte[] generateTintedIconPng(int rgbColor, int size) {
        int dim = Math.max(8, Math.min(64, size));
        int baseR = (rgbColor >>> 16) & 0xFF;
        int baseG = (rgbColor >>> 8) & 0xFF;
        int baseB = rgbColor & 0xFF;
        int darkR = Math.max(0, (int) (baseR * 0.35));
        int darkG = Math.max(0, (int) (baseG * 0.35));
        int darkB = Math.max(0, (int) (baseB * 0.35));
        int brightR = Math.min(255, baseR + (255 - baseR) / 2);
        int brightG = Math.min(255, baseG + (255 - baseG) / 2);
        int brightB = Math.min(255, baseB + (255 - baseB) / 2);

        int borderCol = (0xFF << 24) | (darkR << 16) | (darkG << 8) | darkB;
        int fillCol = (0xFF << 24) | (baseR << 16) | (baseG << 8) | baseB;
        int hiCol = (0xFF << 24) | (brightR << 16) | (brightG << 8) | brightB;
        int bgCol = 0xE6141722;

        BufferedImage img = new BufferedImage(dim, dim, BufferedImage.TYPE_INT_ARGB);
        float cx = (dim - 1) / 2.0f;
        float cy = (dim - 1) / 2.0f;
        float outerR = dim * 0.44f;
        float innerR = dim * 0.30f;

        for (int y = 0; y < dim; y++) {
            for (int x = 0; x < dim; x++) {
                boolean corner = (x == 0 || x == dim - 1) && (y == 0 || y == dim - 1);
                if (corner) {
                    img.setRGB(x, y, 0x00000000);
                    continue;
                }
                boolean frame = x == 0 || y == 0 || x == dim - 1 || y == dim - 1;
                if (frame) {
                    img.setRGB(x, y, borderCol);
                    continue;
                }
                float dx = x - cx;
                float dy = y - cy;
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                if (dist <= innerR) {
                    boolean specular = dx < -0.5f && dy < -0.5f && dist >= innerR * 0.35f;
                    img.setRGB(x, y, specular ? hiCol : fillCol);
                } else if (dist <= outerR) {
                    img.setRGB(x, y, borderCol);
                } else {
                    img.setRGB(x, y, bgCol);
                }
            }
        }
        return encodeBufferedImageToPng(img);
    }

    /**
     * Converts a Minecraft texture reference like "my_pack:item/ruby_blade"
     * into a virtual resource pack path "assets/my_pack/textures/item/ruby_blade.png".
     */
    public static String normalizeTextureAssetPath(String textureRef) {
        String full = ItemSpec.normalizeId(textureRef);
        int colon = full.indexOf(':');
        String ns = full.substring(0, colon);
        String path = full.substring(colon + 1);
        if (path.startsWith("textures/")) {
            path = path.substring("textures/".length());
        }
        if (path.endsWith(".png")) {
            path = path.substring(0, path.length() - 4);
        }
        return "assets/" + ns + "/textures/" + path + ".png";
    }

    public static int parseArgbColor(String raw) {
        if (raw == null || raw.isBlank()) {
            return 0x00000000;
        }
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.equals("transparent") || s.equals("none") || s.equals("clear")) {
            return 0x00000000;
        }
        if (s.startsWith("#")) {
            s = s.substring(1);
        } else if (s.startsWith("0x")) {
            s = s.substring(2);
        }
        if (s.length() == 6) {
            return 0xFF000000 | (int) Long.parseLong(s, 16);
        }
        if (s.length() == 8) {
            return (int) Long.parseLong(s, 16);
        }
        throw new IllegalArgumentException("Expected #RRGGBB or #AARRGGBB color, got: " + raw);
    }

    private static byte[] encodeBufferedImageToPng(BufferedImage img) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(img, "PNG", baos);
            return baos.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to encode PNG bytes", e);
        }
    }
}
