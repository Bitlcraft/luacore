package com.luacore.mc.client;

import com.luacore.mc.LuaCoreMod;
import com.luacore.runtime.modloader.LuaModContainer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Non-blocking warning screen shown once on TitleScreen if any enabled LuaCore mod
 * was blocked due to missing required dependencies, conflicts, or manifest errors.
 */
public final class DependencyWarningScreen extends Screen {
    private final @Nullable Screen parent;
    private final UiScrollbar scrollbar = new UiScrollbar();
    private int left, top, panelW, bottom;

    public DependencyWarningScreen(@Nullable Screen parent) {
        super(Component.translatable("luacore.gui.dep_warning.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        super.init();
        this.panelW = Math.min(460, this.width - 36);
        this.left = (this.width - panelW) / 2;
        this.top = 36;
        this.bottom = this.height - 44;
        this.scrollbar.setBounds(left + panelW - UiScrollbar.BAR_WIDTH - 2, top + 3, Math.max(20, bottom - top - 6));

        int cx = this.width / 2;
        int bottomY = this.height - 32;

        addRenderableWidget(Button.builder(Component.literal("§e" + I18n.get("luacore.gui.dep_warning.btn.open_mods")), b ->
                        Minecraft.getInstance().setScreen(new LuaModsScreen(parent, false)))
                .bounds(cx - 156, bottomY, 150, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("luacore.gui.dep_warning.btn.continue"), b -> onClose())
                .bounds(cx + 6, bottomY, 150, 20).build());
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        g.fill(left, top, left + panelW, bottom, 0xCC1A1218);
        g.fill(left, top, left + panelW, top + 1, 0xFFFF5555);
        g.fill(left, bottom - 1, left + panelW, bottom, 0xFF773333);
        g.fill(left, top, left + 1, bottom, 0xFF773333);
        g.fill(left + panelW - 1, top, left + panelW, bottom, 0xFF773333);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);

        g.drawCenteredString(this.font, "§c§l⚠ " + I18n.get("luacore.gui.dep_warning.header"), this.width / 2, 12, 0xFFFF5555);
        g.drawCenteredString(this.font, "§7" + I18n.get("luacore.gui.dep_warning.subtitle"), this.width / 2, 24, 0xFFCCCCCC);

        LuaCoreMod mod = LuaCoreMod.getOrNull();
        List<LuaModContainer> problems = mod != null ? mod.modManager().problemMods() : List.of();

        int contentRight = left + panelW - UiScrollbar.RESERVED_RIGHT_PADDING;
        int textW = Math.max(60, contentRight - (left + 14));
        int viewportH = Math.max(20, (bottom - 4) - (top + 4));

        int totalH = layoutOrDraw(null, problems, left + 10, 0, textW);
        scrollbar.setMetrics(viewportH, totalH);

        g.enableScissor(left + 4, top + 4, contentRight, bottom - 4);
        layoutOrDraw(g, problems, left + 10, top + 10 - scrollbar.scroll(), textW);
        g.disableScissor();

        scrollbar.render(g, mouseX, mouseY);
    }

    private int layoutOrDraw(@Nullable GuiGraphics g, List<LuaModContainer> problems, int x, int startY, int textW) {
        int y = startY;
        for (LuaModContainer c : problems) {
            String header = "§c• §l" + c.name() + " §r§7(" + c.id() + " v" + c.version() + ") — " + LuaModsScreen.statusLabel(c.status());
            for (FormattedCharSequence line : this.font.split(Component.literal(header), textW)) {
                if (g != null) g.drawString(this.font, line, x, y, 0xFFFFFFFF, true);
                y += 11;
            }
            for (String dep : c.missingDependencies()) {
                for (FormattedCharSequence line : this.font.split(Component.literal("   §e" + I18n.get("luacore.gui.dep_warning.required", dep)), textW)) {
                    if (g != null) g.drawString(this.font, line, x, y, 0xFFFFDD88, false);
                    y += 10;
                }
            }
            for (String cf : c.conflictReasons()) {
                for (FormattedCharSequence line : this.font.split(Component.literal("   §c" + I18n.get("luacore.gui.dep_warning.conflict", cf)), textW)) {
                    if (g != null) g.drawString(this.font, line, x, y, 0xFFFF8888, false);
                    y += 10;
                }
            }
            for (String err : c.loadErrors()) {
                for (FormattedCharSequence line : this.font.split(Component.literal("   §c" + I18n.get("luacore.gui.dep_warning.error", err)), textW)) {
                    if (g != null) g.drawString(this.font, line, x, y, 0xFFFF8888, false);
                    y += 10;
                }
            }
            y += 8;
        }
        return (y - startY) + 12;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (scrollbar.mouseClicked(mouseX, mouseY, button)) return true;
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (scrollbar.mouseDragged(mouseX, mouseY, button)) return true;
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (scrollbar.mouseReleased(mouseX, mouseY, button)) return true;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scrollbar.scrollBy((int) (-scrollY * 18));
        return true;
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }
}
