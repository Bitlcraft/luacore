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
            int wi = w.widthPct() > 0f ? Math.max(1, Math.round(sw * w.widthPct())) : Math.round(w.width());
            int hi = w.heightPct() > 0f ? Math.max(1, Math.round(sh * w.heightPct())) : Math.round(w.height());
            float sc = w.scale();

            switch (w.type()) {
                case "rect" -> graphics.fill(x, y, x + wi, y + hi, ensureAlpha(w.color()));
                case "gradient" -> graphics.fillGradient(x, y, x + wi, y + hi, ensureAlpha(w.color()), ensureAlpha(w.colorBottom()));
                case "bar" -> renderHorizontalBar(graphics, w, x, y, wi, hi);
                case "vbar" -> renderVerticalBar(graphics, w, x, y, wi, hi);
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

    private static void renderHorizontalBar(GuiGraphics graphics, HudWidgetSpec w, int x, int y, int wi, int hi) {
        graphics.fill(x, y, x + wi, y + hi, 0xCC11141C);
        float pct = Math.max(0.0f, Math.min(1.0f, w.progress()));
        int fillW = Math.round(wi * pct);
        if (fillW > 0) {
            if (w.shimmer()) {
                double phase = (System.currentTimeMillis() % 2400L) / 2400.0;
                int cTop = ensureAlpha(w.color());
                int cBot = w.colorBottom() != 0xFF000000 ? ensureAlpha(w.colorBottom()) : shiftHue(cTop, 0.14f);
                int bands = Math.max(4, Math.min(24, fillW / 3));
                for (int i = 0; i < bands; i++) {
                    int x0 = x + (fillW * i) / bands;
                    int x1 = x + (fillW * (i + 1)) / bands;
                    if (x1 <= x0) continue;
                    float t = (float) ((i / (double) bands + phase) % 1.0);
                    float wave = (float) (0.5 + 0.5 * Math.sin(t * Math.PI * 2.0));
                    int col = lerpArgb(cTop, cBot, wave);
                    graphics.fill(x0, y, x1, y + hi, col);
                }
            } else {
                graphics.fill(x, y, x + fillW, y + hi, ensureAlpha(w.color()));
            }
        }
        graphics.renderOutline(x, y, wi, hi, 0xAAFFFFFF);
    }

    private static void renderVerticalBar(GuiGraphics graphics, HudWidgetSpec w, int x, int y, int wi, int hi) {
        // Sleek dark translucent rail spanning the vertical region
        graphics.fill(x, y, x + wi, y + hi, 0xB80B0F18);
        float pct = Math.max(0.0f, Math.min(1.0f, w.progress()));
        int fillH = Math.round(hi * pct);
        if (fillH > 0) {
            int topY = y + hi - fillH;
            int cTop = ensureAlpha(w.color());
            int cBot = w.colorBottom() != 0xFF000000 ? ensureAlpha(w.colorBottom()) : shiftHue(cTop, 0.18f);
            if (w.shimmer()) {
                double phase = (System.currentTimeMillis() % 2600L) / 2600.0;
                int bands = Math.max(8, Math.min(48, fillH / 4));
                for (int i = 0; i < bands; i++) {
                    int y0 = topY + (fillH * i) / bands;
                    int y1 = topY + (fillH * (i + 1)) / bands;
                    if (y1 <= y0) continue;
                    double pos = i / (double) bands;
                    float wave = (float) (0.5 + 0.5 * Math.sin((pos * 2.0 - phase * 2.0) * Math.PI));
                    int base = lerpArgb(cTop, cBot, wave);
                    // Bright traveling plasma crest moving upward along the energy rail
                    double crestDist = Math.abs(((1.0 - pos) - phase + 1.0) % 1.0 - 0.5);
                    float glow = (float) Math.max(0.0, 1.0 - crestDist * 7.5);
                    int finalCol = glow > 0.01f ? lerpArgb(base, 0xFFFFFFFF, glow * 0.55f) : base;
                    graphics.fill(x, y0, x + wi, y1, finalCol);
                }
                // Crisp bright cap line at the active charge meniscus
                graphics.fill(x, topY, x + wi, Math.min(y + hi, topY + 1), 0xEEFFFFFF);
            } else {
                graphics.fillGradient(x, topY, x + wi, y + hi, cTop, cBot);
            }
        }
        // Subtle vertical glass edge accent on the right side
        if (wi >= 2) {
            graphics.fill(x + wi - 1, y, x + wi, y + hi, 0x66DCEBFF);
        }
    }

    private static int lerpArgb(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int aa = (a >>> 24) & 0xFF, ar = (a >>> 16) & 0xFF, ag = (a >>> 8) & 0xFF, ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF, br = (b >>> 16) & 0xFF, bg = (b >>> 8) & 0xFF, bb = b & 0xFF;
        int oa = Math.round(aa + (ba - aa) * t);
        int or = Math.round(ar + (br - ar) * t);
        int og = Math.round(ag + (bg - ag) * t);
        int ob = Math.round(ab + (bb - ab) * t);
        return (oa << 24) | (or << 16) | (og << 8) | ob;
    }

    private static int shiftHue(int argb, float shift) {
        int a = (argb >>> 24) & 0xFF;
        float[] hsb = java.awt.Color.RGBtoHSB((argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF, null);
        int rgb = java.awt.Color.HSBtoRGB((hsb[0] + shift) % 1.0f, Math.min(1.0f, hsb[1]), Math.min(1.0f, hsb[2]));
        return (a << 24) | (rgb & 0x00FFFFFF);
    }

    private static int typeLayerOrder(String type) {
        return switch (type) {
            case "rect", "gradient" -> 0;
            case "texture", "image" -> 1;
            case "bar", "vbar" -> 2;
            case "item" -> 3;
            case "text" -> 4;
            default -> 5;
        };
    }

    private static int ensureAlpha(int argb) {
        return (argb & 0xFF000000) == 0 ? (0xFF000000 | argb) : argb;
    }
}
