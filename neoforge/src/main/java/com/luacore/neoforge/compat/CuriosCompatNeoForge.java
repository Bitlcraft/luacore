package com.luacore.neoforge.compat;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.compat.CurioCallbackHelper;
import com.luacore.mc.content.LuaCoreDataComponents;
import com.luacore.runtime.dsl.ContentDefinition;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import org.jetbrains.annotations.Nullable;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.SlotResult;
import top.theillusivec4.curios.api.type.capability.ICurio;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

import java.util.*;

/**
 * Optional NeoForge Curios API 9.x integration (ONLY classloaded when `ModList.get().isLoaded("curios")`!).
 * Supports BOTH native LuaCore curio items AND zero-restart / Server Plugin Mode dynamic carrier curios!
 */
public final class CuriosCompatNeoForge {
    private static final ICurioItem HANDLER = new LuaCoreCurioHandler();

    private CuriosCompatNeoForge() {}

    public static void initCommon(LuaCoreMod mod) {
        // 1. Register `luacore:dynamic_curio` predicate so Dynamic Carrier items work in Curios slots zero-restart!
        CuriosApi.registerCurioPredicate(LuaCoreConstants.id("dynamic_curio"), result -> {
            Optional<ContentDefinition.CurioDef> def = CurioCallbackHelper.findCurioDef(result.stack());
            return def.isPresent() && def.get().matchesCuriosSlot(result.slotContext().identifier());
        });

        // 2. Register ICurioItem on ALL Dynamic Item Carriers + ALL native curio items!
        Set<Item> registered = new LinkedHashSet<>(LuaCoreDataComponents.DYNAMIC_ITEM_CARRIERS.values());
        for (ContentDefinition.ItemDef itemDef : mod.contentManager().allItems()) {
            if (itemDef.curio() == null) continue;
            ResourceLocation rl = LuaCoreConstants.parseId(itemDef.id());
            if (BuiltInRegistries.ITEM.containsKey(rl)) {
                registered.add(BuiltInRegistries.ITEM.get(rl));
            }
        }
        for (Item item : registered) {
            CuriosApi.registerCurio(item, HANDLER);
        }
        LuaCoreConstants.LOG.info("[Curios] Registered LuaCore Curios API bridge ({} items/carriers + dynamic_curio predicate).", registered.size());
    }

    public static List<ItemStack> getEquippedAccessories(LivingEntity entity, @Nullable String slotFilter) {
        if (entity == null) return List.of();
        List<ItemStack> out = new ArrayList<>();
        CuriosApi.getCuriosInventory(entity).ifPresent(inv -> {
            List<SlotResult> results = (slotFilter != null && !slotFilter.isBlank())
                    ? inv.findCurios(slotFilter.trim().toLowerCase(Locale.ROOT))
                    : inv.findCurios(st -> !st.isEmpty());
            for (SlotResult sr : results) {
                if (!sr.stack().isEmpty()) {
                    out.add(sr.stack());
                }
            }
        });
        return out;
    }

    private static final class LuaCoreCurioHandler implements ICurioItem {
        @Override
        public boolean hasCurioCapability(ItemStack stack) {
            return CurioCallbackHelper.findCurioDef(stack).isPresent();
        }

        @Override
        public void curioTick(SlotContext slotContext, ItemStack stack) {
            CurioCallbackHelper.dispatchTick(slotContext.entity(), stack, slotContext.identifier(), slotContext.index());
        }

        @Override
        public void onEquip(SlotContext slotContext, ItemStack prevStack, ItemStack stack) {
            CurioCallbackHelper.dispatchEquip(slotContext.entity(), stack, slotContext.identifier(), slotContext.index());
        }

        @Override
        public void onUnequip(SlotContext slotContext, ItemStack newStack, ItemStack stack) {
            CurioCallbackHelper.dispatchUnequip(slotContext.entity(), stack, slotContext.identifier(), slotContext.index());
        }

        @Override
        public boolean canEquip(SlotContext slotContext, ItemStack stack) {
            Optional<ContentDefinition.CurioDef> defOpt = CurioCallbackHelper.findCurioDef(stack);
            if (defOpt.isEmpty() || !defOpt.get().matchesCuriosSlot(slotContext.identifier())) {
                return false;
            }
            return CurioCallbackHelper.dispatchCanEquip(slotContext.entity(), stack, slotContext.identifier(), slotContext.index(), true);
        }

        @Override
        public boolean canUnequip(SlotContext slotContext, ItemStack stack) {
            return CurioCallbackHelper.dispatchCanUnequip(slotContext.entity(), stack, slotContext.identifier(), slotContext.index());
        }

        @Override
        public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
            return CurioCallbackHelper.findCurioDef(stack)
                    .map(d -> d.equipFromUse() && d.matchesCuriosSlot(slotContext.identifier()))
                    .orElse(false);
        }

        @Override
        public Multimap<Holder<Attribute>, AttributeModifier> getAttributeModifiers(
                SlotContext slotContext, ResourceLocation id, ItemStack stack
        ) {
            Optional<ContentDefinition.CurioDef> defOpt = CurioCallbackHelper.findCurioDef(stack);
            if (defOpt.isEmpty()) return HashMultimap.create();
            ContentDefinition.CurioDef def = defOpt.get();
            Multimap<Holder<Attribute>, AttributeModifier> map = CurioCallbackHelper.buildAttributes(def, id);
            for (Map.Entry<String, Integer> extra : def.extraSlots().entrySet()) {
                CuriosApi.addSlotModifier(map, extra.getKey(),
                        ResourceLocation.fromNamespaceAndPath(id.getNamespace(), id.getPath() + "_slot_" + extra.getKey()),
                        extra.getValue(), AttributeModifier.Operation.ADD_VALUE);
            }
            return map;
        }

        @Override
        public ICurio.DropRule getDropRule(SlotContext slotContext, DamageSource source, boolean recentlyHit, ItemStack stack) {
            return CurioCallbackHelper.findCurioDef(stack).map(d -> switch (d.dropRule()) {
                case "keep" -> ICurio.DropRule.ALWAYS_KEEP;
                case "destroy" -> ICurio.DropRule.DESTROY;
                case "always_drop" -> ICurio.DropRule.ALWAYS_DROP;
                default -> ICurio.DropRule.DEFAULT;
            }).orElse(ICurio.DropRule.DEFAULT);
        }

        @Override
        public int getFortuneLevel(SlotContext slotContext, LootContext lootContext, ItemStack stack) {
            return CurioCallbackHelper.findCurioDef(stack).map(ContentDefinition.CurioDef::fortuneBonus).orElse(0);
        }

        @Override
        public int getLootingLevel(SlotContext slotContext, LootContext lootContext, ItemStack stack) {
            return CurioCallbackHelper.findCurioDef(stack).map(ContentDefinition.CurioDef::lootingBonus).orElse(0);
        }

        @Override
        public boolean makesPiglinsNeutral(SlotContext slotContext, ItemStack stack) {
            return CurioCallbackHelper.findCurioDef(stack).map(ContentDefinition.CurioDef::makesPiglinsNeutral).orElse(false);
        }

        @Override
        public boolean canWalkOnPowderedSnow(SlotContext slotContext, ItemStack stack) {
            return CurioCallbackHelper.findCurioDef(stack).map(ContentDefinition.CurioDef::walkOnPowderedSnow).orElse(false);
        }

        @Override
        public boolean isEnderMask(SlotContext slotContext, EnderMan enderMan, ItemStack stack) {
            return CurioCallbackHelper.findCurioDef(stack).map(ContentDefinition.CurioDef::enderMask).orElse(false);
        }
    }
}
