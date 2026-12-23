package com.luacore.mc.data;

import com.google.gson.JsonObject;
import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.content.ContentManager;
import com.luacore.mc.content.DynamicCarrierBlock;
import com.luacore.mc.content.LuaCoreBlockEntity;
import com.luacore.mc.content.LuaCoreDataComponents;
import com.luacore.mc.pack.VirtualPackManager;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.dsl.StructureCompiler;
import com.luacore.runtime.vm.LuaCoreRuntime;
import com.luacore.runtime.vm.LuaUtf8;
import com.luacore.runtime.vm.LuaValueCodec;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.squiddev.cobalt.Constants;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.function.LibFunction;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Native Structures DSL Engine (`luacore.structures.register(...)` & `luacore.worldgen.add_structure(...)`)
 * plus live dynamic placement (`level:place_structure(id, pos, opts)`).
 *
 * Supports BOTH:
 *  - External `.nbt` StructureTemplate files in `luacore/data/<ns>/structure/<path>.nbt`
 *  - Inline Lua ASCII-layer matrices compiled straight into gzipped vanilla MC 1.21.1 `.nbt` StructureTemplates
 *    in the virtual datapack (working identically in Worldgen AND `level:place_structure`!)
 */
public final class StructureEngine {
    private final LuaCoreRuntime runtime;
    private final VirtualPackManager virtualPacks;
    private final ContentManager contentManager;
    private final Map<String, StructureCompiler.StructureDef> structures = new ConcurrentHashMap<>();

    public StructureEngine(LuaCoreRuntime runtime, VirtualPackManager virtualPacks, ContentManager contentManager) {
        this.runtime = runtime;
        this.virtualPacks = virtualPacks;
        this.contentManager = contentManager;
    }

    public void reset() {
        structures.clear();
    }

    public Collection<StructureCompiler.StructureDef> allStructures() {
        return Collections.unmodifiableCollection(structures.values());
    }

    public Optional<StructureCompiler.StructureDef> get(String id) {
        return Optional.ofNullable(structures.get(ItemSpec.normalizeId(id)));
    }

    public void installLuaBindings() {
        LuaTable tbl = new LuaTable();
        LibFunction registerFn = LibFunction.create((s, idVal, cfgVal) -> {
            StructureCompiler.StructureDef def = parseStructureDef(LuaUtf8.checkString(idVal), cfgVal.checkTable());
            registerStructure(def);
            return LuaUtf8.toLua(def.id());
        });
        tbl.rawset("register", registerFn);
        tbl.rawset("list", LibFunction.create(s -> {
            LuaTable out = new LuaTable();
            int i = 1;
            for (String id : structures.keySet()) {
                out.rawset(i++, LuaUtf8.toLua(id));
            }
            return out;
        }));
        runtime.luacoreTable().rawset("structures", tbl);

        // Also expose `luacore.worldgen.add_structure(id, spec)` alias on `luacore.worldgen`!
        LuaValue wgVal = runtime.luacoreTable().rawget("worldgen");
        if (wgVal instanceof LuaTable wgTbl) {
            wgTbl.rawset("add_structure", registerFn);
        }
    }

    public void registerStructure(StructureCompiler.StructureDef def) {
        structures.put(def.id(), def);

        // 1. If inline ASCII layers are defined, compile to a real gzipped MC 1.21.1 `.nbt` StructureTemplate!
        if (def.hasInlineLayers()) {
            try {
                byte[] nbtBytes = compileAsciiLayersToNbtBytes(def);
                String[] tParts = def.template().split(":", 2);
                virtualPacks.putDataBytes("data/" + tParts[0] + "/structure/" + tParts[1] + ".nbt", nbtBytes);
            } catch (Exception e) {
                LuaCoreConstants.LOG.error("[Structures] Failed compiling inline ASCII layers for '{}': {}",
                        def.id(), e.getMessage());
            }
        }

        // 2. Emit worldgen datapack JSONs (template_pool + structure + structure_set + optional biome tag)
        if (def.shouldEmitWorldgen()) {
            // Verify inline palette blocks exist natively if we're in server-plugin/dynamic mode
            boolean safeForWorldgen = true;
            if (def.hasInlineLayers()) {
                for (String rawBlock : def.palette().values()) {
                    var parsed = StructureCompiler.parseBlockStateSpec(rawBlock);
                    if (!"minecraft:air".equals(parsed.blockId())
                            && !BuiltInRegistries.BLOCK.containsKey(LuaCoreConstants.parseId(parsed.blockId()))) {
                        LuaCoreConstants.LOG.info(
                                "[Structures] Skipping worldgen registration for '{}' because block '{}' is Dynamic Carrier only (still usable via level:place_structure!).",
                                def.id(), parsed.blockId());
                        safeForWorldgen = false;
                        break;
                    }
                }
            }
            if (safeForWorldgen) {
                Map<String, JsonObject> files = StructureCompiler.compileWorldgenDatapack(def);
                for (Map.Entry<String, JsonObject> e : files.entrySet()) {
                    virtualPacks.putDataJson(e.getKey(), e.getValue());
                }
            }
        }
    }

    /**
     * Compiles inline ASCII layers + palette into a standard vanilla MC 1.21.1 GZIP-compressed `.nbt` StructureTemplate!
     */
    public static byte[] compileAsciiLayersToNbtBytes(StructureCompiler.StructureDef def) throws IOException {
        int sizeY = def.layers().size();
        int sizeZ = 0;
        int sizeX = 0;
        for (List<String> layer : def.layers()) {
            sizeZ = Math.max(sizeZ, layer.size());
            for (String row : layer) {
                sizeX = Math.max(sizeX, row.length());
            }
        }
        sizeX = Math.max(1, sizeX);
        sizeY = Math.max(1, sizeY);
        sizeZ = Math.max(1, sizeZ);

        Map<String, Integer> paletteIndices = new LinkedHashMap<>();
        ListTag paletteTag = new ListTag();
        ListTag blocksTag = new ListTag();

        for (int y = 0; y < def.layers().size(); y++) {
            List<String> layer = def.layers().get(y);
            for (int z = 0; z < layer.size(); z++) {
                String row = layer.get(z);
                for (int x = 0; x < row.length(); x++) {
                    String key = String.valueOf(row.charAt(x));
                    String blockSpec = def.palette().get(key);
                    if (blockSpec == null) {
                        if (def.includeAir() && (" ".equals(key) || ".".equals(key))) {
                            blockSpec = "minecraft:air";
                        } else {
                            continue;
                        }
                    }
                    int stateIdx = paletteIndices.computeIfAbsent(blockSpec, spec -> {
                        var parsed = StructureCompiler.parseBlockStateSpec(spec);
                        CompoundTag entry = new CompoundTag();
                        entry.putString("Name", parsed.blockId());
                        if (!parsed.properties().isEmpty()) {
                            CompoundTag propsTag = new CompoundTag();
                            parsed.properties().forEach(propsTag::putString);
                            entry.put("Properties", propsTag);
                        }
                        int idx = paletteTag.size();
                        paletteTag.add(entry);
                        return idx;
                    });
                    CompoundTag blockEntry = new CompoundTag();
                    ListTag posList = new ListTag();
                    posList.add(IntTag.valueOf(x));
                    posList.add(IntTag.valueOf(y));
                    posList.add(IntTag.valueOf(z));
                    blockEntry.put("pos", posList);
                    blockEntry.putInt("state", stateIdx);
                    blocksTag.add(blockEntry);
                }
            }
        }

        if (paletteTag.isEmpty()) {
            CompoundTag air = new CompoundTag();
            air.putString("Name", "minecraft:air");
            paletteTag.add(air);
        }

        CompoundTag root = new CompoundTag();
        ListTag sizeTag = new ListTag();
        sizeTag.add(IntTag.valueOf(sizeX));
        sizeTag.add(IntTag.valueOf(sizeY));
        sizeTag.add(IntTag.valueOf(sizeZ));
        root.put("size", sizeTag);
        root.put("palette", paletteTag);
        root.put("blocks", blocksTag);
        root.put("entities", new ListTag());
        root.putString("author", "LuaCore");
        root.putInt("DataVersion", SharedConstants.getCurrentVersion().getDataVersion().getVersion());

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        NbtIo.writeCompressed(root, baos);
        return baos.toByteArray();
    }

    /**
     * Dynamically places any registered structure or `.nbt` template (vanilla, mod, `luacore/data/<ns>/structure/*.nbt`,
     * OR inline ASCII layers — even hot-reloaded with Dynamic Carrier blocks!) into a {@link ServerLevel}.
     */
    public boolean placeStructure(
            ServerLevel level,
            String idOrTemplate,
            BlockPos origin,
            int rotationDeg,
            String mirrorName,
            boolean ignoreEntities,
            boolean centered
    ) {
        if (level == null || origin == null || idOrTemplate == null || idOrTemplate.isBlank()) {
            return false;
        }
        String norm = ItemSpec.normalizeId(idOrTemplate);
        StructureCompiler.StructureDef def = structures.get(norm);
        Rotation rotation = parseRotation(rotationDeg);
        Mirror mirror = parseMirror(mirrorName);

        // If this is an inline ASCII structure containing dynamic-only LuaCore blocks (or freshly hot-reloaded),
        // direct placement guarantees immediate 100% fidelity including Dynamic Carrier blocks!
        if (def != null && def.hasInlineLayers() && hasDynamicOnlyBlocks(def)) {
            return placeAsciiLayersDirect(level, def, origin, rotation, mirror, centered);
        }

        String templateId = def != null ? def.template() : norm;
        ResourceLocation templateRl = LuaCoreConstants.parseId(templateId);
        Optional<StructureTemplate> tplOpt = level.getStructureManager().get(templateRl);
        if (tplOpt.isPresent()) {
            StructureTemplate template = tplOpt.get();
            BlockPos placePos = origin;
            if (centered) {
                var sz = template.getSize(rotation);
                placePos = origin.offset(-sz.getX() / 2, 0, -sz.getZ() / 2);
            }
            StructurePlaceSettings settings = new StructurePlaceSettings()
                    .setRotation(rotation)
                    .setMirror(mirror)
                    .setIgnoreEntities(ignoreEntities);
            return template.placeInWorld(level, placePos, placePos, settings, level.getRandom(), 2);
        }

        // Fallback for freshly hot-reloaded inline ASCII structures before `/reload` refreshes StructureTemplateManager
        if (def != null && def.hasInlineLayers()) {
            return placeAsciiLayersDirect(level, def, origin, rotation, mirror, centered);
        }

        LuaCoreConstants.LOG.warn("[Structures] Structure or template '{}' not found.", idOrTemplate);
        return false;
    }

    private boolean hasDynamicOnlyBlocks(StructureCompiler.StructureDef def) {
        for (String spec : def.palette().values()) {
            String blockId = StructureCompiler.parseBlockStateSpec(spec).blockId();
            if (!"minecraft:air".equals(blockId)
                    && !BuiltInRegistries.BLOCK.containsKey(LuaCoreConstants.parseId(blockId))) {
                return true;
            }
        }
        return false;
    }

    private boolean placeAsciiLayersDirect(
            ServerLevel level,
            StructureCompiler.StructureDef def,
            BlockPos origin,
            Rotation rotation,
            Mirror mirror,
            boolean centered
    ) {
        int sizeZ = 0, sizeX = 0;
        for (List<String> layer : def.layers()) {
            sizeZ = Math.max(sizeZ, layer.size());
            for (String row : layer) sizeX = Math.max(sizeX, row.length());
        }
        int offsetX = centered ? -sizeX / 2 : 0;
        int offsetZ = centered ? -sizeZ / 2 : 0;

        for (int y = 0; y < def.layers().size(); y++) {
            List<String> layer = def.layers().get(y);
            for (int z = 0; z < layer.size(); z++) {
                String row = layer.get(z);
                for (int x = 0; x < row.length(); x++) {
                    String key = String.valueOf(row.charAt(x));
                    String blockSpec = def.palette().get(key);
                    if (blockSpec == null) {
                        if (def.includeAir() && (" ".equals(key) || ".".equals(key))) {
                            blockSpec = "minecraft:air";
                        } else {
                            continue;
                        }
                    }
                    BlockPos local = StructureTemplate.transform(new BlockPos(x, y, z), mirror, rotation, BlockPos.ZERO);
                    BlockPos targetPos = origin.offset(local.getX() + offsetX, local.getY(), local.getZ() + offsetZ);
                    placeSingleBlockSpec(level, targetPos, blockSpec, rotation, mirror);
                }
            }
        }
        return true;
    }

    private void placeSingleBlockSpec(ServerLevel level, BlockPos pos, String spec, Rotation rot, Mirror mir) {
        var parsed = StructureCompiler.parseBlockStateSpec(spec);
        ResourceLocation rl = LuaCoreConstants.parseId(parsed.blockId());
        if (BuiltInRegistries.BLOCK.containsKey(rl)) {
            Block b = BuiltInRegistries.BLOCK.get(rl);
            BlockState st = applyProperties(b.defaultBlockState(), parsed.properties());
            st = st.mirror(mir).rotate(rot);
            level.setBlock(pos, st, 2);
            return;
        }
        // Fallback: Dynamic Carrier block support!
        if (contentManager != null) {
            contentManager.getBlockDef(parsed.blockId()).ifPresent(bDef -> {
                Block carrier = LuaCoreDataComponents.carrierBlockFor(bDef.renderType(), bDef.noCollision(), bDef.blockType());
                if (carrier != null) {
                    level.setBlock(pos, carrier.defaultBlockState(), 2);
                    if (level.getBlockEntity(pos) instanceof LuaCoreBlockEntity be) {
                        be.setLogicalBlockId(bDef.id());
                    }
                }
            });
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState applyProperties(BlockState state, Map<String, String> props) {
        if (props.isEmpty()) return state;
        for (Map.Entry<String, String> e : props.entrySet()) {
            Property prop = state.getBlock().getStateDefinition().getProperty(e.getKey());
            if (prop != null) {
                Optional<?> parsed = prop.getValue(e.getValue());
                if (parsed.isPresent()) {
                    state = state.setValue(prop, (Comparable) parsed.get());
                }
            }
        }
        return state;
    }

    private static StructureCompiler.StructureDef parseStructureDef(String id, LuaTable t) throws LuaError {
        List<List<String>> layers = new ArrayList<>();
        LuaValue layersVal = t.rawget("layers");
        if (layersVal instanceof LuaTable lt) {
            for (int y = 1; y <= lt.length(); y++) {
                LuaValue rowTable = lt.rawget(y);
                if (rowTable instanceof LuaTable rt) {
                    layers.add(LuaValueCodec.toStringList(rt));
                } else if (rowTable.isString()) {
                    // Convenience: single-layer string array passed directly!
                    layers.add(LuaValueCodec.toStringList(lt));
                    break;
                }
            }
        }
        Map<String, String> palette = new LinkedHashMap<>();
        LuaValue palVal = t.rawget("palette");
        if (palVal.isNil()) palVal = t.rawget("key");
        if (palVal instanceof LuaTable pt) {
            for (Map.Entry<String, Object> e : LuaValueCodec.tableToMap(pt).entrySet()) {
                palette.put(e.getKey(), String.valueOf(e.getValue()));
            }
        }

        List<String> biomes = LuaValueCodec.toStringList(t.rawget("biomes"));
        boolean worldgen = LuaValueCodec.optBool(t, "worldgen", !biomes.isEmpty());

        return new StructureCompiler.StructureDef(
                id,
                LuaValueCodec.optString(t, "template", null),
                LuaValueCodec.optString(t, "pool", null),
                layers,
                palette,
                LuaValueCodec.optBool(t, "include_air", false),
                worldgen,
                biomes,
                LuaValueCodec.optString(t, "step", "surface_structures"),
                LuaValueCodec.optString(t, "terrain_adaptation", "beard_thin"),
                LuaValueCodec.optString(t, "projection", "rigid"),
                LuaValueCodec.optString(t, "heightmap", "WORLD_SURFACE_WG"),
                LuaValueCodec.optInt(t, "start_height", 0),
                LuaValueCodec.optInt(t, "spacing", 24),
                LuaValueCodec.optInt(t, "separation", 8),
                LuaValueCodec.optInt(t, "salt", 0),
                LuaValueCodec.optInt(t, "size", 1),
                LuaValueCodec.optInt(t, "max_distance_from_center", 80)
        );
    }

    private static Rotation parseRotation(int deg) {
        int norm = ((deg % 360) + 360) % 360;
        return switch (norm) {
            case 90 -> Rotation.CLOCKWISE_90;
            case 180 -> Rotation.CLOCKWISE_180;
            case 270 -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    private static Mirror parseMirror(String raw) {
        if (raw == null || raw.isBlank()) return Mirror.NONE;
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "left_right", "x" -> Mirror.LEFT_RIGHT;
            case "front_back", "z" -> Mirror.FRONT_BACK;
            default -> Mirror.NONE;
        };
    }
}
