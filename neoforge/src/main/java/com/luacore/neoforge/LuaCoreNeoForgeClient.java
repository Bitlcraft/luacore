package com.luacore.neoforge;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.TextBridge;
import com.luacore.mc.client.DynamicBlockEntityRenderer;
import com.luacore.mc.client.DynamicMenuScreen;
import com.luacore.mc.client.HudOverlayRenderer;
import com.luacore.mc.content.LuaCoreDataComponents;
import com.luacore.mc.net.ServerPackSync;
import com.luacore.runtime.dsl.IngredientSpec;
import com.luacore.runtime.dsl.TooltipRuleSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

public final class LuaCoreNeoForgeClient {
    private LuaCoreNeoForgeClient() {}

    public static void init(IEventBus modBus) {
        modBus.addListener((FMLClientSetupEvent e) -> LuaCoreMod.get().reloadClientScripts());

        modBus.addListener((RegisterClientReloadListenersEvent e) ->
                e.registerReloadListener((barrier, mgr, prepProf, reloadProf, bgExec, gameExec) ->
                        barrier.wait(net.minecraft.util.Unit.INSTANCE).thenRunAsync(() -> {
                            DynamicBlockEntityRenderer.clearCache();
                            LuaCoreMod.get().reloadClientScripts();
                        }, gameExec)));

        modBus.addListener((EntityRenderersEvent.RegisterRenderers e) ->
                e.registerBlockEntityRenderer(LuaCoreDataComponents.DYNAMIC_BLOCK_ENTITY, DynamicBlockEntityRenderer::new));

        modBus.addListener((RegisterMenuScreensEvent e) ->
                e.register(LuaCoreDataComponents.DYNAMIC_MENU, DynamicMenuScreen::new));

        modBus.addListener((RegisterGuiLayersEvent e) ->
                e.registerAboveAll(LuaCoreConstants.id("hud_overlay"), (guiGraphics, deltaTracker) ->
                        HudOverlayRenderer.renderIngame(guiGraphics)));

        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> ServerPackSync.onClientDisconnect());

        NeoForge.EVENT_BUS.addListener((ItemTooltipEvent e) -> {
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            if (mod == null) return;
            var rules = mod.clientSystems().tooltipRules();
            if (rules.isEmpty()) return;

            boolean shift = Screen.hasShiftDown();
            boolean ctrl = Screen.hasControlDown();
            boolean alt = Screen.hasAltDown();
            boolean adv = e.getFlags().isAdvanced();
            var player = Minecraft.getInstance().player;
            boolean creative = player != null && player.isCreative();

            for (TooltipRuleSpec.Rule rule : rules) {
                if (!rule.requirements().matches(shift, ctrl, alt, adv, creative,
                        st -> player != null && mod.runtime().stageStore().has(player.getUUID(), st))) {
                    continue;
                }
                if (!ItemBridge.fromIngredientSpec(IngredientSpec.parse(rule.filterSpec())).test(e.getItemStack())) {
                    continue;
                }
                for (TooltipRuleSpec.Action act : rule.actions()) {
                    switch (act.type()) {
                        case CLEAR -> e.getToolTip().clear();
                        case ADD -> act.lines().forEach(line -> e.getToolTip().add(TextBridge.parseMiniString(line)));
                        default -> {}
                    }
                }
            }
        });
    }

    public static void triggerResourceReload(String reason) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.execute(() -> {
                LuaCoreConstants.LOG.info("[LuaCore] Reloading client resource packs ({})", reason);
                mc.reloadResourcePacks();
            });
        }
    }
}
