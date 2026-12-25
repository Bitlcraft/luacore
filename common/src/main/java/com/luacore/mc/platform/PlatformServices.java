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

    default String getModVersion(String modId) {
        return "0.0.0";
    }

    void setModDisplayName(String modId, String displayName);

    void sendCustomDataToPlayer(ServerPlayer player, String channel, CompoundTag payload);

    void sendCustomDataToServer(String channel, CompoundTag payload);

    void syncHudToPlayer(ServerPlayer player, List<HudWidgetSpec> widgets, boolean clearFirst);

    void syncTooltipsToPlayer(ServerPlayer player, List<TooltipRuleSpec.Rule> rules);

    void syncStagesToPlayer(ServerPlayer player, Set<String> stages);

    void syncDynamicContentToPlayer(ServerPlayer player, String contentJson);

    void sendServerPackChunk(ServerPlayer player, com.luacore.mc.net.LuaCorePayloads.ServerPackChunkPayload chunk);

    void sendForceTextureReload(ServerPlayer player, String reason);

    default void sendWorldModOffer(ServerPlayer player, com.luacore.mc.net.LuaCorePayloads.WorldModOfferPayload payload) {}

    default void sendWorldModResponse(com.luacore.mc.net.LuaCorePayloads.WorldModResponsePayload payload) {}

    default void sendRemoteModChunk(ServerPlayer player, com.luacore.mc.net.LuaCorePayloads.RemoteModChunkPayload payload) {}

    default void disconnectClientFromServer(net.minecraft.network.chat.Component reason) {}

    default void showClientToast(
            net.minecraft.network.chat.Component title,
            net.minecraft.network.chat.Component subtitle,
            net.minecraft.world.item.ItemStack icon
    ) {}

    @org.jetbrains.annotations.Nullable
    default Object queryBlockCapability(
            net.minecraft.world.level.Level level,
            BlockPos pos,
            String capabilityId,
            @org.jetbrains.annotations.Nullable net.minecraft.core.Direction side
    ) {
        return null;
    }

    void triggerClientResourceReload(String reason);

    void openDynamicMenu(ServerPlayer player, String menuId, BlockPos blockPos);

    boolean registerNativeEvent(String eventClassName, String priority, LuaFunction callback, ScriptSide side);

    void clearNativeEvents(ScriptSide side);

    // Optional Curios (NeoForge) / Trinkets (Fabric) accessory queries (safe empty defaults when not installed)
    default List<net.minecraft.world.item.ItemStack> getEquippedAccessories(
            net.minecraft.world.entity.LivingEntity entity,
            @org.jetbrains.annotations.Nullable String slotFilter
    ) {
        return List.of();
    }

    default boolean hasEquippedAccessory(net.minecraft.world.entity.LivingEntity entity, String logicalItemId) {
        return countEquippedAccessory(entity, logicalItemId) > 0;
    }

    default int countEquippedAccessory(net.minecraft.world.entity.LivingEntity entity, String logicalItemId) {
        if (entity == null || logicalItemId == null || logicalItemId.isBlank()) return 0;
        String norm = com.luacore.runtime.dsl.ItemSpec.normalizeId(logicalItemId);
        int total = 0;
        for (net.minecraft.world.item.ItemStack st : getEquippedAccessories(entity, null)) {
            if (!st.isEmpty() && norm.equals(com.luacore.mc.bridge.ItemBridge.logicalItemId(st))) {
                total += st.getCount();
            }
        }
        return total;
    }
}
