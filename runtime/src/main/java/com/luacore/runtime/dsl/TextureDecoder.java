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
