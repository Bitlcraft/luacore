package com.luacore.mc.entity;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.dsl.ContentDefinition;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.Optional;

/**
 * Custom Rideable Vehicle / Mount carrier (`vehicle` archetype) with multi-seat support,
 * WASD steering, optional flight & water gliding, and live `on_ride_tick` Lua callbacks!
 */
public class LuaCoreVehicleEntity extends LuaCoreMobEntity implements PlayerRideable {
    public LuaCoreVehicleEntity(EntityType<? extends PathfinderMob> type, Level level, @Nullable String nativeLogicalId) {
        super(type, level, nativeLogicalId);
    }

    private ContentDefinition.VehicleDef vDef() {
        return entityDef().map(ContentDefinition.EntityDef::vehicle)
                .filter(v -> v != null)
                .orElse(ContentDefinition.VehicleDef.DEFAULT);
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand == InteractionHand.MAIN_HAND && !player.isSecondaryUseActive()) {
            if (!this.level().isClientSide() && this.canAddPassenger(player)) {
                player.startRiding(this);
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide());
        }
        return super.mobInteract(player, hand);
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return this.getPassengers().size() < Math.max(1, vDef().seats());
    }

    @Nullable
    @Override
    public LivingEntity getControllingPassenger() {
        if (!vDef().controlledByRider()) return null;
        Entity first = this.getFirstPassenger();
        return first instanceof LivingEntity le ? le : null;
    }

    @Override
    public Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float partialTick) {
        int idx = this.getPassengers().indexOf(passenger);
        double zOff = idx <= 0 ? 0.0 : -0.65 * idx;
        return new Vec3(0.0, dimensions.height() * 0.75 + vDef().riderYOffset(), zOff);
    }

    @Override
    public boolean causeFallDamage(float fallDistance, float multiplier, DamageSource source) {
        return !vDef().canFly() && super.causeFallDamage(fallDistance, multiplier, source);
    }

    @Override
    public void travel(Vec3 travelVector) {
        LivingEntity driver = getControllingPassenger();
        if (this.isAlive() && driver != null) {
            ContentDefinition.VehicleDef vd = vDef();
            this.setYRot(driver.getYRot());
            this.yRotO = this.getYRot();
            this.setXRot(driver.getXRot() * 0.5f);
            this.setRot(this.getYRot(), this.getXRot());
            this.yBodyRot = this.getYRot();
            this.yHeadRot = this.yBodyRot;

            float strafe = driver.xxa * 0.5f;
            float forward = driver.zza;
            if (forward <= 0f) forward *= 0.4f;

            this.setSpeed(Math.max(0.05f, vd.speed()));

            if (vd.canFly()) {
                double vy = this.getDeltaMovement().y * 0.8;
                if (driver.isShiftKeyDown()) {
                    vy = Math.max(-0.45, vy - 0.12);
                } else if (forward > 0.01f) {
                    vy = -Math.sin(Math.toRadians(driver.getXRot())) * vd.speed();
                } else {
                    vy *= 0.6;
                }
                this.setNoGravity(true);
                this.setDeltaMovement(this.getDeltaMovement().x, vy, this.getDeltaMovement().z);
                super.travel(new Vec3(strafe, 0, forward));
            } else {
                this.setNoGravity(false);
                if (vd.canSwim() && this.isInWater()) {
                    this.setDeltaMovement(this.getDeltaMovement().add(0, 0.04, 0));
                }
                super.travel(new Vec3(strafe, travelVector.y, forward));
            }

            if (!this.level().isClientSide()) {
                LuaCoreMod mod = LuaCoreMod.getOrNull();
                if (mod != null) {
                    Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(logicalEntityId(), "on_ride_tick");
                    if (cb.isPresent() && cb.get().callable() instanceof LuaFunction fn) {
                        LuaTable ctx = new LuaTable();
                        ctx.rawset("entity", WorldBridge.wrapEntity(this));
                        ctx.rawset("rider", WorldBridge.wrapEntity(driver));
                        ctx.rawset("level", WorldBridge.wrapLevel(this.level()));
                        try {
                            mod.runtime().invokeFunction(fn, ctx);
                        } catch (Exception e) {
                            mod.reportScriptError("Vehicle " + logicalEntityId() + " on_ride_tick", e);
                        }
                    }
                }
            }
            return;
        }
        if (vDef().canFly()) {
            this.setNoGravity(false);
        }
        super.travel(travelVector);
    }
}
