package com.luacore.mc.bridge;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.content.ContentManager;
import com.luacore.mc.content.LuaCoreDataComponents;
import com.luacore.runtime.dsl.IngredientSpec;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.vm.LuaUtf8;
import com.luacore.runtime.vm.LuaValueCodec;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPredicate;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.trading.ItemCost;
import org.squiddev.cobalt.*;
import org.squiddev.cobalt.function.LibFunction;

import java.util.*;

/**
 * Zero-wrapper ItemStack & Ingredient bridge.
 * Transparently resolves BOTH native Minecraft items AND LuaCore Dynamic Carrier items!
 */
public final class ItemBridge {
    private static volatile ContentManager contentManager;

    private ItemBridge() {}

    public static void bindContentManager(ContentManager manager) {
        contentManager = manager;
    }

    /**
     * Resolves any Lua string ("3x minecraft:stick"), table ({ id = "...", count = 3 }),
     * or ItemStack userdata into a real MC 1.21.1 ItemStack.
     */
    public static ItemStack toItemStack(LuaValue value) throws LuaError {
        if (value == null || value.isNil()) {
            return ItemStack.EMPTY;
        }
        if (value instanceof LuaUserdata ud && ud.toUserdata() instanceof ItemStack stack) {
            return stack.copy();
        }
        if (value.isString()) {
            return fromItemSpec(ItemSpec.parse(LuaUtf8.toJava(value)));
        }
        if (value instanceof LuaTable tbl) {
            String rawId = LuaValueCodec.optString(tbl, "id", LuaValueCodec.optString(tbl, "item", "minecraft:air"));
            ItemSpec spec = ItemSpec.parse(rawId);
            int count = LuaValueCodec.optInt(tbl, "count", spec.count());
            ItemStack stack = fromItemSpec(spec.withCount(count));

            LuaValue name = tbl.rawget("name");
            if (!name.isNil()) {
                stack.set(DataComponents.CUSTOM_NAME, TextBridge.fromLua(name));
            }
            LuaValue lore = tbl.rawget("lore");
            if (!lore.isNil()) {
                List<Component> lines = new ArrayList<>();
                if (lore instanceof LuaTable lTbl) {
                    for (int i = 1; i <= lTbl.length(); i++) {
                        lines.add(TextBridge.fromLua(lTbl.rawget(i)));
                    }
                } else {
                    lines.add(TextBridge.fromLua(lore));
                }
                stack.set(DataComponents.LORE, new ItemLore(lines));
            }
            LuaValue damage = tbl.rawget("damage");
            if (damage.isNumber()) {
                stack.setDamageValue(damage.toInteger());
            }
            LuaValue data = tbl.rawget("data");
            if (!data.isNil()) {
                stack.set(DataComponents.CUSTOM_DATA, CustomData.of(NbtBridge.luaTableToCompound(data)));
            }
            return stack;
        }
        return ItemStack.EMPTY;
    }

    public static ItemStack fromItemSpec(ItemSpec spec) {
        ResourceLocation id = LuaCoreConstants.parseId(spec.id());
        // 1. Check native BuiltInRegistries first
        if (BuiltInRegistries.ITEM.containsKey(id)) {
            Item item = BuiltInRegistries.ITEM.get(id);
            return new ItemStack(item, spec.count());
        }
        // 2. Check LuaCore Dynamic Carrier registry (Zero-Restart Hot-Added items!)
        if (contentManager != null) {
            ItemStack dynamicStack = contentManager.createDynamicItemStack(spec.id(), spec.count());
            if (!dynamicStack.isEmpty()) {
                return dynamicStack;
            }
        }
        return new ItemStack(Items.AIR, 0);
    }

    /**
     * Converts an {@link ItemStack} (including LuaCore Dynamic Carrier stacks and stacks with custom data)
     * into a MC 1.21.1 {@link ItemCost} preserving both visual DataComponents and trade matching predicates!
     */
    public static ItemCost toItemCost(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return new ItemCost(Items.AIR, 1);
        }
        DataComponentPredicate.Builder pb = DataComponentPredicate.builder();
        boolean hasCustomPredicates = false;
        ResourceLocation dynId = LuaCoreDataComponents.DYNAMIC_ID != null
                ? stack.get(LuaCoreDataComponents.DYNAMIC_ID) : null;
        if (dynId != null) {
            pb.expect(LuaCoreDataComponents.DYNAMIC_ID, dynId);
            hasCustomPredicates = true;
        }
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        if (cd != null && !cd.isEmpty()) {
            pb.expect(DataComponents.CUSTOM_DATA, cd);
            hasCustomPredicates = true;
        }
        var potion = stack.get(DataComponents.POTION_CONTENTS);
        if (potion != null) {
            pb.expect(DataComponents.POTION_CONTENTS, potion);
            hasCustomPredicates = true;
        }
        DataComponentPredicate predicate = hasCustomPredicates ? pb.build() : DataComponentPredicate.EMPTY;
        return new ItemCost(stack.getItemHolder(), Math.max(1, stack.getCount()), predicate, stack.copy());
    }

    /**
     * Resolves an IngredientSpec into a vanilla Ingredient (supporting items, #tags, @mods, /regex/, unions).
     */
    public static Ingredient toIngredient(LuaValue value) throws LuaError {
        if (value == null || value.isNil()) {
            return Ingredient.EMPTY;
        }
        if (value instanceof LuaTable tbl && LuaValueCodec.isSequentialArray(tbl)) {
            List<ItemStack> stacks = new ArrayList<>();
            for (int i = 1; i <= tbl.length(); i++) {
                Ingredient sub = toIngredient(tbl.rawget(i));
                stacks.addAll(Arrays.asList(sub.getItems()));
            }
            return Ingredient.of(stacks.stream());
        }
        IngredientSpec spec = value instanceof LuaUserdata ud && ud.toUserdata() instanceof IngredientSpec s
                ? s
                : IngredientSpec.parse(LuaUtf8.checkString(value));
        return fromIngredientSpec(spec);
    }

    public static Ingredient fromIngredientSpec(IngredientSpec spec) {
        if (spec instanceof IngredientSpec.Empty) {
            return Ingredient.EMPTY;
        }
        if (spec instanceof IngredientSpec.ItemRef ref) {
            ItemStack stack = fromItemSpec(ref.item().withCount(1));
            return stack.isEmpty() ? Ingredient.EMPTY : Ingredient.of(stack);
        }
        if (spec instanceof IngredientSpec.TagRef tagRef) {
            TagKey<Item> tagKey = TagKey.create(Registries.ITEM, LuaCoreConstants.parseId(tagRef.tagId()));
            return Ingredient.of(tagKey);
        }
        if (spec instanceof IngredientSpec.ModRef modRef) {
            return Ingredient.of(BuiltInRegistries.ITEM.stream()
                    .filter(item -> BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(modRef.modId()))
                    .map(ItemStack::new));
        }
        if (spec instanceof IngredientSpec.RegexRef regexRef) {
            return Ingredient.of(BuiltInRegistries.ITEM.stream()
                    .filter(item -> regexRef.pattern().matcher(BuiltInRegistries.ITEM.getKey(item).toString()).find())
                    .map(ItemStack::new));
        }
        if (spec instanceof IngredientSpec.Wildcard) {
            return Ingredient.of(BuiltInRegistries.ITEM.stream()
                    .filter(item -> item != Items.AIR)
                    .map(ItemStack::new));
        }
        if (spec instanceof IngredientSpec.Union union) {
            List<ItemStack> all = new ArrayList<>();
            for (IngredientSpec child : union.children()) {
                all.addAll(Arrays.asList(fromIngredientSpec(child).getItems()));
            }
            return Ingredient.of(all.stream());
        }
        if (spec instanceof IngredientSpec.Subtraction sub) {
            Ingredient excluded = fromIngredientSpec(sub.excluded());
            List<ItemStack> kept = Arrays.stream(fromIngredientSpec(sub.base()).getItems())
                    .filter(stack -> !excluded.test(stack))
                    .toList();
            return Ingredient.of(kept.stream());
        }
        if (spec instanceof IngredientSpec.Intersection inter) {
            if (inter.children().isEmpty()) return Ingredient.EMPTY;
            List<Ingredient> compiled = inter.children().stream().map(ItemBridge::fromIngredientSpec).toList();
            List<ItemStack> matched = Arrays.stream(compiled.get(0).getItems())
                    .filter(stack -> compiled.stream().skip(1).allMatch(ing -> ing.test(stack)))
                    .toList();
            return Ingredient.of(matched.stream());
        }
        return Ingredient.EMPTY;
    }

    /**
     * Exact component-aware matcher for LuaCore Dynamic Carriers AND vanilla items/tags/mods/regexes!
     */
    public static boolean matchesIngredient(IngredientSpec spec, ItemStack stack) {
        if (stack == null || stack.isEmpty() || spec == null || spec instanceof IngredientSpec.Empty) {
            return false;
        }
        if (spec instanceof IngredientSpec.Wildcard) return true;
        String logical = logicalItemId(stack);
        if (spec instanceof IngredientSpec.ItemRef ref) {
            return ref.item().id().equals(logical);
        }
        if (spec instanceof IngredientSpec.ModRef modRef) {
            int colon = logical.indexOf(':');
            String ns = colon > 0 ? logical.substring(0, colon) : "minecraft";
            return ns.equalsIgnoreCase(modRef.modId());
        }
        if (spec instanceof IngredientSpec.RegexRef regexRef) {
            return regexRef.pattern().matcher(logical).find();
        }
        if (spec instanceof IngredientSpec.Union union) {
            for (IngredientSpec child : union.children()) {
                if (matchesIngredient(child, stack)) return true;
            }
            return false;
        }
        if (spec instanceof IngredientSpec.TagRef tagRef) {
            TagKey<Item> tagKey = TagKey.create(Registries.ITEM, LuaCoreConstants.parseId(tagRef.tagId()));
            if (stack.is(tagKey)) return true;
            if (contentManager != null) {
                var iDef = contentManager.getItemDef(logical);
                if (iDef.isPresent() && iDef.get().tags().contains(tagRef.tagId())) return true;
                var bDef = contentManager.getBlockDef(logical);
                if (bDef.isPresent() && bDef.get().itemTags().contains(tagRef.tagId())) return true;
            }
            return false;
        }
        return fromIngredientSpec(spec).test(stack);
    }

    /**
     * Returns the logical ID of an ItemStack (if it's a Dynamic Carrier, returns its `luacore:dynamic_id`!).
     */
    public static String logicalItemId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return "minecraft:air";
        }
        ResourceLocation dynId = stack.get(LuaCoreDataComponents.DYNAMIC_ID);
        if (dynId != null) {
            return dynId.toString();
        }
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    /**
     * Built-in item FE energy storage helpers (stored cleanly in `DataComponents.CUSTOM_DATA["energy"]`).
     */
    public static int getMaxEnergy(ItemStack stack) {
        if (stack == null || stack.isEmpty() || contentManager == null) return 0;
        var def = contentManager.getItemDef(logicalItemId(stack));
        return def.map(com.luacore.runtime.dsl.ContentDefinition.ItemDef::energyCapacity).orElse(0);
    }

    public static int getEnergy(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0;
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        if (cd == null || cd.isEmpty()) return 0;
        int raw = cd.copyTag().getInt("energy");
        int cap = getMaxEnergy(stack);
        return cap > 0 ? Math.max(0, Math.min(cap, raw)) : Math.max(0, raw);
    }

    public static int setEnergy(ItemStack stack, int amount) {
        if (stack == null || stack.isEmpty()) return 0;
        int cap = getMaxEnergy(stack);
        int clamped = cap > 0 ? Math.max(0, Math.min(cap, amount)) : Math.max(0, amount);
        CustomData cd = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        CompoundTag tag = cd.copyTag();
        tag.putInt("energy", clamped);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return clamped;
    }

    public static int receiveEnergy(ItemStack stack, int amount) {
        if (stack == null || stack.isEmpty() || amount <= 0) return 0;
        int cap = getMaxEnergy(stack);
        if (cap <= 0) return 0;
        int cur = getEnergy(stack);
        int accepted = Math.min(cap - cur, amount);
        if (accepted > 0) {
            setEnergy(stack, cur + accepted);
        }
        return accepted;
    }

    public static int extractEnergy(ItemStack stack, int amount) {
        if (stack == null || stack.isEmpty() || amount <= 0) return 0;
        int cur = getEnergy(stack);
        int taken = Math.min(cur, amount);
        if (taken > 0) {
            setEnergy(stack, cur - taken);
        }
        return taken;
    }

    public static LuaUserdata wrapItemStack(ItemStack stack) {
        LuaTable mt = new LuaTable();
        mt.rawset("__index", LibFunction.create((LuaState state, LuaValue self, LuaValue keyVal) -> {
            ItemStack st = (ItemStack) ((LuaUserdata) self).toUserdata();
            String key = LuaUtf8.checkString(keyVal);
            return switch (key) {
                case "id" -> LuaUtf8.toLua(logicalItemId(st));
                case "raw_id" -> LuaUtf8.toLua(BuiltInRegistries.ITEM.getKey(st.getItem()).toString());
                case "mod" -> {
                    String id = logicalItemId(st);
                    yield LuaUtf8.toLua(id.substring(0, id.indexOf(':')));
                }
                case "count" -> ValueFactory.valueOf(st.getCount());
                case "max_stack_size" -> ValueFactory.valueOf(st.getMaxStackSize());
                case "damage" -> ValueFactory.valueOf(st.getDamageValue());
                case "max_damage" -> ValueFactory.valueOf(st.getMaxDamage());
                case "energy" -> ValueFactory.valueOf(getEnergy(st));
                case "max_energy", "energy_capacity" -> ValueFactory.valueOf(getMaxEnergy(st));
                case "set_energy" -> LibFunction.create((s, s2, amt) -> ValueFactory.valueOf(setEnergy(st, amt.checkInteger())));
                case "receive_energy" -> LibFunction.create((s, s2, amt) -> ValueFactory.valueOf(receiveEnergy(st, amt.checkInteger())));
                case "extract_energy" -> LibFunction.create((s, s2, amt) -> ValueFactory.valueOf(extractEnergy(st, amt.checkInteger())));
                case "is_empty" -> ValueFactory.valueOf(st.isEmpty());
                case "is_dynamic" -> ValueFactory.valueOf(st.has(LuaCoreDataComponents.DYNAMIC_ID));
                case "display_name" -> LuaUtf8.toLua(st.getHoverName().getString());
                case "tags" -> {
                    LuaTable tbl = new LuaTable();
                    int idx = 1;
                    for (TagKey<Item> t : st.getTags().toList()) {
                        tbl.rawset(idx++, LuaUtf8.toLua("#" + t.location()));
                    }
                    yield tbl;
                }
                case "data" -> {
                    CustomData cd = st.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
                    CompoundTag copy = cd.copyTag();
                    yield NbtBridge.wrapCompound(copy, () -> st.set(DataComponents.CUSTOM_DATA, CustomData.of(copy)));
                }
                case "has_tag" -> LibFunction.create((s, s2, tagVal) -> {
                    String raw = LuaUtf8.checkString(tagVal);
                    if (raw.startsWith("#")) raw = raw.substring(1);
                    TagKey<Item> tk = TagKey.create(Registries.ITEM, LuaCoreConstants.parseId(raw));
                    return ValueFactory.valueOf(st.is(tk));
                });
                case "with_count" -> LibFunction.create((s, s2, countVal) ->
                        wrapItemStack(st.copyWithCount(Math.max(1, countVal.checkInteger()))));
                case "shrink" -> LibFunction.create((s, s2, amtVal) -> {
                    st.shrink(amtVal.optInteger(1));
                    return self;
                });
                case "grow" -> LibFunction.create((s, s2, amtVal) -> {
                    st.grow(amtVal.optInteger(1));
                    return self;
                });
                case "copy" -> LibFunction.create((s, s2) -> wrapItemStack(st.copy()));
                case "with_name" -> LibFunction.create((s, s2, nameVal) -> {
                    ItemStack copy = st.copy();
                    copy.set(DataComponents.CUSTOM_NAME, TextBridge.fromLua(nameVal));
                    return wrapItemStack(copy);
                });
                case "with_lore" -> LibFunction.create((s, s2, loreVal) -> {
                    ItemStack copy = st.copy();
                    List<Component> lines = new ArrayList<>();
                    if (loreVal instanceof LuaTable lt) {
                        for (int i = 1; i <= lt.length(); i++) lines.add(TextBridge.fromLua(lt.rawget(i)));
                    } else {
                        lines.add(TextBridge.fromLua(loreVal));
                    }
                    copy.set(DataComponents.LORE, new ItemLore(lines));
                    return wrapItemStack(copy);
                });
                case "set_data" -> LibFunction.create((s, s2, tblVal) -> {
                    st.set(DataComponents.CUSTOM_DATA, CustomData.of(NbtBridge.luaTableToCompound(tblVal)));
                    return self;
                });
                case "has_enchantment" -> LibFunction.create((s, s2, enchVal) -> {
                    String target = LuaCoreConstants.parseId(LuaUtf8.checkString(enchVal)).toString();
                    boolean found = st.getEnchantments().keySet().stream()
                            .map(Holder::getRegisteredName)
                            .anyMatch(name -> name.equals(target));
                    return ValueFactory.valueOf(found);
                });
                case "get_component" -> LibFunction.create((s, s2, compVal) ->
                        AddonBridge.readItemComponent(st, LuaUtf8.checkString(compVal)));
                case "set_component" -> LibFunction.create((s, s2, compVal, val) ->
                        ValueFactory.valueOf(AddonBridge.writeItemComponent(st, LuaUtf8.checkString(compVal), val)));
                case "remove_component" -> LibFunction.create((s, s2, compVal) ->
                        ValueFactory.valueOf(AddonBridge.removeItemComponent(st, LuaUtf8.checkString(compVal))));
                case "has_component" -> LibFunction.create((s, s2, compVal) ->
                        ValueFactory.valueOf(AddonBridge.hasItemComponent(st, LuaUtf8.checkString(compVal))));
                case "list_components" -> LibFunction.create((s, s2) -> AddonBridge.listItemComponents(st));
                case "java_object" -> LibFunction.create((s, s2) -> {
                    var mod = com.luacore.mc.LuaCoreMod.getOrNull();
                    return mod != null ? mod.runtime().javaBridge().wrapObject(st) : Constants.NIL;
                });
                case "to_lua_spec" -> LibFunction.create((s, s2) -> LuaUtf8.toLua(formatLuaSpec(st)));
                default -> Constants.NIL;
            };
        }));

        mt.rawset("__newindex", LibFunction.create((state, self, keyVal, val) -> {
            ItemStack st = (ItemStack) ((LuaUserdata) self).toUserdata();
            switch (LuaUtf8.checkString(keyVal)) {
                case "count" -> st.setCount(val.checkInteger());
                case "damage" -> st.setDamageValue(val.checkInteger());
                case "energy" -> setEnergy(st, val.checkInteger());
                default -> throw new LuaError("Read-only or unknown ItemStack property: " + LuaUtf8.formatValue(keyVal));
            }
            return Constants.NIL;
        }));

        mt.rawset("__tostring", LibFunction.create((state, self) ->
                LuaUtf8.toLua(formatLuaSpec((ItemStack) ((LuaUserdata) self).toUserdata()))));

        return ValueFactory.userdataOf(stack, mt);
    }

    public static String formatLuaSpec(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return "\"minecraft:air\"";
        }
        String id = logicalItemId(stack);
        String prefix = stack.getCount() > 1 ? stack.getCount() + "x " : "";
        return "\"" + prefix + id + "\"";
    }
}
