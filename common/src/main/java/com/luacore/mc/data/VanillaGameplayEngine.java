package com.luacore.mc.data;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.runtime.dsl.IngredientSpec;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.vm.LuaCoreRuntime;
import com.luacore.runtime.vm.LuaUtf8;
import com.luacore.runtime.vm.LuaValueCodec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ComposterBlock;
import org.squiddev.cobalt.Constants;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.function.LibFunction;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Built-in "MoreJS" vanilla gameplay hooks:
 *  - Villager & Wandering Trader trades
 *  - Potion brewing recipes
 *  - Compostable recipes (with 1.21 villager AI flag!)
 *  - Furnace fuels (`burn_time`)
 *  - Strippable / Tillable / Oxidizable block transforms
 */
public final class VanillaGameplayEngine {
    public record VillagerTradeSpec(
            String profession,
            int level,
            String costA,
            String costB,
            String result,
            int maxUses,
            int villagerXp,
            float priceMultiplier
    ) {}

    public record BrewingSpec(String inputPotion, String reagentItem, String outputPotion) {}

    public record CompostableSpec(String itemOrTag, float chance, boolean villagerCompostable) {}

    public record FuelSpec(String itemOrTag, int burnTicks) {}

    private final LuaCoreRuntime runtime;
    private final List<VillagerTradeSpec> villagerTrades = new CopyOnWriteArrayList<>();
    private final List<VillagerTradeSpec> wanderingTrades = new CopyOnWriteArrayList<>();
    private final Set<String> clearedProfessions = Collections.synchronizedSet(new HashSet<>());
    private final List<BrewingSpec> brewingRecipes = new CopyOnWriteArrayList<>();
    private final List<CompostableSpec> compostables = new CopyOnWriteArrayList<>();
    private final Set<String> removedCompostables = Collections.synchronizedSet(new HashSet<>());
    private final List<FuelSpec> fuels = new CopyOnWriteArrayList<>();
    private final Map<String, String> strippables = new LinkedHashMap<>();
    private final Map<String, String> tillables = new LinkedHashMap<>();

    public VanillaGameplayEngine(LuaCoreRuntime runtime) {
        this.runtime = runtime;
    }

    public void reset() {
        villagerTrades.clear();
        wanderingTrades.clear();
        clearedProfessions.clear();
        brewingRecipes.clear();
        compostables.clear();
        removedCompostables.clear();
        fuels.clear();
        strippables.clear();
        tillables.clear();
    }

    public List<VillagerTradeSpec> villagerTrades() { return villagerTrades; }
    public List<VillagerTradeSpec> wanderingTrades() { return wanderingTrades; }
    public Set<String> clearedProfessions() { return clearedProfessions; }
    public List<BrewingSpec> brewingRecipes() { return brewingRecipes; }
    public List<CompostableSpec> compostables() { return compostables; }
    public Set<String> removedCompostables() { return removedCompostables; }
    public List<FuelSpec> fuels() { return fuels; }
    public Map<String, String> strippables() { return strippables; }
    public Map<String, String> tillables() { return tillables; }

    /**
     * Applies `add_compostable` and `remove_compostable` directly to vanilla `ComposterBlock.COMPOSTABLES`
     * (works cleanly and hot-reloads on BOTH NeoForge and Fabric!).
     */
    public void applyCompostablesLive() {
        for (String removed : removedCompostables) {
            ResourceLocation rl = LuaCoreConstants.parseId(removed);
            if (BuiltInRegistries.ITEM.containsKey(rl)) {
                ComposterBlock.COMPOSTABLES.removeFloat(BuiltInRegistries.ITEM.get(rl));
            }
        }
        for (CompostableSpec spec : compostables) {
            var ing = ItemBridge.fromIngredientSpec(IngredientSpec.parse(spec.itemOrTag()));
            for (ItemStack st : ing.getItems()) {
                ComposterBlock.COMPOSTABLES.put(st.getItem(), spec.chance());
            }
        }
    }

    public void installLuaBindings() {
        LuaTable tbl = new LuaTable();

        // Villager trades (supports both `cost2`/`cost_b` and `cost`/`cost_a`!)
        tbl.rawset("add_villager_trade", LibFunction.create((s, specVal) -> {
            LuaTable t = specVal.checkTable();
            villagerTrades.add(new VillagerTradeSpec(
                    ItemSpec.normalizeId(LuaValueCodec.optString(t, "profession", "minecraft:farmer")),
                    Math.max(1, Math.min(5, LuaValueCodec.optInt(t, "level", 1))),
                    LuaValueCodec.optString(t, "cost", LuaValueCodec.optString(t, "cost_a", "minecraft:emerald")),
                    LuaValueCodec.optString(t, "cost2", LuaValueCodec.optString(t, "cost_b", null)),
                    LuaUtf8.checkString(t.rawget("result")),
                    LuaValueCodec.optInt(t, "max_uses", 12),
                    LuaValueCodec.optInt(t, "xp", 5),
                    LuaValueCodec.optFloat(t, "price_multiplier", 0.05f)
            ));
            return Constants.TRUE;
        }));

        tbl.rawset("clear_villager_trades", LibFunction.create((s, profVal) -> {
            clearedProfessions.add(ItemSpec.normalizeId(LuaUtf8.checkString(profVal)));
            return Constants.TRUE;
        }));

        tbl.rawset("add_wandering_trade", LibFunction.create((s, specVal) -> {
            LuaTable t = specVal.checkTable();
            wanderingTrades.add(new VillagerTradeSpec(
                    "minecraft:wandering_trader",
                    LuaValueCodec.optBool(t, "rare", false) ? 2 : 1,
                    LuaValueCodec.optString(t, "cost", LuaValueCodec.optString(t, "cost_a", "minecraft:emerald")),
                    LuaValueCodec.optString(t, "cost2", LuaValueCodec.optString(t, "cost_b", null)),
                    LuaUtf8.checkString(t.rawget("result")),
                    LuaValueCodec.optInt(t, "max_uses", 8),
                    LuaValueCodec.optInt(t, "xp", 1),
                    0.05f
            ));
            return Constants.TRUE;
        }));

        // Potion brewing
        tbl.rawset("add_brewing", LibFunction.create((s, inVal, reagentVal, outVal) -> {
            brewingRecipes.add(new BrewingSpec(
                    ItemSpec.normalizeId(LuaUtf8.checkString(inVal)),
                    LuaUtf8.checkString(reagentVal),
                    ItemSpec.normalizeId(LuaUtf8.checkString(outVal))
            ));
            return Constants.TRUE;
        }));

        // Compostables (1.21 villager flag supported!)
        tbl.rawset("add_compostable", LibFunction.createV((s, args) -> {
            String item = LuaUtf8.checkString(args.arg(1));
            float chance = Math.max(0.0f, Math.min(1.0f, (float) args.arg(2).checkDouble()));
            boolean villager = args.count() < 3 || args.arg(3).toBoolean();
            compostables.add(new CompostableSpec(item, chance, villager));
            return Constants.TRUE;
        }));

        tbl.rawset("remove_compostable", LibFunction.create((s, itemVal) -> {
            removedCompostables.add(ItemSpec.normalizeId(LuaUtf8.checkString(itemVal)));
            return Constants.TRUE;
        }));

        // Fuels
        tbl.rawset("set_fuel", LibFunction.create((s, itemVal, ticksVal) -> {
            fuels.add(new FuelSpec(LuaUtf8.checkString(itemVal), Math.max(0, ticksVal.checkInteger())));
            return Constants.TRUE;
        }));

        // Axe strippables & Hoe tillables
        tbl.rawset("add_strippable", LibFunction.create((s, fromVal, toVal) -> {
            strippables.put(ItemSpec.normalizeId(LuaUtf8.checkString(fromVal)), ItemSpec.normalizeId(LuaUtf8.checkString(toVal)));
            return Constants.TRUE;
        }));
        tbl.rawset("add_tillable", LibFunction.create((s, fromVal, toVal) -> {
            tillables.put(ItemSpec.normalizeId(LuaUtf8.checkString(fromVal)), ItemSpec.normalizeId(LuaUtf8.checkString(toVal)));
            return Constants.TRUE;
        }));

        runtime.luacoreTable().rawset("gameplay", tbl);
    }
}
