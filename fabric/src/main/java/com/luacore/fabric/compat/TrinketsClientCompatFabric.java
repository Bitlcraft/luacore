package com.luacore.fabric.compat;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.client.model.BlockbenchCurioRenderer;
import com.luacore.mc.content.LuaCoreDataComponents;
import com.luacore.runtime.dsl.ContentDefinition;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.emi.trinkets.api.SlotReference;
import dev.emi.trinkets.api.client.TrinketRenderer;
import dev.emi.trinkets.api.client.TrinketRendererRegistry;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Optional Fabric client-only Trinkets 3D Blockbench renderer registration!
 */
public final class TrinketsClientCompatFabric {
    private static final TrinketRenderer SHARED_RENDERER = (ItemStack stack, SlotReference slotRef,
                                                            EntityModel<? extends LivingEntity> contextModel,
                                                            PoseStack matrices, MultiBufferSource vertexConsumers,
                                                            int light, LivingEntity entity, float limbAngle,
                                                            float limbDistance, float tickDelta, float animationProgress,
                                                            float headYaw, float headPitch) ->
            BlockbenchCurioRenderer.renderCurio(entity, stack, contextModel, matrices, vertexConsumers, light);

    private TrinketsClientCompatFabric() {}

    public static void initClient(LuaCoreMod mod) {
        Set<Item> items = new LinkedHashSet<>(LuaCoreDataComponents.DYNAMIC_ITEM_CARRIERS.values());
        for (ContentDefinition.ItemDef def : mod.contentManager().allItems()) {
            if (def.curio() == null) continue;
            ResourceLocation rl = LuaCoreConstants.parseId(def.id());
            if (BuiltInRegistries.ITEM.containsKey(rl)) {
                items.add(BuiltInRegistries.ITEM.get(rl));
            }
        }
        for (Item item : items) {
            TrinketRendererRegistry.registerRenderer(item, SHARED_RENDERER);
        }
        LuaCoreConstants.LOG.info("[Trinkets] Registered 3D Blockbench TrinketRenderer for {} items/carriers.", items.size());
    }
}
