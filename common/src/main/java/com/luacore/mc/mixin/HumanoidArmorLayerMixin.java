package com.luacore.mc.mixin;

import com.luacore.mc.client.model.BlockbenchArmorRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cross-loader client Mixin rendering 3D Blockbench armor pieces (`.bbmodel` / `.geo.json`)
 * directly on worn player/mob HumanoidModel limbs on BOTH NeoForge and Fabric!
 */
@Mixin(HumanoidArmorLayer.class)
public abstract class HumanoidArmorLayerMixin<T extends LivingEntity, M extends HumanoidModel<T>, A extends HumanoidModel<T>> {
    @Inject(method = "renderArmorPiece", at = @At("HEAD"), cancellable = true)
    private void luacore$render3dBlockbenchArmor(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            T livingEntity,
            EquipmentSlot slot,
            int packedLight,
            A model,
            CallbackInfo ci
    ) {
        com.luacore.mc.LuaCoreMod mod = com.luacore.mc.LuaCoreMod.getOrNull();
        if (mod != null && !mod.mainConfig().enableCustomArmorRendererMixin) return;
        ItemStack stack = livingEntity.getItemBySlot(slot);
        if (stack.isEmpty()) return;
        @SuppressWarnings("unchecked")
        HumanoidArmorLayer<T, M, A> self = (HumanoidArmorLayer<T, M, A>) (Object) this;
        HumanoidModel<T> parentModel = self.getParentModel();
        if (BlockbenchArmorRenderer.renderArmorPiece(livingEntity, stack, slot, parentModel, poseStack, bufferSource, packedLight)) {
            ci.cancel();
        }
    }
}
