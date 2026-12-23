package com.luacore.runtime.model;

import java.util.*;

/**
 * Stateful Blockbench / Bedrock keyframe animation playback controller:
 *  - Smooth cross-fade blending between clips
 *  - Linear, Catmull-Rom smooth, step, and cubic-bezier keyframe interpolation
 *  - Full Molang evaluation inside keyframe coordinates
 *  - Timeline sound / particle / script event triggering on timestamp crossings
 *  - Automatic entity state selection (`death` > `hurt` > `attack` > `fly` > `swim` > `sit` > `run` > `walk` > `idle`)
 *  - Procedural humanoid/quadruped limb fallback (`head`, `left_arm`, `right_arm`, `left_leg`, `right_leg`)
 */
public final class AnimationController {
    public record BonePose(
            BlockbenchModel.Vec3f position,
            BlockbenchModel.Vec3f rotationDeg,
            BlockbenchModel.Vec3f scale
    ) {
        public static final BonePose IDENTITY = new BonePose(
                BlockbenchModel.Vec3f.ZERO,
                BlockbenchModel.Vec3f.ZERO,
                BlockbenchModel.Vec3f.ONE
        );

        public static BonePose lerp(BonePose a, BonePose b, float t) {
            return new BonePose(
                    BlockbenchModel.Vec3f.lerp(a.position, b.position, t),
                    BlockbenchModel.Vec3f.lerp(a.rotationDeg, b.rotationDeg, t),
                    BlockbenchModel.Vec3f.lerp(a.scale, b.scale, t)
            );
        }
    }

    private String activeClip = "";
    private float activeTimeSec = 0f;
    private float activeSpeed = 1f;
    private BlockbenchModel.LoopMode loopOverride = null;
    private boolean manualLock = false;
    private boolean finished = false;

    private String previousClip = "";
    private float previousTimeSec = 0f;
    private float blendElapsedSec = 1f;
    private float blendDurationSec = 0.15f;

    public String activeClipName() { return activeClip; }
    public float activeTimeSec() { return activeTimeSec; }
    public boolean isManualLocked() { return manualLock; }
    public boolean isFinished() { return finished; }

    public void play(String clipName, float speed, BlockbenchModel.LoopMode loopMode, boolean manual, float blendSec) {
        if (clipName == null || clipName.isBlank()) return;
        if (!clipName.equals(this.activeClip) || manual) {
            this.previousClip = this.activeClip;
            this.previousTimeSec = this.activeTimeSec;
            this.blendDurationSec = Math.max(0f, blendSec);
            this.blendElapsedSec = 0f;
            this.activeClip = clipName;
            this.activeTimeSec = 0f;
            this.finished = false;
        }
        this.activeSpeed = speed > 0f ? speed : 1f;
        this.loopOverride = loopMode;
        this.manualLock = manual;
    }

    public void stopManual() {
        this.manualLock = false;
    }

    public void selectAutomaticState(
            BlockbenchModel model,
            boolean isDead,
            boolean isHurt,
            boolean isAttacking,
            boolean isFlying,
            boolean isSwimming,
            boolean isSitting,
            boolean isSprinting,
            boolean isMoving
    ) {
        if (model == null || !model.hasAnimations()) return;
        if (manualLock && !finished && !isDead) return;
        if (manualLock && finished) {
            manualLock = false;
        }

        String chosen = null;
        if (isDead) chosen = pickFirst(model, "death", "die");
        if (chosen == null && isHurt) chosen = pickFirst(model, "hurt", "damage", "hit");
        if (chosen == null && isAttacking) chosen = pickFirst(model, "attack", "swing", "bite", "cast");
        if (chosen == null && isFlying) chosen = pickFirst(model, "fly", "flying", "glide");
        if (chosen == null && isSwimming) chosen = pickFirst(model, "swim", "swimming");
        if (chosen == null && isSitting) chosen = pickFirst(model, "sit", "sitting");
        if (chosen == null && isSprinting) chosen = pickFirst(model, "run", "sprint", "charge", "walk", "move");
        if (chosen == null && isMoving) chosen = pickFirst(model, "walk", "walking", "move", "run");
        if (chosen == null) chosen = pickFirst(model, "idle", "standing", "default");
        if (chosen == null) {
            chosen = model.animations().keySet().iterator().next();
        }

        if (!chosen.equals(this.activeClip)) {
            play(chosen, 1f, null, false, 0.15f);
        }
    }

    private static String pickFirst(BlockbenchModel model, String... candidates) {
        for (String c : candidates) {
            var opt = model.findAnimation(c);
            if (opt.isPresent()) return opt.get().name();
        }
        return null;
    }

    /**
     * Advances animation clock by `deltaSec` and returns any TimelineEvents triggered in this interval.
     */
    public List<BlockbenchModel.TimelineEvent> advance(BlockbenchModel model, float deltaSec) {
        if (deltaSec <= 0f || model == null || activeClip.isEmpty()) return List.of();
        blendElapsedSec += deltaSec;

        var clipOpt = model.findAnimation(activeClip);
        if (clipOpt.isEmpty()) return List.of();
        BlockbenchModel.AnimationClip clip = clipOpt.get();
        BlockbenchModel.LoopMode mode = loopOverride != null ? loopOverride : clip.loopMode();
        float len = Math.max(0.01f, clip.lengthSec());

        float prev = activeTimeSec;
        float next = prev + deltaSec * activeSpeed;
        List<BlockbenchModel.TimelineEvent> triggered = new ArrayList<>();

        if (mode == BlockbenchModel.LoopMode.LOOP) {
            if (next >= len) {
                collectEventsInRange(clip.events(), prev, len + 0.0001f, triggered);
                float wrapped = next % len;
                collectEventsInRange(clip.events(), 0f, wrapped, triggered);
                activeTimeSec = wrapped;
            } else {
                collectEventsInRange(clip.events(), prev, next, triggered);
                activeTimeSec = next;
            }
            finished = false;
        } else {
            if (next >= len) {
                collectEventsInRange(clip.events(), prev, len + 0.0001f, triggered);
                activeTimeSec = mode == BlockbenchModel.LoopMode.HOLD_ON_LAST_FRAME ? len : len;
                finished = true;
            } else {
                collectEventsInRange(clip.events(), prev, next, triggered);
                activeTimeSec = next;
            }
        }
        return triggered;
    }

    private static void collectEventsInRange(
            List<BlockbenchModel.TimelineEvent> all,
            float fromExclusive,
            float toInclusive,
            List<BlockbenchModel.TimelineEvent> sink
    ) {
        for (BlockbenchModel.TimelineEvent ev : all) {
            if ((ev.timeSec() > fromExclusive && ev.timeSec() <= toInclusive)
                    || (fromExclusive == 0f && ev.timeSec() == 0f && toInclusive > 0f)) {
                sink.add(ev);
            }
        }
    }

    /**
     * Evaluates the full bone pose map (with cross-fade blending + procedural fallback for un-animated limbs).
     */
    public Map<String, BonePose> evaluatePose(
            BlockbenchModel model,
            MolangEngine.MolangContext ctx,
            float limbSwing,
            float limbSwingAmount
    ) {
        Map<String, BonePose> result = new LinkedHashMap<>();
        if (model == null) return result;

        BlockbenchModel.AnimationClip currClip = activeClip.isEmpty() ? null : model.findAnimation(activeClip).orElse(null);
        BlockbenchModel.AnimationClip prevClip = previousClip.isEmpty() ? null : model.findAnimation(previousClip).orElse(null);
        float blendT = (blendDurationSec > 0f && blendElapsedSec < blendDurationSec && prevClip != null)
                ? Math.max(0f, Math.min(1f, blendElapsedSec / blendDurationSec))
                : 1.0f;

        if (currClip != null) {
            ctx.animTime = activeTimeSec;
            for (BlockbenchModel.BoneTrack tr : currClip.tracks().values()) {
                BonePose cur = sampleTrack(tr, activeTimeSec, ctx);
                if (blendT < 1.0f && prevClip != null) {
                    BlockbenchModel.BoneTrack prevTr = prevClip.tracks().get(tr.boneName());
                    BonePose prevPose = prevTr != null ? sampleTrack(prevTr, previousTimeSec, ctx) : BonePose.IDENTITY;
                    cur = BonePose.lerp(prevPose, cur, blendT);
                }
                result.put(tr.boneName(), cur);
            }
        }

        // Procedural fallback for standard humanoid/quadruped bone names when NOT driven by a keyframe track!
        applyProceduralFallback(model.rootBones(), result, ctx, limbSwing, limbSwingAmount);
        return result;
    }

    private static void applyProceduralFallback(
            List<BlockbenchModel.Bone> bones,
            Map<String, BonePose> poses,
            MolangEngine.MolangContext ctx,
            float limbSwing,
            float limbSwingAmount
    ) {
        for (BlockbenchModel.Bone b : bones) {
            if (!poses.containsKey(b.name())) {
                String lower = b.name().toLowerCase(Locale.ROOT);
                float swing = (float) Math.cos(limbSwing * 0.6662f) * 55f * limbSwingAmount;
                if ("head".equals(lower)) {
                    poses.put(b.name(), new BonePose(BlockbenchModel.Vec3f.ZERO,
                            new BlockbenchModel.Vec3f((float) ctx.headXRot, (float) ctx.headYRot, 0f),
                            BlockbenchModel.Vec3f.ONE));
                } else if (lower.equals("left_leg") || lower.equals("leg_left") || lower.equals("back_left_leg")) {
                    poses.put(b.name(), new BonePose(BlockbenchModel.Vec3f.ZERO,
                            new BlockbenchModel.Vec3f(swing, 0f, 0f), BlockbenchModel.Vec3f.ONE));
                } else if (lower.equals("right_leg") || lower.equals("leg_right") || lower.equals("back_right_leg")) {
                    poses.put(b.name(), new BonePose(BlockbenchModel.Vec3f.ZERO,
                            new BlockbenchModel.Vec3f(-swing, 0f, 0f), BlockbenchModel.Vec3f.ONE));
                } else if (lower.equals("left_arm") || lower.equals("arm_left") || lower.equals("front_left_leg")) {
                    poses.put(b.name(), new BonePose(BlockbenchModel.Vec3f.ZERO,
                            new BlockbenchModel.Vec3f(-swing * 0.7f, 0f, 0f), BlockbenchModel.Vec3f.ONE));
                } else if (lower.equals("right_arm") || lower.equals("arm_right") || lower.equals("front_right_leg")) {
                    poses.put(b.name(), new BonePose(BlockbenchModel.Vec3f.ZERO,
                            new BlockbenchModel.Vec3f(swing * 0.7f, 0f, 0f), BlockbenchModel.Vec3f.ONE));
                }
            }
            applyProceduralFallback(b.children(), poses, ctx, limbSwing, limbSwingAmount);
        }
    }

    private static BonePose sampleTrack(BlockbenchModel.BoneTrack tr, float timeSec, MolangEngine.MolangContext ctx) {
        BlockbenchModel.Vec3f pos = sampleChannel(tr.position(), timeSec, ctx, BlockbenchModel.Vec3f.ZERO);
        BlockbenchModel.Vec3f rot = sampleChannel(tr.rotation(), timeSec, ctx, BlockbenchModel.Vec3f.ZERO);
        BlockbenchModel.Vec3f scl = sampleChannel(tr.scale(), timeSec, ctx, BlockbenchModel.Vec3f.ONE);
        return new BonePose(pos, rot, scl);
    }

    private static BlockbenchModel.Vec3f sampleChannel(
            List<BlockbenchModel.Keyframe> kfs,
            float timeSec,
            MolangEngine.MolangContext ctx,
            BlockbenchModel.Vec3f defaultVal
    ) {
        if (kfs == null || kfs.isEmpty()) return defaultVal;
        if (kfs.size() == 1 || timeSec <= kfs.get(0).timeSec()) {
            return kfs.get(0).post().eval(ctx);
        }
        int last = kfs.size() - 1;
        if (timeSec >= kfs.get(last).timeSec()) {
            return kfs.get(last).post().eval(ctx);
        }
        int idx = 0;
        for (int i = 0; i < last; i++) {
            if (timeSec >= kfs.get(i).timeSec() && timeSec <= kfs.get(i + 1).timeSec()) {
                idx = i;
                break;
            }
        }
        BlockbenchModel.Keyframe a = kfs.get(idx);
        BlockbenchModel.Keyframe b = kfs.get(idx + 1);
        float span = Math.max(1e-5f, b.timeSec() - a.timeSec());
        float t = Math.max(0f, Math.min(1f, (timeSec - a.timeSec()) / span));

        BlockbenchModel.Vec3f vA = a.post().eval(ctx);
        BlockbenchModel.Vec3f vB = b.pre().eval(ctx);

        return switch (a.lerpMode()) {
            case "step" -> vA;
            case "catmullrom", "smooth" -> {
                BlockbenchModel.Vec3f p0 = idx > 0 ? kfs.get(idx - 1).post().eval(ctx) : vA;
                BlockbenchModel.Vec3f p3 = idx + 2 <= last ? kfs.get(idx + 2).pre().eval(ctx) : vB;
                yield BlockbenchModel.Vec3f.catmullRom(p0, vA, vB, p3, t);
            }
            case "bezier" -> {
                float smoothT = t * t * (3f - 2f * t);
                yield BlockbenchModel.Vec3f.lerp(vA, vB, smoothT);
            }
            default -> BlockbenchModel.Vec3f.lerp(vA, vB, t);
        };
    }
}
