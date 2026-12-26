package com.luacore.mc.client.model;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.model.AnimationController;
import com.luacore.runtime.model.BlockbenchModel;
import com.luacore.runtime.model.MolangEngine;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;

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
                "item:" + id, modelRef, animRef, texRef, emissiveRef, inline, true);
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
        boolean leftHand = ctx == ItemDisplayContext.FIRST_PERSON_LEFT_HAND
                || ctx == ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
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
        if (dt == null && ctx == ItemDisplayContext.FIRST_PERSON_LEFT_HAND) {
            dt = model.displayTransforms().get("firstperson_righthand");
        } else if (dt == null && ctx == ItemDisplayContext.THIRD_PERSON_LEFT_HAND) {
            dt = model.displayTransforms().get("thirdperson_righthand");
        }

        // ItemRenderer translates (-0.5, -0.5, -0.5) before calling renderByItem on `builtin/entity` models.
        // Undo that shift so display transforms pivot cleanly around the true slot/hand center (0.5, 0.5, 0.5)!
        poseStack.translate(0.5f, 0.5f, 0.5f);

        BlockbenchModel.ModelBounds bounds = model.bounds();
        int sign = leftHand ? -1 : 1;

        if (dt != null) {
            // Exact Vanilla ItemTransform.apply(leftHand, poseStack) order & handedness!
            poseStack.translate(
                    sign * dt.translation().x() / 16.0f,
                    dt.translation().y() / 16.0f,
                    dt.translation().z() / 16.0f
            );
            poseStack.mulPose(new Quaternionf().rotationXYZ(
                    dt.rotation().x() * Mth.DEG_TO_RAD,
                    sign * dt.rotation().y() * Mth.DEG_TO_RAD,
                    sign * dt.rotation().z() * Mth.DEG_TO_RAD
            ));
            poseStack.scale(dt.scale().x(), dt.scale().y(), dt.scale().z());
        } else {
            // Smart Vanilla-grade auto-fit defaults for `.bbmodel` / `.geo.json` files without `display` blocks
            float maxSpan = Math.max(16.0f, bounds.maxSpan());
            switch (ctx) {
                case GUI -> {
                    float s = Math.min(0.625f, 13.5f / maxSpan);
                    poseStack.mulPose(new Quaternionf().rotationXYZ(30f * Mth.DEG_TO_RAD, 225f * Mth.DEG_TO_RAD, 0f));
                    poseStack.scale(s, s, s);
                }
                case FIRST_PERSON_RIGHT_HAND, FIRST_PERSON_LEFT_HAND -> {
                    float s = Math.min(0.45f, 12.0f / maxSpan);
                    poseStack.translate(sign * 1.13f / 16f, 3.2f / 16f, 1.13f / 16f);
                    poseStack.mulPose(new Quaternionf().rotationXYZ(0f, sign * 45f * Mth.DEG_TO_RAD, 0f));
                    poseStack.scale(s, s, s);
                }
                case THIRD_PERSON_RIGHT_HAND, THIRD_PERSON_LEFT_HAND -> {
                    float s = Math.min(0.42f, 12.0f / maxSpan);
                    poseStack.translate(0f, 2.5f / 16f, 0f);
                    poseStack.mulPose(new Quaternionf().rotationXYZ(75f * Mth.DEG_TO_RAD, sign * 45f * Mth.DEG_TO_RAD, 0f));
                    poseStack.scale(s, s, s);
                }
                case GROUND -> {
                    float s = Math.min(0.35f, 10.0f / maxSpan);
                    poseStack.translate(0f, 3.0f / 16f, 0f);
                    poseStack.scale(s, s, s);
                }
                case FIXED -> {
                    float s = Math.min(0.55f, 14.0f / maxSpan);
                    poseStack.mulPose(new Quaternionf().rotationXYZ(0f, 180f * Mth.DEG_TO_RAD, 0f));
                    poseStack.scale(s, s, s);
                }
                case HEAD -> {
                    float s = Math.min(0.85f, 16.0f / maxSpan);
                    poseStack.scale(s, s, s);
                }
                default -> {
                    float s = Math.min(0.625f, 13.5f / maxSpan);
                    poseStack.scale(s, s, s);
                }
            }
        }

        // Shift from display pivot into model local coordinates:
        // Java `[0..16]` models pivot at `(8, 8, 8)` = `(0.5, 0.5, 0.5)`;
        // Bedrock/entity models pivot around their bounding-box center `(cx, cy, cz)`.
        if (model.isJavaBlockSpace()) {
            poseStack.translate(-0.5f, -0.5f, -0.5f);
        } else if (!bounds.empty()) {
            poseStack.translate(-bounds.centerX() / 16.0f, -bounds.centerY() / 16.0f, -bounds.centerZ() / 16.0f);
        }
    }
}
