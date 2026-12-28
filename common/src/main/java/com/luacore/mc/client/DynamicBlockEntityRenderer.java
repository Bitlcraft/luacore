package com.luacore.mc.client;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.client.model.BlockbenchMeshRenderer;
import com.luacore.mc.client.model.BlockbenchModelManager;
import com.luacore.mc.content.DynamicCarrierBlock;
import com.luacore.mc.content.LuaCoreBlockEntity;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.model.AnimationController;
import com.luacore.runtime.model.BlockbenchModel;
import com.luacore.runtime.model.MolangEngine;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cross-loader BlockEntityRenderer powering:
 *  1. 3D Blockbench animated blocks & BlockEntities (`.bbmodel`, `.geo.json`, `.animation.json`, Molang, emissive)
 *  2. Zero-Restart / Server-Synced Dynamic Carrier blocks (BakedModel rendering — ZERO fallback iron blocks!)
 */
public final class DynamicBlockEntityRenderer implements BlockEntityRenderer<LuaCoreBlockEntity> {
    private static final Map<String, ItemStack> DISPLAY_STACK_CACHE = new ConcurrentHashMap<>();

    public DynamicBlockEntityRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public boolean shouldRenderOffScreen(LuaCoreBlockEntity be) {
        if (be == null || be.isRemoved()) return false;
        Level level = be.getLevel();
        if (level == null || level.getBlockEntity(be.getBlockPos()) != be) return false;
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return false;
        return mod.contentManager().getBlockDef(be.logicalBlockId())
                .map(d -> (d.model3d() != null && !d.model3d().isBlank())
                        || (d.modelBbmodelBase64() != null && !d.modelBbmodelBase64().isBlank()))
                .orElse(false);
    }

    @Override
    public int getViewDistance() {
        return 128;
    }

    public static void clearCache() {
        DISPLAY_STACK_CACHE.clear();
        BlockbenchModelManager.clearCache();
    }

    @Override
    public void render(LuaCoreBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        if (be == null || be.isRemoved()) return;
        Level level = be.getLevel();
        if (level == null || level.getBlockEntity(be.getBlockPos()) != be) return;
        if (!(level.getBlockState(be.getBlockPos()).getBlock() instanceof DynamicCarrierBlock)) return;

        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return;

        String logicalId = be.logicalBlockId();
        if (logicalId == null || logicalId.isBlank() || "luacore:dynamic_block".equals(logicalId)) {
            return;
        }

        Optional<ContentDefinition.BlockDef> defOpt = mod.contentManager().getBlockDef(logicalId);
        int light = resolveRenderLight(be.getLevel(), be.getBlockPos(), packedLight);

        // 1. Check if this block has a 3D Blockbench model (`.bbmodel` / `.geo.json` / inline Base64)!
        if (defOpt.isPresent()) {
            ContentDefinition.BlockDef def = defOpt.get();
            boolean has3d = (def.model3d() != null && !def.model3d().isBlank())
                    || (def.modelBbmodelBase64() != null && !def.modelBbmodelBase64().isBlank());
            if (has3d) {
                Optional<BlockbenchModelManager.LoadedModel> loadedOpt = BlockbenchModelManager.getOrLoad(
                        "block:" + logicalId, def.model3d(), def.animations3d(),
                        def.textureAll(), def.emissiveTexture(), def.modelBbmodelBase64(), true);
                if (loadedOpt.isPresent()) {
                    renderBlockbenchBlock(be, def, loadedOpt.get(), partialTick, poseStack, bufferSource, light, packedOverlay);
                    return;
                }
            }
        }

        // 2. Native non-3D blocks already render via chunk-baked RenderShape.MODEL with zero BER cost.
        if (be.getBlockState().getBlock() instanceof DynamicCarrierBlock dcb && dcb.nativeLogicalId() != null) {
            return;
        }

        // 3. Dynamic Carrier non-3D block fallback -> render exact baked item/block model
        ItemStack displayStack = DISPLAY_STACK_CACHE.computeIfAbsent(logicalId,
                id -> mod.contentManager().createDynamicItemStack(id, 1));
        if (displayStack.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        BakedModel model = mc.getItemRenderer().getModel(displayStack, be.getLevel(), null, 0);
        if (model == null) return;

        RenderType rt = defOpt
                .map(d -> "translucent".equalsIgnoreCase(d.renderType()) ? RenderType.translucent() : RenderType.cutout())
                .orElse(RenderType.cutout());

        poseStack.pushPose();
        applyCardinalRotation(be, poseStack);
        mc.getBlockRenderer().getModelRenderer().renderModel(
                poseStack.last(),
                bufferSource.getBuffer(rt),
                be.getBlockState(),
                model,
                1.0f, 1.0f, 1.0f,
                light,
                packedOverlay
        );
        poseStack.popPose();
    }

    private static void renderBlockbenchBlock(
            LuaCoreBlockEntity be,
            ContentDefinition.BlockDef def,
            BlockbenchModelManager.LoadedModel loaded,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int light,
            int overlay
    ) {
        AnimationController ctrl = be.clientAnimationController();
        float dt = be.pollClientDeltaSeconds();

        String requestedAnim = be.syncedAnimationName();
        if (requestedAnim != null && !requestedAnim.isBlank() && !requestedAnim.equals(ctrl.activeClipName())) {
            ctrl.play(requestedAnim, be.syncedAnimationSpeed(), null, true, 0.15f);
        } else if (loaded.model().hasAnimations()) {
            ctrl.selectAutomaticState(loaded.model(), false, false, false, false, false, false, false, false);
        }

        List<BlockbenchModel.TimelineEvent> events = ctrl.advance(loaded.model(), dt);
        dispatchBlockTimelineEvents(be, events);

        MolangEngine.MolangContext mCtx = new MolangEngine.MolangContext();
        mCtx.lifeTime = be.getLevel() != null ? (be.getLevel().getGameTime() + partialTick) / 20.0 : 0.0;
        mCtx.animTime = ctrl.activeTimeSec();
        mCtx.animSpeed = be.syncedAnimationSpeed();
        Map<String, AnimationController.BonePose> poses = loaded.model().hasAnimations()
                ? ctrl.evaluatePose(loaded.model(), mCtx, 0f, 0f)
                : Map.of();

        int tint = def.tintColor() != 0 ? (0xFF000000 | def.tintColor()) : 0xFFFFFFFF;
        boolean translucent = "translucent".equalsIgnoreCase(def.renderType());

        poseStack.pushPose();
        poseStack.translate(0.5f, 0.0f, 0.5f);
        applyCardinalYaw(be, poseStack);
        // Java/Blockbench `[0..16]` block models have their center at `(8, y, 8)` = `(0.5, y, 0.5)`;
        // translate back by `(-0.5, 0, -0.5)` so they sit dead-center inside `[0..1, 0..1, 0..1]` and
        // rotate cleanly around block center, while Bedrock `[-8..8]` models stay centered at `(0.5, 0, 0.5)`!
        if (loaded.model().isJavaBlockSpace()) {
            poseStack.translate(-0.5f, 0.0f, -0.5f);
        }
        BlockbenchMeshRenderer.renderModel(loaded, poses, poseStack, bufferSource, light, overlay, tint, translucent);
        poseStack.popPose();
    }

    private static void dispatchBlockTimelineEvents(LuaCoreBlockEntity be, List<BlockbenchModel.TimelineEvent> events) {
        if (events.isEmpty() || be.getLevel() == null) return;
        Level level = be.getLevel();
        BlockPos pos = be.getBlockPos();
        for (BlockbenchModel.TimelineEvent ev : events) {
            if ("sound".equals(ev.kind())) {
                ResourceLocation rl = ResourceLocation.tryParse(ev.value());
                if (rl != null) {
                    SoundEvent snd = BuiltInRegistries.SOUND_EVENT.containsKey(rl)
                            ? BuiltInRegistries.SOUND_EVENT.get(rl)
                            : SoundEvent.createVariableRangeEvent(rl);
                    level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                            snd, SoundSource.BLOCKS, 0.8f, 1.0f, false);
                }
            }
        }
    }

    private static void applyCardinalRotation(LuaCoreBlockEntity be, PoseStack poseStack) {
        if (be.getBlockState().hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            Direction facing = be.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
            float yaw = 180.0f - facing.toYRot();
            if (yaw != 0f) {
                poseStack.translate(0.5f, 0.5f, 0.5f);
                poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
                poseStack.translate(-0.5f, -0.5f, -0.5f);
            }
        }
    }

    private static void applyCardinalYaw(LuaCoreBlockEntity be, PoseStack poseStack) {
        if (be.getBlockState().hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            Direction facing = be.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
            // Blockbench front is North (-Z): NORTH -> 0°, EAST -> -90°, SOUTH -> 180°, WEST -> +90°
            float yaw = 180.0f - facing.toYRot();
            if (yaw != 0f) {
                poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
            }
        }
    }

    private static int resolveRenderLight(Level level, BlockPos pos, int packedLight) {
        if (packedLight != 0 || level == null) {
            return packedLight;
        }
        int maxBlock = 0;
        int maxSky = 0;
        for (Direction dir : Direction.values()) {
            int neighbor = LevelRenderer.getLightColor(level, pos.relative(dir));
            maxBlock = Math.max(maxBlock, LightTexture.block(neighbor));
            maxSky = Math.max(maxSky, LightTexture.sky(neighbor));
        }
        return LightTexture.pack(maxBlock, maxSky);
    }
}
