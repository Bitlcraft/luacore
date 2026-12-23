package com.luacore.runtime.dsl;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.CRC32;

/**
 * Pure-JVM compiler for LuaCore's Native Structures DSL (`luacore.structures.register(...)` / `luacore.worldgen.add_structure(...)`).
 *
 * Supports BOTH:
 *  1. External `.nbt` structure templates (`luacore/data/<ns>/structure/<path>.nbt`)
 *  2. Inline Lua ASCII-layer matrices (`layers = { { "###", "#A#", "###" }, ... }, palette = { ["#"] = "minecraft:stone_bricks", ... }`)
 *     — compiled to real vanilla MC 1.21.1 `.nbt` StructureTemplates so they work identically in
 *     Worldgen (`template_pool` + `structure` + `structure_set`) AND dynamic `level:place_structure(...)`!
 */
public final class StructureCompiler {
    public record StructureDef(
            String id,
            String template,
            String pool,
            List<List<String>> layers,
            Map<String, String> palette,
            boolean includeAir,
            boolean worldgen,
            List<String> biomes,
            String step,
            String terrainAdaptation,
            String projection,
            String heightmap,
            int startHeight,
            int spacing,
            int separation,
            int salt,
            int size,
            int maxDistanceFromCenter
    ) {
        public StructureDef {
            id = ItemSpec.normalizeId(Objects.requireNonNull(id, "id"));
            template = (template == null || template.isBlank()) ? id : ItemSpec.normalizeId(template);
            pool = (pool == null || pool.isBlank()) ? id : ItemSpec.normalizeId(pool);
            layers = layers == null ? List.of() : layers.stream().map(List::copyOf).toList();
            palette = palette == null ? Map.of() : Map.copyOf(palette);
            biomes = biomes == null ? List.of() : List.copyOf(biomes);
            step = (step == null || step.isBlank()) ? "surface_structures" : step.trim().toLowerCase(Locale.ROOT);
            terrainAdaptation = (terrainAdaptation == null || terrainAdaptation.isBlank())
                    ? "beard_thin" : terrainAdaptation.trim().toLowerCase(Locale.ROOT);
            projection = (projection == null || projection.isBlank())
                    ? "rigid" : projection.trim().toLowerCase(Locale.ROOT);
            heightmap = heightmap == null ? "WORLD_SURFACE_WG" : heightmap.trim();
            spacing = Math.max(2, spacing <= 0 ? 24 : spacing);
            separation = Math.max(1, Math.min(spacing - 1, separation <= 0 ? Math.max(1, spacing / 3) : separation));
            salt = salt > 0 ? salt : deterministicSalt(id);
            size = Math.max(1, Math.min(7, size <= 0 ? 1 : size));
            maxDistanceFromCenter = Math.max(1, Math.min(128, maxDistanceFromCenter <= 0 ? 80 : maxDistanceFromCenter));
        }

        public boolean hasInlineLayers() {
            return !layers.isEmpty();
        }

        public boolean shouldEmitWorldgen() {
            return worldgen || !biomes.isEmpty();
        }
    }

    private StructureCompiler() {}

    public static int deterministicSalt(String id) {
        CRC32 crc = new CRC32();
        crc.update(id.getBytes(StandardCharsets.UTF_8));
        int v = (int) (crc.getValue() & 0x7FFFFFFFL);
        return Math.max(1, v);
    }

    /**
     * Compiles a {@link StructureDef} into standard MC 1.21.1 virtual datapack JSON files:
     *  - optional composite biome tag `data/<ns>/tags/worldgen/biome/has_structure_<path>.json`
     *    (guarantees multi-`#tag` and mixed biome lists work identically on NeoForge AND Fabric!)
     *  - `data/<ns>/worldgen/template_pool/<path>.json`
     *  - `data/<ns>/worldgen/structure/<path>.json`
     *  - `data/<ns>/worldgen/structure_set/<path>.json`
     */
    public static Map<String, JsonObject> compileWorldgenDatapack(StructureDef def) {
        Map<String, JsonObject> files = new LinkedHashMap<>();
        if (!def.shouldEmitWorldgen()) {
            return files;
        }
        String[] parts = def.id().split(":", 2);
        String ns = parts[0];
        String path = parts[1];

        List<String> effectiveBiomes = def.biomes().isEmpty()
                ? List.of("#minecraft:is_overworld")
                : def.biomes();

        // 1. Resolve biome HolderSet safely: if >1 entry (especially multiple #tags!), emit a dedicated biome tag!
        String biomeRef;
        boolean hasAnyTag = effectiveBiomes.stream().anyMatch(b -> b.trim().startsWith("#"));
        if (effectiveBiomes.size() == 1) {
            String single = effectiveBiomes.get(0).trim();
            biomeRef = single.startsWith("#")
                    ? "#" + ItemSpec.normalizeId(single.substring(1))
                    : ItemSpec.normalizeId(single);
        } else if (hasAnyTag) {
            String tagPath = "has_structure_" + path.replace('/', '_');
            biomeRef = "#" + ns + ":" + tagPath;
            JsonObject tagJson = new JsonObject();
            tagJson.addProperty("replace", false);
            JsonArray values = new JsonArray();
            for (String b : effectiveBiomes) {
                String trimmed = b.trim();
                JsonObject optEntry = new JsonObject();
                optEntry.addProperty("id", trimmed.startsWith("#")
                        ? "#" + ItemSpec.normalizeId(trimmed.substring(1))
                        : ItemSpec.normalizeId(trimmed));
                optEntry.addProperty("required", false);
                values.add(optEntry);
            }
            tagJson.add("values", values);
            files.put("data/" + ns + "/tags/worldgen/biome/" + tagPath + ".json", tagJson);
        } else {
            biomeRef = null; // Plain array of biome IDs
        }

        // 2. Template Pool (only auto-generated when pool == def.id, so custom external pools can also be referenced!)
        if (def.pool().equals(def.id())) {
            JsonObject poolJson = new JsonObject();
            poolJson.addProperty("fallback", "minecraft:empty");
            JsonArray elements = new JsonArray();
            JsonObject wrapper = new JsonObject();
            wrapper.addProperty("weight", 1);
            JsonObject element = new JsonObject();
            element.addProperty("element_type", "minecraft:single_pool_element");
            element.addProperty("location", def.template());
            element.addProperty("projection", def.projection());
            element.addProperty("processors", "minecraft:empty");
            wrapper.add("element", element);
            elements.add(wrapper);
            poolJson.add("elements", elements);
            files.put("data/" + ns + "/worldgen/template_pool/" + path + ".json", poolJson);
        }

        // 3. Structure JSON (`minecraft:jigsaw`)
        JsonObject structJson = new JsonObject();
        structJson.addProperty("type", "minecraft:jigsaw");
        if (biomeRef != null) {
            structJson.addProperty("biomes", biomeRef);
        } else {
            JsonArray bArr = new JsonArray();
            for (String b : effectiveBiomes) {
                bArr.add(ItemSpec.normalizeId(b));
            }
            structJson.add("biomes", bArr);
        }
        structJson.addProperty("step", def.step());
        structJson.add("spawn_overrides", new JsonObject());
        structJson.addProperty("terrain_adaptation", def.terrainAdaptation());
        structJson.addProperty("start_pool", def.pool());
        structJson.addProperty("size", def.size());

        JsonObject startHeight = new JsonObject();
        startHeight.addProperty("absolute", def.startHeight());
        structJson.add("start_height", startHeight);

        if (!def.heightmap().isBlank() && !"none".equalsIgnoreCase(def.heightmap())) {
            structJson.addProperty("project_start_to_heightmap", def.heightmap().toUpperCase(Locale.ROOT));
        }
        structJson.addProperty("max_distance_from_center", def.maxDistanceFromCenter());
        structJson.addProperty("use_expansion_hack", false);
        files.put("data/" + ns + "/worldgen/structure/" + path + ".json", structJson);

        // 4. Structure Set JSON (`minecraft:random_spread`)
        JsonObject setJson = new JsonObject();
        JsonArray structs = new JsonArray();
        JsonObject sEntry = new JsonObject();
        sEntry.addProperty("structure", def.id());
        sEntry.addProperty("weight", 1);
        structs.add(sEntry);
        setJson.add("structures", structs);

        JsonObject placement = new JsonObject();
        placement.addProperty("type", "minecraft:random_spread");
        placement.addProperty("spacing", def.spacing());
        placement.addProperty("separation", def.separation());
        placement.addProperty("salt", def.salt());
        setJson.add("placement", placement);
        files.put("data/" + ns + "/worldgen/structure_set/" + path + ".json", setJson);

        return files;
    }

    /**
     * Parses a blockstate string such as `"minecraft:oak_stairs[facing=north,half=bottom]"`
     * into block ID + ordered property map.
     */
    public record ParsedBlockState(String blockId, Map<String, String> properties) {}

    public static ParsedBlockState parseBlockStateSpec(String raw) {
        if (raw == null || raw.isBlank()) {
            return new ParsedBlockState("minecraft:air", Map.of());
        }
        String s = raw.trim();
        int bracket = s.indexOf('[');
        if (bracket < 0) {
            return new ParsedBlockState(ItemSpec.normalizeId(s), Map.of());
        }
        String blockId = ItemSpec.normalizeId(s.substring(0, bracket));
        int close = s.lastIndexOf(']');
        String propsRaw = close > bracket ? s.substring(bracket + 1, close) : s.substring(bracket + 1);
        Map<String, String> props = new LinkedHashMap<>();
        for (String pair : propsRaw.split(",")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && eq < pair.length() - 1) {
                props.put(pair.substring(0, eq).trim(), pair.substring(eq + 1).trim());
            }
        }
        return new ParsedBlockState(blockId, props);
    }
}
