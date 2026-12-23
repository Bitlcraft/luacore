package com.luacore.mc.compat;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.dsl.ContentDefinition;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.ValueFactory;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.Optional;

/**
 * Shared loader-agnostic dispatcher for Curios (NeoForge) and Trinkets (Fabric) Lua callbacks & attribute modifiers.
 * Keeps zero direct Curios/Trinkets imports in `:common`.
 */
public final class CurioCallbackHelper {
    private CurioCallbackHelper() {}

    public static Optional<ContentDefinition.CurioDef> findCurioDef(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return Optional.empty();
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return Optional.empty();
        String id = ItemBridge.logicalItemId(stack);
        return mod.contentManager().getItemDef(id).map(ContentDefinition.ItemDef::curio);
    }

    public static void dispatchTick(LivingEntity entity, ItemStack stack, String slotId, int index) {
        if (entity == null || stack.isEmpty()) return;
        Optional<ContentDefinition.CurioDef> curioOpt = findCurioDef(stack);
        if (curioOpt.isEmpty()) return;
        int interval = curioOpt.get().tickInterval();
        if (interval > 1 && (entity.tickCount % interval) != 0) return;
        invokeHook(entity, stack, slotId, index, "curio_tick");
    }

    public static void dispatchEquip(LivingEntity entity, ItemStack stack, String slotId, int index) {
        invokeHook(entity, stack, slotId, index, "curio_equip");
    }

    public static void dispatchUnequip(LivingEntity entity, ItemStack stack, String slotId, int index) {
        invokeHook(entity, stack, slotId, index, "curio_unequip");
    }

    public static boolean dispatchCanEquip(LivingEntity entity, ItemStack stack, String slotId, int index, boolean defaultAllow) {
        Boolean res = invokeBoolHook(entity, stack, slotId, index, "curio_can_equip");
        return res != null ? res : defaultAllow;
    }

    public static boolean dispatchCanUnequip(LivingEntity entity, ItemStack stack, String slotId, int index) {
        Boolean res = invokeBoolHook(entity, stack, slotId, index, "curio_can_unequip");
        return res == null || res;
    }

    public static Multimap<Holder<Attribute>, AttributeModifier> buildAttributes(
            ContentDefinition.CurioDef curio,
            ResourceLocation baseModifierId
    ) {
        Multimap<Holder<Attribute>, AttributeModifier> map = HashMultimap.create();
        if (curio == null || curio.attributes().isEmpty()) return map;
        for (int i = 0; i < curio.attributes().size(); i++) {
            ContentDefinition.AttributeModDef am = curio.attributes().get(i);
            ResourceLocation attrRl = LuaCoreConstants.parseId(am.attributeId());
            var holderOpt = BuiltInRegistries.ATTRIBUTE.getHolder(attrRl);
            if (holderOpt.isEmpty()) continue;

            ResourceLocation modId = (am.modifierId() != null && !am.modifierId().isBlank())
                    ? LuaCoreConstants.parseId(am.modifierId())
                    : ResourceLocation.fromNamespaceAndPath(
                            baseModifierId.getNamespace(),
                            baseModifierId.getPath() + "_attr_" + i);
            AttributeModifier.Operation op = switch (am.operation()) {
                case "add_multiplied_base", "multiply_base" -> AttributeModifier.Operation.ADD_MULTIPLIED_BASE;
                case "add_multiplied_total", "multiply_total" -> AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
                default -> AttributeModifier.Operation.ADD_VALUE;
            };
            map.put(holderOpt.get(), new AttributeModifier(modId, am.amount(), op));
        }
        return map;
    }

    private static void invokeHook(LivingEntity entity, ItemStack stack, String slotId, int index, String hookName) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || entity == null || stack.isEmpty()) return;
        String id = ItemBridge.logicalItemId(stack);
        Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(id, hookName);
        if (cb.isPresent() && cb.get().callable() instanceof LuaFunction fn) {
            try {
                mod.runtime().invokeFunction(fn, buildContext(entity, stack, slotId, index));
            } catch (Exception e) {
                mod.reportScriptError("Curio " + id + " " + hookName, e);
            }
        }
    }

    private static Boolean invokeBoolHook(LivingEntity entity, ItemStack stack, String slotId, int index, String hookName) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || entity == null || stack.isEmpty()) return null;
        String id = ItemBridge.logicalItemId(stack);
        Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(id, hookName);
        if (cb.isPresent() && cb.get().callable() instanceof LuaFunction fn) {
            try {
                LuaValue ret = mod.runtime().invokeFunction(fn, buildContext(entity, stack, slotId, index));
                if (!ret.isNil()) return ret.toBoolean();
            } catch (Exception e) {
                mod.reportScriptError("Curio " + id + " " + hookName, e);
            }
        }
        return null;
    }

    private static LuaTable buildContext(LivingEntity entity, ItemStack stack, String slotId, int index) {
        LuaTable ctx = new LuaTable();
        ctx.rawset("entity", WorldBridge.wrapEntity(entity));
        if (entity instanceof Player p) {
            ctx.rawset("player", WorldBridge.wrapPlayer(p));
        }
        ctx.rawset("item", ItemBridge.wrapItemStack(stack));
        ctx.rawset("slot", ValueFactory.valueOf(slotId == null ? "" : slotId));
        ctx.rawset("index", ValueFactory.valueOf(index));
        ctx.rawset("level", WorldBridge.wrapLevel(entity.level()));
        ctx.rawset("is_client", ValueFactory.valueOf(entity.level().isClientSide()));
        return ctx;
    }
}
