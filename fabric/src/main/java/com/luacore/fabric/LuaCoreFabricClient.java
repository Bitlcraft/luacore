package com.luacore.fabric;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.NbtBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.mc.client.ClientRuntimeHelper;
import com.luacore.mc.client.ClientSystems;
import com.luacore.mc.client.DynamicBlockEntityRenderer;
import com.luacore.mc.client.DynamicMenuScreen;
import com.luacore.mc.client.HudOverlayRenderer;
import com.luacore.mc.client.LuaCoreToast;
import com.luacore.mc.client.RemoteModsOfferScreen;
import com.luacore.mc.client.ScreenCustomizationManager;
import com.luacore.mc.client.entity.LuaCoreEntityRenderer;
import com.luacore.mc.client.entity.LuaCoreProjectileRenderer;
import com.luacore.mc.client.model.BlockbenchItemRenderer;
import com.luacore.mc.client.model.BlockbenchModelManager;
import com.luacore.mc.content.LuaCoreBlockEntity;
import com.luacore.mc.content.LuaCoreDataComponents;
import com.luacore.mc.entity.LuaCoreProjectileEntity;
import com.luacore.mc.net.LanModSync;
import com.luacore.mc.net.LuaCorePayloads;
import com.luacore.mc.net.ServerPackSync;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.dsl.HudWidgetSpec;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandlerRegistry;
import net.fabricmc.fabric.api.client.render.fluid.v1.SimpleFluidRenderHandler;
import net.fabricmc.fabric.api.client.rendering.v1.BuiltinItemRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.FlowingFluid;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.ValueFactory;
import org.squiddev.cobalt.function.LuaFunction;

import java.lang.reflect.Type;
import java.util.*;

public final class LuaCoreFabricClient implements ClientModInitializer {
    private static final Gson GSON = new Gson();
    private static final Type HUD_LIST_TYPE = new TypeToken<List<HudWidgetSpec>>() {}.getType();
    private static final Map<String, KeyMapping> REGISTERED_KEYS = new LinkedHashMap<>();

    @SuppressWarnings("unchecked")
    @Override
    public void onInitializeClient() {
        LuaCoreMod mod = LuaCoreMod.get();
        MenuScreens.register(LuaCoreDataComponents.DYNAMIC_MENU, DynamicMenuScreen::new);
        BlockEntityRenderers.register(LuaCoreDataComponents.DYNAMIC_BLOCK_ENTITY, DynamicBlockEntityRenderer::new);

        // 1. Register 3D Blockbench Entity Renderers for ALL Dynamic Carriers + Native Entities!
        for (Map.Entry<String, EntityType<? extends Entity>> entry : LuaCoreDataComponents.DYNAMIC_ENTITY_CARRIERS.entrySet()) {
            if ("projectile".equals(entry.getKey())) {
                EntityRendererRegistry.register((EntityType<LuaCoreProjectileEntity>) entry.getValue(), LuaCoreProjectileRenderer::new);
            } else {
                EntityRendererRegistry.register((EntityType) entry.getValue(), LuaCoreEntityRenderer::new);
            }
        }
        for (Map.Entry<String, EntityType<? extends Entity>> entry : LuaCoreDataComponents.NATIVE_ENTITIES.entrySet()) {
            String ck = mod.contentManager().getEntityDef(entry.getKey())
                    .map(ContentDefinition.EntityDef::carrierKey).orElse("monster");
            if ("projectile".equals(ck)) {
                EntityRendererRegistry.register((EntityType<LuaCoreProjectileEntity>) entry.getValue(), LuaCoreProjectileRenderer::new);
            } else {
                EntityRendererRegistry.register((EntityType) entry.getValue(), LuaCoreEntityRenderer::new);
            }
        }

        // 2. Register Fabric Custom Fluid Render Handlers (tint + still/flowing textures!)
        for (ContentDefinition.FluidDef def : mod.contentManager().allFluids()) {
            FlowingFluid src = LuaCoreDataComponents.FLUID_SOURCES.get(def.id());
            FlowingFluid flw = LuaCoreDataComponents.FLUID_FLOWING.get(def.id());
            if (src != null && flw != null) {
                FluidRenderHandlerRegistry.INSTANCE.register(src, flw, new SimpleFluidRenderHandler(
                        LuaCoreConstants.parseId(def.stillTexture()),
                        LuaCoreConstants.parseId(def.flowingTexture()),
                        def.tintColor()
                ));
            }
        }

        // 3. Register Fabric 3D Blockbench BuiltinItemRenderers (dynamic carriers + native 3D items/blocks)!
        BuiltinItemRendererRegistry.DynamicItemRenderer bbItemRenderer = (stack, mode, matrices, vertexConsumers, light, overlay) ->
                BlockbenchItemRenderer.getInstance().renderByItem(stack, mode, matrices, vertexConsumers, light, overlay);
        for (Item carrier : LuaCoreDataComponents.DYNAMIC_ITEM_CARRIERS.values()) {
            BuiltinItemRendererRegistry.INSTANCE.register(carrier, bbItemRenderer);
        }
        for (ContentDefinition.ItemDef def : mod.contentManager().allItems()) {
            if ((def.model3d() != null && !def.model3d().isBlank())
                    || (def.modelBbmodelBase64() != null && !def.modelBbmodelBase64().isBlank())) {
                ResourceLocation rl = LuaCoreConstants.parseId(def.id());
                if (BuiltInRegistries.ITEM.containsKey(rl)) {
                    BuiltinItemRendererRegistry.INSTANCE.register(BuiltInRegistries.ITEM.get(rl), bbItemRenderer);
                }
            }
        }
        for (ContentDefinition.BlockDef def : mod.contentManager().allBlocks()) {
            if (!def.noItem() && ((def.model3d() != null && !def.model3d().isBlank())
                    || (def.modelBbmodelBase64() != null && !def.modelBbmodelBase64().isBlank()))) {
                ResourceLocation rl = LuaCoreConstants.parseId(def.id());
                if (BuiltInRegistries.ITEM.containsKey(rl)) {
                    BuiltinItemRendererRegistry.INSTANCE.register(BuiltInRegistries.ITEM.get(rl), bbItemRenderer);
                }
            }
        }

        // 4. Color Providers (item tints, spawn eggs, fluid buckets, tinted blocks, portals!)
        List<Item> tintedItems = new ArrayList<>(LuaCoreDataComponents.DYNAMIC_ITEM_CARRIERS.values());
        for (ContentDefinition.ItemDef def : mod.contentManager().allItems()) {
            if (!def.tintColors().isEmpty()) {
                ResourceLocation rl = LuaCoreConstants.parseId(def.id());
                if (BuiltInRegistries.ITEM.containsKey(rl)) tintedItems.add(BuiltInRegistries.ITEM.get(rl));
            }
        }
        if (!tintedItems.isEmpty()) {
            ColorProviderRegistry.ITEM.register((stack, tintIndex) -> {
                String id = ItemBridge.logicalItemId(stack);
                var defOpt = mod.contentManager().getItemDef(id);
                if (defOpt.isPresent() && defOpt.get().tintColors().containsKey(tintIndex)) {
                    return 0xFF000000 | (defOpt.get().tintColors().get(tintIndex) & 0xFFFFFF);
                }
                return -1;
            }, tintedItems.toArray(Item[]::new));
        }
        for (ContentDefinition.FluidDef fDef : mod.contentManager().allFluids()) {
            Item bucket = LuaCoreDataComponents.FLUID_BUCKETS.get(fDef.id());
            if (bucket != null) {
                int color = 0xFF000000 | (fDef.tintColor() & 0xFFFFFF);
                ColorProviderRegistry.ITEM.register((stack, tintIndex) -> tintIndex == 1 ? color : -1, bucket);
            }
        }
        if (LuaCoreDataComponents.PORTAL_BLOCK != null) {
            ColorProviderRegistry.BLOCK.register((state, level, pos, tintIndex) -> {
                if (level != null && pos != null && level.getBlockEntity(pos) instanceof LuaCoreBlockEntity be) {
                    int c = be.customData().getInt("tint");
                    if (c != 0) return 0xFF000000 | (c & 0xFFFFFF);
                }
                return 0xFF8844FF;
            }, LuaCoreDataComponents.PORTAL_BLOCK);
        }
        List<Block> tintedBlocks = new ArrayList<>();
        for (ContentDefinition.BlockDef def : mod.contentManager().allBlocks()) {
            if (def.tintColor() != 0) {
                ResourceLocation rl = LuaCoreConstants.parseId(def.id());
                if (BuiltInRegistries.BLOCK.containsKey(rl)) tintedBlocks.add(BuiltInRegistries.BLOCK.get(rl));
            }
        }
        if (!tintedBlocks.isEmpty()) {
            ColorProviderRegistry.BLOCK.register((state, level, pos, tintIndex) -> {
                String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
                return mod.contentManager().getBlockDef(id)
                        .filter(d -> d.tintColor() != 0)
                        .map(d -> 0xFF000000 | (d.tintColor() & 0xFFFFFF))
                        .orElse(-1);
            }, tintedBlocks.toArray(Block[]::new));
        }

        ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
            if (mod.mainConfig().enableCustomWindowBranding) {
                ClientRuntimeHelper.applySafeWindowIcon(mod, mod.mainConfig().windowIcon);
            }
        });

        if (mod.mainConfig().enableTrinketsIntegration && FabricLoader.getInstance().isModLoaded("trinkets")) {
            com.luacore.fabric.compat.TrinketsClientCompatFabric.initClient(mod);
        }

        // 5. Screen customization API, LAN offer UI hooks & Keybinds (`luacore.keybinds.register(...)`)
        ScreenCustomizationManager.installLuaBindings(mod);
        mod.clientSystems().setClientScreenResetHook(ScreenCustomizationManager::resetClientHooks);
        registerLanOfferUiHooks();
        mod.reloadClientScripts();
        for (ClientSystems.KeybindSpec spec : mod.clientSystems().keybinds()) {
            KeyMapping km = KeyBindingHelper.registerKeyBinding(
                    new KeyMapping(spec.id(), InputConstants.Type.KEYSYM, spec.defaultKeyCode(), spec.category()));
            REGISTERED_KEYS.put(spec.id(), km);
        }
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (REGISTERED_KEYS.isEmpty() || client.player == null) return;
            for (Map.Entry<String, KeyMapping> entry : REGISTERED_KEYS.entrySet()) {
                while (entry.getValue().consumeClick()) {
                    Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(entry.getKey(), "on_press");
                    if (cb.isPresent() && cb.get().callable() instanceof LuaFunction fn) {
                        LuaTable ctx = new LuaTable();
                        ctx.rawset("key", ValueFactory.valueOf(entry.getKey()));
                        ctx.rawset("player", WorldBridge.wrapPlayer(client.player));
                        try {
                            mod.runtime().invokeFunction(fn, ctx);
                        } catch (Exception ex) {
                            mod.reportScriptError("Keybind " + entry.getKey() + " on_press", ex);
                        }
                    }
                }
            }
        });

        // 6. Resource reload listener (clears 3D model caches & reloads client scripts on F3+T!)
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override public ResourceLocation getFabricId() { return LuaCoreConstants.id("client_reload"); }
            @Override public void onResourceManagerReload(ResourceManager manager) {
                DynamicBlockEntityRenderer.clearCache();
                BlockbenchModelManager.clearCache();
                BlockbenchItemRenderer.clearControllers();
                LuaCoreMod.get().reloadClientScripts();
            }
        });

        // 7. HUD ingame + screen overlays, Title/Pause/CreateWorld hooks & dynamic tooltips
        HudRenderCallback.EVENT.register((guiGraphics, tickCounter) ->
                HudOverlayRenderer.renderIngame(guiGraphics));
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            var buttons = Screens.getButtons(screen);
            ScreenCustomizationManager.onScreenInit(
                    screen,
                    buttons::add,
                    el -> {
                        if (el instanceof net.minecraft.client.gui.components.AbstractWidget aw) buttons.remove(aw);
                    },
                    buttons
            );
            ScreenEvents.afterRender(screen).register((scr, graphics, mouseX, mouseY, tickDelta) -> {
                ScreenCustomizationManager.onScreenRenderPost(scr, graphics, mouseX, mouseY, tickDelta);
                HudOverlayRenderer.renderScreen(graphics);
            });
        });

        ItemTooltipCallback.EVENT.register((stack, tooltipContext, tooltipType, lines) ->
                ClientRuntimeHelper.applyTooltipRules(mod, stack, lines, tooltipType.isAdvanced()));

        // 8. Networking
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

        ClientPlayNetworking.registerGlobalReceiver(LuaCorePayloads.WorldModOfferPayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() -> LanModSync.handleOfferOnClient(payload)));

        ClientPlayNetworking.registerGlobalReceiver(LuaCorePayloads.RemoteModChunkPayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() -> LanModSync.handleRemoteModChunkOnClient(payload)));

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                client.execute(ServerPackSync::onClientDisconnect));
    }

    public static void triggerResourceReload(String reason) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.execute(() -> {
                DynamicBlockEntityRenderer.clearCache();
                BlockbenchModelManager.clearCache();
                BlockbenchItemRenderer.clearControllers();
                LuaCoreConstants.LOG.info("[LuaCore] Reloading client resource packs ({})", reason);
                mc.reloadResourcePacks();
            });
        }
    }

    public static void disconnectFromServer(net.minecraft.network.chat.Component reason) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.execute(() -> {
                if (mc.getConnection() != null) {
                    mc.getConnection().getConnection().disconnect(reason);
                }
            });
        }
    }

    public static void showToast(
            net.minecraft.network.chat.Component title,
            net.minecraft.network.chat.Component subtitle,
            net.minecraft.world.item.ItemStack icon
    ) {
        LuaCoreToast.show(title, subtitle, icon, 4500L);
    }

    private static void registerLanOfferUiHooks() {
        LanModSync.registerClientUiHooks(
                offer -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null) mc.execute(() -> mc.setScreen(new RemoteModsOfferScreen(offer)));
                },
                progress -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null) mc.execute(() -> {
                        if (mc.screen instanceof RemoteModsOfferScreen rs) rs.updateProgress(progress);
                    });
                },
                () -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null) mc.execute(() -> {
                        if (mc.screen instanceof RemoteModsOfferScreen) mc.setScreen(null);
                    });
                }
        );
    }

    public static void sendToServer(CustomPacketPayload payload) {
        ClientPlayNetworking.send(payload);
    }
}
