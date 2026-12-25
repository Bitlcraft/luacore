package com.luacore.mc.mixin;

import com.google.gson.JsonElement;
import com.luacore.mc.LuaCoreMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.crafting.RecipeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/**
 * Cross-loader Mixin applying LuaCore's recipe additions, removals, and input/output replacements
 * directly into Minecraft's RecipeManager on initial world load, `/reload`, and `/luacore reload`.
 */
@Mixin(RecipeManager.class)
public abstract class RecipeManagerMixin {
    @Inject(
            method = "apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At("HEAD")
    )
    private void luacore$applyRecipes(Map<ResourceLocation, JsonElement> object, ResourceManager resourceManager, ProfilerFiller profiler, CallbackInfo ci) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || !mod.mainConfig().enableRecipeManagerMixin) return;
        mod.ensureServerScriptsLoadedForDatapack();
        mod.recipeEngine().applyToRecipeMap(object);
    }
}
