package com.luacore.mc.client.model;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.model.AnimationController;
import com.luacore.runtime.model.BlockbenchModel;
import com.luacore.runtime.model.MolangEngine;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Custom 3D Blockbench item renderer (`.bbmodel` / `.geo.json` with live Molang & keyframe animations)
 * used on NeoForge (`IClientItemExtensions.getCustomRenderer`) and Fabric (`BuiltinItemRendererRegistry`).
 */
public final class BlockbenchItemRenderer extends BlockEntityWithoutLevelRenderer {
    private static volatile BlockbenchItemRenderer instance;
    private static final Map<String, AnimationController> ITEM_CONTROLLERS = new ConcurrentHashMap<>();
    private static long lastFrameNanos = System.nanoTime();

    public BlockbenchItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    public static BlockbenchItemRenderer getInstance() {
        if (instance == null) {
            instance = new BlockbenchItemRenderer();
        }
        return instance;
    }

    public static void clearControllers() {
        ITEM_CONTROLLERS.clear();
    }

    public static boolean hasBlockbench3dModel(ItemStack stack) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || stack.isEmpty()) return false;
        String id = ItemBridge.logicalItemId(stack);
        Optional<ContentDefinition.ItemDef> defOpt = mod.contentManager().getItemDef(id);
        if (defOpt.isPresent()) {
            ContentDefinition.ItemDef def = defOpt.get();
            if (def.model3d() != null && !def.model3d().isBlank()) return true;
            if (def.modelBbmodelBase64() != null && !def.modelBbmodelBase64().isBlank()) return true;
        }
        Optional<ContentDefinition.BlockDef> bOpt = mod.contentManager().getBlockDef(id);
        if (bOpt.isPresent()) {
            ContentDefinition.BlockDef bDef = bOpt.get();
            if (bDef.model3d() != null && !bDef.model3d().isBlank()) return true;
            if (bDef.modelBbmodelBase64() != null && !bDef.modelBbmodelBase64().isBlank()) return true;
        }
        return false;
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext displayContext, PoseStack poseStack,
                             MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || stack.isEmpty()) return;

        String id = ItemBridge.logicalItemId(stack);
        String modelRef = null, animRef = null, texRef = null, emissiveRef = null, inline = null;
        int tint = 0xFFFFFFFF;
        boolean translucent = false;

        Optional<ContentDefinition.ItemDef> iDefOpt = mod.contentManager().getItemDef(id);
        if (iDefOpt.isPresent()) {
            ContentDefinition.ItemDef d = iDefOpt.get();
            modelRef = d.model3d();
            animRef = d.animations3d();
            texRef = d.texture();
            emissiveRef = d.emissiveTexture();
            inline = d.modelBbmodelBase64();
            if (d.tintColors().containsKey(0)) tint = 0xFF000000 | d.tintColors().get(0);
        } else {
            Optional<ContentDefinition.BlockDef> bDefOpt = mod.contentManager().getBlockDef(id);
            if (bDefOpt.isPresent()) {
                ContentDefinition.BlockDef b = bDefOpt.get();
                modelRef = b.model3d();
                animRef = b.animations3d();
                texRef = b.textureAll();
                emissiveRef = b.emissiveTexture();
                inline = b.modelBbmodelBase64();
                translucent = "translucent".equalsIgnoreCase(b.renderType());
            }
        }

        Optional<BlockbenchModelManager.LoadedModel> loadedOpt = BlockbenchModelManager.getOrLoad(
                "item:" + id, modelRef, animRef, texRef, emissiveRef, inline);
        if (loadedOpt.isEmpty()) return;
        BlockbenchModelManager.LoadedModel loaded = loadedOpt.get();

        long now = System.nanoTime();
        float dt = Math.min(0.1f, Math.max(0f, (now - lastFrameNanos) / 1_000_000_000f));
        lastFrameNanos = now;

        AnimationController ctrl = ITEM_CONTROLLERS.computeIfAbsent(id, k -> new AnimationController());
        if (loaded.model().hasAnimations()) {
            ctrl.selectAutomaticState(loaded.model(), false, false, false, false, false, false, false, false);
            ctrl.advance(loaded.model(), dt);
        }
        MolangEngine.MolangContext mCtx = new MolangEngine.MolangContext();
        mCtx.lifeTime = (now / 1_000_000_000.0) % 10_000.0;
        mCtx.animTime = ctrl.activeTimeSec();
        Map<String, AnimationController.BonePose> poses = loaded.model().hasAnimations()
                ? ctrl.evaluatePose(loaded.model(), mCtx, 0f, 0f)
                : Map.of();

        poseStack.pushPose();
        applyDisplayTransform(loaded.model(), displayContext, poseStack);
        BlockbenchMeshRenderer.renderModel(loaded, poses, poseStack, bufferSource, packedLight, packedOverlay, tint, translucent);
        poseStack.popPose();
    }

    private static void applyDisplayTransform(BlockbenchModel model, ItemDisplayContext ctx, PoseStack poseStack) {
        String key = switch (ctx) {
            case GUI -> "gui";
            case GROUND -> "ground";
            case FIXED -> "fixed";
            case HEAD -> "head";
            case FIRST_PERSON_LEFT_HAND -> "firstperson_lefthand";
            case FIRST_PERSON_RIGHT_HAND -> "firstperson_righthand";
            case THIRD_PERSON_LEFT_HAND -> "thirdperson_lefthand";
            case THIRD_PERSON_RIGHT_HAND -> "thirdperson_righthand";
            default -> "gui";
        };
        BlockbenchModel.DisplayTransform dt = model.displayTransforms().get(key);
        poseStack.translate(0.5f, 0.0f, 0.5f);
        if (dt != null) {
            poseStack.translate(dt.translation().x() / 16f, dt.translation().y() / 16f, dt.translation().z() / 16f);
            if (dt.rotation().y() != 0f) poseStack.mulPose(Axis.YP.rotationDegrees(dt.rotation().y()));
            if (dt.rotation().x() != 0f) poseStack.mulPose(Axis.XP.rotationDegrees(dt.rotation().x()));
            if (dt.rotation().z() != 0f) poseStack.mulPose(Axis.ZP.rotationDegrees(dt.rotation().z()));
            poseStack.scale(dt.scale().x(), dt.scale().y(), dt.scale().z());
        } else if (ctx == ItemDisplayContext.GUI) {
            poseStack.translate(0f, 0.15f, 0f);
            poseStack.mulPose(Axis.XP.rotationDegrees(25f));
            poseStack.mulPose(Axis.YP.rotationDegrees(45f));
            poseStack.scale(0.65f, 0.65f, 0.65f);
        } else if (ctx == ItemDisplayContext.GROUND) {
            poseStack.scale(0.5f, 0.5f, 0.5f);
        }
    }
}
