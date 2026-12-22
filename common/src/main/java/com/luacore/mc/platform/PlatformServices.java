package com.luacore.mc.platform;

import com.luacore.runtime.dsl.HudWidgetSpec;
import com.luacore.runtime.dsl.TooltipRuleSpec;
import com.luacore.runtime.script.ScriptSide;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.squiddev.cobalt.function.LuaFunction;

import java.nio.file.Path;
import java.util.List;
import java.util.ServiceLoader;
import java.util.Set;

/**
 * Loader-agnostic platform abstraction implemented cleanly by `:neoforge` and `:fabric`.
 * Keeps 95%+ of LuaCore strictly inside `:common` and `:runtime` with ZERO external runtime library dependencies.
 */
public interface PlatformServices {
    PlatformServices INSTANCE = ServiceLoader.load(PlatformServices.class)
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("No PlatformServices implementation found on classpath"));

    String loaderName();

    boolean isClientSide();

    boolean isFabricFluidDroplets();

    Path gameDir();

    Path configDir();

    boolean isModLoaded(String modId);

    Set<String> loadedModIds();

    String getModDisplayName(String modId);

    void setModDisplayName(String modId, String displayName);

    void sendCustomDataToPlayer(ServerPlayer player, String channel, CompoundTag payload);

    void sendCustomDataToServer(String channel, CompoundTag payload);

    void syncHudToPlayer(ServerPlayer player, List<HudWidgetSpec> widgets, boolean clearFirst);

    void syncTooltipsToPlayer(ServerPlayer player, List<TooltipRuleSpec.Rule> rules);

    void syncStagesToPlayer(ServerPlayer player, Set<String> stages);

    void syncDynamicContentToPlayer(ServerPlayer player, String contentJson);

    void sendServerPackChunk(ServerPlayer player, com.luacore.mc.net.LuaCorePayloads.ServerPackChunkPayload chunk);

    void sendForceTextureReload(ServerPlayer player, String reason);

    void triggerClientResourceReload(String reason);

    void openDynamicMenu(ServerPlayer player, String menuId, BlockPos blockPos);

    boolean registerNativeEvent(String eventClassName, String priority, LuaFunction callback, ScriptSide side);

    void clearNativeEvents(ScriptSide side);
}
