package com.luacore.mc.entity;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.TextBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.dsl.IngredientSpec;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.model.AnimationController;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.ValueFactory;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.List;
import java.util.Optional;

/**
 * Dual-purpose Animal & Tamable Companion carrier (`animal` and `tamable` archetypes)
 * supporting taming items, sitting, owner following, healing, breeding offspring of the same logical ID,
 * custom Blockbench 3D models, and full live Lua callbacks!
 */
public class LuaCoreAnimalEntity extends TamableAnimal implements LuaCoreEntityBase {
    private static final EntityDataAccessor<String> DATA_LOGICAL_ID =
            SynchedEntityData.defineId(LuaCoreAnimalEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_ANIM_NAME =
            SynchedEntityData.defineId(LuaCoreAnimalEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Float> DATA_ANIM_SPEED =
            SynchedEntityData.defineId(LuaCoreAnimalEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_ANIM_LOOP =
            SynchedEntityData.defineId(LuaCoreAnimalEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_ANIM_SEQ =
            SynchedEntityData.defineId(LuaCoreAnimalEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_WIDTH =
            SynchedEntityData.defineId(LuaCoreAnimalEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_HEIGHT =
            SynchedEntityData.defineId(LuaCoreAnimalEntity.class, EntityDataSerializers.FLOAT);

    private final @Nullable String nativeLogicalId;
    private CompoundTag customData = new CompoundTag();
    private boolean initializedFromDef = false;

    private final AnimationController clientAnimController = new AnimationController();
    private long lastClientFrameNanos = System.nanoTime();

    public LuaCoreAnimalEntity(EntityType<? extends TamableAnimal> type, Level level, @Nullable String nativeLogicalId) {
        super(type, level);
        this.nativeLogicalId = nativeLogicalId;
        if (nativeLogicalId != null) {
            this.entityData.set(DATA_LOGICAL_ID, nativeLogicalId);
            refreshFromDefinition();
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_LOGICAL_ID, "luacore:dynamic_animal");
        builder.define(DATA_ANIM_NAME, "");
        builder.define(DATA_ANIM_SPEED, 1.0f);
        builder.define(DATA_ANIM_LOOP, false);
        builder.define(DATA_ANIM_SEQ, 0);
        builder.define(DATA_WIDTH, 0.9f);
        builder.define(DATA_HEIGHT, 1.0f);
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

    @Override public CompoundTag customData() { return customData; }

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

        this.entityData.set(DATA_WIDTH, Math.max(0.2f, def.width() * def.scale()));
        this.entityData.set(DATA_HEIGHT, Math.max(0.2f, def.height() * def.scale()));
        this.refreshDimensions();

        if (!this.level().isClientSide()) {
            ContentDefinition.EntityAttributesDef a = def.attributes();
            setAttr(Attributes.MAX_HEALTH, a.maxHealth());
            if (!initializedFromDef) this.setHealth((float) a.maxHealth());
            setAttr(Attributes.MOVEMENT_SPEED, a.movementSpeed());
            setAttr(Attributes.ATTACK_DAMAGE, a.attackDamage());
            setAttr(Attributes.ARMOR, a.armor());
            setAttr(Attributes.FOLLOW_RANGE, a.followRange());
            this.xpReward = Math.max(0, def.xpReward());
            LuaCoreAiBuilder.rebuildGoals(this, this.goalSelector, this.targetSelector, this, def);
            if (!initializedFromDef) {
                initializedFromDef = true;
                invokeLua("on_spawn", null);
            }
        }
    }

    private void setAttr(net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr, double val) {
        AttributeInstance inst = this.getAttribute(attr);
        if (inst != null && Double.isFinite(val)) inst.setBaseValue(val);
    }

    @Override
    public EntityDimensions getDefaultDimensions(Pose pose) {
        float w = this.entityData != null ? this.entityData.get(DATA_WIDTH) : 0.9f;
        float h = this.entityData != null ? this.entityData.get(DATA_HEIGHT) : 1.0f;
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
    public boolean isFood(ItemStack stack) {
        return matchesAny(stack, entityDef().map(d -> d.tamable() != null ? d.tamable().breedItems() : List.<String>of()).orElse(List.of()));
    }

    @Nullable
    @Override
    public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) {
        @SuppressWarnings("unchecked")
        EntityType<? extends TamableAnimal> myType = (EntityType<? extends TamableAnimal>) this.getType();
        TamableAnimal child = myType.create(level);
        if (child instanceof LuaCoreAnimalEntity lca) {
            lca.setLogicalEntityId(this.logicalEntityId());
            if (this.isTame() && this.getOwnerUUID() != null) {
                lca.setOwnerUUID(this.getOwnerUUID());
                lca.setTame(true, true);
            }
        }
        return child;
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        Optional<ContentDefinition.EntityDef> defOpt = entityDef();
        if (defOpt.isPresent() && defOpt.get().tamable() != null && "tamable".equals(defOpt.get().archetype())) {
            ContentDefinition.TamableDef td = defOpt.get().tamable();
            if (!this.isTame() && matchesAny(stack, td.tameItems())) {
                if (!this.level().isClientSide()) {
                    if (!player.getAbilities().instabuild) stack.shrink(1);
                    if (this.random.nextInt(3) == 0) {
                        this.tame(player);
                        this.navigation.stop();
                        this.setOrderedToSit(true);
                        this.level().broadcastEntityEvent(this, (byte) 7);
                        LuaTable ctx = new LuaTable();
                        ctx.rawset("player", WorldBridge.wrapPlayer(player));
                        invokeLua("on_tamed", ctx);
                    } else {
                        this.level().broadcastEntityEvent(this, (byte) 6);
                    }
                }
                return InteractionResult.sidedSuccess(this.level().isClientSide());
            }
            if (this.isTame() && this.isOwnedBy(player)) {
                if (this.getHealth() < this.getMaxHealth() && matchesAny(stack, td.healItems())) {
                    if (!this.level().isClientSide()) {
                        if (!player.getAbilities().instabuild) stack.shrink(1);
                        this.heal(td.healAmount());
                    }
                    return InteractionResult.sidedSuccess(this.level().isClientSide());
                }
                if (hand == InteractionHand.MAIN_HAND && !isFood(stack)) {
                    if (!this.level().isClientSide()) {
                        this.setOrderedToSit(!this.isOrderedToSit());
                        this.jumping = false;
                        this.navigation.stop();
                    }
                    return InteractionResult.sidedSuccess(this.level().isClientSide());
                }
            }
        }
        return super.mobInteract(player, hand);
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide()) {
            if (!initializedFromDef) refreshFromDefinition();
            invokeLua("on_tick", null);
        } else {
            invokeLua("on_client_tick", null);
        }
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
    public void die(DamageSource cause) {
        if (!this.level().isClientSide()) {
            LuaTable extra = new LuaTable();
            if (cause.getEntity() != null) extra.rawset("killer", WorldBridge.wrapEntity(cause.getEntity()));
            invokeLua("on_death", extra);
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
    }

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
        if (tag.contains("LuaCoreData")) this.customData = tag.getCompound("LuaCoreData");
        refreshFromDefinition();
    }

    private static boolean matchesAny(ItemStack stack, List<String> specs) {
        if (stack.isEmpty() || specs == null || specs.isEmpty()) return false;
        for (String spec : specs) {
            if (ItemBridge.matchesIngredient(IngredientSpec.parse(spec), stack)) return true;
        }
        return false;
    }

    private void invokeLua(String hook, @Nullable LuaTable extra) {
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
            mod.reportScriptError("Animal " + logicalEntityId() + " " + hook, e);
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
            mod.reportScriptError("Animal " + logicalEntityId() + " " + hook, e);
            return false;
        }
    }
}
