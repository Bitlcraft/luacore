package com.luacore.mc.entity;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.model.AnimationController;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.ValueFactory;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.Optional;

/**
 * Lightweight zero-AI Display / Prop / Hologram / Area-Effect entity (`display` / `area_effect` archetypes)
 * supporting full Blockbench 3D animated models, custom hitbox, `on_tick`, and `on_interact`.
 */
public class LuaCoreDisplayEntity extends Entity implements LuaCoreEntityBase {
    private static final EntityDataAccessor<String> DATA_LOGICAL_ID =
            SynchedEntityData.defineId(LuaCoreDisplayEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_ANIM_NAME =
            SynchedEntityData.defineId(LuaCoreDisplayEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Float> DATA_ANIM_SPEED =
            SynchedEntityData.defineId(LuaCoreDisplayEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_ANIM_LOOP =
            SynchedEntityData.defineId(LuaCoreDisplayEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_ANIM_SEQ =
            SynchedEntityData.defineId(LuaCoreDisplayEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_WIDTH =
            SynchedEntityData.defineId(LuaCoreDisplayEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_HEIGHT =
            SynchedEntityData.defineId(LuaCoreDisplayEntity.class, EntityDataSerializers.FLOAT);

    private final @Nullable String nativeLogicalId;
    private CompoundTag customData = new CompoundTag();
    private boolean initialized = false;
    private final AnimationController clientAnimController = new AnimationController();
    private long lastClientFrameNanos = System.nanoTime();

    public LuaCoreDisplayEntity(EntityType<?> type, Level level, @Nullable String nativeLogicalId) {
        super(type, level);
        this.nativeLogicalId = nativeLogicalId;
        this.setNoGravity(true);
        if (nativeLogicalId != null) {
            this.entityData.set(DATA_LOGICAL_ID, nativeLogicalId);
            refreshFromDefinition();
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_LOGICAL_ID, "luacore:dynamic_display");
        builder.define(DATA_ANIM_NAME, "");
        builder.define(DATA_ANIM_SPEED, 1.0f);
        builder.define(DATA_ANIM_LOOP, true);
        builder.define(DATA_ANIM_SEQ, 0);
        builder.define(DATA_WIDTH, 1.0f);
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
        entityDef().ifPresent(def -> {
            this.entityData.set(DATA_WIDTH, Math.max(0.2f, def.width() * def.scale()));
            this.entityData.set(DATA_HEIGHT, Math.max(0.2f, def.height() * def.scale()));
            this.setNoGravity(def.noGravity());
            this.refreshDimensions();
        });
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        float w = this.entityData != null ? this.entityData.get(DATA_WIDTH) : 1.0f;
        float h = this.entityData != null ? this.entityData.get(DATA_HEIGHT) : 1.0f;
        return EntityDimensions.scalable(Math.max(0.2f, w), Math.max(0.2f, h));
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (hand == InteractionHand.MAIN_HAND && !this.level().isClientSide()) {
            LuaTable extra = new LuaTable();
            extra.rawset("player", WorldBridge.wrapPlayer(player));
            invokeLua("on_interact", extra);
            return InteractionResult.CONSUME;
        }
        return InteractionResult.sidedSuccess(this.level().isClientSide());
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide()) {
            if (!initialized) {
                initialized = true;
                refreshFromDefinition();
                invokeLua("on_spawn", null);
            }
            invokeLua("on_tick", null);
        } else {
            invokeLua("on_client_tick", null);
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("LuaCoreEntityId") && nativeLogicalId == null) {
            this.entityData.set(DATA_LOGICAL_ID, tag.getString("LuaCoreEntityId"));
        }
        if (tag.contains("LuaCoreData")) this.customData = tag.getCompound("LuaCoreData");
        refreshFromDefinition();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putString("LuaCoreEntityId", logicalEntityId());
        tag.put("LuaCoreData", customData);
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
            mod.reportScriptError("DisplayEntity " + logicalEntityId() + " " + hook, e);
        }
    }
}
