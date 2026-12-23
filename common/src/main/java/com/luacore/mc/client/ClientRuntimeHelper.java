package com.luacore.mc.client;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.TextBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.dsl.IngredientSpec;
import com.luacore.runtime.dsl.TooltipRuleSpec;
import com.luacore.runtime.vm.LuaUtf8;
import com.luacore.runtime.vm.LuaValueCodec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWImage;
import org.lwjgl.system.MemoryUtil;
import org.squiddev.cobalt.Constants;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.ValueFactory;
import org.squiddev.cobalt.function.LibFunction;
import org.squiddev.cobalt.function.LuaFunction;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Strictly client-only helpers (GLFW window icon & tooltip rendering) isolated from shared `ClientSystems`
 * so dedicated servers NEVER touch `net.minecraft.client.*` or `org.lwjgl.*` classes.
 */
public final class ClientRuntimeHelper {
    private ClientRuntimeHelper() {}

    /**
     * Safely applies `luacore/config/packicon.png` (any bit depth!) directly to the GLFW client window.
     */
    public static void applySafeWindowIcon(LuaCoreMod mod, String iconFileName) {
        if (mod == null || iconFileName == null || iconFileName.isBlank()) return;
        Path iconPath = mod.folders().configDir().resolve(iconFileName);
        if (!Files.isRegularFile(iconPath)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;
        try {
            BufferedImage src = ImageIO.read(iconPath.toFile());
            if (src == null) return;
            int w = src.getWidth(), h = src.getHeight();
            ByteBuffer rgbaBuf = MemoryUtil.memAlloc(w * h * 4);
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int argb = src.getRGB(x, y);
                    rgbaBuf.put((byte) ((argb >>> 16) & 0xFF));
                    rgbaBuf.put((byte) ((argb >>> 8) & 0xFF));
                    rgbaBuf.put((byte) (argb & 0xFF));
                    rgbaBuf.put((byte) ((argb >>> 24) & 0xFF));
                }
            }
            rgbaBuf.flip();
            try (GLFWImage.Buffer icons = GLFWImage.malloc(1)) {
                icons.position(0).width(w).height(h).pixels(rgbaBuf);
                GLFW.glfwSetWindowIcon(mc.getWindow().getWindow(), icons);
            } finally {
                MemoryUtil.memFree(rgbaBuf);
            }
            LuaCoreConstants.LOG.info("Applied safe RGBA window icon from {}", iconPath.getFileName());
        } catch (Exception e) {
            LuaCoreConstants.LOG.warn("Failed applying window icon {}: {}", iconPath, e.getMessage());
        }
    }

    /**
     * Shared cross-loader client tooltip processor supporting CLEAR, ADD, INSERT, REMOVE_*, and DYNAMIC Lua callbacks!
     */
    public static void applyTooltipRules(LuaCoreMod mod, ItemStack stack, List<Component> lines, boolean isAdvanced) {
        if (mod == null || stack.isEmpty()) return;
        var rules = mod.clientSystems().tooltipRules();
        if (rules.isEmpty()) return;

        boolean shift = Screen.hasShiftDown();
        boolean ctrl = Screen.hasControlDown();
        boolean alt = Screen.hasAltDown();
        var player = Minecraft.getInstance().player;
        boolean creative = player != null && player.isCreative();
        var runtime = mod.runtime();

        for (TooltipRuleSpec.Rule rule : rules) {
            if (!rule.requirements().matches(shift, ctrl, alt, isAdvanced, creative,
                    st -> player != null && runtime.stageStore().has(player.getUUID(), st))) {
                continue;
            }
            if (!ItemBridge.matchesIngredient(IngredientSpec.parse(rule.filterSpec()), stack)) {
                continue;
            }
            for (TooltipRuleSpec.Action act : rule.actions()) {
                switch (act.type()) {
                    case CLEAR -> lines.clear();
                    case ADD -> act.lines().forEach(line -> lines.add(TextBridge.parseMiniString(line)));
                    case INSERT -> {
                        int idx = Math.max(0, Math.min(lines.size(), act.index()));
                        for (String line : act.lines()) {
                            lines.add(idx++, TextBridge.parseMiniString(line));
                        }
                    }
                    case REMOVE_LINE -> {
                        if (act.index() >= 0 && act.index() < lines.size()) {
                            lines.remove(act.index());
                        }
                    }
                    case REMOVE_CONTAINS -> {
                        if (act.matchText() != null) {
                            String needle = act.matchText().toLowerCase(Locale.ROOT);
                            lines.removeIf(c -> c.getString().toLowerCase(Locale.ROOT).contains(needle));
                        }
                    }
                    case REMOVE_EXACT -> {
                        if (act.matchText() != null) {
                            lines.removeIf(c -> c.getString().equals(act.matchText()));
                        }
                    }
                    case DYNAMIC -> {
                        if (act.dynamicHandlerId() == null) break;
                        // Never invoke Lua VM from background JEI/SearchTree worker threads (Worker-Main-*)!
                        Minecraft mc = Minecraft.getInstance();
                        if (mc != null && !mc.isSameThread()) break;
                        Optional<LiveCallbackRegistry.CallbackEntry> cb = runtime.callbackRegistry().get(act.dynamicHandlerId(), "tooltip");
                        if (cb.isPresent() && cb.get().callable() instanceof LuaFunction fn) {
                            LuaTable ctx = new LuaTable();
                            ctx.rawset("item", ItemBridge.wrapItemStack(stack));
                            if (player != null) ctx.rawset("player", WorldBridge.wrapPlayer(player));
                            ctx.rawset("shift", ValueFactory.valueOf(shift));
                            ctx.rawset("ctrl", ValueFactory.valueOf(ctrl));
                            ctx.rawset("alt", ValueFactory.valueOf(alt));
                            ctx.rawset("advanced", ValueFactory.valueOf(isAdvanced));
                            LuaTable currentLines = new LuaTable();
                            for (int i = 0; i < lines.size(); i++) {
                                currentLines.rawset(i + 1, LuaUtf8.toLua(lines.get(i).getString()));
                            }
                            ctx.rawset("lines", currentLines);
                            ctx.rawset("add", LibFunction.create((st, lineVal) -> {
                                lines.add(TextBridge.fromLua(lineVal));
                                return Constants.NIL;
                            }));
                            ctx.rawset("clear", LibFunction.create(st -> {
                                lines.clear();
                                return Constants.NIL;
                            }));
                            try {
                                LuaValue ret = runtime.invokeFunction(fn, ctx);
                                if (ret instanceof LuaTable retTbl) {
                                    for (String s : LuaValueCodec.toStringList(retTbl)) {
                                        lines.add(TextBridge.parseMiniString(s));
                                    }
                                } else if (ret.isString()) {
                                    lines.add(TextBridge.parseMiniString(LuaUtf8.toJava(ret)));
                                }
                            } catch (Exception e) {
                                mod.reportScriptError("Dynamic tooltip " + act.dynamicHandlerId(), e);
                            }
                        }
                    }
                    default -> {}
                }
            }
        }
    }
}
