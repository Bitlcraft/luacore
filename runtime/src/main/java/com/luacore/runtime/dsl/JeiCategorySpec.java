package com.luacore.runtime.dsl;

import java.util.*;

/**
 * Pure-data declarative specifications for Custom JEI/REI/EMI Recipe Categories & Custom Machine Recipes.
 * Allows any LuaCore custom crafting table, altar, or BlockEntity machine to have its own full JEI tab
 * with clickable item/fluid slots, catalysts, animated progress arrows, and formatted text labels.
 */
public final class JeiCategorySpec {

    public record SlotLayout(
            String id,
            String role, // input, output, catalyst, render_only
            String kind, // item, fluid
            int x,
            int y,
            int fluidCapacityMb,
            boolean drawSlotBg
    ) {
        public SlotLayout {
            id = id == null ? "" : id;
            role = role == null || role.isBlank() ? "input" : role.trim().toLowerCase(Locale.ROOT);
            kind = kind == null || kind.isBlank() ? "item" : kind.trim().toLowerCase(Locale.ROOT);
            fluidCapacityMb = fluidCapacityMb <= 0 ? 1000 : fluidCapacityMb;
        }
    }

    public record ArrowSpec(
            String kind, // arrow, flame, plus
            int x,
            int y,
            int durationTicks
    ) {
        public ArrowSpec {
            kind = kind == null || kind.isBlank() ? "arrow" : kind.trim().toLowerCase(Locale.ROOT);
            durationTicks = durationTicks <= 0 ? 60 : durationTicks;
        }
    }

    public record TextLabelSpec(
            int x,
            int y,
            String text,
            int color,
            boolean shadow,
            boolean centered
    ) {
        public TextLabelSpec {
            text = text == null ? "" : text;
        }
    }

    public record FluidAmount(
            String fluidId,
            long amountMb
    ) {
        public FluidAmount {
            fluidId = fluidId == null ? "minecraft:water" : ItemSpec.normalizeId(fluidId);
            amountMb = Math.max(1L, amountMb);
        }
    }

    public record CategoryDef(
            String id,
            String title,
            String iconItem,
            List<String> catalysts,
            int width,
            int height,
            String backgroundTexture,
            int bgU,
            int bgV,
            int bgTexWidth,
            int bgTexHeight,
            List<SlotLayout> slots,
            List<ArrowSpec> arrows,
            List<TextLabelSpec> labels
    ) {
        public CategoryDef {
            id = ItemSpec.normalizeId(id);
            title = title == null || title.isBlank() ? id : title;
            iconItem = iconItem == null || iconItem.isBlank() ? "minecraft:crafting_table" : iconItem;
            catalysts = (catalysts == null || catalysts.isEmpty()) ? List.of(iconItem) : List.copyOf(catalysts);
            width = width <= 0 ? 150 : width;
            height = height <= 0 ? 64 : height;
            bgTexWidth = bgTexWidth <= 0 ? 256 : bgTexWidth;
            bgTexHeight = bgTexHeight <= 0 ? 256 : bgTexHeight;
            slots = slots == null ? List.of() : List.copyOf(slots);
            arrows = arrows == null ? List.of() : List.copyOf(arrows);
            labels = labels == null ? List.of() : List.copyOf(labels);
        }
    }

    public record CustomRecipeDef(
            String id,
            String categoryId,
            Map<String, List<String>> itemSlots,
            Map<String, FluidAmount> fluidSlots,
            List<String> positionalInputs,
            List<String> positionalOutputs,
            Map<String, String> data,
            List<TextLabelSpec> extraLabels
    ) {
        public CustomRecipeDef {
            categoryId = ItemSpec.normalizeId(categoryId);
            id = (id == null || id.isBlank())
                    ? categoryId + "_recipe_" + Math.abs(Objects.hash(itemSlots, positionalInputs, positionalOutputs))
                    : ItemSpec.normalizeId(id);
            itemSlots = itemSlots == null ? Map.of() : copyMapOfLists(itemSlots);
            fluidSlots = fluidSlots == null ? Map.of() : Map.copyOf(fluidSlots);
            positionalInputs = positionalInputs == null ? List.of() : List.copyOf(positionalInputs);
            positionalOutputs = positionalOutputs == null ? List.of() : List.copyOf(positionalOutputs);
            data = data == null ? Map.of() : Map.copyOf(data);
            extraLabels = extraLabels == null ? List.of() : List.copyOf(extraLabels);
        }

        private static Map<String, List<String>> copyMapOfLists(Map<String, List<String>> src) {
            Map<String, List<String>> out = new LinkedHashMap<>();
            for (var e : src.entrySet()) {
                out.put(e.getKey(), e.getValue() == null ? List.of() : List.copyOf(e.getValue()));
            }
            return Collections.unmodifiableMap(out);
        }
    }

    public static String interpolate(String template, Map<String, String> data) {
        if (template == null || template.isEmpty() || data == null || data.isEmpty()) {
            return template == null ? "" : template;
        }
        String out = template;
        for (Map.Entry<String, String> e : data.entrySet()) {
            out = out.replace("{" + e.getKey() + "}", e.getValue() == null ? "" : e.getValue());
        }
        return out;
    }

    private JeiCategorySpec() {}
}
