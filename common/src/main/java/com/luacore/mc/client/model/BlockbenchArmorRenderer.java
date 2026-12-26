package com.luacore.mc.client.model;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.model.AnimationController;
import com.luacore.runtime.model.BlockbenchModel;
import com.luacore.runtime.model.MolangEngine;
import com.mojang.blaze3d.vertex.PoseStack;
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

    /**
     * Returns true when a worn HEAD item is a LuaCore helmet (or uses a 3D Blockbench armor model),
     * preventing Vanilla's {@code CustomHeadLayer} from rendering a duplicate floating 2D sprite above the head
     * because {@code DynamicCarrierItem} implements {@code Equipable} rather than extending {@code ArmorItem}.
     */
    public static boolean shouldSuppressCustomHead(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return false;
        Optional<ContentDefinition.ItemDef> defOpt = mod.contentManager().getItemDef(ItemBridge.logicalItemId(stack));
        if (defOpt.isEmpty()) return false;
        ContentDefinition.ItemDef def = defOpt.get();
        if ("helmet".equalsIgnoreCase(def.itemType())) return true;
        return def.armorModel3d() != null && !def.armorModel3d().isBlank();
    }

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
                "armor:" + id, modelRef, def.animations3d(), def.texture(), def.emissiveTexture(), def.modelBbmodelBase64(), true);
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
                    LimbKind.HEAD, "head", "armorHead", "helmet", "root");
            case CHEST -> {
                renderPartOnLimb(loaded, poses, baseModel.body, poseStack, bufferSource, packedLight, tint,
                        LimbKind.TORSO, "body", "armorBody", "chest", "torso", "root");
                renderPartOnLimb(loaded, poses, baseModel.rightArm, poseStack, bufferSource, packedLight, tint,
                        LimbKind.LIMB, "right_arm", "armorRightArm");
                renderPartOnLimb(loaded, poses, baseModel.leftArm, poseStack, bufferSource, packedLight, tint,
                        LimbKind.LIMB, "left_arm", "armorLeftArm");
            }
            case LEGS -> {
                renderPartOnLimb(loaded, poses, baseModel.body, poseStack, bufferSource, packedLight, tint,
                        LimbKind.WAIST, "pelvis", "waist", "armorBody");
                renderPartOnLimb(loaded, poses, baseModel.rightLeg, poseStack, bufferSource, packedLight, tint,
                        LimbKind.LIMB, "right_leg", "armorRightLeg");
                renderPartOnLimb(loaded, poses, baseModel.leftLeg, poseStack, bufferSource, packedLight, tint,
                        LimbKind.LIMB, "left_leg", "armorLeftLeg");
            }
            case FEET -> {
                renderPartOnLimb(loaded, poses, baseModel.rightLeg, poseStack, bufferSource, packedLight, tint,
                        LimbKind.LIMB, "right_boot", "armorRightBoot", "right_foot", "right_leg");
                renderPartOnLimb(loaded, poses, baseModel.leftLeg, poseStack, bufferSource, packedLight, tint,
                        LimbKind.LIMB, "left_boot", "armorLeftBoot", "left_foot", "left_leg");
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private enum LimbKind { HEAD, TORSO, WAIST, LIMB }

    private static void renderPartOnLimb(
            BlockbenchModelManager.LoadedModel loaded,
            Map<String, AnimationController.BonePose> poses,
            ModelPart limb,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int tint,
            LimbKind kind,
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

        BlockbenchModel.ModelBounds bb = loaded.model().boneBounds(chosen);

        poseStack.pushPose();
        limb.translateAndRotate(poseStack);

        // `baseModel.body` pivots at shoulders (Y=0) and torso extends +12px downward to waist (+0.75 blocks).
        // Pelvis/waist armor bones authored around Y=0 must drop 12px to sit on the hips instead of the neck!
        if (kind == LimbKind.WAIST && !bb.empty() && bb.centerY() > -4.0f) {
            poseStack.translate(0.0f, 12.0f / 16.0f, 0.0f);
        }

        // Exact orthogonal Y-reflection from HumanoidModel (Y-down) into Blockbench (Y-up):
        // Preserves outer left/right arm pauldrons/spikes (±X) and front/back (±Z) without normal NaN!
        poseStack.last().pose().scale(1.0f, -1.0f, 1.0f);
        poseStack.last().normal().scale(1.0f, -1.0f, 1.0f);

        // Chestplate `body` bones authored in Y-up `[0..+12]` (waist=0, shoulders=12) instead of `[-12..0]`
        // automatically shift down 12px so they wrap the torso instead of floating over the head!
        if (kind == LimbKind.TORSO && !bb.empty() && bb.minY() >= -1.0f && bb.maxY() > 4.0f) {
            poseStack.translate(0.0f, -12.0f / 16.0f, 0.0f);
        }

        if (loaded.model().isJavaBlockSpace()) {
            poseStack.translate(-0.5f, 0.0f, -0.5f);
        }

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
