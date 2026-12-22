package com.luacore.fabric;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.NbtBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.mc.command.LuaCoreCommands;
import com.luacore.mc.content.*;
import com.luacore.mc.net.LuaCorePayloads;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.event.EventResult;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.trade.TradeOfferHelper;
import net.fabricmc.fabric.api.registry.FabricBrewingRecipeRegistryBuilder;
import net.fabricmc.fabric.api.registry.FuelRegistry;
import net.fabricmc.fabric.api.registry.StrippableBlockRegistry;
import net.fabricmc.fabric.api.registry.TillableBlockRegistry;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.ValueFactory;

import java.util.*;

public final class LuaCoreFabric implements ModInitializer {
    public record MenuOpenData(String menuId, BlockPos pos) {
        public static final StreamCodec<RegistryFriendlyByteBuf, MenuOpenData> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, MenuOpenData::menuId,
                BlockPos.STREAM_CODEC, MenuOpenData::pos,
                MenuOpenData::new
        );
    }

    @Override
    public void onInitialize() {
        LuaCoreMod mod = LuaCoreMod.init();
        registerContentAndCarriers(mod);
        registerNetworking();
        registerEvents(mod);
    }

    private void registerContentAndCarriers(LuaCoreMod mod) {
        // 1. Dynamic ID DataComponentType
        LuaCoreDataComponents.DYNAMIC_ID = Registry.register(
                BuiltInRegistries.DATA_COMPONENT_TYPE,
                LuaCoreConstants.id("dynamic_id"),
                LuaCoreDataComponents.createDynamicIdComponentType()
        );

        // 2. Dynamic Block Carriers
        registerBlockCarrier("solid", BlockBehaviour.Properties.of().strength(1.5f));
        registerBlockCarrier("cutout", BlockBehaviour.Properties.of().strength(1.5f).noOcclusion());
        registerBlockCarrier("translucent", BlockBehaviour.Properties.of().strength(1.5f).noOcclusion());
        registerBlockCarrier("no_collision", BlockBehaviour.Properties.of().strength(0.5f).noCollission().noOcclusion());
        registerBlockCarrier("cardinal", BlockBehaviour.Properties.of().strength(1.5f));

        // Native Auto-Promoted blocks from content/*.lua at boot
        String srvMode = mod.config().common().serverPluginMode;
        Set<Block> beBlocks = new LinkedHashSet<>(LuaCoreDataComponents.DYNAMIC_BLOCK_CARRIERS.values());
        for (ContentDefinition.BlockDef def : mod.contentManager().allBlocks()) {
            if (!mod.contentManager().shouldRegisterNativelyAtBoot(def.mode(), srvMode)) continue;
            ResourceLocation rl = LuaCoreConstants.parseId(def.id());
            Block block = Registry.register(BuiltInRegistries.BLOCK, rl,
                    new DynamicCarrierBlock(mod.contentManager().buildNativeBlockProperties(def), def.id()));
            mod.contentManager().markNativeBootBlock(def.id());
            beBlocks.add(block);
            if (!def.noItem()) {
                Registry.register(BuiltInRegistries.ITEM, rl, new LuaCoreBlockItem(block, new Item.Properties(), def.id()));
            }
        }

        // 3. Dynamic Item Carriers
        for (String type : List.of("basic", "sword", "pickaxe", "axe", "shovel", "hoe", "shears",
                "helmet", "chestplate", "leggings", "boots", "bow", "music_disc")) {
            Item carrier = Registry.register(BuiltInRegistries.ITEM, LuaCoreConstants.id("dynamic_" + type),
                    new DynamicCarrierItem(new Item.Properties(), null));
            LuaCoreDataComponents.DYNAMIC_ITEM_CARRIERS.put(type, carrier);
        }

        // Native Auto-Promoted items from content/*.lua at boot
        for (ContentDefinition.ItemDef def : mod.contentManager().allItems()) {
            if (!mod.contentManager().shouldRegisterNativelyAtBoot(def.mode(), srvMode)) continue;
            ResourceLocation rl = LuaCoreConstants.parseId(def.id());
            Registry.register(BuiltInRegistries.ITEM, rl,
                    new DynamicCarrierItem(mod.contentManager().buildNativeItemProperties(def), def.id()));
            mod.contentManager().markNativeBootItem(def.id());
        }

        // 4. Universal BlockEntityType
        LuaCoreDataComponents.DYNAMIC_BLOCK_ENTITY = Registry.register(
                BuiltInRegistries.BLOCK_ENTITY_TYPE,
                LuaCoreConstants.id("dynamic_block_entity"),
                BlockEntityType.Builder.of(LuaCoreBlockEntity::new, beBlocks.toArray(Block[]::new)).build(null)
        );

        // 5. Zero-Restart Dynamic MenuType
        LuaCoreDataComponents.DYNAMIC_MENU = Registry.register(
                BuiltInRegistries.MENU,
                LuaCoreConstants.id("dynamic_menu"),
                new ExtendedScreenHandlerType<>((syncId, inv, data) ->
                        new DynamicContainerMenu(syncId, inv, data.menuId(), data.pos()), MenuOpenData.STREAM_CODEC)
        );

        // 6. Native MobEffects
        for (ContentDefinition.MobEffectDef def : mod.contentManager().allMobEffects()) {
            if (def.mode() == ContentDefinition.RegistrationMode.DYNAMIC) continue;
            Registry.register(BuiltInRegistries.MOB_EFFECT, LuaCoreConstants.parseId(def.id()), new LuaCoreMobEffect(def));
        }

        // 7. Creative Mode Tab
        LuaCoreDataComponents.MAIN_TAB = Registry.register(
                BuiltInRegistries.CREATIVE_MODE_TAB,
                LuaCoreConstants.id("main"),
                FabricItemGroup.builder()
                        .title(Component.literal("LuaCore"))
                        .icon(() -> new ItemStack(Items.NETHER_STAR))
                        .displayItems((params, output) -> {
                            for (ContentDefinition.ItemDef def : mod.contentManager().allItems()) {
                                ItemStack st = ItemBridge.fromItemSpec(ItemSpec.parse(def.id()));
                                if (!st.isEmpty()) output.accept(st);
                            }
                            for (ContentDefinition.BlockDef def : mod.contentManager().allBlocks()) {
                                if (def.noItem()) continue;
                                ItemStack st = ItemBridge.fromItemSpec(ItemSpec.parse(def.id()));
                                if (!st.isEmpty()) output.accept(st);
                            }
                        })
                        .build()
        );
    }

    private static void registerBlockCarrier(String key, BlockBehaviour.Properties props) {
        Block b = Registry.register(BuiltInRegistries.BLOCK, LuaCoreConstants.id("dynamic_block_" + key),
                new DynamicCarrierBlock(props, null));
        LuaCoreDataComponents.DYNAMIC_BLOCK_CARRIERS.put(key, b);
    }

    private void registerNetworking() {
        PayloadTypeRegistry.playS2C().register(LuaCorePayloads.CustomDataPayload.TYPE, LuaCorePayloads.CustomDataPayload.STREAM_CODEC);
        PayloadTypeRegistry.playC2S().register(LuaCorePayloads.CustomDataPayload.TYPE, LuaCorePayloads.CustomDataPayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(LuaCorePayloads.HudSyncPayload.TYPE, LuaCorePayloads.HudSyncPayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(LuaCorePayloads.StageSyncPayload.TYPE, LuaCorePayloads.StageSyncPayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(LuaCorePayloads.DynamicContentSyncPayload.TYPE, LuaCorePayloads.DynamicContentSyncPayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(LuaCorePayloads.ServerPackChunkPayload.TYPE, LuaCorePayloads.ServerPackChunkPayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(LuaCorePayloads.ForceTextureReloadPayload.TYPE, LuaCorePayloads.ForceTextureReloadPayload.STREAM_CODEC);

        ServerPlayNetworking.registerGlobalReceiver(LuaCorePayloads.CustomDataPayload.TYPE, (payload, ctx) ->
                ctx.server().execute(() -> {
                    LuaTable tbl = new LuaTable();
                    tbl.rawset("channel", ValueFactory.valueOf(payload.channel()));
                    tbl.rawset("data", NbtBridge.wrapCompound(payload.data()));
                    tbl.rawset("player", WorldBridge.wrapPlayer(ctx.player()));
                    LuaCoreMod.get().runtime().dispatchLuaEvent("network.data_received", payload.channel(), true, tbl);
                }));
    }

    private void registerEvents(LuaCoreMod mod) {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, env) -> LuaCoreCommands.register(dispatcher));
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            mod.onServerStarting(server);
            applyFabricGameplayHooks(mod);
        });

        FabricBrewingRecipeRegistryBuilder.BUILD.register(builder -> {
            mod.ensureServerScriptsLoadedForDatapack();
            for (var spec : mod.vanillaGameplay().brewingRecipes()) {
                var inOpt = BuiltInRegistries.POTION.getHolder(LuaCoreConstants.parseId(spec.inputPotion()));
                var outOpt = BuiltInRegistries.POTION.getHolder(LuaCoreConstants.parseId(spec.outputPotion()));
                if (inOpt.isPresent() && outOpt.isPresent()) {
                    var reagent = ItemBridge.fromIngredientSpec(com.luacore.runtime.dsl.IngredientSpec.parse(spec.reagentItem()));
                    if (!reagent.isEmpty()) {
                        builder.registerPotionRecipe(inOpt.get(), reagent, outOpt.get());
                    }
                }
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(mod::onServerStopping);
        ServerTickEvents.END_SERVER_TICK.register(mod::onServerTick);

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> mod.onPlayerJoin(handler.getPlayer()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            LuaTable payload = new LuaTable();
            payload.rawset("player", WorldBridge.wrapPlayer(handler.getPlayer()));
            mod.runtime().dispatchLuaEvent("player.logged_out", null, false, payload);
        });

        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, be) -> {
            String blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
            if (!mod.runtime().eventBus().hasListeners("block.broken", blockId)) return true;
            LuaTable payload = new LuaTable();
            payload.rawset("block", WorldBridge.wrapBlock(world, pos));
            payload.rawset("player", WorldBridge.wrapPlayer(player));
            payload.rawset("pos", WorldBridge.wrapPos(pos));
            return !mod.runtime().dispatchLuaEvent("block.broken", blockId, true, payload).isCancelled();
        });

        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            String blockId = BuiltInRegistries.BLOCK.getKey(world.getBlockState(hitResult.getBlockPos()).getBlock()).toString();
            if (!mod.runtime().eventBus().hasListeners("block.right_clicked", blockId)) return InteractionResult.PASS;
            LuaTable payload = new LuaTable();
            payload.rawset("block", WorldBridge.wrapBlock(world, hitResult.getBlockPos()));
            payload.rawset("player", WorldBridge.wrapPlayer(player));
            payload.rawset("item", ItemBridge.wrapItemStack(player.getItemInHand(hand)));
            payload.rawset("hand", ValueFactory.valueOf("main"));
            EventResult res = mod.runtime().dispatchLuaEvent("block.right_clicked", blockId, true, payload);
            return res.isCancelled() ? InteractionResult.FAIL : InteractionResult.PASS;
        });

        UseItemCallback.EVENT.register((player, world, hand) -> {
            ItemStack stack = player.getItemInHand(hand);
            String itemId = ItemBridge.logicalItemId(stack);
            if (!mod.runtime().eventBus().hasListeners("item.right_clicked", itemId)) {
                return InteractionResultHolder.pass(stack);
            }
            LuaTable payload = new LuaTable();
            payload.rawset("player", WorldBridge.wrapPlayer(player));
            payload.rawset("item", ItemBridge.wrapItemStack(stack));
            payload.rawset("hand", ValueFactory.valueOf(hand == InteractionHand.MAIN_HAND ? "main" : "off"));
            EventResult res = mod.runtime().dispatchLuaEvent("item.right_clicked", itemId, true, payload);
            return res.isCancelled() ? InteractionResultHolder.fail(stack) : InteractionResultHolder.pass(stack);
        });
    }

    private static void applyFabricGameplayHooks(LuaCoreMod mod) {
        for (var fuel : mod.vanillaGameplay().fuels()) {
            var ing = ItemBridge.fromIngredientSpec(com.luacore.runtime.dsl.IngredientSpec.parse(fuel.itemOrTag()));
            for (ItemStack st : ing.getItems()) {
                FuelRegistry.INSTANCE.add(st.getItem(), fuel.burnTicks());
            }
        }
        for (ContentDefinition.ItemDef def : mod.contentManager().allItems()) {
            if (def.burnTime() > 0) {
                ResourceLocation rl = LuaCoreConstants.parseId(def.id());
                if (BuiltInRegistries.ITEM.containsKey(rl)) {
                    FuelRegistry.INSTANCE.add(BuiltInRegistries.ITEM.get(rl), def.burnTime());
                }
            }
        }
        for (var entry : mod.vanillaGameplay().strippables().entrySet()) {
            ResourceLocation fromRl = LuaCoreConstants.parseId(entry.getKey());
            ResourceLocation toRl = LuaCoreConstants.parseId(entry.getValue());
            if (BuiltInRegistries.BLOCK.containsKey(fromRl) && BuiltInRegistries.BLOCK.containsKey(toRl)) {
                StrippableBlockRegistry.register(BuiltInRegistries.BLOCK.get(fromRl), BuiltInRegistries.BLOCK.get(toRl));
            }
        }
        for (var entry : mod.vanillaGameplay().tillables().entrySet()) {
            ResourceLocation fromRl = LuaCoreConstants.parseId(entry.getKey());
            ResourceLocation toRl = LuaCoreConstants.parseId(entry.getValue());
            if (BuiltInRegistries.BLOCK.containsKey(fromRl) && BuiltInRegistries.BLOCK.containsKey(toRl)) {
                Block toBlock = BuiltInRegistries.BLOCK.get(toRl);
                TillableBlockRegistry.register(BuiltInRegistries.BLOCK.get(fromRl), ctx -> true, toBlock.defaultBlockState());
            }
        }
        for (var spec : mod.vanillaGameplay().villagerTrades()) {
            ResourceLocation profRl = LuaCoreConstants.parseId(spec.profession());
            if (!BuiltInRegistries.VILLAGER_PROFESSION.containsKey(profRl)) continue;
            var prof = BuiltInRegistries.VILLAGER_PROFESSION.get(profRl);
            TradeOfferHelper.registerVillagerOffers(prof, spec.level(), factories -> factories.add((entity, rand) -> {
                ItemStack costA = ItemBridge.fromItemSpec(ItemSpec.parse(spec.costA()));
                ItemStack result = ItemBridge.fromItemSpec(ItemSpec.parse(spec.result()));
                var optB = spec.costB() != null && !spec.costB().isBlank()
                        ? Optional.of(new net.minecraft.world.item.trading.ItemCost(
                                ItemBridge.fromItemSpec(ItemSpec.parse(spec.costB())).getItem(),
                                ItemBridge.fromItemSpec(ItemSpec.parse(spec.costB())).getCount()))
                        : Optional.<net.minecraft.world.item.trading.ItemCost>empty();
                return new net.minecraft.world.item.trading.MerchantOffer(
                        new net.minecraft.world.item.trading.ItemCost(costA.getItem(), costA.getCount()),
                        optB, result, spec.maxUses(), spec.villagerXp(), spec.priceMultiplier());
            }));
        }
        for (var spec : mod.vanillaGameplay().wanderingTrades()) {
            TradeOfferHelper.registerWanderingTraderOffers(spec.level(), factories -> factories.add((entity, rand) -> {
                ItemStack costA = ItemBridge.fromItemSpec(ItemSpec.parse(spec.costA()));
                ItemStack result = ItemBridge.fromItemSpec(ItemSpec.parse(spec.result()));
                return new net.minecraft.world.item.trading.MerchantOffer(
                        new net.minecraft.world.item.trading.ItemCost(costA.getItem(), costA.getCount()),
                        result, spec.maxUses(), spec.villagerXp(), spec.priceMultiplier());
            }));
        }
    }
}
