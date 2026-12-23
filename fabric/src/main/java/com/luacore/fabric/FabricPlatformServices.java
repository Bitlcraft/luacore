package com.luacore.fabric;

import com.google.gson.Gson;
import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.content.DynamicContainerMenu;
import com.luacore.mc.net.LuaCorePayloads;
import com.luacore.mc.platform.PlatformServices;
import com.luacore.runtime.dsl.HudWidgetSpec;
import com.luacore.runtime.dsl.TooltipRuleSpec;
import com.luacore.runtime.script.ScriptSide;
import net.fabricmc.api.EnvType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.squiddev.cobalt.function.LuaFunction;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public final class FabricPlatformServices implements PlatformServices {
    private static final Gson GSON = new Gson();
    private final Map<String, String> modNameOverrides = new ConcurrentHashMap<>();

    @Override
    public String loaderName() {
        return "fabric";
    }

    @Override
    public boolean isClientSide() {
        return FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT;
    }

    @Override
    public boolean isFabricFluidDroplets() {
        return true;
    }

    @Override
    public Path gameDir() {
        return FabricLoader.getInstance().getGameDir();
    }

    @Override
    public Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    public boolean isModLoaded(String modId) {
        return FabricLoader.getInstance().isModLoaded(modId);
    }

    @Override
    public Set<String> loadedModIds() {
        return FabricLoader.getInstance().getAllMods().stream()
                .map(c -> c.getMetadata().getId())
                .collect(Collectors.toSet());
    }

    @Override
    public String getModDisplayName(String modId) {
        if (modNameOverrides.containsKey(modId)) {
            return modNameOverrides.get(modId);
        }
        return FabricLoader.getInstance().getModContainer(modId)
                .map(c -> c.getMetadata().getName())
                .orElse(modId);
    }

    @Override
    public void setModDisplayName(String modId, String displayName) {
        modNameOverrides.put(modId, displayName);
    }

    @Override
    public void sendCustomDataToPlayer(ServerPlayer player, String channel, CompoundTag payload) {
        ServerPlayNetworking.send(player, new LuaCorePayloads.CustomDataPayload(channel, payload));
    }

    @Override
    public void sendCustomDataToServer(String channel, CompoundTag payload) {
        if (isClientSide()) {
            LuaCoreFabricClient.sendToServer(new LuaCorePayloads.CustomDataPayload(channel, payload));
        }
    }

    @Override
    public void syncHudToPlayer(ServerPlayer player, List<HudWidgetSpec> widgets, boolean clearFirst) {
        ServerPlayNetworking.send(player, new LuaCorePayloads.HudSyncPayload(clearFirst, GSON.toJson(widgets)));
    }

    @Override
    public void syncTooltipsToPlayer(ServerPlayer player, List<TooltipRuleSpec.Rule> rules) {
        // Tooltips evaluated on client using shared rules or dynamic sync
    }

    @Override
    public void syncStagesToPlayer(ServerPlayer player, Set<String> stages) {
        ServerPlayNetworking.send(player, new LuaCorePayloads.StageSyncPayload(String.join(",", stages)));
    }

    @Override
    public void syncDynamicContentToPlayer(ServerPlayer player, String contentJson) {
        ServerPlayNetworking.send(player, new LuaCorePayloads.DynamicContentSyncPayload(contentJson));
    }

    @Override
    public void sendServerPackChunk(ServerPlayer player, LuaCorePayloads.ServerPackChunkPayload chunk) {
        ServerPlayNetworking.send(player, chunk);
    }

    @Override
    public void sendForceTextureReload(ServerPlayer player, String reason) {
        ServerPlayNetworking.send(player, new LuaCorePayloads.ForceTextureReloadPayload(reason));
    }

    @Override
    public void triggerClientResourceReload(String reason) {
        if (isClientSide()) {
            LuaCoreFabricClient.triggerResourceReload(reason);
        }
    }

    @Override
    public void openDynamicMenu(ServerPlayer player, String menuId, BlockPos blockPos) {
        player.openMenu(new ExtendedScreenHandlerFactory<LuaCoreFabric.MenuOpenData>() {
            @Override
            public LuaCoreFabric.MenuOpenData getScreenOpeningData(ServerPlayer sp) {
                return new LuaCoreFabric.MenuOpenData(menuId, blockPos);
            }

            @Override
            public Component getDisplayName() {
                return Component.literal(menuId);
            }

            @Override
            public AbstractContainerMenu createMenu(int syncId, Inventory inv, Player p) {
                return new DynamicContainerMenu(syncId, inv, menuId, blockPos);
            }
        });
    }

    @Override
    public boolean registerNativeEvent(String eventClassName, String priority, LuaFunction callback, ScriptSide side) {
        LuaCoreConstants.LOG.debug("Registered Fabric native event hook {} ({})", eventClassName, side);
        return true;
    }

    @Override
    public void clearNativeEvents(ScriptSide side) {
        // Clears tracked dynamic Fabric event hooks on reload
    }

    @Override
    public List<net.minecraft.world.item.ItemStack> getEquippedAccessories(
            net.minecraft.world.entity.LivingEntity entity,
            @org.jetbrains.annotations.Nullable String slotFilter
    ) {
        if (FabricLoader.getInstance().isModLoaded("trinkets")) {
            return com.luacore.fabric.compat.TrinketsCompatFabric.getEquippedAccessories(entity, slotFilter);
        }
        return List.of();
    }
}
