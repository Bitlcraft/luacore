package com.luacore.mc.data;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.runtime.dsl.IngredientSpec;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.dsl.LootRuleSpec;
import com.luacore.runtime.vm.LuaCoreRuntime;
import com.luacore.runtime.vm.LuaUtf8;
import com.luacore.runtime.vm.LuaValueCodec;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.Biome;
import org.jetbrains.annotations.Nullable;
import org.squiddev.cobalt.*;
import org.squiddev.cobalt.function.LibFunction;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;

/**
 * Built-in LootJS-grade Loot Modification Engine!
 * Supports filtering by block, entity, chest, fishing, archaeology, exact table ID, or regex,
 * with conditions (killed_by_player, tool, enchantment, biome, stage, chance) and
 * add / remove / replace / clear actions.
 */
public final class LootEngine {
    private final LuaCoreRuntime runtime;
    private final List<LootRuleSpec.Rule> rules = new CopyOnWriteArrayList<>();

    public LootEngine(LuaCoreRuntime runtime) {
        this.runtime = runtime;
    }

    public void reset() {
        rules.clear();
    }

    public List<LootRuleSpec.Rule> rules() {
        return Collections.unmodifiableList(rules);
    }

    public void installLuaBindings() {
        LuaTable tbl = new LuaTable();
        tbl.rawset("on_block", createRuleFn(LootRuleSpec.TargetKind.BLOCK));
        tbl.rawset("on_entity", createRuleFn(LootRuleSpec.TargetKind.ENTITY));
        tbl.rawset("on_chest", createRuleFn(LootRuleSpec.TargetKind.CHEST));
        tbl.rawset("on_fishing", createNoTargetRuleFn(LootRuleSpec.TargetKind.FISHING));
        tbl.rawset("on_archaeology", createNoTargetRuleFn(LootRuleSpec.TargetKind.ARCHAEOLOGY));
        tbl.rawset("on_table", createRuleFn(LootRuleSpec.TargetKind.TABLE_ID));
        tbl.rawset("on_regex", createRuleFn(LootRuleSpec.TargetKind.TABLE_REGEX));
        tbl.rawset("on_all", createNoTargetRuleFn(LootRuleSpec.TargetKind.ALL));
        runtime.luacoreTable().rawset("loot", tbl);
    }

    private LibFunction createRuleFn(LootRuleSpec.TargetKind kind) {
        return LibFunction.create((s, targetVal, specVal) -> {
            String target = LuaUtf8.checkString(targetVal);
            Pattern pat = kind == LootRuleSpec.TargetKind.TABLE_REGEX ? Pattern.compile(target) : null;
            rules.add(parseRule(kind, target, pat, specVal.checkTable()));
            return Constants.TRUE;
        });
    }

    private LibFunction createNoTargetRuleFn(LootRuleSpec.TargetKind kind) {
        return LibFunction.create((s, specVal) -> {
            rules.add(parseRule(kind, null, null, specVal.checkTable()));
            return Constants.TRUE;
        });
    }

    private static LootRuleSpec.Rule parseRule(LootRuleSpec.TargetKind kind, String targetId, Pattern pat, LuaTable cfg) throws LuaError {
        LootRuleSpec.Condition cond = LootRuleSpec.Condition.ALWAYS;
        LuaValue condVal = cfg.rawget("when");
        if (condVal instanceof LuaTable ct) {
            cond = new LootRuleSpec.Condition(
                    LuaValueCodec.optBool(ct, "killed_by_player", false),
                    LuaValueCodec.optString(ct, "tool", null),
                    LuaValueCodec.optString(ct, "enchantment", null),
                    LuaValueCodec.optInt(ct, "min_level", 1),
                    LuaValueCodec.optString(ct, "biome", null),
                    LuaValueCodec.optString(ct, "stage", null),
                    LuaValueCodec.optDouble(ct, "chance", 1.0)
            );
        }

        List<LootRuleSpec.Action> actions = new ArrayList<>();
        if (LuaValueCodec.optBool(cfg, "clear", false)) {
            actions.add(new LootRuleSpec.Action(LootRuleSpec.ActionKind.CLEAR_DROPS, null, null, 0, 0, 1.0, false, false));
        }

        // remove = "minecraft:cobblestone" or { "a", "b" }
        for (String rem : LuaValueCodec.toStringList(cfg.rawget("remove"))) {
            actions.add(new LootRuleSpec.Action(
                    LootRuleSpec.ActionKind.REMOVE_ITEM, null, IngredientSpec.parse(rem), 0, 0, 1.0, false, false));
        }

        // add = { { item = "my_pack:ruby", chance = 0.2, min = 1, max = 3, fortune = true }, "minecraft:diamond" }
        LuaValue addVal = cfg.rawget("add");
        if (addVal.isString()) {
            ItemSpec spec = ItemSpec.parse(LuaUtf8.toJava(addVal));
            actions.add(new LootRuleSpec.Action(LootRuleSpec.ActionKind.ADD_ITEM, spec, null, spec.count(), spec.count(), 1.0, false, false));
        } else if (addVal instanceof LuaTable at) {
            if (LuaValueCodec.isSequentialArray(at)) {
                for (int i = 1; i <= at.length(); i++) {
                    actions.add(parseAddAction(at.rawget(i)));
                }
            } else {
                actions.add(parseAddAction(at));
            }
        }

        // replace = { from = "minecraft:iron_ore", to = "my_pack:crushed_iron" }
        LuaValue replVal = cfg.rawget("replace");
        if (replVal instanceof LuaTable rt) {
            String from = LuaUtf8.checkString(rt.rawget("from"));
            String to = LuaUtf8.checkString(rt.rawget("to"));
            ItemSpec toSpec = ItemSpec.parse(to);
            actions.add(new LootRuleSpec.Action(
                    LootRuleSpec.ActionKind.REPLACE_ITEM, toSpec, IngredientSpec.parse(from),
                    toSpec.count(), toSpec.count(), LuaValueCodec.optDouble(rt, "chance", 1.0), false, false));
        }

        return new LootRuleSpec.Rule(kind, targetId, pat, cond, actions);
    }

    private static LootRuleSpec.Action parseAddAction(LuaValue val) throws LuaError {
        if (val.isString()) {
            ItemSpec spec = ItemSpec.parse(LuaUtf8.toJava(val));
            return new LootRuleSpec.Action(LootRuleSpec.ActionKind.ADD_ITEM, spec, null, spec.count(), spec.count(), 1.0, false, false);
        }
        LuaTable t = val.checkTable();
        ItemSpec spec = ItemSpec.parse(LuaUtf8.checkString(t.rawget("item")));
        int min = LuaValueCodec.optInt(t, "min", spec.count());
        int max = LuaValueCodec.optInt(t, "max", Math.max(min, spec.count()));
        double chance = LuaValueCodec.optDouble(t, "chance", 1.0);
        boolean fortune = LuaValueCodec.optBool(t, "fortune", false);
        boolean looting = LuaValueCodec.optBool(t, "looting", false);
        return new LootRuleSpec.Action(LootRuleSpec.ActionKind.ADD_ITEM, spec, null, min, max, chance, fortune, looting);
    }

    public record LootEvalContext(
            boolean killedByPlayer,
            @Nullable ItemStack tool,
            @Nullable Holder<Biome> biome,
            int fortuneLevel,
            int lootingLevel,
            java.util.function.Predicate<String> hasStage
    ) {}

    /**
     * Backwards-compatible overload (delegates to full context evaluation).
     */
    public void applyRulesToDrops(String tableId, List<ItemStack> drops, boolean killedByPlayer,
                                  java.util.function.Predicate<String> hasStage, Random random) {
        applyRulesToDrops(tableId, drops,
                new LootEvalContext(killedByPlayer, ItemStack.EMPTY, null, 0, 0, hasStage), random);
    }

    /**
     * Evaluates matching rules against a generated loot list (including `killed_by_player`, `tool`,
     * `enchantment` + `min_level`, `biome` ID or `#tag`, `stage`, `chance`, `fortune`, and `looting`!).
     */
    public void applyRulesToDrops(String tableId, List<ItemStack> drops, LootEvalContext ctx, Random random) {
        if (rules.isEmpty()) return;
        ItemStack tool = ctx.tool() == null ? ItemStack.EMPTY : ctx.tool();

        for (LootRuleSpec.Rule rule : rules) {
            if (!rule.matchesTable(tableId, "")) continue;
            LootRuleSpec.Condition c = rule.condition();
            if (c.killedByPlayer() && !ctx.killedByPlayer()) continue;
            if (c.requiredStage() != null && !ctx.hasStage().test(c.requiredStage())) continue;
            if (c.requiredTool() != null && !c.requiredTool().isBlank()) {
                if (tool.isEmpty() || !ItemBridge.matchesIngredient(IngredientSpec.parse(c.requiredTool()), tool)) {
                    continue;
                }
            }
            if (c.requiredEnchantment() != null && !c.requiredEnchantment().isBlank()) {
                int lvl = getEnchantmentLevel(tool, c.requiredEnchantment());
                if (lvl < Math.max(1, c.minEnchantmentLevel())) {
                    continue;
                }
            }
            if (c.biomeFilter() != null && !c.biomeFilter().isBlank()) {
                if (!matchesBiome(ctx.biome(), c.biomeFilter())) {
                    continue;
                }
            }
            if (c.randomChance() < 1.0 && random.nextDouble() > c.randomChance()) continue;

            for (LootRuleSpec.Action action : rule.actions()) {
                switch (action.kind()) {
                    case CLEAR_DROPS -> drops.clear();
                    case REMOVE_ITEM -> {
                        drops.removeIf(st -> ItemBridge.matchesIngredient(action.matchIngredient(), st));
                    }
                    case REPLACE_ITEM -> {
                        for (int i = 0; i < drops.size(); i++) {
                            if (ItemBridge.matchesIngredient(action.matchIngredient(), drops.get(i))
                                    && (action.chance() >= 1.0 || random.nextDouble() <= action.chance())) {
                                ItemStack rep = ItemBridge.fromItemSpec(action.item());
                                if (!rep.isEmpty()) drops.set(i, rep);
                            }
                        }
                    }
                    case ADD_ITEM -> {
                        if (action.chance() >= 1.0 || random.nextDouble() <= action.chance()) {
                            int count = action.minCount() >= action.maxCount()
                                    ? action.minCount()
                                    : action.minCount() + random.nextInt(action.maxCount() - action.minCount() + 1);
                            if (action.applyFortune() && ctx.fortuneLevel() > 0) {
                                int bonus = random.nextInt(ctx.fortuneLevel() + 2) - 1;
                                if (bonus > 0) count *= (bonus + 1);
                            }
                            if (action.applyLooting() && ctx.lootingLevel() > 0) {
                                count += random.nextInt(ctx.lootingLevel() + 1);
                            }
                            ItemStack added = ItemBridge.fromItemSpec(action.item().withCount(Math.max(1, count)));
                            if (!added.isEmpty()) drops.add(added);
                        }
                    }
                }
            }
        }
    }

    public static int getEnchantmentLevel(@Nullable ItemStack stack, String enchantmentId) {
        if (stack == null || stack.isEmpty() || enchantmentId == null || enchantmentId.isBlank()) return 0;
        String target = LuaCoreConstants.parseId(enchantmentId).toString();
        var enchants = stack.getEnchantments();
        for (var entry : enchants.entrySet()) {
            if (entry.getKey().getRegisteredName().equals(target)) {
                return entry.getIntValue();
            }
        }
        return 0;
    }

    private static boolean matchesBiome(@Nullable Holder<Biome> biome, String filter) {
        if (biome == null) return false;
        String trimmed = filter.trim();
        if (trimmed.startsWith("#")) {
            TagKey<Biome> tag = TagKey.create(Registries.BIOME, LuaCoreConstants.parseId(trimmed.substring(1)));
            return biome.is(tag);
        }
        String target = LuaCoreConstants.parseId(trimmed).toString();
        return biome.unwrapKey().map(k -> k.location().toString().equals(target)).orElse(false);
    }
}
