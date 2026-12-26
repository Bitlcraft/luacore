package com.luacore.mc.client.model;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.model.AnimationController;
import com.luacore.runtime.model.MolangEngine;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.Optional;

/**
 * Shared 3D Blockbench wearable renderer used by BOTH NeoForge `ICurioRenderer` AND Fabric `TrinketRenderer`!
 * Attaches `.bbmodel` / `.geo.json` / `.json` accessories (amulets, wings, rings, hats, capes, belts) directly
 * onto the wearer's HumanoidModel skeleton with full Molang keyframe animations!
 */
public final class BlockbenchCurioRenderer {
    private BlockbenchCurioRenderer() {}

    public static void renderCurio(
            LivingEntity entity,
            ItemStack stack,
            EntityModel<?> contextModel,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight
    ) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || stack == null || stack.isEmpty()) return;

        String id = ItemBridge.logicalItemId(stack);
        Optional<ContentDefinition.ItemDef> defOpt = mod.contentManager().getItemDef(id);
        if (defOpt.isEmpty()) return;
        ContentDefinition.ItemDef itemDef = defOpt.get();
        ContentDefinition.CurioDef curio = itemDef.curio();
        if (curio == null || !curio.render3d()) return;

        String modelRef = (curio.model3d() != null && !curio.model3d().isBlank())
                ? curio.model3d()
                : itemDef.model3d();
        if ((modelRef == null || modelRef.isBlank())
                && (itemDef.modelBbmodelBase64() == null || itemDef.modelBbmodelBase64().isBlank())) {
            return;
        }

        Optional<BlockbenchModelManager.LoadedModel> loadedOpt = BlockbenchModelManager.getOrLoad(
                "curio:" + id, modelRef, itemDef.animations3d(), itemDef.texture(),
                itemDef.emissiveTexture(), itemDef.modelBbmodelBase64(), true);
        if (loadedOpt.isEmpty()) return;
        BlockbenchModelManager.LoadedModel loaded = loadedOpt.get();

        int tint = itemDef.tintColors().containsKey(0) ? (0xFF000000 | itemDef.tintColors().get(0)) : 0xFFFFFFFF;
        Map<String, AnimationController.BonePose> poses = Map.of();
        if (loaded.model().hasAnimations()) {
            AnimationController ctrl = new AnimationController();
            ctrl.selectAutomaticState(loaded.model(), false, entity.hurtTime > 0, false,
                    !entity.onGround() && entity.getDeltaMovement().y < -0.05,
                    entity.isSwimming(), entity.isCrouching(), entity.isSprinting(),
                    entity.walkAnimation.isMoving());
            MolangEngine.MolangContext mCtx = new MolangEngine.MolangContext();
            mCtx.lifeTime = entity.tickCount / 20.0;
            mCtx.animTime = mCtx.lifeTime;
            mCtx.isMoving = entity.walkAnimation.isMoving();
            mCtx.isSprinting = entity.isSprinting();
            mCtx.isSneaking = entity.isCrouching();
            poses = ctrl.evaluatePose(loaded.model(), mCtx, entity.walkAnimation.position(), entity.walkAnimation.speed());
        }

        poseStack.pushPose();
        if (contextModel instanceof HumanoidModel<?> hm) {
            ModelPart anchor = switch (curio.resolvedAttachBone()) {
                case "head" -> hm.head;
                case "right_arm" -> hm.rightArm;
                case "left_arm" -> hm.leftArm;
                case "right_leg" -> hm.rightLeg;
                case "left_leg" -> hm.leftLeg;
                default -> hm.body;
            };
            anchor.translateAndRotate(poseStack);
        }

        // Apply `curio.offset` in HumanoidModel limb space (`+Y` = down, `-Y` = up, `-Z` = front, `+Z` = back)
        // BEFORE converting to Blockbench Y-up model coordinates!
        float[] off = curio.offset();
        if (off[0] != 0f || off[1] != 0f || off[2] != 0f) {
            poseStack.translate(off[0], off[1], off[2]);
        }

        // Exact orthogonal Y-reflection from HumanoidModel (Y-down) into Blockbench (Y-up):
        // Preserves left/right (±X) and front/back (±Z) without triggering PoseStack.scale's fastInvCubeRoot NaN!
        poseStack.last().pose().scale(1.0f, -1.0f, 1.0f);
        poseStack.last().normal().scale(1.0f, -1.0f, 1.0f);

        float[] rot = curio.rotation();
        if (rot[0] != 0f) poseStack.mulPose(Axis.XP.rotationDegrees(rot[0]));
        if (rot[1] != 0f) poseStack.mulPose(Axis.YP.rotationDegrees(rot[1]));
        if (rot[2] != 0f) poseStack.mulPose(Axis.ZP.rotationDegrees(rot[2]));
        if (curio.scale() != 1.0f) {
            poseStack.scale(curio.scale(), curio.scale(), curio.scale());
        }

        // Auto-center `[0..16]` Java block/item `.bbmodel`s used as wearable curios (e.g. gauntlets) around `(8, 8, 8)`!
        if (loaded.model().isJavaBlockSpace()) {
            poseStack.translate(-0.5f, -0.5f, -0.5f);
        }

        BlockbenchMeshRenderer.renderModel(loaded, poses, poseStack, bufferSource,
                packedLight, OverlayTexture.NO_OVERLAY, tint, false);
        poseStack.popPose();
    }
}
