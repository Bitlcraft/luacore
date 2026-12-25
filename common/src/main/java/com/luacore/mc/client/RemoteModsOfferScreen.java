package com.luacore.mc.client;

import com.luacore.mc.net.LanModSync;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Modal consent & live chunk-download progress screen shown to Player B when joining
 * a LAN world or Server that requires LuaCore mods not yet present (or with different SHA-256) on Client B.
 */
public final class RemoteModsOfferScreen extends Screen {
    private final LanModSync.PendingOfferState offer;
    private boolean downloading = false;
    private @Nullable LanModSync.DownloadProgress progress = null;
    private int scroll = 0;

    private Button acceptBtn;
    private Button declineBtn;

    public RemoteModsOfferScreen(LanModSync.PendingOfferState offer) {
        super(Component.literal("Требуются LuaCore-моды мира"));
        this.offer = offer;
    }

    public void updateProgress(LanModSync.DownloadProgress p) {
        this.progress = p;
    }

    @Override
    protected void init() {
        super.init();
        int cx = this.width / 2;
        int bottomY = this.height - 32;

        long kb = Math.max(1, offer.totalDownloadBytes() / 1024);
        String sizeLabel = kb >= 1024 ? String.format("%.1f МБ", kb / 1024.0) : (kb + " КБ");

        acceptBtn = Button.builder(Component.literal("§aСкачать и подключиться (" + sizeLabel + ")"), b -> {
            this.downloading = true;
            acceptBtn.active = false;
            acceptBtn.setMessage(Component.literal("§eЗагрузка модов..."));
            LanModSync.acceptPendingOfferOnClient(offer);
        }).bounds(cx - 190, bottomY, 210, 20).build();
        acceptBtn.active = !downloading;

        declineBtn = Button.builder(Component.literal("§cОтключиться"), b ->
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
        int panelW = Math.min(460, this.width - 36);
        int left = (this.width - panelW) / 2;
        int top = 44;
        int bottom = this.height - 72;
        g.fill(left, top, left + panelW, bottom, 0xDD131623);
        g.fill(left, top, left + panelW, top + 1, 0xFF5865F2);
        g.fill(left, bottom - 1, left + panelW, bottom, 0xFF3E4668);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);

        int panelW = Math.min(460, this.width - 36);
        int left = (this.width - panelW) / 2;
        int top = 44;
        int bottom = this.height - 72;

        g.drawCenteredString(this.font, "§b§lМир «" + offer.hostName() + "» требует LuaCore-моды", this.width / 2, 10, 0xFFFFFFFF);
        g.drawCenteredString(this.font, "§7Моды сохранятся в luacore/mods/ (при совпадении имени с другой версией — с суффиксом _XXXXXX)", this.width / 2, 24, 0xFFB8C0DC);

        g.enableScissor(left + 4, top + 4, left + panelW - 4, bottom - 4);
        int y = top + 8 - scroll;
        for (LanModSync.EvaluatedOfferEntry entry : offer.entries()) {
            var om = entry.offered();
            int rowH = 38;
            int rowBg = switch (entry.matchState()) {
                case MATCHED -> 0xFF1A2A20;
                case MISSING -> 0xFF1D2236;
                case HASH_MISMATCH_COLLISION -> 0xFF2D2518;
            };
            g.fill(left + 6, y, left + panelW - 6, y + rowH - 2, rowBg);

            String shortSha = om.sha256().length() >= 6 ? om.sha256().substring(0, 6) : om.sha256();
            long modKb = Math.max(1, om.sizeBytes() / 1024);
            g.drawString(this.font, "§l" + om.name() + " §r§7v" + om.version() + " #" + shortSha + " (" + modKb + " КБ)", left + 12, y + 4, 0xFFFFFFFF, true);

            String statusStr = switch (entry.matchState()) {
                case MATCHED -> "§a✓ Уже установлен (SHA-256 совпадает)";
                case MISSING -> "§b↓ Будет скачан в luacore/mods/" + om.id() + ".luamod";
                case HASH_MISMATCH_COLLISION -> "§e⚠ Другая версия (у вас " + entry.existingLocalVersion() + ") → сохранится с суффиксом _XXXXXX";
            };
            g.drawString(this.font, statusStr, left + 12, y + 15, 0xFFFFFFFF, false);

            String extra = "§7Автор: " + om.authors()
                    + (om.preferNative() ? "  §6⚡ Рекомендуется перезапуск (Native)" : "")
                    + (om.usesJavaBridge() ? "  §c[luacore.java ограничен]" : "");
            g.drawString(this.font, extra, left + 12, y + 25, 0xFFBBBBCC, false);

            y += rowH;
        }
        g.disableScissor();

        // Isolation notice & download progress bar
        int infoY = bottom + 6;
        if (offer.extraLocalModsCount() > 0) {
            g.drawCenteredString(this.font,
                    "§e🛡 Изоляция: ваши лишние локальные моды (" + offer.extraLocalModsCount() + " шт.) не будут работать в мире хоста.",
                    this.width / 2, infoY, 0xFFFFDD66);
        } else {
            g.drawCenteredString(this.font,
                    "§7🛡 Песочница LuaCore: удалённые моды изолированы и не имеют доступа к Java/файловой системе.",
                    this.width / 2, infoY, 0xFFAABBCC);
        }

        if (downloading) {
            int barW = Math.min(360, panelW);
            int barX = (this.width - barW) / 2;
            int barY = infoY + 14;
            g.fill(barX, barY, barX + barW, barY + 10, 0xFF202436);
            float frac = 0.05f;
            String label = "Ожидание потока от хоста...";
            if (progress != null) {
                float modStep = 1.0f / Math.max(1, progress.totalMods());
                float chunkFrac = (float) progress.chunkIndex() / Math.max(1, progress.totalChunks());
                frac = Math.min(1.0f, progress.modIndex() * modStep + chunkFrac * modStep);
                label = "Скачивание " + progress.currentModId() + " (" + (progress.modIndex() + 1) + "/" + progress.totalMods()
                        + ") — " + Math.max(1, progress.bytesReceived() / 1024) + " КБ";
            }
            g.fill(barX, barY, barX + (int) (barW * frac), barY + 10, 0xFF43B581);
            g.drawCenteredString(this.font, label, this.width / 2, barY + 1, 0xFFFFFFFF);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Math.max(0, scroll + (int) (-scrollY * 18));
        return true;
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(null);
    }
}
