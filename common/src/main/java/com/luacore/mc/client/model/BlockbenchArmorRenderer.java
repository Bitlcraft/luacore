package com.luacore.mc.client.model;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.model.AnimationController;
import com.luacore.runtime.model.MolangEngine;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.Optional;

/**
 * Cross-loader 3D Blockbench Armor renderer!
 * Maps named bones in a `.bbmodel` / `.geo.json` (`head`/`armorHead`, `body`/`armorBody`,
 * `right_arm`/`armorRightArm`, `left_arm`/`armorLeftArm`, `right_leg`/`armorRightLeg`,
 * `left_leg`/`armorLeftLeg`, `right_boot`/`armorRightBoot`, `left_boot`/`armorLeftBoot`)
 * directly onto the wearer's HumanoidModel limbs!
 */
public final class BlockbenchArmorRenderer {
    private BlockbenchArmorRenderer() {}

    public static boolean renderArmorPiece(
            LivingEntity entity,
            ItemStack stack,
            EquipmentSlot slot,
            HumanoidModel<?> baseModel,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight
    ) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || stack.isEmpty()) return false;

        String id = ItemBridge.logicalItemId(stack);
        Optional<ContentDefinition.ItemDef> defOpt = mod.contentManager().getItemDef(id);
        if (defOpt.isEmpty()) return false;
        ContentDefinition.ItemDef def = defOpt.get();

        String modelRef = def.armorModel3d() != null && !def.armorModel3d().isBlank() ? def.armorModel3d() : def.model3d();
        if ((modelRef == null || modelRef.isBlank()) && (def.modelBbmodelBase64() == null || def.modelBbmodelBase64().isBlank())) {
            return false;
        }

        Optional<BlockbenchModelManager.LoadedModel> loadedOpt = BlockbenchModelManager.getOrLoad(
                "armor:" + id, modelRef, def.animations3d(), def.texture(), def.emissiveTexture(), def.modelBbmodelBase64());
        if (loadedOpt.isEmpty()) return false;
        BlockbenchModelManager.LoadedModel loaded = loadedOpt.get();

        int tint = def.tintColors().containsKey(0) ? (0xFF000000 | def.tintColors().get(0)) : 0xFFFFFFFF;
        Map<String, AnimationController.BonePose> poses = Map.of();
        if (loaded.model().hasAnimations()) {
            AnimationController ctrl = new AnimationController();
            ctrl.selectAutomaticState(loaded.model(), false, entity.hurtTime > 0, false, false, entity.isSwimming(), false, entity.isSprinting(), entity.walkAnimation.isMoving());
            MolangEngine.MolangContext mCtx = new MolangEngine.MolangContext();
            mCtx.lifeTime = entity.tickCount / 20.0;
            mCtx.animTime = mCtx.lifeTime;
            poses = ctrl.evaluatePose(loaded.model(), mCtx, entity.walkAnimation.position(), entity.walkAnimation.speed());
        }

        switch (slot) {
            case HEAD -> renderPartOnLimb(loaded, poses, baseModel.head, poseStack, bufferSource, packedLight, tint,
                    "head", "armorHead", "helmet", "root");
            case CHEST -> {
                renderPartOnLimb(loaded, poses, baseModel.body, poseStack, bufferSource, packedLight, tint,
                        "body", "armorBody", "chest", "torso", "root");
                renderPartOnLimb(loaded, poses, baseModel.rightArm, poseStack, bufferSource, packedLight, tint,
                        "right_arm", "armorRightArm");
                renderPartOnLimb(loaded, poses, baseModel.leftArm, poseStack, bufferSource, packedLight, tint,
                        "left_arm", "armorLeftArm");
            }
            case LEGS -> {
                renderPartOnLimb(loaded, poses, baseModel.body, poseStack, bufferSource, packedLight, tint,
                        "pelvis", "waist", "armorBody");
                renderPartOnLimb(loaded, poses, baseModel.rightLeg, poseStack, bufferSource, packedLight, tint,
                        "right_leg", "armorRightLeg");
                renderPartOnLimb(loaded, poses, baseModel.leftLeg, poseStack, bufferSource, packedLight, tint,
                        "left_leg", "armorLeftLeg");
            }
            case FEET -> {
                renderPartOnLimb(loaded, poses, baseModel.rightLeg, poseStack, bufferSource, packedLight, tint,
                        "right_boot", "armorRightBoot", "right_foot", "right_leg");
                renderPartOnLimb(loaded, poses, baseModel.leftLeg, poseStack, bufferSource, packedLight, tint,
                        "left_boot", "armorLeftBoot", "left_foot", "left_leg");
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private static void renderPartOnLimb(
            BlockbenchModelManager.LoadedModel loaded,
            Map<String, AnimationController.BonePose> poses,
            ModelPart limb,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int tint,
            String... boneCandidates
    ) {
        String chosen = null;
        for (String cand : boneCandidates) {
            if (hasBone(loaded.model().rootBones(), cand)) {
                chosen = cand;
                break;
            }
        }
        if (chosen == null) return;

        poseStack.pushPose();
        limb.translateAndRotate(poseStack);
        // HumanoidModel uses Y-down; flip to Blockbench Y-up around limb origin
        poseStack.mulPose(Axis.XP.rotationDegrees(180f));
        poseStack.mulPose(Axis.YP.rotationDegrees(180f));
        BlockbenchMeshRenderer.renderNamedBone(loaded, chosen, poses, poseStack, bufferSource,
                packedLight, OverlayTexture.NO_OVERLAY, tint);
        poseStack.popPose();
    }

    private static boolean hasBone(java.util.List<com.luacore.runtime.model.BlockbenchModel.Bone> bones, String target) {
        for (var b : bones) {
            if (b.name().equalsIgnoreCase(target)) return true;
            if (hasBone(b.children(), target)) return true;
        }
        return false;
    }
}
