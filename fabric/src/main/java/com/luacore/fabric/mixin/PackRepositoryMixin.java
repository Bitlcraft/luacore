package com.luacore.fabric.mixin;

import com.luacore.mc.LuaCoreMod;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.BuiltInPackSource;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.RepositorySource;
import net.minecraft.server.packs.repository.ServerPacksSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Fabric-side Mixin injecting LuaCore's virtual Resource Pack (`luacore_virtual_assets`)
 * and Data Pack (`luacore_virtual_data`) into Minecraft's {@link PackRepository},
 * achieving 100% parity with NeoForge's {@code AddPackFindersEvent}.
 */
@Mixin(PackRepository.class)
public abstract class PackRepositoryMixin {
    @Shadow
    @Final
    @Mutable
    private Set<RepositorySource> sources;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void luacore$injectVirtualPacks(RepositorySource[] initialSources, CallbackInfo ci) {
        PackType detected = null;
        if (this.sources != null) {
            for (RepositorySource src : this.sources) {
                if (src instanceof ServerPacksSource) {
                    detected = PackType.SERVER_DATA;
                    break;
                }
                if (src instanceof BuiltInPackSource) {
                    detected = PackType.CLIENT_RESOURCES;
                }
            }
        }
        if (detected == null) {
            return;
        }
        final PackType packType = detected;
        Set<RepositorySource> mutable = new LinkedHashSet<>(this.sources);
        mutable.add(consumer -> {
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            if (mod != null) {
                mod.virtualPacks().registerPacks(packType, consumer);
            }
        });
        this.sources = mutable;
    }
}
