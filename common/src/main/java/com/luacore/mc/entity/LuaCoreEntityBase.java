package com.luacore.mc.entity;

import com.luacore.mc.LuaCoreMod;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.model.AnimationController;
import net.minecraft.nbt.CompoundTag;

import java.util.Optional;

/**
 * Unified contract implemented by ALL LuaCore custom entity carriers (Mob, Animal, Projectile, Vehicle, Display).
 */
public interface LuaCoreEntityBase {
    String logicalEntityId();

    void setLogicalEntityId(String id);

    default Optional<ContentDefinition.EntityDef> entityDef() {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        return mod == null ? Optional.empty() : mod.contentManager().getEntityDef(logicalEntityId());
    }

    CompoundTag customData();

    void playSyncedAnimation(String animName, float speed, boolean loop, boolean manual);

    void stopSyncedAnimation();

    String syncedAnimationName();

    float syncedAnimationSpeed();

    boolean syncedAnimationLoop();

    int syncedAnimationSeq();

    AnimationController clientAnimationController();

    float pollClientDeltaSeconds();

    void refreshFromDefinition();
}
