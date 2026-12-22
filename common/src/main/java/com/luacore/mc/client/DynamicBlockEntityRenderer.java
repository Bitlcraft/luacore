package com.luacore.mc.client;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.content.DynamicCarrierBlock;
import com.luacore.mc.content.LuaCoreBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cross-loader BlockEntityRenderer for Zero-Restart / Server-Synced Dynamic Carrier blocks.
 * Renders the block's exact custom BakedModel (pixel-art, Base64 PNG, per-face textures, or custom JSON)
 * in-world using the already-baked dynamic item/block model — ZERO fallback iron blocks!
 */
public final class DynamicBlockEntityRenderer implements BlockEntityRenderer<LuaCoreBlockEntity> {
    private static final Map<String, ItemStack> DISPLAY_STACK_CACHE = new ConcurrentHashMap<>();

    public DynamicBlockEntityRenderer(BlockEntityRendererProvider.Context ctx) {}

    public static void clearCache() {
        DISPLAY_STACK_CACHE.clear();
    }

    @Override
    public void render(LuaCoreBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        if (be.getBlockState().getBlock() instanceof DynamicCarrierBlock dcb && dcb.nativeLogicalId() != null) {
            // Native blocks already render via chunk-baked RenderShape.MODEL with zero BER cost.
            return;
        }
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return;

        String logicalId = be.logicalBlockId();
        if (logicalId == null || logicalId.isBlank() || "luacore:dynamic_block".equals(logicalId)) {
            return;
        }

        ItemStack displayStack = DISPLAY_STACK_CACHE.computeIfAbsent(logicalId,
                id -> mod.contentManager().createDynamicItemStack(id, 1));
        if (displayStack.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        BakedModel model = mc.getItemRenderer().getModel(displayStack, be.getLevel(), null, 0);
        if (model == null) return;

        // Solid opaque carriers report packedLight == 0 at their own voxel; sample max neighbor light cleanly!
        int light = resolveRenderLight(be.getLevel(), be.getBlockPos(), packedLight);
        RenderType rt = mod.contentManager().getBlockDef(logicalId)
                .map(d -> "translucent".equalsIgnoreCase(d.renderType()) ? RenderType.translucent() : RenderType.cutout())
                .orElse(RenderType.cutout());

        poseStack.pushPose();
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
