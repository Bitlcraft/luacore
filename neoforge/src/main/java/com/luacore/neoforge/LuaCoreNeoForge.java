package com.luacore.neoforge;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.NbtBridge;
import com.luacore.mc.bridge.TextBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.mc.command.LuaCoreCommands;
import com.luacore.mc.content.*;
import com.luacore.mc.entity.*;
import com.luacore.mc.net.LuaCorePayloads;
import com.luacore.mc.portal.LuaCorePortalBlock;
import com.luacore.mc.portal.PortalManager;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.dsl.HudWidgetSpec;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.event.EventResult;
import com.luacore.runtime.vm.LuaUtf8;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementType;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.brewing.RegisterBrewingRecipesEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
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
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.ValueFactory;

import java.lang.reflect.Type;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Mod(LuaCoreConstants.MOD_ID)
public final class LuaCoreNeoForge {
    private static final Gson GSON = new Gson();
    private static final Type HUD_LIST_TYPE = new TypeToken<List<HudWidgetSpec>>() {}.getType();
    static final Map<String, FluidType> NEO_FLUID_TYPES = new ConcurrentHashMap<>();

    public LuaCoreNeoForge(IEventBus modBus) {
        LuaCoreMod mod = LuaCoreMod.init();

        modBus.addListener((RegisterEvent event) -> onRegister(event, mod));
        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(() -> {
            mod.onBootRegistriesFinished();
            if (mod.mainConfig().enableCuriosIntegration && ModList.get().isLoaded("curios")) {
                com.luacore.neoforge.compat.CuriosCompatNeoForge.initCommon(mod);
            }
        }));
        modBus.addListener((EntityAttributeCreationEvent event) -> registerEntityAttributes(event, mod));
        modBus.addListener((RegisterSpawnPlacementsEvent event) -> registerSpawnPlacements(event, mod));
        modBus.addListener((RegisterCapabilitiesEvent event) -> registerCapabilities(event));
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

        gameBus.addListener((PlayerEvent.PlayerRespawnEvent e) -> {
            if (!mod.runtime().eventBus().hasListeners("player.respawned")) return;
            LuaTable payload = new LuaTable();
            payload.rawset("player", WorldBridge.wrapPlayer(e.getEntity()));
            payload.rawset("end_conquered", ValueFactory.valueOf(e.isEndConquered()));
            mod.runtime().dispatchLuaEvent("player.respawned", null, false, payload);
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

        gameBus.addListener((BlockEvent.EntityPlaceEvent e) -> {
            if (e.getLevel().isClientSide()) return;
            String blockId = BuiltInRegistries.BLOCK.getKey(e.getPlacedBlock().getBlock()).toString();
            if (!mod.runtime().eventBus().hasListeners("block.placed", blockId)) return;
            if (!(e.getLevel() instanceof net.minecraft.world.level.Level lvl)) return;
            LuaTable payload = new LuaTable();
            payload.rawset("block", WorldBridge.wrapBlock(lvl, e.getPos()));
            payload.rawset("pos", WorldBridge.wrapPos(e.getPos()));
            payload.rawset("level", WorldBridge.wrapLevel(lvl));
            if (e.getEntity() != null) {
                payload.rawset("entity", WorldBridge.wrapEntity(e.getEntity()));
                if (e.getEntity() instanceof net.minecraft.world.entity.player.Player p) {
                    payload.rawset("player", WorldBridge.wrapPlayer(p));
                }
            }
            EventResult res = mod.runtime().dispatchLuaEvent("block.placed", blockId, true, payload);
            if (res.isCancelled()) e.setCanceled(true);
        });

        gameBus.addListener((PlayerInteractEvent.LeftClickBlock e) -> {
            String blockId = BuiltInRegistries.BLOCK.getKey(e.getLevel().getBlockState(e.getPos()).getBlock()).toString();
            if (!mod.runtime().eventBus().hasListeners("block.left_clicked", blockId)) return;
            LuaTable payload = new LuaTable();
            payload.rawset("block", WorldBridge.wrapBlock(e.getLevel(), e.getPos()));
            payload.rawset("player", WorldBridge.wrapPlayer(e.getEntity()));
            payload.rawset("pos", WorldBridge.wrapPos(e.getPos()));
            payload.rawset("item", ItemBridge.wrapItemStack(e.getItemStack()));
            payload.rawset("hand", LuaUtf8.toLua(e.getHand() == InteractionHand.MAIN_HAND ? "main" : "off"));
            EventResult res = mod.runtime().dispatchLuaEvent("block.left_clicked", blockId, true, payload);
            if (res.isCancelled()) e.setCanceled(true);
        });

        gameBus.addListener((PlayerInteractEvent.RightClickBlock e) -> {
            if (e.getHand() != InteractionHand.MAIN_HAND) return;
            if (e.getFace() != null && PortalManager.tryIgnitePortal(
                    e.getLevel(), e.getPos(), e.getFace(), e.getEntity(), e.getItemStack())) {
                e.setCanceled(true);
                return;
            }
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

        gameBus.addListener((EntityJoinLevelEvent e) -> {
            if (e.getLevel().isClientSide()) return;
            String entId = e.getEntity() instanceof LuaCoreEntityBase lcb
                    ? lcb.logicalEntityId()
                    : BuiltInRegistries.ENTITY_TYPE.getKey(e.getEntity().getType()).toString();
            if (!mod.runtime().eventBus().hasListeners("entity.spawned", entId)) return;
            LuaTable payload = new LuaTable();
            payload.rawset("entity", WorldBridge.wrapEntity(e.getEntity()));
            payload.rawset("level", WorldBridge.wrapLevel(e.getLevel()));
            EventResult res = mod.runtime().dispatchLuaEvent("entity.spawned", entId, true, payload);
            if (res.isCancelled()) e.setCanceled(true);
        });

        gameBus.addListener((LivingDamageEvent.Pre e) -> {
            String entId = e.getEntity() instanceof LuaCoreEntityBase lcb
                    ? lcb.logicalEntityId()
                    : BuiltInRegistries.ENTITY_TYPE.getKey(e.getEntity().getType()).toString();
            if (!mod.runtime().eventBus().hasListeners("entity.hurt", entId)) return;
            LuaTable payload = new LuaTable();
            payload.rawset("entity", WorldBridge.wrapEntity(e.getEntity()));
            payload.rawset("amount", ValueFactory.valueOf(e.getOriginalDamage()));
            EventResult res = mod.runtime().dispatchLuaEvent("entity.hurt", entId, true, payload);
            if (res.isCancelled()) e.setNewDamage(0f);
        });

        gameBus.addListener((LivingDeathEvent e) -> {
            String entId = e.getEntity() instanceof LuaCoreEntityBase lcb
                    ? lcb.logicalEntityId()
                    : BuiltInRegistries.ENTITY_TYPE.getKey(e.getEntity().getType()).toString();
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
                payload.rawset("message", LuaUtf8.toLua(e.getRawText()));
                EventResult res = mod.runtime().dispatchLuaEvent("player.chat", null, true, payload);
                if (res.isCancelled()) {
                    e.setCanceled(true);
                    return;
                }
            }
            if (mod.runtime().eventBus().hasListeners("player.after_chat")) {
                ServerPlayer sp = e.getPlayer();
                String raw = e.getRawText();
                sp.getServer().execute(() -> {
                    LuaTable after = new LuaTable();
                    after.rawset("player", WorldBridge.wrapPlayer(sp));
                    after.rawset("message", LuaUtf8.toLua(raw));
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

        gameBus.addListener((FurnaceFuelBurnTimeEvent e) -> {
            ItemStack st = e.getItemStack();
            for (var fuel : mod.vanillaGameplay().fuels()) {
                if (ItemBridge.fromIngredientSpec(com.luacore.runtime.dsl.IngredientSpec.parse(fuel.itemOrTag())).test(st)) {
                    e.setBurnTime(fuel.burnTicks());
                    return;
                }
            }
            String id = ItemBridge.logicalItemId(st);
            mod.contentManager().getItemDef(id).ifPresent(def -> {
                if (def.burnTime() > 0) e.setBurnTime(def.burnTime());
            });
            Map<String, Object> patch = mod.contentManager().itemModifications().get(id);
            if (patch != null && patch.get("burn_time") instanceof Number n) {
                e.setBurnTime(n.intValue());
            }
        });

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
                });
            }
        });

        gameBus.addListener((WandererTradesEvent e) -> {
            for (var spec : mod.vanillaGameplay().wanderingTrades()) {
                var targetList = spec.level() >= 2 ? e.getRareTrades() : e.getGenericTrades();
                targetList.add((trader, rand) -> {
                    ItemStack costA = ItemBridge.fromItemSpec(ItemSpec.parse(spec.costA()));
                    ItemStack result = ItemBridge.fromItemSpec(ItemSpec.parse(spec.result()));
                    return new net.minecraft.world.item.trading.MerchantOffer(
                            ItemBridge.toItemCost(costA),
                            result, spec.maxUses(), spec.villagerXp(), spec.priceMultiplier());
                });
            }
        });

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
        String srvMode = mod.config().common().serverPluginMode;

        event.register(Registries.DATA_COMPONENT_TYPE, helper -> {
            LuaCoreDataComponents.DYNAMIC_ID = LuaCoreDataComponents.createDynamicIdComponentType();
            helper.register(LuaCoreConstants.id("dynamic_id"), LuaCoreDataComponents.DYNAMIC_ID);
        });

        // Real NeoForge FluidTypes! (respects serverPluginMode so zero-file clients connect cleanly)
        boolean registerNativeFluidsAndTabs = mod.contentManager().shouldRegisterNativelyAtBoot(
                ContentDefinition.RegistrationMode.AUTO, srvMode);
        event.register(NeoForgeRegistries.Keys.FLUID_TYPES, helper -> {
            if (!registerNativeFluidsAndTabs) return;
            for (ContentDefinition.FluidDef def : mod.contentManager().allFluids()) {
                FluidType.Properties props = FluidType.Properties.create()
                        .density(def.density())
                        .temperature(def.temperature())
                        .viscosity(def.viscosity())
                        .lightLevel(Math.max(0, Math.min(15, def.light())))
                        .canSwim(def.canSwim())
                        .canDrown(def.canDrown())
                        .canPushEntity(def.canPushEntity())
                        .canExtinguish(def.canExtinguish())
                        .canConvertToSource(def.canConvertToSource())
                        .supportsBoating(def.supportsBoating());
                FluidType ft = new FluidType(props);
                helper.register(LuaCoreConstants.parseId(def.id()), ft);
                NEO_FLUID_TYPES.put(def.id(), ft);
            }
        });

        // Real NeoForge Source & Flowing Fluids!
        event.register(Registries.FLUID, helper -> {
            if (!registerNativeFluidsAndTabs) return;
            for (ContentDefinition.FluidDef def : mod.contentManager().allFluids()) {
                String id = def.id();
                BaseFlowingFluid.Properties props = new BaseFlowingFluid.Properties(
                        () -> NEO_FLUID_TYPES.get(id),
                        () -> LuaCoreDataComponents.FLUID_SOURCES.get(id),
                        () -> LuaCoreDataComponents.FLUID_FLOWING.get(id)
                )
                        .tickRate(Math.max(1, def.tickRate()))
                        .slopeFindDistance(Math.max(1, def.slopeFindDistance()))
                        .levelDecreasePerBlock(Math.max(1, def.levelDecreasePerBlock()));
                if (!def.noBlock()) props.block(() -> LuaCoreDataComponents.FLUID_BLOCKS.get(id));
                if (!def.noBucket()) props.bucket(() -> LuaCoreDataComponents.FLUID_BUCKETS.get(id));

                FlowingFluid src = new BaseFlowingFluid.Source(props);
                FlowingFluid flw = new BaseFlowingFluid.Flowing(props);
                LuaCoreDataComponents.FLUID_SOURCES.put(id, src);
                LuaCoreDataComponents.FLUID_FLOWING.put(id, flw);

                ResourceLocation srcRl = LuaCoreConstants.parseId(id);
                ResourceLocation flwRl = ResourceLocation.fromNamespaceAndPath(srcRl.getNamespace(), "flowing_" + srcRl.getPath());
                helper.register(srcRl, src);
                helper.register(flwRl, flw);
            }
        });

        event.register(Registries.BLOCK, helper -> {
            registerBlockCarrier(helper, "solid", BlockBehaviour.Properties.of().strength(1.5f), false);
            registerBlockCarrier(helper, "cutout", BlockBehaviour.Properties.of().strength(1.5f).noOcclusion(), false);
            registerBlockCarrier(helper, "translucent", BlockBehaviour.Properties.of().strength(1.5f).noOcclusion(), false);
            registerBlockCarrier(helper, "no_collision", BlockBehaviour.Properties.of().strength(0.5f).noCollission().noOcclusion(), false);
            registerBlockCarrier(helper, "cardinal", BlockBehaviour.Properties.of().strength(1.5f), true);

            // Real Custom Portal Carrier Block!
            LuaCoreDataComponents.PORTAL_BLOCK = new LuaCorePortalBlock(LuaCorePortalBlock.defaultProperties());
            helper.register(LuaCoreConstants.id("dynamic_portal"), LuaCoreDataComponents.PORTAL_BLOCK);

            // Native Auto-Promoted blocks (including real Slab/Stairs/Fence/Wall/Button/Plate/Falling/Crop/Cardinal!)
            for (ContentDefinition.BlockDef def : mod.contentManager().allBlocks()) {
                if (!mod.contentManager().shouldRegisterNativelyAtBoot(def.mode(), srvMode)) continue;
                ResourceLocation rl = LuaCoreConstants.parseId(def.id());
                Block block = LuaCoreSpecialBlocks.createNativeBlock(def, mod.contentManager().buildNativeBlockProperties(def));
                helper.register(rl, block);
                mod.contentManager().markNativeBootBlock(def.id());
            }

            // Real Fluid LiquidBlocks!
            for (ContentDefinition.FluidDef def : mod.contentManager().allFluids()) {
                if (def.noBlock()) continue;
                FlowingFluid src = LuaCoreDataComponents.FLUID_SOURCES.get(def.id());
                if (src != null) {
                    LiquidBlock lb = new LiquidBlock(src, BlockBehaviour.Properties.of()
                            .noCollission().strength(100f).noLootTable().replaceable()
                            .lightLevel(st -> Math.max(0, Math.min(15, def.light()))));
                    helper.register(LuaCoreConstants.parseId(def.id()), lb);
                    LuaCoreDataComponents.FLUID_BLOCKS.put(def.id(), lb);
                }
            }
        });

        event.register(Registries.ITEM, helper -> {
            for (String type : List.of("basic", "sword", "pickaxe", "axe", "shovel", "hoe", "shears",
                    "helmet", "chestplate", "leggings", "boots", "bow", "music_disc", "spawn_egg")) {
                Item carrier = new DynamicCarrierItem(new Item.Properties(), null, type);
                helper.register(LuaCoreConstants.id("dynamic_" + type), carrier);
                LuaCoreDataComponents.DYNAMIC_ITEM_CARRIERS.put(type, carrier);
            }

            for (ContentDefinition.ItemDef def : mod.contentManager().allItems()) {
                if (!mod.contentManager().shouldRegisterNativelyAtBoot(def.mode(), srvMode)) continue;
                ResourceLocation rl = LuaCoreConstants.parseId(def.id());
                Item item = new DynamicCarrierItem(mod.contentManager().buildNativeItemProperties(def), def.id(), def.itemType());
                helper.register(rl, item);
                mod.contentManager().markNativeBootItem(def.id());
            }

            for (ContentDefinition.BlockDef def : mod.contentManager().allBlocks()) {
                if (!mod.contentManager().shouldRegisterNativelyAtBoot(def.mode(), srvMode) || def.noItem()) continue;
                ResourceLocation rl = LuaCoreConstants.parseId(def.id());
                if (BuiltInRegistries.BLOCK.containsKey(rl)) {
                    helper.register(rl, new LuaCoreBlockItem(BuiltInRegistries.BLOCK.get(rl), new Item.Properties(), def.id()));
                }
            }

            // Real Fluid BucketItems!
            for (ContentDefinition.FluidDef def : mod.contentManager().allFluids()) {
                if (def.noBucket()) continue;
                FlowingFluid src = LuaCoreDataComponents.FLUID_SOURCES.get(def.id());
                if (src != null) {
                    ResourceLocation rl = LuaCoreConstants.parseId(def.id());
                    ResourceLocation bucketRl = ResourceLocation.fromNamespaceAndPath(rl.getNamespace(), rl.getPath() + "_bucket");
                    Item bucket = new BucketItem(src, new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1));
                    helper.register(bucketRl, bucket);
                    LuaCoreDataComponents.FLUID_BUCKETS.put(def.id(), bucket);
                }
            }
        });

        event.register(Registries.ENTITY_TYPE, helper -> {
            // Pre-registered Dynamic Entity Carriers (Zero-Restart & Server Plugin Mode!)
            registerMobCarrier(helper, "monster", MobCategory.MONSTER);
            registerMobCarrier(helper, "boss", MobCategory.MONSTER);
            registerMobCarrier(helper, "flying", MobCategory.MONSTER);
            registerMobCarrier(helper, "aquatic", MobCategory.WATER_CREATURE);
            registerMobCarrier(helper, "npc", MobCategory.CREATURE);
            registerMobCarrier(helper, "passive", MobCategory.CREATURE);

            EntityType<LuaCoreAnimalEntity> animalCarrier = EntityType.Builder.<LuaCoreAnimalEntity>of(
                    (t, l) -> new LuaCoreAnimalEntity(t, l, null), MobCategory.CREATURE)
                    .sized(0.9f, 1.0f).clientTrackingRange(64).build(LuaCoreConstants.id("dynamic_animal").toString());
            helper.register(LuaCoreConstants.id("dynamic_animal"), animalCarrier);
            LuaCoreDataComponents.DYNAMIC_ENTITY_CARRIERS.put("animal", animalCarrier);

            EntityType<LuaCoreProjectileEntity> projCarrier = EntityType.Builder.<LuaCoreProjectileEntity>of(
                    (t, l) -> new LuaCoreProjectileEntity(t, l, null), MobCategory.MISC)
                    .sized(0.5f, 0.5f).clientTrackingRange(64).updateInterval(1).build(LuaCoreConstants.id("dynamic_projectile").toString());
            helper.register(LuaCoreConstants.id("dynamic_projectile"), projCarrier);
            LuaCoreDataComponents.DYNAMIC_ENTITY_CARRIERS.put("projectile", projCarrier);

            EntityType<LuaCoreVehicleEntity> vehCarrier = EntityType.Builder.<LuaCoreVehicleEntity>of(
                    (t, l) -> new LuaCoreVehicleEntity(t, l, null), MobCategory.MISC)
                    .sized(1.4f, 1.2f).clientTrackingRange(64).build(LuaCoreConstants.id("dynamic_vehicle").toString());
            helper.register(LuaCoreConstants.id("dynamic_vehicle"), vehCarrier);
            LuaCoreDataComponents.DYNAMIC_ENTITY_CARRIERS.put("vehicle", vehCarrier);

            EntityType<LuaCoreDisplayEntity> dispCarrier = EntityType.Builder.<LuaCoreDisplayEntity>of(
                    (t, l) -> new LuaCoreDisplayEntity(t, l, null), MobCategory.MISC)
                    .sized(1.0f, 1.0f).clientTrackingRange(64).build(LuaCoreConstants.id("dynamic_display").toString());
            helper.register(LuaCoreConstants.id("dynamic_display"), dispCarrier);
            LuaCoreDataComponents.DYNAMIC_ENTITY_CARRIERS.put("display", dispCarrier);

            // Native Auto-Promoted Custom Entities!
            for (ContentDefinition.EntityDef def : mod.contentManager().allEntities()) {
                if (!mod.contentManager().shouldRegisterNativelyAtBoot(def.mode(), srvMode)) continue;
                ResourceLocation rl = LuaCoreConstants.parseId(def.id());
                EntityType<? extends Entity> et = buildNativeEntityType(def);
                helper.register(rl, et);
                LuaCoreDataComponents.NATIVE_ENTITIES.put(def.id(), et);
                mod.contentManager().markNativeBootEntity(def.id());
            }
        });

        event.register(Registries.BLOCK_ENTITY_TYPE, helper -> {
            Set<Block> validBlocks = new LinkedHashSet<>(LuaCoreDataComponents.DYNAMIC_BLOCK_CARRIERS.values());
            if (LuaCoreDataComponents.PORTAL_BLOCK != null) {
                validBlocks.add(LuaCoreDataComponents.PORTAL_BLOCK);
            }
            for (ContentDefinition.BlockDef def : mod.contentManager().allBlocks()) {
                ResourceLocation rl = LuaCoreConstants.parseId(def.id());
                if (BuiltInRegistries.BLOCK.containsKey(rl)) {
                    Block b = BuiltInRegistries.BLOCK.get(rl);
                    if (LuaCoreSpecialBlocks.needsBlockEntity(b)) {
                        validBlocks.add(b);
                    }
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
                if (!mod.contentManager().shouldRegisterNativelyAtBoot(def.mode(), srvMode)) continue;
                helper.register(LuaCoreConstants.parseId(def.id()), new LuaCoreMobEffect(def));
            }
        });

        // Native SoundEvents for custom sounds registered in content/ or startup_scripts/ (enables jukebox_song & /playsound!)
        event.register(Registries.SOUND_EVENT, helper -> {
            for (String soundId : mod.addonBridge().customSounds().keySet()) {
                ResourceLocation rl = LuaCoreConstants.parseId(soundId);
                if (!BuiltInRegistries.SOUND_EVENT.containsKey(rl)) {
                    helper.register(rl, net.minecraft.sounds.SoundEvent.createVariableRangeEvent(rl));
                }
            }
        });

        event.register(Registries.CREATIVE_MODE_TAB, helper -> {
            LuaCoreDataComponents.MAIN_TAB = CreativeModeTab.builder()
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
                    .build();
            helper.register(LuaCoreConstants.id("main"), LuaCoreDataComponents.MAIN_TAB);

            // Register ALL custom user-defined Creative Tabs (`luacore.tabs.register(...)`)!
            if (registerNativeFluidsAndTabs)
            for (ContentDefinition.CreativeTabDef tabDef : mod.contentManager().allCreativeTabs()) {
                CreativeModeTab tab = CreativeModeTab.builder()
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
                        .build();
                helper.register(LuaCoreConstants.parseId(tabDef.id()), tab);
                LuaCoreDataComponents.CUSTOM_TABS.put(tabDef.id(), tab);
            }
        });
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

    @SuppressWarnings("unchecked")
    private void registerEntityAttributes(EntityAttributeCreationEvent event, LuaCoreMod mod) {
        for (Map.Entry<String, EntityType<? extends Entity>> e : LuaCoreDataComponents.DYNAMIC_ENTITY_CARRIERS.entrySet()) {
            if ("projectile".equals(e.getKey()) || "display".equals(e.getKey())) continue;
            event.put((EntityType<? extends LivingEntity>) e.getValue(), LuaCoreMobEntity.createBaseAttributes().build());
        }
        for (Map.Entry<String, EntityType<? extends Entity>> e : LuaCoreDataComponents.NATIVE_ENTITIES.entrySet()) {
            Optional<ContentDefinition.EntityDef> def = mod.contentManager().getEntityDef(e.getKey());
            String ck = def.map(ContentDefinition.EntityDef::carrierKey).orElse("monster");
            if ("projectile".equals(ck) || "display".equals(ck)) continue;
            event.put((EntityType<? extends LivingEntity>) e.getValue(), LuaCoreMobEntity.createBaseAttributes().build());
        }
    }

    @SuppressWarnings("unchecked")
    private void registerSpawnPlacements(RegisterSpawnPlacementsEvent event, LuaCoreMod mod) {
        for (Map.Entry<String, EntityType<? extends Entity>> e : LuaCoreDataComponents.NATIVE_ENTITIES.entrySet()) {
            Optional<ContentDefinition.EntityDef> defOpt = mod.contentManager().getEntityDef(e.getKey());
            if (defOpt.isEmpty()) continue;
            ContentDefinition.EntityDef def = defOpt.get();
            if ("projectile".equals(def.carrierKey()) || "display".equals(def.carrierKey()) || "vehicle".equals(def.carrierKey())) {
                continue;
            }
            SpawnPlacementType placement = switch (def.archetype()) {
                case "aquatic" -> SpawnPlacementTypes.IN_WATER;
                case "flying" -> SpawnPlacementTypes.NO_RESTRICTIONS;
                default -> SpawnPlacementTypes.ON_GROUND;
            };
            event.register(
                    (EntityType<Mob>) e.getValue(),
                    placement,
                    Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    Mob::checkMobSpawnRules,
                    RegisterSpawnPlacementsEvent.Operation.REPLACE
            );
        }
    }

    /**
     * Exposes real NeoForge Capabilities (FE Energy, Fluid Handler, Item Handler) on `LuaCoreBlockEntity`
     * so Mekanism cables, Create pipes/chutes, Powah energy cables, and hoppers interoperate natively!
     */
    private void registerCapabilities(RegisterCapabilitiesEvent event) {
        if (LuaCoreDataComponents.DYNAMIC_BLOCK_ENTITY == null) return;
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, LuaCoreDataComponents.DYNAMIC_BLOCK_ENTITY,
                (be, side) -> new InvWrapper(be.inventory()));

        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, LuaCoreDataComponents.DYNAMIC_BLOCK_ENTITY,
                (be, side) -> new IEnergyStorage() {
                    @Override public int receiveEnergy(int toReceive, boolean simulate) { return be.receiveEnergy(toReceive, simulate); }
                    @Override public int extractEnergy(int toExtract, boolean simulate) { return be.extractEnergy(toExtract, simulate); }
                    @Override public int getEnergyStored() { return be.energy(); }
                    @Override public int getMaxEnergyStored() { return be.energyCapacity(); }
                    @Override public boolean canExtract() { return be.energyCapacity() > 0; }
                    @Override public boolean canReceive() { return be.energyCapacity() > 0; }
                });

        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, LuaCoreDataComponents.DYNAMIC_BLOCK_ENTITY,
                (be, side) -> new IFluidHandler() {
                    @Override public int getTanks() { return be.fluidCapacityMb() > 0 ? 1 : 0; }
                    @Override public FluidStack getFluidInTank(int tank) {
                        if (be.fluidAmountMb() <= 0 || "minecraft:empty".equals(be.fluidId())) return FluidStack.EMPTY;
                        ResourceLocation rl = LuaCoreConstants.parseId(be.fluidId());
                        Fluid f = BuiltInRegistries.FLUID.containsKey(rl) ? BuiltInRegistries.FLUID.get(rl) : Fluids.EMPTY;
                        return f == Fluids.EMPTY ? FluidStack.EMPTY : new FluidStack(f, be.fluidAmountMb());
                    }
                    @Override public int getTankCapacity(int tank) { return be.fluidCapacityMb(); }
                    @Override public boolean isFluidValid(int tank, FluidStack stack) { return be.fluidCapacityMb() > 0; }
                    @Override public int fill(FluidStack resource, FluidAction action) {
                        if (resource.isEmpty()) return 0;
                        String id = BuiltInRegistries.FLUID.getKey(resource.getFluid()).toString();
                        return be.fillFluid(id, resource.getAmount(), action.simulate());
                    }
                    @Override public FluidStack drain(FluidStack resource, FluidAction action) {
                        if (resource.isEmpty()) return FluidStack.EMPTY;
                        String id = BuiltInRegistries.FLUID.getKey(resource.getFluid()).toString();
                        if (!id.equals(be.fluidId())) return FluidStack.EMPTY;
                        return drain(resource.getAmount(), action);
                    }
                    @Override public FluidStack drain(int maxDrain, FluidAction action) {
                        FluidStack cur = getFluidInTank(0);
                        if (cur.isEmpty()) return FluidStack.EMPTY;
                        int drained = be.drainFluid(maxDrain, action.simulate());
                        return drained > 0 ? new FluidStack(cur.getFluid(), drained) : FluidStack.EMPTY;
                    }
                });
    }

    private static void registerBlockCarrier(RegisterEvent.RegisterHelper<Block> helper, String key,
                                             BlockBehaviour.Properties props, boolean cardinal) {
        Block b = new DynamicCarrierBlock(props, null, false, cardinal);
        helper.register(LuaCoreConstants.id("dynamic_block_" + key), b);
        LuaCoreDataComponents.DYNAMIC_BLOCK_CARRIERS.put(key, b);
    }

    private static void registerMobCarrier(RegisterEvent.RegisterHelper<EntityType<?>> helper, String key, MobCategory cat) {
        EntityType<LuaCoreMobEntity> et = EntityType.Builder.<LuaCoreMobEntity>of(
                (t, l) -> new LuaCoreMobEntity(t, l, null), cat)
                .sized(0.8f, 1.8f).clientTrackingRange(64).build(LuaCoreConstants.id("dynamic_" + key).toString());
        helper.register(LuaCoreConstants.id("dynamic_" + key), et);
        LuaCoreDataComponents.DYNAMIC_ENTITY_CARRIERS.put(key, et);
    }

    private static EntityType<? extends Entity> buildNativeEntityType(ContentDefinition.EntityDef def) {
        float w = Math.max(0.2f, def.width() * def.scale());
        float h = Math.max(0.2f, def.height() * def.scale());
        String id = def.id();
        return switch (def.carrierKey()) {
            case "animal" -> EntityType.Builder.<LuaCoreAnimalEntity>of((t, l) -> new LuaCoreAnimalEntity(t, l, id), MobCategory.CREATURE)
                    .sized(w, h).clientTrackingRange(def.clientTrackingRange()).updateInterval(def.updateInterval()).build(id);
            case "projectile" -> EntityType.Builder.<LuaCoreProjectileEntity>of((t, l) -> new LuaCoreProjectileEntity(t, l, id), MobCategory.MISC)
                    .sized(w, h).clientTrackingRange(def.clientTrackingRange()).updateInterval(1).build(id);
            case "vehicle" -> EntityType.Builder.<LuaCoreVehicleEntity>of((t, l) -> new LuaCoreVehicleEntity(t, l, id), MobCategory.MISC)
                    .sized(w, h).clientTrackingRange(def.clientTrackingRange()).updateInterval(def.updateInterval()).build(id);
            case "display" -> EntityType.Builder.<LuaCoreDisplayEntity>of((t, l) -> new LuaCoreDisplayEntity(t, l, id), MobCategory.MISC)
                    .sized(w, h).clientTrackingRange(def.clientTrackingRange()).updateInterval(def.updateInterval()).build(id);
            default -> {
                MobCategory cat = "aquatic".equals(def.archetype()) ? MobCategory.WATER_CREATURE
                        : ("npc".equals(def.archetype()) || "merchant".equals(def.archetype()) || "passive".equals(def.archetype())
                        ? MobCategory.CREATURE : MobCategory.MONSTER);
                yield EntityType.Builder.<LuaCoreMobEntity>of((t, l) -> new LuaCoreMobEntity(t, l, id), cat)
                        .sized(w, h).clientTrackingRange(def.clientTrackingRange()).updateInterval(def.updateInterval()).build(id);
            }
        };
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
        registrar.playToClient(
                LuaCorePayloads.WorldModOfferPayload.TYPE,
                LuaCorePayloads.WorldModOfferPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() ->
                        com.luacore.mc.net.LanModSync.handleOfferOnClient(payload))
        );
        registrar.playToServer(
                LuaCorePayloads.WorldModResponsePayload.TYPE,
                LuaCorePayloads.WorldModResponsePayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) {
                        com.luacore.mc.net.LanModSync.handleClientResponseOnServer(LuaCoreMod.get(), sp, payload);
                    }
                })
        );
        registrar.playToClient(
                LuaCorePayloads.RemoteModChunkPayload.TYPE,
                LuaCorePayloads.RemoteModChunkPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() ->
                        com.luacore.mc.net.LanModSync.handleRemoteModChunkOnClient(payload))
        );
    }
}
