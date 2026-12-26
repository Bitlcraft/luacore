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
import com.luacore.runtime.dsl.JeiCategorySpec;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.vanilla.IJeiIngredientInfoRecipe;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Bulletproof cross-loader JEI integration (`compileOnly` — ZERO hard dependency if JEI is absent!).
 *
 * Fixes & features:
 *  - Uses sentinel `"__bare_carrier__"` subtype for unconfigured carriers so hiding bare templates NEVER
 *    matches JEI's `groupingUid` (fixing dynamic items disappearing from JEI search!).
 *  - Dynamically injects & hot-reloads `luacore.recipe_viewer.info(...)` pages via `RecipeTypes.INFORMATION`
 *    so Server Plugin Mode info tabs work immediately on FIRST server join!
 *  - Supports `add`, `hide`, `purge`, `remove_category`, `remove_recipe`, and custom `subtypes`.
 */
@JeiPlugin
public final class LuaCoreJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID = LuaCoreConstants.id("jei_plugin");
    private static final String BARE_CARRIER_SUBTYPE = "__bare_carrier__";

    private static volatile IJeiRuntime activeRuntime;
    private static final List<IJeiIngredientInfoRecipe> LIVE_INFO_RECIPES = new ArrayList<>();
    private static final Map<String, RecipeType<JeiCategorySpec.CustomRecipeDef>> CUSTOM_CATEGORY_TYPES = new LinkedHashMap<>();
    private static final Map<String, List<JeiCategorySpec.CustomRecipeDef>> LIVE_CUSTOM_RECIPES = new LinkedHashMap<>();

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerItemSubtypes(ISubtypeRegistration registration) {
        // 1. Dynamic Carrier subtype interpreter — ALWAYS returns a non-null sentinel for bare carriers
        // so `removeIngredientsAtRuntime(bareCarrier)` NEVER blacklists the base Item's `groupingUid`!
        ISubtypeInterpreter<ItemStack> dynamicInterpreter = new ISubtypeInterpreter<>() {
            @Override
            public Object getSubtypeData(ItemStack ingredient, UidContext context) {
                ResourceLocation dyn = LuaCoreDataComponents.DYNAMIC_ID != null
                        ? ingredient.get(LuaCoreDataComponents.DYNAMIC_ID) : null;
                return dyn != null ? dyn.toString() : BARE_CARRIER_SUBTYPE;
            }

            @Override
            public String getLegacyStringSubtypeInfo(ItemStack ingredient, UidContext context) {
                ResourceLocation dyn = LuaCoreDataComponents.DYNAMIC_ID != null
                        ? ingredient.get(LuaCoreDataComponents.DYNAMIC_ID) : null;
                return dyn != null ? dyn.toString() : BARE_CARRIER_SUBTYPE;
            }
        };
        for (Item carrier : LuaCoreDataComponents.DYNAMIC_ITEM_CARRIERS.values()) {
            registration.registerSubtypeInterpreter(carrier, dynamicInterpreter);
        }

        // 2. User-declared `luacore.recipe_viewer.subtypes(item, { "component_id", ... })`
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null) {
            for (ClientSystems.ViewerSubtypeEntry entry : mod.clientSystems().viewerSubtypes()) {
                ResourceLocation itemRl = LuaCoreConstants.parseId(entry.itemId());
                if (!BuiltInRegistries.ITEM.containsKey(itemRl) || entry.componentIds().isEmpty()) continue;
                Item item = BuiltInRegistries.ITEM.get(itemRl);
                List<DataComponentType<?>> comps = new ArrayList<>();
                for (String cId : entry.componentIds()) {
                    ResourceLocation cRl = LuaCoreConstants.parseId(cId);
                    if (BuiltInRegistries.DATA_COMPONENT_TYPE.containsKey(cRl)) {
                        comps.add(BuiltInRegistries.DATA_COMPONENT_TYPE.get(cRl));
                    }
                }
                if (comps.isEmpty()) continue;
                registration.registerSubtypeInterpreter(item, new ISubtypeInterpreter<>() {
                    @Override
                    public @Nullable Object getSubtypeData(ItemStack stack, UidContext context) {
                        StringBuilder sb = new StringBuilder();
                        for (DataComponentType<?> c : comps) {
                            Object val = stack.get(c);
                            if (val != null) sb.append(val).append('|');
                        }
                        return sb.isEmpty() ? null : sb.toString();
                    }

                    @Override
                    public String getLegacyStringSubtypeInfo(ItemStack stack, UidContext context) {
                        Object d = getSubtypeData(stack, context);
                        return d == null ? "" : d.toString();
                    }
                });
            }
        }
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        CUSTOM_CATEGORY_TYPES.clear();
        LIVE_CUSTOM_RECIPES.clear();
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || !mod.mainConfig().enableJeiIntegration) return;
        var guiHelper = registration.getJeiHelpers().getGuiHelper();
        for (JeiCategorySpec.CategoryDef catDef : mod.clientSystems().allViewerCategories()) {
            ResourceLocation rl = LuaCoreConstants.parseId(catDef.id());
            RecipeType<JeiCategorySpec.CustomRecipeDef> type = new RecipeType<>(rl, JeiCategorySpec.CustomRecipeDef.class);
            CUSTOM_CATEGORY_TYPES.put(catDef.id(), type);
            registration.addRecipeCategories(new LuaCoreCustomJeiCategory(catDef, type, guiHelper));
        }
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || !mod.mainConfig().enableJeiIntegration) return;
        for (JeiCategorySpec.CategoryDef catDef : mod.clientSystems().allViewerCategories()) {
            RecipeType<JeiCategorySpec.CustomRecipeDef> type = CUSTOM_CATEGORY_TYPES.get(catDef.id());
            if (type == null) continue;
            for (String catSpec : catDef.catalysts()) {
                ItemStack st = ItemBridge.fromItemSpec(ItemSpec.parse(catSpec));
                if (!st.isEmpty()) {
                    registration.addRecipeCatalyst(st, type);
                }
            }
        }
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null || !mod.mainConfig().enableJeiIntegration) return;
        for (Map.Entry<String, RecipeType<JeiCategorySpec.CustomRecipeDef>> entry : CUSTOM_CATEGORY_TYPES.entrySet()) {
            List<JeiCategorySpec.CustomRecipeDef> recs = mod.clientSystems().viewerRecipesForCategory(entry.getKey());
            if (!recs.isEmpty()) {
                registration.addRecipes(entry.getValue(), recs);
                LIVE_CUSTOM_RECIPES.put(entry.getKey(), new ArrayList<>(recs));
            }
        }
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null && !mod.mainConfig().enableJeiIntegration) return;
        activeRuntime = jeiRuntime;
        LIVE_INFO_RECIPES.clear();
        applyRuntimeRules(jeiRuntime);
    }

    @Override
    public void onRuntimeUnavailable() {
        activeRuntime = null;
        LIVE_INFO_RECIPES.clear();
    }

    static void refreshLive() {
        IJeiRuntime rt = activeRuntime;
        if (rt == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && !mc.isSameThread()) {
            mc.execute(() -> {
                IJeiRuntime latest = activeRuntime;
                if (latest != null) {
                    applyRuntimeRules(latest);
                }
            });
        } else {
            applyRuntimeRules(rt);
        }
    }

    private static void applyRuntimeRules(IJeiRuntime jeiRuntime) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return;
        IIngredientManager ingMgr = jeiRuntime.getIngredientManager();
        IRecipeManager recMgr = jeiRuntime.getRecipeManager();

        // 1. Add all Dynamic Carrier items/blocks (zero-restart & server-synced!) + explicit viewerAddedItems
        Map<String, ItemStack> toAddById = new LinkedHashMap<>();
        for (ContentDefinition.ItemDef def : mod.contentManager().allItems()) {
            ResourceLocation rl = LuaCoreConstants.parseId(def.id());
            if (!BuiltInRegistries.ITEM.containsKey(rl)) {
                ItemStack dyn = mod.contentManager().createDynamicItemStack(def.id(), 1);
                if (!dyn.isEmpty()) toAddById.put(def.id(), dyn);
            }
        }
        for (ContentDefinition.BlockDef bDef : mod.contentManager().allBlocks()) {
            if (bDef.noItem()) continue;
            ResourceLocation rl = LuaCoreConstants.parseId(bDef.id());
            if (!BuiltInRegistries.ITEM.containsKey(rl)) {
                ItemStack dyn = mod.contentManager().createDynamicItemStack(bDef.id(), 1);
                if (!dyn.isEmpty()) toAddById.put(bDef.id(), dyn);
            }
        }
        for (String spec : mod.clientSystems().viewerAddedItems()) {
            ItemStack st = ItemBridge.fromItemSpec(ItemSpec.parse(spec));
            if (!st.isEmpty()) toAddById.put("added:" + spec, st);
        }
        if (!toAddById.isEmpty()) {
            ingMgr.addIngredientsAtRuntime(VanillaTypes.ITEM_STACK, new ArrayList<>(toAddById.values()));
        }

        // 2. Hide / purge items specified via `luacore.recipe_viewer.hide(...)` / `.purge(...)`
        List<ItemStack> toHide = new ArrayList<>();
        Set<String> seenHide = new HashSet<>();
        for (String filter : mod.clientSystems().viewerHiddenItems()) {
            if (seenHide.add(filter)) toHide.addAll(resolveStacks(filter));
        }
        for (String filter : mod.clientSystems().viewerPurgedItems()) {
            if (seenHide.add(filter)) toHide.addAll(resolveStacks(filter));
        }
        // Only remove bare unconfigured carrier templates that actually exist in JEI's ingredient list
        // (safe because their subtype is "__bare_carrier__", NOT null — avoids spurious JEI removal warnings!)
        Collection<ItemStack> existingJeiStacks = ingMgr.getAllIngredients(VanillaTypes.ITEM_STACK);
        Set<Item> bareCarriersPresent = new HashSet<>();
        for (ItemStack existing : existingJeiStacks) {
            if (LuaCoreDataComponents.DYNAMIC_ID != null && existing.has(LuaCoreDataComponents.DYNAMIC_ID)) continue;
            if (LuaCoreDataComponents.DYNAMIC_ITEM_CARRIERS.containsValue(existing.getItem())) {
                bareCarriersPresent.add(existing.getItem());
            }
        }
        for (Item carrier : bareCarriersPresent) {
            toHide.add(new ItemStack(carrier));
        }
        if (!toHide.isEmpty()) {
            ingMgr.removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, toHide);
        }

        // 3. Live `luacore.recipe_viewer.info(...)` pages (works on FIRST server join AND live hot-reload!)
        if (!LIVE_INFO_RECIPES.isEmpty()) {
            try {
                recMgr.hideRecipes(RecipeTypes.INFORMATION, new ArrayList<>(LIVE_INFO_RECIPES));
            } catch (Exception ignored) {
            }
            LIVE_INFO_RECIPES.clear();
        }
        List<IJeiIngredientInfoRecipe> freshInfo = new ArrayList<>();
        for (ClientSystems.ViewerInfoEntry entry : mod.clientSystems().viewerInfos()) {
            if (!"item".equalsIgnoreCase(entry.entryType()) || entry.lines().isEmpty()) continue;
            List<ItemStack> stacks = resolveStacks(entry.target());
            if (stacks.isEmpty()) continue;

            List<ITypedIngredient<?>> typed = new ArrayList<>();
            for (ItemStack st : stacks) {
                ingMgr.createTypedIngredient(VanillaTypes.ITEM_STACK, st).ifPresent(typed::add);
            }
            if (typed.isEmpty()) continue;

            List<FormattedText> desc = entry.lines().stream()
                    .map(line -> (FormattedText) TextBridge.parseMiniString(line))
                    .toList();
            freshInfo.add(new IJeiIngredientInfoRecipe() {
                @Override public List<ITypedIngredient<?>> getIngredients() { return typed; }
                @Override public List<FormattedText> getDescription() { return desc; }
            });
        }
        if (!freshInfo.isEmpty()) {
            recMgr.addRecipes(RecipeTypes.INFORMATION, freshInfo);
            LIVE_INFO_RECIPES.addAll(freshInfo);
        }

        // 4. Hide recipe categories (`luacore.recipe_viewer.remove_category(...)`)
        for (String catId : mod.clientSystems().viewerRemovedCategories()) {
            ResourceLocation rl = LuaCoreConstants.parseId(catId);
            recMgr.getRecipeType(rl).ifPresent(recMgr::hideRecipeCategory);
        }

        // 5. Hide individual recipes by ID (`luacore.recipe_viewer.remove_recipe(...)`)
        List<String> hiddenRecIds = mod.clientSystems().viewerRemovedRecipes();
        if (!hiddenRecIds.isEmpty()) {
            Set<String> targetIds = new HashSet<>();
            for (String raw : hiddenRecIds) targetIds.add(ItemSpec.normalizeId(raw));
            recMgr.createRecipeCategoryLookup().get().forEach(cat -> hideMatchingRecipes(recMgr, cat.getRecipeType(), targetIds));
        }

        // 6. Live hot-reload sync for Custom JEI Machine Categories (`luacore.recipe_viewer.add_recipe(...)`)!
        for (Map.Entry<String, RecipeType<JeiCategorySpec.CustomRecipeDef>> entry : CUSTOM_CATEGORY_TYPES.entrySet()) {
            String catId = entry.getKey();
            RecipeType<JeiCategorySpec.CustomRecipeDef> type = entry.getValue();
            List<JeiCategorySpec.CustomRecipeDef> desired = mod.clientSystems().viewerRecipesForCategory(catId);
            List<JeiCategorySpec.CustomRecipeDef> active = LIVE_CUSTOM_RECIPES.getOrDefault(catId, List.of());
            if (!desired.equals(active)) {
                if (!active.isEmpty()) {
                    try { recMgr.hideRecipes(type, new ArrayList<>(active)); } catch (Exception ignored) {}
                }
                if (!desired.isEmpty()) {
                    try { recMgr.addRecipes(type, new ArrayList<>(desired)); } catch (Exception ignored) {}
                }
                LIVE_CUSTOM_RECIPES.put(catId, new ArrayList<>(desired));
            }
        }
    }

    private static <R> void hideMatchingRecipes(IRecipeManager recMgr, RecipeType<R> type, Set<String> targetIds) {
        List<R> matches = new ArrayList<>();
        recMgr.createRecipeLookup(type).get().forEach(rec -> {
            if (rec instanceof RecipeHolder<?> holder && targetIds.contains(holder.id().toString())) {
                matches.add(rec);
            }
        });
        if (!matches.isEmpty()) {
            recMgr.hideRecipes(type, matches);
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
