package com.luacore.runtime.model;

import com.google.gson.*;
import com.luacore.runtime.dsl.TextureDecoder;

import java.util.*;

/**
 * Zero-dependency native parser for ALL THREE Blockbench 3D formats:
 *  1. `.bbmodel` (Blockbench project file: outliner bones, cubes, UV, display, animations, Molang, effects & Base64 textures!)
 *  2. Bedrock `.geo.json` + `.animation.json` (1.12.0+ `minecraft:geometry` & legacy `geometry.*`)
 *  3. Standard Minecraft Java Block/Item `.json` (`elements`, `faces`, `display`, `groups`)
 */
public final class BlockbenchParser {
    private static final Gson GSON = new GsonBuilder().create();

    private BlockbenchParser() {}

    public static BlockbenchModel parseAuto(String id, String fileNameHint, String jsonText) {
        JsonObject root = GSON.fromJson(stripBom(jsonText), JsonObject.class);
        if (root == null) {
            throw new IllegalArgumentException("Empty or invalid JSON for model: " + id);
        }
        String hint = fileNameHint == null ? "" : fileNameHint.toLowerCase(Locale.ROOT);
        if (hint.endsWith(".bbmodel") || root.has("outliner") || (root.has("meta") && root.get("meta").isJsonObject())) {
            return parseBbmodel(id, root);
        }
        if (hint.endsWith(".geo.json") || root.has("minecraft:geometry") || hasLegacyBedrockGeometry(root)) {
            return parseBedrockGeo(id, root);
        }
        return parseJavaJson(id, root);
    }

    private static boolean hasLegacyBedrockGeometry(JsonObject root) {
        for (String k : root.keySet()) {
            if (k.startsWith("geometry.")) return true;
        }
        return false;
    }

    // =========================================================================
    // 1. Native Blockbench `.bbmodel` Parser
    // =========================================================================

    public static BlockbenchModel parseBbmodel(String id, JsonObject root) {
        int texW = 16, texH = 16;
        if (root.has("resolution") && root.get("resolution").isJsonObject()) {
            JsonObject res = root.getAsJsonObject("resolution");
            texW = optInt(res, "width", 16);
            texH = optInt(res, "height", 16);
        }
        boolean defaultBoxUv = false;
        if (root.has("meta") && root.get("meta").isJsonObject()) {
            defaultBoxUv = optBool(root.getAsJsonObject("meta"), "box_uv", false);
        }

        // 1. Embedded Base64 PNG textures
        List<BlockbenchModel.EmbeddedTexture> embeddedTextures = new ArrayList<>();
        if (root.has("textures") && root.get("textures").isJsonArray()) {
            JsonArray arr = root.getAsJsonArray("textures");
            for (int i = 0; i < arr.size(); i++) {
                if (!arr.get(i).isJsonObject()) continue;
                JsonObject tObj = arr.get(i).getAsJsonObject();
                String src = optString(tObj, "source", "");
                if (!src.isBlank()) {
                    try {
                        byte[] png = TextureDecoder.decodeBase64Png(src);
                        embeddedTextures.add(new BlockbenchModel.EmbeddedTexture(
                                i,
                                optString(tObj, "id", String.valueOf(i)),
                                optString(tObj, "name", "texture_" + i),
                                optInt(tObj, "uv_width", optInt(tObj, "width", texW)),
                                optInt(tObj, "uv_height", optInt(tObj, "height", texH)),
                                png
                        ));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
        }

        // 2. Index elements by UUID
        Map<String, BlockbenchModel.Cube> cubesByUuid = new LinkedHashMap<>();
        if (root.has("elements") && root.get("elements").isJsonArray()) {
            for (JsonElement el : root.getAsJsonArray("elements")) {
                if (!el.isJsonObject()) continue;
                JsonObject o = el.getAsJsonObject();
                String type = optString(o, "type", "cube");
                if (!"cube".equalsIgnoreCase(type)) continue;
                String uuid = optString(o, "uuid", UUID.randomUUID().toString());
                BlockbenchModel.Vec3f from = optVec3(o, "from", BlockbenchModel.Vec3f.ZERO);
                BlockbenchModel.Vec3f to = optVec3(o, "to", from);
                BlockbenchModel.Vec3f size = new BlockbenchModel.Vec3f(
                        Math.abs(to.x() - from.x()),
                        Math.abs(to.y() - from.y()),
                        Math.abs(to.z() - from.z())
                );
                BlockbenchModel.Vec3f origin = new BlockbenchModel.Vec3f(
                        Math.min(from.x(), to.x()),
                        Math.min(from.y(), to.y()),
                        Math.min(from.z(), to.z())
                );
                BlockbenchModel.Vec3f pivot = optVec3(o, "origin", origin);
                BlockbenchModel.Vec3f rot = optVec3(o, "rotation", BlockbenchModel.Vec3f.ZERO);
                float inflate = optFloat(o, "inflate", 0f);
                boolean mirror = optBool(o, "mirror_uv", false);
                boolean boxUv = o.has("box_uv") ? optBool(o, "box_uv", defaultBoxUv) : defaultBoxUv;

                float boxU = 0f, boxV = 0f;
                if (o.has("uv_offset") && o.get("uv_offset").isJsonArray()) {
                    JsonArray uvo = o.getAsJsonArray("uv_offset");
                    if (uvo.size() >= 2) {
                        boxU = uvo.get(0).getAsFloat();
                        boxV = uvo.get(1).getAsFloat();
                    }
                }

                Map<String, BlockbenchModel.FaceUv> faces = new LinkedHashMap<>();
                int texIdx = 0;
                if (o.has("faces") && o.get("faces").isJsonObject()) {
                    JsonObject fObj = o.getAsJsonObject("faces");
                    for (Map.Entry<String, JsonElement> fe : fObj.entrySet()) {
                        if (!fe.getValue().isJsonObject()) continue;
                        JsonObject fo = fe.getValue().getAsJsonObject();
                        if (fo.has("texture") && fo.get("texture").isJsonNull()) continue;
                        int fTex = fo.has("texture") && fo.get("texture").isJsonPrimitive() ? fo.get("texture").getAsInt() : 0;
                        texIdx = fTex;
                        float u0 = 0, v0 = 0, u1 = texW, v1 = texH;
                        if (fo.has("uv") && fo.get("uv").isJsonArray()) {
                            JsonArray uvArr = fo.getAsJsonArray("uv");
                            if (uvArr.size() >= 4) {
                                u0 = uvArr.get(0).getAsFloat();
                                v0 = uvArr.get(1).getAsFloat();
                                u1 = uvArr.get(2).getAsFloat();
                                v1 = uvArr.get(3).getAsFloat();
                            }
                        }
                        faces.put(fe.getKey().toLowerCase(Locale.ROOT),
                                new BlockbenchModel.FaceUv(u0, v0, u1, v1, optInt(fo, "rotation", 0), fTex));
                    }
                }

                boolean usePerFace = !boxUv && !faces.isEmpty();
                cubesByUuid.put(uuid, new BlockbenchModel.Cube(
                        optString(o, "name", "cube"),
                        origin, size, pivot, rot, inflate, mirror,
                        usePerFace, boxU, boxV, faces, texIdx
                ));
            }
        }

        // 3. Parse outliner bone hierarchy
        List<BlockbenchModel.Bone> rootBones = new ArrayList<>();
        List<BlockbenchModel.Cube> looseRootCubes = new ArrayList<>();
        Set<String> placedUuids = new HashSet<>();

        if (root.has("outliner") && root.get("outliner").isJsonArray()) {
            for (JsonElement item : root.getAsJsonArray("outliner")) {
                if (item.isJsonPrimitive() && item.getAsJsonPrimitive().isString()) {
                    String u = item.getAsString();
                    BlockbenchModel.Cube c = cubesByUuid.get(u);
                    if (c != null) {
                        looseRootCubes.add(c);
                        placedUuids.add(u);
                    }
                } else if (item.isJsonObject()) {
                    rootBones.add(parseBbGroup(item.getAsJsonObject(), null, cubesByUuid, placedUuids));
                }
            }
        }
        // Any unreferenced cubes still get included cleanly
        for (Map.Entry<String, BlockbenchModel.Cube> e : cubesByUuid.entrySet()) {
            if (!placedUuids.contains(e.getKey())) {
                looseRootCubes.add(e.getValue());
            }
        }
        if (!looseRootCubes.isEmpty()) {
            rootBones.add(0, new BlockbenchModel.Bone(
                    "root", null, BlockbenchModel.Vec3f.ZERO, BlockbenchModel.Vec3f.ZERO,
                    false, 0f, looseRootCubes, List.of()
            ));
        }

        // 4. Parse animations
        Map<String, BlockbenchModel.AnimationClip> animations = new LinkedHashMap<>();
        if (root.has("animations") && root.get("animations").isJsonArray()) {
            for (JsonElement ae : root.getAsJsonArray("animations")) {
                if (!ae.isJsonObject()) continue;
                BlockbenchModel.AnimationClip clip = parseBbAnimation(ae.getAsJsonObject());
                animations.put(clip.name(), clip);
            }
        }

        // 5. Parse display transforms
        Map<String, BlockbenchModel.DisplayTransform> display = parseDisplayTransforms(root);

        return new BlockbenchModel(id, "bbmodel", texW, texH, rootBones, embeddedTextures, animations, display);
    }

    private static BlockbenchModel.Bone parseBbGroup(
            JsonObject grp,
            String parentName,
            Map<String, BlockbenchModel.Cube> cubesByUuid,
            Set<String> placedUuids
    ) {
        String name = optString(grp, "name", "bone");
        BlockbenchModel.Vec3f pivot = optVec3(grp, "origin", BlockbenchModel.Vec3f.ZERO);
        BlockbenchModel.Vec3f rot = optVec3(grp, "rotation", BlockbenchModel.Vec3f.ZERO);
        boolean mirror = optBool(grp, "mirror_uv", false);
        List<BlockbenchModel.Cube> cubes = new ArrayList<>();
        List<BlockbenchModel.Bone> children = new ArrayList<>();

        if (grp.has("children") && grp.get("children").isJsonArray()) {
            for (JsonElement ch : grp.getAsJsonArray("children")) {
                if (ch.isJsonPrimitive() && ch.getAsJsonPrimitive().isString()) {
                    String u = ch.getAsString();
                    BlockbenchModel.Cube c = cubesByUuid.get(u);
                    if (c != null) {
                        cubes.add(c);
                        placedUuids.add(u);
                    }
                } else if (ch.isJsonObject()) {
                    children.add(parseBbGroup(ch.getAsJsonObject(), name, cubesByUuid, placedUuids));
                }
            }
        }
        return new BlockbenchModel.Bone(name, parentName, pivot, rot, mirror, 0f, cubes, children);
    }

    private static BlockbenchModel.AnimationClip parseBbAnimation(JsonObject anim) {
        String name = optString(anim, "name", "idle");
        float length = Math.max(0.01f, optFloat(anim, "length", 1.0f));
        String loopRaw = optString(anim, "loop", "once").toLowerCase(Locale.ROOT);
        BlockbenchModel.LoopMode loopMode = switch (loopRaw) {
            case "loop", "true" -> BlockbenchModel.LoopMode.LOOP;
            case "hold", "hold_on_last_frame" -> BlockbenchModel.LoopMode.HOLD_ON_LAST_FRAME;
            default -> BlockbenchModel.LoopMode.ONCE;
        };

        Map<String, BlockbenchModel.BoneTrack> tracks = new LinkedHashMap<>();
        List<BlockbenchModel.TimelineEvent> events = new ArrayList<>();

        if (anim.has("animators") && anim.get("animators").isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : anim.getAsJsonObject("animators").entrySet()) {
                if (!entry.getValue().isJsonObject()) continue;
                JsonObject animator = entry.getValue().getAsJsonObject();
                String animType = optString(animator, "type", "bone");
                String boneName = optString(animator, "name", entry.getKey());
                JsonArray kfs = animator.has("keyframes") && animator.get("keyframes").isJsonArray()
                        ? animator.getAsJsonArray("keyframes") : null;
                if (kfs == null) continue;

                if ("effect".equalsIgnoreCase(animType)) {
                    for (JsonElement ke : kfs) {
                        if (!ke.isJsonObject()) continue;
                        JsonObject ko = ke.getAsJsonObject();
                        float time = optFloat(ko, "time", 0f);
                        String ch = optString(ko, "channel", "timeline").toLowerCase(Locale.ROOT);
                        if (ko.has("data_points") && ko.get("data_points").isJsonArray()) {
                            for (JsonElement dpe : ko.getAsJsonArray("data_points")) {
                                if (!dpe.isJsonObject()) continue;
                                JsonObject dp = dpe.getAsJsonObject();
                                if ("sound".equals(ch)) {
                                    String eff = optString(dp, "effect", "");
                                    if (!eff.isBlank()) events.add(new BlockbenchModel.TimelineEvent(time, "sound", eff, ""));
                                } else if ("particle".equals(ch)) {
                                    String eff = optString(dp, "effect", "");
                                    String loc = optString(dp, "locator", "");
                                    if (!eff.isBlank()) events.add(new BlockbenchModel.TimelineEvent(time, "particle", eff, loc));
                                } else {
                                    String script = optString(dp, "script", optString(dp, "effect", ""));
                                    if (!script.isBlank()) events.add(new BlockbenchModel.TimelineEvent(time, "script", script, ""));
                                }
                            }
                        }
                    }
                    continue;
                }

                List<BlockbenchModel.Keyframe> posKfs = new ArrayList<>();
                List<BlockbenchModel.Keyframe> rotKfs = new ArrayList<>();
                List<BlockbenchModel.Keyframe> scaleKfs = new ArrayList<>();
                for (JsonElement ke : kfs) {
                    if (!ke.isJsonObject()) continue;
                    JsonObject ko = ke.getAsJsonObject();
                    float time = optFloat(ko, "time", 0f);
                    String ch = optString(ko, "channel", "rotation").toLowerCase(Locale.ROOT);
                    String interp = optString(ko, "interpolation", "linear");
                    JsonArray dps = ko.has("data_points") && ko.get("data_points").isJsonArray()
                            ? ko.getAsJsonArray("data_points") : null;
                    if (dps == null || dps.isEmpty()) continue;

                    BlockbenchModel.ExprVec3 pre = parseBbDataPoint(dps.get(0), "scale".equals(ch) ? 1f : 0f);
                    BlockbenchModel.ExprVec3 post = dps.size() > 1
                            ? parseBbDataPoint(dps.get(1), "scale".equals(ch) ? 1f : 0f)
                            : pre;
                    BlockbenchModel.Keyframe kf = new BlockbenchModel.Keyframe(time, pre, post, interp);
                    switch (ch) {
                        case "position" -> posKfs.add(kf);
                        case "scale" -> scaleKfs.add(kf);
                        default -> rotKfs.add(kf);
                    }
                }
                posKfs.sort(Comparator.comparingDouble(BlockbenchModel.Keyframe::timeSec));
                rotKfs.sort(Comparator.comparingDouble(BlockbenchModel.Keyframe::timeSec));
                scaleKfs.sort(Comparator.comparingDouble(BlockbenchModel.Keyframe::timeSec));
                tracks.put(boneName, new BlockbenchModel.BoneTrack(boneName, posKfs, rotKfs, scaleKfs));
            }
        }
        events.sort(Comparator.comparingDouble(BlockbenchModel.TimelineEvent::timeSec));
        return new BlockbenchModel.AnimationClip(name, length, loopMode, tracks, events);
    }

    private static BlockbenchModel.ExprVec3 parseBbDataPoint(JsonElement el, float def) {
        if (el == null || !el.isJsonObject()) {
            return BlockbenchModel.ExprVec3.constant(def, def, def);
        }
        JsonObject o = el.getAsJsonObject();
        return new BlockbenchModel.ExprVec3(
                optExpr(o, "x", def),
                optExpr(o, "y", def),
                optExpr(o, "z", def)
        );
    }

    // =========================================================================
    // 2. Bedrock `.geo.json` + `.animation.json` Parsers
    // =========================================================================

    public static BlockbenchModel parseBedrockGeo(String id, JsonObject root) {
        JsonObject geo = null;
        if (root.has("minecraft:geometry") && root.get("minecraft:geometry").isJsonArray()) {
            JsonArray arr = root.getAsJsonArray("minecraft:geometry");
            if (!arr.isEmpty() && arr.get(0).isJsonObject()) {
                geo = arr.get(0).getAsJsonObject();
            }
        } else {
            for (Map.Entry<String, JsonElement> e : root.entrySet()) {
                if (e.getKey().startsWith("geometry.") && e.getValue().isJsonObject()) {
                    geo = e.getValue().getAsJsonObject();
                    break;
                }
            }
        }
        if (geo == null) {
            return new BlockbenchModel(id, "bedrock_geo", 64, 64, List.of(), List.of(), Map.of(), Map.of());
        }

        int texW = 64, texH = 64;
        if (geo.has("description") && geo.get("description").isJsonObject()) {
            JsonObject desc = geo.getAsJsonObject("description");
            texW = optInt(desc, "texture_width", 64);
            texH = optInt(desc, "texture_height", 64);
        } else {
            texW = optInt(geo, "texturewidth", 64);
            texH = optInt(geo, "textureheight", 64);
        }

        record RawBone(String name, String parent, BlockbenchModel.Vec3f pivot, BlockbenchModel.Vec3f rot,
                       boolean mirror, float inflate, List<BlockbenchModel.Cube> cubes) {}
        Map<String, RawBone> rawMap = new LinkedHashMap<>();
        if (geo.has("bones") && geo.get("bones").isJsonArray()) {
            for (JsonElement be : geo.getAsJsonArray("bones")) {
                if (!be.isJsonObject()) continue;
                JsonObject bo = be.getAsJsonObject();
                String bName = optString(bo, "name", "bone");
                String parent = optString(bo, "parent", null);
                BlockbenchModel.Vec3f pivot = optVec3(bo, "pivot", BlockbenchModel.Vec3f.ZERO);
                BlockbenchModel.Vec3f rot = optVec3(bo, "rotation", BlockbenchModel.Vec3f.ZERO);
                boolean mirror = optBool(bo, "mirror", false);
                float inflate = optFloat(bo, "inflate", 0f);
                List<BlockbenchModel.Cube> cubes = new ArrayList<>();
                if (bo.has("cubes") && bo.get("cubes").isJsonArray()) {
                    int idx = 0;
                    for (JsonElement ce : bo.getAsJsonArray("cubes")) {
                        if (!ce.isJsonObject()) continue;
                        JsonObject co = ce.getAsJsonObject();
                        BlockbenchModel.Vec3f origin = optVec3(co, "origin", BlockbenchModel.Vec3f.ZERO);
                        BlockbenchModel.Vec3f size = optVec3(co, "size", BlockbenchModel.Vec3f.ZERO);
                        BlockbenchModel.Vec3f cPivot = optVec3(co, "pivot", pivot);
                        BlockbenchModel.Vec3f cRot = optVec3(co, "rotation", BlockbenchModel.Vec3f.ZERO);
                        float cInflate = optFloat(co, "inflate", inflate);
                        boolean cMirror = co.has("mirror") ? optBool(co, "mirror", mirror) : mirror;

                        boolean perFace = false;
                        float boxU = 0f, boxV = 0f;
                        Map<String, BlockbenchModel.FaceUv> faces = new LinkedHashMap<>();
                        if (co.has("uv")) {
                            JsonElement uvEl = co.get("uv");
                            if (uvEl.isJsonArray() && uvEl.getAsJsonArray().size() >= 2) {
                                boxU = uvEl.getAsJsonArray().get(0).getAsFloat();
                                boxV = uvEl.getAsJsonArray().get(1).getAsFloat();
                            } else if (uvEl.isJsonObject()) {
                                perFace = true;
                                for (Map.Entry<String, JsonElement> fe : uvEl.getAsJsonObject().entrySet()) {
                                    if (!fe.getValue().isJsonObject()) continue;
                                    JsonObject fo = fe.getValue().getAsJsonObject();
                                    float u = 0, v = 0, uw = 16, vh = 16;
                                    if (fo.has("uv") && fo.get("uv").isJsonArray()) {
                                        JsonArray a = fo.getAsJsonArray("uv");
                                        if (a.size() >= 2) { u = a.get(0).getAsFloat(); v = a.get(1).getAsFloat(); }
                                    }
                                    if (fo.has("uv_size") && fo.get("uv_size").isJsonArray()) {
                                        JsonArray a = fo.getAsJsonArray("uv_size");
                                        if (a.size() >= 2) { uw = a.get(0).getAsFloat(); vh = a.get(1).getAsFloat(); }
                                    }
                                    faces.put(fe.getKey().toLowerCase(Locale.ROOT),
                                            new BlockbenchModel.FaceUv(u, v, u + uw, v + vh, optInt(fo, "uv_rotation", 0), 0));
                                }
                            }
                        }
                        cubes.add(new BlockbenchModel.Cube(
                                bName + "_cube_" + idx++, origin, size, cPivot, cRot,
                                cInflate, cMirror, perFace, boxU, boxV, faces, 0
                        ));
                    }
                }
                rawMap.put(bName, new RawBone(bName, parent, pivot, rot, mirror, inflate, cubes));
            }
        }

        // Reconstruct tree
        Map<String, List<String>> childrenByParent = new LinkedHashMap<>();
        List<String> rootNames = new ArrayList<>();
        for (RawBone rb : rawMap.values()) {
            if (rb.parent() == null || !rawMap.containsKey(rb.parent())) {
                rootNames.add(rb.name());
            } else {
                childrenByParent.computeIfAbsent(rb.parent(), k -> new ArrayList<>()).add(rb.name());
            }
        }

        List<BlockbenchModel.Bone> roots = new ArrayList<>();
        for (String rn : rootNames) {
            roots.add(buildBedrockBoneTree(rn, rawMap, childrenByParent, new HashSet<>()));
        }
        return new BlockbenchModel(id, "bedrock_geo", texW, texH, roots, List.of(), Map.of(), Map.of());
    }

    private static <T> BlockbenchModel.Bone buildBedrockBoneTree(
            String name,
            Map<String, ?> rawMap,
            Map<String, List<String>> childrenByParent,
            Set<String> visited
    ) {
        visited.add(name);
        Object raw = rawMap.get(name);
        // Reflectively/cleanly cast via record components isn't needed if we keep helper inline; use helper class below
        try {
            var cls = raw.getClass();
            String parent = (String) cls.getMethod("parent").invoke(raw);
            BlockbenchModel.Vec3f pivot = (BlockbenchModel.Vec3f) cls.getMethod("pivot").invoke(raw);
            BlockbenchModel.Vec3f rot = (BlockbenchModel.Vec3f) cls.getMethod("rot").invoke(raw);
            boolean mirror = (Boolean) cls.getMethod("mirror").invoke(raw);
            float inflate = (Float) cls.getMethod("inflate").invoke(raw);
            @SuppressWarnings("unchecked")
            List<BlockbenchModel.Cube> cubes = (List<BlockbenchModel.Cube>) cls.getMethod("cubes").invoke(raw);

            List<BlockbenchModel.Bone> children = new ArrayList<>();
            for (String ch : childrenByParent.getOrDefault(name, List.of())) {
                if (!visited.contains(ch)) {
                    children.add(buildBedrockBoneTree(ch, rawMap, childrenByParent, visited));
                }
            }
            return new BlockbenchModel.Bone(name, parent, pivot, rot, mirror, inflate, cubes, children);
        } catch (Exception e) {
            return new BlockbenchModel.Bone(name, null, BlockbenchModel.Vec3f.ZERO, BlockbenchModel.Vec3f.ZERO,
                    false, 0f, List.of(), List.of());
        }
    }

    public static Map<String, BlockbenchModel.AnimationClip> parseBedrockAnimations(String jsonText) {
        JsonObject root = GSON.fromJson(stripBom(jsonText), JsonObject.class);
        if (root == null) return Map.of();
        return parseBedrockAnimations(root);
    }

    private static String stripBom(String text) {
        if (text != null && !text.isEmpty() && text.charAt(0) == '\uFEFF') {
            return text.substring(1);
        }
        return text;
    }

    public static Map<String, BlockbenchModel.AnimationClip> parseBedrockAnimations(JsonObject root) {
        Map<String, BlockbenchModel.AnimationClip> out = new LinkedHashMap<>();
        JsonObject anims = root.has("animations") && root.get("animations").isJsonObject()
                ? root.getAsJsonObject("animations") : root;
        for (Map.Entry<String, JsonElement> entry : anims.entrySet()) {
            if (!entry.getValue().isJsonObject()) continue;
            String name = entry.getKey();
            JsonObject ao = entry.getValue().getAsJsonObject();
            float length = optFloat(ao, "animation_length", 0f);
            BlockbenchModel.LoopMode loopMode = BlockbenchModel.LoopMode.ONCE;
            if (ao.has("loop")) {
                JsonElement le = ao.get("loop");
                if (le.isJsonPrimitive()) {
                    if (le.getAsJsonPrimitive().isBoolean() && le.getAsBoolean()) {
                        loopMode = BlockbenchModel.LoopMode.LOOP;
                    } else if (le.getAsJsonPrimitive().isString()) {
                        String s = le.getAsString().toLowerCase(Locale.ROOT);
                        if ("hold_on_last_frame".equals(s) || "hold".equals(s)) {
                            loopMode = BlockbenchModel.LoopMode.HOLD_ON_LAST_FRAME;
                        } else if ("true".equals(s) || "loop".equals(s)) {
                            loopMode = BlockbenchModel.LoopMode.LOOP;
                        }
                    }
                }
            }

            float maxKfTime = length;
            Map<String, BlockbenchModel.BoneTrack> tracks = new LinkedHashMap<>();
            if (ao.has("bones") && ao.get("bones").isJsonObject()) {
                for (Map.Entry<String, JsonElement> be : ao.getAsJsonObject("bones").entrySet()) {
                    if (!be.getValue().isJsonObject()) continue;
                    JsonObject bo = be.getValue().getAsJsonObject();
                    List<BlockbenchModel.Keyframe> pos = parseBedrockChannel(bo.get("position"), 0f);
                    List<BlockbenchModel.Keyframe> rot = parseBedrockChannel(bo.get("rotation"), 0f);
                    List<BlockbenchModel.Keyframe> scl = parseBedrockChannel(bo.get("scale"), 1f);
                    for (var kf : pos) maxKfTime = Math.max(maxKfTime, kf.timeSec());
                    for (var kf : rot) maxKfTime = Math.max(maxKfTime, kf.timeSec());
                    for (var kf : scl) maxKfTime = Math.max(maxKfTime, kf.timeSec());
                    tracks.put(be.getKey(), new BlockbenchModel.BoneTrack(be.getKey(), pos, rot, scl));
                }
            }

            List<BlockbenchModel.TimelineEvent> events = new ArrayList<>();
            parseBedrockEffects(ao.get("sound_effects"), "sound", events);
            parseBedrockEffects(ao.get("particle_effects"), "particle", events);
            parseBedrockEffects(ao.get("timeline"), "script", events);
            events.sort(Comparator.comparingDouble(BlockbenchModel.TimelineEvent::timeSec));

            float finalLen = Math.max(0.01f, length > 0f ? length : (maxKfTime > 0f ? maxKfTime : 1.0f));
            out.put(name, new BlockbenchModel.AnimationClip(name, finalLen, loopMode, tracks, events));
        }
        return out;
    }

    private static List<BlockbenchModel.Keyframe> parseBedrockChannel(JsonElement el, float def) {
        if (el == null || el.isJsonNull()) return List.of();
        if (el.isJsonArray() || el.isJsonPrimitive()) {
            BlockbenchModel.ExprVec3 vec = parseExprVec3(el, def);
            return List.of(new BlockbenchModel.Keyframe(0f, vec, vec, "linear"));
        }
        if (el.isJsonObject()) {
            JsonObject obj = el.getAsJsonObject();
            if (obj.has("vector") || obj.has("post") || obj.has("pre")) {
                BlockbenchModel.Keyframe kf = parseSingleBedrockKeyframe(0f, obj, def);
                return List.of(kf);
            }
            List<BlockbenchModel.Keyframe> list = new ArrayList<>();
            for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
                float time;
                try {
                    time = Float.parseFloat(e.getKey());
                } catch (NumberFormatException ex) {
                    continue;
                }
                JsonElement val = e.getValue();
                if (val.isJsonObject()) {
                    list.add(parseSingleBedrockKeyframe(time, val.getAsJsonObject(), def));
                } else {
                    BlockbenchModel.ExprVec3 v = parseExprVec3(val, def);
                    list.add(new BlockbenchModel.Keyframe(time, v, v, "linear"));
                }
            }
            list.sort(Comparator.comparingDouble(BlockbenchModel.Keyframe::timeSec));
            return list;
        }
        return List.of();
    }

    private static BlockbenchModel.Keyframe parseSingleBedrockKeyframe(float time, JsonObject obj, float def) {
        String lerp = optString(obj, "lerp_mode", "linear");
        if (obj.has("vector")) {
            BlockbenchModel.ExprVec3 v = parseExprVec3(obj.get("vector"), def);
            return new BlockbenchModel.Keyframe(time, v, v, lerp);
        }
        BlockbenchModel.ExprVec3 post = obj.has("post") ? parseExprVec3(obj.get("post"), def)
                : BlockbenchModel.ExprVec3.constant(def, def, def);
        BlockbenchModel.ExprVec3 pre = obj.has("pre") ? parseExprVec3(obj.get("pre"), def) : post;
        return new BlockbenchModel.Keyframe(time, pre, post, lerp);
    }

    private static void parseBedrockEffects(JsonElement el, String kind, List<BlockbenchModel.TimelineEvent> sink) {
        if (el == null || !el.isJsonObject()) return;
        for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
            float time;
            try { time = Float.parseFloat(e.getKey()); } catch (NumberFormatException ex) { continue; }
            collectEffectValues(time, kind, e.getValue(), sink);
        }
    }

    private static void collectEffectValues(float time, String kind, JsonElement val, List<BlockbenchModel.TimelineEvent> sink) {
        if (val == null || val.isJsonNull()) return;
        if (val.isJsonPrimitive()) {
            sink.add(new BlockbenchModel.TimelineEvent(time, kind, val.getAsString(), ""));
        } else if (val.isJsonArray()) {
            for (JsonElement child : val.getAsJsonArray()) collectEffectValues(time, kind, child, sink);
        } else if (val.isJsonObject()) {
            JsonObject o = val.getAsJsonObject();
            String eff = optString(o, "effect", optString(o, "script", ""));
            String loc = optString(o, "locator", "");
            if (!eff.isBlank()) sink.add(new BlockbenchModel.TimelineEvent(time, kind, eff, loc));
        }
    }

    // =========================================================================
    // 3. Minecraft Java Block/Item `.json` Parser
    // =========================================================================

    public static BlockbenchModel parseJavaJson(String id, JsonObject root) {
        int texW = 16, texH = 16;
        if (root.has("texture_size") && root.get("texture_size").isJsonArray()) {
            JsonArray ts = root.getAsJsonArray("texture_size");
            if (ts.size() >= 2) {
                texW = Math.max(1, ts.get(0).getAsInt());
                texH = Math.max(1, ts.get(1).getAsInt());
            }
        }
        List<BlockbenchModel.Cube> cubes = new ArrayList<>();
        if (root.has("elements") && root.get("elements").isJsonArray()) {
            int idx = 0;
            for (JsonElement el : root.getAsJsonArray("elements")) {
                if (!el.isJsonObject()) continue;
                JsonObject o = el.getAsJsonObject();
                BlockbenchModel.Vec3f from = optVec3(o, "from", BlockbenchModel.Vec3f.ZERO);
                BlockbenchModel.Vec3f to = optVec3(o, "to", from);
                BlockbenchModel.Vec3f origin = new BlockbenchModel.Vec3f(
                        Math.min(from.x(), to.x()), Math.min(from.y(), to.y()), Math.min(from.z(), to.z()));
                BlockbenchModel.Vec3f size = new BlockbenchModel.Vec3f(
                        Math.abs(to.x() - from.x()), Math.abs(to.y() - from.y()), Math.abs(to.z() - from.z()));

                BlockbenchModel.Vec3f pivot = origin;
                BlockbenchModel.Vec3f rot = BlockbenchModel.Vec3f.ZERO;
                if (o.has("rotation") && o.get("rotation").isJsonObject()) {
                    JsonObject ro = o.getAsJsonObject("rotation");
                    pivot = optVec3(ro, "origin", origin);
                    float angle = optFloat(ro, "angle", 0f);
                    String axis = optString(ro, "axis", "y").toLowerCase(Locale.ROOT);
                    rot = switch (axis) {
                        case "x" -> new BlockbenchModel.Vec3f(angle, 0f, 0f);
                        case "z" -> new BlockbenchModel.Vec3f(0f, 0f, angle);
                        default -> new BlockbenchModel.Vec3f(0f, angle, 0f);
                    };
                }

                Map<String, BlockbenchModel.FaceUv> faces = new LinkedHashMap<>();
                if (o.has("faces") && o.get("faces").isJsonObject()) {
                    for (Map.Entry<String, JsonElement> fe : o.getAsJsonObject("faces").entrySet()) {
                        if (!fe.getValue().isJsonObject()) continue;
                        JsonObject fo = fe.getValue().getAsJsonObject();
                        float u0 = 0, v0 = 0, u1 = 16, v1 = 16;
                        if (fo.has("uv") && fo.get("uv").isJsonArray()) {
                            JsonArray a = fo.getAsJsonArray("uv");
                            if (a.size() >= 4) {
                                u0 = a.get(0).getAsFloat() * texW / 16f;
                                v0 = a.get(1).getAsFloat() * texH / 16f;
                                u1 = a.get(2).getAsFloat() * texW / 16f;
                                v1 = a.get(3).getAsFloat() * texH / 16f;
                            }
                        }
                        faces.put(fe.getKey().toLowerCase(Locale.ROOT),
                                new BlockbenchModel.FaceUv(u0, v0, u1, v1, optInt(fo, "rotation", 0), 0));
                    }
                }
                cubes.add(new BlockbenchModel.Cube(
                        optString(o, "name", "element_" + idx++),
                        origin, size, pivot, rot, 0f, false, true, 0f, 0f, faces, 0
                ));
            }
        }
        List<BlockbenchModel.Bone> roots = cubes.isEmpty() ? List.of() : List.of(
                new BlockbenchModel.Bone("root", null, BlockbenchModel.Vec3f.ZERO, BlockbenchModel.Vec3f.ZERO,
                        false, 0f, cubes, List.of())
        );
        return new BlockbenchModel(id, "java_json", texW, texH, roots, List.of(), Map.of(), parseDisplayTransforms(root));
    }

    private static Map<String, BlockbenchModel.DisplayTransform> parseDisplayTransforms(JsonObject root) {
        if (!root.has("display") || !root.get("display").isJsonObject()) return Map.of();
        Map<String, BlockbenchModel.DisplayTransform> out = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("display").entrySet()) {
            if (!e.getValue().isJsonObject()) continue;
            JsonObject o = e.getValue().getAsJsonObject();
            out.put(e.getKey(), new BlockbenchModel.DisplayTransform(
                    optVec3(o, "rotation", BlockbenchModel.Vec3f.ZERO),
                    optVec3(o, "translation", BlockbenchModel.Vec3f.ZERO),
                    optVec3(o, "scale", BlockbenchModel.Vec3f.ONE)
            ));
        }
        return out;
    }

    private static BlockbenchModel.ExprVec3 parseExprVec3(JsonElement el, float def) {
        if (el == null || el.isJsonNull()) return BlockbenchModel.ExprVec3.constant(def, def, def);
        if (el.isJsonPrimitive()) {
            String s = el.getAsString();
            return new BlockbenchModel.ExprVec3(s, s, s);
        }
        if (el.isJsonArray()) {
            JsonArray a = el.getAsJsonArray();
            String x = a.size() > 0 ? a.get(0).getAsString() : Float.toString(def);
            String y = a.size() > 1 ? a.get(1).getAsString() : Float.toString(def);
            String z = a.size() > 2 ? a.get(2).getAsString() : Float.toString(def);
            return new BlockbenchModel.ExprVec3(x, y, z);
        }
        return BlockbenchModel.ExprVec3.constant(def, def, def);
    }

    private static BlockbenchModel.Vec3f optVec3(JsonObject o, String key, BlockbenchModel.Vec3f def) {
        if (!o.has(key) || !o.get(key).isJsonArray()) return def;
        JsonArray a = o.getAsJsonArray(key);
        if (a.size() < 3) return def;
        return new BlockbenchModel.Vec3f(a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat());
    }

    private static String optExpr(JsonObject o, String key, float def) {
        if (!o.has(key) || o.get(key).isJsonNull()) return Float.toString(def);
        String s = o.get(key).getAsString().trim();
        return s.isEmpty() ? Float.toString(def) : s;
    }

    private static String optString(JsonObject o, String key, String def) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : def;
    }

    private static int optInt(JsonObject o, String key, int def) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsInt() : def;
    }

    private static float optFloat(JsonObject o, String key, float def) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsFloat() : def;
    }

    private static boolean optBool(JsonObject o, String key, boolean def) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsBoolean() : def;
    }
}
