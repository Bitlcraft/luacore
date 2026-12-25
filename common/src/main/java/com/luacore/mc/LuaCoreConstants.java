package com.luacore.mc;

import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Locale;

public final class LuaCoreConstants {
    public static final String MOD_ID = "luacore";
    public static final String MOD_NAME = "LuaCore";
    public static final String VERSION = "2.0.0-alpha.1";
    public static final String MOD_VERSION_FALLBACK = VERSION;
    public static final Logger LOG = LoggerFactory.getLogger(MOD_NAME);

    private LuaCoreConstants() {}

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path.toLowerCase(Locale.ROOT));
    }

    public static ResourceLocation parseId(String raw) {
        if (raw == null || raw.isBlank()) {
            return ResourceLocation.withDefaultNamespace("air");
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        if (!norm.contains(":")) {
            return ResourceLocation.withDefaultNamespace(norm);
        }
        ResourceLocation parsed = ResourceLocation.tryParse(norm);
        return parsed != null ? parsed : ResourceLocation.withDefaultNamespace("air");
    }
}
