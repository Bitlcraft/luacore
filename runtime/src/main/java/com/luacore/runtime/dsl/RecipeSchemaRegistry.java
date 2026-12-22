package com.luacore.runtime.dsl;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registry of built-in and user/addon-supplied declarative Recipe Schemas.
 */
public final class RecipeSchemaRegistry {
    private final Map<String, RecipeSchema> schemas = new ConcurrentHashMap<>();

    public RecipeSchemaRegistry() {
        registerBuiltins();
    }

    public void register(RecipeSchema schema) {
        schemas.put(schema.recipeTypeId(), schema);
    }

    public Optional<RecipeSchema> get(String recipeTypeId) {
        if (recipeTypeId == null || recipeTypeId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(schemas.get(ItemSpec.normalizeId(recipeTypeId)));
    }

    public Collection<RecipeSchema> all() {
        return Collections.unmodifiableCollection(schemas.values());
    }

    public void clearCustomAndRestoreBuiltins() {
        schemas.clear();
        registerBuiltins();
    }

    private void registerBuiltins() {
        // Smelting / Cooking family
        for (String type : List.of("minecraft:smelting", "minecraft:blasting", "minecraft:smoking", "minecraft:campfire_cooking")) {
            int defaultTime = switch (type) {
                case "minecraft:blasting", "minecraft:smoking" -> 100;
                case "minecraft:campfire_cooking" -> 600;
                default -> 200;
            };
            register(new RecipeSchema(type, "Vanilla cooking recipe (" + type + ")", List.of(
                    new RecipeSchema.Field("input", "ingredient", RecipeSchema.Role.INPUT_ITEM, true, null, "Input item or #tag"),
                    new RecipeSchema.Field("output", "result", RecipeSchema.Role.OUTPUT_ITEM, true, null, "Output item stack"),
                    new RecipeSchema.Field("xp", "experience", RecipeSchema.Role.FLOAT, false, 0.1, "Experience awarded"),
                    new RecipeSchema.Field("time", "cookingtime", RecipeSchema.Role.INT, false, defaultTime, "Cooking time in ticks")
            )));
        }

        // Stonecutting
        register(new RecipeSchema("minecraft:stonecutting", "Vanilla stonecutter recipe", List.of(
                new RecipeSchema.Field("input", "ingredient", RecipeSchema.Role.INPUT_ITEM, true, null, "Input item or #tag"),
                new RecipeSchema.Field("output", "result", RecipeSchema.Role.OUTPUT_ITEM, true, null, "Output item stack")
        )));

        // Smithing Transform (1.20+ / 1.21)
        register(new RecipeSchema("minecraft:smithing_transform", "Vanilla 1.21 smithing table transform recipe", List.of(
                new RecipeSchema.Field("template", "template", RecipeSchema.Role.INPUT_ITEM, true, null, "Smithing template"),
                new RecipeSchema.Field("base", "base", RecipeSchema.Role.INPUT_ITEM, true, null, "Base equipment item"),
                new RecipeSchema.Field("addition", "addition", RecipeSchema.Role.INPUT_ITEM, true, null, "Upgrade material"),
                new RecipeSchema.Field("output", "result", RecipeSchema.Role.OUTPUT_ITEM, true, null, "Upgraded output item")
        )));
    }
}
