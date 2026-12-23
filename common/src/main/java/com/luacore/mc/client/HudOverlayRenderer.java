package com.luacore.mc.client;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.TextBridge;
import com.luacore.mc.client.model.BlockbenchModelManager;
import com.luacore.runtime.dsl.HudWidgetSpec;
import com.luacore.runtime.dsl.ItemSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.Collection;

/**
 * Retained-mode HUD / Painter v2 renderer (bringing back and modernizing what KubeJS removed post-1.21!).
 * Supports `rect`, `gradient`, `bar`, `text`, `item`, and `texture`/`image` widgets across `ingame`, `screen`, and `always` layers.
 */
public final class HudOverlayRenderer {
    private HudOverlayRenderer() {}

    public static void renderIngame(GuiGraphics graphics) {
        renderLayer(graphics, "ingame");
    }

    public static void renderScreen(GuiGraphics graphics) {
        renderLayer(graphics, "screen");
    }

    private static void renderLayer(GuiGraphics graphics, String layer) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return;
        Collection<HudWidgetSpec> widgets = mod.clientSystems().clientHudWidgets().values();
        if (widgets.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        int sw = graphics.guiWidth();
        int sh = graphics.guiHeight();
        Font font = mc.font;

        for (HudWidgetSpec w : widgets) {
            if (!w.visible()) continue;
            if (!layer.equals(w.drawLayer()) && !"always".equals(w.drawLayer())) continue;

            int x = resolveX(w, sw);
            int y = resolveY(w, sh);
            int wi = Math.round(w.width());
            int hi = Math.round(w.height());

            switch (w.type()) {
                case "rect" -> graphics.fill(x, y, x + wi, y + hi, ensureAlpha(w.color()));
                case "gradient" -> graphics.fillGradient(x, y, x + wi, y + hi, ensureAlpha(w.color()), ensureAlpha(w.colorBottom()));
                case "bar" -> {
                    graphics.fill(x, y, x + wi, y + hi, 0xCC11141C);
                    int fillW = Math.round(wi * w.progress());
                    if (fillW > 0) {
                        graphics.fill(x, y, x + fillW, y + hi, ensureAlpha(w.color()));
                    }
                    graphics.renderOutline(x, y, wi, hi, 0xAAFFFFFF);
                }
                case "text" -> {
                    Component comp = TextBridge.parseMiniString(w.text());
                    int drawX = w.centered() ? x - (font.width(comp) / 2) : x;
                    graphics.drawString(font, comp, drawX, y, ensureAlpha(w.color()), w.shadow());
                }
                case "item" -> {
                    if (w.itemId() != null && !w.itemId().isBlank()) {
                        ItemStack stack = ItemBridge.fromItemSpec(ItemSpec.parse(w.itemId()));
                        if (!stack.isEmpty()) {
                            graphics.renderItem(stack, x, y);
                        }
                    }
                }
                case "texture", "image" -> {
                    if (w.texture() != null && !w.texture().isBlank() && wi > 0 && hi > 0) {
                        ResourceLocation tex = BlockbenchModelManager.normalizeTextureLoc(w.texture());
                        graphics.blit(tex, x, y, 0, 0, wi, hi, wi, hi);
                    }
                }
                default -> {}
            }
        }
    }

    private static int resolveX(HudWidgetSpec w, int sw) {
        return switch (w.alignX()) {
            case "center" -> (sw / 2) + Math.round(w.x());
            case "right" -> sw - Math.round(w.width()) + Math.round(w.x());
            default -> Math.round(w.x());
        };
    }

    private static int resolveY(HudWidgetSpec w, int sh) {
        return switch (w.alignY()) {
            case "center" -> (sh / 2) + Math.round(w.y());
            case "bottom" -> sh - Math.round(w.height()) + Math.round(w.y());
            default -> Math.round(w.y());
        };
    }

    private static int ensureAlpha(int argb) {
        return (argb & 0xFF000000) == 0 ? (0xFF000000 | argb) : argb;
    }
}
