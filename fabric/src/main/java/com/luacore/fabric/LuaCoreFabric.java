package com.luacore.fabric;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.NbtBridge;
import com.luacore.mc.bridge.TextBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.mc.command.LuaCoreCommands;
import com.luacore.mc.content.*;
import com.luacore.mc.entity.*;
import com.luacore.mc.fluid.LuaCoreFluid;
import com.luacore.mc.net.LuaCorePayloads;
import com.luacore.mc.portal.LuaCorePortalBlock;
import com.luacore.mc.portal.PortalManager;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.event.EventResult;
import com.luacore.runtime.vm.LuaUtf8;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.trade.TradeOfferHelper;
import net.fabricmc.fabric.api.registry.FabricBrewingRecipeRegistryBuilder;
import net.fabricmc.fabric.api.registry.FuelRegistry;
import net.fabricmc.fabric.api.registry.StrippableBlockRegistry;
import net.fabricmc.fabric.api.registry.TillableBlockRegistry;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.*;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.FlowingFluid;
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
        mod.onBootRegistriesFinished();
        if (mod.mainConfig().enableTrinketsIntegration && FabricLoader.getInstance().isModLoaded("trinkets")) {
            com.luacore.fabric.compat.TrinketsCompatFabric.initCommon(mod);
        }
        registerNetworking();
        registerEvents(mod);
    }

    @SuppressWarnings("unchecked")
    private void registerContentAndCarriers(LuaCoreMod mod) {
        String srvMode = mod.config().common().serverPluginMode;

        // 1. Dynamic ID DataComponentType
        LuaCoreDataComponents.DYNAMIC_ID = Registry.register(
                BuiltInRegistries.DATA_COMPONENT_TYPE,
                LuaCoreConstants.id("dynamic_id"),
                LuaCoreDataComponents.createDynamicIdComponentType()
        );

        boolean registerNativeFluidsAndTabs = mod.contentManager().shouldRegisterNativelyAtBoot(
                ContentDefinition.RegistrationMode.AUTO, srvMode);

        // 2. Real Custom Fluids (Source, Flowing, LiquidBlock, BucketItem)!
        if (registerNativeFluidsAndTabs)
        for (ContentDefinition.FluidDef def : mod.contentManager().allFluids()) {
            String id = def.id();
            ResourceLocation srcRl = LuaCoreConstants.parseId(id);
            ResourceLocation flwRl = ResourceLocation.fromNamespaceAndPath(srcRl.getNamespace(), "flowing_" + srcRl.getPath());

            FlowingFluid src = Registry.register(BuiltInRegistries.FLUID, srcRl,
                    new LuaCoreFluid.Source(def,
                            () -> LuaCoreDataComponents.FLUID_SOURCES.get(id),
                            () -> LuaCoreDataComponents.FLUID_FLOWING.get(id),
                            () -> LuaCoreDataComponents.FLUID_BLOCKS.get(id),
                            () -> LuaCoreDataComponents.FLUID_BUCKETS.get(id)));
            FlowingFluid flw = Registry.register(BuiltInRegistries.FLUID, flwRl,
                    new LuaCoreFluid.Flowing(def,
                            () -> LuaCoreDataComponents.FLUID_SOURCES.get(id),
                            () -> LuaCoreDataComponents.FLUID_FLOWING.get(id),
                            () -> LuaCoreDataComponents.FLUID_BLOCKS.get(id),
                            () -> LuaCoreDataComponents.FLUID_BUCKETS.get(id)));
            LuaCoreDataComponents.FLUID_SOURCES.put(id, src);
            LuaCoreDataComponents.FLUID_FLOWING.put(id, flw);

            if (!def.noBlock()) {
                LiquidBlock lb = Registry.register(BuiltInRegistries.BLOCK, srcRl,
                        new LiquidBlock(src, BlockBehaviour.Properties.of()
                                .noCollission().strength(100f).noLootTable().replaceable()
                                .lightLevel(st -> Math.max(0, Math.min(15, def.light())))));
                LuaCoreDataComponents.FLUID_BLOCKS.put(id, lb);
            }
            if (!def.noBucket()) {
                ResourceLocation bucketRl = ResourceLocation.fromNamespaceAndPath(srcRl.getNamespace(), srcRl.getPath() + "_bucket");
                Item bucket = Registry.register(BuiltInRegistries.ITEM, bucketRl,
                        new BucketItem(src, new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1)));
                LuaCoreDataComponents.FLUID_BUCKETS.put(id, bucket);
            }
        }

        // 3. Dynamic Block Carriers + Portal Block
        registerBlockCarrier("solid", BlockBehaviour.Properties.of().strength(1.5f), false);
        registerBlockCarrier("cutout", BlockBehaviour.Properties.of().strength(1.5f).noOcclusion(), false);
        registerBlockCarrier("translucent", BlockBehaviour.Properties.of().strength(1.5f).noOcclusion(), false);
        registerBlockCarrier("no_collision", BlockBehaviour.Properties.of().strength(0.5f).noCollission().noOcclusion(), false);
        registerBlockCarrier("cardinal", BlockBehaviour.Properties.of().strength(1.5f), true);

        LuaCoreDataComponents.PORTAL_BLOCK = Registry.register(
                BuiltInRegistries.BLOCK, LuaCoreConstants.id("dynamic_portal"),
                new LuaCorePortalBlock(LuaCorePortalBlock.defaultProperties()));

        Set<Block> beBlocks = new LinkedHashSet<>(LuaCoreDataComponents.DYNAMIC_BLOCK_CARRIERS.values());
        beBlocks.add(LuaCoreDataComponents.PORTAL_BLOCK);

        // Native Auto-Promoted blocks (including real Slab/Stairs/Fence/Wall/Button/Plate/Falling/Crop/Cardinal!)
        for (ContentDefinition.BlockDef def : mod.contentManager().allBlocks()) {
            if (!mod.contentManager().shouldRegisterNativelyAtBoot(def.mode(), srvMode)) continue;
            ResourceLocation rl = LuaCoreConstants.parseId(def.id());
            Block block = Registry.register(BuiltInRegistries.BLOCK, rl,
                    LuaCoreSpecialBlocks.createNativeBlock(def, mod.contentManager().buildNativeBlockProperties(def)));
            mod.contentManager().markNativeBootBlock(def.id());
            if (LuaCoreSpecialBlocks.needsBlockEntity(block)) {
                beBlocks.add(block);
            }
            if (!def.noItem()) {
                Registry.register(BuiltInRegistries.ITEM, rl, new LuaCoreBlockItem(block, new Item.Properties(), def.id()));
            }
        }

        // 4. Dynamic Item Carriers (including spawn_egg!)
        for (String type : List.of("basic", "sword", "pickaxe", "axe", "shovel", "hoe", "shears",
                "helmet", "chestplate", "leggings", "boots", "bow", "music_disc", "spawn_egg")) {
            Item carrier = Registry.register(BuiltInRegistries.ITEM, LuaCoreConstants.id("dynamic_" + type),
                    new DynamicCarrierItem(new Item.Properties(), null, type));
            LuaCoreDataComponents.DYNAMIC_ITEM_CARRIERS.put(type, carrier);
        }

        for (ContentDefinition.ItemDef def : mod.contentManager().allItems()) {
            if (!mod.contentManager().shouldRegisterNativelyAtBoot(def.mode(), srvMode)) continue;
            ResourceLocation rl = LuaCoreConstants.parseId(def.id());
            Registry.register(BuiltInRegistries.ITEM, rl,
                    new DynamicCarrierItem(mod.contentManager().buildNativeItemProperties(def), def.id(), def.itemType()));
            mod.contentManager().markNativeBootItem(def.id());
        }

        // 5. Dynamic Entity Carriers + Native Custom Entities + Default Attributes + Biome Spawns!
        registerMobCarrier("monster", MobCategory.MONSTER);
        registerMobCarrier("boss", MobCategory.MONSTER);
        registerMobCarrier("flying", MobCategory.MONSTER);
        registerMobCarrier("aquatic", MobCategory.WATER_CREATURE);
        registerMobCarrier("npc", MobCategory.CREATURE);
        registerMobCarrier("passive", MobCategory.CREATURE);

        EntityType<LuaCoreAnimalEntity> animalCarrier = Registry.register(
                BuiltInRegistries.ENTITY_TYPE, LuaCoreConstants.id("dynamic_animal"),
                EntityType.Builder.<LuaCoreAnimalEntity>of((t, l) -> new LuaCoreAnimalEntity(t, l, null), MobCategory.CREATURE)
                        .sized(0.9f, 1.0f).clientTrackingRange(64).build());
        LuaCoreDataComponents.DYNAMIC_ENTITY_CARRIERS.put("animal", animalCarrier);
        FabricDefaultAttributeRegistry.register(animalCarrier, LuaCoreMobEntity.createBaseAttributes());

        EntityType<LuaCoreProjectileEntity> projCarrier = Registry.register(
                BuiltInRegistries.ENTITY_TYPE, LuaCoreConstants.id("dynamic_projectile"),
                EntityType.Builder.<LuaCoreProjectileEntity>of((t, l) -> new LuaCoreProjectileEntity(t, l, null), MobCategory.MISC)
                        .sized(0.5f, 0.5f).clientTrackingRange(64).updateInterval(1).build());
        LuaCoreDataComponents.DYNAMIC_ENTITY_CARRIERS.put("projectile", projCarrier);

        EntityType<LuaCoreVehicleEntity> vehCarrier = Registry.register(
                BuiltInRegistries.ENTITY_TYPE, LuaCoreConstants.id("dynamic_vehicle"),
                EntityType.Builder.<LuaCoreVehicleEntity>of((t, l) -> new LuaCoreVehicleEntity(t, l, null), MobCategory.MISC)
                        .sized(1.4f, 1.2f).clientTrackingRange(64).build());
        LuaCoreDataComponents.DYNAMIC_ENTITY_CARRIERS.put("vehicle", vehCarrier);
        FabricDefaultAttributeRegistry.register(vehCarrier, LuaCoreMobEntity.createBaseAttributes());

        EntityType<LuaCoreDisplayEntity> dispCarrier = Registry.register(
                BuiltInRegistries.ENTITY_TYPE, LuaCoreConstants.id("dynamic_display"),
                EntityType.Builder.<LuaCoreDisplayEntity>of((t, l) -> new LuaCoreDisplayEntity(t, l, null), MobCategory.MISC)
                        .sized(1.0f, 1.0f).clientTrackingRange(64).build());
        LuaCoreDataComponents.DYNAMIC_ENTITY_CARRIERS.put("display", dispCarrier);

        for (ContentDefinition.EntityDef def : mod.contentManager().allEntities()) {
            if (!mod.contentManager().shouldRegisterNativelyAtBoot(def.mode(), srvMode)) continue;
            ResourceLocation rl = LuaCoreConstants.parseId(def.id());
            EntityType<? extends Entity> et = Registry.register(BuiltInRegistries.ENTITY_TYPE, rl, buildNativeEntityType(def));
            LuaCoreDataComponents.NATIVE_ENTITIES.put(def.id(), et);
            mod.contentManager().markNativeBootEntity(def.id());
            if (!"projectile".equals(def.carrierKey()) && !"display".equals(def.carrierKey())) {
                FabricDefaultAttributeRegistry.register((EntityType<? extends LivingEntity>) et, LuaCoreMobEntity.createBaseAttributes());
            }
            for (ContentDefinition.BiomeSpawnDef sp : def.biomeSpawns()) {
                MobCategory mc = parseMobCategory(sp.category());
                for (String biomeSpec : sp.biomes()) {
                    if (biomeSpec.startsWith("#")) {
                        TagKey<Biome> tag = TagKey.create(Registries.BIOME, LuaCoreConstants.parseId(biomeSpec.substring(1)));
                        BiomeModifications.addSpawn(BiomeSelectors.tag(tag), mc, et, sp.weight(), sp.minCount(), sp.maxCount());
                    } else {
                        ResourceKey<Biome> bk = ResourceKey.create(Registries.BIOME, LuaCoreConstants.parseId(biomeSpec));
                        BiomeModifications.addSpawn(BiomeSelectors.includeByKey(bk), mc, et, sp.weight(), sp.minCount(), sp.maxCount());
                    }
                }
            }
        }

        // 6. Universal BlockEntityType
        LuaCoreDataComponents.DYNAMIC_BLOCK_ENTITY = Registry.register(
                BuiltInRegistries.BLOCK_ENTITY_TYPE,
                LuaCoreConstants.id("dynamic_block_entity"),
                BlockEntityType.Builder.of(LuaCoreBlockEntity::new, beBlocks.toArray(Block[]::new)).build(null)
        );

        // 7. Zero-Restart Dynamic MenuType
        LuaCoreDataComponents.DYNAMIC_MENU = Registry.register(
                BuiltInRegistries.MENU,
                LuaCoreConstants.id("dynamic_menu"),
                new ExtendedScreenHandlerType<>((syncId, inv, data) ->
                        new DynamicContainerMenu(syncId, inv, data.menuId(), data.pos()), MenuOpenData.STREAM_CODEC)
        );

        // 8. Native MobEffects & Custom SoundEvents
        for (ContentDefinition.MobEffectDef def : mod.contentManager().allMobEffects()) {
            if (!mod.contentManager().shouldRegisterNativelyAtBoot(def.mode(), srvMode)) continue;
            Registry.register(BuiltInRegistries.MOB_EFFECT, LuaCoreConstants.parseId(def.id()), new LuaCoreMobEffect(def));
        }
        for (String soundId : mod.addonBridge().customSounds().keySet()) {
            ResourceLocation rl = LuaCoreConstants.parseId(soundId);
            if (!BuiltInRegistries.SOUND_EVENT.containsKey(rl)) {
                Registry.register(BuiltInRegistries.SOUND_EVENT, rl, net.minecraft.sounds.SoundEvent.createVariableRangeEvent(rl));
            }
        }

        // 9. Creative Mode Tabs (main + custom!)
        LuaCoreDataComponents.MAIN_TAB = Registry.register(
                BuiltInRegistries.CREATIVE_MODE_TAB,
                LuaCoreConstants.id("main"),
                FabricItemGroup.builder()
                        .title(Component.literal("LuaCore"))
                        .icon(() -> new ItemStack(Items.NETHER_STAR))
                        .displayItems((params, output) -> {
                            List<ItemStack> added = new ArrayList<>();
                            for (ContentDefinition.ItemDef def : mod.contentManager().allItems()) {
                                acceptUniqueTabItem(output, added, ItemBridge.fromItemSpec(ItemSpec.parse(def.id())));
                            }
                            for (ContentDefinition.BlockDef def : mod.contentManager().allBlocks()) {
                                if (def.noItem()) continue;
                                acceptUniqueTabItem(output, added, ItemBridge.fromItemSpec(ItemSpec.parse(def.id())));
                            }
                            for (Item bucket : LuaCoreDataComponents.FLUID_BUCKETS.values()) {
                                acceptUniqueTabItem(output, added, new ItemStack(bucket));
                            }
                        })
                        .build()
        );

        if (registerNativeFluidsAndTabs)
        for (ContentDefinition.CreativeTabDef tabDef : mod.contentManager().allCreativeTabs()) {
            CreativeModeTab tab = Registry.register(
                    BuiltInRegistries.CREATIVE_MODE_TAB,
                    LuaCoreConstants.parseId(tabDef.id()),
                    FabricItemGroup.builder()
                            .title(TextBridge.parseMiniString(tabDef.displayName()))
                            .icon(() -> {
                                ItemStack ic = ItemBridge.fromItemSpec(ItemSpec.parse(tabDef.iconItem()));
                                return ic.isEmpty() ? new ItemStack(Items.DIAMOND) : ic;
                            })
                            .displayItems((params, output) -> {
                                List<ItemStack> added = new ArrayList<>();
                                for (String itemId : tabDef.items()) {
                                    acceptUniqueTabItem(output, added, ItemBridge.fromItemSpec(ItemSpec.parse(itemId)));
                                }
                                for (ContentDefinition.ItemDef iDef : mod.contentManager().allItems()) {
                                    if (tabDef.id().equals(ItemSpec.normalizeId(iDef.creativeTab()))) {
                                        acceptUniqueTabItem(output, added, ItemBridge.fromItemSpec(ItemSpec.parse(iDef.id())));
                                    }
                                }
                                for (ContentDefinition.BlockDef bDef : mod.contentManager().allBlocks()) {
                                    if (!bDef.noItem() && tabDef.id().equals(ItemSpec.normalizeId(bDef.creativeTab()))) {
                                        acceptUniqueTabItem(output, added, ItemBridge.fromItemSpec(ItemSpec.parse(bDef.id())));
                                    }
                                }
                            })
                            .build()
            );
            LuaCoreDataComponents.CUSTOM_TABS.put(tabDef.id(), tab);
        }
    }

    private static void acceptUniqueTabItem(CreativeModeTab.Output output, List<ItemStack> added, ItemStack stack) {
        if (stack == null || stack.isEmpty()) return;
        ItemStack single = stack.getCount() == 1 ? stack : stack.copyWithCount(1);
        for (ItemStack existing : added) {
            if (ItemStack.isSameItemSameComponents(existing, single)) {
                return;
            }
        }
        added.add(single);
        output.accept(single);
    }

    private static void registerBlockCarrier(String key, BlockBehaviour.Properties props, boolean cardinal) {
        Block b = Registry.register(BuiltInRegistries.BLOCK, LuaCoreConstants.id("dynamic_block_" + key),
                new DynamicCarrierBlock(props, null, false, cardinal));
        LuaCoreDataComponents.DYNAMIC_BLOCK_CARRIERS.put(key, b);
    }

    private static void registerMobCarrier(String key, MobCategory cat) {
        EntityType<LuaCoreMobEntity> et = Registry.register(
                BuiltInRegistries.ENTITY_TYPE, LuaCoreConstants.id("dynamic_" + key),
                EntityType.Builder.<LuaCoreMobEntity>of((t, l) -> new LuaCoreMobEntity(t, l, null), cat)
                        .sized(0.8f, 1.8f).clientTrackingRange(64).build());
        LuaCoreDataComponents.DYNAMIC_ENTITY_CARRIERS.put(key, et);
        FabricDefaultAttributeRegistry.register(et, LuaCoreMobEntity.createBaseAttributes());
    }

    private static EntityType<? extends Entity> buildNativeEntityType(ContentDefinition.EntityDef def) {
        float w = Math.max(0.2f, def.width() * def.scale());
        float h = Math.max(0.2f, def.height() * def.scale());
        String id = def.id();
        return switch (def.carrierKey()) {
            case "animal" -> EntityType.Builder.<LuaCoreAnimalEntity>of((t, l) -> new LuaCoreAnimalEntity(t, l, id), MobCategory.CREATURE)
                    .sized(w, h).clientTrackingRange(def.clientTrackingRange()).updateInterval(def.updateInterval()).build();
            case "projectile" -> EntityType.Builder.<LuaCoreProjectileEntity>of((t, l) -> new LuaCoreProjectileEntity(t, l, id), MobCategory.MISC)
                    .sized(w, h).clientTrackingRange(def.clientTrackingRange()).updateInterval(1).build();
            case "vehicle" -> EntityType.Builder.<LuaCoreVehicleEntity>of((t, l) -> new LuaCoreVehicleEntity(t, l, id), MobCategory.MISC)
                    .sized(w, h).clientTrackingRange(def.clientTrackingRange()).updateInterval(def.updateInterval()).build();
            case "display" -> EntityType.Builder.<LuaCoreDisplayEntity>of((t, l) -> new LuaCoreDisplayEntity(t, l, id), MobCategory.MISC)
                    .sized(w, h).clientTrackingRange(def.clientTrackingRange()).updateInterval(def.updateInterval()).build();
            default -> EntityType.Builder.<LuaCoreMobEntity>of((t, l) -> new LuaCoreMobEntity(t, l, id), parseMobCategory(def.archetype()))
                    .sized(w, h).clientTrackingRange(def.clientTrackingRange()).updateInterval(def.updateInterval()).build();
        };
    }

    private static MobCategory parseMobCategory(String raw) {
        if (raw == null) return MobCategory.MONSTER;
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "creature", "animal", "passive", "npc", "merchant", "tamable" -> MobCategory.CREATURE;
            case "water_creature", "aquatic" -> MobCategory.WATER_CREATURE;
            case "ambient" -> MobCategory.AMBIENT;
            default -> MobCategory.MONSTER;
        };
    }

    private void registerNetworking() {
        PayloadTypeRegistry.playS2C().register(LuaCorePayloads.CustomDataPayload.TYPE, LuaCorePayloads.CustomDataPayload.STREAM_CODEC);
        PayloadTypeRegistry.playC2S().register(LuaCorePayloads.CustomDataPayload.TYPE, LuaCorePayloads.CustomDataPayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(LuaCorePayloads.HudSyncPayload.TYPE, LuaCorePayloads.HudSyncPayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(LuaCorePayloads.StageSyncPayload.TYPE, LuaCorePayloads.StageSyncPayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(LuaCorePayloads.DynamicContentSyncPayload.TYPE, LuaCorePayloads.DynamicContentSyncPayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(LuaCorePayloads.ServerPackChunkPayload.TYPE, LuaCorePayloads.ServerPackChunkPayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(LuaCorePayloads.ForceTextureReloadPayload.TYPE, LuaCorePayloads.ForceTextureReloadPayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(LuaCorePayloads.WorldModOfferPayload.TYPE, LuaCorePayloads.WorldModOfferPayload.STREAM_CODEC);
        PayloadTypeRegistry.playC2S().register(LuaCorePayloads.WorldModResponsePayload.TYPE, LuaCorePayloads.WorldModResponsePayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(LuaCorePayloads.RemoteModChunkPayload.TYPE, LuaCorePayloads.RemoteModChunkPayload.STREAM_CODEC);

        ServerPlayNetworking.registerGlobalReceiver(LuaCorePayloads.WorldModResponsePayload.TYPE, (payload, ctx) ->
                ctx.server().execute(() ->
                        com.luacore.mc.net.LanModSync.handleClientResponseOnServer(LuaCoreMod.get(), ctx.player(), payload)));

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
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            mod.onServerStarting(server);
            mod.onServerStarted(server);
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

        // Fabric Chat Event Parity (`player.chat` + `player.after_chat`)!
        ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message, sender, params) -> {
            if (!mod.runtime().eventBus().hasListeners("player.chat")) return true;
            LuaTable payload = new LuaTable();
            payload.rawset("player", WorldBridge.wrapPlayer(sender));
            payload.rawset("message", LuaUtf8.toLua(message.signedContent()));
            return !mod.runtime().dispatchLuaEvent("player.chat", null, true, payload).isCancelled();
        });
        ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) -> {
            if (!mod.runtime().eventBus().hasListeners("player.after_chat")) return;
            String raw = message.signedContent();
            sender.getServer().execute(() -> {
                LuaTable after = new LuaTable();
                after.rawset("player", WorldBridge.wrapPlayer(sender));
                after.rawset("message", LuaUtf8.toLua(raw));
                mod.runtime().dispatchLuaEvent("player.after_chat", null, false, after);
            });
        });

        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            if (!mod.runtime().eventBus().hasListeners("player.respawned")) return;
            LuaTable payload = new LuaTable();
            payload.rawset("player", WorldBridge.wrapPlayer(newPlayer));
            payload.rawset("end_conquered", ValueFactory.valueOf(alive));
            mod.runtime().dispatchLuaEvent("player.respawned", null, false, payload);
        });

        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
            String blockId = BuiltInRegistries.BLOCK.getKey(world.getBlockState(pos).getBlock()).toString();
            if (!mod.runtime().eventBus().hasListeners("block.left_clicked", blockId)) return InteractionResult.PASS;
            LuaTable payload = new LuaTable();
            payload.rawset("block", WorldBridge.wrapBlock(world, pos));
            payload.rawset("player", WorldBridge.wrapPlayer(player));
            payload.rawset("pos", WorldBridge.wrapPos(pos));
            payload.rawset("item", ItemBridge.wrapItemStack(player.getItemInHand(hand)));
            payload.rawset("hand", LuaUtf8.toLua(hand == InteractionHand.MAIN_HAND ? "main" : "off"));
            EventResult res = mod.runtime().dispatchLuaEvent("block.left_clicked", blockId, true, payload);
            return res.isCancelled() ? InteractionResult.FAIL : InteractionResult.PASS;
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
            if (PortalManager.tryIgnitePortal(world, hitResult.getBlockPos(), hitResult.getDirection(),
                    player, player.getItemInHand(hand))) {
                return InteractionResult.sidedSuccess(world.isClientSide());
            }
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
                Optional<net.minecraft.world.item.trading.ItemCost> optB = Optional.empty();
                if (spec.costB() != null && !spec.costB().isBlank()) {
                    ItemStack cb = ItemBridge.fromItemSpec(ItemSpec.parse(spec.costB()));
                    if (!cb.isEmpty()) optB = Optional.of(ItemBridge.toItemCost(cb));
                }
                return new net.minecraft.world.item.trading.MerchantOffer(
                        ItemBridge.toItemCost(costA),
                        optB, result, spec.maxUses(), spec.villagerXp(), spec.priceMultiplier());
            }));
        }
        for (var spec : mod.vanillaGameplay().wanderingTrades()) {
            TradeOfferHelper.registerWanderingTraderOffers(spec.level(), factories -> factories.add((entity, rand) -> {
                ItemStack costA = ItemBridge.fromItemSpec(ItemSpec.parse(spec.costA()));
                ItemStack result = ItemBridge.fromItemSpec(ItemSpec.parse(spec.result()));
                return new net.minecraft.world.item.trading.MerchantOffer(
                        ItemBridge.toItemCost(costA),
                        result, spec.maxUses(), spec.villagerXp(), spec.priceMultiplier());
            }));
        }
    }
}
