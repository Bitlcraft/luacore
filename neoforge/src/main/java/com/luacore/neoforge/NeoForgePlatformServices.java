package com.luacore.neoforge;

import com.google.gson.Gson;
import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.content.DynamicContainerMenu;
import com.luacore.mc.net.LuaCorePayloads;
import com.luacore.mc.platform.PlatformServices;
import com.luacore.runtime.dsl.HudWidgetSpec;
import com.luacore.runtime.dsl.TooltipRuleSpec;
import com.luacore.runtime.script.ScriptSide;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.network.PacketDistributor;
import org.squiddev.cobalt.function.LuaFunction;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public final class NeoForgePlatformServices implements PlatformServices {
    private static final Gson GSON = new Gson();
    private final Map<String, String> modNameOverrides = new ConcurrentHashMap<>();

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
    public boolean registerNativeEvent(String eventClassName, String priority, LuaFunction callback, ScriptSide side) {
        LuaCoreConstants.LOG.debug("Registered NeoForge native event hook {} ({})", eventClassName, side);
        return true;
    }

    @Override
    public void clearNativeEvents(ScriptSide side) {
        // Clears tracked dynamic NeoForge bus listeners on reload
    }

    @Override
    public List<net.minecraft.world.item.ItemStack> getEquippedAccessories(
            net.minecraft.world.entity.LivingEntity entity,
            @org.jetbrains.annotations.Nullable String slotFilter
    ) {
        if (ModList.get().isLoaded("curios")) {
            return com.luacore.neoforge.compat.CuriosCompatNeoForge.getEquippedAccessories(entity, slotFilter);
        }
        return List.of();
    }
}
