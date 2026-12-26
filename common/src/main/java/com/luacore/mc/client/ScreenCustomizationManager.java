package com.luacore.mc.client;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.TextBridge;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.modloader.LuaModContainer;
import com.luacore.runtime.vm.LuaUtf8;
import com.luacore.runtime.vm.LuaValueCodec;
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

    private static final List<ScreenHook> INIT_HOOKS = new CopyOnWriteArrayList<>();
    private static final List<ScreenHook> RENDER_HOOKS = new CopyOnWriteArrayList<>();
    private static final Map<String, LuaTable> CUSTOM_SCREENS = new LinkedHashMap<>();
    private static final Map<Screen, List<ExtraLabel>> SCREEN_LABELS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Screen, List<ExtraImage>> SCREEN_IMAGES = Collections.synchronizedMap(new WeakHashMap<>());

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
                String label = problems > 0
                        ? "§c(!) §fLuaCore Mods (" + total + ")"
                        : "LuaCore Mods (" + total + ")";

                // Align pixel-perfectly on the exact row of the "Mods" button (NeoForge/ModMenu) or "Realms"/"Multiplayer"
                AbstractWidget anchor = null;
                for (GuiEventListener child : existingChildren) {
                    if (child instanceof AbstractWidget aw) {
                        String msg = aw.getMessage().getString().toLowerCase(Locale.ROOT);
                        if (msg.equals("mods") || msg.contains("моды")) {
                            anchor = aw;
                            break;
                        }
                    }
                }
                if (anchor == null) {
                    for (GuiEventListener child : existingChildren) {
                        if (child instanceof AbstractWidget aw) {
                            String msg = aw.getMessage().getString().toLowerCase(Locale.ROOT);
                            if (msg.contains("realms") || msg.contains("multiplayer") || msg.contains("сетевая")) {
                                anchor = aw;
                            }
                        }
                    }
                }

                int btnW = 104;
                int bx = (anchor != null ? anchor.getX() + anchor.getWidth() + 4 : screen.width / 2 + 104)
                        + cfg.titleScreenButtonOffsetX;
                int by = (anchor != null ? anchor.getY() : screen.height / 4 + 48 + 72)
                        + cfg.titleScreenButtonOffsetY;
                if (bx + btnW > screen.width - 4) {
                    bx = screen.width - btnW - 4;
                }
                Button modsBtn = Button.builder(Component.literal(label), b ->
                                Minecraft.getInstance().setScreen(new LuaModsScreen(screen, false)))
                        .bounds(bx, by, btnW, 20)
                        .tooltip(Tooltip.create(Component.literal(
                                problems > 0
                                        ? "Управление LuaCore-модами — обнаружено проблем: " + problems
                                        : "Управление LuaCore-модами, конфигами и настройками LuaCore")))
                        .build();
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
            Button pauseModsBtn = Button.builder(Component.literal("LuaCore Mods (" + activeCount + ")"), b ->
                            Minecraft.getInstance().setScreen(new LuaModsScreen(screen, true)))
                    .bounds(screen.width - 114, 8, 106, 20)
                    .build();
            addWidget.accept(pauseModsBtn);
        }

        // 3. Create World Screen: 'LuaCore Mods...' placed cleanly below the top tab bar (y=32, zero overlap with Game/World/More tabs!)
        if (screen instanceof CreateWorldScreen && cfg.enableCreateWorldModsButton) {
            Set<String> pending = mod.worldModsStorage().pendingCreateWorldSelection();
            int selCount = pending != null ? pending.size() : mod.modManager().activeMods().size();
            Button worldModsBtn = Button.builder(Component.literal("LuaCore Mods (" + selCount + ")..."), b ->
                            Minecraft.getInstance().setScreen(new WorldModsSelectScreen(screen)))
                    .bounds(screen.width - 134, 32, 126, 20)
                    .tooltip(Tooltip.create(Component.literal("Выбрать LuaCore-моды для этого мира (и для докачки по LAN)")))
                    .build();
            addWidget.accept(worldModsBtn);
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
                graphics.drawCenteredString(font, TextBridge.parseMiniString(b.splash()),
                        screen.width / 2, screen.height / 4 + 34, 0xFFFFFF55);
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
}
