package com.luacore.mc.client;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.TextBridge;
import com.luacore.mc.client.model.BlockbenchModelManager;
import com.luacore.runtime.dsl.HudWidgetSpec;
import com.luacore.runtime.dsl.ItemSpec;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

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
        if (mod == null || !mod.mainConfig().enableHudOverlay) return;
        var widgetMap = mod.clientSystems().clientHudWidgets();
        List<HudWidgetSpec> ordered;
        synchronized (widgetMap) {
            if (widgetMap.isEmpty()) return;
            ordered = new ArrayList<>(widgetMap.values());
        }

        Minecraft mc = Minecraft.getInstance();
        int sw = graphics.guiWidth();
        int sh = graphics.guiHeight();
        Font font = mc.font;

        // Sort by explicit `z` first, then by natural visual depth (backgrounds < textures < bars < items < text)
        // so equal-z backgrounds never paint over their icons, bars, or labels!
        ordered.sort(Comparator.comparingDouble(HudWidgetSpec::z)
                .thenComparingInt(w -> typeLayerOrder(w.type())));

        for (HudWidgetSpec w : ordered) {
            if (!w.visible()) continue;
            if (!layer.equals(w.drawLayer()) && !"always".equals(w.drawLayer())) continue;

            int x = resolveX(w, sw);
            int y = resolveY(w, sh);
            int wi = Math.round(w.width());
            int hi = Math.round(w.height());
            float sc = w.scale();

            switch (w.type()) {
                case "rect" -> graphics.fill(x, y, x + wi, y + hi, ensureAlpha(w.color()));
                case "gradient" -> graphics.fillGradient(x, y, x + wi, y + hi, ensureAlpha(w.color()), ensureAlpha(w.colorBottom()));
                case "bar" -> {
                    graphics.fill(x, y, x + wi, y + hi, 0xCC11141C);
                    float pct = Math.max(0.0f, Math.min(1.0f, w.progress()));
                    int fillW = Math.round(wi * pct);
                    if (fillW > 0) {
                        graphics.fill(x, y, x + fillW, y + hi, ensureAlpha(w.color()));
                    }
                    graphics.renderOutline(x, y, wi, hi, 0xAAFFFFFF);
                }
                case "text" -> renderTextWidget(graphics, font, w, x, y, sc);
                case "item" -> {
                    if (w.itemId() != null && !w.itemId().isBlank()) {
                        ItemStack stack = ItemBridge.fromItemSpec(ItemSpec.parse(w.itemId()));
                        if (!stack.isEmpty()) {
                            if (Math.abs(sc - 1.0f) > 0.001f) {
                                graphics.pose().pushPose();
                                graphics.pose().translate(x, y, 0);
                                graphics.pose().scale(sc, sc, 1.0f);
                                graphics.renderItem(stack, 0, 0);
                                graphics.pose().popPose();
                            } else {
                                graphics.renderItem(stack, x, y);
                            }
                        }
                    }
                }
                case "texture", "image" -> {
                    if (w.texture() != null && !w.texture().isBlank() && wi > 0 && hi > 0) {
                        ResourceLocation tex = BlockbenchModelManager.normalizeTextureLoc(w.texture());
                        RenderSystem.enableBlend();
                        RenderSystem.defaultBlendFunc();
                        if (Math.abs(sc - 1.0f) > 0.001f) {
                            graphics.pose().pushPose();
                            graphics.pose().translate(x, y, 0);
                            graphics.pose().scale(sc, sc, 1.0f);
                            graphics.blit(tex, 0, 0, 0, 0, wi, hi, wi, hi);
                            graphics.pose().popPose();
                        } else {
                            graphics.blit(tex, x, y, 0, 0, wi, hi, wi, hi);
                        }
                        RenderSystem.disableBlend();
                    }
                }
                default -> {}
            }
        }
    }

    private static void renderTextWidget(GuiGraphics graphics, Font font, HudWidgetSpec w, int x, int y, float sc) {
        String raw = w.text() == null ? "" : w.text();
        int col = ensureAlpha(w.color());
        int wrapPx = w.maxWidth() > 0 ? Math.max(16, Math.round(w.maxWidth() / Math.max(0.1f, sc))) : 0;

        boolean scaled = Math.abs(sc - 1.0f) > 0.001f;
        if (scaled) {
            graphics.pose().pushPose();
            graphics.pose().translate(x, y, 0);
            graphics.pose().scale(sc, sc, 1.0f);
        }
        int baseX = scaled ? 0 : x;
        int curY = scaled ? 0 : y;
        int lineStep = font.lineHeight + 1;
        int blankStep = Math.max(4, (font.lineHeight / 2) + 1);

        String[] paragraphs = raw.split("\\r?\\n", -1);
        for (String para : paragraphs) {
            if (para.isEmpty()) {
                curY += blankStep;
                continue;
            }
            Component comp = TextBridge.parseMiniString(para);
            if (wrapPx > 0) {
                List<FormattedCharSequence> wrapped = font.split(comp, wrapPx);
                if (wrapped.isEmpty()) {
                    curY += blankStep;
                } else {
                    for (FormattedCharSequence line : wrapped) {
                        int drawX = w.centered() ? baseX - (font.width(line) / 2) : baseX;
                        graphics.drawString(font, line, drawX, curY, col, w.shadow());
                        curY += lineStep;
                    }
                }
            } else {
                int drawX = w.centered() ? baseX - (font.width(comp) / 2) : baseX;
                graphics.drawString(font, comp, drawX, curY, col, w.shadow());
                curY += lineStep;
            }
        }
        if (scaled) {
            graphics.pose().popPose();
        }
    }

    public static int resolveX(HudWidgetSpec w, int sw) {
        return switch (w.alignX()) {
            case "center" -> (sw / 2) + Math.round(w.x());
            case "right" -> sw + Math.round(w.x());
            default -> Math.round(w.x());
        };
    }

    public static int resolveY(HudWidgetSpec w, int sh) {
        return switch (w.alignY()) {
            case "center" -> (sh / 2) + Math.round(w.y());
            case "bottom" -> sh + Math.round(w.y());
            default -> Math.round(w.y());
        };
    }

    private static int typeLayerOrder(String type) {
        return switch (type) {
            case "rect", "gradient" -> 0;
            case "texture", "image" -> 1;
            case "bar" -> 2;
            case "item" -> 3;
            case "text" -> 4;
            default -> 5;
        };
    }

    private static int ensureAlpha(int argb) {
        return (argb & 0xFF000000) == 0 ? (0xFF000000 | argb) : argb;
    }
}
