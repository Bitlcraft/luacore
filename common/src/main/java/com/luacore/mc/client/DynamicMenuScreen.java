package com.luacore.mc.client;

import com.luacore.mc.content.DynamicContainerMenu;
import com.luacore.mc.content.LuaCoreBlockEntity;
import com.luacore.runtime.dsl.ContentDefinition;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * Client-side Screen for LuaCore's 100% zero-restart Dynamic Container Menus.
 * Renders panel, slots, custom progress/energy/fluid bars, and Lua-defined interactive buttons.
 */
public class DynamicMenuScreen extends AbstractContainerScreen<DynamicContainerMenu> {
    public DynamicMenuScreen(DynamicContainerMenu menu, Inventory playerInv, Component title) {
        super(menu, playerInv, Component.literal(menu.definition().title()));
        this.imageWidth = menu.definition().width();
        this.imageHeight = menu.definition().height();
    }

    @Override
    protected void init() {
        super.init();
        var buttons = menu.definition().buttons();
        for (int i = 0; i < buttons.size(); i++) {
            int btnIdx = i;
            ContentDefinition.MenuButtonDef b = buttons.get(i);
            addRenderableWidget(Button.builder(Component.literal(b.label()), btn -> {
                if (minecraft != null && minecraft.gameMode != null) {
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, btnIdx);
                }
            }).bounds(leftPos + b.x(), topPos + b.y(), b.width(), b.height()).build());
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        // Clean dark modern panel background + subtle border
        graphics.fill(x, y, x + imageWidth, y + imageHeight, 0xEE1A1E29);
        graphics.renderOutline(x, y, imageWidth, imageHeight, 0xFF4F7CFF);

        // Render slot frames
        for (ContentDefinition.MenuSlotDef slot : menu.definition().slots()) {
            int sx = x + slot.x() - 1;
            int sy = y + slot.y() - 1;
            graphics.fill(sx, sy, sx + 18, sy + 18, 0xFF0E1118);
            graphics.renderOutline(sx, sy, 18, 18, "output".equalsIgnoreCase(slot.kind()) ? 0xFFFFAA33 : 0xFF394259);
        }

        // Render dynamic progress / energy / fluid bars
        LuaCoreBlockEntity be = (minecraft != null && minecraft.level != null
                && minecraft.level.getBlockEntity(menu.blockPos()) instanceof LuaCoreBlockEntity lbe) ? lbe : null;

        for (ContentDefinition.MenuBarDef bar : menu.definition().bars()) {
            int bx = x + bar.x();
            int by = y + bar.y();
            graphics.fill(bx, by, bx + bar.width(), by + bar.height(), 0xFF0D1017);
            float ratio = 0f;
            if (be != null) {
                if ("energy".equalsIgnoreCase(bar.kind()) && be.energyCapacity() > 0) {
                    ratio = (float) be.energy() / (float) be.energyCapacity();
                } else if ("fluid".equalsIgnoreCase(bar.kind()) && be.fluidCapacityMb() > 0) {
                    ratio = (float) be.fluidAmountMb() / (float) be.fluidCapacityMb();
                } else if (bar.maxValue() > 0) {
                    ratio = (float) be.customData().getInt(bar.dataKey()) / (float) bar.maxValue();
                }
            }
            ratio = Math.max(0f, Math.min(1f, ratio));
            int filled = (int) (bar.width() * ratio);
            if (filled > 0) {
                graphics.fill(bx, by, bx + filled, by + bar.height(), 0xFF000000 | (bar.color() & 0xFFFFFF));
            }
            graphics.renderOutline(bx, by, bar.width(), bar.height(), 0xFF444E68);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }
}
