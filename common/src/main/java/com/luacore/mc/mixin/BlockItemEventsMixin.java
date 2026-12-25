package com.luacore.mc.mixin;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.mc.platform.PlatformServices;
import com.luacore.runtime.event.EventResult;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.squiddev.cobalt.LuaTable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cross-loader parity Mixin firing `block.placed` on Fabric
 * (NeoForge dispatches this via native BlockEvent.EntityPlaceEvent).
 */
@Mixin(BlockItem.class)
public abstract class BlockItemEventsMixin {
    @Inject(method = "placeBlock", at = @At("HEAD"), cancellable = true)
    private void luacore$onFabricBlockPlaced(BlockPlaceContext ctx, BlockState state, CallbackInfoReturnable<Boolean> cir) {
        if (!"fabric".equals(PlatformServices.INSTANCE.loaderName())) return;
        Level level = ctx.getLevel();
        if (level.isClientSide()) return;
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || !mod.mainConfig().enableBlockItemEventMixin) return;
        String blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if (!mod.runtime().eventBus().hasListeners("block.placed", blockId)) return;

        LuaTable payload = new LuaTable();
        payload.rawset("block", WorldBridge.wrapBlock(level, ctx.getClickedPos()));
        payload.rawset("pos", WorldBridge.wrapPos(ctx.getClickedPos()));
        payload.rawset("level", WorldBridge.wrapLevel(level));
        if (ctx.getPlayer() != null) {
            payload.rawset("player", WorldBridge.wrapPlayer(ctx.getPlayer()));
            payload.rawset("entity", WorldBridge.wrapEntity(ctx.getPlayer()));
        }
        EventResult res = mod.runtime().dispatchLuaEvent("block.placed", blockId, true, payload);
        if (res.isCancelled()) {
            cir.setReturnValue(false);
        }
    }
}
