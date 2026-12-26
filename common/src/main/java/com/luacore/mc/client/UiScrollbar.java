package com.luacore.mc.client;

import net.minecraft.client.gui.GuiGraphics;

/**
 * Reusable internal right-edge scrollbar widget for LuaCore Modloader GUI panels.
 *
 * Guarantees:
 *  - Strict `[0, maxScroll]` clamping (zero infinite scrolling past short 1-line content!)
 *  - Crisp visible track + proportional thumb rendered INSIDE the panel's right edge
 *  - Full mouse interaction: wheel scroll, thumb dragging with exact grab offset, and track jump clicks
 */
public final class UiScrollbar {
    public static final int BAR_WIDTH = 5;
    public static final int RESERVED_RIGHT_PADDING = 10;
    private static final int MIN_THUMB_HEIGHT = 18;

    private int trackX;
    private int trackTop;
    private int trackHeight;
    private int viewportHeight;
    private int contentHeight;
    private int scroll;

    private boolean dragging = false;
    private double dragGrabOffset = 0.0;

    public void setBounds(int trackX, int trackTop, int trackHeight) {
        this.trackX = trackX;
        this.trackTop = trackTop;
        this.trackHeight = Math.max(12, trackHeight);
    }

    public void setMetrics(int viewportHeight, int contentHeight) {
        this.viewportHeight = Math.max(1, viewportHeight);
        this.contentHeight = Math.max(0, contentHeight);
        clamp();
    }

    public int scroll() {
        clamp();
        return scroll;
    }

    public void setScroll(int value) {
        this.scroll = value;
        clamp();
    }

    public void reset() {
        this.scroll = 0;
        this.dragging = false;
    }

    public int maxScroll() {
        return Math.max(0, contentHeight - viewportHeight);
    }

    public boolean isScrollable() {
        return maxScroll() > 0;
    }

    public boolean isDragging() {
        return dragging;
    }

    public void clamp() {
        int max = maxScroll();
        if (scroll < 0) scroll = 0;
        else if (scroll > max) scroll = max;
    }

    public boolean scrollBy(int deltaPixels) {
        int max = maxScroll();
        if (max <= 0) {
            scroll = 0;
            return false;
        }
        int prev = scroll;
        scroll = Math.max(0, Math.min(max, scroll + deltaPixels));
        return scroll != prev;
    }

    private int thumbHeight() {
        if (!isScrollable() || contentHeight <= 0) return trackHeight;
        int proportional = (int) Math.round((double) trackHeight * viewportHeight / contentHeight);
        return Math.max(MIN_THUMB_HEIGHT, Math.min(trackHeight, proportional));
    }

    private int thumbTop() {
        int max = maxScroll();
        if (max <= 0) return trackTop;
        int th = thumbHeight();
        int travel = Math.max(1, trackHeight - th);
        return trackTop + (int) Math.round((double) scroll / max * travel);
    }

    public void render(GuiGraphics g, int mouseX, int mouseY) {
        clamp();
        int trackBottom = trackTop + trackHeight;
        boolean scrollable = isScrollable();

        // Subtle inner rail so the right-side scrollbar channel is always clean & visible inside the panel
        g.fill(trackX, trackTop, trackX + BAR_WIDTH, trackBottom, scrollable ? 0x660B0E18 : 0x260B0E18);

        if (!scrollable) {
            // Subtle muted full bar cap indicating content fits cleanly with nothing to scroll
            g.fill(trackX + 1, trackTop + 1, trackX + BAR_WIDTH - 1, trackBottom - 1, 0x2249527A);
            return;
        }

        int th = thumbHeight();
        int ty = thumbTop();
        boolean hovered = mouseX >= trackX - 2 && mouseX <= trackX + BAR_WIDTH + 2
                && mouseY >= ty && mouseY <= ty + th;

        int thumbColor = dragging ? 0xFF9AA8FF : (hovered ? 0xFF7B8AE0 : 0xFF586599);
        int highlightColor = dragging ? 0xFFC5CEFF : (hovered ? 0xFF9FAEF5 : 0xFF7382BF);

        g.fill(trackX, ty, trackX + BAR_WIDTH, ty + th, thumbColor);
        g.fill(trackX, ty, trackX + 1, ty + th, highlightColor);
        g.fill(trackX, ty, trackX + BAR_WIDTH, ty + 1, highlightColor);
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0 || !isScrollable()) return false;
        if (mouseX < trackX - 2 || mouseX > trackX + BAR_WIDTH + 2
                || mouseY < trackTop || mouseY > trackTop + trackHeight) {
            return false;
        }
        int th = thumbHeight();
        int ty = thumbTop();
        if (mouseY >= ty && mouseY <= ty + th) {
            dragging = true;
            dragGrabOffset = mouseY - ty;
        } else {
            // Track jump: center thumb around clicked Y and allow immediate continued dragging
            dragging = true;
            dragGrabOffset = th / 2.0;
            updateScrollFromMouseY(mouseY);
        }
        return true;
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button) {
        if (button != 0 || !dragging) return false;
        updateScrollFromMouseY(mouseY);
        return true;
    }

    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && dragging) {
            dragging = false;
            return true;
        }
        return false;
    }

    private void updateScrollFromMouseY(double mouseY) {
        int max = maxScroll();
        if (max <= 0) {
            scroll = 0;
            return;
        }
        int th = thumbHeight();
        int travel = Math.max(1, trackHeight - th);
        double desiredThumbTop = mouseY - dragGrabOffset;
        double frac = (desiredThumbTop - trackTop) / travel;
        frac = Math.max(0.0, Math.min(1.0, frac));
        scroll = (int) Math.round(frac * max);
        clamp();
    }
}
