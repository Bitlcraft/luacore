package com.luacore.mc.data;

import com.luacore.mc.bridge.ItemBridge;
import com.luacore.runtime.dsl.IngredientSpec;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.dsl.LootRuleSpec;
import com.luacore.runtime.vm.LuaCoreRuntime;
import com.luacore.runtime.vm.LuaValueCodec;
import net.minecraft.world.item.ItemStack;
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
            String target = targetVal.checkString();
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
            ItemSpec spec = ItemSpec.parse(addVal.toString());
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
            String from = rt.rawget("from").checkString();
            String to = rt.rawget("to").checkString();
            ItemSpec toSpec = ItemSpec.parse(to);
            actions.add(new LootRuleSpec.Action(
                    LootRuleSpec.ActionKind.REPLACE_ITEM, toSpec, IngredientSpec.parse(from),
                    toSpec.count(), toSpec.count(), LuaValueCodec.optDouble(rt, "chance", 1.0), false, false));
        }

        return new LootRuleSpec.Rule(kind, targetId, pat, cond, actions);
    }

    private static LootRuleSpec.Action parseAddAction(LuaValue val) throws LuaError {
        if (val.isString()) {
            ItemSpec spec = ItemSpec.parse(val.toString());
            return new LootRuleSpec.Action(LootRuleSpec.ActionKind.ADD_ITEM, spec, null, spec.count(), spec.count(), 1.0, false, false);
        }
        LuaTable t = val.checkTable();
        ItemSpec spec = ItemSpec.parse(t.rawget("item").checkString());
        int min = LuaValueCodec.optInt(t, "min", spec.count());
        int max = LuaValueCodec.optInt(t, "max", Math.max(min, spec.count()));
        double chance = LuaValueCodec.optDouble(t, "chance", 1.0);
        boolean fortune = LuaValueCodec.optBool(t, "fortune", false);
        boolean looting = LuaValueCodec.optBool(t, "looting", false);
        return new LootRuleSpec.Action(LootRuleSpec.ActionKind.ADD_ITEM, spec, null, min, max, chance, fortune, looting);
    }

    /**
     * Evaluates matching rules against a generated loot list (invoked by NeoForge GlobalLootModifier / Fabric LootEvents).
     */
    public void applyRulesToDrops(String tableId, List<ItemStack> drops, boolean killedByPlayer,
                                  java.util.function.Predicate<String> hasStage, Random random) {
        if (rules.isEmpty()) return;
        for (LootRuleSpec.Rule rule : rules) {
            if (!rule.matchesTable(tableId, "")) continue;
            LootRuleSpec.Condition c = rule.condition();
            if (c.killedByPlayer() && !killedByPlayer) continue;
            if (c.requiredStage() != null && !hasStage.test(c.requiredStage())) continue;
            if (c.randomChance() < 1.0 && random.nextDouble() > c.randomChance()) continue;

            for (LootRuleSpec.Action action : rule.actions()) {
                switch (action.kind()) {
                    case CLEAR_DROPS -> drops.clear();
                    case REMOVE_ITEM -> {
                        var ing = ItemBridge.fromIngredientSpec(action.matchIngredient());
                        drops.removeIf(ing::test);
                    }
                    case REPLACE_ITEM -> {
                        var ing = ItemBridge.fromIngredientSpec(action.matchIngredient());
                        for (int i = 0; i < drops.size(); i++) {
                            if (ing.test(drops.get(i)) && (action.chance() >= 1.0 || random.nextDouble() <= action.chance())) {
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
                            ItemStack added = ItemBridge.fromItemSpec(action.item().withCount(Math.max(1, count)));
                            if (!added.isEmpty()) drops.add(added);
                        }
                    }
                }
            }
        }
    }
}
