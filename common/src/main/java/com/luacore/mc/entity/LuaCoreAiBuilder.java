package com.luacore.mc.entity;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.dsl.IngredientSpec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.*;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.phys.Vec3;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.ValueFactory;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.*;

/**
 * Hybrid AI DSL & Boss Ability compiler for LuaCore custom entities:
 *  - Archetype smart presets
 *  - Full declarative vanilla Goal & TargetSelector mapping
 *  - Hot-reloadable custom Lua AI Goals (`type = "custom"`)
 *  - Built-in Boss/Mob Abilities engine (`abilities = { ... }`) with cooldowns, HP phases, windup animations & projectiles!
 */
public final class LuaCoreAiBuilder {
    private LuaCoreAiBuilder() {}

    public static void rebuildGoals(Mob mob, GoalSelector goalSelector, GoalSelector targetSelector,
                                    LuaCoreEntityBase base, ContentDefinition.EntityDef def) {
        if (mob.level().isClientSide()) return;
        goalSelector.removeAllGoals(g -> true);
        targetSelector.removeAllGoals(g -> true);

        // 1. Boss / Mob Abilities Goal (priority 1)
        if (!def.abilities().isEmpty()) {
            goalSelector.addGoal(1, new LuaAbilityGoal(mob, base, def.abilities()));
        }

        // 2. Declarative goals OR archetype defaults
        List<ContentDefinition.AiGoalDef> goals = def.goals();
        if (goals.isEmpty() && def.useAiPreset()) {
            goals = defaultGoalsFor(def);
        }
        for (ContentDefinition.AiGoalDef g : goals) {
            Goal built = createGoal(mob, base, def, g);
            if (built != null) {
                goalSelector.addGoal(Math.max(0, g.priority()), built);
            }
        }

        // 3. Declarative target selectors OR archetype defaults
        List<ContentDefinition.AiTargetDef> targets = def.targets();
        if (targets.isEmpty() && def.useAiPreset()) {
            targets = defaultTargetsFor(def);
        }
        for (ContentDefinition.AiTargetDef t : targets) {
            Goal built = createTargetGoal(mob, t);
            if (built != null) {
                targetSelector.addGoal(Math.max(0, t.priority()), built);
            }
        }
    }

    private static List<ContentDefinition.AiGoalDef> defaultGoalsFor(ContentDefinition.EntityDef def) {
        List<ContentDefinition.AiGoalDef> list = new ArrayList<>();
        switch (def.archetype()) {
            case "boss", "monster" -> {
                list.add(goal("float", 0, 1.0, 0));
                list.add(goal("melee_attack", 2, 1.15, 0));
                list.add(goal("water_avoiding_stroll", 5, 1.0, 0));
                list.add(goal("look_at_player", 6, 1.0, 12.0));
                list.add(goal("random_look", 7, 1.0, 0));
            }
            case "flying" -> {
                list.add(goal("random_fly", 3, 1.0, 12.0));
                list.add(goal("look_at_player", 6, 1.0, 12.0));
                list.add(goal("random_look", 7, 1.0, 0));
            }
            case "aquatic" -> {
                list.add(goal("random_swim", 2, 1.0, 0));
                list.add(goal("look_at_player", 5, 1.0, 8.0));
                list.add(goal("random_look", 6, 1.0, 0));
            }
            case "tamable" -> {
                list.add(goal("float", 0, 1.0, 0));
                list.add(goal("sit", 1, 1.0, 0));
                list.add(goal("melee_attack", 3, 1.1, 0));
                list.add(goal("follow_owner", 4, 1.1, 10.0));
                list.add(goal("breed", 5, 1.0, 0));
                list.add(goal("water_avoiding_stroll", 6, 1.0, 0));
                list.add(goal("look_at_player", 7, 1.0, 8.0));
                list.add(goal("random_look", 8, 1.0, 0));
            }
            case "animal" -> {
                list.add(goal("float", 0, 1.0, 0));
                list.add(goal("panic", 1, 1.35, 0));
                list.add(goal("breed", 2, 1.0, 0));
                list.add(goal("follow_parent", 4, 1.1, 0));
                list.add(goal("water_avoiding_stroll", 5, 1.0, 0));
                list.add(goal("look_at_player", 6, 1.0, 8.0));
                list.add(goal("random_look", 7, 1.0, 0));
            }
            case "npc", "merchant", "passive" -> {
                list.add(goal("float", 0, 1.0, 0));
                list.add(goal("water_avoiding_stroll", 4, 0.8, 0));
                list.add(goal("look_at_player", 5, 1.0, 8.0));
                list.add(goal("random_look", 6, 1.0, 0));
            }
            default -> {
                list.add(goal("float", 0, 1.0, 0));
                list.add(goal("look_at_player", 5, 1.0, 8.0));
            }
        }
        return list;
    }

    private static List<ContentDefinition.AiTargetDef> defaultTargetsFor(ContentDefinition.EntityDef def) {
        return switch (def.archetype()) {
            case "boss", "monster" -> List.of(
                    new ContentDefinition.AiTargetDef("hurt_by", 1, null, true),
                    new ContentDefinition.AiTargetDef("nearest_player", 2, "minecraft:player", true)
            );
            case "tamable" -> List.of(
                    new ContentDefinition.AiTargetDef("owner_hurt_by", 1, null, false),
                    new ContentDefinition.AiTargetDef("owner_hurt_target", 2, null, false),
                    new ContentDefinition.AiTargetDef("hurt_by", 3, null, true)
            );
            default -> List.of();
        };
    }

    private static ContentDefinition.AiGoalDef goal(String type, int prio, double speed, double range) {
        return new ContentDefinition.AiGoalDef(type, prio, null, speed, range, 20, null, null, null);
    }

    private static Goal createGoal(Mob mob, LuaCoreEntityBase base, ContentDefinition.EntityDef def, ContentDefinition.AiGoalDef g) {
        double spd = g.speed() > 0 ? g.speed() : 1.0;
        float rng = g.range() > 0 ? (float) g.range() : 8.0f;
        int interval = g.intervalTicks() > 0 ? g.intervalTicks() : 30;
        PathfinderMob pm = mob instanceof PathfinderMob p ? p : null;
        TamableAnimal ta = mob instanceof TamableAnimal t ? t : null;

        return switch (g.type().toLowerCase(Locale.ROOT)) {
            case "float", "swim_float" -> new FloatGoal(mob);
            case "melee_attack", "melee" -> pm != null ? new MeleeAttackGoal(pm, spd, true) : null;
            case "ranged_attack", "ranged" -> mob instanceof RangedAttackMob ram
                    ? new RangedAttackGoal(ram, spd, interval, rng > 0 ? rng : 16.0f) : null;
            case "panic" -> pm != null ? new PanicGoal(pm, spd) : null;
            case "stroll", "random_stroll" -> pm != null ? new RandomStrollGoal(pm, spd) : null;
            case "water_avoiding_stroll" -> pm != null ? new WaterAvoidingRandomStrollGoal(pm, spd) : null;
            case "random_fly", "fly_wander" -> pm != null ? new WaterAvoidingRandomFlyingGoal(pm, spd) : null;
            case "random_swim" -> pm != null ? new RandomSwimmingGoal(pm, spd, Math.max(10, interval)) : null;
            case "look_at_player" -> new LookAtPlayerGoal(mob, Player.class, rng);
            case "random_look" -> new RandomLookAroundGoal(mob);
            case "tempt" -> {
                if (pm == null) yield null;
                Ingredient ing = g.itemFilter() != null && !g.itemFilter().isBlank()
                        ? ItemBridge.fromIngredientSpec(IngredientSpec.parse(g.itemFilter()))
                        : Ingredient.EMPTY;
                yield ing.isEmpty() ? null : new TemptGoal(pm, spd, ing, false);
            }
            case "breed" -> ta != null ? new BreedGoal(ta, spd) : null;
            case "follow_owner" -> ta != null ? new FollowOwnerGoal(ta, spd, Math.max(3f, rng * 0.5f), 2.0f) : null;
            case "follow_parent" -> ta != null ? new FollowParentGoal(ta, spd) : null;
            case "sit" -> ta != null ? new SitWhenOrderedToGoal(ta) : null;
            case "avoid_entity" -> pm != null ? new AvoidEntityGoal<>(pm, Player.class, rng, spd, spd * 1.2) : null;
            case "leap_at_target", "leap" -> new LeapAtTargetGoal(mob, 0.45f);
            case "open_door" -> new OpenDoorGoal(mob, true);
            case "restrict_sun" -> pm != null ? new RestrictSunGoal(pm) : null;
            case "flee_sun" -> pm != null ? new FleeSunGoal(pm, spd) : null;
            case "custom" -> new LuaCustomGoal(mob, base, g.id() != null && !g.id().isBlank() ? g.id() : "custom_goal");
            default -> null;
        };
    }

    private static Goal createTargetGoal(Mob mob, ContentDefinition.AiTargetDef t) {
        PathfinderMob pm = mob instanceof PathfinderMob p ? p : null;
        TamableAnimal ta = mob instanceof TamableAnimal a ? a : null;
        return switch (t.type().toLowerCase(Locale.ROOT)) {
            case "hurt_by" -> pm != null ? new HurtByTargetGoal(pm) : null;
            case "nearest_player" -> new NearestAttackableTargetGoal<>(mob, Player.class, t.mustSee());
            case "nearest_entity" -> {
                String targetId = t.targetEntity();
                yield new NearestAttackableTargetGoal<>(mob, LivingEntity.class, 10, t.mustSee(), false,
                        ent -> {
                            if (ent == mob) return false;
                            if (targetId == null || targetId.isBlank() || "*".equals(targetId)) return true;
                            if (ent instanceof LuaCoreEntityBase lcb && targetId.equals(lcb.logicalEntityId())) return true;
                            ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(ent.getType());
                            return key != null && key.toString().equals(targetId);
                        });
            }
            case "owner_hurt_by" -> ta != null ? new OwnerHurtByTargetGoal(ta) : null;
            case "owner_hurt_target" -> ta != null ? new OwnerHurtTargetGoal(ta) : null;
            default -> null;
        };
    }

    /**
     * Hot-reloadable Custom Lua AI Goal (`can_use`, `can_continue`, `start`, `tick`, `stop`).
     */
    public static final class LuaCustomGoal extends Goal {
        private final Mob mob;
        private final LuaCoreEntityBase base;
        private final String goalId;

        public LuaCustomGoal(Mob mob, LuaCoreEntityBase base, String goalId) {
            this.mob = mob;
            this.base = base;
            this.goalId = goalId;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        private LuaValue invoke(String phase) {
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            if (mod == null) return org.squiddev.cobalt.Constants.NIL;
            String hook = "goal:" + goalId + ":" + phase;
            Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(base.logicalEntityId(), hook);
            if (cb.isEmpty() || !(cb.get().callable() instanceof LuaFunction fn)) {
                return org.squiddev.cobalt.Constants.NIL;
            }
            LuaTable ctx = new LuaTable();
            ctx.rawset("entity", WorldBridge.wrapEntity(mob));
            ctx.rawset("level", WorldBridge.wrapLevel(mob.level()));
            if (mob.getTarget() != null) ctx.rawset("target", WorldBridge.wrapEntity(mob.getTarget()));
            try {
                return mod.runtime().invokeFunction(fn, ctx);
            } catch (Exception e) {
                mod.reportScriptError("Entity " + base.logicalEntityId() + " " + hook, e);
                return org.squiddev.cobalt.Constants.NIL;
            }
        }

        @Override
        public boolean canUse() {
            return invoke("can_use").toBoolean();
        }

        @Override
        public boolean canContinueToUse() {
            LuaValue res = invoke("can_continue");
            return res.isNil() ? canUse() : res.toBoolean();
        }

        @Override
        public void start() { invoke("start"); }

        @Override
        public void tick() { invoke("tick"); }

        @Override
        public void stop() { invoke("stop"); }
    }

    /**
     * Built-in Boss / Mob Abilities engine: manages cooldowns, HP phase gates,
     * telegraph windup animations + sounds, automatic projectile launches, and Lua `on_windup`/`on_cast` callbacks!
     */
    public static final class LuaAbilityGoal extends Goal {
        private final Mob mob;
        private final LuaCoreEntityBase base;
        private final List<ContentDefinition.AbilityDef> abilities;
        private final Map<String, Integer> cooldowns = new HashMap<>();

        private ContentDefinition.AbilityDef activeAbility = null;
        private int windupRemaining = 0;

        public LuaAbilityGoal(Mob mob, LuaCoreEntityBase base, List<ContentDefinition.AbilityDef> abilities) {
            this.mob = mob;
            this.base = base;
            this.abilities = abilities.stream()
                    .sorted(Comparator.comparingInt(ContentDefinition.AbilityDef::priority))
                    .toList();
            this.setFlags(EnumSet.of(Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            for (String k : new ArrayList<>(cooldowns.keySet())) {
                int v = cooldowns.get(k) - 1;
                if (v <= 0) cooldowns.remove(k);
                else cooldowns.put(k, v);
            }
            LivingEntity target = mob.getTarget();
            if (target == null || !target.isAlive()) return false;

            double dist = mob.distanceTo(target);
            double hpRatio = mob.getMaxHealth() > 0 ? (mob.getHealth() / mob.getMaxHealth()) : 1.0;

            for (ContentDefinition.AbilityDef ab : abilities) {
                if (cooldowns.containsKey(ab.id())) continue;
                if (dist < ab.minRange() || dist > ab.maxRange()) continue;
                if (hpRatio < ab.phaseMinHpRatio() || hpRatio > ab.phaseMaxHpRatio()) continue;
                this.activeAbility = ab;
                return true;
            }
            return false;
        }

        @Override
        public boolean canContinueToUse() {
            return activeAbility != null && windupRemaining > 0 && mob.isAlive();
        }

        @Override
        public void start() {
            if (activeAbility == null) return;
            windupRemaining = activeAbility.windupTicks();
            String startAnim = activeAbility.windupAnim() != null && !activeAbility.windupAnim().isBlank()
                    ? activeAbility.windupAnim() : activeAbility.anim();
            if (startAnim != null && !startAnim.isBlank()) {
                base.playSyncedAnimation(startAnim, 1.0f, false, true);
            }
            if (activeAbility.sound() != null && !activeAbility.sound().isBlank()) {
                ResourceLocation rl = LuaCoreConstants.parseId(activeAbility.sound());
                SoundEvent snd = BuiltInRegistries.SOUND_EVENT.containsKey(rl)
                        ? BuiltInRegistries.SOUND_EVENT.get(rl)
                        : SoundEvent.createVariableRangeEvent(rl);
                mob.level().playSound(null, mob.getX(), mob.getY(), mob.getZ(), snd, SoundSource.HOSTILE, 1.2f, 1.0f);
            }
            invokeAbilityHook(activeAbility.id(), "on_windup");
            if (windupRemaining <= 0) {
                executeCast();
            }
        }

        @Override
        public void tick() {
            if (activeAbility == null) return;
            LivingEntity target = mob.getTarget();
            if (target != null) {
                mob.getLookControl().setLookAt(target, 30f, 30f);
            }
            if (windupRemaining > 0) {
                windupRemaining--;
                if (windupRemaining == 0) {
                    executeCast();
                }
            }
        }

        private void executeCast() {
            if (activeAbility == null) return;
            if (activeAbility.anim() != null && !activeAbility.anim().isBlank()) {
                base.playSyncedAnimation(activeAbility.anim(), 1.0f, false, true);
            }
            LivingEntity target = mob.getTarget();
            if (activeAbility.projectileId() != null && !activeAbility.projectileId().isBlank() && target != null) {
                Vec3 origin = mob.getEyePosition();
                Vec3 dir = target.getEyePosition().subtract(origin).normalize();
                LuaCoreProjectileEntity.launch(mob.level(), mob, activeAbility.projectileId(),
                        origin, dir, (float) activeAbility.projectileSpeed());
            }
            invokeAbilityHook(activeAbility.id(), "on_cast");
            cooldowns.put(activeAbility.id(), activeAbility.cooldownTicks());
            activeAbility = null;
        }

        @Override
        public void stop() {
            activeAbility = null;
            windupRemaining = 0;
        }

        private void invokeAbilityHook(String abilityId, String phase) {
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            if (mod == null) return;
            String hook = "ability:" + abilityId + ":" + phase;
            Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(base.logicalEntityId(), hook);
            if (cb.isEmpty() || !(cb.get().callable() instanceof LuaFunction fn)) return;
            LuaTable ctx = new LuaTable();
            ctx.rawset("entity", WorldBridge.wrapEntity(mob));
            ctx.rawset("level", WorldBridge.wrapLevel(mob.level()));
            ctx.rawset("ability", ValueFactory.valueOf(abilityId));
            if (mob.getTarget() != null) ctx.rawset("target", WorldBridge.wrapEntity(mob.getTarget()));
            try {
                mod.runtime().invokeFunction(fn, ctx);
            } catch (Exception e) {
                mod.reportScriptError("Entity " + base.logicalEntityId() + " " + hook, e);
            }
        }
    }
}
