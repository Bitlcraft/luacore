package com.luacore.runtime.dsl;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-JVM AST for LuaCore's Ingredient string/table DSL:
 *   "-"                -> EMPTY
 *   "*"                -> WILDCARD
 *   "minecraft:apple"  -> ITEM
 *   "2x #c:ingots/iron"-> TAG (count = 2)
 *   "@create"          -> MOD
 *   "%building_blocks" -> CREATIVE_TAB
 *   "/.*_ingot$/"      -> REGEX
 *   or / and / except  -> compound boolean composition
 */
public sealed interface IngredientSpec permits
        IngredientSpec.Empty,
        IngredientSpec.Wildcard,
        IngredientSpec.ItemRef,
        IngredientSpec.TagRef,
        IngredientSpec.ModRef,
        IngredientSpec.TabRef,
        IngredientSpec.RegexRef,
        IngredientSpec.Union,
        IngredientSpec.Intersection,
        IngredientSpec.Subtraction {

    Pattern COUNT_PREFIX = Pattern.compile("^(\\d+)\\s*[xX]\\s+(.+)$");

    default int count() {
        return 1;
    }

    default IngredientSpec or(IngredientSpec other) {
        return new Union(List.of(this, other));
    }

    default IngredientSpec and(IngredientSpec other) {
        return new Intersection(List.of(this, other));
    }

    default IngredientSpec except(IngredientSpec excluded) {
        return new Subtraction(this, excluded);
    }

    record Empty() implements IngredientSpec {}
    record Wildcard() implements IngredientSpec {}
    record ItemRef(ItemSpec item) implements IngredientSpec {
        @Override
        public int count() {
            return item.count();
        }
    }
    record TagRef(String tagId, int count) implements IngredientSpec {
        public TagRef {
            tagId = ItemSpec.normalizeId(tagId.startsWith("#") ? tagId.substring(1) : tagId);
            if (count < 1) count = 1;
        }
    }
    record ModRef(String modId, int count) implements IngredientSpec {
        public ModRef {
            modId = modId.trim().toLowerCase(Locale.ROOT);
            if (count < 1) count = 1;
        }
    }
    record TabRef(String tabId, int count) implements IngredientSpec {
        public TabRef {
            tabId = ItemSpec.normalizeId(tabId);
            if (count < 1) count = 1;
        }
    }
    record RegexRef(Pattern pattern, int count) implements IngredientSpec {
        public RegexRef {
            if (count < 1) count = 1;
        }
    }
    record Union(List<IngredientSpec> children) implements IngredientSpec {}
    record Intersection(List<IngredientSpec> children) implements IngredientSpec {}
    record Subtraction(IngredientSpec base, IngredientSpec excluded) implements IngredientSpec {}

    static IngredientSpec parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return new Empty();
        }
        String s = raw.trim();
        if (s.equals("-")) {
            return new Empty();
        }
        if (s.equals("*")) {
            return new Wildcard();
        }

        int count = 1;
        Matcher countMatcher = COUNT_PREFIX.matcher(s);
        if (countMatcher.matches()) {
            count = Math.max(1, Integer.parseInt(countMatcher.group(1)));
            s = countMatcher.group(2).trim();
        }

        if (s.startsWith("#")) {
            return new TagRef(s.substring(1), count);
        }
        if (s.startsWith("@")) {
            return new ModRef(s.substring(1), count);
        }
        if (s.startsWith("%")) {
            return new TabRef(s.substring(1), count);
        }
        if (s.length() >= 2 && s.startsWith("/") && s.endsWith("/")) {
            return new RegexRef(Pattern.compile(s.substring(1, s.length() - 1)), count);
        }
        ItemSpec spec = ItemSpec.parse(s).withCount(count);
        return new ItemRef(spec);
    }
}
