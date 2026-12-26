package com.luacore.runtime.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.*;

/**
 * Canonical zero-dependency 3D model representation unifying:
 *  - Blockbench native projects (`.bbmodel`, with embedded Base64 textures & animations)
 *  - Bedrock geometry + animations (`.geo.json` + `.animation.json`)
 *  - Minecraft Java Block/Item JSON (`.json`)
 */
public final class BlockbenchModel {
    public record Vec3f(float x, float y, float z) {
        public static final Vec3f ZERO = new Vec3f(0f, 0f, 0f);
        public static final Vec3f ONE = new Vec3f(1f, 1f, 1f);

        public Vec3f add(Vec3f other) {
            return new Vec3f(x + other.x, y + other.y, z + other.z);
        }

        public Vec3f scale(float s) {
            return new Vec3f(x * s, y * s, z * s);
        }

        public static Vec3f lerp(Vec3f a, Vec3f b, float t) {
            return new Vec3f(
                    a.x + (b.x - a.x) * t,
                    a.y + (b.y - a.y) * t,
                    a.z + (b.z - a.z) * t
            );
        }

        public static Vec3f catmullRom(Vec3f p0, Vec3f p1, Vec3f p2, Vec3f p3, float t) {
            float t2 = t * t;
            float t3 = t2 * t;
            return new Vec3f(
                    catmull(p0.x, p1.x, p2.x, p3.x, t, t2, t3),
                    catmull(p0.y, p1.y, p2.y, p3.y, t, t2, t3),
                    catmull(p0.z, p1.z, p2.z, p3.z, t, t2, t3)
            );
        }

        private static float catmull(float p0, float p1, float p2, float p3, float t, float t2, float t3) {
            return 0.5f * ((2f * p1)
                    + (-p0 + p2) * t
                    + (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2
                    + (-p0 + 3f * p1 - 3f * p2 + p3) * t3);
        }
    }

    public record FaceUv(float u0, float v0, float u1, float v1, int rotationDeg, int textureIndex) {}

    public record Cube(
            String name,
            Vec3f origin,       // min corner in model pixels (16 px = 1 block)
            Vec3f size,         // width, height, depth in model pixels
            Vec3f pivot,        // rotation pivot in model pixels
            Vec3f rotationDeg,  // X, Y, Z rotation in degrees
            float inflate,
            boolean mirror,
            boolean perFaceUv,
            float boxU,
            float boxV,
            Map<String, FaceUv> faces, // north, south, east, west, up, down
            int textureIndex
    ) {
        public Cube {
            name = name == null ? "cube" : name;
            origin = origin == null ? Vec3f.ZERO : origin;
            size = size == null ? Vec3f.ZERO : size;
            pivot = pivot == null ? Vec3f.ZERO : pivot;
            rotationDeg = rotationDeg == null ? Vec3f.ZERO : rotationDeg;
            faces = faces == null ? Map.of() : Map.copyOf(faces);
        }
    }

    public record Bone(
            String name,
            String parent,
            Vec3f pivot,
            Vec3f rotationDeg,
            boolean mirror,
            float inflate,
            List<Cube> cubes,
            List<Bone> children
    ) {
        public Bone {
            name = name == null ? "root" : name;
            pivot = pivot == null ? Vec3f.ZERO : pivot;
            rotationDeg = rotationDeg == null ? Vec3f.ZERO : rotationDeg;
            cubes = cubes == null ? List.of() : List.copyOf(cubes);
            children = children == null ? List.of() : List.copyOf(children);
        }
    }

    public record EmbeddedTexture(
            int index,
            String id,
            String name,
            int width,
            int height,
            byte[] pngBytes
    ) {}

    public record DisplayTransform(Vec3f rotation, Vec3f translation, Vec3f scale) {
        public DisplayTransform {
            rotation = rotation == null ? Vec3f.ZERO : rotation;
            translation = translation == null ? Vec3f.ZERO : translation;
            scale = scale == null ? Vec3f.ONE : scale;
        }
    }

    public record ExprVec3(String xExpr, String yExpr, String zExpr) {
        public static ExprVec3 constant(float x, float y, float z) {
            return new ExprVec3(Float.toString(x), Float.toString(y), Float.toString(z));
        }

        public Vec3f eval(MolangEngine.MolangContext ctx) {
            return new Vec3f(
                    (float) MolangEngine.eval(xExpr, ctx),
                    (float) MolangEngine.eval(yExpr, ctx),
                    (float) MolangEngine.eval(zExpr, ctx)
            );
        }
    }

    public record Keyframe(
            float timeSec,
            ExprVec3 pre,
            ExprVec3 post,
            String lerpMode // linear, catmullrom, step, bezier
    ) {
        public Keyframe {
            lerpMode = lerpMode == null || lerpMode.isBlank() ? "linear" : lerpMode.toLowerCase(Locale.ROOT);
            post = post == null ? pre : post;
        }
    }

    public record BoneTrack(
            String boneName,
            List<Keyframe> position,
            List<Keyframe> rotation,
            List<Keyframe> scale
    ) {
        public BoneTrack {
            position = position == null ? List.of() : List.copyOf(position);
            rotation = rotation == null ? List.of() : List.copyOf(rotation);
            scale = scale == null ? List.of() : List.copyOf(scale);
        }
    }

    public record TimelineEvent(float timeSec, String kind, String value, String locator) {}

    public enum LoopMode {
        ONCE,
        LOOP,
        HOLD_ON_LAST_FRAME
    }

    public record AnimationClip(
            String name,
            float lengthSec,
            LoopMode loopMode,
            Map<String, BoneTrack> tracks,
            List<TimelineEvent> events
    ) {
        public AnimationClip {
            tracks = tracks == null ? Map.of() : Map.copyOf(tracks);
            events = events == null ? List.of() : List.copyOf(events);
        }
    }

    public record ModelBounds(
            float minX, float minY, float minZ,
            float maxX, float maxY, float maxZ,
            boolean empty
    ) {
        public static final ModelBounds EMPTY = new ModelBounds(0f, 0f, 0f, 0f, 0f, 0f, true);

        public float sizeX() { return empty ? 0f : (maxX - minX); }
        public float sizeY() { return empty ? 0f : (maxY - minY); }
        public float sizeZ() { return empty ? 0f : (maxZ - minZ); }
        public float centerX() { return empty ? 0f : (minX + maxX) * 0.5f; }
        public float centerY() { return empty ? 0f : (minY + maxY) * 0.5f; }
        public float centerZ() { return empty ? 0f : (minZ + maxZ) * 0.5f; }
        public float maxSpan() { return Math.max(sizeX(), Math.max(sizeY(), sizeZ())); }

        /**
         * Returns true when this geometry lives in Minecraft Java `[0..16]` block/item space
         * (centered near `(8, y, 8)` rather than Bedrock/entity `(0, y, 0)`).
         */
        public boolean isJavaBlockSpace() {
            if (empty) return false;
            float cx = centerX();
            float cz = centerZ();
            return cx > 4.0f && cz > 4.0f
                    && Math.abs(cx - 8.0f) < Math.abs(cx)
                    && Math.abs(cz - 8.0f) < Math.abs(cz);
        }
    }

    private final String id;
    private final String format; // bbmodel, bedrock_geo, java_json
    private final int textureWidth;
    private final int textureHeight;
    private final List<Bone> rootBones;
    private final List<EmbeddedTexture> embeddedTextures;
    private final Map<String, AnimationClip> animations;
    private final Map<String, DisplayTransform> displayTransforms;
    private final ModelBounds bounds;

    public BlockbenchModel(
            String id,
            String format,
            int textureWidth,
            int textureHeight,
            List<Bone> rootBones,
            List<EmbeddedTexture> embeddedTextures,
            Map<String, AnimationClip> animations,
            Map<String, DisplayTransform> displayTransforms
    ) {
        this.id = id;
        this.format = format == null ? "bbmodel" : format;
        this.textureWidth = Math.max(1, textureWidth);
        this.textureHeight = Math.max(1, textureHeight);
        this.rootBones = rootBones == null ? List.of() : List.copyOf(rootBones);
        this.embeddedTextures = embeddedTextures == null ? List.of() : List.copyOf(embeddedTextures);
        this.animations = animations == null ? Map.of() : Map.copyOf(animations);
        this.displayTransforms = displayTransforms == null ? Map.of() : Map.copyOf(displayTransforms);
        this.bounds = computeBounds(this.rootBones);
    }

    public String id() { return id; }
    public String format() { return format; }
    public int textureWidth() { return textureWidth; }
    public int textureHeight() { return textureHeight; }
    public List<Bone> rootBones() { return rootBones; }
    public List<EmbeddedTexture> embeddedTextures() { return embeddedTextures; }
    public Map<String, AnimationClip> animations() { return animations; }
    public Map<String, DisplayTransform> displayTransforms() { return displayTransforms; }
    public ModelBounds bounds() { return bounds; }

    /**
     * True when this model uses Minecraft Java `[0..16]` coordinates (center `(8, y, 8)`)
     * instead of Bedrock/entity origin-centered `[-8..8]` coordinates.
     */
    public boolean isJavaBlockSpace() {
        return "java_json".equals(format) || bounds.isJavaBlockSpace();
    }

    public ModelBounds boneBounds(String targetBoneName) {
        if (targetBoneName == null || targetBoneName.isBlank()) return ModelBounds.EMPTY;
        Bone found = findBoneByName(rootBones, targetBoneName);
        return found == null ? ModelBounds.EMPTY : computeBounds(List.of(found));
    }

    private static Bone findBoneByName(List<Bone> bones, String target) {
        for (Bone b : bones) {
            if (b.name().equalsIgnoreCase(target)) return b;
            Bone sub = findBoneByName(b.children(), target);
            if (sub != null) return sub;
        }
        return null;
    }

    public static ModelBounds computeBounds(List<Bone> bones) {
        float[] acc = new float[]{
                Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY
        };
        boolean[] any = new boolean[]{false};
        for (Bone b : bones) {
            accumulateBoneBounds(b, acc, any);
        }
        return any[0]
                ? new ModelBounds(acc[0], acc[1], acc[2], acc[3], acc[4], acc[5], false)
                : ModelBounds.EMPTY;
    }

    private static void accumulateBoneBounds(Bone bone, float[] acc, boolean[] any) {
        for (Cube c : bone.cubes()) {
            float inf = c.inflate();
            float x0 = c.origin().x() - inf;
            float y0 = c.origin().y() - inf;
            float z0 = c.origin().z() - inf;
            float x1 = c.origin().x() + c.size().x() + inf;
            float y1 = c.origin().y() + c.size().y() + inf;
            float z1 = c.origin().z() + c.size().z() + inf;
            float[] xs = new float[]{x0, x1};
            float[] ys = new float[]{y0, y1};
            float[] zs = new float[]{z0, z1};
            boolean hasCubeRot = c.rotationDeg().x() != 0f || c.rotationDeg().y() != 0f || c.rotationDeg().z() != 0f;
            boolean hasBoneRot = bone.rotationDeg().x() != 0f || bone.rotationDeg().y() != 0f || bone.rotationDeg().z() != 0f;
            for (float x : xs) {
                for (float y : ys) {
                    for (float z : zs) {
                        float px = x, py = y, pz = z;
                        if (hasCubeRot) {
                            float[] r = rotateAroundPivot(px, py, pz, c.pivot(), c.rotationDeg());
                            px = r[0]; py = r[1]; pz = r[2];
                        }
                        if (hasBoneRot) {
                            float[] r = rotateAroundPivot(px, py, pz, bone.pivot(), bone.rotationDeg());
                            px = r[0]; py = r[1]; pz = r[2];
                        }
                        acc[0] = Math.min(acc[0], px);
                        acc[1] = Math.min(acc[1], py);
                        acc[2] = Math.min(acc[2], pz);
                        acc[3] = Math.max(acc[3], px);
                        acc[4] = Math.max(acc[4], py);
                        acc[5] = Math.max(acc[5], pz);
                        any[0] = true;
                    }
                }
            }
        }
        for (Bone child : bone.children()) {
            accumulateBoneBounds(child, acc, any);
        }
    }

    private static float[] rotateAroundPivot(float x, float y, float z, Vec3f pivot, Vec3f rotDeg) {
        float dx = x - pivot.x();
        float dy = y - pivot.y();
        float dz = z - pivot.z();
        // Match BlockbenchMeshRenderer order: Rz * Ry * Rx (apply X, then Y, then Z)
        if (rotDeg.x() != 0f) {
            double rad = Math.toRadians(rotDeg.x());
            float c = (float) Math.cos(rad), s = (float) Math.sin(rad);
            float ny = dy * c - dz * s;
            float nz = dy * s + dz * c;
            dy = ny; dz = nz;
        }
        if (rotDeg.y() != 0f) {
            double rad = Math.toRadians(rotDeg.y());
            float c = (float) Math.cos(rad), s = (float) Math.sin(rad);
            float nx = dx * c + dz * s;
            float nz = -dx * s + dz * c;
            dx = nx; dz = nz;
        }
        if (rotDeg.z() != 0f) {
            double rad = Math.toRadians(rotDeg.z());
            float c = (float) Math.cos(rad), s = (float) Math.sin(rad);
            float nx = dx * c - dy * s;
            float ny = dx * s + dy * c;
            dx = nx; dy = ny;
        }
        return new float[]{dx + pivot.x(), dy + pivot.y(), dz + pivot.z()};
    }

    public boolean hasAnimations() { return !animations.isEmpty(); }
    public boolean hasBones() { return !rootBones.isEmpty(); }

    public BlockbenchModel withMergedAnimations(Map<String, AnimationClip> extra) {
        if (extra == null || extra.isEmpty()) return this;
        Map<String, AnimationClip> merged = new LinkedHashMap<>(this.animations);
        merged.putAll(extra);
        return new BlockbenchModel(id, format, textureWidth, textureHeight, rootBones, embeddedTextures, merged, displayTransforms);
    }

    public Optional<AnimationClip> findAnimation(String name) {
        if (name == null || name.isBlank() || animations.isEmpty()) return Optional.empty();
        AnimationClip exact = animations.get(name);
        if (exact != null) return Optional.of(exact);
        String lower = name.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, AnimationClip> e : animations.entrySet()) {
            String k = e.getKey().toLowerCase(Locale.ROOT);
            if (k.equals(lower) || k.endsWith("." + lower) || k.endsWith(":" + lower)) {
                return Optional.of(e.getValue());
            }
        }
        return Optional.empty();
    }

    public List<Cube> flattenAllCubes() {
        List<Cube> out = new ArrayList<>();
        for (Bone b : rootBones) collectCubes(b, out);
        return out;
    }

    private static void collectCubes(Bone b, List<Cube> out) {
        out.addAll(b.cubes());
        for (Bone child : b.children()) collectCubes(child, out);
    }

    /**
     * Converts static axis-compatible Blockbench geometry into a standard Minecraft Java Block/Item model JSON
     * (useful for zero-overhead chunk-baked blocks and GUI item icons when no skeletal animation is active).
     */
    public JsonObject toJavaBlockItemJson(String defaultTextureRef) {
        JsonObject root = new JsonObject();
        JsonObject textures = new JsonObject();
        textures.addProperty("0", defaultTextureRef);
        textures.addProperty("particle", defaultTextureRef);
        root.add("textures", textures);

        JsonArray elements = new JsonArray();
        for (Cube c : flattenAllCubes()) {
            JsonObject el = new JsonObject();
            JsonArray from = new JsonArray();
            from.add(clampMc(c.origin().x() - c.inflate()));
            from.add(clampMc(c.origin().y() - c.inflate()));
            from.add(clampMc(c.origin().z() - c.inflate()));
            JsonArray to = new JsonArray();
            to.add(clampMc(c.origin().x() + c.size().x() + c.inflate()));
            to.add(clampMc(c.origin().y() + c.size().y() + c.inflate()));
            to.add(clampMc(c.origin().z() + c.size().z() + c.inflate()));
            el.add("from", from);
            el.add("to", to);

            JsonObject faces = new JsonObject();
            for (String fName : List.of("north", "east", "south", "west", "up", "down")) {
                FaceUv fuv = c.faces().get(fName);
                JsonObject fo = new JsonObject();
                JsonArray uv = new JsonArray();
                if (fuv != null) {
                    uv.add(fuv.u0() * 16f / textureWidth);
                    uv.add(fuv.v0() * 16f / textureHeight);
                    uv.add(fuv.u1() * 16f / textureWidth);
                    uv.add(fuv.v1() * 16f / textureHeight);
                    if (fuv.rotationDeg() != 0) fo.addProperty("rotation", fuv.rotationDeg());
                } else {
                    uv.add(0); uv.add(0); uv.add(16); uv.add(16);
                }
                fo.add("uv", uv);
                fo.addProperty("texture", "#0");
                faces.add(fName, fo);
            }
            el.add("faces", faces);
            elements.add(el);
        }
        root.add("elements", elements);

        if (!displayTransforms.isEmpty()) {
            JsonObject disp = new JsonObject();
            for (Map.Entry<String, DisplayTransform> e : displayTransforms.entrySet()) {
                JsonObject d = new JsonObject();
                d.add("rotation", vecToArr(e.getValue().rotation()));
                d.add("translation", vecToArr(e.getValue().translation()));
                d.add("scale", vecToArr(e.getValue().scale()));
                disp.add(e.getKey(), d);
            }
            root.add("display", disp);
        }
        return root;
    }

    private static float clampMc(float v) {
        return Math.max(-16f, Math.min(32f, v));
    }

    private static JsonArray vecToArr(Vec3f v) {
        JsonArray a = new JsonArray();
        a.add(v.x()); a.add(v.y()); a.add(v.z());
        return a;
    }
}
