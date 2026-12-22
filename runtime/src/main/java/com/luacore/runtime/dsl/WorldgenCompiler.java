package com.luacore.runtime.dsl;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Compiles high-level Lua Worldgen DSL definitions into standard MC 1.21.1 virtual datapack JSONs:
 *  - `data/<ns>/worldgen/configured_feature/<path>.json`
 *  - `data/<ns>/worldgen/placed_feature/<path>.json`
 *  - `data/<ns>/neoforge/biome_modifier/<path>.json` (for NeoForge)
 *  - plus portable spec metadata consumed by Fabric's `BiomeModifications` API!
 *
 * Solves KubeJS's complete abandonment of worldgen in 1.20.1 and 1.21+.
 */
public final class WorldgenCompiler {
    public record OreTarget(String matchBlockOrTag, String replaceWithBlock) {}

    public record OreSpec(
            String id,
            List<OreTarget> targets,
            List<String> biomes,
            int veinSize,
            int countPerChunk,
            int minY,
            int maxY,
            String distribution, // "uniform" or "triangle"
            double discardChanceOnAir,
            String step // e.g. "underground_ores"
    ) {
        public OreSpec {
            id = ItemSpec.normalizeId(Objects.requireNonNull(id, "id"));
            targets = List.copyOf(targets);
            biomes = biomes == null || biomes.isEmpty() ? List.of("#minecraft:is_overworld") : List.copyOf(biomes);
            veinSize = Math.max(1, veinSize);
            countPerChunk = Math.max(1, countPerChunk);
            distribution = distribution == null ? "triangle" : distribution.trim().toLowerCase(Locale.ROOT);
            discardChanceOnAir = Math.max(0.0, Math.min(1.0, discardChanceOnAir));
            step = step == null || step.isBlank() ? "underground_ores" : step.trim().toLowerCase(Locale.ROOT);
        }
    }

    public record CompiledOreDatapack(
            String configuredFeaturePath,
            JsonObject configuredFeatureJson,
            String placedFeaturePath,
            JsonObject placedFeatureJson,
            String neoForgeBiomeModifierPath,
            JsonObject neoForgeBiomeModifierJson
    ) {}

    private WorldgenCompiler() {}

    public static CompiledOreDatapack compileOre(OreSpec spec) {
        String[] parts = spec.id().split(":", 2);
        String ns = parts[0];
        String path = parts[1];

        // 1. Configured Feature
        JsonObject configured = new JsonObject();
        configured.addProperty("type", "minecraft:ore");
        JsonObject config = new JsonObject();
        config.addProperty("size", spec.veinSize());
        config.addProperty("discard_chance_on_air_exposure", spec.discardChanceOnAir());
        JsonArray targetsArr = new JsonArray();
        for (OreTarget target : spec.targets()) {
            JsonObject t = new JsonObject();
            JsonObject rule = new JsonObject();
            String match = target.matchBlockOrTag().trim();
            if (match.startsWith("#")) {
                rule.addProperty("predicate_type", "minecraft:tag_match");
                rule.addProperty("tag", ItemSpec.normalizeId(match.substring(1)));
            } else {
                rule.addProperty("predicate_type", "minecraft:block_match");
                rule.addProperty("block", ItemSpec.normalizeId(match));
            }
            t.add("target", rule);

            JsonObject state = new JsonObject();
            state.addProperty("Name", ItemSpec.normalizeId(target.replaceWithBlock()));
            t.add("state", state);
            targetsArr.add(t);
        }
        config.add("targets", targetsArr);
        configured.add("config", config);

        // 2. Placed Feature
        JsonObject placed = new JsonObject();
        placed.addProperty("feature", spec.id());
        JsonArray placements = new JsonArray();

        JsonObject countMod = new JsonObject();
        countMod.addProperty("type", "minecraft:count");
        countMod.addProperty("count", spec.countPerChunk());
        placements.add(countMod);

        JsonObject inSquare = new JsonObject();
        inSquare.addProperty("type", "minecraft:in_square");
        placements.add(inSquare);

        JsonObject heightRange = new JsonObject();
        heightRange.addProperty("type", "minecraft:height_range");
        JsonObject height = new JsonObject();
        height.addProperty("type", spec.distribution().equals("uniform") ? "minecraft:uniform" : "minecraft:trapezoid");
        JsonObject minIncl = new JsonObject();
        minIncl.addProperty("absolute", spec.minY());
        JsonObject maxIncl = new JsonObject();
        maxIncl.addProperty("absolute", spec.maxY());
        height.add("min_inclusive", minIncl);
        height.add("max_inclusive", maxIncl);
        heightRange.add("height", height);
        placements.add(heightRange);

        JsonObject biomeFilter = new JsonObject();
        biomeFilter.addProperty("type", "minecraft:biome");
        placements.add(biomeFilter);

        placed.add("placement", placements);

        // 3. NeoForge Biome Modifier
        JsonObject modifier = new JsonObject();
        modifier.addProperty("type", "neoforge:add_features");
        if (spec.biomes().size() == 1) {
            modifier.addProperty("biomes", spec.biomes().get(0));
        } else {
            JsonArray bArr = new JsonArray();
            spec.biomes().forEach(bArr::add);
            modifier.add("biomes", bArr);
        }
        modifier.addProperty("features", spec.id());
        modifier.addProperty("step", spec.step());

        return new CompiledOreDatapack(
                "data/" + ns + "/worldgen/configured_feature/" + path + ".json",
                configured,
                "data/" + ns + "/worldgen/placed_feature/" + path + ".json",
                placed,
                "data/" + ns + "/neoforge/biome_modifier/add_" + path + ".json",
                modifier
        );
    }

    /**
     * Generates a virtual no-op configured_feature override JSON to cleanly disable any vanilla/modded feature.
     */
    public static JsonObject compileNoOpFeature() {
        JsonObject obj = new JsonObject();
        obj.addProperty("type", "minecraft:no_op");
        obj.add("config", new JsonObject());
        return obj;
    }

    /**
     * Generates a NeoForge remove_features biome modifier JSON.
     */
    public static JsonObject compileRemoveFeaturesModifier(List<String> biomes, List<String> placedFeatures, String step) {
        JsonObject obj = new JsonObject();
        obj.addProperty("type", "neoforge:remove_features");
        if (biomes.size() == 1) {
            obj.addProperty("biomes", biomes.get(0));
        } else {
            JsonArray arr = new JsonArray();
            biomes.forEach(arr::add);
            obj.add("biomes", arr);
        }
        if (placedFeatures.size() == 1) {
            obj.addProperty("features", ItemSpec.normalizeId(placedFeatures.get(0)));
        } else {
            JsonArray arr = new JsonArray();
            placedFeatures.forEach(f -> arr.add(ItemSpec.normalizeId(f)));
            obj.add("features", arr);
        }
        if (step != null && !step.isBlank()) {
            obj.addProperty("steps", step);
        }
        return obj;
    }
}
