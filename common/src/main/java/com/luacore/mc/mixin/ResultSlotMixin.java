package com.luacore.mc.mixin;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.runtime.dsl.IngredientSpec;
import com.luacore.runtime.vm.LuaUtf8;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.squiddev.cobalt.LuaTable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Cross-loader Mixin implementing LuaCore's recipe modifiers `keep = ...` and `damage = ...`
 * (e.g., keeping a hammer or damaging a saw by 1 durability instead of consuming it during crafting!).
 */
@Mixin(ResultSlot.class)
public abstract class ResultSlotMixin {
    @Shadow @Final private CraftingContainer craftSlots;

    @Inject(method = "onTake", at = @At("HEAD"))
    private void luacore$applyRecipeKeepAndDamage(Player player, ItemStack takenStack, CallbackInfo ci) {
        if (player.level().isClientSide()) return;
        ResultSlot self = (ResultSlot) (Object) this;
        if (!(self.container instanceof ResultContainer rc)) return;
        RecipeHolder<?> used = rc.getRecipeUsed();
        if (used == null) return;

        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || !mod.mainConfig().enableCraftingAndResultMixins) return;
        String recipeId = used.id().toString();

        // Cross-loader `item.crafted` event (fires identically on NeoForge AND Fabric!)
        String craftedId = ItemBridge.logicalItemId(takenStack);
        if (mod.runtime().eventBus().hasListeners("item.crafted", craftedId)) {
            LuaTable gridTbl = new LuaTable();
            int gi = 1;
            for (int i = 0; i < craftSlots.getContainerSize(); i++) {
                ItemStack in = craftSlots.getItem(i);
                if (!in.isEmpty()) {
                    gridTbl.rawset(gi++, ItemBridge.wrapItemStack(in));
                }
            }
            LuaTable payload = new LuaTable();
            payload.rawset("player", WorldBridge.wrapPlayer(player));
            payload.rawset("item", ItemBridge.wrapItemStack(takenStack));
            payload.rawset("grid", gridTbl);
            payload.rawset("recipe_id", LuaUtf8.toLua(recipeId));
            payload.rawset("level", WorldBridge.wrapLevel(player.level()));
            mod.runtime().dispatchLuaEvent("item.crafted", craftedId, false, payload);
        }

        List<String> keepSpecs = mod.recipeEngine().keepIngredientsFor(recipeId);
        List<String> damageSpecs = mod.recipeEngine().damageIngredientsFor(recipeId);

        for (int i = 0; i < craftSlots.getContainerSize(); i++) {
            ItemStack slotStack = craftSlots.getItem(i);
            if (slotStack.isEmpty()) continue;

            // Dynamic item `container_item` remainder (for zero-restart / Server Plugin Mode items)
            if (slotStack.has(com.luacore.mc.content.LuaCoreDataComponents.DYNAMIC_ID)) {
                String logical = ItemBridge.logicalItemId(slotStack);
                String containerId = mod.contentManager().getItemDef(logical)
                        .map(com.luacore.runtime.dsl.ContentDefinition.ItemDef::containerItem).orElse(null);
                if (containerId != null && !containerId.isBlank()) {
                    ItemStack rem = ItemBridge.fromItemSpec(com.luacore.runtime.dsl.ItemSpec.parse(containerId));
                    if (!rem.isEmpty() && !player.getInventory().add(rem)) {
                        player.drop(rem, false);
                    }
                }
            }

            if (keepSpecs.isEmpty() && damageSpecs.isEmpty()) continue;

            boolean keep = matchesAny(slotStack, keepSpecs);
            boolean dmg = matchesAny(slotStack, damageSpecs);
            if (keep) {
                ItemStack copy = slotStack.copyWithCount(1);
                if (!player.getInventory().add(copy)) {
                    player.drop(copy, false);
                }
            } else if (dmg) {
                ItemStack damaged = slotStack.copyWithCount(1);
                if (damaged.isDamageableItem()) {
                    damaged.setDamageValue(damaged.getDamageValue() + 1);
                    if (damaged.getDamageValue() < damaged.getMaxDamage()) {
                        if (!player.getInventory().add(damaged)) {
                            player.drop(damaged, false);
                        }
                    }
                } else {
                    if (!player.getInventory().add(damaged)) {
                        player.drop(damaged, false);
                    }
                }
            }
        }
    }

    private static boolean matchesAny(ItemStack stack, List<String> specs) {
        for (String spec : specs) {
            if (ItemBridge.matchesIngredient(IngredientSpec.parse(spec), stack)) return true;
        }
        return false;
    }
}
