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
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * In-game graphical editor for Minecraft's main `config/luacore.toml`.
 * Organizes every integration toggle, modloader UI switch, LAN option, and sandbox limit by category,
 * showing conflict-resolution hints on hover and an internal draggable right-side scrollbar!
 */
public final class LuaCoreGlobalConfigScreen extends Screen {
    private static final String[] SECTIONS = {
            "integrations", "modloader_ui", "networking_and_lan", "addon_bridge_and_sandbox", "general", "developer"
    };
    private static final int ROW_H = 26;

    private final @Nullable Screen parent;
    private final UiScrollbar scrollbar = new UiScrollbar();
    private int activeSectionIdx = 0;
    private int scrollOffset = 0;

    public LuaCoreGlobalConfigScreen(@Nullable Screen parent) {
        super(Component.translatable("luacore.gui.global_config.title"));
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

    private void syncScrollbarMetrics(List<LuaCoreMainConfig.OptionDescriptor> opts, int left, int panelW, int top, int bottomLimit) {
        int visibleRows = Math.max(1, (bottomLimit - top) / ROW_H);
        int maxScroll = Math.max(0, opts.size() - visibleRows);
        scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset));
        scrollbar.setBounds(left + panelW + 6 - UiScrollbar.BAR_WIDTH - 2, top - 1, Math.max(20, (bottomLimit + 3) - (top - 1)));
        scrollbar.setMetrics(visibleRows * ROW_H, opts.size() * ROW_H);
        scrollbar.setScroll(scrollOffset * ROW_H);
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
            Button tabBtn = Button.builder(Component.translatable("luacore.gui.global_config.tab." + SECTIONS[i]), b -> {
                this.activeSectionIdx = idx;
                this.scrollOffset = 0;
                this.scrollbar.reset();
                rebuildRows();
            }).bounds(pad + i * (tabW + 3), 24, tabW, 18).build();
            tabBtn.active = (i != activeSectionIdx);
            addRenderableWidget(tabBtn);
        }

        int left = Math.max(16, this.width / 2 - 220);
        int panelW = Math.min(440, this.width - 32);
        int top = 50;
        int bottomLimit = this.height - 38;

        List<LuaCoreMainConfig.OptionDescriptor> opts = currentOptions();
        int visibleRows = Math.max(1, (bottomLimit - top) / ROW_H);
        syncScrollbarMetrics(opts, left, panelW, top, bottomLimit);

        int ctrlRight = left + panelW - UiScrollbar.RESERVED_RIGHT_PADDING + 2;
        for (int i = scrollOffset; i < Math.min(opts.size(), scrollOffset + visibleRows); i++) {
            LuaCoreMainConfig.OptionDescriptor d = opts.get(i);
            int y = top + (i - scrollOffset) * ROW_H;
            int ctrlW = 110;
            int ctrlX = ctrlRight - ctrlW;
            Object cur = cfg.getValue(d.section(), d.key());
            String descTxt = optDesc(d);
            String conflictTxt = optConflict(d);
            Tooltip tip = Tooltip.create(Component.literal(
                    "§f" + descTxt
                            + (conflictTxt.isBlank() ? "" : "\n§e" + I18n.get("luacore.gui.global_config.conflicts_prefix") + " §7" + conflictTxt)));

            if (d.type() == LuaCoreMainConfig.OptionType.BOOLEAN) {
                boolean on = Boolean.TRUE.equals(cur);
                Button btn = Button.builder(boolComponent(on), b -> {
                    boolean next = !Boolean.TRUE.equals(cfg.getValue(d.section(), d.key()));
                    cfg.setValue(d.section(), d.key(), next);
                    b.setMessage(boolComponent(next));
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
                EditBox box = new EditBox(this.font, ctrlX, y, ctrlW, 20, Component.literal(optName(d)));
                box.setMaxLength(128);
                box.setValue(cur == null ? "" : String.valueOf(cur));
                box.setResponder(v -> cfg.setValue(d.section(), d.key(), v));
                box.setTooltip(tip);
                addRenderableWidget(box);
            }
        }

        int bottomY = this.height - 28;
        addRenderableWidget(Button.builder(Component.translatable("luacore.gui.global_config.btn.open_toml"), b ->
                        Util.getPlatform().openFile(cfg.configFile().toFile()))
                .bounds(pad, bottomY, 134, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("luacore.gui.common.reset_all"), b -> {
            cfg.resetToDefaults();
            rebuildRows();
        }).bounds(pad + 140, bottomY, 96, 20).build());

        addRenderableWidget(Button.builder(Component.literal("§a" + I18n.get("luacore.gui.common.save")), b -> {
            cfg.save();
            mod.applyMainConfigLive();
            LuaCoreToast.show(Component.literal("§a" + I18n.get("luacore.gui.global_config.toast.saved")),
                    Component.translatable("luacore.gui.global_config.toast.saved_sub"),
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
        g.fill(left - 6, top - 4, left - 5, bottomLimit + 4, 0xFF49527A);
        g.fill(left + panelW + 5, top - 4, left + panelW + 6, bottomLimit + 4, 0xFF49527A);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);

        int left = Math.max(16, this.width / 2 - 220);
        int panelW = Math.min(440, this.width - 32);
        int top = 50;
        int bottomLimit = this.height - 38;

        g.drawString(this.font, "§l" + this.title.getString(), left, 8, 0xFFFFFFFF, true);

        List<LuaCoreMainConfig.OptionDescriptor> opts = currentOptions();
        int visibleRows = Math.max(1, (bottomLimit - top) / ROW_H);
        int maxLabelW = panelW - 128;
        for (int i = scrollOffset; i < Math.min(opts.size(), scrollOffset + visibleRows); i++) {
            LuaCoreMainConfig.OptionDescriptor d = opts.get(i);
            int y = top + (i - scrollOffset) * ROW_H;
            String rawLbl = optName(d);
            String lbl = this.font.width(rawLbl) <= maxLabelW
                    ? rawLbl
                    : this.font.plainSubstrByWidth(rawLbl, Math.max(16, maxLabelW - 8)) + "...";
            g.drawString(this.font, lbl, left, y + 6, 0xFFEAEFF8, true);
        }

        if (opts.size() > visibleRows) {
            String hint = "§7" + (scrollOffset + 1) + "-" + Math.min(opts.size(), scrollOffset + visibleRows) + " / " + opts.size() + " ↕";
            g.drawString(this.font, hint, left + panelW - this.font.width(hint), 8, 0xFF9EA6C4, false);
        }

        scrollbar.render(g, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (scrollbar.mouseClicked(mouseX, mouseY, button)) {
            applyRowScrollFromScrollbar();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (scrollbar.mouseDragged(mouseX, mouseY, button)) {
            applyRowScrollFromScrollbar();
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (scrollbar.mouseReleased(mouseX, mouseY, button)) return true;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void applyRowScrollFromScrollbar() {
        int nextRow = Math.round((float) scrollbar.scroll() / ROW_H);
        if (nextRow != scrollOffset) {
            scrollOffset = nextRow;
            rebuildRows();
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int prev = scrollOffset;
        scrollOffset += (scrollY < 0 ? 1 : -1);
        List<LuaCoreMainConfig.OptionDescriptor> opts = currentOptions();
        int visibleRows = Math.max(1, ((this.height - 38) - 50) / ROW_H);
        scrollOffset = Math.max(0, Math.min(Math.max(0, opts.size() - visibleRows), scrollOffset));
        if (scrollOffset != prev) rebuildRows();
        return true;
    }

    private static Component boolComponent(boolean on) {
        return Component.literal(on ? "§a" + I18n.get("luacore.gui.common.on") : "§c" + I18n.get("luacore.gui.common.off"));
    }

    private static String optName(LuaCoreMainConfig.OptionDescriptor d) {
        String k = "luacore.config." + d.section() + "." + d.key();
        return I18n.exists(k) ? I18n.get(k) : d.displayName();
    }

    private static String optDesc(LuaCoreMainConfig.OptionDescriptor d) {
        String k = "luacore.config." + d.section() + "." + d.key() + ".desc";
        return I18n.exists(k) ? I18n.get(k) : d.description();
    }

    private static String optConflict(LuaCoreMainConfig.OptionDescriptor d) {
        String k = "luacore.config." + d.section() + "." + d.key() + ".conflict";
        return I18n.exists(k) ? I18n.get(k) : d.conflictHint();
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }
}
