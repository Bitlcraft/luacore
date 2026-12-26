package com.luacore.mc.client;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.TextBridge;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.modloader.LuaModContainer;
import com.luacore.runtime.vm.LuaUtf8;
import com.luacore.runtime.vm.LuaValueCodec;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.squiddev.cobalt.*;
import org.squiddev.cobalt.function.LibFunction;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Modloader-grade Screen Customization & Mod Manager Hook Engine (`luacore.screens` & `luacore.client.toast`):
 *  - Injects the 'LuaCore Mods' button onto TitleScreen & PauseScreen, and 'LuaCore Mods...' onto CreateWorldScreen
 *    (each toggleable in `config/luacore.toml` for 100% compatibility with FancyMenu / PackMenu / ModMenu!)
 *  - Shows the non-blocking Dependency Warning Screen on first TitleScreen entry if any enabled LuaCore mod has missing deps
 *  - Exposes `luacore.screens.on_init`, `on_render`, `set_title_branding`, `register`, `open`, `close`
 *  - Exposes `luacore.client.toast(...)`
 */
public final class ScreenCustomizationManager {

    public record ScreenHook(String pattern, LuaFunction callback) {}

    public record ExtraLabel(int x, int y, Component text, int color, boolean centered) {}

    public record ExtraImage(int x, int y, int w, int h, ResourceLocation texture) {}

    public record TitleBranding(
            List<String> lines,
            String splash,
            String backgroundTexture,
            int backgroundTint,
            boolean hideRealms
    ) {}

    private static final ResourceLocation LUACORE_ICON_TEX = LuaCoreConstants.id("textures/gui/luacore_icon.png");

    private static final List<ScreenHook> INIT_HOOKS = new CopyOnWriteArrayList<>();
    private static final List<ScreenHook> RENDER_HOOKS = new CopyOnWriteArrayList<>();
    private static final Map<String, LuaTable> CUSTOM_SCREENS = new LinkedHashMap<>();
    private static final Map<Screen, List<ExtraLabel>> SCREEN_LABELS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Screen, List<ExtraImage>> SCREEN_IMAGES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Screen, TabSyncedButton> TAB_SYNCED_BUTTONS = Collections.synchronizedMap(new WeakHashMap<>());

    private static volatile @Nullable TitleBranding titleBranding = null;
    private static volatile boolean dependencyWarningShownThisSession = false;

    private ScreenCustomizationManager() {}

    public static void resetClientHooks() {
        INIT_HOOKS.clear();
        RENDER_HOOKS.clear();
        CUSTOM_SCREENS.clear();
        titleBranding = null;
    }

    public static void installLuaBindings(LuaCoreMod mod) {
        LuaTable lc = mod.runtime().luacoreTable();

        // luacore.screens
        LuaTable screensTbl = new LuaTable();
        screensTbl.rawset("on_init", LibFunction.create((s, patVal, fnVal) -> {
            INIT_HOOKS.add(new ScreenHook(LuaUtf8.checkString(patVal).trim(), fnVal.checkFunction()));
            return Constants.TRUE;
        }));
        screensTbl.rawset("on_render", LibFunction.create((s, patVal, fnVal) -> {
            RENDER_HOOKS.add(new ScreenHook(LuaUtf8.checkString(patVal).trim(), fnVal.checkFunction()));
            return Constants.TRUE;
        }));
        screensTbl.rawset("set_title_branding", LibFunction.create((s, tblVal) -> {
            LuaTable t = tblVal.checkTable();
            List<String> lines = LuaValueCodec.toStringList(t.rawget("lines"));
            String splash = LuaValueCodec.optString(t, "splash", "");
            String bgTex = LuaValueCodec.optString(t, "background_texture", "");
            int tint = TextBridge.parseColorInt(LuaValueCodec.optString(t, "background_tint", "0"), 0);
            boolean hideRealms = LuaValueCodec.optBoolean(t, "hide_realms", false);
            titleBranding = new TitleBranding(lines, splash, bgTex, tint, hideRealms);
            return Constants.TRUE;
        }));
        screensTbl.rawset("register", LibFunction.create((s, idVal, specVal) -> {
            String id = LuaUtf8.checkString(idVal).trim().toLowerCase(Locale.ROOT);
            CUSTOM_SCREENS.put(id, specVal.checkTable());
            LuaModContainer owner = mod.modManager().activeModContext();
            if (owner != null) owner.recordRegisteredContent("screen", id);
            return LuaUtf8.toLua(id);
        }));
        screensTbl.rawset("open", LibFunction.createV((s, args) -> {
            String id = LuaUtf8.checkString(args.arg(1)).trim().toLowerCase(Locale.ROOT);
            LuaValue params = args.count() >= 2 ? args.arg(2) : Constants.NIL;
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) return Constants.FALSE;
            if ("luacore:mods".equals(id)) {
                mc.execute(() -> mc.setScreen(new LuaModsScreen(mc.screen, false)));
                return Constants.TRUE;
            }
            if ("luacore:settings".equals(id)) {
                mc.execute(() -> mc.setScreen(new LuaCoreGlobalConfigScreen(mc.screen)));
                return Constants.TRUE;
            }
            LuaTable spec = CUSTOM_SCREENS.get(id);
            if (spec == null) return Constants.FALSE;
            mc.execute(() -> {
                Screen parentScreen = mc.screen;
                // Properly close any open server-backed container menu (e.g. DynamicMenuScreen) so
                // ServerboundContainerClosePacket fires `on_close` and clears its `draw="screen"` HUD overlays!
                if (parentScreen instanceof AbstractContainerScreen<?>) {
                    if (mc.player != null) {
                        mc.player.closeContainer();
                    }
                    parentScreen = null;
                }
                mc.setScreen(new LuaCustomScreen(id, spec, parentScreen, params));
            });
            return Constants.TRUE;
        }));
        screensTbl.rawset("close", LibFunction.create(s -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) mc.execute(() -> mc.setScreen(null));
            return Constants.TRUE;
        }));
        lc.rawset("screens", screensTbl);

        // luacore.client (toasts & client helpers)
        LuaTable clientTbl = lc.rawget("client") instanceof LuaTable existing ? existing : new LuaTable();
        clientTbl.rawset("toast", LibFunction.createV((s, args) -> {
            Component title;
            Component subtitle = Component.empty();
            ItemStack icon = ItemStack.EMPTY;
            long duration = 4500L;
            if (args.count() >= 1 && args.arg(1) instanceof LuaTable t) {
                title = TextBridge.fromLua(t.rawget("title").isNil() ? ValueFactory.valueOf("LuaCore") : t.rawget("title"));
                if (!t.rawget("subtitle").isNil()) subtitle = TextBridge.fromLua(t.rawget("subtitle"));
                else if (!t.rawget("description").isNil()) subtitle = TextBridge.fromLua(t.rawget("description"));
                String iconSpec = LuaValueCodec.optString(t, "icon", "");
                if (!iconSpec.isBlank()) icon = ItemBridge.fromItemSpec(ItemSpec.parse(iconSpec));
                duration = LuaValueCodec.optInt(t, "duration", 4500);
            } else {
                title = args.count() >= 1 ? TextBridge.fromLua(args.arg(1)) : Component.literal("LuaCore");
                if (args.count() >= 2 && !args.arg(2).isNil()) subtitle = TextBridge.fromLua(args.arg(2));
                if (args.count() >= 3 && args.arg(3).isString()) {
                    icon = ItemBridge.fromItemSpec(ItemSpec.parse(LuaUtf8.toJava(args.arg(3))));
                }
            }
            LuaCoreToast.show(title, subtitle, icon, duration);
            return Constants.TRUE;
        }));
        clientTbl.rawset("open_mods_screen", LibFunction.create(s -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) mc.execute(() -> mc.setScreen(new LuaModsScreen(mc.screen, false)));
            return Constants.TRUE;
        }));
        lc.rawset("client", clientTbl);
    }

    /**
     * Called from BOTH NeoForge (`ScreenEvent.Init.Post`) and Fabric (`ScreenEvents.AFTER_INIT`)!
     */
    public static void onScreenInit(
            Screen screen,
            Consumer<AbstractWidget> addWidget,
            Consumer<GuiEventListener> removeWidget,
            List<? extends GuiEventListener> existingChildren
    ) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return;
        var cfg = mod.mainConfig();

        SCREEN_LABELS.remove(screen);
        SCREEN_IMAGES.remove(screen);
        TAB_SYNCED_BUTTONS.remove(screen);

        // Deduplicate: Fabric's ScreenEvents.AFTER_INIT (and resize/return from child screens) can
        // re-fire on the same Screen instance without clearing prior widgets — strip any existing
        // LuaCore-injected buttons first so they NEVER stack or duplicate!
        for (GuiEventListener child : new ArrayList<>(existingChildren)) {
            if (child instanceof LuaCoreInjectedWidget) {
                removeWidget.accept(child);
            }
        }

        // 1. Title Screen: Dependency Warning Screen (once per launch) + 'LuaCore Mods' button
        if (screen instanceof TitleScreen) {
            if (cfg.showDependencyWarningScreen && !dependencyWarningShownThisSession && !mod.modManager().problemMods().isEmpty()) {
                dependencyWarningShownThisSession = true;
                Minecraft.getInstance().execute(() ->
                        Minecraft.getInstance().setScreen(new DependencyWarningScreen(screen)));
            }

            if (cfg.enableTitleScreenModsButton) {
                int total = mod.modManager().allMods().size();
                int problems = mod.modManager().problemMods().size();

                // Compact 20x20 LuaCore logo icon button tucked cleanly in bottom-left right above MC/Loader version lines!
                int bx = 4 + cfg.titleScreenButtonOffsetX;
                int by = Math.max(4, screen.height - 44 + cfg.titleScreenButtonOffsetY);
                if (bx + 20 > screen.width - 4) bx = screen.width - 24;
                if (bx < 4) bx = 4;

                Component tooltipText = problems > 0
                        ? Component.translatable("luacore.gui.title.tooltip.problems", total, problems)
                        : Component.translatable("luacore.gui.title.tooltip", total);

                LuaCoreIconButton modsBtn = new LuaCoreIconButton(
                        bx, by, 20, 20,
                        Component.translatable("luacore.gui.mods_button", total),
                        problems > 0,
                        b -> Minecraft.getInstance().setScreen(new LuaModsScreen(screen, false))
                );
                modsBtn.setTooltip(Tooltip.create(tooltipText));
                addWidget.accept(modsBtn);
            }

            TitleBranding branding = titleBranding;
            if (branding != null && branding.hideRealms()) {
                for (GuiEventListener child : new ArrayList<>(existingChildren)) {
                    if (child instanceof AbstractWidget aw && aw.getMessage().getString().toLowerCase(Locale.ROOT).contains("realms")) {
                        aw.visible = false;
                        aw.active = false;
                    }
                }
            }
        }

        // 2. Pause Screen: compact 'LuaCore Mods' button
        if (screen instanceof PauseScreen && cfg.enablePauseScreenModsButton) {
            int activeCount = mod.modManager().activeMods().size();
            Button pauseModsBtn = new LuaCoreManagedButton(
                    screen.width - 122, 8, 114, 20,
                    Component.translatable("luacore.gui.mods_button", activeCount),
                    b -> Minecraft.getInstance().setScreen(new LuaModsScreen(screen, true))
            );
            addWidget.accept(pauseModsBtn);
        }

        // 3. Create World Screen: place 'LuaCore Mods (N)...' directly below 'Allow Commands' on the Game tab
        //    (matching its exact 210px center column and auto-hiding when switching to World / More tabs!)
        if (screen instanceof CreateWorldScreen && cfg.enableCreateWorldModsButton) {
            Set<String> pending = mod.worldModsStorage().pendingCreateWorldSelection();
            int selCount = pending != null ? pending.size() : mod.modManager().activeMods().size();

            AbstractWidget gameTabAnchor = null;
            for (GuiEventListener child : existingChildren) {
                if (child instanceof AbstractWidget aw && !(aw instanceof LuaCoreInjectedWidget) && aw.visible) {
                    int centerX = aw.getX() + aw.getWidth() / 2;
                    if (aw.getWidth() >= 180 && aw.getWidth() <= 230
                            && Math.abs(centerX - screen.width / 2) <= 14
                            && aw.getY() >= 40 && aw.getY() < screen.height - 52) {
                        if (gameTabAnchor == null || aw.getY() > gameTabAnchor.getY()) {
                            gameTabAnchor = aw;
                        }
                    }
                }
            }

            Component label = Component.translatable("luacore.gui.mods_button.world", selCount);
            Tooltip tip = Tooltip.create(Component.translatable("luacore.gui.create_world.tooltip"));
            if (gameTabAnchor != null) {
                TabSyncedButton worldModsBtn = new TabSyncedButton(
                        screen, gameTabAnchor, 8, label,
                        b -> Minecraft.getInstance().setScreen(new WorldModsSelectScreen(screen))
                );
                worldModsBtn.setTooltip(tip);
                TAB_SYNCED_BUTTONS.put(screen, worldModsBtn);
                addWidget.accept(worldModsBtn);
            } else {
                Button worldModsBtn = new LuaCoreManagedButton(
                        screen.width - 134, 32, 126, 20, label,
                        b -> Minecraft.getInstance().setScreen(new WorldModsSelectScreen(screen))
                );
                worldModsBtn.setTooltip(tip);
                addWidget.accept(worldModsBtn);
            }
        }

        // 4. Lua `luacore.screens.on_init(...)` hooks
        if (!cfg.enableScreenCustomizationApi || INIT_HOOKS.isEmpty()) return;

        List<ExtraLabel> labels = new ArrayList<>();
        List<ExtraImage> images = new ArrayList<>();
        LuaTable screenProxy = buildScreenInitProxy(mod, screen, addWidget, removeWidget, existingChildren, labels, images);

        for (ScreenHook hook : INIT_HOOKS) {
            if (!matchesScreen(screen, hook.pattern())) continue;
            try {
                mod.runtime().invokeFunction(hook.callback(), screenProxy);
            } catch (Exception e) {
                mod.reportScriptError("luacore.screens.on_init(" + hook.pattern() + ")", e);
            }
        }
        if (!labels.isEmpty()) SCREEN_LABELS.put(screen, labels);
        if (!images.isEmpty()) SCREEN_IMAGES.put(screen, images);
    }

    /**
     * Called from BOTH NeoForge (`ScreenEvent.Render.Post`) and Fabric (`ScreenEvents.afterRender`)!
     */
    public static void onScreenRenderPost(Screen screen, GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        TabSyncedButton tabBtn = TAB_SYNCED_BUTTONS.get(screen);
        if (tabBtn != null) {
            tabBtn.syncWithAnchor();
        }
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return;
        Font font = Minecraft.getInstance().font;

        // Custom Title Screen branding lines
        if (screen instanceof TitleScreen && titleBranding != null && mod.mainConfig().enableScreenCustomizationApi) {
            TitleBranding b = titleBranding;
            if (b.backgroundTint() != 0) {
                graphics.fill(0, 0, screen.width, screen.height, b.backgroundTint());
            }
            if (!b.lines().isEmpty()) {
                int y = 6;
                for (String line : b.lines()) {
                    graphics.drawString(font, TextBridge.parseMiniString(line), 6, y, 0xFFFFFFFF, true);
                    y += 10;
                }
            }
            if (!b.splash().isBlank()) {
                // Position cleanly ABOVE the topmost centered menu button (Singleplayer) so it never overlaps!
                int topMenuY = screen.height / 4 + 48;
                for (GuiEventListener child : screen.children()) {
                    if (child instanceof AbstractWidget aw && aw.visible && aw.getWidth() >= 150) {
                        int cx = aw.getX() + aw.getWidth() / 2;
                        if (Math.abs(cx - screen.width / 2) <= 20 && aw.getY() >= 48) {
                            topMenuY = Math.min(topMenuY, aw.getY());
                        }
                    }
                }
                int splashY = Math.max(46, topMenuY - 14);
                graphics.drawCenteredString(font, TextBridge.parseMiniString(b.splash()),
                        screen.width / 2, splashY, 0xFFFFFF55);
            }
        }

        List<ExtraImage> images = SCREEN_IMAGES.get(screen);
        if (images != null) {
            for (ExtraImage img : images) {
                graphics.blit(img.texture(), img.x(), img.y(), 0, 0, img.w(), img.h(), img.w(), img.h());
            }
        }

        List<ExtraLabel> labels = SCREEN_LABELS.get(screen);
        if (labels != null) {
            for (ExtraLabel lbl : labels) {
                if (lbl.centered()) {
                    graphics.drawCenteredString(font, lbl.text(), lbl.x(), lbl.y(), lbl.color());
                } else {
                    graphics.drawString(font, lbl.text(), lbl.x(), lbl.y(), lbl.color(), true);
                }
            }
        }

        if (!mod.mainConfig().enableScreenCustomizationApi || RENDER_HOOKS.isEmpty()) return;

        for (ScreenHook hook : RENDER_HOOKS) {
            if (!matchesScreen(screen, hook.pattern())) continue;
            LuaTable ctx = new LuaTable();
            ctx.rawset("name", LuaUtf8.toLua(screen.getClass().getSimpleName()));
            ctx.rawset("class_name", LuaUtf8.toLua(screen.getClass().getName()));
            ctx.rawset("width", ValueFactory.valueOf(screen.width));
            ctx.rawset("height", ValueFactory.valueOf(screen.height));
            ctx.rawset("mouse_x", ValueFactory.valueOf(mouseX));
            ctx.rawset("mouse_y", ValueFactory.valueOf(mouseY));
            attachDrawHelpers(ctx, graphics, font);
            try {
                mod.runtime().invokeFunction(hook.callback(), ctx);
            } catch (Exception e) {
                mod.reportScriptError("luacore.screens.on_render(" + hook.pattern() + ")", e);
            }
        }
    }

    public static void attachDrawHelpers(LuaTable ctx, GuiGraphics graphics, Font font) {
        ctx.rawset("draw_rect", LibFunction.createV((s, args) -> {
            int x = args.arg(1).checkInteger();
            int y = args.arg(2).checkInteger();
            int w = args.arg(3).checkInteger();
            int h = args.arg(4).checkInteger();
            int col = parseColorArg(args.arg(5), 0x88000000);
            graphics.fill(x, y, x + w, y + h, col);
            return Constants.NONE;
        }));
        ctx.rawset("draw_gradient", LibFunction.createV((s, args) -> {
            int x = args.arg(1).checkInteger();
            int y = args.arg(2).checkInteger();
            int w = args.arg(3).checkInteger();
            int h = args.arg(4).checkInteger();
            int c1 = parseColorArg(args.arg(5), 0xAA000000);
            int c2 = parseColorArg(args.arg(6), 0xAA111122);
            graphics.fillGradient(x, y, x + w, y + h, c1, c2);
            return Constants.NONE;
        }));
        ctx.rawset("draw_text", LibFunction.createV((s, args) -> {
            Component text = TextBridge.fromLua(args.arg(1));
            int x = args.arg(2).checkInteger();
            int y = args.arg(3).checkInteger();
            int col = parseColorArg(args.arg(4), 0xFFFFFFFF);
            boolean shadow = args.count() < 5 || args.arg(5).optBoolean(true);
            graphics.drawString(font, text, x, y, col, shadow);
            return Constants.NONE;
        }));
        ctx.rawset("draw_centered_text", LibFunction.createV((s, args) -> {
            Component text = TextBridge.fromLua(args.arg(1));
            int x = args.arg(2).checkInteger();
            int y = args.arg(3).checkInteger();
            int col = parseColorArg(args.arg(4), 0xFFFFFFFF);
            graphics.drawCenteredString(font, text, x, y, col);
            return Constants.NONE;
        }));
        ctx.rawset("draw_texture", LibFunction.createV((s, args) -> {
            ResourceLocation rl = LuaCoreConstants.parseId(LuaUtf8.checkString(args.arg(1)));
            int x = args.arg(2).checkInteger();
            int y = args.arg(3).checkInteger();
            int w = args.arg(4).checkInteger();
            int h = args.arg(5).checkInteger();
            graphics.blit(rl, x, y, 0, 0, w, h, w, h);
            return Constants.NONE;
        }));
        ctx.rawset("draw_item", LibFunction.createV((s, args) -> {
            ItemStack st = ItemBridge.fromItemSpec(ItemSpec.parse(LuaUtf8.checkString(args.arg(1))));
            int x = args.arg(2).checkInteger();
            int y = args.arg(3).checkInteger();
            if (!st.isEmpty()) graphics.renderItem(st, x, y);
            return Constants.NONE;
        }));
    }

    private static LuaTable buildScreenInitProxy(
            LuaCoreMod mod,
            Screen screen,
            Consumer<AbstractWidget> addWidget,
            Consumer<GuiEventListener> removeWidget,
            List<? extends GuiEventListener> existingChildren,
            List<ExtraLabel> labels,
            List<ExtraImage> images
    ) {
        LuaTable tbl = new LuaTable();
        tbl.rawset("name", LuaUtf8.toLua(screen.getClass().getSimpleName()));
        tbl.rawset("class_name", LuaUtf8.toLua(screen.getClass().getName()));
        tbl.rawset("title", LuaUtf8.toLua(screen.getTitle().getString()));
        tbl.rawset("width", ValueFactory.valueOf(screen.width));
        tbl.rawset("height", ValueFactory.valueOf(screen.height));

        tbl.rawset("add_button", LibFunction.create((s, self, specVal) -> {
            LuaTable sp = specVal.checkTable();
            int x = LuaValueCodec.optInt(sp, "x", 10);
            int y = LuaValueCodec.optInt(sp, "y", 10);
            int w = LuaValueCodec.optInt(sp, "w", LuaValueCodec.optInt(sp, "width", 100));
            int h = LuaValueCodec.optInt(sp, "h", LuaValueCodec.optInt(sp, "height", 20));
            Component text = TextBridge.fromLua(sp.rawget("text").isNil() ? ValueFactory.valueOf("Button") : sp.rawget("text"));
            LuaValue onClick = sp.rawget("on_click");
            Button.Builder builder = Button.builder(text, btn -> {
                if (onClick instanceof LuaFunction fn) {
                    try {
                        mod.runtime().invokeFunction(fn, tbl);
                    } catch (Exception e) {
                        mod.reportScriptError("luacore.screens button on_click", e);
                    }
                }
            }).bounds(x, y, w, h);
            if (!sp.rawget("tooltip").isNil()) {
                builder.tooltip(Tooltip.create(TextBridge.fromLua(sp.rawget("tooltip"))));
            }
            addWidget.accept(builder.build());
            return Constants.TRUE;
        }));

        tbl.rawset("add_label", LibFunction.create((s, self, specVal) -> {
            LuaTable sp = specVal.checkTable();
            int x = LuaValueCodec.optInt(sp, "x", 10);
            int y = LuaValueCodec.optInt(sp, "y", 10);
            Component txt = TextBridge.fromLua(sp.rawget("text"));
            int col = parseColorArg(sp.rawget("color"), 0xFFFFFFFF);
            boolean centered = LuaValueCodec.optBoolean(sp, "centered", false);
            labels.add(new ExtraLabel(x, y, txt, col, centered));
            return Constants.TRUE;
        }));

        tbl.rawset("add_image", LibFunction.create((s, self, specVal) -> {
            LuaTable sp = specVal.checkTable();
            int x = LuaValueCodec.optInt(sp, "x", 0);
            int y = LuaValueCodec.optInt(sp, "y", 0);
            int w = LuaValueCodec.optInt(sp, "w", LuaValueCodec.optInt(sp, "width", 32));
            int h = LuaValueCodec.optInt(sp, "h", LuaValueCodec.optInt(sp, "height", 32));
            String tex = LuaValueCodec.optString(sp, "texture", "");
            if (!tex.isBlank()) {
                images.add(new ExtraImage(x, y, w, h, LuaCoreConstants.parseId(tex)));
            }
            return Constants.TRUE;
        }));

        tbl.rawset("widgets", LibFunction.create((s, self) -> {
            LuaTable out = new LuaTable();
            int i = 1;
            for (GuiEventListener child : existingChildren) {
                if (child instanceof AbstractWidget aw) {
                    LuaTable wt = new LuaTable();
                    wt.rawset("index", ValueFactory.valueOf(i));
                    wt.rawset("text", LuaUtf8.toLua(aw.getMessage().getString()));
                    wt.rawset("x", ValueFactory.valueOf(aw.getX()));
                    wt.rawset("y", ValueFactory.valueOf(aw.getY()));
                    wt.rawset("w", ValueFactory.valueOf(aw.getWidth()));
                    wt.rawset("h", ValueFactory.valueOf(aw.getHeight()));
                    wt.rawset("visible", ValueFactory.valueOf(aw.visible));
                    out.rawset(i++, wt);
                }
            }
            return out;
        }));

        tbl.rawset("hide_widget", LibFunction.create((s, self, matcherVal) -> {
            AbstractWidget aw = findWidget(existingChildren, matcherVal);
            if (aw != null) {
                aw.visible = false;
                aw.active = false;
                return Constants.TRUE;
            }
            return Constants.FALSE;
        }));

        tbl.rawset("remove_widget", LibFunction.create((s, self, matcherVal) -> {
            AbstractWidget aw = findWidget(existingChildren, matcherVal);
            if (aw != null) {
                removeWidget.accept(aw);
                return Constants.TRUE;
            }
            return Constants.FALSE;
        }));

        tbl.rawset("move_widget", LibFunction.createV((s, args) -> {
            AbstractWidget aw = findWidget(existingChildren, args.arg(2));
            if (aw == null) return Constants.FALSE;
            aw.setX(args.arg(3).checkInteger());
            aw.setY(args.arg(4).checkInteger());
            if (args.count() >= 5 && args.arg(5).isNumber()) aw.setWidth(args.arg(5).toInteger());
            return Constants.TRUE;
        }));

        tbl.rawset("set_widget_text", LibFunction.create((s, self, matcherVal, txtVal) -> {
            AbstractWidget aw = findWidget(existingChildren, matcherVal);
            if (aw != null) {
                aw.setMessage(TextBridge.fromLua(txtVal));
                return Constants.TRUE;
            }
            return Constants.FALSE;
        }));

        return tbl;
    }

    @Nullable
    private static AbstractWidget findWidget(List<? extends GuiEventListener> children, LuaValue matcher) {
        List<AbstractWidget> widgets = new ArrayList<>();
        for (GuiEventListener l : children) {
            if (l instanceof AbstractWidget aw) widgets.add(aw);
        }
        if (matcher.isNumber()) {
            int idx = matcher.toInteger() - 1;
            return (idx >= 0 && idx < widgets.size()) ? widgets.get(idx) : null;
        }
        if (matcher.isString()) {
            String needle = LuaUtf8.toJava(matcher).toLowerCase(Locale.ROOT);
            for (AbstractWidget aw : widgets) {
                if (aw.getMessage().getString().toLowerCase(Locale.ROOT).contains(needle)) {
                    return aw;
                }
            }
        }
        return null;
    }

    private static boolean matchesScreen(Screen screen, String pattern) {
        if ("*".equals(pattern)) return true;
        String p = pattern.toLowerCase(Locale.ROOT);
        if ("title".equals(p) || "main_menu".equals(p)) return screen instanceof TitleScreen;
        if ("pause".equals(p)) return screen instanceof PauseScreen;
        if ("create_world".equals(p)) return screen instanceof CreateWorldScreen;
        String simple = screen.getClass().getSimpleName().toLowerCase(Locale.ROOT);
        String full = screen.getClass().getName().toLowerCase(Locale.ROOT);
        return simple.equals(p) || full.equals(p) || simple.contains(p);
    }

    private static int parseColorArg(LuaValue v, int fallback) {
        if (v == null || v.isNil()) return fallback;
        if (v.isNumber()) return (int) v.toDouble();
        if (v.isString()) {
            int c = TextBridge.parseColorInt(LuaUtf8.toJava(v), fallback);
            if ((c & 0xFF000000) == 0 && c != 0) c |= 0xFF000000;
            return c;
        }
        return fallback;
    }

    /** Marker interface for LuaCore-injected screen buttons so re-init/resize never duplicates them. */
    private interface LuaCoreInjectedWidget {}

    private static final class LuaCoreManagedButton extends Button implements LuaCoreInjectedWidget {
        LuaCoreManagedButton(int x, int y, int w, int h, Component label, OnPress onPress) {
            super(x, y, w, h, label, onPress, DEFAULT_NARRATION);
        }
    }

    /**
     * Compact 20x20 Minecraft button displaying LuaCore's custom Lua+Gear logo icon
     * (plus an optional red alert dot when mod dependency problems exist).
     */
    private static final class LuaCoreIconButton extends Button implements LuaCoreInjectedWidget {
        private final boolean hasProblems;

        LuaCoreIconButton(int x, int y, int w, int h, Component narration, boolean hasProblems, OnPress onPress) {
            super(x, y, w, h, Component.empty(), onPress, s -> Component.translatable("gui.narrate.button", narration));
            this.hasProblems = hasProblems;
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int x = this.getX();
            int y = this.getY();
            int w = this.width;
            int h = this.height;
            int a = Math.max(0, Math.min(255, Math.round(this.alpha * 255.0f)));
            if (a <= 2) {
                return;
            }
            int alphaShift = a << 24;
            boolean highlighted = this.active && this.isHoveredOrFocused();

            // High-contrast light Minecraft-beveled button plate so LuaCore's navy + steel-gear
            // logo reads crisply instead of blending into the vanilla dark-stone button fill.
            int border = alphaShift | (highlighted ? 0x00FFFFFF : 0x00000000);
            int bevelHi = alphaShift | 0x00FFFFFF;
            int bevelLo = alphaShift | (highlighted ? 0x0092A8CE : 0x009EA9BA);
            int face = alphaShift | (highlighted ? 0x00FAFCFF : 0x00E8EEF6);

            graphics.fill(x, y, x + w, y + h, border);
            graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, bevelLo);
            graphics.fill(x + 1, y + 1, x + w - 2, y + h - 2, bevelHi);
            graphics.fill(x + 2, y + 2, x + w - 2, y + h - 2, face);

            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            graphics.setColor(1.0f, 1.0f, 1.0f, this.alpha);
            int ix = x + 2;
            int iy = y + 2;
            graphics.blit(LUACORE_ICON_TEX, ix, iy, 0, 0, 16, 16, 16, 16);
            graphics.setColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.disableBlend();

            if (hasProblems) {
                int bx = x + w - 7;
                int by = y + 1;
                graphics.fill(bx, by, bx + 6, by + 6, alphaShift | 0x00E53935);
                graphics.fill(bx + 2, by + 1, bx + 4, by + 3, alphaShift | 0x00FFFFFF);
                graphics.fill(bx + 2, by + 4, bx + 4, by + 5, alphaShift | 0x00FFFFFF);
            }
        }
    }

    /**
     * Button anchored directly beneath a CreateWorldScreen Game-tab widget (`Allow Commands`)
     * that mirrors the anchor's visibility and geometry across tab switches (`Game` / `World` / `More`).
     */
    private static final class TabSyncedButton extends Button implements LuaCoreInjectedWidget {
        private final Screen hostScreen;
        private final AbstractWidget anchor;
        private final int gapY;

        TabSyncedButton(Screen hostScreen, AbstractWidget anchor, int gapY, Component label, OnPress onPress) {
            super(anchor.getX(), anchor.getY() + anchor.getHeight() + gapY, anchor.getWidth(), 20,
                    label, onPress, DEFAULT_NARRATION);
            this.hostScreen = hostScreen;
            this.anchor = anchor;
            this.gapY = gapY;
            syncWithAnchor();
        }

        void syncWithAnchor() {
            // MC 1.21.1 TabManager detaches inactive tab widgets from screen.children() rather than toggling visible=false!
            boolean activeOnTab = anchor.visible && hostScreen.children().contains(anchor);
            this.visible = activeOnTab;
            this.active = activeOnTab;
            if (activeOnTab) {
                this.setX(anchor.getX());
                this.setY(anchor.getY() + anchor.getHeight() + gapY);
                this.setWidth(anchor.getWidth());
            }
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            syncWithAnchor();
            if (!this.visible) return;
            super.renderWidget(graphics, mouseX, mouseY, partialTick);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            syncWithAnchor();
            return super.mouseClicked(mouseX, mouseY, button);
        }
    }
}
