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
 *  - Left scrollable mod list with custom PNG/Base64/Pixel-Art icons and exact colored status badges
 *    (Disabled, Enabled • Native, Enabled • Dynamic (restart), Active, Missing Dependency, Conflict, Error, Isolated)
 *  - Right 4-tab inspector: Description, Dependencies, Registered Content, Load Errors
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
    private int listScroll = 0;
    private int detailScroll = 0;
    private int activeTab = 0; // 0=Info, 1=Deps, 2=Content, 3=Errors

    private Button toggleBtn;
    private Button configBtn;
    private Button exportBtn;
    private Button[] tabButtons = new Button[4];

    private int listLeft, listTop, listWidth, listHeight;
    private int detailLeft, detailTop, detailWidth, detailHeight;
    private static final int ROW_HEIGHT = 36;

    public LuaModsScreen(@Nullable Screen parent, boolean inWorldMode) {
        super(Component.literal("LuaCore Mods"));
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

        this.searchBox = new EditBox(this.font, listLeft, 24, listWidth, 18, Component.literal("Search"));
        this.searchBox.setHint(Component.literal("Поиск модов..."));
        this.searchBox.setValue(searchQuery);
        this.searchBox.setResponder(q -> {
            this.searchQuery = q == null ? "" : q.trim();
            this.listScroll = 0;
            refreshList();
        });
        addRenderableWidget(searchBox);

        // 4 detail tabs (sized cleanly so zero text ever clips)
        String[] tabNames = {"Описание", "Завис.", "Контент", "Ошибки"};
        int tabGap = 3;
        int tabW = Math.max(48, (detailWidth - tabGap * 3) / 4);
        for (int i = 0; i < 4; i++) {
            final int tabIdx = i;
            int w = (i == 3) ? (detailWidth - (tabW + tabGap) * 3) : tabW;
            tabButtons[i] = Button.builder(Component.literal(tabNames[i]), b -> {
                this.activeTab = tabIdx;
                this.detailScroll = 0;
                updateActionButtons();
            }).bounds(detailLeft + i * (tabW + tabGap), 24, w, 18).build();
            addRenderableWidget(tabButtons[i]);
        }

        // Per-mod action bar at bottom of detail panel
        int actionY = detailTop + detailHeight - 24;
        int actW = Math.max(66, (detailWidth - 16) / 3);
        toggleBtn = Button.builder(Component.literal("Выключить"), b -> onToggleSelected())
                .bounds(detailLeft + 4, actionY, actW, 20).build();
        configBtn = Button.builder(Component.literal("Настроить"), b -> onConfigureSelected())
                .bounds(detailLeft + 8 + actW, actionY, actW, 20).build();
        exportBtn = Button.builder(Component.literal("В .luamod"), b -> onExportSelected())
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

        addRenderableWidget(Button.builder(Component.literal("Настройки LuaCore"), b ->
                        Minecraft.getInstance().setScreen(new LuaCoreGlobalConfigScreen(this)))
                .bounds(startX, bottomY, bw, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Папка модов"), b -> {
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            if (mod != null) Util.getPlatform().openFile(mod.folders().modsDir().toFile());
        }).bounds(startX + (bw + btnGap), bottomY, bw, 20).build());

        Button reloadBtn = Button.builder(Component.literal("Hot-Reload модов"), b -> {
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            if (mod != null) {
                mod.reloadAllModsFromGui();
                refreshList();
                LuaCoreToast.show(Component.literal("§aLuaCore Mods"),
                        Component.literal("Перезагружено модов: " + mod.modManager().activeMods().size()),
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
                        || c.status().ruLabel().toLowerCase(Locale.ROOT).contains(q)) {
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
        toggleBtn.setMessage(Component.literal(selectedMod.isEnabled() ? "§cВыключить" : "§aВключить"));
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
        String msg = next
                ? (selectedMod.manifest().preferNative()
                        ? "Включён (перезапуск для Native или Hot-Reload)"
                        : "Включён — нажмите Hot-Reload или перезапустите игру")
                : "Выключен (нажмите Hot-Reload или перезапустите)";
        LuaCoreToast.show(Component.literal(selectedMod.name()), Component.literal(msg),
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
            LuaCoreToast.show(Component.literal("§aУпаковано в .luamod!"),
                    Component.literal("luacore/exported/" + out.getFileName()),
                    new ItemStack(Items.CHEST), 4500L);
        } catch (Exception e) {
            LuaCoreToast.show(Component.literal("§cОшибка упаковки"),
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
        // Call super.render FIRST (runs renderBackground ONCE + renders buttons/inputs cleanly),
        // then render crisp unblurred header, mod list & details on top!
        super.render(g, mouseX, mouseY, partialTick);

        LuaCoreMod mod = LuaCoreMod.getOrNull();
        int total = mod != null ? mod.modManager().allMods().size() : 0;
        int active = mod != null ? mod.modManager().activeMods().size() : 0;
        int problems = mod != null ? mod.modManager().problemMods().size() : 0;

        // Header (right-aligned summary prevents any overlap with title!)
        g.drawString(this.font, "§lLuaCore Modloader §r§7v" + LuaCoreConstants.MOD_VERSION_FALLBACK, listLeft, 8, 0xFFFFFFFF, true);
        String summary = "Модов: §f" + total + "  §aАктивно: " + active + (problems > 0 ? "  §cПроблем: " + problems : "");
        g.drawString(this.font, summary, detailLeft + detailWidth - this.font.width(summary), 8, 0xFFCCCCCC, true);

        renderModList(g, mouseX, mouseY);
        renderDetails(g);
    }

    private void renderModList(GuiGraphics g, int mouseX, int mouseY) {
        if (filteredMods.isEmpty()) {
            int y = listTop + 20;
            for (FormattedCharSequence line : this.font.split(Component.literal("§7Моды в luacore/mods/ не найдены"), listWidth - 16)) {
                g.drawCenteredString(this.font, line, listLeft + listWidth / 2, y, 0xFFAAAAAA);
                y += 11;
            }
            return;
        }
        g.enableScissor(listLeft + 1, listTop + 1, listLeft + listWidth - 1, listTop + listHeight - 1);
        int y = listTop + 4 - listScroll;
        for (LuaModContainer c : filteredMods) {
            if (y + ROW_HEIGHT >= listTop && y <= listTop + listHeight) {
                boolean isSel = selectedMod != null && selectedMod.uniqueKey().equals(c.uniqueKey());
                boolean hovered = mouseX >= listLeft + 3 && mouseX <= listLeft + listWidth - 3 && mouseY >= y && mouseY < y + ROW_HEIGHT - 2;
                int bg = isSel ? 0xFF283152 : (hovered ? 0xFF1E2438 : 0xFF171A26);
                g.fill(listLeft + 3, y, listLeft + listWidth - 3, y + ROW_HEIGHT - 2, bg);
                if (isSel) {
                    g.fill(listLeft + 3, y, listLeft + 5, y + ROW_HEIGHT - 2, 0xFF7289DA);
                }

                // Icon 24x24
                renderModIcon(g, c, listLeft + 8, y + 5, 24);

                int tx = listLeft + 36;
                int maxW = listWidth - 42;
                String title = trimText(c.name(), maxW - 30);
                g.drawString(this.font, title, tx, y + 4, 0xFFFFFFFF, true);
                String ver = "v" + c.version();
                g.drawString(this.font, ver, listLeft + listWidth - 6 - this.font.width(ver), y + 4, 0xFF9EA6C4, false);

                // Status badge
                String badge = trimText(c.status().ruLabel(), maxW);
                g.drawString(this.font, badge, tx, y + 15, c.status().color(), false);

                // Source / hash line
                String meta = "#" + c.shortHash() + (c.isDownloadedFromServer() ? " • LAN" : (c.isArchive() ? " • .luamod" : ""));
                g.drawString(this.font, trimText(meta, maxW), tx, y + 25, 0xFF7D85A3, false);
            }
            y += ROW_HEIGHT;
        }
        g.disableScissor();
    }

    private void renderDetails(GuiGraphics g) {
        if (selectedMod == null) {
            g.drawCenteredString(this.font, "§7Выберите мод слева", detailLeft + detailWidth / 2, detailTop + 30, 0xFFAAAAAA);
            return;
        }
        int contentBottom = detailTop + detailHeight - 30;
        g.enableScissor(detailLeft + 2, detailTop + 2, detailLeft + detailWidth - 2, contentBottom);

        int x = detailLeft + 10;
        int y = detailTop + 10 - detailScroll;
        int textW = detailWidth - 20;

        if (activeTab == 0) {
            // Header with larger 32x32 icon
            renderModIcon(g, selectedMod, x, y, 32);
            g.drawString(this.font, "§l" + selectedMod.name(), x + 40, y + 2, 0xFFFFFFFF, true);
            g.drawString(this.font, "§7ID: §f" + selectedMod.id() + "   §7Версия: §f" + selectedMod.version()
                    + "   §7SHA-256: §b#" + selectedMod.shortHash(), x + 40, y + 14, 0xFFCCCCCC, false);
            g.drawString(this.font, "§7Статус: ", x + 40, y + 25, 0xFFCCCCCC, false);
            g.drawString(this.font, selectedMod.status().ruLabel(), x + 40 + this.font.width("Статус: "), y + 25, selectedMod.status().color(), false);
            y += 42;

            g.fill(x, y, x + textW, y + 1, 0xFF323954);
            y += 6;

            g.drawString(this.font, "§7Автор(ы): §f" + selectedMod.manifest().authorsString(), x, y, 0xFFFFFFFF, false);
            y += 12;
            String srcType = selectedMod.isLegacyWorkspace() ? "Корневая папка ./luacore/"
                    : (selectedMod.isArchive() ? "Архив: " + selectedMod.sourcePath().getFileName() : "Папка: " + selectedMod.sourcePath().getFileName());
            g.drawString(this.font, "§7Источник: §f" + srcType + " §7(" + Math.max(1, selectedMod.sizeBytes() / 1024) + " КБ)", x, y, 0xFFFFFFFF, false);
            y += 12;
            if (selectedMod.isDownloadedFromServer()) {
                g.drawString(this.font, "§e★ Скачан с сервера/LAN (luacore.java ограничен песочницей по умолчанию)", x, y, 0xFFFFDD66, false);
                y += 12;
            }
            if (selectedMod.manifest().preferNative()) {
                g.drawString(this.font, "§6⚡ Рекомендуется полная Native-инициализация (перезапуск после установки)", x, y, 0xFFFFBB44, false);
                y += 12;
            }
            if (!selectedMod.manifest().license().isBlank()) {
                g.drawString(this.font, "§7Лицензия: §f" + selectedMod.manifest().license(), x, y, 0xFFFFFFFF, false);
                y += 12;
            }
            y += 6;
            g.drawString(this.font, "§bОписание от автора:", x, y, 0xFF88AAFF, true);
            y += 12;
            String desc = selectedMod.manifest().description().isBlank()
                    ? "Автор не указал описание в luacore.mod.lua."
                    : selectedMod.manifest().description();
            for (FormattedCharSequence line : this.font.split(Component.literal(desc), textW)) {
                g.drawString(this.font, line, x, y, 0xFFE2E6F3, false);
                y += 10;
            }
        } else if (activeTab == 1) {
            g.drawString(this.font, "§bЗависимости мода:", x, y, 0xFF88AAFF, true);
            y += 14;
            if (selectedMod.manifest().dependencies().isEmpty()) {
                g.drawString(this.font, "§a✓ Внешние зависимости не требуются (работает автономно).", x, y, 0xFF77FF77, false);
                y += 14;
            } else {
                LuaCoreMod mod = LuaCoreMod.getOrNull();
                for (LuaModManifest.DependencySpec dep : selectedMod.manifest().dependencies()) {
                    boolean javaOk = PlatformServices.INSTANCE.isModLoaded(dep.modId());
                    var luaOpt = mod != null ? mod.modManager().findActiveById(dep.modId()) : Optional.<LuaModContainer>empty();
                    String ver = javaOk ? PlatformServices.INSTANCE.getModVersion(dep.modId())
                            : luaOpt.map(LuaModContainer::version).orElse(null);
                    boolean satisfied = ver != null && SemverMatcher.matches(ver, dep.versionRange());
                    String prefix = satisfied ? "§a✓ " : (dep.optional() ? "§e○ " : "§c✗ ");
                    String tag = dep.optional() ? " §7[опционально]" : " §c[ОБЯЗАТЕЛЬНО]";
                    String statusTxt = satisfied ? "§7(стоит v" + ver + ")" : (ver != null ? "§c(стоит v" + ver + ", нужен " + dep.versionRange() + ")" : "§c(не установлен / выключен)");
                    g.drawString(this.font, prefix + "§f" + dep.modId() + " §7" + dep.versionRange() + tag, x, y, 0xFFFFFFFF, false);
                    y += 10;
                    g.drawString(this.font, "   " + statusTxt + (dep.reason().isBlank() ? "" : " — " + dep.reason()), x, y, 0xFFCCCCCC, false);
                    y += 14;
                }
            }
            if (!selectedMod.conflictReasons().isEmpty()) {
                y += 6;
                g.drawString(this.font, "§cКонфликты:", x, y, 0xFFFF5555, true);
                y += 12;
                for (String cf : selectedMod.conflictReasons()) {
                    g.drawString(this.font, "§c✗ " + cf, x, y, 0xFFFF7777, false);
                    y += 11;
                }
            }
        } else if (activeTab == 2) {
            List<String> items = selectedMod.contentSummary();
            g.drawString(this.font, "§bЗарегистрированный контент (" + items.size() + "):", x, y, 0xFF88AAFF, true);
            y += 14;
            if (items.isEmpty()) {
                g.drawString(this.font, "§7Этот мод не регистрирует новых предметов/блоков (скрипты, рецепты, UI или аддон).", x, y, 0xFFAAAAAA, false);
            } else {
                for (String entry : items) {
                    g.drawString(this.font, "• " + entry, x, y, 0xFFE0E5F5, false);
                    y += 11;
                }
            }
        } else {
            List<String> errs = new ArrayList<>();
            errs.addAll(selectedMod.missingDependencies());
            errs.addAll(selectedMod.conflictReasons());
            errs.addAll(selectedMod.loadErrors());
            g.drawString(this.font, "§bДиагностика и ошибки (" + errs.size() + "):", x, y, 0xFF88AAFF, true);
            y += 14;
            if (errs.isEmpty()) {
                g.drawString(this.font, "§a✓ Ошибок загрузки и проблем с зависимостями нет!", x, y, 0xFF66FF66, false);
            } else {
                for (String err : errs) {
                    for (FormattedCharSequence line : this.font.split(Component.literal("✗ " + err), textW)) {
                        g.drawString(this.font, line, x, y, 0xFFFF6666, false);
                        y += 10;
                    }
                    y += 4;
                }
            }
        }

        g.disableScissor();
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
        if (button == 0 && mouseX >= listLeft && mouseX <= listLeft + listWidth
                && mouseY >= listTop && mouseY <= listTop + listHeight) {
            int relY = (int) (mouseY - listTop - 4 + listScroll);
            int idx = relY / ROW_HEIGHT;
            if (idx >= 0 && idx < filteredMods.size()) {
                selectedMod = filteredMods.get(idx);
                detailScroll = 0;
                updateActionButtons();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int delta = (int) (-scrollY * 18);
        if (mouseX >= listLeft && mouseX <= listLeft + listWidth && mouseY >= listTop && mouseY <= listTop + listHeight) {
            int maxScroll = Math.max(0, filteredMods.size() * ROW_HEIGHT - listHeight + 8);
            listScroll = Math.max(0, Math.min(maxScroll, listScroll + delta));
            return true;
        }
        if (mouseX >= detailLeft && mouseX <= detailLeft + detailWidth && mouseY >= detailTop && mouseY <= detailTop + detailHeight) {
            detailScroll = Math.max(0, detailScroll + delta);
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
