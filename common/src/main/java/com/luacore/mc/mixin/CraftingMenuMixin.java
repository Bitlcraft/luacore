package com.luacore.mc.mixin;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.vm.LuaUtf8;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.Optional;

/**
 * Cross-loader Mixin enforcing LuaCore progression stages (`stage = "..."`)
 * and dynamic result modification (`modify_result = function(ctx) ... end`, e.g. preserving FE energy across tier upgrades)
 * on crafting recipes.
 */
@Mixin(CraftingMenu.class)
public abstract class CraftingMenuMixin {
    @Inject(method = "slotChangedCraftingGrid", at = @At("TAIL"))
    private static void luacore$enforceRecipeStage(
            AbstractContainerMenu menu,
            Level level,
            Player player,
            CraftingContainer craftSlots,
            ResultContainer resultSlots,
            @Nullable RecipeHolder<CraftingRecipe> recipe,
            CallbackInfo ci
    ) {
        if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) return;
        RecipeHolder<?> used = resultSlots.getRecipeUsed();
        if (used == null) return;
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || !mod.mainConfig().enableCraftingAndResultMixins) return;
        String recipeId = used.id().toString();
        String requiredStage = mod.recipeEngine().requiredStageForRecipe(recipeId);
        if (requiredStage != null && !mod.runtime().stageStore().has(serverPlayer.getUUID(), requiredStage)) {
            resultSlots.setItem(0, ItemStack.EMPTY);
            menu.setRemoteSlot(0, ItemStack.EMPTY);
            serverPlayer.connection.send(new ClientboundContainerSetSlotPacket(
                    menu.containerId, menu.incrementStateId(), 0, ItemStack.EMPTY));
            return;
        }

        ItemStack currentResult = resultSlots.getItem(0);
        if (currentResult.isEmpty()) return;

        Optional<LiveCallbackRegistry.CallbackEntry> modCb = mod.runtime().callbackRegistry().get(recipeId, "modify_result");
        if (modCb.isPresent() && modCb.get().callable() instanceof LuaFunction fn) {
            ItemStack working = currentResult.copy();
            LuaTable gridTbl = new LuaTable();
            int gi = 1;
            for (int i = 0; i < craftSlots.getContainerSize(); i++) {
                ItemStack in = craftSlots.getItem(i);
                if (!in.isEmpty()) {
                    gridTbl.rawset(gi++, ItemBridge.wrapItemStack(in));
                }
            }
            LuaTable ctx = new LuaTable();
            ctx.rawset("result", ItemBridge.wrapItemStack(working));
            ctx.rawset("grid", gridTbl);
            ctx.rawset("player", WorldBridge.wrapPlayer(serverPlayer));
            ctx.rawset("level", WorldBridge.wrapLevel(level));
            ctx.rawset("recipe_id", LuaUtf8.toLua(recipeId));
            try {
                LuaValue ret = mod.runtime().invokeFunction(fn, ctx);
                ItemStack finalOut = !ret.isNil() ? ItemBridge.toItemStack(ret) : working;
                if (!ItemStack.matches(currentResult, finalOut)) {
                    resultSlots.setItem(0, finalOut);
                    menu.setRemoteSlot(0, finalOut);
                    serverPlayer.connection.send(new ClientboundContainerSetSlotPacket(
                            menu.containerId, menu.incrementStateId(), 0, finalOut));
                }
            } catch (Exception e) {
                mod.reportScriptError("Recipe " + recipeId + " modify_result", e);
            }
        }
    }
}
