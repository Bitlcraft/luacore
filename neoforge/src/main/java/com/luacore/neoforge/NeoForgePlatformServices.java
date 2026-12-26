package com.luacore.neoforge;

import com.google.gson.Gson;
import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.mc.content.DynamicContainerMenu;
import com.luacore.mc.net.LuaCorePayloads;
import com.luacore.mc.platform.PlatformServices;
import com.luacore.runtime.dsl.HudWidgetSpec;
import com.luacore.runtime.dsl.TooltipRuleSpec;
import com.luacore.runtime.script.ScriptSide;
import com.luacore.runtime.vm.LuaUtf8;
import com.luacore.runtime.vm.LuaValueCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.squiddev.cobalt.Constants;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.ValueFactory;
import org.squiddev.cobalt.function.LibFunction;
import org.squiddev.cobalt.function.LuaFunction;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.stream.Collectors;

public final class NeoForgePlatformServices implements PlatformServices {
    private static final Gson GSON = new Gson();
    private final Map<String, String> modNameOverrides = new ConcurrentHashMap<>();
    private final Map<ScriptSide, List<Consumer<?>>> nativeListeners = new ConcurrentHashMap<>();

    @Override
    public String loaderName() {
        return "neoforge";
    }

    @Override
    public boolean isClientSide() {
        return FMLEnvironment.dist == Dist.CLIENT;
    }

    @Override
    public boolean isFabricFluidDroplets() {
        return false;
    }

    @Override
    public Path gameDir() {
        return FMLPaths.GAMEDIR.get();
    }

    @Override
    public Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public boolean isModLoaded(String modId) {
        return ModList.get().isLoaded(modId);
    }

    @Override
    public Set<String> loadedModIds() {
        return ModList.get().getMods().stream().map(m -> m.getModId()).collect(Collectors.toSet());
    }

    @Override
    public String getModDisplayName(String modId) {
        if (modNameOverrides.containsKey(modId)) {
            return modNameOverrides.get(modId);
        }
        return ModList.get().getModContainerById(modId)
                .map(c -> c.getModInfo().getDisplayName())
                .orElse(modId);
    }

    @Override
    public String getModVersion(String modId) {
        return ModList.get().getModContainerById(modId)
                .map(c -> c.getModInfo().getVersion().toString())
                .orElse("0.0.0");
    }

    @Override
    public void setModDisplayName(String modId, String displayName) {
        modNameOverrides.put(modId, displayName);
    }

    @Override
    public void sendCustomDataToPlayer(ServerPlayer player, String channel, CompoundTag payload) {
        PacketDistributor.sendToPlayer(player, new LuaCorePayloads.CustomDataPayload(channel, payload));
    }

    @Override
    public void sendCustomDataToServer(String channel, CompoundTag payload) {
        PacketDistributor.sendToServer(new LuaCorePayloads.CustomDataPayload(channel, payload));
    }

    @Override
    public void syncHudToPlayer(ServerPlayer player, List<HudWidgetSpec> widgets, boolean clearFirst) {
        PacketDistributor.sendToPlayer(player, new LuaCorePayloads.HudSyncPayload(clearFirst, GSON.toJson(widgets)));
    }

    @Override
    public void syncTooltipsToPlayer(ServerPlayer player, List<TooltipRuleSpec.Rule> rules) {
        // Tooltips evaluated on client using shared rules or dynamic sync
    }

    @Override
    public void syncStagesToPlayer(ServerPlayer player, Set<String> stages) {
        PacketDistributor.sendToPlayer(player, new LuaCorePayloads.StageSyncPayload(String.join(",", stages)));
    }

    @Override
    public void syncDynamicContentToPlayer(ServerPlayer player, String contentJson) {
        PacketDistributor.sendToPlayer(player, new LuaCorePayloads.DynamicContentSyncPayload(contentJson));
    }

    @Override
    public void sendServerPackChunk(ServerPlayer player, LuaCorePayloads.ServerPackChunkPayload chunk) {
        PacketDistributor.sendToPlayer(player, chunk);
    }

    @Override
    public void sendForceTextureReload(ServerPlayer player, String reason) {
        PacketDistributor.sendToPlayer(player, new LuaCorePayloads.ForceTextureReloadPayload(reason));
    }

    @Override
    public void sendWorldModOffer(ServerPlayer player, LuaCorePayloads.WorldModOfferPayload payload) {
        PacketDistributor.sendToPlayer(player, payload);
    }

    @Override
    public void sendWorldModResponse(LuaCorePayloads.WorldModResponsePayload payload) {
        PacketDistributor.sendToServer(payload);
    }

    @Override
    public void sendRemoteModChunk(ServerPlayer player, LuaCorePayloads.RemoteModChunkPayload payload) {
        PacketDistributor.sendToPlayer(player, payload);
    }

    @Override
    public void disconnectClientFromServer(Component reason) {
        if (isClientSide()) {
            LuaCoreNeoForgeClient.disconnectFromServer(reason);
        }
    }

    @Override
    public void showClientToast(Component title, Component subtitle, ItemStack icon) {
        if (isClientSide()) {
            LuaCoreNeoForgeClient.showToast(title, subtitle, icon);
        }
    }

    @Override
    public Object queryBlockCapability(Level level, BlockPos pos, String capabilityId, @org.jetbrains.annotations.Nullable net.minecraft.core.Direction side) {
        if (level == null || pos == null || capabilityId == null) return null;
        String norm = capabilityId.trim().toLowerCase(Locale.ROOT);
        if ("energy".equals(norm) || "neoforge:energy".equals(norm) || "fe".equals(norm)) {
            var cap = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK, pos, side);
            if (cap == null) return null;
            LuaTable t = new LuaTable();
            t.rawset("get_stored", LibFunction.create(s -> ValueFactory.valueOf(cap.getEnergyStored())));
            t.rawset("get_capacity", LibFunction.create(s -> ValueFactory.valueOf(cap.getMaxEnergyStored())));
            t.rawset("can_receive", LibFunction.create(s -> ValueFactory.valueOf(cap.canReceive())));
            t.rawset("can_extract", LibFunction.create(s -> ValueFactory.valueOf(cap.canExtract())));
            t.rawset("insert", LibFunction.createV((s, args) ->
                    ValueFactory.valueOf(cap.receiveEnergy(args.arg(2).checkInteger(), args.arg(3).optBoolean(false)))));
            t.rawset("extract", LibFunction.createV((s, args) ->
                    ValueFactory.valueOf(cap.extractEnergy(args.arg(2).checkInteger(), args.arg(3).optBoolean(false)))));
            t.rawset("__java_object__", ValueFactory.userdataOf(cap));
            return t;
        }
        if ("item".equals(norm) || "items".equals(norm) || "neoforge:item_handler".equals(norm)) {
            var cap = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, pos, side);
            if (cap == null) return null;
            LuaTable t = new LuaTable();
            t.rawset("get_slots", LibFunction.create(s -> ValueFactory.valueOf(cap.getSlots())));
            t.rawset("get_stack", LibFunction.create((s, self, slotVal) ->
                    ItemBridge.wrapItemStack(cap.getStackInSlot(slotVal.checkInteger()))));
            t.rawset("insert", LibFunction.createV((s, args) -> {
                int slot = args.arg(2).checkInteger();
                ItemStack stack = ItemBridge.toItemStack(args.arg(3));
                boolean sim = args.arg(4).optBoolean(false);
                return ItemBridge.wrapItemStack(cap.insertItem(slot, stack, sim));
            }));
            t.rawset("extract", LibFunction.createV((s, args) -> {
                int slot = args.arg(2).checkInteger();
                int amt = args.arg(3).optInteger(1);
                boolean sim = args.arg(4).optBoolean(false);
                return ItemBridge.wrapItemStack(cap.extractItem(slot, amt, sim));
            }));
            t.rawset("__java_object__", ValueFactory.userdataOf(cap));
            return t;
        }
        if ("fluid".equals(norm) || "fluids".equals(norm) || "neoforge:fluid_handler".equals(norm)) {
            var cap = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.FluidHandler.BLOCK, pos, side);
            if (cap == null) return null;
            LuaTable t = new LuaTable();
            t.rawset("get_tanks", LibFunction.create(s -> ValueFactory.valueOf(cap.getTanks())));
            t.rawset("get_capacity", LibFunction.create((s, self, tankVal) ->
                    ValueFactory.valueOf(cap.getTankCapacity(tankVal.optInteger(0)))));
            t.rawset("get_fluid", LibFunction.create((s, self, tankVal) -> {
                var fs = cap.getFluidInTank(tankVal.optInteger(0));
                LuaTable ft = new LuaTable();
                ft.rawset("id", LuaUtf8.toLua(net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(fs.getFluid()).toString()));
                ft.rawset("amount", ValueFactory.valueOf(fs.getAmount()));
                ft.rawset("is_empty", ValueFactory.valueOf(fs.isEmpty()));
                return ft;
            }));
            t.rawset("fill", LibFunction.createV((s, args) -> {
                String fId = LuaUtf8.checkString(args.arg(2));
                int amt = args.arg(3).checkInteger();
                boolean sim = args.arg(4).optBoolean(false);
                var rl = LuaCoreConstants.parseId(fId);
                if (!net.minecraft.core.registries.BuiltInRegistries.FLUID.containsKey(rl) || amt <= 0) {
                    return ValueFactory.valueOf(0);
                }
                var fl = net.minecraft.core.registries.BuiltInRegistries.FLUID.get(rl);
                var action = sim ? net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE
                        : net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
                return ValueFactory.valueOf(cap.fill(new net.neoforged.neoforge.fluids.FluidStack(fl, amt), action));
            }));
            t.rawset("drain", LibFunction.createV((s, args) -> {
                int amt = args.arg(2).checkInteger();
                boolean sim = args.arg(3).optBoolean(false);
                var action = sim ? net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE
                        : net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
                var drained = cap.drain(amt, action);
                LuaTable ft = new LuaTable();
                ft.rawset("id", LuaUtf8.toLua(net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(drained.getFluid()).toString()));
                ft.rawset("amount", ValueFactory.valueOf(drained.getAmount()));
                ft.rawset("is_empty", ValueFactory.valueOf(drained.isEmpty()));
                return ft;
            }));
            t.rawset("__java_object__", ValueFactory.userdataOf(cap));
            return t;
        }
        // Generic third-party mod BlockCapability lookup by ResourceLocation!
        try {
            var capId = LuaCoreConstants.parseId(capabilityId);
            var generic = net.neoforged.neoforge.capabilities.BlockCapability.createSided(capId, Object.class);
            return level.getCapability(generic, pos, side);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Override
    public void triggerClientResourceReload(String reason) {
        if (isClientSide()) {
            LuaCoreNeoForgeClient.triggerResourceReload(reason);
        }
    }

    @Override
    public void openDynamicMenu(ServerPlayer player, String menuId, BlockPos blockPos) {
        player.openMenu(new MenuProvider() {
            @Override
            public Component getDisplayName() {
                return Component.literal(menuId);
            }

            @Override
            public AbstractContainerMenu createMenu(int containerId, Inventory playerInv, Player p) {
                return new DynamicContainerMenu(containerId, playerInv, menuId, blockPos);
            }
        }, buf -> {
            buf.writeUtf(menuId);
            buf.writeBlockPos(blockPos);
        });
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public boolean registerNativeEvent(String eventClassName, String priority, LuaFunction callback, ScriptSide side) {
        if (eventClassName == null || eventClassName.isBlank() || callback == null) {
            return false;
        }
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null && !mod.runtime().classFilter().isAllowed(eventClassName)) {
            LuaCoreConstants.LOG.warn("[NativeEvents] Blocked class '{}' by LuaCore ClassFilter.", eventClassName);
            return false;
        }
        try {
            Class<?> rawCls = Class.forName(eventClassName.trim());
            if (!Event.class.isAssignableFrom(rawCls)) {
                LuaCoreConstants.LOG.warn("[NativeEvents] Class '{}' is not a NeoForge Event.", eventClassName);
                return false;
            }
            Class<? extends Event> eventClass = (Class<? extends Event>) rawCls;
            EventPriority neoPrio = parseNeoPriority(priority);
            Consumer consumer = (Consumer<Event>) event -> {
                LuaCoreMod activeMod = LuaCoreMod.getOrNull();
                if (activeMod == null) return;
                try {
                    LuaTable proxy = wrapNativeEvent(event);
                    LuaValue ret = activeMod.runtime().invokeFunction(callback, proxy);
                    if (ret == Constants.FALSE && event instanceof ICancellableEvent ce) {
                        ce.setCanceled(true);
                    }
                } catch (Exception e) {
                    activeMod.reportScriptError("luacore.native.on(" + eventClassName + ")", e);
                }
            };
            NeoForge.EVENT_BUS.addListener(neoPrio, false, eventClass, consumer);
            nativeListeners.computeIfAbsent(side, k -> new CopyOnWriteArrayList<>()).add(consumer);
            LuaCoreConstants.LOG.info("[NativeEvents] Registered NeoForge event listener '{}' ({}, {}).", eventClassName, neoPrio, side);
            return true;
        } catch (ClassNotFoundException e) {
            LuaCoreConstants.LOG.warn("[NativeEvents] Event class not found: {}", eventClassName);
            return false;
        } catch (Throwable t) {
            LuaCoreConstants.LOG.error("[NativeEvents] Failed registering '{}': {}", eventClassName, t.getMessage());
            return false;
        }
    }

    @Override
    public void clearNativeEvents(ScriptSide side) {
        List<Consumer<?>> list = nativeListeners.remove(side);
        if (list == null || list.isEmpty()) return;
        for (Consumer<?> c : list) {
            try {
                NeoForge.EVENT_BUS.unregister(c);
            } catch (Exception ignored) {
            }
        }
        LuaCoreConstants.LOG.debug("[NativeEvents] Unregistered {} NeoForge event listeners for side {}.", list.size(), side);
    }

    private static EventPriority parseNeoPriority(String raw) {
        if (raw == null) return EventPriority.NORMAL;
        return switch (raw.trim().toUpperCase(Locale.ROOT)) {
            case "HIGHEST" -> EventPriority.HIGHEST;
            case "HIGH" -> EventPriority.HIGH;
            case "LOW" -> EventPriority.LOW;
            case "LOWEST" -> EventPriority.LOWEST;
            default -> EventPriority.NORMAL;
        };
    }

    private static LuaTable wrapNativeEvent(Event event) {
        LuaTable tbl = new LuaTable();
        tbl.rawset("class_name", LuaUtf8.toLua(event.getClass().getName()));
        tbl.rawset("is_cancellable", ValueFactory.valueOf(event instanceof ICancellableEvent));
        tbl.rawset("is_canceled", LibFunction.create(s ->
                ValueFactory.valueOf(event instanceof ICancellableEvent ce && ce.isCanceled())));
        tbl.rawset("cancel", LibFunction.create(s -> {
            if (event instanceof ICancellableEvent ce) {
                ce.setCanceled(true);
                return Constants.TRUE;
            }
            return Constants.FALSE;
        }));
        tbl.rawset("get", LibFunction.create((s, methodNameVal) -> {
            String name = LuaUtf8.checkString(methodNameVal);
            return invokeSafeZeroArgGetter(event, name);
        }));
        // Common convenience getters exposed directly when present on the event!
        exposeIfPresent(tbl, event, "player", "getPlayer", "getEntity");
        exposeIfPresent(tbl, event, "entity", "getEntity");
        exposeIfPresent(tbl, event, "level", "getLevel");
        exposeIfPresent(tbl, event, "pos", "getPos");
        exposeIfPresent(tbl, event, "item", "getItemStack", "getItem");
        tbl.rawset("raw", ValueFactory.userdataOf(event));
        return tbl;
    }

    private static void exposeIfPresent(LuaTable tbl, Object target, String fieldName, String... methodNames) {
        for (String mName : methodNames) {
            try {
                Method m = target.getClass().getMethod(mName);
                Object res = m.invoke(target);
                if (res == null) continue;
                if ("player".equals(fieldName) && !(res instanceof Player)) continue;
                tbl.rawset(fieldName, convertNativeResult(res));
                return;
            } catch (Exception ignored) {
            }
        }
    }

    private static LuaValue invokeSafeZeroArgGetter(Object target, String methodName) {
        if (methodName == null || methodName.isBlank()) return Constants.NIL;
        // Try exact name, then "get" + Capitalized, then "is" + Capitalized
        String cap = Character.toUpperCase(methodName.charAt(0)) + methodName.substring(1);
        for (String candidate : List.of(methodName, "get" + cap, "is" + cap)) {
            try {
                Method m = target.getClass().getMethod(candidate);
                if (m.getParameterCount() == 0) {
                    return convertNativeResult(m.invoke(target));
                }
            } catch (Exception ignored) {
            }
        }
        return Constants.NIL;
    }

    private static LuaValue convertNativeResult(Object res) {
        if (res == null) return Constants.NIL;
        if (res instanceof Player p) return WorldBridge.wrapPlayer(p);
        if (res instanceof Entity e) return WorldBridge.wrapEntity(e);
        if (res instanceof Level l) return WorldBridge.wrapLevel(l);
        if (res instanceof BlockPos bp) return WorldBridge.wrapPos(bp);
        if (res instanceof ItemStack st) return ItemBridge.wrapItemStack(st);
        try {
            return LuaValueCodec.toLua(res);
        } catch (Exception e) {
            return LuaUtf8.toLua(String.valueOf(res));
        }
    }

    @Override
    public List<net.minecraft.world.item.ItemStack> getEquippedAccessories(
            net.minecraft.world.entity.LivingEntity entity,
            @org.jetbrains.annotations.Nullable String slotFilter
    ) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null && !mod.mainConfig().enableCuriosIntegration) return List.of();
        if (ModList.get().isLoaded("curios")) {
            return com.luacore.neoforge.compat.CuriosCompatNeoForge.getEquippedAccessories(entity, slotFilter);
        }
        return List.of();
    }
}
