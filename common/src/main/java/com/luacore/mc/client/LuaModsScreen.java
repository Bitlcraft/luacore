package com.luacore.mc.client;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.platform.PlatformServices;
import com.luacore.runtime.dsl.TextureDecoder;
import com.luacore.runtime.modloader.LuaModContainer;
import com.luacore.runtime.modloader.LuaModManifest;
import com.luacore.runtime.modloader.SemverMatcher;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Full Modloader-grade LuaCore Mod Manager Screen (opened from TitleScreen & PauseScreen).
 *
 * Features:
 *  - Live search by name, ID, author, or status
 *  - Left scrollable mod list with custom PNG/Base64/Pixel-Art icons, colored status badges & draggable right-side scrollbar
 *  - Right 4-tab inspector (Description, Dependencies, Registered Content, Load Errors) with word-wrapping,
 *    exact scroll bounds (zero infinite scroll!), and internal draggable right-side scrollbar
 *  - Enable/Disable toggle, Per-Mod Configure screen, One-click `.luamod` export,
 *    LuaCore Global Settings (`config/luacore.toml`), Open Mods Folder, and Hot-Reload Mods!
 */
public final class LuaModsScreen extends Screen {
    private static final Map<String, ResourceLocation> ICON_CACHE = new HashMap<>();

    private final @Nullable Screen parent;
    private final boolean inWorldMode;

    private EditBox searchBox;
    private String searchQuery = "";
    private List<LuaModContainer> filteredMods = new ArrayList<>();
    private @Nullable LuaModContainer selectedMod;
    private final UiScrollbar listScrollbar = new UiScrollbar();
    private final UiScrollbar detailScrollbar = new UiScrollbar();
    private int activeTab = 0; // 0=Info, 1=Deps, 2=Content, 3=Errors

    private Button toggleBtn;
    private Button configBtn;
    private Button exportBtn;
    private Button[] tabButtons = new Button[4];

    private int listLeft, listTop, listWidth, listHeight;
    private int detailLeft, detailTop, detailWidth, detailHeight;
    private static final int ROW_HEIGHT = 36;

    public LuaModsScreen(@Nullable Screen parent, boolean inWorldMode) {
        super(Component.translatable("luacore.gui.mods.title"));
        this.parent = parent;
        this.inWorldMode = inWorldMode;
    }

    @Override
    protected void init() {
        super.init();
        int pad = 10;
        this.listLeft = pad;
        this.listTop = 48;
        this.listWidth = Math.max(170, Math.min(250, (int) (this.width * 0.36)));
        this.listHeight = this.height - listTop - 38;

        this.detailLeft = listLeft + listWidth + 8;
        this.detailTop = 48;
        this.detailWidth = Math.max(200, this.width - detailLeft - pad);
        this.detailHeight = this.height - detailTop - 38;

        this.listScrollbar.setBounds(listLeft + listWidth - UiScrollbar.BAR_WIDTH - 2, listTop + 3, listHeight - 6);
        int detailViewportH = Math.max(20, detailHeight - 32);
        this.detailScrollbar.setBounds(detailLeft + detailWidth - UiScrollbar.BAR_WIDTH - 2, detailTop + 3, detailViewportH - 4);

        this.searchBox = new EditBox(this.font, listLeft, 24, listWidth, 18, Component.translatable("luacore.gui.mods.search_hint"));
        this.searchBox.setHint(Component.translatable("luacore.gui.mods.search_hint"));
        this.searchBox.setValue(searchQuery);
        this.searchBox.setResponder(q -> {
            this.searchQuery = q == null ? "" : q.trim();
            this.listScrollbar.reset();
            refreshList();
        });
        addRenderableWidget(searchBox);

        // 4 detail tabs (sized cleanly so zero text ever clips)
        String[] tabKeys = {
                "luacore.gui.mods.tab.info",
                "luacore.gui.mods.tab.deps",
                "luacore.gui.mods.tab.content",
                "luacore.gui.mods.tab.errors"
        };
        int tabGap = 3;
        int tabW = Math.max(48, (detailWidth - tabGap * 3) / 4);
        for (int i = 0; i < 4; i++) {
            final int tabIdx = i;
            int w = (i == 3) ? (detailWidth - (tabW + tabGap) * 3) : tabW;
            tabButtons[i] = Button.builder(Component.translatable(tabKeys[i]), b -> {
                this.activeTab = tabIdx;
                this.detailScrollbar.reset();
                updateActionButtons();
            }).bounds(detailLeft + i * (tabW + tabGap), 24, w, 18).build();
            addRenderableWidget(tabButtons[i]);
        }

        // Per-mod action bar at bottom of detail panel
        int actionY = detailTop + detailHeight - 24;
        int actW = Math.max(66, (detailWidth - 16) / 3);
        toggleBtn = Button.builder(Component.translatable("luacore.gui.mods.btn.disable"), b -> onToggleSelected())
                .bounds(detailLeft + 4, actionY, actW, 20).build();
        configBtn = Button.builder(Component.translatable("luacore.gui.mods.btn.configure"), b -> onConfigureSelected())
                .bounds(detailLeft + 8 + actW, actionY, actW, 20).build();
        exportBtn = Button.builder(Component.translatable("luacore.gui.mods.btn.export"), b -> onExportSelected())
                .bounds(detailLeft + 12 + actW * 2, actionY, Math.max(66, detailWidth - (16 + actW * 2)), 20).build();
        addRenderableWidget(toggleBtn);
        addRenderableWidget(configBtn);
        addRenderableWidget(exportBtn);

        // Bottom global toolbar
        int bottomY = this.height - 28;
        int btnGap = 5;
        int totalBottomW = this.width - pad * 2;
        int bw = Math.min(130, (totalBottomW - btnGap * 3) / 4);
        int startX = pad;

        addRenderableWidget(Button.builder(Component.translatable("luacore.gui.mods.btn.settings"), b ->
                        Minecraft.getInstance().setScreen(new LuaCoreGlobalConfigScreen(this)))
                .bounds(startX, bottomY, bw, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("luacore.gui.mods.btn.folder"), b -> {
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            if (mod != null) Util.getPlatform().openFile(mod.folders().modsDir().toFile());
        }).bounds(startX + (bw + btnGap), bottomY, bw, 20).build());

        Button reloadBtn = Button.builder(Component.translatable("luacore.gui.mods.btn.reload"), b -> {
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            if (mod != null) {
                mod.reloadAllModsFromGui();
                refreshList();
                LuaCoreToast.show(Component.literal("§a" + I18n.get("luacore.gui.mods.title")),
                        Component.translatable("luacore.gui.mods.toast.reloaded", mod.modManager().activeMods().size()),
                        new ItemStack(Items.NETHER_STAR), 3500L);
            }
        }).bounds(startX + (bw + btnGap) * 2, bottomY, bw, 20).build();
        reloadBtn.active = !inWorldMode;
        addRenderableWidget(reloadBtn);

        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(this.width - pad - bw, bottomY, bw, 20).build());

        refreshList();
    }

    private void refreshList() {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        filteredMods.clear();
        if (mod != null) {
            String q = searchQuery.toLowerCase(Locale.ROOT);
            for (LuaModContainer c : mod.modManager().allMods()) {
                if (q.isEmpty()
                        || c.name().toLowerCase(Locale.ROOT).contains(q)
                        || c.id().toLowerCase(Locale.ROOT).contains(q)
                        || c.manifest().authorsString().toLowerCase(Locale.ROOT).contains(q)
                        || statusLabel(c.status()).toLowerCase(Locale.ROOT).contains(q)) {
                    filteredMods.add(c);
                }
            }
        }
        if (selectedMod != null) {
            String prevKey = selectedMod.uniqueKey();
            selectedMod = filteredMods.stream().filter(m -> m.uniqueKey().equals(prevKey)).findFirst().orElse(null);
        }
        if (selectedMod == null && !filteredMods.isEmpty()) {
            selectedMod = filteredMods.get(0);
        }
        listScrollbar.setMetrics(Math.max(1, listHeight - 6), filteredMods.size() * ROW_HEIGHT + 4);
        updateActionButtons();
    }

    private void updateActionButtons() {
        for (int i = 0; i < tabButtons.length; i++) {
            tabButtons[i].active = (i != activeTab);
        }
        if (selectedMod == null) {
            toggleBtn.active = false;
            configBtn.active = false;
            exportBtn.active = false;
            return;
        }
        toggleBtn.setMessage(Component.literal(selectedMod.isEnabled()
                ? "§c" + I18n.get("luacore.gui.mods.btn.disable")
                : "§a" + I18n.get("luacore.gui.mods.btn.enable")));
        toggleBtn.active = !inWorldMode;
        configBtn.active = !selectedMod.manifest().configSchema().isEmpty();
        exportBtn.active = !selectedMod.isArchive() && !selectedMod.isLegacyWorkspace();
    }

    private void onToggleSelected() {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || selectedMod == null) return;
        boolean next = !selectedMod.isEnabled();
        mod.modManager().setModEnabled(selectedMod.uniqueKey(), next);
        mod.modManager().resolveStatusesAndOrder(PlatformServices.INSTANCE::isModLoaded, PlatformServices.INSTANCE::getModVersion);
        mod.mountActiveModPacks();
        refreshList();
        Component msg = next
                ? Component.translatable(selectedMod.manifest().preferNative()
                        ? "luacore.gui.mods.toast.enabled_native"
                        : "luacore.gui.mods.toast.enabled_dynamic")
                : Component.translatable("luacore.gui.mods.toast.disabled");
        LuaCoreToast.show(Component.literal(selectedMod.name()), msg,
                new ItemStack(next ? Items.LIME_DYE : Items.GRAY_DYE), 3500L);
    }

    private void onConfigureSelected() {
        if (selectedMod != null && !selectedMod.manifest().configSchema().isEmpty()) {
            Minecraft.getInstance().setScreen(new LuaModConfigScreen(this, selectedMod));
        }
    }

    private void onExportSelected() {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || selectedMod == null || selectedMod.isArchive() || selectedMod.isLegacyWorkspace()) return;
        try {
            byte[] bytes = selectedMod.exportToLuamodBytes();
            String safeVer = selectedMod.version().replaceAll("[^a-zA-Z0-9._-]", "_");
            Path out = mod.folders().exportedDir().resolve(selectedMod.id() + "-" + safeVer + ".luamod");
            Files.createDirectories(out.getParent());
            Files.write(out, bytes);
            LuaCoreToast.show(Component.literal("§a" + I18n.get("luacore.gui.mods.toast.exported")),
                    Component.literal("luacore/exported/" + out.getFileName()),
                    new ItemStack(Items.CHEST), 4500L);
        } catch (Exception e) {
            LuaCoreToast.show(Component.literal("§c" + I18n.get("luacore.gui.mods.toast.export_error")),
                    Component.literal(String.valueOf(e.getMessage())),
                    new ItemStack(Items.BARRIER), 4500L);
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        // Draw dark framed panels BEFORE widgets & text so MC 1.21.1's blur only blurs the world/panorama behind!
        drawPanel(g, listLeft, listTop, listWidth, listHeight, 0xCC12141E, 0xFF3A4160);
        drawPanel(g, detailLeft, detailTop, detailWidth, detailHeight, 0xCC151824, 0xFF49527A);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);

        LuaCoreMod mod = LuaCoreMod.getOrNull();
        int total = mod != null ? mod.modManager().allMods().size() : 0;
        int active = mod != null ? mod.modManager().activeMods().size() : 0;
        int problems = mod != null ? mod.modManager().problemMods().size() : 0;

        // Header (right-aligned summary prevents any overlap with title!)
        g.drawString(this.font, "§l" + I18n.get("luacore.gui.mods.header") + " §r§7v" + LuaCoreConstants.MOD_VERSION_FALLBACK, listLeft, 8, 0xFFFFFFFF, true);
        String summary = problems > 0
                ? I18n.get("luacore.gui.mods.summary.problems", total, active, problems)
                : I18n.get("luacore.gui.mods.summary", total, active);
        g.drawString(this.font, summary, detailLeft + detailWidth - this.font.width(summary), 8, 0xFFCCCCCC, true);

        renderModList(g, mouseX, mouseY);
        renderDetails(g, mouseX, mouseY);
    }

    private void renderModList(GuiGraphics g, int mouseX, int mouseY) {
        int contentAreaRight = listLeft + listWidth - UiScrollbar.RESERVED_RIGHT_PADDING;
        listScrollbar.setMetrics(Math.max(1, listHeight - 6), filteredMods.size() * ROW_HEIGHT + 4);

        if (filteredMods.isEmpty()) {
            int y = listTop + 20;
            for (FormattedCharSequence line : this.font.split(Component.literal("§7" + I18n.get("luacore.gui.mods.empty")), listWidth - 20)) {
                g.drawCenteredString(this.font, line, listLeft + (listWidth - UiScrollbar.RESERVED_RIGHT_PADDING) / 2, y, 0xFFAAAAAA);
                y += 11;
            }
            listScrollbar.render(g, mouseX, mouseY);
            return;
        }

        g.enableScissor(listLeft + 1, listTop + 1, contentAreaRight, listTop + listHeight - 1);
        int y = listTop + 4 - listScrollbar.scroll();
        int rowRight = contentAreaRight - 2;
        for (LuaModContainer c : filteredMods) {
            if (y + ROW_HEIGHT >= listTop && y <= listTop + listHeight) {
                boolean isSel = selectedMod != null && selectedMod.uniqueKey().equals(c.uniqueKey());
                boolean hovered = mouseX >= listLeft + 3 && mouseX <= rowRight && mouseY >= y && mouseY < y + ROW_HEIGHT - 2;
                int bg = isSel ? 0xFF283152 : (hovered ? 0xFF1E2438 : 0xFF171A26);
                g.fill(listLeft + 3, y, rowRight, y + ROW_HEIGHT - 2, bg);
                if (isSel) {
                    g.fill(listLeft + 3, y, listLeft + 5, y + ROW_HEIGHT - 2, 0xFF7289DA);
                }

                // Icon 24x24
                renderModIcon(g, c, listLeft + 8, y + 5, 24);

                int tx = listLeft + 36;
                int availW = Math.max(40, rowRight - tx - 4);
                String ver = "v" + c.version();
                int verW = this.font.width(ver);
                String title = trimText(c.name(), Math.max(24, availW - verW - 4));
                g.drawString(this.font, title, tx, y + 4, 0xFFFFFFFF, true);
                g.drawString(this.font, ver, rowRight - 4 - verW, y + 4, 0xFF9EA6C4, false);

                // Status badge
                String badge = trimText(statusLabel(c.status()), availW);
                g.drawString(this.font, badge, tx, y + 15, c.status().color(), false);

                // Source / hash line
                String meta = "#" + c.shortHash() + (c.isDownloadedFromServer() ? " • LAN" : (c.isArchive() ? " • .luamod" : ""));
                g.drawString(this.font, trimText(meta, availW), tx, y + 25, 0xFF7D85A3, false);
            }
            y += ROW_HEIGHT;
        }
        g.disableScissor();
        listScrollbar.render(g, mouseX, mouseY);
    }

    private void renderDetails(GuiGraphics g, int mouseX, int mouseY) {
        int contentBottom = detailTop + detailHeight - 30;
        int viewportH = Math.max(20, contentBottom - (detailTop + 4));
        int contentRight = detailLeft + detailWidth - UiScrollbar.RESERVED_RIGHT_PADDING;
        int textW = Math.max(60, contentRight - (detailLeft + 12));

        if (selectedMod == null) {
            detailScrollbar.setMetrics(viewportH, 0);
            g.drawCenteredString(this.font, "§7" + I18n.get("luacore.gui.mods.select_hint"), detailLeft + detailWidth / 2, detailTop + 30, 0xFFAAAAAA);
            detailScrollbar.render(g, mouseX, mouseY);
            return;
        }

        // First measure exact content height for the active tab so detailScroll is ALWAYS clamped strictly to [0, maxScroll]!
        int totalContentH = layoutOrDrawDetails(null, detailLeft + 10, 0, textW);
        detailScrollbar.setMetrics(viewportH, totalContentH);

        g.enableScissor(detailLeft + 2, detailTop + 2, contentRight, contentBottom);
        layoutOrDrawDetails(g, detailLeft + 10, detailTop + 10 - detailScrollbar.scroll(), textW);
        g.disableScissor();

        detailScrollbar.render(g, mouseX, mouseY);
    }

    /**
     * Unified measure + render pass for ALL 4 right-hand detail tabs.
     * When {@code g == null}, returns the exact vertical height in pixels without drawing anything.
     * Guarantees 100% pixel-exact scroll bounds and zero horizontal text clipping!
     */
    private int layoutOrDrawDetails(@Nullable GuiGraphics g, int x, int startY, int textW) {
        int y = startY;
        if (selectedMod == null) return 0;

        if (activeTab == 0) {
            // Header with 32x32 icon and cleanly wrapped metadata
            int hx = x + 40;
            int hw = Math.max(40, textW - 40);
            int hy = y;
            if (g != null) {
                renderModIcon(g, selectedMod, x, y, 32);
            }
            hy = drawWrapped(g, "§l" + selectedMod.name(), hx, hy, hw, 0xFFFFFFFF, true, 11);
            hy = drawWrapped(g, "§7ID: §f" + selectedMod.id() + "  §7v§f" + selectedMod.version() + "  §b#" + selectedMod.shortHash(),
                    hx, hy, hw, 0xFFCCCCCC, false, 10);
            hy = drawWrapped(g, "§7" + I18n.get("luacore.gui.mods.detail.status", statusColorCode(selectedMod.status()) + statusLabel(selectedMod.status())),
                    hx, hy, hw, 0xFFCCCCCC, false, 10);
            y = Math.max(y + 38, hy + 4);

            if (g != null) {
                g.fill(x, y, x + textW, y + 1, 0xFF323954);
            }
            y += 6;

            y = drawWrapped(g, "§7" + I18n.get("luacore.gui.mods.detail.authors", selectedMod.manifest().authorsString()), x, y, textW, 0xFFFFFFFF, false, 11);
            String srcType = selectedMod.isLegacyWorkspace()
                    ? I18n.get("luacore.gui.mods.detail.source.legacy")
                    : (selectedMod.isArchive()
                            ? I18n.get("luacore.gui.mods.detail.source.archive", selectedMod.sourcePath().getFileName())
                            : I18n.get("luacore.gui.mods.detail.source.folder", selectedMod.sourcePath().getFileName()));
            String sizeStr = I18n.get("luacore.gui.common.kb", Math.max(1, selectedMod.sizeBytes() / 1024));
            y = drawWrapped(g, "§7" + I18n.get("luacore.gui.mods.detail.source", srcType, sizeStr),
                    x, y, textW, 0xFFFFFFFF, false, 11);

            if (selectedMod.isDownloadedFromServer()) {
                y = drawWrapped(g, "§e★ " + I18n.get("luacore.gui.mods.detail.remote_notice"),
                        x, y, textW, 0xFFFFDD66, false, 11);
            }
            if (selectedMod.status() == LuaModContainer.Status.ENABLED_DYNAMIC) {
                y = drawWrapped(g, "§6⚡ " + I18n.get("luacore.gui.mods.detail.dynamic_notice"),
                        x, y, textW, 0xFFFFBB44, false, 11);
            } else if (selectedMod.status() == LuaModContainer.Status.ENABLED_NATIVE && selectedMod.manifest().preferNative()) {
                y = drawWrapped(g, "§a✓ " + I18n.get("luacore.gui.mods.detail.native_notice"),
                        x, y, textW, 0xFF66FF88, false, 11);
            }
            if (!selectedMod.manifest().license().isBlank()) {
                y = drawWrapped(g, "§7" + I18n.get("luacore.gui.mods.detail.license", selectedMod.manifest().license()), x, y, textW, 0xFFFFFFFF, false, 11);
            }
            y += 5;
            y = drawWrapped(g, "§b" + I18n.get("luacore.gui.mods.detail.description_header"), x, y, textW, 0xFF88AAFF, true, 12);
            String desc = selectedMod.manifest().description().isBlank()
                    ? I18n.get("luacore.gui.mods.detail.no_description")
                    : selectedMod.manifest().description();
            y = drawWrapped(g, desc, x, y, textW, 0xFFE2E6F3, false, 10);
        } else if (activeTab == 1) {
            y = drawWrapped(g, "§b" + I18n.get("luacore.gui.mods.deps.header"), x, y, textW, 0xFF88AAFF, true, 14);
            if (selectedMod.manifest().dependencies().isEmpty()) {
                y = drawWrapped(g, "§a✓ " + I18n.get("luacore.gui.mods.deps.none"), x, y, textW, 0xFF77FF77, false, 12);
            } else {
                LuaCoreMod mod = LuaCoreMod.getOrNull();
                for (LuaModManifest.DependencySpec dep : selectedMod.manifest().dependencies()) {
                    boolean javaOk = PlatformServices.INSTANCE.isModLoaded(dep.modId());
                    var luaOpt = mod != null ? mod.modManager().findActiveById(dep.modId()) : Optional.<LuaModContainer>empty();
                    String ver = javaOk ? PlatformServices.INSTANCE.getModVersion(dep.modId())
                            : luaOpt.map(LuaModContainer::version).orElse(null);
                    boolean satisfied = ver != null && SemverMatcher.matches(ver, dep.versionRange());
                    String prefix = satisfied ? "§a✓ " : (dep.optional() ? "§e○ " : "§c✗ ");
                    String tag = dep.optional()
                            ? " §7" + I18n.get("luacore.gui.mods.deps.optional")
                            : " §c" + I18n.get("luacore.gui.mods.deps.required");
                    String statusTxt = satisfied
                            ? "§7" + I18n.get("luacore.gui.mods.deps.installed", ver)
                            : (ver != null
                                    ? "§c" + I18n.get("luacore.gui.mods.deps.wrong_version", ver, dep.versionRange())
                                    : "§c" + I18n.get("luacore.gui.mods.deps.missing"));
                    y = drawWrapped(g, prefix + "§f" + dep.modId() + " §7" + dep.versionRange() + tag, x, y, textW, 0xFFFFFFFF, false, 10);
                    y = drawWrapped(g, "   " + statusTxt + (dep.reason().isBlank() ? "" : " — " + dep.reason()), x, y, textW, 0xFFCCCCCC, false, 11);
                    y += 3;
                }
            }
            if (!selectedMod.conflictReasons().isEmpty()) {
                y += 5;
                y = drawWrapped(g, "§c" + I18n.get("luacore.gui.mods.deps.conflicts"), x, y, textW, 0xFFFF5555, true, 12);
                for (String cf : selectedMod.conflictReasons()) {
                    y = drawWrapped(g, "§c✗ " + cf, x, y, textW, 0xFFFF7777, false, 11);
                }
            }
        } else if (activeTab == 2) {
            List<String> items = selectedMod.contentSummary();
            y = drawWrapped(g, "§b" + I18n.get("luacore.gui.mods.content.header", items.size()), x, y, textW, 0xFF88AAFF, true, 14);
            if (items.isEmpty()) {
                y = drawWrapped(g, "§7" + I18n.get("luacore.gui.mods.content.empty"), x, y, textW, 0xFFAAAAAA, false, 11);
            } else {
                for (String entry : items) {
                    y = drawWrapped(g, "• " + entry, x, y, textW, 0xFFE0E5F5, false, 11);
                }
            }
        } else {
            List<String> errs = new ArrayList<>();
            errs.addAll(selectedMod.missingDependencies());
            errs.addAll(selectedMod.conflictReasons());
            errs.addAll(selectedMod.loadErrors());
            y = drawWrapped(g, "§b" + I18n.get("luacore.gui.mods.errors.header", errs.size()), x, y, textW, 0xFF88AAFF, true, 14);
            if (errs.isEmpty()) {
                y = drawWrapped(g, "§a✓ " + I18n.get("luacore.gui.mods.errors.none"), x, y, textW, 0xFF66FF66, false, 12);
            } else {
                for (String err : errs) {
                    y = drawWrapped(g, "✗ " + err, x, y, textW, 0xFFFF6666, false, 10);
                    y += 4;
                }
            }
        }
        return (y - startY) + 12;
    }

    static String statusLabel(LuaModContainer.Status status) {
        return I18n.exists(status.translationKey()) ? I18n.get(status.translationKey()) : status.enLabel();
    }

    private int drawWrapped(@Nullable GuiGraphics g, String text, int x, int y, int maxW, int color, boolean shadow, int lineStep) {
        List<FormattedCharSequence> lines = this.font.split(Component.literal(text), Math.max(30, maxW));
        if (lines.isEmpty()) return y + lineStep;
        for (FormattedCharSequence line : lines) {
            if (g != null) {
                g.drawString(this.font, line, x, y, color, shadow);
            }
            y += lineStep;
        }
        return y;
    }

    private static String statusColorCode(LuaModContainer.Status status) {
        return switch (status) {
            case ENABLED_NATIVE -> "§a";
            case ENABLED_DYNAMIC -> "§6";
            case ENABLED_SCRIPT_ONLY -> "§b";
            case MISSING_DEPENDENCY, CONFLICT, ERROR -> "§c";
            default -> "§7";
        };
    }

    private void renderModIcon(GuiGraphics g, LuaModContainer mod, int x, int y, int size) {
        ResourceLocation tex = resolveModIcon(mod);
        if (tex != null) {
            g.blit(tex, x, y, 0, 0, size, size, size, size);
            return;
        }
        // Stylish colored monogram tile when mod has no PNG icon
        int hash = mod.id().hashCode();
        int r = 70 + Math.abs(hash % 110);
        int gr = 70 + Math.abs((hash / 31) % 110);
        int b = 110 + Math.abs((hash / 997) % 120);
        int bg = 0xFF000000 | (r << 16) | (gr << 8) | b;
        g.fill(x, y, x + size, y + size, bg);
        g.fill(x, y, x + size, y + 1, 0x66FFFFFF);
        String letter = mod.name().isEmpty() ? "L" : mod.name().substring(0, 1).toUpperCase(Locale.ROOT);
        g.drawCenteredString(this.font, "§l" + letter, x + size / 2, y + (size - 8) / 2, 0xFFFFFFFF);
    }

    @Nullable
    private static ResourceLocation resolveModIcon(LuaModContainer mod) {
        String key = mod.uniqueKey();
        if (ICON_CACHE.containsKey(key)) return ICON_CACHE.get(key);
        byte[] png = null;
        if (!mod.manifest().icon().isBlank()) {
            png = mod.readFileBytes(mod.manifest().icon()).orElse(null);
        } else if (!mod.manifest().iconBase64().isBlank()) {
            try {
                png = TextureDecoder.decodeBase64Png(mod.manifest().iconBase64());
            } catch (Exception ignored) {
            }
        } else if (!mod.manifest().iconPixels().isEmpty() && !mod.manifest().iconPalette().isEmpty()) {
            try {
                png = TextureDecoder.renderPixelArtPng(mod.manifest().iconPalette(), mod.manifest().iconPixels());
            } catch (Exception ignored) {
            }
        } else {
            png = mod.readFileBytes("icon.png").orElse(null);
        }
        if (png == null) {
            ICON_CACHE.put(key, null);
            return null;
        }
        try {
            NativeImage img = NativeImage.read(new ByteArrayInputStream(png));
            DynamicTexture dt = new DynamicTexture(img);
            ResourceLocation rl = Minecraft.getInstance().getTextureManager()
                    .register("luacore_mod_icon_" + mod.id().replaceAll("[^a-z0-9_]", "_") + "_" + mod.shortHash(), dt);
            ICON_CACHE.put(key, rl);
            return rl;
        } catch (Exception e) {
            ICON_CACHE.put(key, null);
            return null;
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (listScrollbar.mouseClicked(mouseX, mouseY, button)) return true;
        if (detailScrollbar.mouseClicked(mouseX, mouseY, button)) return true;

        int contentAreaRight = listLeft + listWidth - UiScrollbar.RESERVED_RIGHT_PADDING;
        if (button == 0 && mouseX >= listLeft && mouseX <= contentAreaRight
                && mouseY >= listTop && mouseY <= listTop + listHeight) {
            int relY = (int) (mouseY - listTop - 4 + listScrollbar.scroll());
            int idx = relY / ROW_HEIGHT;
            if (idx >= 0 && idx < filteredMods.size()) {
                selectedMod = filteredMods.get(idx);
                detailScrollbar.reset();
                updateActionButtons();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (listScrollbar.mouseDragged(mouseX, mouseY, button)) return true;
        if (detailScrollbar.mouseDragged(mouseX, mouseY, button)) return true;
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        boolean handled = listScrollbar.mouseReleased(mouseX, mouseY, button);
        handled |= detailScrollbar.mouseReleased(mouseX, mouseY, button);
        if (handled) return true;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int delta = (int) (-scrollY * 18);
        if (mouseX >= listLeft && mouseX <= listLeft + listWidth && mouseY >= listTop && mouseY <= listTop + listHeight) {
            listScrollbar.scrollBy(delta);
            return true;
        }
        if (mouseX >= detailLeft && mouseX <= detailLeft + detailWidth && mouseY >= detailTop && mouseY <= detailTop + detailHeight) {
            detailScrollbar.scrollBy(delta);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }

    private String trimText(String s, int maxWidth) {
        if (s == null) return "";
        if (this.font.width(s) <= maxWidth) return s;
        String cut = this.font.plainSubstrByWidth(s, Math.max(8, maxWidth - 8));
        return cut + "...";
    }

    private static void drawPanel(GuiGraphics g, int x, int y, int w, int h, int bg, int border) {
        g.fill(x, y, x + w, y + h, bg);
        g.fill(x, y, x + w, y + 1, border);
        g.fill(x, y + h - 1, x + w, y + h, border);
        g.fill(x, y, x + 1, y + h, border);
        g.fill(x + w - 1, y, x + w, y + h, border);
    }
}
