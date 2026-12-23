package com.luacore.fabric.compat;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.compat.CurioCallbackHelper;
import com.luacore.mc.content.LuaCoreDataComponents;
import com.luacore.runtime.dsl.ContentDefinition;
import dev.emi.trinkets.api.*;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Tuple;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Optional Fabric Trinkets 3.10.x integration (ONLY classloaded when `FabricLoader.getInstance().isModLoaded("trinkets")`!).
 * Mirrors CuriosCompatNeoForge 1:1 — supports both native AND zero-restart dynamic carrier trinkets!
 */
public final class TrinketsCompatFabric {
    private static final Trinket HANDLER = new LuaCoreTrinketHandler();

    private TrinketsCompatFabric() {}

    public static void initCommon(LuaCoreMod mod) {
        // 1. Register `luacore:dynamic_curio` predicate so Dynamic Carrier items work in Trinkets slots zero-restart!
        TrinketsApi.registerTrinketPredicate(LuaCoreConstants.id("dynamic_curio"), (stack, slotRef, entity) -> {
            Optional<ContentDefinition.CurioDef> def = CurioCallbackHelper.findCurioDef(stack);
            if (def.isEmpty()) return TriState.DEFAULT;
            String group = slotRef.inventory().getSlotType().getGroup();
            String slot = slotRef.inventory().getSlotType().getName();
            return def.get().matchesTrinketsSlot(group, slot) ? TriState.TRUE : TriState.FALSE;
        });

        // 2. Register Trinket handler on ALL Dynamic Item Carriers + ALL native curio/trinket items!
        Set<Item> registered = new LinkedHashSet<>(LuaCoreDataComponents.DYNAMIC_ITEM_CARRIERS.values());
        for (ContentDefinition.ItemDef itemDef : mod.contentManager().allItems()) {
            if (itemDef.curio() == null) continue;
            ResourceLocation rl = LuaCoreConstants.parseId(itemDef.id());
            if (BuiltInRegistries.ITEM.containsKey(rl)) {
                registered.add(BuiltInRegistries.ITEM.get(rl));
            }
        }
        for (Item item : registered) {
            TrinketsApi.registerTrinket(item, HANDLER);
        }
        LuaCoreConstants.LOG.info("[Trinkets] Registered LuaCore Trinkets bridge ({} items/carriers + dynamic_curio predicate).", registered.size());
    }

    public static List<ItemStack> getEquippedAccessories(LivingEntity entity, @Nullable String slotFilter) {
        if (entity == null) return List.of();
        List<ItemStack> out = new ArrayList<>();
        TrinketsApi.getTrinketComponent(entity).ifPresent(comp -> {
            String filterNorm = (slotFilter == null || slotFilter.isBlank()) ? null : slotFilter.trim().toLowerCase(Locale.ROOT);
            for (Tuple<SlotReference, ItemStack> entry : comp.getAllEquipped()) {
                ItemStack st = entry.getB();
                if (st.isEmpty()) continue;
                if (filterNorm != null) {
                    String g = entry.getA().inventory().getSlotType().getGroup().toLowerCase(Locale.ROOT);
                    String n = entry.getA().inventory().getSlotType().getName().toLowerCase(Locale.ROOT);
                    if (!filterNorm.equals(n) && !filterNorm.equals(g + "/" + n)) continue;
                }
                out.add(st);
            }
        });
        return out;
    }

    private static final class LuaCoreTrinketHandler implements Trinket {
        @Override
        public void tick(ItemStack stack, SlotReference slot, LivingEntity entity) {
            CurioCallbackHelper.dispatchTick(entity, stack, slot.getId(), slot.index());
        }

        @Override
        public void onEquip(ItemStack stack, SlotReference slot, LivingEntity entity) {
            CurioCallbackHelper.dispatchEquip(entity, stack, slot.getId(), slot.index());
        }

        @Override
        public void onUnequip(ItemStack stack, SlotReference slot, LivingEntity entity) {
            CurioCallbackHelper.dispatchUnequip(entity, stack, slot.getId(), slot.index());
        }

        @Override
        public boolean canEquip(ItemStack stack, SlotReference slot, LivingEntity entity) {
            Optional<ContentDefinition.CurioDef> defOpt = CurioCallbackHelper.findCurioDef(stack);
            if (defOpt.isEmpty()) return false;
            String g = slot.inventory().getSlotType().getGroup();
            String n = slot.inventory().getSlotType().getName();
            if (!defOpt.get().matchesTrinketsSlot(g, n)) return false;
            return CurioCallbackHelper.dispatchCanEquip(entity, stack, slot.getId(), slot.index(), true);
        }

        @Override
        public boolean canUnequip(ItemStack stack, SlotReference slot, LivingEntity entity) {
            return CurioCallbackHelper.dispatchCanUnequip(entity, stack, slot.getId(), slot.index());
        }

        @Override
        public boolean canEquipFromUse(ItemStack stack, LivingEntity entity) {
            return CurioCallbackHelper.findCurioDef(stack)
                    .map(ContentDefinition.CurioDef::equipFromUse)
                    .orElse(false);
        }

        @Override
        public Multimap<Holder<Attribute>, AttributeModifier> getModifiers(
                ItemStack stack, SlotReference slot, LivingEntity entity, ResourceLocation slotIdentifier
        ) {
            Optional<ContentDefinition.CurioDef> defOpt = CurioCallbackHelper.findCurioDef(stack);
            if (defOpt.isEmpty()) return HashMultimap.create();
            return CurioCallbackHelper.buildAttributes(defOpt.get(), slotIdentifier);
        }

        @Override
        public TrinketEnums.DropRule getDropRule(ItemStack stack, SlotReference slot, LivingEntity entity) {
            return CurioCallbackHelper.findCurioDef(stack).map(d -> switch (d.dropRule()) {
                case "keep" -> TrinketEnums.DropRule.KEEP;
                case "destroy" -> TrinketEnums.DropRule.DESTROY;
                case "always_drop" -> TrinketEnums.DropRule.DROP;
                default -> TrinketEnums.DropRule.DEFAULT;
            }).orElse(TrinketEnums.DropRule.DEFAULT);
        }
    }
}
