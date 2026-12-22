package com.luacore.mc.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.luacore.mc.pack.VirtualPackManager;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.vm.LuaCoreRuntime;
import com.luacore.runtime.vm.LuaValueCodec;
import net.minecraft.core.registries.BuiltInRegistries;
import org.squiddev.cobalt.*;
import org.squiddev.cobalt.function.LibFunction;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Unified Tag Engine for Minecraft 1.21.1 (singular `tags/item/`, `tags/block/`, `tags/fluid/`, `tags/entity_type/`, etc.).
 * Accepts `#` consistently in both target and source arguments and supports native regex pattern matching (`add_matching`).
 */
public final class TagEngine {
    public record TagKeySpec(String registry, String tagId) {}

    private final LuaCoreRuntime runtime;
    private final VirtualPackManager virtualPacks;
    private final Map<TagKeySpec, LinkedHashSet<String>> additions = new LinkedHashMap<>();
    private final Map<TagKeySpec, LinkedHashSet<String>> removals = new LinkedHashMap<>();
    private final Set<TagKeySpec> replaceAllFlags = new HashSet<>();

    public TagEngine(LuaCoreRuntime runtime, VirtualPackManager virtualPacks) {
        this.runtime = runtime;
        this.virtualPacks = virtualPacks;
    }

    public void reset() {
        additions.clear();
        removals.clear();
        replaceAllFlags.clear();
    }

    public void addDirect(String registry, String tagId, String entry) {
        TagKeySpec key = new TagKeySpec(normalizeRegistry(registry), normalizeTagId(tagId));
        additions.computeIfAbsent(key, k -> new LinkedHashSet<>()).add(normalizeEntry(entry));
        flushTagJson(key);
    }

    public void installLuaBindings() {
        LuaTable tbl = new LuaTable();

        // luacore.tags.add("item", "c:gems/ruby", "my_pack:ruby") or list of entries
        tbl.rawset("add", LibFunction.create((s, regVal, tagVal, entryVal) -> {
            String reg = normalizeRegistry(regVal.checkString());
            String tagId = normalizeTagId(tagVal.checkString());
            TagKeySpec key = new TagKeySpec(reg, tagId);
            LinkedHashSet<String> set = additions.computeIfAbsent(key, k -> new LinkedHashSet<>());
            for (String entry : LuaValueCodec.toStringList(entryVal)) {
                set.add(normalizeEntry(entry));
            }
            flushTagJson(key);
            return Constants.TRUE;
        }));

        // luacore.tags.remove("item", "minecraft:planks", "minecraft:oak_planks")
        tbl.rawset("remove", LibFunction.create((s, regVal, tagVal, entryVal) -> {
            String reg = normalizeRegistry(regVal.checkString());
            String tagId = normalizeTagId(tagVal.checkString());
            TagKeySpec key = new TagKeySpec(reg, tagId);
            LinkedHashSet<String> rem = removals.computeIfAbsent(key, k -> new LinkedHashSet<>());
            for (String entry : LuaValueCodec.toStringList(entryVal)) {
                rem.add(normalizeEntry(entry));
            }
            return Constants.TRUE;
        }));

        // luacore.tags.remove_all("item", "c:ingots/tin")
        tbl.rawset("remove_all", LibFunction.create((s, regVal, tagVal) -> {
            TagKeySpec key = new TagKeySpec(normalizeRegistry(regVal.checkString()), normalizeTagId(tagVal.checkString()));
            replaceAllFlags.add(key);
            additions.remove(key);
            flushTagJson(key);
            return Constants.TRUE;
        }));

        // luacore.tags.add_matching("item", "my_pack:all_swords", ".*_sword$")
        tbl.rawset("add_matching", LibFunction.createV((s, args) -> {
            String reg = normalizeRegistry(args.arg(1).checkString());
            String tagId = normalizeTagId(args.arg(2).checkString());
            Pattern include = Pattern.compile(args.arg(3).checkString());
            Pattern exclude = args.count() >= 4 && !args.arg(4).isNil()
                    ? Pattern.compile(args.arg(4).checkString()) : null;

            TagKeySpec key = new TagKeySpec(reg, tagId);
            LinkedHashSet<String> set = additions.computeIfAbsent(key, k -> new LinkedHashSet<>());
            int count = 0;

            if ("item".equals(reg)) {
                for (var rl : BuiltInRegistries.ITEM.keySet()) {
                    String id = rl.toString();
                    if (include.matcher(id).find() && (exclude == null || !exclude.matcher(id).find())) {
                        set.add(id);
                        count++;
                    }
                }
            } else if ("block".equals(reg)) {
                for (var rl : BuiltInRegistries.BLOCK.keySet()) {
                    String id = rl.toString();
                    if (include.matcher(id).find() && (exclude == null || !exclude.matcher(id).find())) {
                        set.add(id);
                        count++;
                    }
                }
            }
            flushTagJson(key);
            return ValueFactory.valueOf(count);
        }));

        runtime.luacoreTable().rawset("tags", tbl);
    }

    private void flushTagJson(TagKeySpec key) {
        JsonObject root = new JsonObject();
        root.addProperty("replace", replaceAllFlags.contains(key));
        JsonArray values = new JsonArray();
        Set<String> entries = additions.getOrDefault(key, new LinkedHashSet<>());
        for (String e : entries) {
            JsonObject entryObj = new JsonObject();
            entryObj.addProperty("id", e);
            entryObj.addProperty("required", false);
            values.add(entryObj);
        }
        root.add("values", values);

        String[] parts = key.tagId().split(":", 2);
        // MC 1.21 uses singular registry folder names (tags/item, tags/block, tags/fluid, tags/entity_type)
        virtualPacks.putDataJson("data/" + parts[0] + "/tags/" + key.registry() + "/" + parts[1] + ".json", root);
    }

    public Map<TagKeySpec, LinkedHashSet<String>> removals() {
        return Collections.unmodifiableMap(removals);
    }

    private static String normalizeRegistry(String raw) {
        String s = raw.trim().toLowerCase(Locale.ROOT);
        return switch (s) {
            case "items" -> "item";
            case "blocks" -> "block";
            case "fluids" -> "fluid";
            case "entity_types", "entities" -> "entity_type";
            case "biomes" -> "worldgen/biome";
            default -> s;
        };
    }

    private static String normalizeTagId(String raw) {
        String s = raw.trim();
        if (s.startsWith("#")) s = s.substring(1);
        return ItemSpec.normalizeId(s);
    }

    private static String normalizeEntry(String raw) {
        String s = raw.trim();
        if (s.startsWith("#")) {
            return "#" + ItemSpec.normalizeId(s.substring(1));
        }
        return ItemSpec.normalizeId(s);
    }
}
