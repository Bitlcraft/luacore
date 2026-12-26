package com.luacore.mc.client.entity;

import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.client.model.BlockbenchMeshRenderer;
import com.luacore.mc.client.model.BlockbenchModelManager;
import com.luacore.mc.entity.LuaCoreProjectileEntity;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.model.AnimationController;
import com.luacore.runtime.model.BlockbenchModel;
import com.luacore.runtime.model.MolangEngine;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 3D Blockbench + Item Projectile Renderer for {@link LuaCoreProjectileEntity}.
 * Aligns velocity yaw/pitch smoothly and supports animated `.bbmodel`/`.geo.json` OR custom item sprites!
 */
public final class LuaCoreProjectileRenderer extends EntityRenderer<LuaCoreProjectileEntity> {
    private static final ResourceLocation FALLBACK_TEX = ResourceLocation.withDefaultNamespace("textures/block/glowstone.png");

    public LuaCoreProjectileRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public ResourceLocation getTextureLocation(LuaCoreProjectileEntity entity) {
        return entity.entityDef()
                .map(ContentDefinition.EntityDef::texture)
                .filter(s -> s != null && !s.isBlank())
                .map(BlockbenchModelManager::normalizeTextureLoc)
                .orElse(FALLBACK_TEX);
    }

    @Override
    public void render(LuaCoreProjectileEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight) {
        Optional<ContentDefinition.EntityDef> defOpt = entity.entityDef();
        float scale = defOpt.map(ContentDefinition.EntityDef::scale).orElse(1.0f);

        poseStack.pushPose();
        // Center projectile visually inside its hitbox and point standard Blockbench `-Z` forward along velocity!
        poseStack.translate(0.0f, entity.getBbHeight() * 0.5f, 0.0f);
        float yaw = Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot());
        float pitch = Mth.lerp(partialTick, entity.xRotO, entity.getXRot());
        poseStack.mulPose(Axis.YP.rotationDegrees(yaw + 180.0f));
        poseStack.mulPose(Axis.XP.rotationDegrees(pitch));
        if (scale != 1.0f) {
            poseStack.scale(scale, scale, scale);
        }

        // 1. Blockbench 3D Model if configured
        Optional<BlockbenchModelManager.LoadedModel> loadedOpt = defOpt.flatMap(def ->
                BlockbenchModelManager.getOrLoad(
                        "projectile:" + def.id(), def.model(), def.animations(),
                        def.texture(), def.emissiveTexture(), def.modelBbmodelBase64()));
        if (loadedOpt.isPresent()) {
            BlockbenchModelManager.LoadedModel loaded = loadedOpt.get();
            AnimationController ctrl = entity.clientAnimationController();
            float dt = entity.pollClientDeltaSeconds();
            if (loaded.model().hasAnimations()) {
                ctrl.selectAutomaticState(loaded.model(), false, false, false, true, false, false, false, true);
                ctrl.advance(loaded.model(), dt);
            }
            MolangEngine.MolangContext mCtx = new MolangEngine.MolangContext();
            mCtx.lifeTime = (entity.tickCount + partialTick) / 20.0;
            mCtx.animTime = ctrl.activeTimeSec();
            Map<String, AnimationController.BonePose> poses = loaded.model().hasAnimations()
                    ? ctrl.evaluatePose(loaded.model(), mCtx, 0f, 0f)
                    : Map.of();

            BlockbenchModel.ModelBounds bounds = loaded.model().bounds();
            if (!bounds.empty()) {
                poseStack.translate(-bounds.centerX() / 16.0f, -bounds.centerY() / 16.0f, -bounds.centerZ() / 16.0f);
            }
            BlockbenchMeshRenderer.renderModel(loaded, poses, poseStack, bufferSource,
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF, false);
            poseStack.popPose();
            return;
        }

        // 2. Item sprite/model if `projectile.item_model` is set
        String itemRef = entity.projDef().itemModel();
        if (itemRef != null && !itemRef.isBlank()) {
            ItemStack st = ItemBridge.fromItemSpec(ItemSpec.parse(itemRef));
            if (!st.isEmpty()) {
                Minecraft.getInstance().getItemRenderer().renderStatic(
                        st, ItemDisplayContext.GROUND, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                        poseStack, bufferSource, entity.level(), entity.getId());
                poseStack.popPose();
                return;
            }
        }

        // 3. Clean glowing orb fallback cube
        BlockbenchModel.Cube c = new BlockbenchModel.Cube(
                "orb", new BlockbenchModel.Vec3f(-3, -3, -3), new BlockbenchModel.Vec3f(6, 6, 6),
                BlockbenchModel.Vec3f.ZERO, BlockbenchModel.Vec3f.ZERO, 0f, false, false, 0f, 0f, Map.of(), 0);
        BlockbenchModel m = new BlockbenchModel("orb", "bbmodel", 16, 16,
                List.of(new BlockbenchModel.Bone("root", null, BlockbenchModel.Vec3f.ZERO, BlockbenchModel.Vec3f.ZERO,
                        false, 0f, List.of(c), List.of())),
                List.of(), Map.of(), Map.of());
        BlockbenchMeshRenderer.renderModel(new BlockbenchModelManager.LoadedModel(m, List.of(getTextureLocation(entity)), null),
                Map.of(), poseStack, bufferSource, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF, false);
        poseStack.popPose();
    }
}
