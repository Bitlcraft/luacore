package com.luacore.mc.mixin;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.mc.platform.PlatformServices;
import com.luacore.runtime.event.EventResult;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.squiddev.cobalt.LuaTable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cross-loader parity Mixin firing `entity.spawned` on Fabric (NeoForge fires via EntityJoinLevelEvent).
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelEventsMixin {
    @Inject(method = "addFreshEntity", at = @At("HEAD"), cancellable = true)
    private void luacore$onFabricEntitySpawned(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (!"fabric".equals(PlatformServices.INSTANCE.loaderName())) return;
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return;
        String entId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
        if (!mod.runtime().eventBus().hasListeners("entity.spawned", entId)) return;
        LuaTable payload = new LuaTable();
        payload.rawset("entity", WorldBridge.wrapEntity(entity));
        payload.rawset("level", WorldBridge.wrapLevel((ServerLevel) (Object) this));
        EventResult res = mod.runtime().dispatchLuaEvent("entity.spawned", entId, true, payload);
        if (res.isCancelled()) {
            cir.setReturnValue(false);
        }
    }
}
