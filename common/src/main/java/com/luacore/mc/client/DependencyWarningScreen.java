package com.luacore.mc.client;

import com.luacore.mc.LuaCoreMod;
import com.luacore.runtime.modloader.LuaModContainer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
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
    private int scroll = 0;

    public DependencyWarningScreen(@Nullable Screen parent) {
        super(Component.literal("LuaCore — Предупреждение о зависимостях модов"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        super.init();
        int cx = this.width / 2;
        int bottomY = this.height - 32;

        addRenderableWidget(Button.builder(Component.literal("§eОткрыть LuaCore Mods"), b ->
                        Minecraft.getInstance().setScreen(new LuaModsScreen(parent, false)))
                .bounds(cx - 156, bottomY, 150, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Продолжить без них"), b -> onClose())
                .bounds(cx + 6, bottomY, 150, 20).build());
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        int panelW = Math.min(460, this.width - 36);
        int left = (this.width - panelW) / 2;
        int top = 36;
        int bottom = this.height - 44;
        g.fill(left, top, left + panelW, bottom, 0xCC1A1218);
        g.fill(left, top, left + panelW, top + 1, 0xFFFF5555);
        g.fill(left, bottom - 1, left + panelW, bottom, 0xFF773333);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);

        int panelW = Math.min(460, this.width - 36);
        int left = (this.width - panelW) / 2;
        int top = 36;
        int bottom = this.height - 44;

        g.drawCenteredString(this.font, "§c§l⚠ Некоторые LuaCore-моды не были загружены", this.width / 2, 12, 0xFFFF5555);
        g.drawCenteredString(this.font, "§7Эти моды заблокированы из-за отсутствующих обязательных зависимостей или ошибок:", this.width / 2, 24, 0xFFCCCCCC);

        LuaCoreMod mod = LuaCoreMod.getOrNull();
        List<LuaModContainer> problems = mod != null ? mod.modManager().problemMods() : List.of();

        g.enableScissor(left + 4, top + 4, left + panelW - 4, bottom - 4);
        int y = top + 10 - scroll;
        int textW = panelW - 24;
        for (LuaModContainer c : problems) {
            g.drawString(this.font, "§c• §l" + c.name() + " §r§7(" + c.id() + " v" + c.version() + ") — " + c.status().ruLabel(), left + 10, y, 0xFFFFFFFF, true);
            y += 12;
            for (String dep : c.missingDependencies()) {
                for (FormattedCharSequence line : this.font.split(Component.literal("   §eТребуется: §f" + dep), textW)) {
                    g.drawString(this.font, line, left + 10, y, 0xFFFFDD88, false);
                    y += 10;
                }
            }
            for (String cf : c.conflictReasons()) {
                for (FormattedCharSequence line : this.font.split(Component.literal("   §cКонфликт: §f" + cf), textW)) {
                    g.drawString(this.font, line, left + 10, y, 0xFFFF8888, false);
                    y += 10;
                }
            }
            for (String err : c.loadErrors()) {
                for (FormattedCharSequence line : this.font.split(Component.literal("   §cОшибка: §f" + err), textW)) {
                    g.drawString(this.font, line, left + 10, y, 0xFFFF8888, false);
                    y += 10;
                }
            }
            y += 8;
        }
        g.disableScissor();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Math.max(0, scroll + (int) (-scrollY * 18));
        return true;
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }
}
