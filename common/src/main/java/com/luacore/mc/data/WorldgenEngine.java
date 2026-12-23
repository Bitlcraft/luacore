package com.luacore.mc.data;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.pack.VirtualPackManager;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.dsl.WorldgenCompiler;
import com.luacore.runtime.vm.LuaCoreRuntime;
import com.luacore.runtime.vm.LuaValueCodec;
import net.minecraft.core.registries.BuiltInRegistries;
import org.squiddev.cobalt.Constants;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.ValueFactory;
import org.squiddev.cobalt.function.LibFunction;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Live Worldgen DSL for MC 1.21.1!
 * Solves KubeJS's complete removal of worldgen in 1.20.1 & 1.21+:
 * Compiles high-level Lua definitions into valid MC 1.21.1 virtual datapack JSONs
 * (ConfiguredFeature + PlacedFeature + NeoForge BiomeModifiers) AND retains portable specs for Fabric BiomeModifications.
 */
public final class WorldgenEngine {
    public record RemovedFeatureSpec(List<String> biomes, List<String> features, String step) {}

    private final LuaCoreRuntime runtime;
    private final VirtualPackManager virtualPacks;
    private final List<WorldgenCompiler.OreSpec> ores = new CopyOnWriteArrayList<>();
    private final List<RemovedFeatureSpec> removals = new CopyOnWriteArrayList<>();
    private int removalCounter = 1;

    public WorldgenEngine(LuaCoreRuntime runtime, VirtualPackManager virtualPacks) {
        this.runtime = runtime;
        this.virtualPacks = virtualPacks;
    }

    public void reset() {
        ores.clear();
        removals.clear();
        removalCounter = 1;
    }

    public List<WorldgenCompiler.OreSpec> ores() { return Collections.unmodifiableList(ores); }
    public List<RemovedFeatureSpec> removals() { return Collections.unmodifiableList(removals); }

    public void installLuaBindings() {
        LuaTable tbl = new LuaTable();

        // luacore.worldgen.add_ore("my_pack:ruby_ore", { block = "my_pack:ruby_ore", targets = ..., biomes = ..., vein_size = 8, count = 6, min_y = -32, max_y = 48 })
        tbl.rawset("add_ore", LibFunction.create((s, idVal, cfgVal) -> {
            String id = ItemSpec.normalizeId(idVal.checkString());
            LuaTable cfg = cfgVal.checkTable();

            List<WorldgenCompiler.OreTarget> targets = new ArrayList<>();
            LuaValue targetsVal = cfg.rawget("targets");
            if (targetsVal instanceof LuaTable tt) {
                for (int i = 1; i <= tt.length(); i++) {
                    LuaTable row = tt.rawget(i).checkTable();
                    targets.add(new WorldgenCompiler.OreTarget(
                            row.rawget("match").checkString(),
                            row.rawget("block").checkString()
                    ));
                }
            } else {
                String blockId = LuaValueCodec.optString(cfg, "block", id);
                String match = LuaValueCodec.optString(cfg, "replace", "#minecraft:stone_ore_replaceables");
                targets.add(new WorldgenCompiler.OreTarget(match, blockId));
                String deepslate = LuaValueCodec.optString(cfg, "deepslate_block", null);
                if (deepslate != null) {
                    targets.add(new WorldgenCompiler.OreTarget("#minecraft:deepslate_ore_replaceables", deepslate));
                }
            }

            List<String> biomes = LuaValueCodec.toStringList(cfg.rawget("biomes"));
            if (biomes.isEmpty()) biomes = List.of("#minecraft:is_overworld");

            WorldgenCompiler.OreSpec spec = new WorldgenCompiler.OreSpec(
                    id,
                    targets,
                    biomes,
                    LuaValueCodec.optInt(cfg, "vein_size", 8),
                    LuaValueCodec.optInt(cfg, "count", 8),
                    LuaValueCodec.optInt(cfg, "min_y", -64),
                    LuaValueCodec.optInt(cfg, "max_y", 64),
                    LuaValueCodec.optString(cfg, "distribution", "triangle"),
                    LuaValueCodec.optDouble(cfg, "discard_chance_on_air", 0.0),
                    LuaValueCodec.optString(cfg, "step", "underground_ores")
            );
            ores.add(spec);

            // In Server-Plugin / Dynamic Carrier mode, custom blocks aren't in BuiltInRegistries.BLOCK;
            // only emit datapack worldgen JSON when every target block exists natively in BuiltInRegistries.BLOCK!
            boolean allBlocksRegistered = true;
            for (WorldgenCompiler.OreTarget target : targets) {
                if (!BuiltInRegistries.BLOCK.containsKey(LuaCoreConstants.parseId(target.replaceWithBlock()))) {
                    LuaCoreConstants.LOG.info("[Worldgen] Skipping datapack ore '{}' because block '{}' is running in Dynamic Carrier / Server-Plugin mode.",
                            spec.id(), target.replaceWithBlock());
                    allBlocksRegistered = false;
                    break;
                }
            }
            if (allBlocksRegistered) {
                WorldgenCompiler.CompiledOreDatapack compiled = WorldgenCompiler.compileOre(spec);
                virtualPacks.putDataJson(compiled.configuredFeaturePath(), compiled.configuredFeatureJson());
                virtualPacks.putDataJson(compiled.placedFeaturePath(), compiled.placedFeatureJson());
                for (Map.Entry<String, com.google.gson.JsonObject> modEntry : compiled.neoForgeBiomeModifiers().entrySet()) {
                    virtualPacks.putDataJson(modEntry.getKey(), modEntry.getValue());
                }
            }
            return com.luacore.runtime.vm.LuaUtf8.toLua(spec.id());
        }));

        // luacore.worldgen.disable_feature("minecraft:ore_iron") -> writes no_op configured_feature override
        tbl.rawset("disable_feature", LibFunction.create((s, featureIdVal) -> {
            String full = ItemSpec.normalizeId(com.luacore.runtime.vm.LuaUtf8.checkString(featureIdVal));
            String[] parts = full.split(":", 2);
            virtualPacks.putDataJson("data/" + parts[0] + "/worldgen/configured_feature/" + parts[1] + ".json",
                    WorldgenCompiler.compileNoOpFeature());
            return Constants.TRUE;
        }));

        // luacore.worldgen.remove_features({ biomes = "#minecraft:is_overworld", features = { "minecraft:ore_iron_upper" }, step = "underground_ores" })
        tbl.rawset("remove_features", LibFunction.create((s, cfgVal) -> {
            LuaTable cfg = cfgVal.checkTable();
            List<String> biomes = LuaValueCodec.toStringList(cfg.rawget("biomes"));
            if (biomes.isEmpty()) biomes = List.of("#minecraft:is_overworld");
            List<String> features = LuaValueCodec.toStringList(cfg.rawget("features"));
            String step = LuaValueCodec.optString(cfg, "step", "underground_ores");
            removals.add(new RemovedFeatureSpec(biomes, features, step));

            for (com.google.gson.JsonObject modJson : WorldgenCompiler.compileRemoveFeaturesModifiers(biomes, features, step)) {
                virtualPacks.putDataJson(
                        "data/luacore/neoforge/biome_modifier/remove_features_" + (removalCounter++) + ".json",
                        modJson
                );
            }
            return Constants.TRUE;
        }));

        runtime.luacoreTable().rawset("worldgen", tbl);
    }
}
