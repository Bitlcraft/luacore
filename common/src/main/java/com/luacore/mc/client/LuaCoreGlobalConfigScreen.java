package com.luacore.mc.client;

import com.luacore.mc.LuaCoreMod;
import com.luacore.runtime.config.LuaCoreMainConfig;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * In-game graphical editor for Minecraft's main `config/luacore.toml`.
 * Organizes every integration toggle, modloader UI switch, LAN option, and sandbox limit by category,
 * showing conflict-resolution hints on hover so users can disable conflicting hooks in 1 click!
 */
public final class LuaCoreGlobalConfigScreen extends Screen {
    private static final String[] SECTIONS = {
            "integrations", "modloader_ui", "networking_and_lan", "addon_bridge_and_sandbox", "general", "developer"
    };
    private static final String[] SECTION_LABELS = {
            "Интеграции", "Интерфейс", "Сеть / LAN", "Аддоны", "Общие", "Dev"
    };

    private final @Nullable Screen parent;
    private int activeSectionIdx = 0;
    private int scrollOffset = 0;

    public LuaCoreGlobalConfigScreen(@Nullable Screen parent) {
        super(Component.literal("Настройки LuaCore (config/luacore.toml)"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        super.init();
        rebuildRows();
    }

    private List<LuaCoreMainConfig.OptionDescriptor> currentOptions() {
        String sec = SECTIONS[activeSectionIdx];
        List<LuaCoreMainConfig.OptionDescriptor> out = new ArrayList<>();
        for (LuaCoreMainConfig.OptionDescriptor d : LuaCoreMainConfig.descriptors()) {
            if (d.section().equals(sec)) out.add(d);
        }
        return out;
    }

    private void rebuildRows() {
        clearWidgets();
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return;
        LuaCoreMainConfig cfg = mod.mainConfig();

        int pad = 12;
        int tabCount = SECTIONS.length;
        int tabW = Math.max(58, (this.width - pad * 2 - (tabCount - 1) * 3) / tabCount);
        for (int i = 0; i < tabCount; i++) {
            final int idx = i;
            Button tabBtn = Button.builder(Component.literal(SECTION_LABELS[i]), b -> {
                this.activeSectionIdx = idx;
                this.scrollOffset = 0;
                rebuildRows();
            }).bounds(pad + i * (tabW + 3), 24, tabW, 18).build();
            tabBtn.active = (i != activeSectionIdx);
            addRenderableWidget(tabBtn);
        }

        int left = Math.max(16, this.width / 2 - 220);
        int panelW = Math.min(440, this.width - 32);
        int top = 50;
        int bottomLimit = this.height - 38;
        int rowH = 26;

        List<LuaCoreMainConfig.OptionDescriptor> opts = currentOptions();
        int visibleRows = Math.max(1, (bottomLimit - top) / rowH);
        int maxScroll = Math.max(0, opts.size() - visibleRows);
        scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset));

        for (int i = scrollOffset; i < Math.min(opts.size(), scrollOffset + visibleRows); i++) {
            LuaCoreMainConfig.OptionDescriptor d = opts.get(i);
            int y = top + (i - scrollOffset) * rowH;
            int ctrlW = 112;
            int ctrlX = left + panelW - ctrlW;
            Object cur = cfg.getValue(d.section(), d.key());
            Tooltip tip = Tooltip.create(Component.literal(
                    "§f" + d.description()
                            + (d.conflictHint().isBlank() ? "" : "\n§eКонфликты: §7" + d.conflictHint())));

            if (d.type() == LuaCoreMainConfig.OptionType.BOOLEAN) {
                boolean on = Boolean.TRUE.equals(cur);
                Button btn = Button.builder(Component.literal(on ? "§aВКЛ (true)" : "§cВЫКЛ (false)"), b -> {
                    boolean next = !Boolean.TRUE.equals(cfg.getValue(d.section(), d.key()));
                    cfg.setValue(d.section(), d.key(), next);
                    b.setMessage(Component.literal(next ? "§aВКЛ (true)" : "§cВЫКЛ (false)"));
                }).bounds(ctrlX, y, ctrlW, 20).tooltip(tip).build();
                addRenderableWidget(btn);
            } else if (!d.allowedStrings().isEmpty()) {
                String curStr = String.valueOf(cur);
                Button btn = Button.builder(Component.literal(curStr), b -> {
                    int idx = d.allowedStrings().indexOf(String.valueOf(cfg.getValue(d.section(), d.key())));
                    String next = d.allowedStrings().get((idx + 1) % d.allowedStrings().size());
                    cfg.setValue(d.section(), d.key(), next);
                    b.setMessage(Component.literal(next));
                }).bounds(ctrlX, y, ctrlW, 20).tooltip(tip).build();
                addRenderableWidget(btn);
            } else {
                EditBox box = new EditBox(this.font, ctrlX, y, ctrlW, 20, Component.literal(d.displayName()));
                box.setMaxLength(128);
                box.setValue(cur == null ? "" : String.valueOf(cur));
                box.setResponder(v -> cfg.setValue(d.section(), d.key(), v));
                box.setTooltip(tip);
                addRenderableWidget(box);
            }
        }

        int bottomY = this.height - 28;
        addRenderableWidget(Button.builder(Component.literal("Открыть luacore.toml"), b ->
                        Util.getPlatform().openFile(cfg.configFile().toFile()))
                .bounds(pad, bottomY, 134, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Сбросить всё"), b -> {
            cfg.resetToDefaults();
            rebuildRows();
        }).bounds(pad + 140, bottomY, 96, 20).build());

        addRenderableWidget(Button.builder(Component.literal("§aСохранить"), b -> {
            cfg.save();
            mod.applyMainConfigLive();
            LuaCoreToast.show(Component.literal("§aconfig/luacore.toml сохранён"),
                    Component.literal("Некоторые миксины/кнопки применяются сразу или после перезапуска"),
                    new ItemStack(Items.COMPARATOR), 4000L);
            onClose();
        }).bounds(this.width - pad - 186, bottomY, 90, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> {
            cfg.loadOrCreate();
            onClose();
        }).bounds(this.width - pad - 90, bottomY, 90, 20).build());
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        int left = Math.max(16, this.width / 2 - 220);
        int panelW = Math.min(440, this.width - 32);
        int top = 50;
        int bottomLimit = this.height - 38;
        g.fill(left - 6, top - 4, left + panelW + 6, bottomLimit + 4, 0xCC141724);
        g.fill(left - 6, top - 4, left + panelW + 6, top - 3, 0xFF49527A);
        g.fill(left - 6, bottomLimit + 3, left + panelW + 6, bottomLimit + 4, 0xFF49527A);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);

        int left = Math.max(16, this.width / 2 - 220);
        int panelW = Math.min(440, this.width - 32);
        int top = 50;
        int bottomLimit = this.height - 38;
        int rowH = 26;

        g.drawString(this.font, "§l" + this.title.getString(), left, 8, 0xFFFFFFFF, true);

        List<LuaCoreMainConfig.OptionDescriptor> opts = currentOptions();
        int visibleRows = Math.max(1, (bottomLimit - top) / rowH);
        int maxLabelW = panelW - 122;
        for (int i = scrollOffset; i < Math.min(opts.size(), scrollOffset + visibleRows); i++) {
            LuaCoreMainConfig.OptionDescriptor d = opts.get(i);
            int y = top + (i - scrollOffset) * rowH;
            String lbl = this.font.width(d.displayName()) <= maxLabelW
                    ? d.displayName()
                    : this.font.plainSubstrByWidth(d.displayName(), Math.max(16, maxLabelW - 8)) + "...";
            g.drawString(this.font, lbl, left, y + 6, 0xFFEAEFF8, true);
        }

        if (opts.size() > visibleRows) {
            String hint = "§7" + (scrollOffset + 1) + "-" + Math.min(opts.size(), scrollOffset + visibleRows) + " / " + opts.size() + " ↕";
            g.drawString(this.font, hint, left + panelW - this.font.width(hint), 8, 0xFF9EA6C4, false);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scrollOffset += (scrollY < 0 ? 1 : -1);
        rebuildRows();
        return true;
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }
}
