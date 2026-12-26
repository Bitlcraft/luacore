package com.luacore.mc.entity;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.mc.content.LuaCoreDataComponents;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.model.AnimationController;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.ValueFactory;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.*;

/**
 * Custom 3D-capable Projectile entity supporting gravity, piercing, homing guidance,
 * fire, explosions, trail particles, Blockbench `.bbmodel`/`.geo.json` OR item rendering,
 * and hot-reloadable `on_tick`, `on_hit_entity`, `on_hit_block` Lua callbacks!
 */
public class LuaCoreProjectileEntity extends ThrowableProjectile implements LuaCoreEntityBase {
    private static final EntityDataAccessor<String> DATA_LOGICAL_ID =
            SynchedEntityData.defineId(LuaCoreProjectileEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_ANIM_NAME =
            SynchedEntityData.defineId(LuaCoreProjectileEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Float> DATA_ANIM_SPEED =
            SynchedEntityData.defineId(LuaCoreProjectileEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_ANIM_LOOP =
            SynchedEntityData.defineId(LuaCoreProjectileEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_ANIM_SEQ =
            SynchedEntityData.defineId(LuaCoreProjectileEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_WIDTH =
            SynchedEntityData.defineId(LuaCoreProjectileEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_HEIGHT =
            SynchedEntityData.defineId(LuaCoreProjectileEntity.class, EntityDataSerializers.FLOAT);

    private final @Nullable String nativeLogicalId;
    private CompoundTag customData = new CompoundTag();
    private final Set<Integer> piercedEntityIds = new HashSet<>();
    private int ageTicks = 0;

    private final AnimationController clientAnimController = new AnimationController();
    private long lastClientFrameNanos = System.nanoTime();

    public LuaCoreProjectileEntity(EntityType<? extends ThrowableProjectile> type, Level level, @Nullable String nativeLogicalId) {
        super(type, level);
        this.nativeLogicalId = nativeLogicalId;
        if (nativeLogicalId != null) {
            this.entityData.set(DATA_LOGICAL_ID, nativeLogicalId);
            refreshFromDefinition();
        }
    }

    @SuppressWarnings("unchecked")
    @Nullable
    public static LuaCoreProjectileEntity launch(
            Level level,
            @Nullable Entity shooter,
            String projectileId,
            Vec3 origin,
            Vec3 direction,
            float speedOverride
    ) {
        if (level == null || level.isClientSide()) return null;
        String norm = com.luacore.runtime.dsl.ItemSpec.normalizeId(projectileId);
        ResourceLocation rl = LuaCoreConstants.parseId(norm);

        EntityType<?> targetType = BuiltInRegistries.ENTITY_TYPE.containsKey(rl)
                ? BuiltInRegistries.ENTITY_TYPE.get(rl)
                : LuaCoreDataComponents.carrierEntityFor("projectile");
        if (targetType == null) return null;

        Entity created = targetType.create(level);
        if (!(created instanceof LuaCoreProjectileEntity proj)) return null;

        proj.setLogicalEntityId(norm);
        if (shooter != null) proj.setOwner(shooter);
        proj.setPos(origin.x, origin.y, origin.z);

        ContentDefinition.ProjectileDef pd = proj.projDef();
        float spd = speedOverride > 0 ? speedOverride : pd.speed();
        Vec3 dir = direction.lengthSqr() > 1e-6 ? direction.normalize() : new Vec3(0, 0, 1);
        proj.shoot(dir.x, dir.y, dir.z, spd, 0.0f);
        level.addFreshEntity(proj);
        return proj;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_LOGICAL_ID, "luacore:dynamic_projectile");
        builder.define(DATA_ANIM_NAME, "");
        builder.define(DATA_ANIM_SPEED, 1.0f);
        builder.define(DATA_ANIM_LOOP, true);
        builder.define(DATA_ANIM_SEQ, 0);
        builder.define(DATA_WIDTH, 0.5f);
        builder.define(DATA_HEIGHT, 0.5f);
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
            this.noPhysics = def.projectile() != null && def.projectile().noClip();
            this.refreshDimensions();
        });
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        float w = this.entityData != null ? this.entityData.get(DATA_WIDTH) : 0.5f;
        float h = this.entityData != null ? this.entityData.get(DATA_HEIGHT) : 0.5f;
        return EntityDimensions.scalable(Math.max(0.2f, w), Math.max(0.2f, h));
    }

    @Override
    protected double getDefaultGravity() {
        return projDef().gravity();
    }

    public ContentDefinition.ProjectileDef projDef() {
        return entityDef().map(ContentDefinition.EntityDef::projectile)
                .filter(Objects::nonNull)
                .orElse(ContentDefinition.ProjectileDef.DEFAULT);
    }

    @Override
    public void tick() {
        super.tick();
        ContentDefinition.ProjectileDef pd = projDef();
        ageTicks++;

        if (!this.level().isClientSide() && ageTicks >= Math.max(1, pd.lifespanTicks())) {
            this.discard();
            return;
        }

        // Homing guidance toward nearest hostile/living target (excluding shooter)
        if (!this.level().isClientSide() && pd.homing()) {
            steerHoming(pd.homingStrength());
        }

        // Hit detection
        if (!pd.noClip()) {
            HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
            if (hit.getType() != HitResult.Type.MISS) {
                this.onHit(hit);
                if (this.isRemoved()) return;
            }
        }

        Vec3 vel = this.getDeltaMovement();
        this.setPos(this.getX() + vel.x, this.getY() + vel.y, this.getZ() + vel.z);
        if (!this.isNoGravity() && pd.gravity() != 0f) {
            this.setDeltaMovement(vel.x, vel.y - pd.gravity(), vel.z);
        }
        this.updateRotation();

        // Trail particle on client
        if (this.level().isClientSide() && pd.trailParticle() != null && !pd.trailParticle().isBlank()) {
            ParticleOptions po = resolveParticle(pd.trailParticle());
            if (po != null) {
                this.level().addParticle(po, this.getX(), this.getY(), this.getZ(), 0, 0, 0);
            }
        }

        if (!this.level().isClientSide()) {
            invokeLua("on_tick", null);
        } else {
            invokeLua("on_client_tick", null);
        }
    }

    private void steerHoming(float strength) {
        Entity owner = this.getOwner();
        AABB box = this.getBoundingBox().inflate(12.0);
        List<LivingEntity> candidates = this.level().getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && e != owner && !piercedEntityIds.contains(e.getId()));
        if (candidates.isEmpty()) return;
        LivingEntity nearest = candidates.stream()
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(this)))
                .orElse(null);
        if (nearest == null) return;

        Vec3 cur = this.getDeltaMovement();
        double spd = Math.max(0.1, cur.length());
        Vec3 desired = nearest.getEyePosition().subtract(this.position()).normalize().scale(spd);
        float s = Math.max(0.02f, Math.min(1.0f, strength));
        this.setDeltaMovement(cur.lerp(desired, s).normalize().scale(spd));
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        if (piercedEntityIds.contains(target.getId())) return false;
        return super.canHitEntity(target);
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        if (this.level().isClientSide()) return;

        Entity hit = result.getEntity();
        ContentDefinition.ProjectileDef pd = projDef();
        piercedEntityIds.add(hit.getId());

        if (pd.damage() > 0f) {
            Entity owner = this.getOwner();
            hit.hurt(this.damageSources().thrown(this, owner != null ? owner : this), pd.damage());
        }
        if (pd.fireSeconds() > 0f) {
            hit.igniteForSeconds(pd.fireSeconds());
        }
        playHitSound(pd);
        if (pd.explosionRadius() > 0f) {
            this.level().explode(this, this.getX(), this.getY(), this.getZ(),
                    pd.explosionRadius(), pd.explosionFire(), Level.ExplosionInteraction.MOB);
        }

        LuaTable extra = new LuaTable();
        extra.rawset("target", WorldBridge.wrapEntity(hit));
        if (this.getOwner() != null) extra.rawset("shooter", WorldBridge.wrapEntity(this.getOwner()));
        invokeLua("on_hit_entity", extra);

        if (piercedEntityIds.size() > pd.pierce()) {
            this.discard();
        }
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        super.onHitBlock(result);
        if (this.level().isClientSide()) return;

        ContentDefinition.ProjectileDef pd = projDef();
        playHitSound(pd);
        if (pd.explosionRadius() > 0f) {
            this.level().explode(this, this.getX(), this.getY(), this.getZ(),
                    pd.explosionRadius(), pd.explosionFire(), Level.ExplosionInteraction.MOB);
        }

        LuaTable extra = new LuaTable();
        extra.rawset("pos", WorldBridge.wrapPos(result.getBlockPos()));
        extra.rawset("block", WorldBridge.wrapBlock(this.level(), result.getBlockPos()));
        if (this.getOwner() != null) extra.rawset("shooter", WorldBridge.wrapEntity(this.getOwner()));
        invokeLua("on_hit_block", extra);

        this.discard();
    }

    private void playHitSound(ContentDefinition.ProjectileDef pd) {
        if (pd.hitSound() == null || pd.hitSound().isBlank()) return;
        ResourceLocation rl = LuaCoreConstants.parseId(pd.hitSound());
        SoundEvent snd = BuiltInRegistries.SOUND_EVENT.containsKey(rl)
                ? BuiltInRegistries.SOUND_EVENT.get(rl)
                : SoundEvent.createVariableRangeEvent(rl);
        this.level().playSound(null, this.getX(), this.getY(), this.getZ(), snd, SoundSource.NEUTRAL, 1.0f, 1.0f);
    }

    @Nullable
    private static ParticleOptions resolveParticle(String id) {
        ResourceLocation rl = LuaCoreConstants.parseId(id);
        if (BuiltInRegistries.PARTICLE_TYPE.containsKey(rl)) {
            var pt = BuiltInRegistries.PARTICLE_TYPE.get(rl);
            if (pt instanceof ParticleOptions po) return po;
        }
        return ParticleTypes.FLAME;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("LuaCoreEntityId", logicalEntityId());
        tag.put("LuaCoreData", customData);
        tag.putInt("LuaCoreAge", ageTicks);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("LuaCoreEntityId") && nativeLogicalId == null) {
            this.entityData.set(DATA_LOGICAL_ID, tag.getString("LuaCoreEntityId"));
        }
        if (tag.contains("LuaCoreData")) this.customData = tag.getCompound("LuaCoreData");
        this.ageTicks = tag.getInt("LuaCoreAge");
        refreshFromDefinition();
    }

    private void invokeLua(String hook, @Nullable LuaTable extra) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return;
        Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(logicalEntityId(), hook);
        if (cb.isEmpty() || !(cb.get().callable() instanceof LuaFunction fn)) return;
        LuaTable ctx = extra != null ? extra : new LuaTable();
        ctx.rawset("entity", WorldBridge.wrapEntity(this));
        ctx.rawset("projectile", WorldBridge.wrapEntity(this));
        ctx.rawset("level", WorldBridge.wrapLevel(this.level()));
        ctx.rawset("is_client", ValueFactory.valueOf(this.level().isClientSide()));
        try {
            mod.runtime().invokeFunction(fn, ctx);
        } catch (Exception e) {
            mod.reportScriptError("Projectile " + logicalEntityId() + " " + hook, e);
        }
    }
}
