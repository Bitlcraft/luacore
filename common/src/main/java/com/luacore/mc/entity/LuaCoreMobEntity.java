package com.luacore.mc.entity;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.TextBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.model.AnimationController;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.ValueFactory;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.*;

/**
 * Dual-purpose custom Mob powering BOTH native boot entities AND zero-restart / Server Plugin Mode
 * Dynamic Entity Carriers across archetypes: `monster`, `passive`, `npc`, `merchant`, `flying`, `aquatic`, `boss`.
 */
public class LuaCoreMobEntity extends PathfinderMob implements LuaCoreEntityBase, RangedAttackMob, Merchant {
    private static final EntityDataAccessor<String> DATA_LOGICAL_ID =
            SynchedEntityData.defineId(LuaCoreMobEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_ANIM_NAME =
            SynchedEntityData.defineId(LuaCoreMobEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Float> DATA_ANIM_SPEED =
            SynchedEntityData.defineId(LuaCoreMobEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_ANIM_LOOP =
            SynchedEntityData.defineId(LuaCoreMobEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_ANIM_SEQ =
            SynchedEntityData.defineId(LuaCoreMobEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_WIDTH =
            SynchedEntityData.defineId(LuaCoreMobEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_HEIGHT =
            SynchedEntityData.defineId(LuaCoreMobEntity.class, EntityDataSerializers.FLOAT);

    private final @Nullable String nativeLogicalId;
    private CompoundTag customData = new CompoundTag();
    private @Nullable ServerBossEvent bossEvent;
    private @Nullable Player tradingPlayer;
    private @Nullable MerchantOffers cachedOffers;
    private boolean initializedFromDef = false;

    private final AnimationController clientAnimController = new AnimationController();
    private long lastClientFrameNanos = System.nanoTime();

    public LuaCoreMobEntity(EntityType<? extends PathfinderMob> type, Level level, @Nullable String nativeLogicalId) {
        super(type, level);
        this.nativeLogicalId = nativeLogicalId;
        if (nativeLogicalId != null) {
            this.entityData.set(DATA_LOGICAL_ID, nativeLogicalId);
            refreshFromDefinition();
        }
    }

    public static AttributeSupplier.Builder createBaseAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.25)
                .add(Attributes.FLYING_SPEED, 0.4)
                .add(Attributes.ATTACK_DAMAGE, 4.0)
                .add(Attributes.ATTACK_KNOCKBACK, 0.5)
                .add(Attributes.ARMOR, 0.0)
                .add(Attributes.ARMOR_TOUGHNESS, 0.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.0)
                .add(Attributes.FOLLOW_RANGE, 32.0)
                .add(Attributes.STEP_HEIGHT, 0.6);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_LOGICAL_ID, "luacore:dynamic_mob");
        builder.define(DATA_ANIM_NAME, "");
        builder.define(DATA_ANIM_SPEED, 1.0f);
        builder.define(DATA_ANIM_LOOP, false);
        builder.define(DATA_ANIM_SEQ, 0);
        builder.define(DATA_WIDTH, 0.8f);
        builder.define(DATA_HEIGHT, 1.8f);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_WIDTH.equals(key) || DATA_HEIGHT.equals(key) || DATA_LOGICAL_ID.equals(key)) {
            this.refreshDimensions();
        }
    }

    @Override
    public String logicalEntityId() {
        return nativeLogicalId != null ? nativeLogicalId : this.entityData.get(DATA_LOGICAL_ID);
    }

    @Override
    public void setLogicalEntityId(String id) {
        if (nativeLogicalId == null && id != null && !id.isBlank()) {
            this.entityData.set(DATA_LOGICAL_ID, id);
        }
        refreshFromDefinition();
    }

    @Override
    public CompoundTag customData() { return customData; }

    @Override
    public void playSyncedAnimation(String animName, float speed, boolean loop, boolean manual) {
        this.entityData.set(DATA_ANIM_NAME, animName == null ? "" : animName);
        this.entityData.set(DATA_ANIM_SPEED, speed > 0 ? speed : 1.0f);
        this.entityData.set(DATA_ANIM_LOOP, loop);
        this.entityData.set(DATA_ANIM_SEQ, this.entityData.get(DATA_ANIM_SEQ) + 1);
    }

    @Override
    public void stopSyncedAnimation() {
        this.entityData.set(DATA_ANIM_NAME, "");
        this.entityData.set(DATA_ANIM_SEQ, this.entityData.get(DATA_ANIM_SEQ) + 1);
    }

    @Override public String syncedAnimationName() { return this.entityData.get(DATA_ANIM_NAME); }
    @Override public float syncedAnimationSpeed() { return this.entityData.get(DATA_ANIM_SPEED); }
    @Override public boolean syncedAnimationLoop() { return this.entityData.get(DATA_ANIM_LOOP); }
    @Override public int syncedAnimationSeq() { return this.entityData.get(DATA_ANIM_SEQ); }
    @Override public AnimationController clientAnimationController() { return clientAnimController; }

    @Override
    public float pollClientDeltaSeconds() {
        long now = System.nanoTime();
        float dt = Math.min(0.1f, Math.max(0f, (now - lastClientFrameNanos) / 1_000_000_000f));
        lastClientFrameNanos = now;
        return dt;
    }

    @Override
    public void refreshFromDefinition() {
        Optional<ContentDefinition.EntityDef> opt = entityDef();
        if (opt.isEmpty()) return;
        ContentDefinition.EntityDef def = opt.get();

        float w = Math.max(0.2f, def.width() * def.scale());
        float h = Math.max(0.2f, def.height() * def.scale());
        this.entityData.set(DATA_WIDTH, w);
        this.entityData.set(DATA_HEIGHT, h);
        this.refreshDimensions();

        if (!this.level().isClientSide()) {
            applyAttributes(def);
            this.setNoGravity(def.noGravity() || "flying".equals(def.archetype()));
            if (def.persistent()) this.setPersistenceRequired();
            this.xpReward = Math.max(0, def.xpReward());

            if ("flying".equals(def.archetype())) {
                this.moveControl = new FlyingMoveControl(this, 20, true);
                this.navigation = new FlyingPathNavigation(this, this.level());
            } else if ("aquatic".equals(def.archetype())) {
                this.navigation = new WaterBoundPathNavigation(this, this.level());
            }

            // BossBar
            if (def.bossBar() != null && def.bossBar().enabled()) {
                Component title = def.bossBar().title() != null && !def.bossBar().title().isBlank()
                        ? TextBridge.parseMiniString(def.bossBar().title())
                        : getDisplayName();
                if (bossEvent == null) {
                    bossEvent = new ServerBossEvent(title, parseBossColor(def.bossBar().color()), parseBossOverlay(def.bossBar().overlay()));
                } else {
                    bossEvent.setName(title);
                    bossEvent.setColor(parseBossColor(def.bossBar().color()));
                    bossEvent.setOverlay(parseBossOverlay(def.bossBar().overlay()));
                }
                bossEvent.setDarkenScreen(def.bossBar().darkenScreen());
                bossEvent.setCreateWorldFog(def.bossBar().createFog());
            }

            LuaCoreAiBuilder.rebuildGoals(this, this.goalSelector, this.targetSelector, this, def);
            cachedOffers = null;

            if (!initializedFromDef) {
                initializedFromDef = true;
                invokeLuaCallback("on_spawn", null);
            }
        }
    }

    private void applyAttributes(ContentDefinition.EntityDef def) {
        ContentDefinition.EntityAttributesDef a = def.attributes();
        setAttr(Attributes.MAX_HEALTH, a.maxHealth());
        if (this.getHealth() > a.maxHealth() || !initializedFromDef) {
            this.setHealth((float) a.maxHealth());
        }
        setAttr(Attributes.MOVEMENT_SPEED, a.movementSpeed());
        setAttr(Attributes.FLYING_SPEED, a.flyingSpeed());
        setAttr(Attributes.ATTACK_DAMAGE, a.attackDamage());
        setAttr(Attributes.ATTACK_KNOCKBACK, a.attackKnockback());
        setAttr(Attributes.ARMOR, a.armor());
        setAttr(Attributes.ARMOR_TOUGHNESS, a.armorToughness());
        setAttr(Attributes.KNOCKBACK_RESISTANCE, a.knockbackResistance());
        setAttr(Attributes.FOLLOW_RANGE, a.followRange());
        setAttr(Attributes.STEP_HEIGHT, a.stepHeight());
        setAttr(Attributes.GRAVITY, a.gravity());
    }

    private void setAttr(net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr, double value) {
        AttributeInstance inst = this.getAttribute(attr);
        if (inst != null && Double.isFinite(value)) {
            inst.setBaseValue(value);
        }
    }

    @Override
    public EntityDimensions getDefaultDimensions(Pose pose) {
        float w = this.entityData != null ? this.entityData.get(DATA_WIDTH) : 0.8f;
        float h = this.entityData != null ? this.entityData.get(DATA_HEIGHT) : 1.8f;
        return EntityDimensions.scalable(Math.max(0.2f, w), Math.max(0.2f, h));
    }

    @Override
    public Component getTypeName() {
        return entityDef()
                .filter(d -> d.displayName() != null && !d.displayName().isBlank())
                .map(d -> (Component) TextBridge.parseMiniString(d.displayName()))
                .orElseGet(super::getTypeName);
    }

    @Override
    public boolean fireImmune() {
        return entityDef().map(ContentDefinition.EntityDef::fireImmune).orElse(false) || super.fireImmune();
    }

    @Override
    public boolean isPushable() {
        return entityDef().map(ContentDefinition.EntityDef::pushable).orElse(true) && super.isPushable();
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return entityDef().map(d -> d.despawnable() && !d.persistent() && !"boss".equals(d.archetype())
                && !"npc".equals(d.archetype()) && !"merchant".equals(d.archetype())).orElse(false);
    }

    @Override
    public boolean causeFallDamage(float fallDistance, float multiplier, DamageSource source) {
        if (entityDef().map(d -> "flying".equals(d.archetype())).orElse(false)) {
            return false;
        }
        return super.causeFallDamage(fallDistance, multiplier, source);
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide()) {
            if (!initializedFromDef) {
                refreshFromDefinition();
            }
            if (bossEvent != null) {
                bossEvent.setProgress(Math.max(0f, Math.min(1f, this.getHealth() / Math.max(1f, this.getMaxHealth()))));
            }
            invokeLuaCallback("on_tick", null);
        } else {
            invokeLuaCallback("on_client_tick", null);
        }
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        if (bossEvent != null) bossEvent.addPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        if (bossEvent != null) bossEvent.removePlayer(player);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!this.level().isClientSide()) {
            LuaTable extra = new LuaTable();
            extra.rawset("amount", ValueFactory.valueOf(amount));
            extra.rawset("damage_type", ValueFactory.valueOf(source.getMsgId()));
            if (source.getEntity() != null) extra.rawset("attacker", WorldBridge.wrapEntity(source.getEntity()));
            if (invokeLuaCancelable("on_hurt", extra)) {
                return false;
            }
        }
        return super.hurt(source, amount);
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        boolean ok = super.doHurtTarget(target);
        if (ok && !this.level().isClientSide()) {
            playSyncedAnimation("attack", 1.0f, false, true);
            LuaTable extra = new LuaTable();
            extra.rawset("target", WorldBridge.wrapEntity(target));
            invokeLuaCallback("on_attack", extra);
        }
        return ok;
    }

    @Override
    public void performRangedAttack(LivingEntity target, float velocity) {
        String projId = entityDef()
                .flatMap(d -> d.goals().stream().filter(g -> g.projectileId() != null && !g.projectileId().isBlank())
                        .map(ContentDefinition.AiGoalDef::projectileId).findFirst())
                .orElse(null);
        if (projId != null) {
            Vec3 origin = this.getEyePosition();
            Vec3 dir = target.getEyePosition().subtract(origin).normalize();
            LuaCoreProjectileEntity.launch(this.level(), this, projId, origin, dir, Math.max(1.2f, velocity * 1.6f));
            playSyncedAnimation("attack", 1.0f, false, true);
        }
    }

    @Override
    public void die(DamageSource cause) {
        if (!this.level().isClientSide()) {
            LuaTable extra = new LuaTable();
            if (cause.getEntity() != null) extra.rawset("killer", WorldBridge.wrapEntity(cause.getEntity()));
            invokeLuaCallback("on_death", extra);
        }
        super.die(cause);
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean recentlyHit) {
        super.dropCustomDeathLoot(level, source, recentlyHit);
        entityDef().ifPresent(def -> {
            for (ContentDefinition.EntityLootDropDef drop : def.loot()) {
                if (this.random.nextFloat() <= drop.chance()) {
                    int count = drop.minCount() + (drop.maxCount() > drop.minCount()
                            ? this.random.nextInt(drop.maxCount() - drop.minCount() + 1) : 0);
                    ItemStack st = ItemBridge.fromItemSpec(ItemSpec.parse(drop.itemSpec()));
                    if (!st.isEmpty()) {
                        st.setCount(Math.max(1, count));
                        this.spawnAtLocation(st);
                    }
                }
            }
        });
        invokeLuaCallback("on_drop_loot", null);
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand == InteractionHand.MAIN_HAND) {
            if (!this.level().isClientSide()) {
                LuaTable extra = new LuaTable();
                extra.rawset("player", WorldBridge.wrapPlayer(player));
                extra.rawset("item", ItemBridge.wrapItemStack(player.getItemInHand(hand)));
                if (invokeLuaCancelable("on_interact", extra)) {
                    return InteractionResult.CONSUME;
                }
                Optional<ContentDefinition.EntityDef> defOpt = entityDef();
                if (defOpt.isPresent() && (!defOpt.get().trades().isEmpty()
                        || "merchant".equals(defOpt.get().archetype()))) {
                    this.setTradingPlayer(player);
                    this.openTradingScreen(player, this.getDisplayName(), 1);
                    return InteractionResult.CONSUME;
                }
            } else if (entityDef().map(d -> !d.trades().isEmpty() || "merchant".equals(d.archetype())).orElse(false)) {
                return InteractionResult.SUCCESS;
            }
        }
        return super.mobInteract(player, hand);
    }

    // --- Sounds ---
    @Nullable
    @Override
    protected SoundEvent getAmbientSound() {
        return resolveSound(entityDef().map(ContentDefinition.EntityDef::ambientSound).orElse(null));
    }

    @Nullable
    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        SoundEvent s = resolveSound(entityDef().map(ContentDefinition.EntityDef::hurtSound).orElse(null));
        return s != null ? s : super.getHurtSound(source);
    }

    @Nullable
    @Override
    protected SoundEvent getDeathSound() {
        SoundEvent s = resolveSound(entityDef().map(ContentDefinition.EntityDef::deathSound).orElse(null));
        return s != null ? s : super.getDeathSound();
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        SoundEvent s = resolveSound(entityDef().map(ContentDefinition.EntityDef::stepSound).orElse(null));
        if (s != null) {
            this.playSound(s, 0.15f, 1.0f);
        } else {
            super.playStepSound(pos, state);
        }
    }

    @Nullable
    private static SoundEvent resolveSound(@Nullable String id) {
        if (id == null || id.isBlank()) return null;
        ResourceLocation rl = LuaCoreConstants.parseId(id);
        return BuiltInRegistries.SOUND_EVENT.containsKey(rl)
                ? BuiltInRegistries.SOUND_EVENT.get(rl)
                : SoundEvent.createVariableRangeEvent(rl);
    }

    // --- Merchant implementation for NPC / Merchant archetype ---
    @Override public void setTradingPlayer(@Nullable Player player) { this.tradingPlayer = player; }
    @Nullable @Override public Player getTradingPlayer() { return tradingPlayer; }

    @Override
    public MerchantOffers getOffers() {
        if (cachedOffers == null) {
            cachedOffers = new MerchantOffers();
            entityDef().ifPresent(def -> {
                for (ContentDefinition.EntityTradeDef td : def.trades()) {
                    ItemStack costA = ItemBridge.fromItemSpec(ItemSpec.parse(td.costA()));
                    ItemStack result = ItemBridge.fromItemSpec(ItemSpec.parse(td.result()));
                    if (costA.isEmpty() || result.isEmpty()) continue;
                    Optional<ItemCost> costB = Optional.empty();
                    if (td.costB() != null && !td.costB().isBlank()) {
                        ItemStack cb = ItemBridge.fromItemSpec(ItemSpec.parse(td.costB()));
                        if (!cb.isEmpty()) costB = Optional.of(ItemBridge.toItemCost(cb));
                    }
                    cachedOffers.add(new MerchantOffer(
                            ItemBridge.toItemCost(costA),
                            costB, result, Math.max(1, td.maxUses()), Math.max(0, td.xp()), 0.05f));
                }
            });
        }
        return cachedOffers;
    }

    @Override public void overrideOffers(MerchantOffers offers) { this.cachedOffers = offers; }
    @Override public void notifyTrade(MerchantOffer offer) { offer.increaseUses(); }
    @Override public void notifyTradeUpdated(ItemStack stack) {}
    @Override public int getVillagerXp() { return 0; }
    @Override public void overrideXp(int xp) {}
    @Override public boolean showProgressBar() { return false; }
    @Override public SoundEvent getNotifyTradeSound() { return SoundEvents.VILLAGER_YES; }
    @Override public boolean isClientSide() { return this.level().isClientSide(); }

    // --- Persistence ---
    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("LuaCoreEntityId", logicalEntityId());
        tag.put("LuaCoreData", customData);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("LuaCoreEntityId") && nativeLogicalId == null) {
            this.entityData.set(DATA_LOGICAL_ID, tag.getString("LuaCoreEntityId"));
        }
        if (tag.contains("LuaCoreData")) {
            this.customData = tag.getCompound("LuaCoreData");
        }
        refreshFromDefinition();
    }

    private void invokeLuaCallback(String hook, @Nullable LuaTable extra) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return;
        Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(logicalEntityId(), hook);
        if (cb.isEmpty() || !(cb.get().callable() instanceof LuaFunction fn)) return;
        LuaTable ctx = extra != null ? extra : new LuaTable();
        ctx.rawset("entity", WorldBridge.wrapEntity(this));
        ctx.rawset("level", WorldBridge.wrapLevel(this.level()));
        ctx.rawset("is_client", ValueFactory.valueOf(this.level().isClientSide()));
        try {
            mod.runtime().invokeFunction(fn, ctx);
        } catch (Exception e) {
            mod.reportScriptError("Entity " + logicalEntityId() + " " + hook, e);
        }
    }

    private boolean invokeLuaCancelable(String hook, LuaTable ctx) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return false;
        Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(logicalEntityId(), hook);
        if (cb.isEmpty() || !(cb.get().callable() instanceof LuaFunction fn)) return false;
        ctx.rawset("entity", WorldBridge.wrapEntity(this));
        ctx.rawset("level", WorldBridge.wrapLevel(this.level()));
        try {
            return mod.runtime().invokeFunction(fn, ctx).toBoolean();
        } catch (Exception e) {
            mod.reportScriptError("Entity " + logicalEntityId() + " " + hook, e);
            return false;
        }
    }

    private static BossEvent.BossBarColor parseBossColor(@Nullable String raw) {
        if (raw == null) return BossEvent.BossBarColor.RED;
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "pink" -> BossEvent.BossBarColor.PINK;
            case "blue" -> BossEvent.BossBarColor.BLUE;
            case "green" -> BossEvent.BossBarColor.GREEN;
            case "yellow" -> BossEvent.BossBarColor.YELLOW;
            case "purple" -> BossEvent.BossBarColor.PURPLE;
            case "white" -> BossEvent.BossBarColor.WHITE;
            default -> BossEvent.BossBarColor.RED;
        };
    }

    private static BossEvent.BossBarOverlay parseBossOverlay(@Nullable String raw) {
        if (raw == null) return BossEvent.BossBarOverlay.PROGRESS;
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "notched_6" -> BossEvent.BossBarOverlay.NOTCHED_6;
            case "notched_10" -> BossEvent.BossBarOverlay.NOTCHED_10;
            case "notched_12" -> BossEvent.BossBarOverlay.NOTCHED_12;
            case "notched_20" -> BossEvent.BossBarOverlay.NOTCHED_20;
            default -> BossEvent.BossBarOverlay.PROGRESS;
        };
    }
}
