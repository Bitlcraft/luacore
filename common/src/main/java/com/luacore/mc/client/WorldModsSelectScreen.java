package com.luacore.mc.client;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.platform.PlatformServices;
import com.luacore.runtime.modloader.LuaModContainer;
import com.luacore.runtime.modloader.LuaModManifest;
import com.luacore.runtime.modloader.SemverMatcher;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Per-World LuaCore Mod Selection Screen (opened from `CreateWorldScreen` via "LuaCore Mods...").
 *
 * Smart Hybrid World Scoping:
 *  - Defaults to inheriting all globally-enabled LuaCore mods
 *  - Lets the player disable any mod for this world OR enable a globally-disabled mod for this world
 *    (which activates immediately via LuaCore's Dual-Engine without restarting!)
 *  - Validates required Java & LuaCore dependencies live inside this menu
 *  - Saves selection into `<world>/luacore_world_mods.json` on world creation,
 *    and offers those exact mods to LAN players joining this world!
 */
public final class WorldModsSelectScreen extends Screen {
    private final @Nullable Screen parent;
    private final List<LuaModContainer> allMods = new ArrayList<>();
    private final Set<String> selectedKeys = new LinkedHashSet<>();
    private final UiScrollbar scrollbar = new UiScrollbar();

    private int listLeft, listTop, listWidth, listHeight;
    private static final int ROW_H = 34;

    public WorldModsSelectScreen(@Nullable Screen parent) {
        super(Component.translatable("luacore.gui.world_mods.title"));
        this.parent = parent;
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null) {
            allMods.addAll(mod.modManager().allMods());
            Set<String> pending = mod.worldModsStorage().pendingCreateWorldSelection();
            if (pending != null) {
                selectedKeys.addAll(pending);
            } else {
                for (LuaModContainer c : allMods) {
                    if (c.isRunnable() || c.isEnabled()) {
                        selectedKeys.add(c.uniqueKey());
                    }
                }
            }
        }
    }

    @Override
    protected void init() {
        super.init();
        int pad = 16;
        listWidth = Math.min(440, this.width - pad * 2);
        listLeft = (this.width - listWidth) / 2;
        listTop = 44;
        listHeight = this.height - listTop - 62;
        scrollbar.setBounds(listLeft + listWidth - UiScrollbar.BAR_WIDTH - 2, listTop + 3, listHeight - 6);
        scrollbar.setMetrics(Math.max(1, listHeight - 6), allMods.size() * ROW_H + 4);

        rebuildToolbar();
    }

    private void rebuildToolbar() {
        clearWidgets();
        int y1 = this.height - 52;
        int y2 = this.height - 28;
        int w3 = (listWidth - 8) / 3;

        addRenderableWidget(Button.builder(Component.translatable("luacore.gui.world_mods.btn.select_all"), b -> {
            selectedKeys.clear();
            Set<String> seenIds = new HashSet<>();
            for (LuaModContainer c : allMods) {
                if (seenIds.add(c.id())) selectedKeys.add(c.uniqueKey());
            }
        }).bounds(listLeft, y1, w3, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("luacore.gui.world_mods.btn.deselect_all"), b -> selectedKeys.clear())
                .bounds(listLeft + w3 + 4, y1, w3, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("luacore.gui.world_mods.btn.enable_deps"), b -> autoSelectDependencies())
                .bounds(listLeft + (w3 + 4) * 2, y1, listWidth - (w3 + 4) * 2, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("luacore.gui.world_mods.btn.default"), b -> {
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            if (mod != null) mod.worldModsStorage().clearPendingCreateWorldSelection();
            Minecraft.getInstance().setScreen(parent);
        }).bounds(listLeft, y2, 120, 20).build());

        addRenderableWidget(Button.builder(Component.literal("§a" + I18n.get("luacore.gui.world_mods.btn.save")), b -> {
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            if (mod != null) {
                mod.worldModsStorage().setPendingCreateWorldSelection(selectedKeys);
            }
            Minecraft.getInstance().setScreen(parent);
        }).bounds(listLeft + listWidth - 224, y2, 130, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
                .bounds(listLeft + listWidth - 90, y2, 90, 20).build());
    }

    private void autoSelectDependencies() {
        boolean changed = true;
        while (changed) {
            changed = false;
            for (LuaModContainer c : allMods) {
                if (!selectedKeys.contains(c.uniqueKey())) continue;
                for (LuaModManifest.DependencySpec dep : c.manifest().dependencies()) {
                    if (dep.optional() || "luacore".equals(dep.modId()) || "minecraft".equals(dep.modId())) continue;
                    if (PlatformServices.INSTANCE.isModLoaded(dep.modId())) continue;
                    for (LuaModContainer cand : allMods) {
                        if (cand.id().equals(dep.modId()) && !selectedKeys.contains(cand.uniqueKey())) {
                            selectedKeys.add(cand.uniqueKey());
                            changed = true;
                            break;
                        }
                    }
                }
            }
        }
    }

    private List<String> checkMissingDeps(LuaModContainer c) {
        List<String> missing = new ArrayList<>();
        for (LuaModManifest.DependencySpec dep : c.manifest().dependencies()) {
            if (dep.optional() || "luacore".equals(dep.modId()) || "minecraft".equals(dep.modId())) continue;
            if (PlatformServices.INSTANCE.isModLoaded(dep.modId())) {
                String v = PlatformServices.INSTANCE.getModVersion(dep.modId());
                if (!SemverMatcher.matches(v, dep.versionRange())) {
                    missing.add(I18n.get("luacore.gui.world_mods.dep_installed", dep.modId(), dep.versionRange(), v));
                }
                continue;
            }
            boolean foundSelected = false;
            for (LuaModContainer other : allMods) {
                if (selectedKeys.contains(other.uniqueKey()) && other.id().equals(dep.modId())
                        && SemverMatcher.matches(other.version(), dep.versionRange())) {
                    foundSelected = true;
                    break;
                }
            }
            if (!foundSelected) {
                missing.add(dep.modId() + " (" + dep.versionRange() + ")");
            }
        }
        return missing;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        g.fill(listLeft, listTop, listLeft + listWidth, listTop + listHeight, 0xCC121520);
        g.fill(listLeft, listTop, listLeft + listWidth, listTop + 1, 0xFF4C5785);
        g.fill(listLeft, listTop + listHeight - 1, listLeft + listWidth, listTop + listHeight, 0xFF4C5785);
        g.fill(listLeft, listTop, listLeft + 1, listTop + listHeight, 0xFF4C5785);
        g.fill(listLeft + listWidth - 1, listTop, listLeft + listWidth, listTop + listHeight, 0xFF4C5785);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(this.font, "§l" + I18n.get("luacore.gui.world_mods.title"), this.width / 2, 10, 0xFFFFFFFF);
        g.drawCenteredString(this.font, "§7" + I18n.get("luacore.gui.world_mods.subtitle"), this.width / 2, 24, 0xFFB8C0DC);

        int contentRight = listLeft + listWidth - UiScrollbar.RESERVED_RIGHT_PADDING;
        scrollbar.setMetrics(Math.max(1, listHeight - 6), allMods.size() * ROW_H + 4);

        if (allMods.isEmpty()) {
            g.drawCenteredString(this.font, "§7" + I18n.get("luacore.gui.world_mods.empty"), this.width / 2, listTop + 26, 0xFFAAAAAA);
        } else {
            g.enableScissor(listLeft + 2, listTop + 2, contentRight, listTop + listHeight - 2);
            int y = listTop + 4 - scrollbar.scroll();
            int rowRight = contentRight - 2;
            for (LuaModContainer c : allMods) {
                if (y + ROW_H >= listTop && y <= listTop + listHeight) {
                    boolean checked = selectedKeys.contains(c.uniqueKey());
                    List<String> missing = checked ? checkMissingDeps(c) : List.of();
                    boolean hovered = mouseX >= listLeft + 4 && mouseX <= rowRight
                            && mouseY >= y && mouseY < y + ROW_H - 2;
                    int bg = checked
                            ? (missing.isEmpty() ? 0xFF1E2D24 : 0xFF331D22)
                            : (hovered ? 0xFF1D2234 : 0xFF171A26);
                    g.fill(listLeft + 4, y, rowRight, y + ROW_H - 2, bg);

                    // Checkbox square
                    int cbX = listLeft + 10;
                    int cbY = y + 9;
                    g.fill(cbX, cbY, cbX + 14, cbY + 14, checked ? 0xFF43B581 : 0xFF2B3042);
                    g.drawCenteredString(this.font, checked ? "§f✓" : "", cbX + 7, cbY + 3, 0xFFFFFFFF);

                    int tx = cbX + 22;
                    int maxW = Math.max(60, rowRight - tx - 4);
                    String header = "§l" + c.name() + " §r§7v" + c.version() + " #" + c.shortHash();
                    g.drawString(this.font, trimText(header, maxW), tx, y + 4, 0xFFFFFFFF, true);

                    String modeTag;
                    int modeColor;
                    if (!checked) {
                        modeTag = I18n.get("luacore.gui.world_mods.status.disabled");
                        modeColor = 0xFF888E9F;
                    } else if (!missing.isEmpty()) {
                        modeTag = "⚠ " + I18n.get("luacore.gui.world_mods.status.missing", String.join(", ", missing));
                        modeColor = 0xFFFF6666;
                    } else if (c.isLoadedAtBoot()) {
                        modeTag = I18n.get("luacore.gui.world_mods.status.native");
                        modeColor = 0xFF66FF88;
                    } else {
                        modeTag = I18n.get("luacore.gui.world_mods.status.dynamic");
                        modeColor = 0xFFFFCC44;
                    }
                    g.drawString(this.font, trimText(modeTag, maxW), tx, y + 17, modeColor, false);
                }
                y += ROW_H;
            }
            g.disableScissor();
        }
        scrollbar.render(g, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (scrollbar.mouseClicked(mouseX, mouseY, button)) return true;

        int contentRight = listLeft + listWidth - UiScrollbar.RESERVED_RIGHT_PADDING;
        if (button == 0 && mouseX >= listLeft && mouseX <= contentRight
                && mouseY >= listTop && mouseY <= listTop + listHeight) {
            int idx = (int) (mouseY - listTop - 4 + scrollbar.scroll()) / ROW_H;
            if (idx >= 0 && idx < allMods.size()) {
                LuaModContainer c = allMods.get(idx);
                if (selectedKeys.contains(c.uniqueKey())) {
                    selectedKeys.remove(c.uniqueKey());
                } else {
                    for (LuaModContainer other : allMods) {
                        if (other.id().equals(c.id())) selectedKeys.remove(other.uniqueKey());
                    }
                    selectedKeys.add(c.uniqueKey());
                }
                return true;
            }
        }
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

    private String trimText(String s, int maxWidth) {
        if (s == null) return "";
        if (this.font.width(s) <= maxWidth) return s;
        return this.font.plainSubstrByWidth(s, Math.max(8, maxWidth - 8)) + "...";
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }
}
