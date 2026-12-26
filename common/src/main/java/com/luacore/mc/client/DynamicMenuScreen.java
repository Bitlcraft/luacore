package com.luacore.mc.client;

import com.luacore.mc.bridge.TextBridge;
import com.luacore.mc.client.model.BlockbenchModelManager;
import com.luacore.mc.content.DynamicContainerMenu;
import com.luacore.runtime.dsl.ContentDefinition;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Client-side Screen for LuaCore's 100% zero-restart Dynamic Container Menus.
 * Supports custom background textures (or sleek modern panel), slot frames, live synced progress/energy/fluid/custom bars,
 * Lua-defined buttons, custom panels, word-wrapped/scaled MiniMessage labels, clickable zones,
 * and automatic hiding of the vanilla `Inventory` label when `player_inventory = false`!
 */
public class DynamicMenuScreen extends AbstractContainerScreen<DynamicContainerMenu> {
    private final ResourceLocation backgroundTex;

    public DynamicMenuScreen(DynamicContainerMenu menu, Inventory playerInv, Component title) {
        super(menu, playerInv, TextBridge.parseMiniString(menu.definition().title()));
        this.imageWidth = menu.definition().width();
        this.imageHeight = menu.definition().height();
        String bg = menu.definition().backgroundTexture();
        this.backgroundTex = (bg != null && !bg.isBlank()) ? BlockbenchModelManager.normalizeTextureLoc(bg) : null;
    }

    @Override
    protected void init() {
        super.init();
        var buttons = menu.definition().buttons();
        for (int i = 0; i < buttons.size(); i++) {
            int btnIdx = i;
            ContentDefinition.MenuButtonDef b = buttons.get(i);
            addRenderableWidget(new FittedMenuButton(
                    leftPos + b.x(), topPos + b.y(), b.width(), b.height(),
                    TextBridge.parseMiniString(b.label()),
                    btn -> {
                        if (minecraft != null && minecraft.gameMode != null) {
                            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, btnIdx);
                        }
                    }
            ));
        }
    }

    /**
     * Menu button that gently scales down its label when text slightly exceeds narrow tab widths
     * (e.g. `7th Heart` in a 44px tab) so the full label stays crisp and centered instead of scrolling/clipping.
     */
    private static final class FittedMenuButton extends Button {
        FittedMenuButton(int x, int y, int width, int height, Component message, OnPress onPress) {
            super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
        }

        @Override
        public void renderString(GuiGraphics graphics, Font font, int color) {
            Component msg = getMessage();
            int textW = font.width(msg);
            int maxInnerW = Math.max(4, this.width - 4);
            if (textW <= maxInnerW) {
                super.renderString(graphics, font, color);
                return;
            }
            float scale = Math.max(0.68f, (float) maxInnerW / (float) textW);
            float cx = this.getX() + this.width * 0.5f;
            float cy = this.getY() + this.height * 0.5f;
            graphics.pose().pushPose();
            graphics.pose().translate(cx, cy, 0f);
            graphics.pose().scale(scale, scale, 1.0f);
            graphics.drawString(font, msg, Math.round(-textW * 0.5f), Math.round(-font.lineHeight * 0.5f + 0.5f), color, true);
            graphics.pose().popPose();
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;

        if (backgroundTex != null) {
            graphics.blit(backgroundTex, x, y, 0, 0, imageWidth, imageHeight, imageWidth, imageHeight);
        } else {
            graphics.fill(x, y, x + imageWidth, y + imageHeight, 0xEE1A1E29);
            graphics.renderOutline(x, y, imageWidth, imageHeight, 0xFF4F7CFF);
        }

        // Render decorative sub-panels
        for (ContentDefinition.MenuPanelDef panel : menu.definition().panels()) {
            int px = x + panel.x();
            int py = y + panel.y();
            graphics.fill(px, py, px + panel.width(), py + panel.height(), ensureAlpha(panel.color()));
            if ((panel.borderColor() & 0xFF000000) != 0 || (panel.borderColor() & 0xFFFFFF) != 0) {
                graphics.renderOutline(px, py, panel.width(), panel.height(), ensureAlpha(panel.borderColor()));
            }
        }

        // Render clickable zones hover highlight
        for (ContentDefinition.MenuClickableZoneDef zone : menu.definition().clickZones()) {
            int zx = x + zone.x();
            int zy = y + zone.y();
            if (mouseX >= zx && mouseX < zx + zone.width() && mouseY >= zy && mouseY < zy + zone.height()) {
                graphics.fill(zx, zy, zx + zone.width(), zy + zone.height(), zone.hoverColor());
            }
        }

        // Render slot frames
        for (ContentDefinition.MenuSlotDef slot : menu.definition().slots()) {
            int sx = x + slot.x() - 1;
            int sy = y + slot.y() - 1;
            graphics.fill(sx, sy, sx + 18, sy + 18, 0xFF0E1118);
            graphics.renderOutline(sx, sy, 18, 18, "output".equalsIgnoreCase(slot.kind()) ? 0xFFFFAA33 : 0xFF394259);
        }

        // Render live server-synced bars (energy / fluid / arbitrary custom data_key!)
        List<ContentDefinition.MenuBarDef> bars = menu.definition().bars();
        for (int i = 0; i < bars.size(); i++) {
            ContentDefinition.MenuBarDef bar = bars.get(i);
            int bx = x + bar.x();
            int by = y + bar.y();
            graphics.fill(bx, by, bx + bar.width(), by + bar.height(), 0xFF0D1017);
            float ratio = 0f;
            if ("energy".equalsIgnoreCase(bar.kind()) && menu.syncedEnergyCapacity() > 0) {
                ratio = (float) menu.syncedEnergy() / (float) menu.syncedEnergyCapacity();
            } else if ("fluid".equalsIgnoreCase(bar.kind()) && menu.syncedFluidCapacity() > 0) {
                ratio = (float) menu.syncedFluidAmount() / (float) menu.syncedFluidCapacity();
            } else if (bar.maxValue() > 0) {
                ratio = (float) menu.syncedBarValue(i) / (float) bar.maxValue();
            }
            ratio = Math.max(0f, Math.min(1f, ratio));
            int argb = 0xFF000000 | (bar.color() & 0xFFFFFF);
            if (bar.height() > bar.width()) {
                int filledH = Math.round(bar.height() * ratio);
                if (filledH > 0) {
                    graphics.fill(bx, by + bar.height() - filledH, bx + bar.width(), by + bar.height(), argb);
                }
            } else {
                int filledW = Math.round(bar.width() * ratio);
                if (filledW > 0) {
                    graphics.fill(bx, by, bx + filledW, by + bar.height(), argb);
                }
            }
            graphics.renderOutline(bx, by, bar.width(), bar.height(), 0xFF444E68);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        ContentDefinition.MenuDef def = menu.definition();
        if (def.showTitle()) {
            graphics.drawString(this.font, this.title, this.titleLabelX, this.titleLabelY, 0xFFE6EBF5, true);
        }
        if (def.includePlayerInventory() && def.showInventoryTitle()) {
            graphics.drawString(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, 0xFFB5C2D9, false);
        }
        // Render custom Lua-defined labels (supporting MiniMessage, scale, centering, newlines, and word_wrap!)
        for (ContentDefinition.MenuLabelDef lbl : def.labels()) {
            renderLabel(graphics, lbl);
        }
    }

    private void renderLabel(GuiGraphics graphics, ContentDefinition.MenuLabelDef lbl) {
        float sc = lbl.scale();
        int col = ensureAlpha(lbl.color());
        boolean scaled = Math.abs(sc - 1.0f) > 0.001f;
        int wrapPx = lbl.maxWidth() > 0 ? Math.max(16, Math.round(lbl.maxWidth() / Math.max(0.1f, sc))) : 0;

        if (scaled) {
            graphics.pose().pushPose();
            graphics.pose().translate(lbl.x(), lbl.y(), 0);
            graphics.pose().scale(sc, sc, 1.0f);
        }
        int baseX = scaled ? 0 : lbl.x();
        int curY = scaled ? 0 : lbl.y();
        int step = this.font.lineHeight + 1;
        int blankStep = Math.max(4, (this.font.lineHeight / 2) + 1);

        for (String para : lbl.text().split("\\r?\\n", -1)) {
            if (para.isEmpty()) {
                curY += blankStep;
                continue;
            }
            Component comp = TextBridge.parseMiniString(para);
            if (wrapPx > 0) {
                List<FormattedCharSequence> lines = this.font.split(comp, wrapPx);
                if (lines.isEmpty()) {
                    curY += blankStep;
                } else {
                    for (FormattedCharSequence line : lines) {
                        int dx = lbl.centered() ? baseX - (this.font.width(line) / 2) : baseX;
                        graphics.drawString(this.font, line, dx, curY, col, lbl.shadow());
                        curY += step;
                    }
                }
            } else {
                int dx = lbl.centered() ? baseX - (this.font.width(comp) / 2) : baseX;
                graphics.drawString(this.font, comp, dx, curY, col, lbl.shadow());
                curY += step;
            }
        }
        if (scaled) {
            graphics.pose().popPose();
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && minecraft != null && minecraft.gameMode != null) {
            var zones = menu.definition().clickZones();
            int baseIdx = menu.definition().buttons().size();
            for (int i = 0; i < zones.size(); i++) {
                ContentDefinition.MenuClickableZoneDef z = zones.get(i);
                int zx = leftPos + z.x();
                int zy = topPos + z.y();
                if (mouseX >= zx && mouseX < zx + z.width() && mouseY >= zy && mouseY < zy + z.height()) {
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, baseIdx + i);
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);

        // Rich automatic hover tooltips for synced Energy / Fluid / Progress bars!
        List<ContentDefinition.MenuBarDef> bars = menu.definition().bars();
        for (int i = 0; i < bars.size(); i++) {
            ContentDefinition.MenuBarDef bar = bars.get(i);
            int bx = leftPos + bar.x();
            int by = topPos + bar.y();
            if (mouseX >= bx && mouseX < bx + bar.width() && mouseY >= by && mouseY < by + bar.height()) {
                List<Component> lines = new ArrayList<>();
                if ("energy".equalsIgnoreCase(bar.kind())) {
                    int stored = menu.syncedEnergy();
                    int cap = menu.syncedEnergyCapacity();
                    double pct = cap > 0 ? (stored * 100.0 / cap) : 0.0;
                    int rate = menu.syncedEnergyRate();
                    lines.add(TextBridge.parseMiniString(String.format(Locale.US,
                            "<aqua>⚡ %,d / %,d FE</aqua> <gray>(%.1f%%)</gray>", stored, cap, pct)));
                    if (rate > 0) {
                        lines.add(TextBridge.parseMiniString(String.format(Locale.US,
                                "<green>+%,d FE/t</green>", rate)));
                    } else if (rate < 0) {
                        lines.add(TextBridge.parseMiniString(String.format(Locale.US,
                                "<gold>%,d FE/t</gold>", rate)));
                    } else {
                        lines.add(TextBridge.parseMiniString("<gray>0 FE/t</gray>"));
                    }
                } else if ("fluid".equalsIgnoreCase(bar.kind())) {
                    int amt = menu.syncedFluidAmount();
                    int cap = menu.syncedFluidCapacity();
                    double pct = cap > 0 ? (amt * 100.0 / cap) : 0.0;
                    lines.add(TextBridge.parseMiniString(String.format(Locale.US,
                            "<blue>💧 %,d / %,d mB</blue> <gray>(%.1f%%)</gray>", amt, cap, pct)));
                } else if (bar.maxValue() > 0) {
                    int val = menu.syncedBarValue(i);
                    int max = bar.maxValue();
                    double pct = (val * 100.0 / max);
                    String label = (bar.id() != null && !bar.id().isBlank())
                            ? Character.toUpperCase(bar.id().charAt(0)) + bar.id().substring(1)
                            : "Progress";
                    lines.add(TextBridge.parseMiniString(String.format(Locale.US,
                            "<yellow>%s:</yellow> <white>%,d / %,d</white> <gray>(%.0f%%)</gray>", label, val, max, pct)));
                }
                if (!lines.isEmpty()) {
                    graphics.renderTooltip(this.font, lines, Optional.empty(), mouseX, mouseY);
                    return;
                }
            }
        }

        for (ContentDefinition.MenuClickableZoneDef z : menu.definition().clickZones()) {
            if (z.tooltip() == null || z.tooltip().isBlank()) continue;
            int zx = leftPos + z.x();
            int zy = topPos + z.y();
            if (mouseX >= zx && mouseX < zx + z.width() && mouseY >= zy && mouseY < zy + z.height()) {
                graphics.renderTooltip(this.font, TextBridge.parseMiniString(z.tooltip()), mouseX, mouseY);
                break;
            }
        }
    }

    private static int ensureAlpha(int argb) {
        return (argb & 0xFF000000) == 0 ? (0xFF000000 | argb) : argb;
    }
}
