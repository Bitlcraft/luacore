package com.luacore.fabric;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.NbtBridge;
import com.luacore.mc.bridge.TextBridge;
import com.luacore.mc.client.DynamicBlockEntityRenderer;
import com.luacore.mc.client.DynamicMenuScreen;
import com.luacore.mc.client.HudOverlayRenderer;
import com.luacore.mc.content.LuaCoreDataComponents;
import com.luacore.mc.net.LuaCorePayloads;
import com.luacore.mc.net.ServerPackSync;
import com.luacore.runtime.dsl.HudWidgetSpec;
import com.luacore.runtime.dsl.IngredientSpec;
import com.luacore.runtime.dsl.TooltipRuleSpec;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.ValueFactory;

import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.List;

public final class LuaCoreFabricClient implements ClientModInitializer {
    private static final Gson GSON = new Gson();
    private static final Type HUD_LIST_TYPE = new TypeToken<List<HudWidgetSpec>>() {}.getType();

    @Override
    public void onInitializeClient() {
        MenuScreens.register(LuaCoreDataComponents.DYNAMIC_MENU, DynamicMenuScreen::new);
        BlockEntityRenderers.register(LuaCoreDataComponents.DYNAMIC_BLOCK_ENTITY, DynamicBlockEntityRenderer::new);

        HudRenderCallback.EVENT.register((guiGraphics, tickCounter) ->
                HudOverlayRenderer.renderIngame(guiGraphics));

        ItemTooltipCallback.EVENT.register((stack, tooltipContext, tooltipType, lines) -> {
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            if (mod == null) return;
            var rules = mod.clientSystems().tooltipRules();
            if (rules.isEmpty()) return;

            boolean shift = Screen.hasShiftDown();
            boolean ctrl = Screen.hasControlDown();
            boolean alt = Screen.hasAltDown();
            boolean adv = tooltipType.isAdvanced();
            var player = Minecraft.getInstance().player;
            boolean creative = player != null && player.isCreative();

            for (TooltipRuleSpec.Rule rule : rules) {
                if (!rule.requirements().matches(shift, ctrl, alt, adv, creative,
                        st -> player != null && mod.runtime().stageStore().has(player.getUUID(), st))) {
                    continue;
                }
                if (!ItemBridge.fromIngredientSpec(IngredientSpec.parse(rule.filterSpec())).test(stack)) {
                    continue;
                }
                for (TooltipRuleSpec.Action act : rule.actions()) {
                    switch (act.type()) {
                        case CLEAR -> lines.clear();
                        case ADD -> act.lines().forEach(l -> lines.add(TextBridge.parseMiniString(l)));
                        default -> {}
                    }
                }
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(LuaCorePayloads.CustomDataPayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() -> {
                    LuaTable tbl = new LuaTable();
                    tbl.rawset("channel", ValueFactory.valueOf(payload.channel()));
                    tbl.rawset("data", NbtBridge.wrapCompound(payload.data()));
                    LuaCoreMod.get().runtime().dispatchLuaEvent("network.data_received", payload.channel(), true, tbl);
                }));

        ClientPlayNetworking.registerGlobalReceiver(LuaCorePayloads.HudSyncPayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() -> {
                    List<HudWidgetSpec> widgets = GSON.fromJson(payload.widgetsJson(), HUD_LIST_TYPE);
                    LuaCoreMod.get().clientSystems().replaceClientHudWidgets(widgets == null ? List.of() : widgets, payload.clearFirst());
                }));

        ClientPlayNetworking.registerGlobalReceiver(LuaCorePayloads.StageSyncPayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() -> {
                    var player = ctx.client().player;
                    if (player != null) {
                        List<String> list = payload.stagesCsv().isBlank() ? List.of() : Arrays.asList(payload.stagesCsv().split(","));
                        LuaCoreMod.get().runtime().stageStore().setAll(player.getUUID(), list);
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(LuaCorePayloads.DynamicContentSyncPayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() ->
                        LuaCoreMod.get().contentManager().applyRemoteSnapshotJson(payload.contentJson())));

        ClientPlayNetworking.registerGlobalReceiver(LuaCorePayloads.ServerPackChunkPayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() -> ServerPackSync.handleChunkOnClient(payload)));

        ClientPlayNetworking.registerGlobalReceiver(LuaCorePayloads.ForceTextureReloadPayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() -> ServerPackSync.handleForceReloadOnClient(payload)));

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                client.execute(ServerPackSync::onClientDisconnect));

        LuaCoreMod.get().reloadClientScripts();
    }

    public static void triggerResourceReload(String reason) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.execute(() -> {
                DynamicBlockEntityRenderer.clearCache();
                LuaCoreConstants.LOG.info("[LuaCore] Reloading client resource packs ({})", reason);
                mc.reloadResourcePacks();
            });
        }
    }

    public static void sendToServer(CustomPacketPayload payload) {
        ClientPlayNetworking.send(payload);
    }
}
