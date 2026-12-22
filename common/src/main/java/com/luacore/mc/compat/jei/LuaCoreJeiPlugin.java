package com.luacore.mc.compat.jei;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.TextBridge;
import com.luacore.mc.client.ClientSystems;
import com.luacore.mc.content.LuaCoreDataComponents;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.dsl.IngredientSpec;
import com.luacore.runtime.dsl.ItemSpec;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Optional cross-loader JEI integration (`compileOnly` — ZERO hard dependency if JEI is absent!).
 * Wires LuaCore's unified `luacore.recipe_viewer.*` API directly into JEI on both NeoForge & Fabric,
 * AND registers Dynamic Carrier subtype interpreters so server-synced / zero-restart items appear cleanly in JEI!
 */
@JeiPlugin
public final class LuaCoreJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID = LuaCoreConstants.id("jei_plugin");
    private static volatile IJeiRuntime activeRuntime;

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerItemSubtypes(ISubtypeRegistration registration) {
        ISubtypeInterpreter<ItemStack> dynamicInterpreter = new ISubtypeInterpreter<>() {
            @Override
            public @Nullable Object getSubtypeData(ItemStack ingredient, UidContext context) {
                ResourceLocation dyn = LuaCoreDataComponents.DYNAMIC_ID != null
                        ? ingredient.get(LuaCoreDataComponents.DYNAMIC_ID) : null;
                return dyn != null ? dyn.toString() : null;
            }

            @Override
            public String getLegacyStringSubtypeInfo(ItemStack ingredient, UidContext context) {
                ResourceLocation dyn = LuaCoreDataComponents.DYNAMIC_ID != null
                        ? ingredient.get(LuaCoreDataComponents.DYNAMIC_ID) : null;
                return dyn != null ? dyn.toString() : "";
            }
        };
        for (Item carrier : LuaCoreDataComponents.DYNAMIC_ITEM_CARRIERS.values()) {
            registration.registerSubtypeInterpreter(carrier, dynamicInterpreter);
        }
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return;

        for (ClientSystems.ViewerInfoEntry entry : mod.clientSystems().viewerInfos()) {
            if (!"item".equalsIgnoreCase(entry.entryType()) || entry.lines().isEmpty()) continue;
            List<ItemStack> stacks = resolveStacks(entry.target());
            if (stacks.isEmpty()) continue;
            Component[] components = entry.lines().stream()
                    .map(line -> (Component) TextBridge.parseMiniString(line))
                    .toArray(Component[]::new);
            registration.addItemStackInfo(stacks, components);
        }
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        activeRuntime = jeiRuntime;
        applyRuntimeRules(jeiRuntime);
    }

    @Override
    public void onRuntimeUnavailable() {
        activeRuntime = null;
    }

    static void refreshLive() {
        IJeiRuntime rt = activeRuntime;
        if (rt != null) {
            applyRuntimeRules(rt);
        }
    }

    private static void applyRuntimeRules(IJeiRuntime jeiRuntime) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return;
        IIngredientManager ingMgr = jeiRuntime.getIngredientManager();

        // 1. Add all Dynamic Carrier items/blocks (zero-restart & server-synced!) + explicit viewerAddedItems
        List<ItemStack> toAdd = new ArrayList<>();
        for (ContentDefinition.ItemDef def : mod.contentManager().allItems()) {
            ResourceLocation rl = LuaCoreConstants.parseId(def.id());
            if (!BuiltInRegistries.ITEM.containsKey(rl)) {
                ItemStack dyn = mod.contentManager().createDynamicItemStack(def.id(), 1);
                if (!dyn.isEmpty()) toAdd.add(dyn);
            }
        }
        for (ContentDefinition.BlockDef bDef : mod.contentManager().allBlocks()) {
            if (bDef.noItem()) continue;
            ResourceLocation rl = LuaCoreConstants.parseId(bDef.id());
            if (!BuiltInRegistries.ITEM.containsKey(rl)) {
                ItemStack dyn = mod.contentManager().createDynamicItemStack(bDef.id(), 1);
                if (!dyn.isEmpty()) toAdd.add(dyn);
            }
        }
        for (String spec : mod.clientSystems().viewerAddedItems()) {
            ItemStack st = ItemBridge.fromItemSpec(ItemSpec.parse(spec));
            if (!st.isEmpty()) toAdd.add(st);
        }
        if (!toAdd.isEmpty()) {
            ingMgr.addIngredientsAtRuntime(VanillaTypes.ITEM_STACK, toAdd);
        }

        // 2. Hide / purge items specified via `luacore.recipe_viewer.hide(...)` / `.purge(...)`
        List<ItemStack> toHide = new ArrayList<>();
        for (String filter : mod.clientSystems().viewerHiddenItems()) {
            toHide.addAll(resolveStacks(filter));
        }
        for (String filter : mod.clientSystems().viewerPurgedItems()) {
            toHide.addAll(resolveStacks(filter));
        }
        // Hide bare unconfigured dynamic carrier templates from JEI search clutter
        for (Item carrier : LuaCoreDataComponents.DYNAMIC_ITEM_CARRIERS.values()) {
            toHide.add(new ItemStack(carrier));
        }
        if (!toHide.isEmpty()) {
            ingMgr.removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, toHide);
        }

        // 3. Hide recipe categories (`luacore.recipe_viewer.remove_category(...)`)
        for (String catId : mod.clientSystems().viewerRemovedCategories()) {
            ResourceLocation rl = LuaCoreConstants.parseId(catId);
            jeiRuntime.getRecipeManager().getRecipeType(rl)
                    .ifPresent(type -> jeiRuntime.getRecipeManager().hideRecipeCategory(type));
        }
    }

    private static List<ItemStack> resolveStacks(String filterSpec) {
        var ing = ItemBridge.fromIngredientSpec(IngredientSpec.parse(filterSpec));
        ItemStack[] arr = ing.getItems();
        if (arr.length > 0) {
            return Arrays.asList(arr);
        }
        ItemStack direct = ItemBridge.fromItemSpec(ItemSpec.parse(filterSpec));
        return direct.isEmpty() ? List.of() : List.of(direct);
    }
}
