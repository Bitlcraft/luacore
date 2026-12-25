package com.luacore.mc.mixin;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.mc.platform.PlatformServices;
import com.luacore.runtime.event.EventResult;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.squiddev.cobalt.LuaTable;

/**
 * Cross-loader parity Mixin firing `level.before_explosion` on Fabric
 * (NeoForge fires this via native ExplosionEvent.Start).
 */
@Mixin(Level.class)
public abstract class LevelExplosionMixin {
    @Inject(method = "explode(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/damagesource/DamageSource;Lnet/minecraft/world/level/ExplosionDamageCalculator;DDDFZLnet/minecraft/world/level/Level$ExplosionInteraction;ZLnet/minecraft/core/particles/ParticleOptions;Lnet/minecraft/core/particles/ParticleOptions;Lnet/minecraft/core/Holder;)Lnet/minecraft/world/level/Explosion;",
            at = @At("HEAD"), cancellable = true)
    private void luacore$onFabricBeforeExplosion(
            @Nullable Entity source,
            @Nullable DamageSource damageSource,
            @Nullable ExplosionDamageCalculator damageCalculator,
            double x, double y, double z, float radius, boolean fire,
            Level.ExplosionInteraction interaction, boolean spawnParticles,
            ParticleOptions smallParticle, ParticleOptions largeParticle, Holder<SoundEvent> sound,
            CallbackInfoReturnable<Explosion> cir
    ) {
        if (!"fabric".equals(PlatformServices.INSTANCE.loaderName())) return;
        Level self = (Level) (Object) this;
        if (self.isClientSide()) return;
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || !mod.mainConfig().enableWorldAndEntityEventMixins) return;
        String dim = self.dimension().location().toString();
        if (!mod.runtime().eventBus().hasListeners("level.before_explosion", dim)) return;
        LuaTable payload = new LuaTable();
        payload.rawset("level", WorldBridge.wrapLevel(self));
        EventResult res = mod.runtime().dispatchLuaEvent("level.before_explosion", dim, true, payload);
        if (res.isCancelled()) {
            Explosion dummy = new Explosion(self, source, x, y, z, 0f, false, Explosion.BlockInteraction.KEEP);
            cir.setReturnValue(dummy);
        }
    }
}
