package com.luacore.mc.client.model;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.pack.VirtualPackManager;
import com.luacore.runtime.model.BlockbenchModel;
import com.luacore.runtime.model.BlockbenchParser;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side manager for Blockbench 3D models (`.bbmodel`, `.geo.json`, `.animation.json`, Java `.json`),
 * handling auto-resolution, embedded Base64 texture upload to GPU (`DynamicTexture`), and instant hot-reload clearing.
 */
public final class BlockbenchModelManager {
    public record LoadedModel(
            BlockbenchModel model,
            List<ResourceLocation> resolvedTextures,
            @Nullable ResourceLocation emissiveTexture
    ) {}

    private static final Map<String, Optional<LoadedModel>> MODEL_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, ResourceLocation> REGISTERED_EMBEDDED_TEXTURES = new ConcurrentHashMap<>();
    private static final ResourceLocation FALLBACK_WHITE_TEX = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    private BlockbenchModelManager() {}

    public static void clearCache() {
        MODEL_CACHE.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && !REGISTERED_EMBEDDED_TEXTURES.isEmpty()) {
            List<ResourceLocation> toRelease = new ArrayList<>(REGISTERED_EMBEDDED_TEXTURES.values());
            REGISTERED_EMBEDDED_TEXTURES.clear();
            mc.execute(() -> {
                for (ResourceLocation rl : toRelease) {
                    try {
                        mc.getTextureManager().release(rl);
                    } catch (Exception ignored) {
                    }
                }
            });
        } else {
            REGISTERED_EMBEDDED_TEXTURES.clear();
        }
    }

    public static Optional<LoadedModel> getOrLoad(
            String cacheKey,
            @Nullable String modelRef,
            @Nullable String animationsRef,
            @Nullable String textureRef,
            @Nullable String emissiveTextureRef,
            @Nullable String inlineBbmodelOrBase64
    ) {
        return getOrLoad(cacheKey, modelRef, animationsRef, textureRef, emissiveTextureRef, inlineBbmodelOrBase64, false);
    }

    public static Optional<LoadedModel> getOrLoad(
            String cacheKey,
            @Nullable String modelRef,
            @Nullable String animationsRef,
            @Nullable String textureRef,
            @Nullable String emissiveTextureRef,
            @Nullable String inlineBbmodelOrBase64,
            boolean preferEmbeddedTextures
    ) {
        String key = cacheKey + "|" + Objects.toString(modelRef, "") + "|" + Objects.toString(animationsRef, "")
                + "|" + Objects.toString(textureRef, "") + "|" + Objects.toString(emissiveTextureRef, "")
                + "|" + preferEmbeddedTextures;
        return MODEL_CACHE.computeIfAbsent(key, k ->
                loadInternal(cacheKey, modelRef, animationsRef, textureRef, emissiveTextureRef, inlineBbmodelOrBase64, preferEmbeddedTextures));
    }

    private static Optional<LoadedModel> loadInternal(
            String id,
            @Nullable String modelRef,
            @Nullable String animationsRef,
            @Nullable String textureRef,
            @Nullable String emissiveTextureRef,
            @Nullable String inlineBbmodelOrBase64,
            boolean preferEmbeddedTextures
    ) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return Optional.empty();
        VirtualPackManager vp = mod.virtualPacks();

        BlockbenchModel parsed = null;

        // 1. Inline JSON or Base64 `.bbmodel` directly from Lua script!
        if (inlineBbmodelOrBase64 != null && !inlineBbmodelOrBase64.isBlank()) {
            try {
                String trimmed = inlineBbmodelOrBase64.trim();
                String json = trimmed.startsWith("{")
                        ? trimmed
                        : new String(Base64.getDecoder().decode(trimmed.replaceAll("\\s+", "")), StandardCharsets.UTF_8);
                parsed = BlockbenchParser.parseAuto(id, id + ".bbmodel", json);
            } catch (Exception e) {
                LuaCoreConstants.LOG.warn("Failed parsing inline 3D model for '{}': {}", id, e.getMessage());
            }
        }

        // 2. Auto-discover in VirtualPackManager (remote server sync > disk luacore/assets > generated)
        if (parsed == null && modelRef != null && !modelRef.isBlank()) {
            for (String candidate : buildModelCandidates(modelRef)) {
                Optional<byte[]> bytes = vp.readClientAsset(candidate);
                if (bytes.isPresent()) {
                    try {
                        String text = new String(bytes.get(), StandardCharsets.UTF_8);
                        parsed = BlockbenchParser.parseAuto(id, candidate, text);
                        break;
                    } catch (Exception e) {
                        LuaCoreConstants.LOG.warn("Failed parsing 3D model '{}' from '{}': {}", id, candidate, e.getMessage());
                    }
                }
            }
        }

        if (parsed == null || !parsed.hasBones()) {
            return Optional.empty();
        }

        // 3. Optional external Bedrock `.animation.json` merge
        List<String> animCandidates = buildAnimationCandidates(animationsRef, modelRef);
        for (String animCand : animCandidates) {
            Optional<byte[]> animBytes = vp.readClientAsset(animCand);
            if (animBytes.isPresent()) {
                try {
                    String animText = new String(animBytes.get(), StandardCharsets.UTF_8);
                    parsed = parsed.withMergedAnimations(BlockbenchParser.parseBedrockAnimations(animText));
                    break;
                } catch (Exception e) {
                    LuaCoreConstants.LOG.warn("Failed parsing animations '{}' for '{}': {}", animCand, id, e.getMessage());
                }
            }
        }

        // 4. Resolve textures:
        //    - When `preferEmbeddedTextures` is true (3D items, Curios/Trinkets, 3D armor, 3D blocks where
        //      `textureRef` is the 2D inventory sprite or fallback block texture), ALWAYS prefer the `.bbmodel`'s
        //      own embedded UV atlas(es) when present, falling back to `textureRef` only if none are embedded.
        //    - When `preferEmbeddedTextures` is false (entities/projectiles), an explicit `textureRef` overrides
        //      slot 0 so skin recolors work on shared `.bbmodel` geometry.
        List<ResourceLocation> textures = new ArrayList<>();
        boolean hasEmbedded = !parsed.embeddedTextures().isEmpty();
        if (preferEmbeddedTextures && hasEmbedded) {
            for (BlockbenchModel.EmbeddedTexture emb : parsed.embeddedTextures()) {
                ResourceLocation dynLoc = registerEmbeddedTexture(id, emb);
                if (dynLoc != null) {
                    textures.add(dynLoc);
                }
            }
        } else {
            if (textureRef != null && !textureRef.isBlank()) {
                textures.add(normalizeTextureLoc(textureRef));
            }
            if (hasEmbedded) {
                for (BlockbenchModel.EmbeddedTexture emb : parsed.embeddedTextures()) {
                    ResourceLocation dynLoc = registerEmbeddedTexture(id, emb);
                    if (dynLoc != null) {
                        if (textureRef == null || textureRef.isBlank() || emb.index() > 0) {
                            textures.add(dynLoc);
                        }
                    }
                }
            }
        }
        if (textures.isEmpty() && textureRef != null && !textureRef.isBlank()) {
            textures.add(normalizeTextureLoc(textureRef));
        }
        if (textures.isEmpty()) {
            textures.add(FALLBACK_WHITE_TEX);
        }

        ResourceLocation emissive = emissiveTextureRef != null && !emissiveTextureRef.isBlank()
                ? normalizeTextureLoc(emissiveTextureRef) : null;

        return Optional.of(new LoadedModel(parsed, List.copyOf(textures), emissive));
    }

    @Nullable
    private static ResourceLocation registerEmbeddedTexture(String modelId, BlockbenchModel.EmbeddedTexture emb) {
        String safeKey = (modelId + "_" + emb.index() + "_" + emb.name())
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9_./-]", "_");
        ResourceLocation existing = REGISTERED_EMBEDDED_TEXTURES.get(safeKey);
        if (existing != null) return existing;

        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return null;
        try {
            NativeImage img = NativeImage.read(new ByteArrayInputStream(emb.pngBytes()));
            DynamicTexture dyn = new DynamicTexture(img);
            ResourceLocation loc = LuaCoreConstants.id("bbmodel_tex/" + safeKey);
            mc.getTextureManager().register(loc, dyn);
            REGISTERED_EMBEDDED_TEXTURES.put(safeKey, loc);
            return loc;
        } catch (Exception e) {
            LuaCoreConstants.LOG.warn("Failed uploading embedded .bbmodel texture '{}' for '{}': {}",
                    emb.name(), modelId, e.getMessage());
            return null;
        }
    }

    public static List<String> buildModelCandidates(String rawRef) {
        String ref = rawRef.trim().replace('\\', '/');
        if (ref.startsWith("assets/")) {
            return List.of(ref);
        }
        String ns = LuaCoreConstants.MOD_ID;
        String path = ref;
        int colon = ref.indexOf(':');
        if (colon > 0) {
            ns = ref.substring(0, colon);
            path = ref.substring(colon + 1);
        }
        List<String> out = new ArrayList<>();
        if (path.endsWith(".bbmodel") || path.endsWith(".geo.json") || path.endsWith(".json")) {
            if (path.startsWith("models/")) {
                out.add("assets/" + ns + "/" + path);
            } else {
                out.add("assets/" + ns + "/models/" + path);
                out.add("assets/" + ns + "/" + path);
            }
            return out;
        }
        String cleanPath = path.startsWith("models/") ? path.substring("models/".length()) : path;
        out.add("assets/" + ns + "/models/" + cleanPath + ".bbmodel");
        out.add("assets/" + ns + "/models/" + cleanPath + ".geo.json");
        out.add("assets/" + ns + "/models/" + cleanPath + ".json");
        if (!cleanPath.contains("/")) {
            out.add("assets/" + ns + "/models/entity/" + cleanPath + ".bbmodel");
            out.add("assets/" + ns + "/models/entity/" + cleanPath + ".geo.json");
            out.add("assets/" + ns + "/models/block/" + cleanPath + ".bbmodel");
            out.add("assets/" + ns + "/models/block/" + cleanPath + ".geo.json");
            out.add("assets/" + ns + "/models/block/" + cleanPath + ".json");
            out.add("assets/" + ns + "/models/item/" + cleanPath + ".bbmodel");
            out.add("assets/" + ns + "/models/item/" + cleanPath + ".geo.json");
            out.add("assets/" + ns + "/models/item/" + cleanPath + ".json");
        }
        return out;
    }

    private static List<String> buildAnimationCandidates(@Nullable String animRef, @Nullable String modelRef) {
        List<String> out = new ArrayList<>();
        if (animRef != null && !animRef.isBlank()) {
            String ref = animRef.trim().replace('\\', '/');
            if (ref.startsWith("assets/")) {
                out.add(ref);
            } else {
                String ns = LuaCoreConstants.MOD_ID;
                String path = ref;
                int colon = ref.indexOf(':');
                if (colon > 0) {
                    ns = ref.substring(0, colon);
                    path = ref.substring(colon + 1);
                }
                if (path.endsWith(".json")) {
                    out.add(path.startsWith("animations/") ? "assets/" + ns + "/" + path : "assets/" + ns + "/animations/" + path);
                } else {
                    String clean = path.startsWith("animations/") ? path.substring("animations/".length()) : path;
                    out.add("assets/" + ns + "/animations/" + clean + ".animation.json");
                    out.add("assets/" + ns + "/animations/" + clean + ".json");
                }
            }
        }
        if (modelRef != null && !modelRef.isBlank()) {
            String ref = modelRef.trim().replace('\\', '/');
            int colon = ref.indexOf(':');
            String ns = colon > 0 ? ref.substring(0, colon) : LuaCoreConstants.MOD_ID;
            String path = colon > 0 ? ref.substring(colon + 1) : ref;
            path = path.replaceAll("^(models/(entity/|block/|item/)?)", "")
                    .replaceAll("\\.(bbmodel|geo\\.json|json)$", "");
            out.add("assets/" + ns + "/animations/" + path + ".animation.json");
            out.add("assets/" + ns + "/animations/entity/" + path + ".animation.json");
        }
        return out;
    }

    public static ResourceLocation normalizeTextureLoc(String raw) {
        String s = raw.trim().replace('\\', '/');
        if (s.startsWith("assets/")) {
            s = s.substring("assets/".length());
            int slash = s.indexOf('/');
            if (slash > 0) {
                s = s.substring(0, slash) + ":" + s.substring(slash + 1);
            }
        }
        ResourceLocation rl = LuaCoreConstants.parseId(s);
        String p = rl.getPath();
        if (!p.startsWith("textures/")) p = "textures/" + p;
        if (!p.endsWith(".png")) p = p + ".png";
        return ResourceLocation.fromNamespaceAndPath(rl.getNamespace(), p);
    }
}
