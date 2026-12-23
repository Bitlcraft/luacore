package com.luacore.neoforge.compat;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.client.model.BlockbenchCurioRenderer;
import com.luacore.mc.content.LuaCoreDataComponents;
import com.luacore.runtime.dsl.ContentDefinition;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.client.CuriosRendererRegistry;
import top.theillusivec4.curios.api.client.ICurioRenderer;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Optional NeoForge client-only Curios 3D Blockbench renderer registration!
 */
public final class CuriosClientCompatNeoForge {
    private static final ICurioRenderer SHARED_RENDERER = new ICurioRenderer() {
        @Override
        public <T extends LivingEntity, M extends EntityModel<T>> void render(
                ItemStack stack,
                SlotContext slotContext,
                PoseStack matrixStack,
                RenderLayerParent<T, M> renderLayerParent,
                MultiBufferSource renderTypeBuffer,
                int light,
                float limbSwing,
                float limbSwingAmount,
                float partialTicks,
                float ageInTicks,
                float netHeadYaw,
                float headPitch
        ) {
            if (!slotContext.visible()) return;
            BlockbenchCurioRenderer.renderCurio(
                    slotContext.entity(), stack, renderLayerParent.getModel(),
                    matrixStack, renderTypeBuffer, light);
        }
    };

    private CuriosClientCompatNeoForge() {}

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
            CuriosRendererRegistry.register(item, () -> SHARED_RENDERER);
        }
        LuaCoreConstants.LOG.info("[Curios] Registered 3D Blockbench ICurioRenderer for {} items/carriers.", items.size());
    }
}
