package com.luacore.mc.mixin;

import com.luacore.mc.LuaCoreMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.ClientLanguage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Enables FULL live language key overrides (`luacore.lang.set(...)`) — overriding BOTH
 * new and existing vanilla/mod translation keys with instant `/luacore reload` updates.
 */
@Mixin(ClientLanguage.class)
public abstract class ClientLanguageMixin {
    @Inject(method = "getOrDefault(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", at = @At("HEAD"), cancellable = true)
    private void luacore$overrideLangGet(String id, String fallback, CallbackInfoReturnable<String> cir) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || !mod.mainConfig().enableClientLanguageMixin) return;
        Minecraft mc = Minecraft.getInstance();
        String locale = mc != null && mc.getLanguageManager() != null ? mc.getLanguageManager().getSelected() : "en_us";
        String override = mod.clientSystems().resolveLangOverride(locale, id);
        if (override != null) {
            cir.setReturnValue(override);
        }
    }

    @Inject(method = "getOrDefault(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", at = @At("RETURN"), cancellable = true)
    private void luacore$fallbackLangGet(String id, String fallback, CallbackInfoReturnable<String> cir) {
        String current = cir.getReturnValue();
        if (current != null && !current.equals(id) && !current.equals(fallback)) return;
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || !mod.mainConfig().enableClientLanguageMixin) return;
        String def = mod.clientSystems().resolveDefaultLangFallback(id);
        if (def != null) {
            cir.setReturnValue(def);
        }
    }

    @Inject(method = "has(Ljava/lang/String;)Z", at = @At("HEAD"), cancellable = true)
    private void luacore$overrideLangHas(String id, CallbackInfoReturnable<Boolean> cir) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || !mod.mainConfig().enableClientLanguageMixin) return;
        Minecraft mc = Minecraft.getInstance();
        String locale = mc != null && mc.getLanguageManager() != null ? mc.getLanguageManager().getSelected() : "en_us";
        if (mod.clientSystems().resolveLangOverride(locale, id) != null
                || mod.clientSystems().resolveDefaultLangFallback(id) != null) {
            cir.setReturnValue(true);
        }
    }
}
