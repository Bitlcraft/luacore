package com.luacore.neoforge;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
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
import com.luacore.mc.entity.*;
import com.luacore.mc.net.LanModSync;
import com.luacore.mc.net.ServerPackSync;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.dsl.ContentDefinition;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.fluids.FluidType;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.ValueFactory;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.*;

public final class LuaCoreNeoForgeClient {
    private static final Map<String, KeyMapping> REGISTERED_KEYS = new LinkedHashMap<>();

    private LuaCoreNeoForgeClient() {}

    @SuppressWarnings("unchecked")
    public static void init(IEventBus modBus) {
        modBus.addListener((FMLClientSetupEvent e) -> {
            LuaCoreMod mod = LuaCoreMod.get();
            ScreenCustomizationManager.installLuaBindings(mod);
            mod.clientSystems().setClientScreenResetHook(ScreenCustomizationManager::resetClientHooks);
            registerLanOfferUiHooks();
            mod.onBootRegistriesFinished();
            mod.reloadClientScripts();
            e.enqueueWork(() -> {
                if (mod.mainConfig().enableCustomWindowBranding) {
                    ClientRuntimeHelper.applySafeWindowIcon(mod, mod.mainConfig().windowIcon);
                }
                if (mod.mainConfig().enableCuriosIntegration && ModList.get().isLoaded("curios")) {
                    com.luacore.neoforge.compat.CuriosClientCompatNeoForge.initClient(mod);
                }
            });
        });

        modBus.addListener((RegisterClientReloadListenersEvent e) ->
                e.registerReloadListener((barrier, mgr, prepProf, reloadProf, bgExec, gameExec) ->
                        barrier.wait(net.minecraft.util.Unit.INSTANCE).thenRunAsync(() -> {
                            DynamicBlockEntityRenderer.clearCache();
                            BlockbenchModelManager.clearCache();
                            BlockbenchItemRenderer.clearControllers();
                            LuaCoreMod.get().reloadClientScripts();
                        }, gameExec)));

        modBus.addListener((EntityRenderersEvent.RegisterRenderers e) -> {
            e.registerBlockEntityRenderer(LuaCoreDataComponents.DYNAMIC_BLOCK_ENTITY, DynamicBlockEntityRenderer::new);

            // Register 3D Blockbench Entity Renderers for ALL Dynamic Carriers + Native Custom Entities!
            for (Map.Entry<String, EntityType<? extends Entity>> entry : LuaCoreDataComponents.DYNAMIC_ENTITY_CARRIERS.entrySet()) {
                if ("projectile".equals(entry.getKey())) {
                    e.registerEntityRenderer((EntityType<LuaCoreProjectileEntity>) entry.getValue(), LuaCoreProjectileRenderer::new);
                } else {
                    e.registerEntityRenderer((EntityType) entry.getValue(), LuaCoreEntityRenderer::new);
                }
            }
            LuaCoreMod mod = LuaCoreMod.get();
            for (Map.Entry<String, EntityType<? extends Entity>> entry : LuaCoreDataComponents.NATIVE_ENTITIES.entrySet()) {
                String ck = mod.contentManager().getEntityDef(entry.getKey())
                        .map(ContentDefinition.EntityDef::carrierKey).orElse("monster");
                if ("projectile".equals(ck)) {
                    e.registerEntityRenderer((EntityType<LuaCoreProjectileEntity>) entry.getValue(), LuaCoreProjectileRenderer::new);
                } else {
                    e.registerEntityRenderer((EntityType) entry.getValue(), LuaCoreEntityRenderer::new);
                }
            }
        });

        modBus.addListener((RegisterClientExtensionsEvent e) -> {
            LuaCoreMod mod = LuaCoreMod.get();
            // 1. Custom Fluid visuals (still/flowing textures + tint!)
            for (ContentDefinition.FluidDef def : mod.contentManager().allFluids()) {
                FluidType ft = LuaCoreNeoForge.NEO_FLUID_TYPES.get(def.id());
                if (ft == null) continue;
                ResourceLocation stillLoc = LuaCoreConstants.parseId(def.stillTexture());
                ResourceLocation flowLoc = LuaCoreConstants.parseId(def.flowingTexture());
                int argb = 0xFF000000 | (def.tintColor() & 0xFFFFFF);
                e.registerFluidType(new IClientFluidTypeExtensions() {
                    @Override public ResourceLocation getStillTexture() { return stillLoc; }
                    @Override public ResourceLocation getFlowingTexture() { return flowLoc; }
                    @Override public int getTintColor() { return argb; }
                }, ft);
            }

            // 2. 3D Blockbench Item Renderer (`builtin/entity` items + dynamic carriers!)
            IClientItemExtensions bbItemExt = new IClientItemExtensions() {
                @Override
                public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                    return BlockbenchItemRenderer.getInstance();
                }
            };
            List<Item> custom3dItems = new ArrayList<>();
            for (Item carrier : LuaCoreDataComponents.DYNAMIC_ITEM_CARRIERS.values()) {
                custom3dItems.add(carrier);
            }
            for (ContentDefinition.ItemDef def : mod.contentManager().allItems()) {
                if ((def.model3d() != null && !def.model3d().isBlank())
                        || (def.modelBbmodelBase64() != null && !def.modelBbmodelBase64().isBlank())) {
                    ResourceLocation rl = LuaCoreConstants.parseId(def.id());
                    if (BuiltInRegistries.ITEM.containsKey(rl)) custom3dItems.add(BuiltInRegistries.ITEM.get(rl));
                }
            }
            for (ContentDefinition.BlockDef def : mod.contentManager().allBlocks()) {
                if (!def.noItem() && ((def.model3d() != null && !def.model3d().isBlank())
                        || (def.modelBbmodelBase64() != null && !def.modelBbmodelBase64().isBlank()))) {
                    ResourceLocation rl = LuaCoreConstants.parseId(def.id());
                    if (BuiltInRegistries.ITEM.containsKey(rl)) custom3dItems.add(BuiltInRegistries.ITEM.get(rl));
                }
            }
            if (!custom3dItems.isEmpty()) {
                e.registerItem(bbItemExt, custom3dItems.toArray(Item[]::new));
            }
        });

        modBus.addListener((RegisterMenuScreensEvent e) ->
                e.register(LuaCoreDataComponents.DYNAMIC_MENU, DynamicMenuScreen::new));

        modBus.addListener((RegisterGuiLayersEvent e) ->
                e.registerAboveAll(LuaCoreConstants.id("hud_overlay"), (guiGraphics, deltaTracker) ->
                        HudOverlayRenderer.renderIngame(guiGraphics)));

        modBus.addListener((RegisterKeyMappingsEvent e) -> {
            LuaCoreMod mod = LuaCoreMod.get();
            if (mod.clientSystems().keybinds().isEmpty()) {
                mod.reloadClientScripts();
            }
            REGISTERED_KEYS.clear();
            for (ClientSystems.KeybindSpec spec : mod.clientSystems().keybinds()) {
                KeyMapping km = new KeyMapping(spec.id(), InputConstants.Type.KEYSYM, spec.defaultKeyCode(), spec.category());
                e.register(km);
                REGISTERED_KEYS.put(spec.id(), km);
            }
        });

        modBus.addListener((RegisterColorHandlersEvent.Item e) -> {
            LuaCoreMod mod = LuaCoreMod.get();
            List<Item> tintedItems = new ArrayList<>(LuaCoreDataComponents.DYNAMIC_ITEM_CARRIERS.values());
            for (ContentDefinition.ItemDef def : mod.contentManager().allItems()) {
                if (!def.tintColors().isEmpty()) {
                    ResourceLocation rl = LuaCoreConstants.parseId(def.id());
                    if (BuiltInRegistries.ITEM.containsKey(rl)) tintedItems.add(BuiltInRegistries.ITEM.get(rl));
                }
            }
            for (ContentDefinition.FluidDef fDef : mod.contentManager().allFluids()) {
                Item bucket = LuaCoreDataComponents.FLUID_BUCKETS.get(fDef.id());
                if (bucket != null) {
                    int color = 0xFF000000 | (fDef.tintColor() & 0xFFFFFF);
                    e.register((stack, tintIndex) -> tintIndex == 1 ? color : -1, bucket);
                }
            }
            if (!tintedItems.isEmpty()) {
                e.register((stack, tintIndex) -> {
                    String id = ItemBridge.logicalItemId(stack);
                    var defOpt = mod.contentManager().getItemDef(id);
                    if (defOpt.isPresent() && defOpt.get().tintColors().containsKey(tintIndex)) {
                        return 0xFF000000 | (defOpt.get().tintColors().get(tintIndex) & 0xFFFFFF);
                    }
                    return -1;
                }, tintedItems.toArray(Item[]::new));
            }
        });

        modBus.addListener((RegisterColorHandlersEvent.Block e) -> {
            LuaCoreMod mod = LuaCoreMod.get();
            if (LuaCoreDataComponents.PORTAL_BLOCK != null) {
                e.register((state, level, pos, tintIndex) -> {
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
                e.register((state, level, pos, tintIndex) -> {
                    String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
                    return mod.contentManager().getBlockDef(id)
                            .filter(d -> d.tintColor() != 0)
                            .map(d -> 0xFF000000 | (d.tintColor() & 0xFFFFFF))
                            .orElse(-1);
                }, tintedBlocks.toArray(Block[]::new));
            }
        });

        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> ServerPackSync.onClientDisconnect());

        NeoForge.EVENT_BUS.addListener((ScreenEvent.Init.Post e) ->
                ScreenCustomizationManager.onScreenInit(e.getScreen(), e::addListener, e::removeListener, e.getListenersList()));

        NeoForge.EVENT_BUS.addListener((ScreenEvent.Render.Post e) -> {
            ScreenCustomizationManager.onScreenRenderPost(
                    e.getScreen(), e.getGuiGraphics(), e.getMouseX(), e.getMouseY(), e.getPartialTick());
            HudOverlayRenderer.renderScreen(e.getGuiGraphics());
        });

        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> {
            if (REGISTERED_KEYS.isEmpty()) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null) return;
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            if (mod == null) return;
            for (Map.Entry<String, KeyMapping> entry : REGISTERED_KEYS.entrySet()) {
                while (entry.getValue().consumeClick()) {
                    Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(entry.getKey(), "on_press");
                    if (cb.isPresent() && cb.get().callable() instanceof LuaFunction fn) {
                        LuaTable ctx = new LuaTable();
                        ctx.rawset("key", ValueFactory.valueOf(entry.getKey()));
                        ctx.rawset("player", WorldBridge.wrapPlayer(mc.player));
                        try {
                            mod.runtime().invokeFunction(fn, ctx);
                        } catch (Exception ex) {
                            mod.reportScriptError("Keybind " + entry.getKey() + " on_press", ex);
                        }
                    }
                }
            }
        });

        NeoForge.EVENT_BUS.addListener((ItemTooltipEvent e) -> {
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            if (mod != null) {
                ClientRuntimeHelper.applyTooltipRules(mod, e.getItemStack(), e.getToolTip(), e.getFlags().isAdvanced());
            }
        });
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
}
