package com.luacore.runtime.dsl;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Pure-JVM Loot Engine rule AST — built-in LootJS-grade loot table modification.
 */
public final class LootRuleSpec {
    public enum TargetKind {
        TABLE_ID,
        TABLE_REGEX,
        BLOCK,
        ENTITY,
        CHEST,
        FISHING,
        ARCHAEOLOGY,
        ALL
    }

    public record Condition(
            boolean killedByPlayer,
            String requiredTool,
            String requiredEnchantment,
            int minEnchantmentLevel,
            String biomeFilter,
            String requiredStage,
            double randomChance
    ) {
        public static final Condition ALWAYS = new Condition(false, null, null, 0, null, null, 1.0);
    }

    public enum ActionKind {
        ADD_ITEM,
        REMOVE_ITEM,
        REPLACE_ITEM,
        CLEAR_DROPS
    }

    public record Action(
            ActionKind kind,
            ItemSpec item,
            IngredientSpec matchIngredient,
            int minCount,
            int maxCount,
            double chance,
            boolean applyFortune,
            boolean applyLooting
    ) {}

    public record Rule(
            TargetKind targetKind,
            String targetId,
            Pattern targetPattern,
            Condition condition,
            List<Action> actions
    ) {
        public boolean matchesTable(String tableId, String category) {
            String norm = ItemSpec.normalizeId(tableId);
            return switch (targetKind) {
                case ALL -> true;
                case TABLE_ID -> norm.equals(ItemSpec.normalizeId(targetId));
                case TABLE_REGEX -> targetPattern != null && targetPattern.matcher(norm).find();
                case BLOCK -> norm.equals(blockTableId(targetId));
                case ENTITY -> norm.equals(entityTableId(targetId));
                case CHEST -> norm.contains(":chests/") && (targetId == null || norm.contains(targetId.toLowerCase(Locale.ROOT)));
                case FISHING -> norm.contains(":gameplay/fishing");
                case ARCHAEOLOGY -> norm.contains(":archaeology/");
            };
        }

        public static String blockTableId(String blockId) {
            String norm = ItemSpec.normalizeId(blockId);
            int idx = norm.indexOf(':');
            return norm.substring(0, idx) + ":blocks/" + norm.substring(idx + 1);
        }

        public static String entityTableId(String entityId) {
            String norm = ItemSpec.normalizeId(entityId);
            int idx = norm.indexOf(':');
            return norm.substring(0, idx) + ":entities/" + norm.substring(idx + 1);
        }
    }

    private LootRuleSpec() {}
}
