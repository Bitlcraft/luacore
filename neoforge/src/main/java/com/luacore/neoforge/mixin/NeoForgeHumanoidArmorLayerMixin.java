package com.luacore.neoforge.mixin;

import com.luacore.mc.LuaCoreMod;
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
 * NeoForge 1.21.1 routes {@code HumanoidArmorLayer.render} through its patched 12-argument
 * {@code renderArmorPiece} overload (adding limb/head animation floats) rather than the vanilla
 * 6-argument overload. This Mixin hooks that NeoForge overload so 3D Blockbench armor renders
 * identically on NeoForge and Fabric!
 */
@Mixin(HumanoidArmorLayer.class)
public abstract class NeoForgeHumanoidArmorLayerMixin<T extends LivingEntity, M extends HumanoidModel<T>, A extends HumanoidModel<T>> {
    @Inject(
            method = "renderArmorPiece(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/EquipmentSlot;ILnet/minecraft/client/model/HumanoidModel;FFFFFF)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void luacore$render3dBlockbenchArmorNeoForge(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            T livingEntity,
            EquipmentSlot slot,
            int packedLight,
            A model,
            float limbSwing,
            float limbSwingAmount,
            float partialTick,
            float ageInTicks,
            float netHeadYaw,
            float headPitch,
            CallbackInfo ci
    ) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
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
