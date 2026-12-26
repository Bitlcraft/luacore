package com.luacore.mc.client.entity;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.mc.client.model.BlockbenchMeshRenderer;
import com.luacore.mc.client.model.BlockbenchModelManager;
import com.luacore.mc.entity.LuaCoreEntityBase;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.model.AnimationController;
import com.luacore.runtime.model.BlockbenchModel;
import com.luacore.runtime.model.MolangEngine;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.ValueFactory;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.*;

/**
 * Universal Blockbench 3D Entity Renderer (`.bbmodel`, `.geo.json`, `.animation.json`, Java `.json`)
 * powering ALL LuaCore custom mobs, animals, NPCs, bosses, vehicles, and display props!
 */
public final class LuaCoreEntityRenderer<T extends Entity & LuaCoreEntityBase> extends EntityRenderer<T> {
    private static final ResourceLocation DEFAULT_TEX = ResourceLocation.withDefaultNamespace("textures/entity/zombie/zombie.png");
    private final Map<Integer, Integer> lastSeenAnimSeq = new WeakHashMap<>();

    public LuaCoreEntityRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.5f;
    }

    @Override
    public ResourceLocation getTextureLocation(T entity) {
        return entity.entityDef()
                .map(ContentDefinition.EntityDef::texture)
                .filter(s -> s != null && !s.isBlank())
                .map(BlockbenchModelManager::normalizeTextureLoc)
                .orElse(DEFAULT_TEX);
    }

    @Override
    public void render(T entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight) {
        Optional<ContentDefinition.EntityDef> defOpt = entity.entityDef();
        float scale = defOpt.map(ContentDefinition.EntityDef::scale).orElse(1.0f);
        this.shadowRadius = defOpt.map(ContentDefinition.EntityDef::shadowRadius).orElse(0.5f);

        Optional<BlockbenchModelManager.LoadedModel> loadedOpt = defOpt.flatMap(def ->
                BlockbenchModelManager.getOrLoad(
                        "entity:" + def.id(),
                        def.model(),
                        def.animations(),
                        def.texture(),
                        def.emissiveTexture(),
                        def.modelBbmodelBase64()
                )
        );

        poseStack.pushPose();

        // Align entity body facing yaw
        float bodyYaw = entity instanceof LivingEntity le
                ? Mth.rotLerp(partialTick, le.yBodyRotO, le.yBodyRot)
                : Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot());
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0f - bodyYaw));
        if (scale != 1.0f) {
            poseStack.scale(scale, scale, scale);
        }

        // Death tilt if no custom death animation exists
        int overlay = OverlayTexture.NO_OVERLAY;
        if (entity instanceof LivingEntity le) {
            boolean hurtFlash = le.hurtTime > 0 || le.deathTime > 0;
            overlay = OverlayTexture.pack(OverlayTexture.u(0f), OverlayTexture.v(hurtFlash));
            boolean hasDeathAnim = loadedOpt.map(l -> l.model().findAnimation("death").isPresent()).orElse(false);
            if (le.deathTime > 0 && !hasDeathAnim) {
                float f = Math.min(1.0f, Mth.sqrt(((float) le.deathTime + partialTick - 1.0f) / 20.0f * 1.6f));
                poseStack.mulPose(Axis.ZP.rotationDegrees(f * 90.0f));
            }
        }

        if (loadedOpt.isPresent()) {
            BlockbenchModelManager.LoadedModel loaded = loadedOpt.get();
            AnimationController ctrl = entity.clientAnimationController();
            float dt = entity.pollClientDeltaSeconds();

            // Sync explicit server-triggered animations (`entity:play_animation(...)` / abilities)
            int seq = entity.syncedAnimationSeq();
            int prevSeq = lastSeenAnimSeq.getOrDefault(entity.getId(), 0);
            if (seq != prevSeq) {
                lastSeenAnimSeq.put(entity.getId(), seq);
                String animName = entity.syncedAnimationName();
                if (animName == null || animName.isBlank()) {
                    ctrl.stopManual();
                } else {
                    BlockbenchModel.LoopMode lm = entity.syncedAnimationLoop()
                            ? BlockbenchModel.LoopMode.LOOP
                            : BlockbenchModel.LoopMode.ONCE;
                    ctrl.play(animName, entity.syncedAnimationSpeed(), lm, true, 0.12f);
                }
            }

            // Build Molang context & automatic state selection
            MolangEngine.MolangContext mCtx = buildMolangContext(entity, partialTick);
            boolean isDead = entity instanceof LivingEntity le && !le.isAlive();
            boolean isHurt = entity instanceof LivingEntity le && le.hurtTime > 0;
            boolean isAttack = entity instanceof LivingEntity le && le.swinging;
            boolean isFly = defOpt.map(d -> "flying".equals(d.archetype())).orElse(false) && !entity.onGround();
            boolean isSwim = entity.isInWater();
            boolean isSit = entity instanceof TamableAnimal ta && ta.isInSittingPose();
            boolean isSprint = entity.isSprinting();
            boolean isMoving = mCtx.isMoving;

            ctrl.selectAutomaticState(loaded.model(), isDead, isHurt, isAttack, isFly, isSwim, isSit, isSprint, isMoving);
            List<BlockbenchModel.TimelineEvent> fired = ctrl.advance(loaded.model(), dt);
            handleTimelineEvents(entity, fired);

            float limbPos = entity instanceof LivingEntity le ? le.walkAnimation.position(partialTick) : 0f;
            float limbSpd = entity instanceof LivingEntity le ? le.walkAnimation.speed(partialTick) : 0f;
            Map<String, AnimationController.BonePose> poses = ctrl.evaluatePose(loaded.model(), mCtx, limbPos, limbSpd);

            // Auto-center `[0..16]` Java-space models used on entities so they align cleanly with entity hitboxes!
            if (loaded.model().isJavaBlockSpace()) {
                poseStack.translate(-0.5f, 0.0f, -0.5f);
            }

            BlockbenchMeshRenderer.renderModel(loaded, poses, poseStack, bufferSource, packedLight, overlay, 0xFFFFFFFF, false);
        } else {
            // Clean textured fallback cuboid matching the entity's exact hitbox so model-less entities stay clearly visible!
            float w = entity.getBbWidth() * 16f / Math.max(0.01f, scale);
            float h = entity.getBbHeight() * 16f / Math.max(0.01f, scale);
            BlockbenchModel fallbackModel = createFallbackBoxModel(w, h);
            BlockbenchModelManager.LoadedModel fallbackLoaded = new BlockbenchModelManager.LoadedModel(
                    fallbackModel, List.of(getTextureLocation(entity)), null);
            BlockbenchMeshRenderer.renderModel(fallbackLoaded, Map.of(), poseStack, bufferSource, packedLight, overlay, 0xFFFFFFFF, false);
        }

        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    private static MolangEngine.MolangContext buildMolangContext(Entity entity, float partialTick) {
        MolangEngine.MolangContext ctx = new MolangEngine.MolangContext();
        ctx.lifeTime = (entity.tickCount + partialTick) / 20.0;
        double dx = entity.getX() - entity.xo;
        double dz = entity.getZ() - entity.zo;
        double hSpd = Math.sqrt(dx * dx + dz * dz) * 20.0;
        ctx.groundSpeed = hSpd;
        ctx.isMoving = hSpd > 0.12;
        ctx.isInWater = entity.isInWater();
        ctx.isOnGround = entity.onGround();
        ctx.isSprinting = entity.isSprinting();
        ctx.isSneaking = entity.isShiftKeyDown();
        ctx.isRiding = entity.isPassenger();
        ctx.isSwimming = entity.isSwimming();
        ctx.isAlive = entity.isAlive();
        if (entity instanceof LivingEntity le) {
            ctx.health = le.getHealth();
            ctx.maxHealth = le.getMaxHealth();
            ctx.hurtTime = le.hurtTime;
            float bodyYaw = Mth.rotLerp(partialTick, le.yBodyRotO, le.yBodyRot);
            float headYaw = Mth.rotLerp(partialTick, le.yHeadRotO, le.yHeadRot);
            ctx.headYRot = Mth.wrapDegrees(headYaw - bodyYaw);
            ctx.headXRot = Mth.lerp(partialTick, le.xRotO, le.getXRot());
            ctx.modifiedDistanceMoved = le.walkAnimation.position(partialTick);
            ctx.modifiedMoveSpeed = le.walkAnimation.speed(partialTick);
        }
        if (entity instanceof TamableAnimal ta) {
            ctx.isSitting = ta.isInSittingPose();
        }
        return ctx;
    }

    private void handleTimelineEvents(T entity, List<BlockbenchModel.TimelineEvent> events) {
        if (events.isEmpty()) return;
        for (BlockbenchModel.TimelineEvent ev : events) {
            switch (ev.kind()) {
                case "sound" -> {
                    ResourceLocation rl = LuaCoreConstants.parseId(ev.value());
                    SoundEvent snd = BuiltInRegistries.SOUND_EVENT.containsKey(rl)
                            ? BuiltInRegistries.SOUND_EVENT.get(rl)
                            : SoundEvent.createVariableRangeEvent(rl);
                    entity.level().playLocalSound(entity.getX(), entity.getY(), entity.getZ(),
                            snd, SoundSource.NEUTRAL, 1.0f, 1.0f, false);
                }
                case "particle" -> {
                    ResourceLocation rl = LuaCoreConstants.parseId(ev.value());
                    ParticleOptions po = BuiltInRegistries.PARTICLE_TYPE.containsKey(rl)
                            && BuiltInRegistries.PARTICLE_TYPE.get(rl) instanceof ParticleOptions p
                            ? p : ParticleTypes.FLAME;
                    entity.level().addParticle(po, entity.getX(), entity.getY() + entity.getBbHeight() * 0.5, entity.getZ(), 0, 0.05, 0);
                }
                case "script" -> {
                    LuaCoreMod mod = LuaCoreMod.getOrNull();
                    if (mod != null) {
                        Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry()
                                .get(entity.logicalEntityId(), "on_animation_event");
                        if (cb.isPresent() && cb.get().callable() instanceof LuaFunction fn) {
                            LuaTable ctx = new LuaTable();
                            ctx.rawset("entity", WorldBridge.wrapEntity(entity));
                            ctx.rawset("event", ValueFactory.valueOf(ev.value()));
                            ctx.rawset("time", ValueFactory.valueOf(ev.timeSec()));
                            try {
                                mod.runtime().invokeFunction(fn, ctx);
                            } catch (Exception e) {
                                mod.reportScriptError("Entity " + entity.logicalEntityId() + " on_animation_event", e);
                            }
                        }
                    }
                }
                default -> {}
            }
        }
    }

    private static BlockbenchModel createFallbackBoxModel(float w, float h) {
        BlockbenchModel.Cube c = new BlockbenchModel.Cube(
                "body",
                new BlockbenchModel.Vec3f(-w / 2f, 0f, -w / 2f),
                new BlockbenchModel.Vec3f(w, h, w),
                BlockbenchModel.Vec3f.ZERO,
                BlockbenchModel.Vec3f.ZERO,
                0f, false, false, 0f, 0f, Map.of(), 0
        );
        BlockbenchModel.Bone root = new BlockbenchModel.Bone(
                "root", null, BlockbenchModel.Vec3f.ZERO, BlockbenchModel.Vec3f.ZERO,
                false, 0f, List.of(c), List.of()
        );
        return new BlockbenchModel("fallback", "bbmodel", 64, 64, List.of(root), List.of(), Map.of(), Map.of());
    }
}
