package com.luacore.mc.client;

import com.luacore.mc.net.LanModSync;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Modal consent & live chunk-download progress screen shown to Player B when joining
 * a LAN world or Server that requires LuaCore mods not yet present (or with different SHA-256) on Client B.
 */
public final class RemoteModsOfferScreen extends Screen {
    private static final int ROW_H = 38;

    private final LanModSync.PendingOfferState offer;
    private boolean downloading = false;
    private @Nullable LanModSync.DownloadProgress progress = null;
    private final UiScrollbar scrollbar = new UiScrollbar();
    private int left, top, panelW, bottom;

    private Button acceptBtn;
    private Button declineBtn;

    public RemoteModsOfferScreen(LanModSync.PendingOfferState offer) {
        super(Component.translatable("luacore.gui.remote_offer.title"));
        this.offer = offer;
    }

    public void updateProgress(LanModSync.DownloadProgress p) {
        this.progress = p;
    }

    @Override
    protected void init() {
        super.init();
        this.panelW = Math.min(460, this.width - 36);
        this.left = (this.width - panelW) / 2;
        this.top = 44;
        this.bottom = this.height - 72;
        this.scrollbar.setBounds(left + panelW - UiScrollbar.BAR_WIDTH - 2, top + 3, Math.max(20, bottom - top - 6));
        this.scrollbar.setMetrics(Math.max(20, bottom - top - 8), offer.entries().size() * ROW_H + 8);

        int cx = this.width / 2;
        int bottomY = this.height - 32;

        long kb = Math.max(1, offer.totalDownloadBytes() / 1024);
        String sizeLabel = kb >= 1024
                ? I18n.get("luacore.gui.common.mb", String.format("%.1f", kb / 1024.0))
                : I18n.get("luacore.gui.common.kb", kb);

        acceptBtn = Button.builder(Component.literal("§a" + I18n.get("luacore.gui.remote_offer.btn.accept", sizeLabel)), b -> {
            this.downloading = true;
            acceptBtn.active = false;
            acceptBtn.setMessage(Component.literal("§e" + I18n.get("luacore.gui.remote_offer.btn.downloading")));
            LanModSync.acceptPendingOfferOnClient(offer);
        }).bounds(cx - 190, bottomY, 210, 20).build();
        acceptBtn.active = !downloading;

        declineBtn = Button.builder(Component.literal("§c" + I18n.get("luacore.gui.remote_offer.btn.decline")), b ->
                        LanModSync.declinePendingOfferOnClient(offer))
                .bounds(cx + 28, bottomY, 162, 20).build();

        addRenderableWidget(acceptBtn);
        addRenderableWidget(declineBtn);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        g.fill(left, top, left + panelW, bottom, 0xDD131623);
        g.fill(left, top, left + panelW, top + 1, 0xFF5865F2);
        g.fill(left, bottom - 1, left + panelW, bottom, 0xFF3E4668);
        g.fill(left, top, left + 1, bottom, 0xFF3E4668);
        g.fill(left + panelW - 1, top, left + panelW, bottom, 0xFF3E4668);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);

        g.drawCenteredString(this.font, "§b§l" + I18n.get("luacore.gui.remote_offer.header", offer.hostName()), this.width / 2, 10, 0xFFFFFFFF);
        g.drawCenteredString(this.font, "§7" + I18n.get("luacore.gui.remote_offer.subtitle"), this.width / 2, 24, 0xFFB8C0DC);

        int contentRight = left + panelW - UiScrollbar.RESERVED_RIGHT_PADDING;
        scrollbar.setMetrics(Math.max(20, bottom - top - 8), offer.entries().size() * ROW_H + 8);

        g.enableScissor(left + 4, top + 4, contentRight, bottom - 4);
        int y = top + 8 - scrollbar.scroll();
        int rowRight = contentRight - 2;
        int maxTextW = Math.max(60, rowRight - (left + 16));
        for (LanModSync.EvaluatedOfferEntry entry : offer.entries()) {
            var om = entry.offered();
            int rowBg = switch (entry.matchState()) {
                case MATCHED -> 0xFF1A2A20;
                case MISSING -> 0xFF1D2236;
                case HASH_MISMATCH_COLLISION -> 0xFF2D2518;
            };
            g.fill(left + 6, y, rowRight, y + ROW_H - 2, rowBg);

            String shortSha = om.sha256().length() >= 6 ? om.sha256().substring(0, 6) : om.sha256();
            long modKb = Math.max(1, om.sizeBytes() / 1024);
            String line1 = "§l" + om.name() + " §r§7v" + om.version() + " #" + shortSha + " (" + I18n.get("luacore.gui.common.kb", modKb) + ")";
            g.drawString(this.font, trimText(line1, maxTextW), left + 12, y + 4, 0xFFFFFFFF, true);

            String statusStr = switch (entry.matchState()) {
                case MATCHED -> "§a✓ " + I18n.get("luacore.gui.remote_offer.match.matched");
                case MISSING -> "§b↓ " + I18n.get("luacore.gui.remote_offer.match.missing", om.id());
                case HASH_MISMATCH_COLLISION -> "§e⚠ " + I18n.get("luacore.gui.remote_offer.match.collision", entry.existingLocalVersion());
            };
            g.drawString(this.font, trimText(statusStr, maxTextW), left + 12, y + 15, 0xFFFFFFFF, false);

            String extra = "§7" + I18n.get("luacore.gui.remote_offer.author", om.authors())
                    + (om.preferNative() ? "  §6⚡ " + I18n.get("luacore.gui.remote_offer.prefer_native") : "")
                    + (om.usesJavaBridge() ? "  §c" + I18n.get("luacore.gui.remote_offer.java_restricted") : "");
            g.drawString(this.font, trimText(extra, maxTextW), left + 12, y + 25, 0xFFBBBBCC, false);

            y += ROW_H;
        }
        g.disableScissor();
        scrollbar.render(g, mouseX, mouseY);

        // Isolation notice & download progress bar
        int infoY = bottom + 6;
        if (offer.extraLocalModsCount() > 0) {
            g.drawCenteredString(this.font,
                    "§e🛡 " + I18n.get("luacore.gui.remote_offer.isolation_extra", offer.extraLocalModsCount()),
                    this.width / 2, infoY, 0xFFFFDD66);
        } else {
            g.drawCenteredString(this.font,
                    "§7🛡 " + I18n.get("luacore.gui.remote_offer.sandbox_note"),
                    this.width / 2, infoY, 0xFFAABBCC);
        }

        if (downloading) {
            int barW = Math.min(360, panelW);
            int barX = (this.width - barW) / 2;
            int barY = infoY + 14;
            g.fill(barX, barY, barX + barW, barY + 10, 0xFF202436);
            float frac = 0.05f;
            String label = I18n.get("luacore.gui.remote_offer.waiting");
            if (progress != null) {
                float modStep = 1.0f / Math.max(1, progress.totalMods());
                float chunkFrac = (float) progress.chunkIndex() / Math.max(1, progress.totalChunks());
                frac = Math.min(1.0f, progress.modIndex() * modStep + chunkFrac * modStep);
                label = I18n.get("luacore.gui.remote_offer.downloading_mod",
                        progress.currentModId(),
                        progress.modIndex() + 1,
                        progress.totalMods(),
                        I18n.get("luacore.gui.common.kb", Math.max(1, progress.bytesReceived() / 1024)));
            }
            g.fill(barX, barY, barX + (int) (barW * frac), barY + 10, 0xFF43B581);
            g.drawCenteredString(this.font, label, this.width / 2, barY + 1, 0xFFFFFFFF);
        }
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

    private String trimText(String s, int maxWidth) {
        if (s == null) return "";
        if (this.font.width(s) <= maxWidth) return s;
        return this.font.plainSubstrByWidth(s, Math.max(8, maxWidth - 8)) + "...";
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(null);
    }
}
