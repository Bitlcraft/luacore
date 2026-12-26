package com.luacore.mc.client;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.TextBridge;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.vm.LuaUtf8;
import com.luacore.runtime.vm.LuaValueCodec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.squiddev.cobalt.*;
import org.squiddev.cobalt.function.LibFunction;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Full standalone custom client GUI Screen defined completely in Lua via `luacore.screens.register(id, spec)`.
 * Enables modloader-grade custom screens: encyclopedias, skill trees, quest logs, custom main menus, settings!
 */
public final class LuaCustomScreen extends Screen {
    private final String screenId;
    private final LuaTable spec;
    private final @Nullable Screen parent;
    private final @Nullable LuaValue openParams;
    private final Map<String, EditBox> inputs = new LinkedHashMap<>();

    public LuaCustomScreen(String screenId, LuaTable spec, @Nullable Screen parent, @Nullable LuaValue openParams) {
        super(extractTitle(spec, screenId));
        this.screenId = screenId;
        this.spec = spec;
        this.parent = parent;
        this.openParams = openParams;
    }

    private static Component extractTitle(LuaTable spec, String fallback) {
        LuaValue tv = spec.rawget("title");
        return tv.isNil() ? Component.literal(fallback) : safeText(tv, fallback);
    }

    private static Component safeText(LuaValue v, String fallback) {
        if (v == null || v.isNil()) return Component.literal(fallback);
        try {
            return TextBridge.fromLua(v);
        } catch (LuaError e) {
            return Component.literal(fallback);
        }
    }

    private static boolean optBoolSafe(LuaTable t, String key, boolean fallback) {
        return LuaValueCodec.optBool(t, key, fallback);
    }

    @Override
    protected void init() {
        super.init();
        inputs.clear();
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return;

        int panelW = LuaValueCodec.optInt(spec, "width", Math.min(340, this.width - 40));
        int panelH = LuaValueCodec.optInt(spec, "height", Math.min(220, this.height - 40));
        int left = (this.width - panelW) / 2;
        int top = (this.height - panelH) / 2;

        // Declarative widgets array
        boolean hasCustomButton = false;
        LuaValue widgetsVal = spec.rawget("widgets");
        if (widgetsVal instanceof LuaTable wt) {
            for (int i = 1; i <= wt.length(); i++) {
                LuaValue item = wt.rawget(i);
                if (!(item instanceof LuaTable w)) continue;
                String kind = LuaValueCodec.optString(w, "type", "button").toLowerCase();
                boolean abs = optBoolSafe(w, "absolute", false);
                int x = LuaValueCodec.optInt(w, "x", 10) + (abs ? 0 : left);
                int y = LuaValueCodec.optInt(w, "y", 10) + (abs ? 0 : top);
                int bw = LuaValueCodec.optInt(w, "w", LuaValueCodec.optInt(w, "width", 100));
                int bh = LuaValueCodec.optInt(w, "h", LuaValueCodec.optInt(w, "height", 20));

                if ("button".equals(kind)) {
                    hasCustomButton = true;
                    Component txt = safeText(w.rawget("text"), "Button");
                    LuaValue onClick = w.rawget("on_click");
                    String wid = LuaValueCodec.optString(w, "id", "btn_" + i);
                    Button.Builder builder = Button.builder(txt, btn -> {
                        if (onClick instanceof LuaFunction fn) {
                            invokeLuaCallback(mod, "on_click:" + wid, fn, buildScreenContext(0, 0));
                        }
                    }).bounds(x, y, bw, bh);
                    LuaValue tt = w.rawget("tooltip");
                    if (!tt.isNil()) builder.tooltip(Tooltip.create(safeText(tt, "")));
                    addRenderableWidget(builder.build());
                } else if ("input".equals(kind) || "textbox".equals(kind)) {
                    String wid = LuaValueCodec.optString(w, "id", "input_" + i);
                    EditBox box = new EditBox(this.font, x, y, bw, bh, Component.literal(wid));
                    box.setMaxLength(LuaValueCodec.optInt(w, "max_length", 128));
                    box.setValue(LuaValueCodec.optString(w, "default", ""));
                    inputs.put(wid, box);
                    addRenderableWidget(box);
                }
            }
        }

        // Only auto-add a fallback "Done" button when `show_close_button` is explicitly true, OR when
        // omitted and the screen defines no buttons of its own (avoids colliding with custom layouts & hints!).
        LuaValue showCloseVal = spec.rawget("show_close_button");
        boolean showFallbackDone = showCloseVal.isNil() ? !hasCustomButton : showCloseVal.toBoolean();
        if (showFallbackDone) {
            addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                    .bounds(left + panelW / 2 - 50, top + panelH - 26, 100, 20).build());
        }

        // Fire optional on_open(ctx)
        LuaValue onOpen = spec.rawget("on_open");
        if (onOpen instanceof LuaFunction fn) {
            invokeLuaCallback(mod, "on_open", fn, buildScreenContext(0, 0));
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);

        int panelW = LuaValueCodec.optInt(spec, "width", Math.min(340, this.width - 40));
        int panelH = LuaValueCodec.optInt(spec, "height", Math.min(220, this.height - 40));
        int left = (this.width - panelW) / 2;
        int top = (this.height - panelH) / 2;

        // Background panel or custom texture drawn BEFORE widgets & text so MC 1.21.1 never blurs them!
        String bgTex = LuaValueCodec.optString(spec, "background_texture", "");
        if (!bgTex.isBlank()) {
            ResourceLocation rl = LuaCoreConstants.parseId(bgTex);
            graphics.blit(rl, left, top, 0, 0, panelW, panelH, panelW, panelH);
        } else {
            int bgColor = TextBridge.parseColorInt(LuaValueCodec.optString(spec, "background_color", "#E6161822"), 0xE6161822);
            if ((bgColor & 0xFF000000) == 0) bgColor |= 0xE6000000;
            graphics.fill(left, top, left + panelW, top + panelH, bgColor);
            graphics.fill(left, top, left + panelW, top + 1, 0xFF5865F2);
            graphics.fill(left, top + panelH - 1, left + panelW, top + panelH, 0xFF3A3F5C);
            graphics.fill(left, top, left + 1, top + panelH, 0xFF3A3F5C);
            graphics.fill(left + panelW - 1, top, left + panelW, top + panelH, 0xFF3A3F5C);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);

        int panelW = LuaValueCodec.optInt(spec, "width", Math.min(340, this.width - 40));
        int panelH = LuaValueCodec.optInt(spec, "height", Math.min(220, this.height - 40));
        int left = (this.width - panelW) / 2;
        int top = (this.height - panelH) / 2;

        if (optBoolSafe(spec, "show_title", true)) {
            graphics.drawCenteredString(this.font, this.title, left + panelW / 2, top + 10, 0xFFFFFFFF);
        }

        // Declarative labels & images
        LuaValue widgetsVal = spec.rawget("widgets");
        if (widgetsVal instanceof LuaTable wt) {
            for (int i = 1; i <= wt.length(); i++) {
                LuaValue item = wt.rawget(i);
                if (!(item instanceof LuaTable w)) continue;
                String kind = LuaValueCodec.optString(w, "type", "").toLowerCase();
                boolean abs = optBoolSafe(w, "absolute", false);
                int x = LuaValueCodec.optInt(w, "x", 10) + (abs ? 0 : left);
                int y = LuaValueCodec.optInt(w, "y", 10) + (abs ? 0 : top);
                if ("label".equals(kind) || "text".equals(kind)) {
                    Component txt = safeText(w.rawget("text"), "");
                    int col = TextBridge.parseColorInt(LuaValueCodec.optString(w, "color", "#FFFFFF"), 0xFFFFFF);
                    if (optBoolSafe(w, "centered", false)) {
                        graphics.drawCenteredString(this.font, txt, x, y, col);
                    } else {
                        graphics.drawString(this.font, txt, x, y, col, true);
                    }
                } else if ("image".equals(kind) || "texture".equals(kind)) {
                    String tex = LuaValueCodec.optString(w, "texture", "");
                    int iw = LuaValueCodec.optInt(w, "w", LuaValueCodec.optInt(w, "width", 32));
                    int ih = LuaValueCodec.optInt(w, "h", LuaValueCodec.optInt(w, "height", 32));
                    if (!tex.isBlank()) {
                        graphics.blit(LuaCoreConstants.parseId(tex), x, y, 0, 0, iw, ih, iw, ih);
                    }
                } else if ("item".equals(kind)) {
                    String itemSpec = LuaValueCodec.optString(w, "item", "");
                    if (!itemSpec.isBlank()) {
                        ItemStack stack = ItemBridge.fromItemSpec(ItemSpec.parse(itemSpec));
                        if (!stack.isEmpty()) graphics.renderItem(stack, x, y);
                    }
                }
            }
        }

        LuaCoreMod mod = LuaCoreMod.getOrNull();
        LuaValue onRender = spec.rawget("on_render");
        if (mod != null && onRender instanceof LuaFunction fn) {
            LuaTable ctx = buildScreenContext(mouseX, mouseY);
            ScreenCustomizationManager.attachDrawHelpers(ctx, graphics, this.font);
            invokeLuaCallback(mod, "on_render", fn, ctx);
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        LuaValue onKey = spec.rawget("on_key");
        if (mod != null && onKey instanceof LuaFunction fn) {
            LuaTable ctx = buildScreenContext(0, 0);
            ctx.rawset("key", ValueFactory.valueOf(keyCode));
            ctx.rawset("scan_code", ValueFactory.valueOf(scanCode));
            ctx.rawset("modifiers", ValueFactory.valueOf(modifiers));
            LuaValue res = invokeLuaCallback(mod, "on_key", fn, ctx);
            if (res != null && res.type() == Constants.TBOOLEAN && res.toBoolean()) return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        LuaValue onClose = spec.rawget("on_close");
        if (mod != null && onClose instanceof LuaFunction fn) {
            invokeLuaCallback(mod, "on_close", fn, buildScreenContext(0, 0));
        }
        Minecraft.getInstance().setScreen(parent);
    }

    private LuaTable buildScreenContext(int mouseX, int mouseY) {
        int panelW = LuaValueCodec.optInt(spec, "width", Math.min(340, this.width - 40));
        int panelH = LuaValueCodec.optInt(spec, "height", Math.min(220, this.height - 40));
        LuaTable ctx = new LuaTable();
        ctx.rawset("id", LuaUtf8.toLua(screenId));
        ctx.rawset("width", ValueFactory.valueOf(this.width));
        ctx.rawset("height", ValueFactory.valueOf(this.height));
        ctx.rawset("panel_x", ValueFactory.valueOf((this.width - panelW) / 2));
        ctx.rawset("panel_y", ValueFactory.valueOf((this.height - panelH) / 2));
        ctx.rawset("panel_width", ValueFactory.valueOf(panelW));
        ctx.rawset("panel_height", ValueFactory.valueOf(panelH));
        ctx.rawset("mouse_x", ValueFactory.valueOf(mouseX));
        ctx.rawset("mouse_y", ValueFactory.valueOf(mouseY));
        if (openParams != null) ctx.rawset("params", openParams);
        ctx.rawset("close", LibFunction.create(s -> {
            Minecraft.getInstance().execute(this::onClose);
            return Constants.TRUE;
        }));
        ctx.rawset("get_input", LibFunction.create((s, idVal) -> {
            EditBox box = inputs.get(LuaUtf8.checkString(idVal));
            return box != null ? LuaUtf8.toLua(box.getValue()) : Constants.NIL;
        }));
        ctx.rawset("set_input", LibFunction.create((s, idVal, txtVal) -> {
            EditBox box = inputs.get(LuaUtf8.checkString(idVal));
            if (box != null) box.setValue(LuaUtf8.checkString(txtVal));
            return Constants.TRUE;
        }));
        return ctx;
    }

    private LuaValue invokeLuaCallback(LuaCoreMod mod, String hook, LuaFunction fn, LuaTable ctx) {
        try {
            return mod.runtime().invokeFunction(fn, ctx);
        } catch (Exception e) {
            mod.reportScriptError("LuaCustomScreen[" + screenId + "]." + hook, e);
            return Constants.NIL;
        }
    }
}
