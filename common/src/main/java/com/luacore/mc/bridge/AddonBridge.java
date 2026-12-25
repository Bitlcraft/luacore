package com.luacore.mc.bridge;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.pack.VirtualPackManager;
import com.luacore.mc.platform.PlatformServices;
import com.luacore.runtime.modloader.LuaModContainer;
import com.luacore.runtime.modloader.LuaModManager;
import com.luacore.runtime.vm.LuaCoreRuntime;
import com.luacore.runtime.vm.LuaUtf8;
import com.luacore.runtime.vm.LuaValueCodec;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.squiddev.cobalt.*;
import org.squiddev.cobalt.function.LibFunction;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Universal Mod-Addon Bridge powering:
 *  - `luacore.registries`: inspect & access ANY vanilla or third-party mod Registry
 *  - `luacore.mods`: inspect ALL installed Java mods AND LuaCore mods (versions, hashes, status)
 *  - `luacore.config`: read & write per-mod schema configs
 *  - `luacore.sounds`: zero-restart custom `.ogg` sound registration (`assets/<ns>/sounds.json`)
 *  - Generic `DataComponentType` Codec read/write on ANY mod's ItemStacks
 *  - Cross-loader `Capabilities` / `BlockApiLookup` query bridge for Energy, Fluid, Item, or custom mod capabilities
 */
public final class AddonBridge {

    public record CustomSoundDef(
            String id,
            List<String> soundPaths,
            String subtitle,
            boolean stream,
            float volume,
            float pitch
    ) {}

    private final LuaCoreRuntime runtime;
    private final LuaModManager modManager;
    private final VirtualPackManager virtualPacks;
    private final Map<String, CustomSoundDef> customSounds = new ConcurrentHashMap<>();

    public AddonBridge(LuaCoreRuntime runtime, LuaModManager modManager, VirtualPackManager virtualPacks) {
        this.runtime = runtime;
        this.modManager = modManager;
        this.virtualPacks = virtualPacks;
    }

    public void installLuaBindings() {
        LuaTable lc = runtime.luacoreTable();
        installRegistriesApi(lc);
        installModsApi(lc);
        installPerModConfigApi(lc);
        installSoundsApi(lc);
    }

    public void clearCustomSounds() {
        customSounds.clear();
    }

    public boolean hasCustomSound(String id) {
        return customSounds.containsKey(LuaCoreConstants.parseId(id).toString());
    }

    public Map<String, CustomSoundDef> customSounds() {
        return Collections.unmodifiableMap(customSounds);
    }

    private void installRegistriesApi(LuaTable lc) {
        LuaTable regTbl = new LuaTable();

        regTbl.rawset("list", LibFunction.create(s -> {
            ensureRegistriesEnabled();
            Set<String> ids = new TreeSet<>();
            for (ResourceLocation rl : BuiltInRegistries.REGISTRY.keySet()) {
                ids.add(rl.toString());
            }
            RegistryAccess access = activeRegistryAccess();
            if (access != null) {
                access.registries().forEach(entry -> ids.add(entry.key().location().toString()));
            }
            LuaTable out = new LuaTable();
            int i = 1;
            for (String id : ids) out.rawset(i++, LuaUtf8.toLua(id));
            return out;
        }));

        regTbl.rawset("keys", LibFunction.create((s, regIdVal) -> {
            ensureRegistriesEnabled();
            Registry<?> reg = findRegistry(LuaUtf8.checkString(regIdVal));
            LuaTable out = new LuaTable();
            if (reg == null) return out;
            List<String> keys = reg.keySet().stream().map(ResourceLocation::toString).sorted().toList();
            for (int i = 0; i < keys.size(); i++) {
                out.rawset(i + 1, LuaUtf8.toLua(keys.get(i)));
            }
            return out;
        }));

        regTbl.rawset("contains", LibFunction.create((s, regIdVal, entryIdVal) -> {
            ensureRegistriesEnabled();
            Registry<?> reg = findRegistry(LuaUtf8.checkString(regIdVal));
            if (reg == null) return Constants.FALSE;
            return ValueFactory.valueOf(reg.containsKey(LuaCoreConstants.parseId(LuaUtf8.checkString(entryIdVal))));
        }));

        regTbl.rawset("get", LibFunction.create((s, regIdVal, entryIdVal) -> {
            ensureRegistriesEnabled();
            Registry<?> reg = findRegistry(LuaUtf8.checkString(regIdVal));
            if (reg == null) return Constants.NIL;
            ResourceLocation key = LuaCoreConstants.parseId(LuaUtf8.checkString(entryIdVal));
            if (!reg.containsKey(key)) return Constants.NIL;
            Object obj = reg.get(key);
            return runtime.javaBridge().javaToLua(obj);
        }));

        lc.rawset("registries", regTbl);
    }

    private void installModsApi(LuaTable lc) {
        LuaTable modsTbl = new LuaTable();

        modsTbl.rawset("is_loaded", LibFunction.create((s, idVal) -> {
            String id = LuaUtf8.checkString(idVal).trim().toLowerCase(Locale.ROOT);
            boolean ok = PlatformServices.INSTANCE.isModLoaded(id) || modManager.isLuaModActive(id);
            return ValueFactory.valueOf(ok);
        }));

        modsTbl.rawset("version", LibFunction.create((s, idVal) -> {
            String id = LuaUtf8.checkString(idVal).trim().toLowerCase(Locale.ROOT);
            if (PlatformServices.INSTANCE.isModLoaded(id)) {
                return LuaUtf8.toLua(PlatformServices.INSTANCE.getModVersion(id));
            }
            Optional<LuaModContainer> lm = modManager.findActiveById(id);
            return lm.<LuaValue>map(c -> LuaUtf8.toLua(c.version())).orElse(Constants.NIL);
        }));

        modsTbl.rawset("get", LibFunction.create((s, idVal) -> {
            String id = LuaUtf8.checkString(idVal).trim().toLowerCase(Locale.ROOT);
            Optional<LuaModContainer> lm = modManager.findActiveById(id);
            if (lm.isPresent()) {
                return toModInfoTable(lm.get());
            }
            if (PlatformServices.INSTANCE.isModLoaded(id)) {
                LuaTable t = new LuaTable();
                t.rawset("id", LuaUtf8.toLua(id));
                t.rawset("name", LuaUtf8.toLua(PlatformServices.INSTANCE.getModDisplayName(id)));
                t.rawset("version", LuaUtf8.toLua(PlatformServices.INSTANCE.getModVersion(id)));
                t.rawset("type", LuaUtf8.toLua("java"));
                t.rawset("status", LuaUtf8.toLua("ENABLED_NATIVE"));
                return t;
            }
            return Constants.NIL;
        }));

        modsTbl.rawset("list", LibFunction.createV((s, args) -> {
            String filter = args.count() >= 1 && args.arg(1).isString()
                    ? LuaUtf8.toJava(args.arg(1)).toLowerCase(Locale.ROOT) : "all";
            LuaTable out = new LuaTable();
            int idx = 1;
            if ("all".equals(filter) || "java".equals(filter)) {
                List<String> javaMods = new ArrayList<>(PlatformServices.INSTANCE.loadedModIds());
                Collections.sort(javaMods);
                for (String id : javaMods) {
                    LuaTable t = new LuaTable();
                    t.rawset("id", LuaUtf8.toLua(id));
                    t.rawset("name", LuaUtf8.toLua(PlatformServices.INSTANCE.getModDisplayName(id)));
                    t.rawset("version", LuaUtf8.toLua(PlatformServices.INSTANCE.getModVersion(id)));
                    t.rawset("type", LuaUtf8.toLua("java"));
                    t.rawset("status", LuaUtf8.toLua("ENABLED_NATIVE"));
                    out.rawset(idx++, t);
                }
            }
            if ("all".equals(filter) || "luacore".equals(filter)) {
                for (LuaModContainer c : modManager.allMods()) {
                    out.rawset(idx++, toModInfoTable(c));
                }
            }
            return out;
        }));

        modsTbl.rawset("current", LibFunction.create(s -> {
            LuaModContainer cur = modManager.activeModContext();
            return cur != null ? toModInfoTable(cur) : Constants.NIL;
        }));

        lc.rawset("mods", modsTbl);
    }

    private void installPerModConfigApi(LuaTable lc) {
        LuaTable cfgTbl = new LuaTable();

        cfgTbl.rawset("get", LibFunction.createV((s, args) -> {
            String modId;
            String key;
            if (args.count() == 1) {
                modId = modManager.activeModContextId();
                key = LuaUtf8.checkString(args.arg(1));
            } else {
                modId = LuaUtf8.checkString(args.arg(1));
                key = LuaUtf8.checkString(args.arg(2));
            }
            Object val = modManager.getModConfigValue(modId, key);
            return LuaValueCodec.javaToLua(val);
        }));

        cfgTbl.rawset("set", LibFunction.createV((s, args) -> {
            String modId;
            String key;
            LuaValue val;
            if (args.count() == 2) {
                modId = modManager.activeModContextId();
                key = LuaUtf8.checkString(args.arg(1));
                val = args.arg(2);
            } else {
                modId = LuaUtf8.checkString(args.arg(1));
                key = LuaUtf8.checkString(args.arg(2));
                val = args.arg(3);
            }
            modManager.setModConfigValue(modId, key, LuaValueCodec.toJava(val));
            return Constants.TRUE;
        }));

        cfgTbl.rawset("all", LibFunction.createV((s, args) -> {
            String modId = args.count() >= 1 && args.arg(1).isString()
                    ? LuaUtf8.toJava(args.arg(1))
                    : modManager.activeModContextId();
            return LuaValueCodec.javaToLua(modManager.getModConfigMap(modId));
        }));

        lc.rawset("config", cfgTbl);
    }

    private void installSoundsApi(LuaTable lc) {
        LuaTable soundsTbl = new LuaTable();

        soundsTbl.rawset("register", LibFunction.create((s, idVal, specVal) -> {
            ResourceLocation rl = LuaCoreConstants.parseId(LuaUtf8.checkString(idVal));
            String fullId = rl.toString();
            List<String> soundPaths = new ArrayList<>();
            String subtitle = "";
            boolean stream = false;
            float volume = 1.0f;
            float pitch = 1.0f;

            if (specVal.isString()) {
                soundPaths.add(LuaUtf8.toJava(specVal));
            } else if (specVal instanceof LuaTable tbl) {
                LuaValue sp = tbl.rawget("sounds");
                if (sp.isNil()) sp = tbl.rawget("sound");
                if (sp.isString()) {
                    soundPaths.add(LuaUtf8.toJava(sp));
                } else if (sp instanceof LuaTable st) {
                    for (int i = 1; i <= st.length(); i++) {
                        LuaValue entry = st.rawget(i);
                        if (entry.isString()) soundPaths.add(LuaUtf8.toJava(entry));
                    }
                }
                subtitle = LuaValueCodec.optString(tbl, "subtitle", "");
                stream = LuaValueCodec.optBoolean(tbl, "stream", false);
                volume = (float) LuaValueCodec.optDouble(tbl, "volume", 1.0);
                pitch = (float) LuaValueCodec.optDouble(tbl, "pitch", 1.0);
            }
            if (soundPaths.isEmpty()) {
                soundPaths.add(fullId);
            }

            CustomSoundDef def = new CustomSoundDef(fullId, List.copyOf(soundPaths), subtitle, stream, volume, pitch);
            customSounds.put(fullId, def);
            rebuildSoundsJson(rl.getNamespace());

            LuaModContainer owner = modManager.activeModContext();
            if (owner != null) {
                owner.recordRegisteredContent("sound", fullId);
            }
            return LuaUtf8.toLua(fullId);
        }));

        lc.rawset("sounds", soundsTbl);
    }

    public void rebuildAllSoundsJson() {
        Set<String> namespaces = new LinkedHashSet<>();
        for (String fullId : customSounds.keySet()) {
            namespaces.add(LuaCoreConstants.parseId(fullId).getNamespace());
        }
        for (String ns : namespaces) {
            rebuildSoundsJson(ns);
        }
    }

    private void rebuildSoundsJson(String namespace) {
        JsonObject root = new JsonObject();
        for (CustomSoundDef def : customSounds.values()) {
            ResourceLocation rl = LuaCoreConstants.parseId(def.id());
            if (!rl.getNamespace().equals(namespace)) continue;
            JsonObject entry = new JsonObject();
            if (!def.subtitle().isBlank()) {
                entry.addProperty("subtitle", def.subtitle());
            }
            JsonArray arr = new JsonArray();
            for (String p : def.soundPaths()) {
                if (def.stream() || def.volume() != 1.0f || def.pitch() != 1.0f) {
                    JsonObject obj = new JsonObject();
                    obj.addProperty("name", LuaCoreConstants.parseId(p).toString());
                    if (def.stream()) obj.addProperty("stream", true);
                    if (def.volume() != 1.0f) obj.addProperty("volume", def.volume());
                    if (def.pitch() != 1.0f) obj.addProperty("pitch", def.pitch());
                    arr.add(obj);
                } else {
                    arr.add(LuaCoreConstants.parseId(p).toString());
                }
            }
            entry.add("sounds", arr);
            root.add(rl.getPath(), entry);
        }
        virtualPacks.putAssetJson("assets/" + namespace + "/sounds.json", root);
    }

    private LuaTable toModInfoTable(LuaModContainer c) {
        LuaTable t = new LuaTable();
        t.rawset("id", LuaUtf8.toLua(c.id()));
        t.rawset("name", LuaUtf8.toLua(c.name()));
        t.rawset("version", LuaUtf8.toLua(c.version()));
        t.rawset("authors", LuaUtf8.toLua(c.manifest().authorsString()));
        t.rawset("description", LuaUtf8.toLua(c.manifest().description()));
        t.rawset("sha256", LuaUtf8.toLua(c.sha256()));
        t.rawset("short_hash", LuaUtf8.toLua(c.shortHash()));
        t.rawset("type", LuaUtf8.toLua("luacore"));
        t.rawset("status", LuaUtf8.toLua(c.status().name()));
        t.rawset("enabled", ValueFactory.valueOf(c.isEnabled()));
        t.rawset("active", ValueFactory.valueOf(c.isRunnable()));
        t.rawset("prefer_native", ValueFactory.valueOf(c.manifest().preferNative()));
        return t;
    }

    private void ensureRegistriesEnabled() throws LuaError {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null && !mod.mainConfig().enableRegistriesAndCapabilitiesBridge) {
            throw new LuaError("luacore.registries is disabled in config/luacore.toml");
        }
    }

    @Nullable
    private static RegistryAccess activeRegistryAccess() {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return null;
        MinecraftServer srv = mod.activeServer();
        return srv != null ? srv.registryAccess() : null;
    }

    @Nullable
    private static Registry<?> findRegistry(String rawId) {
        ResourceLocation rl = LuaCoreConstants.parseId(rawId);
        if (BuiltInRegistries.REGISTRY.containsKey(rl)) {
            return BuiltInRegistries.REGISTRY.get(rl);
        }
        RegistryAccess access = activeRegistryAccess();
        if (access != null) {
            ResourceKey<Registry<Object>> rk = ResourceKey.createRegistryKey(rl);
            Optional<Registry<Object>> opt = access.registry(rk);
            if (opt.isPresent()) return opt.get();
        }
        return null;
    }

    // ── Generic DataComponent Codec Helpers (ANY Mod's ItemStack Components!) ─

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static LuaValue readItemComponent(ItemStack stack, String componentId) throws LuaError {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null && !mod.mainConfig().enableRegistriesAndCapabilitiesBridge) return Constants.NIL;
        ResourceLocation rl = LuaCoreConstants.parseId(componentId);
        DataComponentType type = BuiltInRegistries.DATA_COMPONENT_TYPE.get(rl);
        if (type == null || !stack.has(type)) return Constants.NIL;
        Object val = stack.get(type);
        if (val == null) return Constants.NIL;
        Codec codec = type.codec();
        if (codec != null) {
            var encoded = codec.encodeStart(NbtOps.INSTANCE, val);
            if (encoded.result().isPresent()) {
                Tag tag = (Tag) encoded.result().get();
                if (tag instanceof CompoundTag ct) return NbtBridge.wrapCompound(ct);
                return NbtBridge.tagToLua(tag);
            }
        }
        return mod != null ? mod.runtime().javaBridge().javaToLua(val) : LuaUtf8.toLua(String.valueOf(val));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static boolean writeItemComponent(ItemStack stack, String componentId, LuaValue value) throws LuaError {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null && !mod.mainConfig().enableRegistriesAndCapabilitiesBridge) {
            throw new LuaError("Item component API is disabled in config/luacore.toml");
        }
        ResourceLocation rl = LuaCoreConstants.parseId(componentId);
        DataComponentType type = BuiltInRegistries.DATA_COMPONENT_TYPE.get(rl);
        if (type == null) return false;
        Codec codec = type.codec();
        if (codec == null) return false;
        Tag nbtTag = NbtBridge.luaToTag(value);
        var decoded = codec.parse(NbtOps.INSTANCE, nbtTag);
        if (decoded.result().isPresent()) {
            stack.set(type, decoded.result().get());
            return true;
        }
        throw new LuaError("Failed decoding component '" + rl + "': " + decoded.error().map(Object::toString).orElse("invalid data"));
    }

    public static boolean removeItemComponent(ItemStack stack, String componentId) {
        ResourceLocation rl = LuaCoreConstants.parseId(componentId);
        DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.get(rl);
        if (type == null) return false;
        return stack.remove(type) != null;
    }

    public static boolean hasItemComponent(ItemStack stack, String componentId) {
        ResourceLocation rl = LuaCoreConstants.parseId(componentId);
        DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.get(rl);
        return type != null && stack.has(type);
    }

    public static LuaTable listItemComponents(ItemStack stack) {
        LuaTable out = new LuaTable();
        int idx = 1;
        for (DataComponentType<?> type : stack.getComponents().keySet()) {
            ResourceLocation key = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type);
            if (key != null) out.rawset(idx++, LuaUtf8.toLua(key.toString()));
        }
        return out;
    }

    // ── Cross-Loader Capability / BlockApiLookup Helper ──────────────────────

    public static LuaValue queryBlockCapability(Level level, BlockPos pos, String capabilityId, @Nullable String sideName) throws LuaError {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null && !mod.mainConfig().enableRegistriesAndCapabilitiesBridge) {
            throw new LuaError("Capability bridge is disabled in config/luacore.toml");
        }
        Direction dir = parseDirection(sideName);
        Object cap = PlatformServices.INSTANCE.queryBlockCapability(level, pos, capabilityId, dir);
        if (cap == null) return Constants.NIL;
        if (cap instanceof LuaValue lv) return lv;
        return mod != null ? mod.runtime().javaBridge().wrapObject(cap) : Constants.NIL;
    }

    @Nullable
    public static Direction parseDirection(@Nullable String name) {
        if (name == null || name.isBlank()) return null;
        return switch (name.trim().toLowerCase(Locale.ROOT)) {
            case "up", "top" -> Direction.UP;
            case "down", "bottom" -> Direction.DOWN;
            case "north" -> Direction.NORTH;
            case "south" -> Direction.SOUTH;
            case "east" -> Direction.EAST;
            case "west" -> Direction.WEST;
            default -> null;
        };
    }
}
