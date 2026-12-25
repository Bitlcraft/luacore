package com.luacore.mc.client;

import com.luacore.mc.LuaCoreMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * Crisp cross-loader LuaCore Toast notification (`luacore.client.toast(...)` and modloader alerts).
 */
public final class LuaCoreToast implements Toast {
    private final Component title;
    private final Component subtitle;
    private final ItemStack icon;
    private final long durationMs;
    private long firstRenderTime = -1L;

    public LuaCoreToast(Component title, Component subtitle, ItemStack icon, long durationMs) {
        this.title = title == null ? Component.literal("LuaCore") : title;
        this.subtitle = subtitle == null ? Component.empty() : subtitle;
        this.icon = icon == null ? ItemStack.EMPTY : icon;
        this.durationMs = Math.max(1500L, durationMs);
    }

    public static void show(Component title, Component subtitle, ItemStack icon, long durationMs) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null && !mod.mainConfig().enableToastNotifications) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        mc.execute(() -> mc.getToasts().addToast(new LuaCoreToast(title, subtitle, icon, durationMs)));
    }

    @Override
    public Visibility render(GuiGraphics graphics, ToastComponent toastComponent, long timeSinceLastVisible) {
        if (firstRenderTime < 0) firstRenderTime = timeSinceLastVisible;
        int w = width();
        int h = height();

        // Dark sleek framed panel with purple/indigo LuaCore accent bar
        graphics.fill(0, 0, w, h, 0xEE181A24);
        graphics.fill(0, 0, w, 1, 0xFF5865F2);
        graphics.fill(0, h - 1, w, h, 0xFF32364C);
        graphics.fill(0, 0, 3, h, 0xFF7289DA);
        graphics.fill(w - 1, 0, w, h, 0xFF32364C);

        int textX = 8;
        if (!icon.isEmpty()) {
            graphics.renderItem(icon, 8, (h - 16) / 2);
            textX = 30;
        }

        var font = toastComponent.getMinecraft().font;
        graphics.drawString(font, title, textX, 6, 0xFFFFFFFF, true);
        if (!subtitle.getString().isEmpty()) {
            graphics.drawString(font, subtitle, textX, 18, 0xFFC5CAE9, false);
        }

        return (timeSinceLastVisible - firstRenderTime) >= durationMs ? Visibility.HIDE : Visibility.SHOW;
    }

    @Override
    public int width() {
        return 190;
    }

    @Override
    public int height() {
        return 32;
    }
}
