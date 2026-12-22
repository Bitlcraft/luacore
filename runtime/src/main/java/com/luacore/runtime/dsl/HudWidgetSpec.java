package com.luacore.runtime.dsl;

import java.util.Locale;

/**
 * Pure-JVM HUD / Painter v2 retained-mode widget model.
 * Brings back & upgrades what KubeJS removed after 1.21!
 * Synced server->client over LuaCore's network payload, or updated at 60 FPS from client scripts.
 */
public record HudWidgetSpec(
        String id,
        String type, // rect, gradient, text, item, texture, bar
        boolean visible,
        float x,
        float y,
        float z,
        float width,
        float height,
        String alignX, // left, center, right
        String alignY, // top, center, bottom
        String drawLayer, // ingame, gui, always
        int color,
        int colorBottom,
        String text,
        float scale,
        boolean shadow,
        boolean centered,
        String itemId,
        String texture,
        float progress // 0..1 for "bar" widgets
) {
    public HudWidgetSpec {
        type = type == null || type.isBlank() ? "rect" : type.trim().toLowerCase(Locale.ROOT);
        alignX = alignX == null || alignX.isBlank() ? "left" : alignX.trim().toLowerCase(Locale.ROOT);
        alignY = alignY == null || alignY.isBlank() ? "top" : alignY.trim().toLowerCase(Locale.ROOT);
        drawLayer = drawLayer == null || drawLayer.isBlank() ? "ingame" : drawLayer.trim().toLowerCase(Locale.ROOT);
        scale = scale <= 0f ? 1.0f : scale;
        progress = Math.max(0f, Math.min(1f, progress));
    }
}
