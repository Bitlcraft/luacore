package com.luacore.mc.content;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.mc.LuaCoreConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.ValueFactory;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.Optional;

/**
 * Native MobEffect with hot-reloadable interval ticking (`tick_interval` built in so scripts
 * don't have to manually check `age % 20 == 0`!) and full attribute modifier support (`attributes`).
 */
public class LuaCoreMobEffect extends MobEffect {
    private final String logicalId;
    private final boolean instant;
    private final int tickInterval;

    public LuaCoreMobEffect(ContentDefinition.MobEffectDef def) {
        super(parseCategory(def.category()), def.color());
        this.logicalId = def.id();
        this.instant = def.instant();
        this.tickInterval = Math.max(1, def.tickInterval());
        applyAttributeModifiers(def);
    }

    private void applyAttributeModifiers(ContentDefinition.MobEffectDef def) {
        if (def.attributes() == null || def.attributes().isEmpty()) return;
        String safeSlug = def.id().replace(':', '_');
        for (int i = 0; i < def.attributes().size(); i++) {
            ContentDefinition.AttributeModDef am = def.attributes().get(i);
            ResourceLocation attrRl = LuaCoreConstants.parseId(am.attributeId());
            var holderOpt = BuiltInRegistries.ATTRIBUTE.getHolder(attrRl);
            if (holderOpt.isEmpty()) continue;
            ResourceLocation modId = (am.modifierId() != null && !am.modifierId().isBlank())
                    ? LuaCoreConstants.parseId(am.modifierId())
                    : LuaCoreConstants.id("effect_" + safeSlug + "_" + i);
            AttributeModifier.Operation op = switch (am.operation()) {
                case "add_multiplied_base", "multiply_base" -> AttributeModifier.Operation.ADD_MULTIPLIED_BASE;
                case "add_multiplied_total", "multiply_total" -> AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
                default -> AttributeModifier.Operation.ADD_VALUE;
            };
            this.addAttributeModifier(holderOpt.get(), modId, am.amount(), op);
        }
    }

    @Override
    public boolean isInstantenous() {
        return instant;
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return instant || (duration % tickInterval == 0);
    }

    @Override
    public boolean applyEffectTick(LivingEntity entity, int amplifier) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null) {
            Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(logicalId, "on_tick");
            if (cb.isPresent() && cb.get().callable() instanceof LuaFunction fn) {
                LuaTable ctx = new LuaTable();
                ctx.rawset("entity", WorldBridge.wrapEntity(entity));
                ctx.rawset("level", WorldBridge.wrapLevel(entity.level()));
                ctx.rawset("amplifier", ValueFactory.valueOf(amplifier));
                try {
                    mod.runtime().invokeFunction(fn, ctx);
                } catch (Exception e) {
                    mod.reportScriptError("MobEffect " + logicalId + " on_tick", e);
                }
            }
        }
        return true;
    }

    private static MobEffectCategory parseCategory(String cat) {
        return switch (cat.toLowerCase(java.util.Locale.ROOT)) {
            case "beneficial" -> MobEffectCategory.BENEFICIAL;
            case "harmful" -> MobEffectCategory.HARMFUL;
            default -> MobEffectCategory.NEUTRAL;
        };
    }
}
