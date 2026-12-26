package com.luacore.mc.client.model;

import com.luacore.runtime.model.AnimationController;
import com.luacore.runtime.model.BlockbenchModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * Direct zero-dependency Minecraft 1.21.1 skeletal mesh renderer for any {@link BlockbenchModel}
 * (`.bbmodel`, Bedrock `.geo.json`, or Java `.json`) with animated bone poses, box-UV & per-face UV,
 * proper normals, hurt/overlay tinting, and optional full-bright emissive pass.
 *
 * Powers Entities, Projectiles, Animated BlockEntities, 3D Items, and 3D Armor uniformly!
 */
public final class BlockbenchMeshRenderer {
    private static final float PX = 1.0f / 16.0f;

    private BlockbenchMeshRenderer() {}

    public static void renderModel(
            BlockbenchModelManager.LoadedModel loaded,
            @Nullable Map<String, AnimationController.BonePose> poses,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay,
            int tintArgb,
            boolean translucent
    ) {
        BlockbenchModel model = loaded.model();
        List<ResourceLocation> textures = loaded.resolvedTextures();
        if (textures.isEmpty()) return;

        float a = ((tintArgb >>> 24) & 0xFF) / 255.0f;
        if (a <= 0f) a = 1.0f;
        float r = ((tintArgb >>> 16) & 0xFF) / 255.0f;
        float g = ((tintArgb >>> 8) & 0xFF) / 255.0f;
        float b = (tintArgb & 0xFF) / 255.0f;

        if (textures.size() == 1) {
            RenderType rt = translucent
                    ? RenderType.entityTranslucent(textures.get(0))
                    : RenderType.entityCutoutNoCull(textures.get(0));
            VertexConsumer consumer = bufferSource.getBuffer(rt);
            renderBoneList(model, model.rootBones(), poses, poseStack, consumer, -1, 1,
                    packedLight, packedOverlay, r, g, b, a);
        } else {
            // Render one dedicated pass per unique texture index!
            // CRITICAL for Vanilla MC 1.21.1 & Sodium 0.8.x: non-fixed RenderTypes share a single
            // ByteBufferBuilder in MultiBufferSource.BufferSource, so calling getBuffer(texB) ends
            // texA's BufferBuilder. Rendering per-texture passes guarantees NEVER interleaving
            // VertexConsumers and achieves optimal 1 draw call per texture!
            boolean[] usedTextures = new boolean[textures.size()];
            collectUsedTextures(model.rootBones(), usedTextures);
            for (int texIdx = 0; texIdx < textures.size(); texIdx++) {
                if (!usedTextures[texIdx]) continue;
                ResourceLocation tex = textures.get(texIdx);
                RenderType rt = translucent
                        ? RenderType.entityTranslucent(tex)
                        : RenderType.entityCutoutNoCull(tex);
                VertexConsumer consumer = bufferSource.getBuffer(rt);
                renderBoneList(model, model.rootBones(), poses, poseStack, consumer, texIdx, textures.size(),
                        packedLight, packedOverlay, r, g, b, a);
            }
        }

        // Optional emissive glow pass (eyes, lava cores, runes)
        if (loaded.emissiveTexture() != null) {
            VertexConsumer emissive = bufferSource.getBuffer(RenderType.eyes(loaded.emissiveTexture()));
            renderBoneList(model, model.rootBones(), poses, poseStack, emissive, -1, 1,
                    LightTexture.FULL_BRIGHT, packedOverlay, 1f, 1f, 1f, 1f);
        }
    }

    /**
     * Renders only a named subset of top-level bones (used for 3D Blockbench Armor pieces attached to player limbs).
     */
    public static void renderNamedBone(
            BlockbenchModelManager.LoadedModel loaded,
            String targetBoneName,
            @Nullable Map<String, AnimationController.BonePose> poses,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay,
            int tintArgb
    ) {
        BlockbenchModel model = loaded.model();
        List<ResourceLocation> textures = loaded.resolvedTextures();
        if (textures.isEmpty()) return;

        BlockbenchModel.Bone found = findBoneRecursive(model.rootBones(), targetBoneName);
        if (found == null) return;

        float a = ((tintArgb >>> 24) & 0xFF) / 255.0f;
        if (a <= 0f) a = 1.0f;
        float r = ((tintArgb >>> 16) & 0xFF) / 255.0f;
        float g = ((tintArgb >>> 8) & 0xFF) / 255.0f;
        float b = (tintArgb & 0xFF) / 255.0f;

        if (textures.size() == 1) {
            VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(textures.get(0)));
            renderBone(model, found, poses, poseStack, consumer, -1, 1, packedLight, packedOverlay, r, g, b, a);
        } else {
            boolean[] usedTextures = new boolean[textures.size()];
            collectUsedTexturesBone(found, usedTextures);
            for (int texIdx = 0; texIdx < textures.size(); texIdx++) {
                if (!usedTextures[texIdx]) continue;
                VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(textures.get(texIdx)));
                renderBone(model, found, poses, poseStack, consumer, texIdx, textures.size(),
                        packedLight, packedOverlay, r, g, b, a);
            }
        }
    }

    private static void collectUsedTextures(List<BlockbenchModel.Bone> bones, boolean[] used) {
        for (BlockbenchModel.Bone b : bones) {
            collectUsedTexturesBone(b, used);
        }
    }

    private static void collectUsedTexturesBone(BlockbenchModel.Bone bone, boolean[] used) {
        int count = used.length;
        for (BlockbenchModel.Cube cube : bone.cubes()) {
            int baseIdx = cube.textureIndex();
            if (cube.perFaceUv()) {
                for (BlockbenchModel.FaceUv fuv : cube.faces().values()) {
                    int idx = fuv.textureIndex() >= 0 ? fuv.textureIndex() : baseIdx;
                    used[(idx >= 0 && idx < count) ? idx : 0] = true;
                }
            } else {
                used[(baseIdx >= 0 && baseIdx < count) ? baseIdx : 0] = true;
            }
        }
        collectUsedTextures(bone.children(), used);
    }

    @Nullable
    private static BlockbenchModel.Bone findBoneRecursive(List<BlockbenchModel.Bone> list, String target) {
        for (BlockbenchModel.Bone b : list) {
            if (b.name().equalsIgnoreCase(target)) return b;
            BlockbenchModel.Bone sub = findBoneRecursive(b.children(), target);
            if (sub != null) return sub;
        }
        return null;
    }

    private static void renderBoneList(
            BlockbenchModel model,
            List<BlockbenchModel.Bone> bones,
            @Nullable Map<String, AnimationController.BonePose> poses,
            PoseStack poseStack,
            VertexConsumer consumer,
            int filterTexIdx,
            int texCount,
            int light,
            int overlay,
            float r, float g, float b, float a
    ) {
        for (BlockbenchModel.Bone bone : bones) {
            renderBone(model, bone, poses, poseStack, consumer, filterTexIdx, texCount, light, overlay, r, g, b, a);
        }
    }

    private static void renderBone(
            BlockbenchModel model,
            BlockbenchModel.Bone bone,
            @Nullable Map<String, AnimationController.BonePose> poses,
            PoseStack poseStack,
            VertexConsumer consumer,
            int filterTexIdx,
            int texCount,
            int light,
            int overlay,
            float r, float g, float b, float a
    ) {
        poseStack.pushPose();

        AnimationController.BonePose anim = poses != null
                ? poses.getOrDefault(bone.name(), AnimationController.BonePose.IDENTITY)
                : AnimationController.BonePose.IDENTITY;

        float px = bone.pivot().x() * PX;
        float py = bone.pivot().y() * PX;
        float pz = bone.pivot().z() * PX;

        poseStack.translate(px + anim.position().x() * PX, py + anim.position().y() * PX, pz + anim.position().z() * PX);

        float rx = bone.rotationDeg().x() + anim.rotationDeg().x();
        float ry = bone.rotationDeg().y() + anim.rotationDeg().y();
        float rz = bone.rotationDeg().z() + anim.rotationDeg().z();
        if (rz != 0f) poseStack.mulPose(Axis.ZP.rotationDegrees(rz));
        if (ry != 0f) poseStack.mulPose(Axis.YP.rotationDegrees(ry));
        if (rx != 0f) poseStack.mulPose(Axis.XP.rotationDegrees(rx));

        if (anim.scale().x() != 1f || anim.scale().y() != 1f || anim.scale().z() != 1f) {
            poseStack.scale(anim.scale().x(), anim.scale().y(), anim.scale().z());
        }
        poseStack.translate(-px, -py, -pz);

        for (BlockbenchModel.Cube cube : bone.cubes()) {
            renderCube(model, cube, poseStack, consumer, filterTexIdx, texCount, light, overlay, r, g, b, a);
        }

        renderBoneList(model, bone.children(), poses, poseStack, consumer, filterTexIdx, texCount, light, overlay, r, g, b, a);
        poseStack.popPose();
    }

    private static void renderCube(
            BlockbenchModel model,
            BlockbenchModel.Cube cube,
            PoseStack poseStack,
            VertexConsumer consumer,
            int filterTexIdx,
            int texCount,
            int light,
            int overlay,
            float r, float g, float b, float a
    ) {
        boolean hasRot = cube.rotationDeg().x() != 0f || cube.rotationDeg().y() != 0f || cube.rotationDeg().z() != 0f;
        if (hasRot) {
            poseStack.pushPose();
            float cpx = cube.pivot().x() * PX;
            float cpy = cube.pivot().y() * PX;
            float cpz = cube.pivot().z() * PX;
            poseStack.translate(cpx, cpy, cpz);
            if (cube.rotationDeg().z() != 0f) poseStack.mulPose(Axis.ZP.rotationDegrees(cube.rotationDeg().z()));
            if (cube.rotationDeg().y() != 0f) poseStack.mulPose(Axis.YP.rotationDegrees(cube.rotationDeg().y()));
            if (cube.rotationDeg().x() != 0f) poseStack.mulPose(Axis.XP.rotationDegrees(cube.rotationDeg().x()));
            poseStack.translate(-cpx, -cpy, -cpz);
        }

        float inf = cube.inflate();
        float x0 = (cube.origin().x() - inf) * PX;
        float y0 = (cube.origin().y() - inf) * PX;
        float z0 = (cube.origin().z() - inf) * PX;
        float x1 = (cube.origin().x() + cube.size().x() + inf) * PX;
        float y1 = (cube.origin().y() + cube.size().y() + inf) * PX;
        float z1 = (cube.origin().z() + cube.size().z() + inf) * PX;

        float tw = model.textureWidth();
        float th = model.textureHeight();
        float w = cube.size().x();
        float h = cube.size().y();
        float d = cube.size().z();
        float u = cube.boxU();
        float v = cube.boxV();
        boolean m = cube.mirror();

        PoseStack.Pose pose = poseStack.last();

        // North (-Z)
        emitFace(pose, consumer, filterTexIdx, texCount, cube, "north",
                x1, y1, z0, x0, y1, z0, x0, y0, z0, x1, y0, z0,
                0, 0, -1,
                m ? u + d + w : u + d, v + d, m ? u + d : u + d + w, v + d + h,
                tw, th, light, overlay, r, g, b, a);

        // South (+Z)
        emitFace(pose, consumer, filterTexIdx, texCount, cube, "south",
                x0, y1, z1, x1, y1, z1, x1, y0, z1, x0, y0, z1,
                0, 0, 1,
                m ? u + 2 * d + 2 * w : u + 2 * d + w, v + d, m ? u + 2 * d + w : u + 2 * d + 2 * w, v + d + h,
                tw, th, light, overlay, r, g, b, a);

        // West (-X)
        emitFace(pose, consumer, filterTexIdx, texCount, cube, "west",
                x0, y1, z0, x0, y1, z1, x0, y0, z1, x0, y0, z0,
                -1, 0, 0,
                m ? u + d + w + d : u, v + d, m ? u + d + w : u + d, v + d + h,
                tw, th, light, overlay, r, g, b, a);

        // East (+X)
        emitFace(pose, consumer, filterTexIdx, texCount, cube, "east",
                x1, y1, z1, x1, y1, z0, x1, y0, z0, x1, y0, z1,
                1, 0, 0,
                m ? u + d : u + d + w, v + d, m ? u : u + 2 * d + w, v + d + h,
                tw, th, light, overlay, r, g, b, a);

        // Up (+Y)
        emitFace(pose, consumer, filterTexIdx, texCount, cube, "up",
                x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1,
                0, 1, 0,
                m ? u + d + w : u + d, v, m ? u + d : u + d + w, v + d,
                tw, th, light, overlay, r, g, b, a);

        // Down (-Y)
        emitFace(pose, consumer, filterTexIdx, texCount, cube, "down",
                x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0,
                0, -1, 0,
                m ? u + d + 2 * w : u + d + w, v, m ? u + d + w : u + d + 2 * w, v + d,
                tw, th, light, overlay, r, g, b, a);

        if (hasRot) {
            poseStack.popPose();
        }
    }

    private static void emitFace(
            PoseStack.Pose pose,
            VertexConsumer consumer,
            int filterTexIdx,
            int texCount,
            BlockbenchModel.Cube cube,
            String faceName,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float nx, float ny, float nz,
            float defU0, float defV0, float defU1, float defV1,
            float tw, float th,
            int light, int overlay,
            float r, float g, float b, float a
    ) {
        float u0, v0, u1, v1;
        int rot = 0;
        int texIdx = cube.textureIndex();
        if (cube.perFaceUv()) {
            BlockbenchModel.FaceUv fuv = cube.faces().get(faceName);
            if (fuv == null) return;
            u0 = fuv.u0() / tw;
            v0 = fuv.v0() / th;
            u1 = fuv.u1() / tw;
            v1 = fuv.v1() / th;
            rot = fuv.rotationDeg();
            if (fuv.textureIndex() >= 0) {
                texIdx = fuv.textureIndex();
            }
        } else {
            u0 = defU0 / tw;
            v0 = defV0 / th;
            u1 = defU1 / tw;
            v1 = defV1 / th;
        }
        int clampedIdx = (texIdx >= 0 && texIdx < texCount) ? texIdx : 0;
        if (filterTexIdx >= 0 && clampedIdx != filterTexIdx) {
            return;
        }

        float[] us = new float[]{u0, u1, u1, u0};
        float[] vs = new float[]{v0, v0, v1, v1};
        int shift = ((rot / 90) % 4 + 4) % 4;

        putVertex(pose, consumer, x0, y0, z0, us[shift], vs[shift], nx, ny, nz, light, overlay, r, g, b, a);
        putVertex(pose, consumer, x1, y1, z1, us[(shift + 1) & 3], vs[(shift + 1) & 3], nx, ny, nz, light, overlay, r, g, b, a);
        putVertex(pose, consumer, x2, y2, z2, us[(shift + 2) & 3], vs[(shift + 2) & 3], nx, ny, nz, light, overlay, r, g, b, a);
        putVertex(pose, consumer, x3, y3, z3, us[(shift + 3) & 3], vs[(shift + 3) & 3], nx, ny, nz, light, overlay, r, g, b, a);
    }

    private static void putVertex(
            PoseStack.Pose pose,
            VertexConsumer consumer,
            float x, float y, float z,
            float u, float v,
            float nx, float ny, float nz,
            int light, int overlay,
            float r, float g, float b, float a
    ) {
        consumer.addVertex(pose, x, y, z)
                .setColor(r, g, b, a)
                .setUv(u, v)
                .setOverlay(overlay)
                .setLight(light)
                .setNormal(pose, nx, ny, nz);
    }
}
