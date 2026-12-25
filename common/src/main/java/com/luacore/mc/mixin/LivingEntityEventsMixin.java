package com.luacore.mc.mixin;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.mc.platform.PlatformServices;
import com.luacore.runtime.event.EventResult;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.ValueFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cross-loader parity Mixin firing `entity.hurt` and `entity.death` on Fabric
 * (NeoForge dispatches these via native LivingDamageEvent/LivingDeathEvent).
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityEventsMixin {
    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void luacore$onFabricEntityHurt(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (!"fabric".equals(PlatformServices.INSTANCE.loaderName())) return;
        LivingEntity self = (LivingEntity) (Object) this;
        if (self.level().isClientSide()) return;
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || !mod.mainConfig().enableWorldAndEntityEventMixins) return;
        String entId = BuiltInRegistries.ENTITY_TYPE.getKey(self.getType()).toString();
        if (!mod.runtime().eventBus().hasListeners("entity.hurt", entId)) return;
        LuaTable payload = new LuaTable();
        payload.rawset("entity", WorldBridge.wrapEntity(self));
        payload.rawset("amount", ValueFactory.valueOf(amount));
        EventResult res = mod.runtime().dispatchLuaEvent("entity.hurt", entId, true, payload);
        if (res.isCancelled()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "die", at = @At("HEAD"), cancellable = true)
    private void luacore$onFabricEntityDeath(DamageSource source, CallbackInfo ci) {
        if (!"fabric".equals(PlatformServices.INSTANCE.loaderName())) return;
        LivingEntity self = (LivingEntity) (Object) this;
        if (self.level().isClientSide()) return;
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || !mod.mainConfig().enableWorldAndEntityEventMixins) return;
        String entId = BuiltInRegistries.ENTITY_TYPE.getKey(self.getType()).toString();
        if (!mod.runtime().eventBus().hasListeners("entity.death", entId)) return;
        LuaTable payload = new LuaTable();
        payload.rawset("entity", WorldBridge.wrapEntity(self));
        EventResult res = mod.runtime().dispatchLuaEvent("entity.death", entId, true, payload);
        if (res.isCancelled()) {
            self.setHealth(1.0f);
            ci.cancel();
        }
    }

    /**
     * Cross-loader `item.food_eaten` event (cancellable on BOTH NeoForge AND Fabric!).
     */
    @Inject(
            method = "eat(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/food/FoodProperties;)Lnet/minecraft/world/item/ItemStack;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void luacore$onFoodEaten(Level level, ItemStack food, FoodProperties props, CallbackInfoReturnable<ItemStack> cir) {
        if (level.isClientSide() || food.isEmpty()) return;
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || !mod.mainConfig().enableWorldAndEntityEventMixins) return;
        String itemId = ItemBridge.logicalItemId(food);
        if (!mod.runtime().eventBus().hasListeners("item.food_eaten", itemId)) return;

        LivingEntity self = (LivingEntity) (Object) this;
        LuaTable payload = new LuaTable();
        payload.rawset("entity", WorldBridge.wrapEntity(self));
        if (self instanceof Player p) {
            payload.rawset("player", WorldBridge.wrapPlayer(p));
        }
        payload.rawset("item", ItemBridge.wrapItemStack(food));
        payload.rawset("level", WorldBridge.wrapLevel(level));
        payload.rawset("nutrition", ValueFactory.valueOf(props.nutrition()));
        payload.rawset("saturation", ValueFactory.valueOf(props.saturation()));
        EventResult res = mod.runtime().dispatchLuaEvent("item.food_eaten", itemId, true, payload);
        if (res.isCancelled()) {
            cir.setReturnValue(food);
        }
    }
}
