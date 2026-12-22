package com.luacore.mc.mixin;

import com.luacore.mc.LuaCoreMod;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Random;
import java.util.UUID;

/**
 * Cross-loader Mixin executing LuaCore's built-in Loot Engine (`luacore.loot.*`)
 * identically on both NeoForge 1.21.1 and Fabric 1.21.1 with instant hot-reload support!
 */
@Mixin(LootTable.class)
public abstract class LootTableMixin {
    @Inject(
            method = "getRandomItems(Lnet/minecraft/world/level/storage/loot/LootContext;)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;",
            at = @At("RETURN")
    )
    private void luacore$modifyLootDrops(LootContext context, CallbackInfoReturnable<ObjectArrayList<ItemStack>> cir) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || mod.lootEngine().rules().isEmpty()) {
            return;
        }
        ObjectArrayList<ItemStack> drops = cir.getReturnValue();
        if (drops == null) return;

        ServerLevel level = context.getLevel();
        if (level == null || level.getServer() == null) return;

        ResourceLocation tableId = level.getServer().reloadableRegistries().get()
                .registryOrThrow(Registries.LOOT_TABLE)
                .getKey((LootTable) (Object) this);
        if (tableId == null) return;

        Player killerPlayer = context.getParamOrNull(LootContextParams.LAST_DAMAGE_PLAYER);
        Entity attacker = context.getParamOrNull(LootContextParams.ATTACKING_ENTITY);
        Entity thisEntity = context.getParamOrNull(LootContextParams.THIS_ENTITY);
        Player actor = killerPlayer != null ? killerPlayer
                : (attacker instanceof Player p ? p : (thisEntity instanceof Player p2 ? p2 : null));
        boolean killedByPlayer = killerPlayer != null || attacker instanceof Player;
        UUID actorId = actor != null ? actor.getUUID() : null;

        mod.lootEngine().applyRulesToDrops(
                tableId.toString(),
                drops,
                killedByPlayer,
                stage -> actorId != null && mod.runtime().stageStore().has(actorId, stage),
                new Random(context.getRandom().nextLong())
        );
    }
}
