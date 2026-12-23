package com.luacore.mc.compat.jei;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.TextBridge;
import com.luacore.runtime.dsl.IngredientSpec;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.dsl.JeiCategorySpec;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;

import java.util.*;

/**
 * Dynamic, data-driven JEI IRecipeCategory powered by `luacore.recipe_viewer.register_category(...)`
 * and `luacore.recipe_viewer.add_recipe(...)` — supports custom crafting tables, altars, and BlockEntity machines!
 */
public final class LuaCoreCustomJeiCategory implements IRecipeCategory<JeiCategorySpec.CustomRecipeDef> {
    private final JeiCategorySpec.CategoryDef def;
    private final RecipeType<JeiCategorySpec.CustomRecipeDef> recipeType;
    private final IGuiHelper guiHelper;
    private final IDrawable icon;
    private final IDrawable customBg;
    private final List<RenderedArrow> arrows;

    private record RenderedArrow(JeiCategorySpec.ArrowSpec spec, IDrawable drawable) {}

    public LuaCoreCustomJeiCategory(
            JeiCategorySpec.CategoryDef def,
            RecipeType<JeiCategorySpec.CustomRecipeDef> recipeType,
            IGuiHelper guiHelper
    ) {
        this.def = def;
        this.recipeType = recipeType;
        this.guiHelper = guiHelper;

        ItemStack iconStack = ItemBridge.fromItemSpec(ItemSpec.parse(def.iconItem()));
        if (iconStack.isEmpty()) iconStack = new ItemStack(Items.CRAFTING_TABLE);
        this.icon = guiHelper.createDrawableItemStack(iconStack);

        if (def.backgroundTexture() != null && !def.backgroundTexture().isBlank()) {
            ResourceLocation bgRl = LuaCoreConstants.parseId(def.backgroundTexture());
            this.customBg = guiHelper.drawableBuilder(bgRl, def.bgU(), def.bgV(), def.width(), def.height())
                    .setTextureSize(def.bgTexWidth(), def.bgTexHeight())
                    .build();
        } else {
            this.customBg = null;
        }

        List<RenderedArrow> builtArrows = new ArrayList<>();
        for (JeiCategorySpec.ArrowSpec a : def.arrows()) {
            IDrawable d = switch (a.kind()) {
                case "flame" -> guiHelper.createAnimatedRecipeFlame(a.durationTicks());
                case "plus" -> guiHelper.getRecipePlusSign();
                default -> guiHelper.createAnimatedRecipeArrow(a.durationTicks());
            };
            builtArrows.add(new RenderedArrow(a, d));
        }
        this.arrows = builtArrows;
    }

    @Override
    public RecipeType<JeiCategorySpec.CustomRecipeDef> getRecipeType() {
        return recipeType;
    }

    @Override
    public Component getTitle() {
        return TextBridge.parseMiniString(def.title());
    }

    @Override
    public int getWidth() {
        return def.width();
    }

    @Override
    public int getHeight() {
        return def.height();
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public ResourceLocation getRegistryName(JeiCategorySpec.CustomRecipeDef recipe) {
        return LuaCoreConstants.parseId(recipe.id());
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, JeiCategorySpec.CustomRecipeDef recipe, IFocusGroup focuses) {
        int inputCursor = 0;
        int outputCursor = 0;

        for (JeiCategorySpec.SlotLayout slot : def.slots()) {
            RecipeIngredientRole role = switch (slot.role()) {
                case "output" -> RecipeIngredientRole.OUTPUT;
                case "catalyst" -> RecipeIngredientRole.CATALYST;
                case "render_only" -> RecipeIngredientRole.RENDER_ONLY;
                default -> RecipeIngredientRole.INPUT;
            };
            IRecipeSlotBuilder sb = builder.addSlot(role, slot.x(), slot.y());
            if (!slot.id().isBlank()) {
                sb.setSlotName(slot.id());
            }
            if (slot.drawSlotBg()) {
                if (role == RecipeIngredientRole.OUTPUT) {
                    sb.setOutputSlotBackground();
                } else {
                    sb.setStandardSlotBackground();
                }
            }

            if ("fluid".equals(slot.kind())) {
                JeiCategorySpec.FluidAmount fa = recipe.fluidSlots().get(slot.id());
                if (fa != null) {
                    ResourceLocation fRl = LuaCoreConstants.parseId(fa.fluidId());
                    if (BuiltInRegistries.FLUID.containsKey(fRl)) {
                        Fluid fluid = BuiltInRegistries.FLUID.get(fRl);
                        sb.setFluidRenderer(slot.fluidCapacityMb(), false, 16, 16);
                        sb.addFluidStack(fluid, fa.amountMb());
                    }
                }
                continue;
            }

            // Item slot resolution: named `slots = { [id] = ... }` first, else positional `inputs`/`outputs`!
            List<String> specs = recipe.itemSlots().get(slot.id());
            if ((specs == null || specs.isEmpty()) && role == RecipeIngredientRole.INPUT
                    && inputCursor < recipe.positionalInputs().size()) {
                specs = List.of(recipe.positionalInputs().get(inputCursor++));
            } else if ((specs == null || specs.isEmpty()) && role == RecipeIngredientRole.OUTPUT
                    && outputCursor < recipe.positionalOutputs().size()) {
                specs = List.of(recipe.positionalOutputs().get(outputCursor++));
            }

            if (specs != null) {
                List<ItemStack> stacks = new ArrayList<>();
                for (String s : specs) {
                    if (s == null || s.isBlank()) continue;
                    if (role == RecipeIngredientRole.OUTPUT) {
                        ItemStack out = ItemBridge.fromItemSpec(ItemSpec.parse(s));
                        if (!out.isEmpty()) stacks.add(out);
                    } else {
                        IngredientSpec ingSpec = IngredientSpec.parse(s);
                        ItemStack[] arr = ItemBridge.fromIngredientSpec(ingSpec).getItems();
                        if (arr.length > 0) {
                            int count = Math.max(1, ingSpec.count());
                            for (ItemStack st : arr) {
                                ItemStack copy = st.copy();
                                copy.setCount(count);
                                stacks.add(copy);
                            }
                        } else {
                            ItemStack direct = ItemBridge.fromItemSpec(ItemSpec.parse(s));
                            if (!direct.isEmpty()) stacks.add(direct);
                        }
                    }
                }
                if (!stacks.isEmpty()) {
                    sb.addItemStacks(stacks);
                }
            }
        }
    }

    @Override
    public void draw(
            JeiCategorySpec.CustomRecipeDef recipe,
            IRecipeSlotsView recipeSlotsView,
            GuiGraphics guiGraphics,
            double mouseX,
            double mouseY
    ) {
        if (customBg != null) {
            customBg.draw(guiGraphics, 0, 0);
        }
        for (RenderedArrow a : arrows) {
            if ("arrow".equals(a.spec().kind())) {
                guiHelper.getRecipeArrow().draw(guiGraphics, a.spec().x(), a.spec().y());
            } else if ("flame".equals(a.spec().kind())) {
                guiHelper.getRecipeFlameEmpty().draw(guiGraphics, a.spec().x(), a.spec().y());
            }
            a.drawable().draw(guiGraphics, a.spec().x(), a.spec().y());
        }

        Font font = Minecraft.getInstance().font;
        if (font != null) {
            drawLabels(guiGraphics, font, def.labels(), recipe.data());
            drawLabels(guiGraphics, font, recipe.extraLabels(), recipe.data());
        }
    }

    private static void drawLabels(
            GuiGraphics graphics,
            Font font,
            List<JeiCategorySpec.TextLabelSpec> labels,
            Map<String, String> data
    ) {
        for (JeiCategorySpec.TextLabelSpec lbl : labels) {
            String resolved = JeiCategorySpec.interpolate(lbl.text(), data);
            if (resolved.isBlank()) continue;
            Component comp = TextBridge.parseMiniString(resolved);
            int x = lbl.centered() ? lbl.x() - font.width(comp) / 2 : lbl.x();
            int color = lbl.color() == 0 ? 0xFF404040 : (0xFF000000 | (lbl.color() & 0xFFFFFF));
            graphics.drawString(font, comp, x, lbl.y(), color, lbl.shadow());
        }
    }
}
