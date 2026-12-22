package com.luacore.neoforge;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.NbtBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.mc.command.LuaCoreCommands;
import com.luacore.mc.content.*;
import com.luacore.mc.net.LuaCorePayloads;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.dsl.HudWidgetSpec;
import com.luacore.runtime.event.EventResult;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.brewing.RegisterBrewingRecipesEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.furnace.FurnaceFuelBurnTimeEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.village.VillagerTradesEvent;
import net.neoforged.neoforge.event.village.WandererTradesEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.ValueFactory;

import java.lang.reflect.Type;
import java.util.*;

@Mod(LuaCoreConstants.MOD_ID)
public final class LuaCoreNeoForge {
    private static final Gson GSON = new Gson();
    private static final Type HUD_LIST_TYPE = new TypeToken<List<HudWidgetSpec>>() {}.getType();

    public LuaCoreNeoForge(IEventBus modBus) {
        LuaCoreMod mod = LuaCoreMod.init();

        modBus.addListener((RegisterEvent event) -> onRegister(event, mod));
        modBus.addListener((AddPackFindersEvent event) ->
                event.addRepositorySource(consumer -> mod.virtualPacks().registerPacks(event.getPackType(), consumer)));
        modBus.addListener(this::registerPayloads);

        IEventBus gameBus = NeoForge.EVENT_BUS;
        gameBus.addListener((RegisterCommandsEvent e) -> LuaCoreCommands.register(e.getDispatcher()));
        gameBus.addListener((ServerStartingEvent e) -> mod.onServerStarting(e.getServer()));
        gameBus.addListener((ServerStoppingEvent e) -> mod.onServerStopping(e.getServer()));
        gameBus.addListener((ServerTickEvent.Post e) -> mod.onServerTick(e.getServer()));

        gameBus.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer sp) {
                mod.onPlayerJoin(sp);
            }
        });

        gameBus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            LuaTable payload = new LuaTable();
            payload.rawset("player", WorldBridge.wrapPlayer(e.getEntity()));
            mod.runtime().dispatchLuaEvent("player.logged_out", null, false, payload);
        });

        gameBus.addListener((BlockEvent.BreakEvent e) -> {
            String blockId = BuiltInRegistries.BLOCK.getKey(e.getState().getBlock()).toString();
            if (!mod.runtime().eventBus().hasListeners("block.broken", blockId)) return;
            LuaTable payload = new LuaTable();
            payload.rawset("block", WorldBridge.wrapBlock(e.getPlayer().level(), e.getPos()));
            payload.rawset("player", WorldBridge.wrapPlayer(e.getPlayer()));
            payload.rawset("pos", WorldBridge.wrapPos(e.getPos()));
            EventResult res = mod.runtime().dispatchLuaEvent("block.broken", blockId, true, payload);
            if (res.isCancelled()) e.setCanceled(true);
        });

        gameBus.addListener((PlayerInteractEvent.RightClickBlock e) -> {
            if (e.getHand() != InteractionHand.MAIN_HAND) return; // Prevents classic double-fire footgun!
            String blockId = BuiltInRegistries.BLOCK.getKey(e.getLevel().getBlockState(e.getPos()).getBlock()).toString();
            if (!mod.runtime().eventBus().hasListeners("block.right_clicked", blockId)) return;
            LuaTable payload = new LuaTable();
            payload.rawset("block", WorldBridge.wrapBlock(e.getLevel(), e.getPos()));
            payload.rawset("player", WorldBridge.wrapPlayer(e.getEntity()));
            payload.rawset("item", ItemBridge.wrapItemStack(e.getItemStack()));
            payload.rawset("hand", ValueFactory.valueOf("main"));
            EventResult res = mod.runtime().dispatchLuaEvent("block.right_clicked", blockId, true, payload);
            if (res.isCancelled()) e.setCanceled(true);
        });

        gameBus.addListener((PlayerInteractEvent.RightClickItem e) -> {
            String itemId = ItemBridge.logicalItemId(e.getItemStack());
            if (!mod.runtime().eventBus().hasListeners("item.right_clicked", itemId)) return;
            LuaTable payload = new LuaTable();
            payload.rawset("player", WorldBridge.wrapPlayer(e.getEntity()));
            payload.rawset("item", ItemBridge.wrapItemStack(e.getItemStack()));
            payload.rawset("hand", ValueFactory.valueOf(e.getHand() == InteractionHand.MAIN_HAND ? "main" : "off"));
            EventResult res = mod.runtime().dispatchLuaEvent("item.right_clicked", itemId, true, payload);
            if (res.isCancelled()) e.setCanceled(true);
        });

        gameBus.addListener((LivingDamageEvent.Pre e) -> {
            String entId = BuiltInRegistries.ENTITY_TYPE.getKey(e.getEntity().getType()).toString();
            if (!mod.runtime().eventBus().hasListeners("entity.hurt", entId)) return;
            LuaTable payload = new LuaTable();
            payload.rawset("entity", WorldBridge.wrapEntity(e.getEntity()));
            payload.rawset("amount", ValueFactory.valueOf(e.getOriginalDamage()));
            EventResult res = mod.runtime().dispatchLuaEvent("entity.hurt", entId, true, payload);
            if (res.isCancelled()) e.setNewDamage(0f);
        });

        gameBus.addListener((LivingDeathEvent e) -> {
            String entId = BuiltInRegistries.ENTITY_TYPE.getKey(e.getEntity().getType()).toString();
            if (!mod.runtime().eventBus().hasListeners("entity.death", entId)) return;
            LuaTable payload = new LuaTable();
            payload.rawset("entity", WorldBridge.wrapEntity(e.getEntity()));
            EventResult res = mod.runtime().dispatchLuaEvent("entity.death", entId, true, payload);
            if (res.isCancelled()) e.setCanceled(true);
        });

        gameBus.addListener((ServerChatEvent e) -> {
            if (mod.runtime().eventBus().hasListeners("player.chat")) {
                LuaTable payload = new LuaTable();
                payload.rawset("player", WorldBridge.wrapPlayer(e.getPlayer()));
                payload.rawset("message", ValueFactory.valueOf(e.getRawText()));
                EventResult res = mod.runtime().dispatchLuaEvent("player.chat", null, true, payload);
                if (res.isCancelled()) {
                    e.setCanceled(true);
                    return;
                }
            }
            if (mod.runtime().eventBus().hasListeners("player.after_chat")) {
                // Fires 1 tick later so bot replies naturally appear AFTER the player's own message!
                ServerPlayer sp = e.getPlayer();
                String raw = e.getRawText();
                sp.getServer().execute(() -> {
                    LuaTable after = new LuaTable();
                    after.rawset("player", WorldBridge.wrapPlayer(sp));
                    after.rawset("message", ValueFactory.valueOf(raw));
                    mod.runtime().dispatchLuaEvent("player.after_chat", null, false, after);
                });
            }
        });

        gameBus.addListener((ExplosionEvent.Start e) -> {
            String dim = e.getLevel().dimension().location().toString();
            if (!mod.runtime().eventBus().hasListeners("level.before_explosion", dim)) return;
            LuaTable payload = new LuaTable();
            payload.rawset("level", WorldBridge.wrapLevel(e.getLevel()));
            EventResult res = mod.runtime().dispatchLuaEvent("level.before_explosion", dim, true, payload);
            if (res.isCancelled()) e.setCanceled(true);
        });

        // Built-in Fuels (`luacore.gameplay.set_fuel` & item `burn_time`)
        gameBus.addListener((FurnaceFuelBurnTimeEvent e) -> {
            ItemStack st = e.getItemStack();
            for (var fuel : mod.vanillaGameplay().fuels()) {
                if (ItemBridge.fromIngredientSpec(com.luacore.runtime.dsl.IngredientSpec.parse(fuel.itemOrTag())).test(st)) {
                    e.setBurnTime(fuel.burnTicks());
                    return;
                }
            }
            mod.contentManager().getItemDef(ItemBridge.logicalItemId(st)).ifPresent(def -> {
                if (def.burnTime() > 0) e.setBurnTime(def.burnTime());
            });
        });

        // Built-in Villager Trades (`luacore.gameplay.add_villager_trade`)
        gameBus.addListener((VillagerTradesEvent e) -> {
            String profId = BuiltInRegistries.VILLAGER_PROFESSION.getKey(e.getType()).toString();
            if (mod.vanillaGameplay().clearedProfessions().contains(profId)) {
                e.getTrades().values().forEach(List::clear);
            }
            for (var spec : mod.vanillaGameplay().villagerTrades()) {
                if (!spec.profession().equals(profId)) continue;
                var tierTrades = e.getTrades().get(spec.level());
                if (tierTrades == null) continue;
                tierTrades.add((trader, rand) -> {
                    ItemStack costA = ItemBridge.fromItemSpec(com.luacore.runtime.dsl.ItemSpec.parse(spec.costA()));
                    ItemStack result = ItemBridge.fromItemSpec(com.luacore.runtime.dsl.ItemSpec.parse(spec.result()));
                    var optB = spec.costB() != null && !spec.costB().isBlank()
                            ? Optional.of(new net.minecraft.world.item.trading.ItemCost(
                                    ItemBridge.fromItemSpec(com.luacore.runtime.dsl.ItemSpec.parse(spec.costB())).getItem(),
                                    ItemBridge.fromItemSpec(com.luacore.runtime.dsl.ItemSpec.parse(spec.costB())).getCount()))
                            : Optional.<net.minecraft.world.item.trading.ItemCost>empty();
                    return new net.minecraft.world.item.trading.MerchantOffer(
                            new net.minecraft.world.item.trading.ItemCost(costA.getItem(), costA.getCount()),
                            optB, result, spec.maxUses(), spec.villagerXp(), spec.priceMultiplier());
                });
            }
        });

        gameBus.addListener((WandererTradesEvent e) -> {
            for (var spec : mod.vanillaGameplay().wanderingTrades()) {
                var targetList = spec.level() >= 2 ? e.getRareTrades() : e.getGenericTrades();
                targetList.add((trader, rand) -> {
                    ItemStack costA = ItemBridge.fromItemSpec(com.luacore.runtime.dsl.ItemSpec.parse(spec.costA()));
                    ItemStack result = ItemBridge.fromItemSpec(com.luacore.runtime.dsl.ItemSpec.parse(spec.result()));
                    return new net.minecraft.world.item.trading.MerchantOffer(
                            new net.minecraft.world.item.trading.ItemCost(costA.getItem(), costA.getCount()),
                            result, spec.maxUses(), spec.villagerXp(), spec.priceMultiplier());
                });
            }
        });

        // Built-in Potion Brewing (`luacore.gameplay.add_brewing`)
        gameBus.addListener((RegisterBrewingRecipesEvent e) -> {
            mod.ensureServerScriptsLoadedForDatapack();
            for (var spec : mod.vanillaGameplay().brewingRecipes()) {
                var inOpt = BuiltInRegistries.POTION.getHolder(LuaCoreConstants.parseId(spec.inputPotion()));
                var outOpt = BuiltInRegistries.POTION.getHolder(LuaCoreConstants.parseId(spec.outputPotion()));
                if (inOpt.isPresent() && outOpt.isPresent()) {
                    var reagent = ItemBridge.fromIngredientSpec(com.luacore.runtime.dsl.IngredientSpec.parse(spec.reagentItem()));
                    for (ItemStack st : reagent.getItems()) {
                        e.getBuilder().addMix(inOpt.get(), st.getItem(), outOpt.get());
                    }
                }
            }
        });

        // Built-in Axe Stripping & Hoe Tilling (`luacore.gameplay.add_strippable` / `add_tillable`)
        gameBus.addListener((BlockEvent.BlockToolModificationEvent e) -> {
            String blockId = BuiltInRegistries.BLOCK.getKey(e.getState().getBlock()).toString();
            String targetId = null;
            if (e.getItemAbility() == ItemAbilities.AXE_STRIP) {
                targetId = mod.vanillaGameplay().strippables().get(blockId);
            } else if (e.getItemAbility() == ItemAbilities.HOE_TILL) {
                targetId = mod.vanillaGameplay().tillables().get(blockId);
            }
            if (targetId != null) {
                ResourceLocation rl = LuaCoreConstants.parseId(targetId);
                if (BuiltInRegistries.BLOCK.containsKey(rl)) {
                    e.setFinalState(BuiltInRegistries.BLOCK.get(rl).defaultBlockState());
                }
            }
        });

        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) {
            LuaCoreNeoForgeClient.init(modBus);
        }
    }

    private void onRegister(RegisterEvent event, LuaCoreMod mod) {
        event.register(Registries.DATA_COMPONENT_TYPE, helper -> {
            LuaCoreDataComponents.DYNAMIC_ID = LuaCoreDataComponents.createDynamicIdComponentType();
            helper.register(LuaCoreConstants.id("dynamic_id"), LuaCoreDataComponents.DYNAMIC_ID);
        });

        event.register(Registries.BLOCK, helper -> {
            // Pre-registered Dynamic Block Carriers (Zero-Restart!)
            registerBlockCarrier(helper, "solid", BlockBehaviour.Properties.of().strength(1.5f));
            registerBlockCarrier(helper, "cutout", BlockBehaviour.Properties.of().strength(1.5f).noOcclusion());
            registerBlockCarrier(helper, "translucent", BlockBehaviour.Properties.of().strength(1.5f).noOcclusion());
            registerBlockCarrier(helper, "no_collision", BlockBehaviour.Properties.of().strength(0.5f).noCollission().noOcclusion());
            registerBlockCarrier(helper, "cardinal", BlockBehaviour.Properties.of().strength(1.5f));

            // Native Auto-Promoted blocks defined in content/*.lua at boot!
            String srvMode = mod.config().common().serverPluginMode;
            for (ContentDefinition.BlockDef def : mod.contentManager().allBlocks()) {
                if (!mod.contentManager().shouldRegisterNativelyAtBoot(def.mode(), srvMode)) continue;
                ResourceLocation rl = LuaCoreConstants.parseId(def.id());
                Block block = new DynamicCarrierBlock(mod.contentManager().buildNativeBlockProperties(def), def.id());
                helper.register(rl, block);
                mod.contentManager().markNativeBootBlock(def.id());
            }
        });

        event.register(Registries.ITEM, helper -> {
            // Pre-registered Dynamic Item Carriers (Zero-Restart!)
            for (String type : List.of("basic", "sword", "pickaxe", "axe", "shovel", "hoe", "shears",
                    "helmet", "chestplate", "leggings", "boots", "bow", "music_disc")) {
                Item carrier = new DynamicCarrierItem(new Item.Properties(), null);
                helper.register(LuaCoreConstants.id("dynamic_" + type), carrier);
                LuaCoreDataComponents.DYNAMIC_ITEM_CARRIERS.put(type, carrier);
            }

            // Native Auto-Promoted items defined in content/*.lua at boot!
            String srvMode = mod.config().common().serverPluginMode;
            for (ContentDefinition.ItemDef def : mod.contentManager().allItems()) {
                if (!mod.contentManager().shouldRegisterNativelyAtBoot(def.mode(), srvMode)) continue;
                ResourceLocation rl = LuaCoreConstants.parseId(def.id());
                Item item = new DynamicCarrierItem(mod.contentManager().buildNativeItemProperties(def), def.id());
                helper.register(rl, item);
                mod.contentManager().markNativeBootItem(def.id());
            }

            // Native BlockItems for native blocks
            for (ContentDefinition.BlockDef def : mod.contentManager().allBlocks()) {
                if (!mod.contentManager().shouldRegisterNativelyAtBoot(def.mode(), srvMode) || def.noItem()) continue;
                ResourceLocation rl = LuaCoreConstants.parseId(def.id());
                if (BuiltInRegistries.BLOCK.containsKey(rl)) {
                    helper.register(rl, new LuaCoreBlockItem(BuiltInRegistries.BLOCK.get(rl), new Item.Properties(), def.id()));
                }
            }
        });

        event.register(Registries.BLOCK_ENTITY_TYPE, helper -> {
            Set<Block> validBlocks = new LinkedHashSet<>(LuaCoreDataComponents.DYNAMIC_BLOCK_CARRIERS.values());
            for (ContentDefinition.BlockDef def : mod.contentManager().allBlocks()) {
                ResourceLocation rl = LuaCoreConstants.parseId(def.id());
                if (BuiltInRegistries.BLOCK.containsKey(rl)) {
                    validBlocks.add(BuiltInRegistries.BLOCK.get(rl));
                }
            }
            LuaCoreDataComponents.DYNAMIC_BLOCK_ENTITY = BlockEntityType.Builder
                    .of(LuaCoreBlockEntity::new, validBlocks.toArray(Block[]::new))
                    .build(null);
            helper.register(LuaCoreConstants.id("dynamic_block_entity"), LuaCoreDataComponents.DYNAMIC_BLOCK_ENTITY);
        });

        event.register(Registries.MENU, helper -> {
            LuaCoreDataComponents.DYNAMIC_MENU = IMenuTypeExtension.create((windowId, inv, data) ->
                    new DynamicContainerMenu(windowId, inv, data.readUtf(), data.readBlockPos()));
            helper.register(LuaCoreConstants.id("dynamic_menu"), LuaCoreDataComponents.DYNAMIC_MENU);
        });

        event.register(Registries.MOB_EFFECT, helper -> {
            for (ContentDefinition.MobEffectDef def : mod.contentManager().allMobEffects()) {
                if (def.mode() == ContentDefinition.RegistrationMode.DYNAMIC) continue;
                helper.register(LuaCoreConstants.parseId(def.id()), new LuaCoreMobEffect(def));
            }
        });

        event.register(Registries.CREATIVE_MODE_TAB, helper -> {
            LuaCoreDataComponents.MAIN_TAB = CreativeModeTab.builder()
                    .title(Component.literal("LuaCore"))
                    .icon(() -> new ItemStack(Items.NETHER_STAR))
                    .displayItems((params, output) -> {
                        for (ContentDefinition.ItemDef def : mod.contentManager().allItems()) {
                            ItemStack st = ItemBridge.fromItemSpec(com.luacore.runtime.dsl.ItemSpec.parse(def.id()));
                            if (!st.isEmpty()) output.accept(st);
                        }
                        for (ContentDefinition.BlockDef def : mod.contentManager().allBlocks()) {
                            if (def.noItem()) continue;
                            ItemStack st = ItemBridge.fromItemSpec(com.luacore.runtime.dsl.ItemSpec.parse(def.id()));
                            if (!st.isEmpty()) output.accept(st);
                        }
                    })
                    .build();
            helper.register(LuaCoreConstants.id("main"), LuaCoreDataComponents.MAIN_TAB);
        });
    }

    private static void registerBlockCarrier(RegisterEvent.RegisterHelper<Block> helper, String key, BlockBehaviour.Properties props) {
        Block b = new DynamicCarrierBlock(props, null);
        helper.register(LuaCoreConstants.id("dynamic_block_" + key), b);
        LuaCoreDataComponents.DYNAMIC_BLOCK_CARRIERS.put(key, b);
    }

    private void registerPayloads(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playBidirectional(
                LuaCorePayloads.CustomDataPayload.TYPE,
                LuaCorePayloads.CustomDataPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    LuaTable tbl = new LuaTable();
                    tbl.rawset("channel", ValueFactory.valueOf(payload.channel()));
                    tbl.rawset("data", NbtBridge.wrapCompound(payload.data()));
                    if (ctx.player() != null) tbl.rawset("player", WorldBridge.wrapPlayer(ctx.player()));
                    LuaCoreMod.get().runtime().dispatchLuaEvent("network.data_received", payload.channel(), true, tbl);
                })
        );
        registrar.playToClient(
                LuaCorePayloads.HudSyncPayload.TYPE,
                LuaCorePayloads.HudSyncPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    List<HudWidgetSpec> widgets = GSON.fromJson(payload.widgetsJson(), HUD_LIST_TYPE);
                    LuaCoreMod.get().clientSystems().replaceClientHudWidgets(widgets == null ? List.of() : widgets, payload.clearFirst());
                })
        );
        registrar.playToClient(
                LuaCorePayloads.StageSyncPayload.TYPE,
                LuaCorePayloads.StageSyncPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() != null) {
                        List<String> list = payload.stagesCsv().isBlank() ? List.of() : Arrays.asList(payload.stagesCsv().split(","));
                        LuaCoreMod.get().runtime().stageStore().setAll(ctx.player().getUUID(), list);
                    }
                })
        );
        registrar.playToClient(
                LuaCorePayloads.DynamicContentSyncPayload.TYPE,
                LuaCorePayloads.DynamicContentSyncPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() ->
                        LuaCoreMod.get().contentManager().applyRemoteSnapshotJson(payload.contentJson()))
        );
        registrar.playToClient(
                LuaCorePayloads.ServerPackChunkPayload.TYPE,
                LuaCorePayloads.ServerPackChunkPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() ->
                        com.luacore.mc.net.ServerPackSync.handleChunkOnClient(payload))
        );
        registrar.playToClient(
                LuaCorePayloads.ForceTextureReloadPayload.TYPE,
                LuaCorePayloads.ForceTextureReloadPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() ->
                        com.luacore.mc.net.ServerPackSync.handleForceReloadOnClient(payload))
        );
    }
}
