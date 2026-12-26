package com.luacore.mc.content;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.bridge.TextBridge;
import com.luacore.mc.pack.VirtualPackManager;
import com.luacore.mc.platform.PlatformServices;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.dsl.TextureDecoder;
import com.luacore.runtime.dsl.WorldgenCompiler;
import com.luacore.runtime.script.ScriptSide;
import com.luacore.runtime.vm.LuaCoreRuntime;
import com.luacore.runtime.vm.LuaUtf8;
import com.luacore.runtime.vm.LuaValueCodec;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import org.squiddev.cobalt.*;
import org.squiddev.cobalt.function.LibFunction;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.CRC32;

/**
 * Brain of LuaCore's Auto-Promotion Dual-Engine (Items, Blocks, Entities, Fluids, Portals, Menus, Effects, Tabs, 3D Models):
 *  - Boot Phase: registers `AUTO` and `NATIVE` content natively.
 *  - Hot-Reload / Server Plugin Mode: ANY content activates IMMEDIATELY via Dynamic Carriers + Data Components!
 *  - Full support for Blockbench `.bbmodel`, Bedrock `.geo.json`/`.animation.json`, Java `.json`, Base64 PNG & Pixel-Art.
 */
public final class ContentManager {
    private static final Gson GSON = new GsonBuilder().create();
    private static final Type ITEM_LIST_TYPE = new TypeToken<List<ContentDefinition.ItemDef>>() {}.getType();
    private static final Type BLOCK_LIST_TYPE = new TypeToken<List<ContentDefinition.BlockDef>>() {}.getType();
    private static final Type MENU_LIST_TYPE = new TypeToken<List<ContentDefinition.MenuDef>>() {}.getType();
    private static final Type ENTITY_LIST_TYPE = new TypeToken<List<ContentDefinition.EntityDef>>() {}.getType();
    private static final Type PORTAL_LIST_TYPE = new TypeToken<List<ContentDefinition.PortalDef>>() {}.getType();

    private final LuaCoreRuntime runtime;
    private final VirtualPackManager virtualPacks;
    private volatile com.luacore.runtime.modloader.LuaModManager modManager;

    public void bindModManager(com.luacore.runtime.modloader.LuaModManager manager) {
        this.modManager = manager;
    }

    private void recordOwnerContent(String kind, String id) {
        var mm = this.modManager;
        if (mm != null && mm.activeModContext() != null) {
            mm.activeModContext().recordRegisteredContent(kind, id);
        }
    }

    private final Map<String, ContentDefinition.ItemDef> items = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.BlockDef> blocks = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.EntityDef> entities = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.FluidDef> fluids = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.MobEffectDef> mobEffects = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.ToolTierDef> toolTiers = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.ArmorTierDef> armorTiers = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.CreativeTabDef> creativeTabs = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.MenuDef> menus = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.PortalDef> portals = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.CurioSlotDef> curioSlots = new ConcurrentHashMap<>();

    // Remote server-pushed definitions (take precedence while connected to a LuaCore server!)
    private final Map<String, ContentDefinition.ItemDef> remoteItems = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.BlockDef> remoteBlocks = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.EntityDef> remoteEntities = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.MenuDef> remoteMenus = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.PortalDef> remotePortals = new ConcurrentHashMap<>();

    private final Set<String> nativeBootItems = ConcurrentHashMap.newKeySet();
    private final Set<String> nativeBootBlocks = ConcurrentHashMap.newKeySet();
    private final Set<String> nativeBootEntities = ConcurrentHashMap.newKeySet();
    private final Map<String, Map<String, Object>> itemModifications = new ConcurrentHashMap<>();
    private final Map<String, Map<String, Object>> blockModifications = new ConcurrentHashMap<>();

    private volatile boolean bootPhase = true;

    public ContentManager(LuaCoreRuntime runtime, VirtualPackManager virtualPacks) {
        this.runtime = runtime;
        this.virtualPacks = virtualPacks;
    }

    public void installLuaBindings() {
        LuaTable lc = runtime.luacoreTable();

        // luacore.items
        LuaTable itemsTbl = new LuaTable();
        itemsTbl.rawset("register", LibFunction.create((s, idVal, specVal) -> {
            ContentDefinition.ItemDef def = parseItemDef(LuaUtf8.checkString(idVal), specVal.checkTable());
            registerItemDef(def, specVal.checkTable());
            return LuaUtf8.toLua(def.id());
        }));
        itemsTbl.rawset("modify", LibFunction.create((s, idVal, patchVal) -> {
            String id = ItemSpec.normalizeId(LuaUtf8.checkString(idVal));
            itemModifications.put(id, LuaValueCodec.tableToMap(patchVal.checkTable()));
            return Constants.TRUE;
        }));
        itemsTbl.rawset("list_dynamic", LibFunction.create(s -> {
            LuaTable out = new LuaTable();
            int i = 1;
            for (String id : items.keySet()) {
                if (!nativeBootItems.contains(id)) out.rawset(i++, LuaUtf8.toLua(id));
            }
            return out;
        }));
        lc.rawset("items", itemsTbl);

        // luacore.blocks
        LuaTable blocksTbl = new LuaTable();
        blocksTbl.rawset("register", LibFunction.create((s, idVal, specVal) -> {
            ContentDefinition.BlockDef def = parseBlockDef(LuaUtf8.checkString(idVal), specVal.checkTable());
            registerBlockDef(def, specVal.checkTable());
            return LuaUtf8.toLua(def.id());
        }));
        blocksTbl.rawset("modify", LibFunction.create((s, idVal, patchVal) -> {
            String id = ItemSpec.normalizeId(LuaUtf8.checkString(idVal));
            blockModifications.put(id, LuaValueCodec.tableToMap(patchVal.checkTable()));
            return Constants.TRUE;
        }));
        lc.rawset("blocks", blocksTbl);

        // luacore.entities (Dual-Engine custom mobs, NPCs, bosses, animals, projectiles, vehicles, displays!)
        LuaTable entitiesTbl = new LuaTable();
        entitiesTbl.rawset("register", LibFunction.create((s, idVal, specVal) -> {
            LuaTable raw = specVal.checkTable();
            ContentDefinition.EntityDef def = parseEntityDef(LuaUtf8.checkString(idVal), raw);
            registerEntityDef(def, raw);
            return LuaUtf8.toLua(def.id());
        }));
        entitiesTbl.rawset("list", LibFunction.create(s -> {
            LuaTable out = new LuaTable();
            int i = 1;
            for (var d : allEntities()) out.rawset(i++, LuaUtf8.toLua(d.id()));
            return out;
        }));
        lc.rawset("entities", entitiesTbl);

        // luacore.models (Inline 3D Blockbench `.bbmodel` / `.geo.json` / `.animation.json` / `.json` registration!)
        LuaTable modelsTbl = new LuaTable();
        modelsTbl.rawset("register_bbmodel", LibFunction.create((s, refVal, dataVal) -> {
            String assetPath = normalizeModelAssetPath(LuaUtf8.checkString(refVal), ".bbmodel");
            String raw = LuaUtf8.checkString(dataVal).trim();
            byte[] bytes = raw.startsWith("{")
                    ? raw.getBytes(StandardCharsets.UTF_8)
                    : Base64.getDecoder().decode(raw.replaceAll("\\s+", ""));
            virtualPacks.putAssetBytes(assetPath, bytes);
            return LuaUtf8.toLua(assetPath);
        }));
        modelsTbl.rawset("register_json", LibFunction.create((s, refVal, tblVal) -> {
            String assetPath = normalizeModelAssetPath(LuaUtf8.checkString(refVal), ".json");
            virtualPacks.putAssetJson(assetPath, LuaValueCodec.toJson(tblVal));
            return LuaUtf8.toLua(assetPath);
        }));
        lc.rawset("models", modelsTbl);

        // luacore.fluids
        LuaTable fluidsTbl = new LuaTable();
        fluidsTbl.rawset("register", LibFunction.create((s, idVal, specVal) -> {
            ContentDefinition.FluidDef def = parseFluidDef(LuaUtf8.checkString(idVal), specVal.checkTable());
            fluids.put(def.id(), def);
            recordOwnerContent("fluid", def.id());
            generateFluidAssets(def);
            return LuaUtf8.toLua(def.id());
        }));
        lc.rawset("fluids", fluidsTbl);

        // luacore.effects (with attributes, auto-icon generation/base64/pixels & auto-localization!)
        LuaTable effectsTbl = new LuaTable();
        effectsTbl.rawset("register", LibFunction.create((s, idVal, specVal) -> {
            LuaTable raw = specVal.checkTable();
            ContentDefinition.MobEffectDef def = parseMobEffectDef(LuaUtf8.checkString(idVal), raw);
            mobEffects.put(def.id(), def);
            recordOwnerContent("effect", def.id());
            registerCallbacks(def.id(), raw, List.of("on_tick"));
            generateMobEffectAssets(def, raw);
            return LuaUtf8.toLua(def.id());
        }));
        lc.rawset("effects", effectsTbl);

        // luacore.tool_tiers & luacore.armor_tiers
        LuaTable toolTiersTbl = new LuaTable();
        toolTiersTbl.rawset("register", LibFunction.create((s, idVal, specVal) -> {
            LuaTable t = specVal.checkTable();
            String id = ItemSpec.normalizeId(LuaUtf8.checkString(idVal));
            toolTiers.put(id, new ContentDefinition.ToolTierDef(
                    id,
                    LuaValueCodec.optInt(t, "uses", LuaValueCodec.optInt(t, "durability", 500)),
                    LuaValueCodec.optFloat(t, "speed", 6.0f),
                    LuaValueCodec.optFloat(t, "attack_damage", 2.0f),
                    LuaValueCodec.optInt(t, "enchantment_value", 14),
                    LuaValueCodec.optString(t, "incorrect_blocks_tag", "minecraft:incorrect_for_iron_tool"),
                    LuaValueCodec.optString(t, "repair_ingredient", "#c:ingots/iron")
            ));
            return LuaUtf8.toLua(id);
        }));
        lc.rawset("tool_tiers", toolTiersTbl);

        LuaTable armorTiersTbl = new LuaTable();
        armorTiersTbl.rawset("register", LibFunction.create((s, idVal, specVal) -> {
            LuaTable t = specVal.checkTable();
            String id = ItemSpec.normalizeId(LuaUtf8.checkString(idVal));
            int[] prot = new int[]{2, 5, 6, 2};
            LuaValue protVal = t.rawget("slot_protections");
            if (protVal instanceof LuaTable pt && pt.length() >= 4) {
                for (int i = 0; i < 4; i++) prot[i] = pt.rawget(i + 1).checkInteger();
            }
            armorTiers.put(id, new ContentDefinition.ArmorTierDef(
                    id,
                    LuaValueCodec.optInt(t, "durability_multiplier", 15),
                    prot,
                    LuaValueCodec.optInt(t, "enchantment_value", 12),
                    LuaValueCodec.optString(t, "equip_sound", "minecraft:item.armor.equip_iron"),
                    LuaValueCodec.optString(t, "repair_ingredient", "#c:ingots/iron"),
                    LuaValueCodec.optFloat(t, "toughness", 0.0f),
                    LuaValueCodec.optFloat(t, "knockback_resistance", 0.0f)
            ));
            return LuaUtf8.toLua(id);
        }));
        lc.rawset("armor_tiers", armorTiersTbl);

        // luacore.tabs
        LuaTable tabsTbl = new LuaTable();
        tabsTbl.rawset("register", LibFunction.create((s, idVal, specVal) -> {
            LuaTable t = specVal.checkTable();
            String id = ItemSpec.normalizeId(LuaUtf8.checkString(idVal));
            creativeTabs.put(id, new ContentDefinition.CreativeTabDef(
                    id,
                    LuaValueCodec.optString(t, "name", id),
                    LuaValueCodec.optString(t, "icon", "minecraft:diamond"),
                    LuaValueCodec.toStringList(t.rawget("items"))
            ));
            return LuaUtf8.toLua(id);
        }));
        lc.rawset("tabs", tabsTbl);

        // luacore.menus (100% Zero-Restart!)
        LuaTable menusTbl = new LuaTable();
        menusTbl.rawset("register", LibFunction.create((s, idVal, specVal) -> {
            ContentDefinition.MenuDef def = parseMenuDef(LuaUtf8.checkString(idVal), specVal.checkTable());
            menus.put(def.id(), def);
            recordOwnerContent("menu", def.id());
            registerCallbacks(def.id(), specVal.checkTable(), List.of("on_button", "on_slot_changed", "on_open", "on_close"));
            return LuaUtf8.toLua(def.id());
        }));
        lc.rawset("menus", menusTbl);

        // luacore.portals
        LuaTable portalsTbl = new LuaTable();
        portalsTbl.rawset("register", LibFunction.create((s, idVal, specVal) -> {
            LuaTable t = specVal.checkTable();
            String id = ItemSpec.normalizeId(LuaUtf8.checkString(idVal));
            portals.put(id, new ContentDefinition.PortalDef(
                    id,
                    LuaValueCodec.optString(t, "frame_block", "minecraft:obsidian"),
                    LuaValueCodec.optString(t, "destination", "minecraft:the_nether"),
                    LuaValueCodec.optString(t, "return_dimension", "minecraft:overworld"),
                    LuaValueCodec.optString(t, "ignition_item", "minecraft:flint_and_steel"),
                    TextBridge.parseColorInt(LuaValueCodec.optString(t, "tint", "#8844FF"), 0x8844FF),
                    LuaValueCodec.optBool(t, "flat", false),
                    LuaValueCodec.optString(t, "ambient_sound", "minecraft:block.portal.ambient")
            ));
            recordOwnerContent("portal", id);
            registerCallbacks(id, t, List.of("before_teleport", "after_teleport"));
            return LuaUtf8.toLua(id);
        }));
        lc.rawset("portals", portalsTbl);

        // luacore.textures (Standalone Base64 PNG & ASCII Pixel-Art Virtual Texture API!)
        LuaTable texturesTbl = new LuaTable();
        texturesTbl.rawset("from_base64", LibFunction.create((s, refVal, b64Val) -> {
            String assetPath = TextureDecoder.normalizeTextureAssetPath(LuaUtf8.checkString(refVal));
            try {
                byte[] png = TextureDecoder.decodeBase64Png(LuaUtf8.checkString(b64Val));
                virtualPacks.putAssetBytes(assetPath, png);
                return LuaUtf8.toLua(assetPath);
            } catch (IllegalArgumentException e) {
                throw new LuaError("luacore.textures.from_base64 failed for '" + assetPath + "': " + e.getMessage());
            }
        }));
        texturesTbl.rawset("from_pixels", LibFunction.create((s, refVal, specVal) -> {
            String assetPath = TextureDecoder.normalizeTextureAssetPath(LuaUtf8.checkString(refVal));
            try {
                byte[] png = decodePixelArtTable(specVal.checkTable());
                virtualPacks.putAssetBytes(assetPath, png);
                return LuaUtf8.toLua(assetPath);
            } catch (IllegalArgumentException e) {
                throw new LuaError("luacore.textures.from_pixels failed for '" + assetPath + "': " + e.getMessage());
            }
        }));
        lc.rawset("textures", texturesTbl);

        // luacore.curios / luacore.trinkets (Optional Curios API / Trinkets custom slot registration + auto-icons/lang!)
        LuaTable curiosTbl = new LuaTable();
        curiosTbl.rawset("register_slot", LibFunction.create((s, idVal, specVal) -> {
            LuaTable t = specVal.checkTable();
            String id = LuaUtf8.checkString(idVal).trim().toLowerCase(Locale.ROOT);
            String iconRef = LuaValueCodec.optString(t, "icon", null);
            String displayName = LuaValueCodec.optString(t, "name", null);
            LuaValue b64Icon = t.rawget("icon_base64");
            LuaValue pixIcon = t.rawget("icon_pixels");
            if (b64Icon.isString() || pixIcon instanceof LuaTable) {
                String safeSlotPath = id.replace('/', '_');
                if (iconRef == null || iconRef.isBlank()) {
                    iconRef = "luacore:slot/empty_" + safeSlotPath + "_slot";
                }
                String assetPath = TextureDecoder.normalizeTextureAssetPath(iconRef);
                byte[] png = b64Icon.isString()
                        ? TextureDecoder.decodeBase64Png(LuaUtf8.toJava(b64Icon))
                        : decodePixelArtTable((LuaTable) pixIcon);
                virtualPacks.putAssetBytes(assetPath, png);
            }
            ContentDefinition.CurioSlotDef slotDef = new ContentDefinition.CurioSlotDef(
                    id,
                    displayName,
                    LuaValueCodec.optString(t, "group", LuaValueCodec.optString(t, "trinket_group", null)),
                    LuaValueCodec.optInt(t, "size", LuaValueCodec.optInt(t, "amount", 1)),
                    LuaValueCodec.optInt(t, "order", 100),
                    iconRef,
                    LuaValueCodec.toStringList(t.rawget("entities"))
            );
            curioSlots.put(slotDef.id(), slotDef);
            recordOwnerContent("curio_slot", slotDef.id());
            return LuaUtf8.toLua(slotDef.id());
        }));
        lc.rawset("curios", curiosTbl);
        lc.rawset("trinkets", curiosTbl);
    }

    private static String normalizeModelAssetPath(String rawRef, String defaultExt) {
        String s = rawRef.trim().replace('\\', '/');
        if (s.startsWith("assets/")) return s;
        String ns = LuaCoreConstants.MOD_ID;
        String path = s;
        int colon = s.indexOf(':');
        if (colon > 0) {
            ns = s.substring(0, colon);
            path = s.substring(colon + 1);
        }
        if (!path.startsWith("models/") && !path.startsWith("animations/")) {
            path = "models/" + path;
        }
        if (!path.endsWith(".bbmodel") && !path.endsWith(".json")) {
            path = path + defaultExt;
        }
        return "assets/" + ns + "/" + path;
    }

    public static int computeCustomModelData(String id) {
        CRC32 crc = new CRC32();
        crc.update(ItemSpec.normalizeId(id).getBytes(StandardCharsets.UTF_8));
        return 10_000 + (int) (crc.getValue() % 90_000_000L);
    }

    public boolean shouldRegisterNativelyAtBoot(ContentDefinition.RegistrationMode mode, String serverPluginMode) {
        if (mode == ContentDefinition.RegistrationMode.DYNAMIC) return false;
        if (mode == ContentDefinition.RegistrationMode.NATIVE) return true;
        String cfg = serverPluginMode == null ? "auto" : serverPluginMode.trim().toLowerCase(Locale.ROOT);
        if ("always".equals(cfg)) return false;
        if ("never".equals(cfg)) return true;
        return PlatformServices.INSTANCE.isClientSide();
    }

    public void generateCarrierFallbackModels() {
        List<String> itemTypes = List.of("basic", "sword", "pickaxe", "axe", "shovel", "hoe", "shears",
                "helmet", "chestplate", "leggings", "boots", "bow", "music_disc", "spawn_egg");
        Map<String, List<Map.Entry<Integer, String>>> overridesByType = new LinkedHashMap<>();
        for (String t : itemTypes) overridesByType.put(t, new ArrayList<>());

        for (ContentDefinition.ItemDef def : allItems()) {
            String t = overridesByType.containsKey(def.itemType()) ? def.itemType() : "basic";
            String[] parts = def.id().split(":", 2);
            overridesByType.get(t).add(Map.entry(computeCustomModelData(def.id()), parts[0] + ":item/" + parts[1]));
        }
        for (ContentDefinition.BlockDef bDef : allBlocks()) {
            if (bDef.noItem()) continue;
            String[] parts = bDef.id().split(":", 2);
            overridesByType.get("basic").add(Map.entry(computeCustomModelData(bDef.id()), parts[0] + ":item/" + parts[1]));
        }

        for (String type : itemTypes) {
            JsonObject model = new JsonObject();
            if ("spawn_egg".equals(type)) {
                // `minecraft:item/template_spawn_egg` is a parent model (not a PNG texture!)
                model.addProperty("parent", "minecraft:item/template_spawn_egg");
            } else {
                model.addProperty("parent", isHandheldType(type) ? "minecraft:item/handheld" : "minecraft:item/generated");
                JsonObject textures = new JsonObject();
                textures.addProperty("layer0", "minecraft:item/nether_star");
                model.add("textures", textures);
            }

            List<Map.Entry<Integer, String>> ovs = overridesByType.get(type);
            if (!ovs.isEmpty()) {
                ovs.sort(Comparator.comparingInt(Map.Entry::getKey));
                JsonArray arr = new JsonArray();
                for (var ov : ovs) {
                    JsonObject entry = new JsonObject();
                    JsonObject pred = new JsonObject();
                    pred.addProperty("custom_model_data", ov.getKey());
                    entry.add("predicate", pred);
                    entry.addProperty("model", ov.getValue());
                    arr.add(entry);
                }
                model.add("overrides", arr);
            }
            virtualPacks.putAssetJson("assets/luacore/models/item/dynamic_" + type + ".json", model);
        }
        for (String bType : List.of("solid", "cutout", "translucent", "no_collision", "cardinal")) {
            JsonObject bs = new JsonObject();
            JsonArray mp = new JsonArray();
            JsonObject part = new JsonObject();
            JsonObject apply = new JsonObject();
            apply.addProperty("model", "minecraft:block/iron_block");
            part.add("apply", apply);
            mp.add(part);
            bs.add("multipart", mp);
            virtualPacks.putAssetJson("assets/luacore/blockstates/dynamic_block_" + bType + ".json", bs);
        }
        // Portal carrier blockstate & model
        JsonObject portalBs = new JsonObject();
        JsonObject portalVars = new JsonObject();
        JsonObject pv = new JsonObject();
        pv.addProperty("model", "minecraft:block/nether_portal_ns");
        portalVars.add("", pv);
        portalBs.add("variants", portalVars);
        virtualPacks.putAssetJson("assets/luacore/blockstates/dynamic_portal.json", portalBs);
    }

    public void generateEntityBiomeSpawns() {
        for (ContentDefinition.EntityDef def : entities.values()) {
            if (def.biomeSpawns().isEmpty()) continue;
            if (!BuiltInRegistries.ENTITY_TYPE.containsKey(LuaCoreConstants.parseId(def.id()))) {
                continue;
            }
            String[] parts = def.id().split(":", 2);
            int idx = 0;
            for (ContentDefinition.BiomeSpawnDef sp : def.biomeSpawns()) {
                // Split multi-#tag biome lists safely into valid NeoForge 1.21.1 HolderSet JSONs!
                for (JsonElement biomeSet : WorldgenCompiler.splitSafeBiomeHolderSets(sp.biomes())) {
                    JsonObject mod = new JsonObject();
                    mod.addProperty("type", "neoforge:add_spawns");
                    mod.add("biomes", biomeSet);
                    JsonObject spawner = new JsonObject();
                    spawner.addProperty("type", def.id());
                    spawner.addProperty("weight", sp.weight());
                    spawner.addProperty("minCount", sp.minCount());
                    spawner.addProperty("maxCount", sp.maxCount());
                    mod.add("spawners", spawner);
                    virtualPacks.putDataJson("data/" + parts[0] + "/neoforge/biome_modifier/spawn_" + parts[1] + "_" + idx++ + ".json", mod);
                }
            }
        }
    }

    public void generateBlockLootTables() {
        for (ContentDefinition.BlockDef def : blocks.values()) {
            if (def.noDrops() || def.noItem()) continue;
            if (!BuiltInRegistries.BLOCK.containsKey(LuaCoreConstants.parseId(def.id()))) continue;
            String[] parts = def.id().split(":", 2);
            JsonObject loot = new JsonObject();
            loot.addProperty("type", "minecraft:block");
            JsonArray pools = new JsonArray();
            JsonObject pool = new JsonObject();
            pool.addProperty("rolls", 1.0);
            pool.addProperty("bonus_rolls", 0.0);
            JsonArray entries = new JsonArray();
            JsonObject entry = new JsonObject();
            entry.addProperty("type", "minecraft:item");
            entry.addProperty("name", def.id());
            entries.add(entry);
            pool.add("entries", entries);
            JsonArray conditions = new JsonArray();
            JsonObject cond = new JsonObject();
            cond.addProperty("condition", "minecraft:survives_explosion");
            conditions.add(cond);
            pool.add("conditions", conditions);
            pools.add(pool);
            loot.add("pools", pools);
            virtualPacks.putDataJson("data/" + parts[0] + "/loot_table/blocks/" + parts[1] + ".json", loot);
        }
    }

    public void finishBootPhase() { this.bootPhase = false; }
    public boolean isBootPhase() { return bootPhase; }

    public void markNativeBootItem(String id) { nativeBootItems.add(ItemSpec.normalizeId(id)); }
    public void markNativeBootBlock(String id) { nativeBootBlocks.add(ItemSpec.normalizeId(id)); }
    public void markNativeBootEntity(String id) { nativeBootEntities.add(ItemSpec.normalizeId(id)); }
    public boolean isNativeBootItem(String id) { return nativeBootItems.contains(ItemSpec.normalizeId(id)); }
    public boolean isNativeBootBlock(String id) { return nativeBootBlocks.contains(ItemSpec.normalizeId(id)); }
    public boolean isNativeBootEntity(String id) { return nativeBootEntities.contains(ItemSpec.normalizeId(id)); }

    public Set<String> allNativeBootIds() {
        Set<String> all = new HashSet<>(nativeBootItems);
        all.addAll(nativeBootBlocks);
        all.addAll(nativeBootEntities);
        return all;
    }

    /**
     * Removes dynamic-only (non-boot-native) definitions when switching world mod scopes or isolating a foreign LAN session.
     */
    public void clearDynamicOnlyDefinitions() {
        items.keySet().removeIf(id -> !nativeBootItems.contains(id));
        blocks.keySet().removeIf(id -> !nativeBootBlocks.contains(id));
        entities.keySet().removeIf(id -> !nativeBootEntities.contains(id));
        menus.clear();
        portals.clear();
    }

    public Collection<ContentDefinition.ItemDef> allItems() {
        if (remoteItems.isEmpty()) return Collections.unmodifiableCollection(items.values());
        Map<String, ContentDefinition.ItemDef> merged = new LinkedHashMap<>(items);
        merged.putAll(remoteItems);
        return Collections.unmodifiableCollection(merged.values());
    }

    public Collection<ContentDefinition.BlockDef> allBlocks() {
        if (remoteBlocks.isEmpty()) return Collections.unmodifiableCollection(blocks.values());
        Map<String, ContentDefinition.BlockDef> merged = new LinkedHashMap<>(blocks);
        merged.putAll(remoteBlocks);
        return Collections.unmodifiableCollection(merged.values());
    }

    public Collection<ContentDefinition.EntityDef> allEntities() {
        if (remoteEntities.isEmpty()) return Collections.unmodifiableCollection(entities.values());
        Map<String, ContentDefinition.EntityDef> merged = new LinkedHashMap<>(entities);
        merged.putAll(remoteEntities);
        return Collections.unmodifiableCollection(merged.values());
    }

    public Collection<ContentDefinition.FluidDef> allFluids() { return Collections.unmodifiableCollection(fluids.values()); }
    public Collection<ContentDefinition.MobEffectDef> allMobEffects() { return Collections.unmodifiableCollection(mobEffects.values()); }
    public Collection<ContentDefinition.CreativeTabDef> allCreativeTabs() { return Collections.unmodifiableCollection(creativeTabs.values()); }
    public Collection<ContentDefinition.CurioSlotDef> allCurioSlots() { return Collections.unmodifiableCollection(curioSlots.values()); }

    /**
     * Generates Curios (NeoForge) and Trinkets (Fabric) item tags, slot validators (`luacore:dynamic_curio`),
     * and player entity slot bindings cleanly into LuaCore's virtual datapack!
     */
    public void generateCurioDatapacks(com.luacore.mc.data.TagEngine tagEngine) {
        Set<String> usedCuriosSlots = new LinkedHashSet<>();
        Set<String> usedTrinketSlots = new LinkedHashSet<>();

        for (ContentDefinition.CurioSlotDef sDef : curioSlots.values()) {
            usedCuriosSlots.add(sDef.id());
            String[] pair = ContentDefinition.CurioDef.mapToTrinketSlotPair(
                    sDef.trinketGroup() != null && !sDef.id().contains("/")
                            ? sDef.trinketGroup() + "/" + sDef.id()
                            : sDef.id());
            usedTrinketSlots.add(pair[0] + "/" + pair[1]);
        }

        for (ContentDefinition.ItemDef item : allItems()) {
            ContentDefinition.CurioDef curio = item.curio();
            if (curio == null) continue;
            boolean isNative = BuiltInRegistries.ITEM.containsKey(LuaCoreConstants.parseId(item.id()));
            for (String rawSlot : curio.slots()) {
                String cSlot = rawSlot.contains("/") ? rawSlot.substring(rawSlot.indexOf('/') + 1) : rawSlot;
                usedCuriosSlots.add(cSlot);
                String[] tPair = ContentDefinition.CurioDef.mapToTrinketSlotPair(rawSlot);
                String tKey = tPair[0] + "/" + tPair[1];
                usedTrinketSlots.add(tKey);

                if (isNative && tagEngine != null) {
                    tagEngine.addDirect("item", "curios:" + cSlot, item.id());
                    tagEngine.addDirect("item", "trinkets:" + tKey, item.id());
                }
            }
        }

        if (usedCuriosSlots.isEmpty() && usedTrinketSlots.isEmpty()) return;

        // 1. NeoForge Curios slot definitions (adds `luacore:dynamic_curio` validator so dynamic items work zero-restart!)
        Set<String> customSlotIconSprites = new LinkedHashSet<>();
        for (String slotId : usedCuriosSlots) {
            JsonObject slotJson = new JsonObject();
            ContentDefinition.CurioSlotDef custom = curioSlots.get(slotId);
            if (custom != null) {
                slotJson.addProperty("size", custom.size());
                slotJson.addProperty("order", custom.order());
                if (custom.icon() != null && !custom.icon().isBlank()) {
                    String spriteId = normalizeSlotIconId(custom.icon());
                    slotJson.addProperty("icon", spriteId);
                    customSlotIconSprites.add(spriteId);
                }
            }
            JsonArray validators = new JsonArray();
            validators.add("curios:tag");
            validators.add("luacore:dynamic_curio");
            slotJson.add("validators", validators);
            virtualPacks.putDataJson("data/luacore/curios/slots/" + slotId + ".json", slotJson);
        }
        // Auto-stitch custom Curios slot icons into the `minecraft:blocks` atlas so Curios renders any path
        // (e.g. `gui/slot_battery`, `slot/...`) without requiring modders to author `atlases/blocks.json`!
        if (!customSlotIconSprites.isEmpty()) {
            JsonObject atlas = new JsonObject();
            JsonArray sources = new JsonArray();
            for (String sprite : customSlotIconSprites) {
                JsonObject src = new JsonObject();
                src.addProperty("type", "single");
                src.addProperty("resource", sprite);
                sources.add(src);
            }
            atlas.add("sources", sources);
            virtualPacks.putAssetJson("assets/minecraft/atlases/blocks.json", atlas);
        }
        // Group Curios entity->slots bindings honoring custom `entities = { ... }` on each slot!
        Map<List<String>, List<String>> curiosEntitiesToSlots = new LinkedHashMap<>();
        for (String slotId : usedCuriosSlots) {
            ContentDefinition.CurioSlotDef custom = curioSlots.get(slotId);
            List<String> ents = new ArrayList<>();
            if (custom != null && !custom.entities().isEmpty()) {
                for (String ent : custom.entities()) {
                    ents.add("minecraft:player".equals(ent) ? "player" : ent);
                }
            } else {
                ents.add("player");
            }
            curiosEntitiesToSlots.computeIfAbsent(ents, k -> new ArrayList<>()).add(slotId);
        }
        int entFileIdx = 0;
        for (Map.Entry<List<String>, List<String>> entry : curiosEntitiesToSlots.entrySet()) {
            JsonObject curiosEnt = new JsonObject();
            JsonArray entArr = new JsonArray();
            entry.getKey().forEach(entArr::add);
            curiosEnt.add("entities", entArr);
            JsonArray slotArr = new JsonArray();
            entry.getValue().forEach(slotArr::add);
            curiosEnt.add("slots", slotArr);
            String fname = entFileIdx == 0 ? "luacore_slots.json" : ("luacore_slots_" + entFileIdx + ".json");
            virtualPacks.putDataJson("data/luacore/curios/entities/" + fname, curiosEnt);
            entFileIdx++;
        }

        // 2. Fabric Trinkets slot definitions & player entity bindings
        for (String tKey : usedTrinketSlots) {
            String[] parts = tKey.split("/", 2);
            if (parts.length != 2) continue;
            JsonObject tSlot = new JsonObject();
            ContentDefinition.CurioSlotDef custom = curioSlots.get(parts[1]);
            if (custom != null) {
                tSlot.addProperty("amount", custom.size());
                if (custom.icon() != null && !custom.icon().isBlank()) {
                    tSlot.addProperty("icon", normalizeSlotIconId(custom.icon()));
                }
            }
            JsonArray preds = new JsonArray();
            preds.add("trinkets:tag");
            preds.add("luacore:dynamic_curio");
            tSlot.add("validator_predicates", preds);
            virtualPacks.putDataJson("data/trinkets/slots/" + parts[0] + "/" + parts[1] + ".json", tSlot);
        }
        JsonObject trinketsEnt = new JsonObject();
        JsonArray tEnts = new JsonArray();
        tEnts.add("player");
        trinketsEnt.add("entities", tEnts);
        JsonArray tSlots = new JsonArray();
        usedTrinketSlots.forEach(tSlots::add);
        trinketsEnt.add("slots", tSlots);
        virtualPacks.putDataJson("data/trinkets/entities/luacore.json", trinketsEnt);
    }

    /**
     * Normalizes a Curios/Trinkets slot icon reference to canonical `namespace:path`
     * (without `textures/` prefix or `.png` suffix), since both Trinkets (`textures/<path>.png`)
     * and Curios expect the stripped resource ID.
     */
    private static String normalizeSlotIconId(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String s = raw.trim().replace('\\', '/');
        String ns = LuaCoreConstants.MOD_ID;
        String path = s;
        int colon = s.indexOf(':');
        if (colon > 0) {
            ns = s.substring(0, colon);
            path = s.substring(colon + 1);
        }
        if (path.startsWith("textures/")) {
            path = path.substring("textures/".length());
        }
        if (path.endsWith(".png")) {
            path = path.substring(0, path.length() - 4);
        }
        return ns + ":" + path;
    }
    public Optional<ContentDefinition.ToolTierDef> getToolTier(String id) {
        if (id == null) return Optional.empty();
        ContentDefinition.ToolTierDef exact = toolTiers.get(ItemSpec.normalizeId(id));
        if (exact != null) return Optional.of(exact);
        return Optional.ofNullable(toolTiers.get(id));
    }
    public Optional<ContentDefinition.ArmorTierDef> getArmorTier(String id) {
        if (id == null) return Optional.empty();
        ContentDefinition.ArmorTierDef exact = armorTiers.get(ItemSpec.normalizeId(id));
        if (exact != null) return Optional.of(exact);
        return Optional.ofNullable(armorTiers.get(id));
    }

    public Collection<ContentDefinition.MenuDef> allMenus() {
        if (remoteMenus.isEmpty()) return Collections.unmodifiableCollection(menus.values());
        Map<String, ContentDefinition.MenuDef> merged = new LinkedHashMap<>(menus);
        merged.putAll(remoteMenus);
        return Collections.unmodifiableCollection(merged.values());
    }

    public Collection<ContentDefinition.PortalDef> allPortals() {
        if (remotePortals.isEmpty()) return Collections.unmodifiableCollection(portals.values());
        Map<String, ContentDefinition.PortalDef> merged = new LinkedHashMap<>(portals);
        merged.putAll(remotePortals);
        return Collections.unmodifiableCollection(merged.values());
    }

    public Optional<ContentDefinition.ItemDef> getItemDef(String id) {
        String norm = ItemSpec.normalizeId(id);
        ContentDefinition.ItemDef r = remoteItems.get(norm);
        return Optional.ofNullable(r != null ? r : items.get(norm));
    }

    public Optional<ContentDefinition.BlockDef> getBlockDef(String id) {
        String norm = ItemSpec.normalizeId(id);
        ContentDefinition.BlockDef r = remoteBlocks.get(norm);
        return Optional.ofNullable(r != null ? r : blocks.get(norm));
    }

    public Optional<ContentDefinition.EntityDef> getEntityDef(String id) {
        String norm = ItemSpec.normalizeId(id);
        ContentDefinition.EntityDef r = remoteEntities.get(norm);
        return Optional.ofNullable(r != null ? r : entities.get(norm));
    }

    public Optional<ContentDefinition.MenuDef> getMenuDef(String id) {
        String norm = ItemSpec.normalizeId(id);
        ContentDefinition.MenuDef r = remoteMenus.get(norm);
        return Optional.ofNullable(r != null ? r : menus.get(norm));
    }

    public Optional<ContentDefinition.PortalDef> getPortalDef(String id) {
        String norm = ItemSpec.normalizeId(id);
        ContentDefinition.PortalDef r = remotePortals.get(norm);
        return Optional.ofNullable(r != null ? r : portals.get(norm));
    }

    public boolean hasRemoteDefinitions() {
        return !remoteItems.isEmpty() || !remoteBlocks.isEmpty() || !remoteEntities.isEmpty()
                || !remoteMenus.isEmpty() || !remotePortals.isEmpty();
    }

    public void applyRemoteSnapshotJson(String json) {
        remoteItems.clear();
        remoteBlocks.clear();
        remoteEntities.clear();
        remoteMenus.clear();
        remotePortals.clear();
        if (json == null || json.isBlank()) return;
        try {
            JsonObject root = GSON.fromJson(json, JsonObject.class);
            if (root == null) return;
            if (root.has("items")) {
                List<ContentDefinition.ItemDef> list = GSON.fromJson(root.get("items"), ITEM_LIST_TYPE);
                if (list != null) list.forEach(d -> remoteItems.put(ItemSpec.normalizeId(d.id()), d));
            }
            if (root.has("blocks")) {
                List<ContentDefinition.BlockDef> list = GSON.fromJson(root.get("blocks"), BLOCK_LIST_TYPE);
                if (list != null) list.forEach(d -> remoteBlocks.put(ItemSpec.normalizeId(d.id()), d));
            }
            if (root.has("entities")) {
                List<ContentDefinition.EntityDef> list = GSON.fromJson(root.get("entities"), ENTITY_LIST_TYPE);
                if (list != null) list.forEach(d -> remoteEntities.put(ItemSpec.normalizeId(d.id()), d));
            }
            if (root.has("menus")) {
                List<ContentDefinition.MenuDef> list = GSON.fromJson(root.get("menus"), MENU_LIST_TYPE);
                if (list != null) list.forEach(d -> remoteMenus.put(ItemSpec.normalizeId(d.id()), d));
            }
            if (root.has("portals")) {
                List<ContentDefinition.PortalDef> list = GSON.fromJson(root.get("portals"), PORTAL_LIST_TYPE);
                if (list != null) list.forEach(d -> remotePortals.put(ItemSpec.normalizeId(d.id()), d));
            }
            generateCarrierFallbackModels();
            LuaCoreConstants.LOG.info("[ServerSync] Loaded remote definitions: {} items, {} blocks, {} entities, {} menus, {} portals.",
                    remoteItems.size(), remoteBlocks.size(), remoteEntities.size(), remoteMenus.size(), remotePortals.size());
        } catch (Exception e) {
            LuaCoreConstants.LOG.warn("[ServerSync] Failed parsing remote content snapshot: {}", e.getMessage());
        }
    }

    public void clearRemoteDefinitions() {
        remoteItems.clear();
        remoteBlocks.clear();
        remoteEntities.clear();
        remoteMenus.clear();
        remotePortals.clear();
        generateCarrierFallbackModels();
    }

    public Map<String, Map<String, Object>> itemModifications() { return itemModifications; }
    public Map<String, Map<String, Object>> blockModifications() { return blockModifications; }

    public ItemStack createDynamicItemStack(String id, int count) {
        String norm = ItemSpec.normalizeId(id);
        ContentDefinition.ItemDef def = getItemDef(norm).orElse(null);
        if (def != null) {
            Item carrier = LuaCoreDataComponents.carrierItemFor(def.itemType());
            if (carrier == null) return ItemStack.EMPTY;
            ItemStack stack = new ItemStack(carrier, Math.max(1, count));
            ResourceLocation rl = LuaCoreConstants.parseId(norm);
            if (LuaCoreDataComponents.DYNAMIC_ID != null) {
                stack.set(LuaCoreDataComponents.DYNAMIC_ID, rl);
            }
            stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(computeCustomModelData(norm)));
            applyItemDefComponents(stack, def);
            return stack;
        }
        ContentDefinition.BlockDef bDef = getBlockDef(norm).orElse(null);
        if (bDef != null) {
            Item carrier = LuaCoreDataComponents.carrierItemFor("basic");
            if (carrier == null) return ItemStack.EMPTY;
            ItemStack stack = new ItemStack(carrier, Math.max(1, count));
            if (LuaCoreDataComponents.DYNAMIC_ID != null) {
                stack.set(LuaCoreDataComponents.DYNAMIC_ID, LuaCoreConstants.parseId(norm));
            }
            stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(computeCustomModelData(norm)));
            if (bDef.displayName() != null && !bDef.displayName().isBlank()) {
                stack.set(DataComponents.ITEM_NAME, TextBridge.parseMiniString(bDef.displayName()));
            }
            return stack;
        }
        return ItemStack.EMPTY;
    }

    public ItemStack migrateStackIfPromoted(ItemStack stack) {
        if (stack.isEmpty() || LuaCoreDataComponents.DYNAMIC_ID == null) {
            return stack;
        }
        ResourceLocation dynId = stack.get(LuaCoreDataComponents.DYNAMIC_ID);
        if (dynId == null || !BuiltInRegistries.ITEM.containsKey(dynId)) {
            return stack;
        }
        Item nativeItem = BuiltInRegistries.ITEM.get(dynId);
        ItemStack promoted = new ItemStack(nativeItem, stack.getCount());
        promoted.applyComponents(stack.getComponentsPatch());
        promoted.remove(LuaCoreDataComponents.DYNAMIC_ID);
        return promoted;
    }

    public void applyItemDefComponents(ItemStack stack, ContentDefinition.ItemDef def) {
        if (def.displayName() != null && !def.displayName().isBlank()) {
            stack.set(DataComponents.ITEM_NAME, TextBridge.parseMiniString(def.displayName()));
        }
        int dur = resolveItemDurability(def);
        if (def.maxStackSize() != 64 && dur <= 0) {
            stack.set(DataComponents.MAX_STACK_SIZE, def.maxStackSize());
        }
        if (dur > 0) {
            stack.set(DataComponents.MAX_STACK_SIZE, 1);
            stack.set(DataComponents.MAX_DAMAGE, dur);
        }
        if (def.glow()) {
            stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        }
        if (def.fireResistant()) {
            stack.set(DataComponents.FIRE_RESISTANT, net.minecraft.util.Unit.INSTANCE);
        }
        stack.set(DataComponents.RARITY, parseRarity(def.rarity()));
        if (!def.tooltips().isEmpty()) {
            List<Component> lines = def.tooltips().stream().map(line -> (Component) TextBridge.parseMiniString(line)).toList();
            stack.set(DataComponents.LORE, new ItemLore(lines));
        }
        if (def.food() != null) {
            stack.set(DataComponents.FOOD, buildFoodProperties(def.food()));
        }
        ItemAttributeModifiers attrMods = buildItemAttributes(def);
        if (attrMods != null) {
            stack.set(DataComponents.ATTRIBUTE_MODIFIERS, attrMods);
        }
        Tool toolComp = buildToolComponent(def);
        if (toolComp != null) {
            stack.set(DataComponents.TOOL, toolComp);
        }
    }

    public Item.Properties buildNativeItemProperties(ContentDefinition.ItemDef def) {
        Item.Properties props = new Item.Properties().rarity(parseRarity(def.rarity()));
        int dur = resolveItemDurability(def);
        if (dur > 0) {
            props.durability(dur);
        } else {
            props.stacksTo(def.maxStackSize());
        }
        if (def.fireResistant()) {
            props.fireResistant();
        }
        if (def.containerItem() != null && !def.containerItem().isBlank()) {
            ResourceLocation crRl = LuaCoreConstants.parseId(ItemSpec.normalizeId(def.containerItem()));
            if (BuiltInRegistries.ITEM.containsKey(crRl)) {
                props.craftRemainder(BuiltInRegistries.ITEM.get(crRl));
            }
        }
        if (def.food() != null) {
            props.food(buildFoodProperties(def.food()));
        }
        ItemAttributeModifiers attrMods = buildItemAttributes(def);
        if (attrMods != null) {
            props.attributes(attrMods);
        }
        Tool toolComp = buildToolComponent(def);
        if (toolComp != null) {
            props.component(DataComponents.TOOL, toolComp);
        }
        return props;
    }

    private FoodProperties buildFoodProperties(ContentDefinition.FoodDef fd) {
        FoodProperties.Builder fb = new FoodProperties.Builder()
                .nutrition(fd.nutrition())
                .saturationModifier(fd.saturation());
        if (fd.alwaysEdible()) fb.alwaysEdible();
        if (fd.fastToEat()) fb.fast();
        for (ContentDefinition.MobEffectChance eff : fd.effects()) {
            ResourceLocation rl = LuaCoreConstants.parseId(eff.effectId());
            BuiltInRegistries.MOB_EFFECT.getHolder(rl).ifPresent(holder ->
                    fb.effect(new MobEffectInstance(holder, Math.max(1, eff.durationTicks()), Math.max(0, eff.amplifier())),
                            Math.max(0f, Math.min(1f, eff.probability()))));
        }
        return fb.build();
    }

    private int resolveItemDurability(ContentDefinition.ItemDef def) {
        if (def.durability() > 0) return def.durability();
        String t = def.itemType();
        if (isHandheldType(t)) {
            Optional<ContentDefinition.ToolTierDef> custom = getToolTier(def.tier());
            if (custom.isPresent()) return custom.get().uses();
            return switch (def.tier() == null ? "iron" : def.tier().toLowerCase(Locale.ROOT)) {
                case "wood" -> 59;
                case "stone" -> 131;
                case "gold" -> 32;
                case "diamond" -> 1561;
                case "netherite" -> 2031;
                default -> 250;
            };
        }
        int baseArmor = switch (t) {
            case "helmet" -> 11;
            case "chestplate" -> 16;
            case "leggings" -> 15;
            case "boots" -> 13;
            default -> 0;
        };
        if (baseArmor > 0) {
            int mult = getArmorTier(def.tier()).map(ContentDefinition.ArmorTierDef::durabilityMultiplier).orElse(15);
            return baseArmor * mult;
        }
        return 0;
    }

    private Tool buildToolComponent(ContentDefinition.ItemDef def) {
        String t = def.itemType();
        float speed = getToolTier(def.tier()).map(ContentDefinition.ToolTierDef::speed).orElseGet(() ->
                switch (def.tier() == null ? "iron" : def.tier().toLowerCase(Locale.ROOT)) {
                    case "wood" -> 2.0f;
                    case "stone" -> 4.0f;
                    case "gold" -> 12.0f;
                    case "diamond" -> 8.0f;
                    case "netherite" -> 9.0f;
                    default -> 6.0f;
                });
        return switch (t) {
            case "pickaxe" -> new Tool(List.of(Tool.Rule.minesAndDrops(BlockTags.MINEABLE_WITH_PICKAXE, speed)), 1.0f, 1);
            case "axe" -> new Tool(List.of(Tool.Rule.minesAndDrops(BlockTags.MINEABLE_WITH_AXE, speed)), 1.0f, 1);
            case "shovel" -> new Tool(List.of(Tool.Rule.minesAndDrops(BlockTags.MINEABLE_WITH_SHOVEL, speed)), 1.0f, 1);
            case "hoe" -> new Tool(List.of(Tool.Rule.minesAndDrops(BlockTags.MINEABLE_WITH_HOE, speed)), 1.0f, 1);
            case "paxel" -> new Tool(List.of(
                    Tool.Rule.minesAndDrops(BlockTags.MINEABLE_WITH_PICKAXE, speed),
                    Tool.Rule.minesAndDrops(BlockTags.MINEABLE_WITH_AXE, speed),
                    Tool.Rule.minesAndDrops(BlockTags.MINEABLE_WITH_SHOVEL, speed)), 1.0f, 1);
            case "sword" -> new Tool(List.of(Tool.Rule.overrideSpeed(BlockTags.SWORD_EFFICIENT, 1.5f)), 1.0f, 2);
            case "shears" -> new Tool(List.of(
                    Tool.Rule.minesAndDrops(BlockTags.LEAVES, 15.0f),
                    Tool.Rule.overrideSpeed(BlockTags.WOOL, 5.0f)), 1.0f, 1);
            default -> null;
        };
    }

    private ItemAttributeModifiers buildItemAttributes(ContentDefinition.ItemDef def) {
        ItemAttributeModifiers.Builder builder = ItemAttributeModifiers.builder();
        boolean addedAny = false;
        String t = def.itemType();

        if (isHandheldType(t)) {
            double tierBonus = getToolTier(def.tier()).map(tt -> (double) tt.attackDamageBonus()).orElse(0.0);
            double dmg = def.attackDamage() > 0 ? def.attackDamage() : (defaultAttackDamage(t) + tierBonus);
            double spd = def.attackSpeed() != 0 ? def.attackSpeed() : defaultAttackSpeed(t);
            builder.add(Attributes.ATTACK_DAMAGE,
                    new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, Math.max(0.0, dmg - 1.0), AttributeModifier.Operation.ADD_VALUE),
                    EquipmentSlotGroup.MAINHAND);
            builder.add(Attributes.ATTACK_SPEED,
                    new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, spd, AttributeModifier.Operation.ADD_VALUE),
                    EquipmentSlotGroup.MAINHAND);
            addedAny = true;
        }

        EquipmentSlotGroup armorGroup = switch (t) {
            case "helmet" -> EquipmentSlotGroup.HEAD;
            case "chestplate" -> EquipmentSlotGroup.CHEST;
            case "leggings" -> EquipmentSlotGroup.LEGS;
            case "boots" -> EquipmentSlotGroup.FEET;
            default -> null;
        };
        if (armorGroup != null) {
            int slotIdx = switch (t) {
                case "boots" -> 0;
                case "leggings" -> 1;
                case "chestplate" -> 2;
                default -> 3;
            };
            Optional<ContentDefinition.ArmorTierDef> at = getArmorTier(def.tier());
            double armor = at.map(a -> (double) a.slotProtections()[slotIdx]).orElseGet(() -> switch (t) {
                case "helmet", "boots" -> 3.0;
                case "leggings" -> 6.0;
                case "chestplate" -> 8.0;
                default -> 2.0;
            });
            builder.add(Attributes.ARMOR,
                    new AttributeModifier(LuaCoreConstants.id("armor_" + t), armor, AttributeModifier.Operation.ADD_VALUE),
                    armorGroup);
            if (at.isPresent() && at.get().toughness() > 0f) {
                builder.add(Attributes.ARMOR_TOUGHNESS,
                        new AttributeModifier(LuaCoreConstants.id("toughness_" + t), at.get().toughness(), AttributeModifier.Operation.ADD_VALUE),
                        armorGroup);
            }
            if (at.isPresent() && at.get().knockbackResistance() > 0f) {
                builder.add(Attributes.KNOCKBACK_RESISTANCE,
                        new AttributeModifier(LuaCoreConstants.id("kb_res_" + t), at.get().knockbackResistance(), AttributeModifier.Operation.ADD_VALUE),
                        armorGroup);
            }
            addedAny = true;
        }

        // Custom attribute modifiers declared in `attributes = { ... }`!
        for (int i = 0; i < def.attributes().size(); i++) {
            ContentDefinition.AttributeModDef am = def.attributes().get(i);
            ResourceLocation attrRl = LuaCoreConstants.parseId(am.attributeId());
            var holderOpt = BuiltInRegistries.ATTRIBUTE.getHolder(attrRl);
            if (holderOpt.isPresent()) {
                ResourceLocation modId = am.modifierId() != null && !am.modifierId().isBlank()
                        ? LuaCoreConstants.parseId(am.modifierId())
                        : LuaCoreConstants.id("custom_attr_" + i);
                AttributeModifier.Operation op = switch (am.operation()) {
                    case "add_multiplied_base", "multiply_base" -> AttributeModifier.Operation.ADD_MULTIPLIED_BASE;
                    case "add_multiplied_total", "multiply_total" -> AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
                    default -> AttributeModifier.Operation.ADD_VALUE;
                };
                EquipmentSlotGroup grp = switch (am.slot()) {
                    case "offhand" -> EquipmentSlotGroup.OFFHAND;
                    case "head", "helmet" -> EquipmentSlotGroup.HEAD;
                    case "chest", "chestplate" -> EquipmentSlotGroup.CHEST;
                    case "legs", "leggings" -> EquipmentSlotGroup.LEGS;
                    case "feet", "boots" -> EquipmentSlotGroup.FEET;
                    case "armor" -> EquipmentSlotGroup.ARMOR;
                    case "any" -> EquipmentSlotGroup.ANY;
                    default -> EquipmentSlotGroup.MAINHAND;
                };
                builder.add(holderOpt.get(), new AttributeModifier(modId, am.amount(), op), grp);
                addedAny = true;
            }
        }
        return addedAny ? builder.build() : null;
    }

    private static double defaultAttackDamage(String type) {
        return switch (type) {
            case "sword" -> 7.0;
            case "axe" -> 9.0;
            case "paxel" -> 8.0;
            case "pickaxe" -> 5.0;
            case "shovel" -> 4.5;
            default -> 2.0;
        };
    }

    private static double defaultAttackSpeed(String type) {
        return switch (type) {
            case "sword" -> -2.4;
            case "axe" -> -3.0;
            case "paxel" -> -2.6;
            case "pickaxe" -> -2.8;
            case "shovel" -> -3.0;
            default -> -2.0;
        };
    }

    public BlockBehaviour.Properties buildNativeBlockProperties(ContentDefinition.BlockDef def) {
        BlockBehaviour.Properties props = BlockBehaviour.Properties.of()
                .mapColor(parseMapColor(def.mapColor()))
                .sound(parseSoundType(def.soundType()))
                .strength(def.unbreakable() ? -1.0f : def.hardness(), def.unbreakable() ? 3_600_000.0f : def.resistance())
                .friction(def.friction() > 0 ? def.friction() : 0.6f)
                .speedFactor(def.speedFactor() > 0 ? def.speedFactor() : 1.0f)
                .jumpFactor(def.jumpFactor() > 0 ? def.jumpFactor() : 1.0f)
                .lightLevel(state -> def.light());
        if (def.requiresTool()) props.requiresCorrectToolForDrops();
        if (def.noCollision()) props.noCollission();
        if (!def.opaque() || (def.model3d() != null && !def.model3d().isBlank())) props.noOcclusion();
        if (def.randomlyTicking() || "crop".equals(def.blockType())) props.randomTicks();
        if (def.noDrops()) props.noLootTable();
        if (!def.redstoneConductor()) props.isRedstoneConductor((st, level, pos) -> false);
        return props;
    }

    public String serializeDynamicSnapshotJson() {
        JsonObject root = new JsonObject();
        root.add("items", GSON.toJsonTree(items.values()));
        root.add("blocks", GSON.toJsonTree(blocks.values()));
        root.add("entities", GSON.toJsonTree(entities.values()));
        root.add("menus", GSON.toJsonTree(menus.values()));
        root.add("portals", GSON.toJsonTree(portals.values()));
        return GSON.toJson(root);
    }

    private void registerItemDef(ContentDefinition.ItemDef def, LuaTable rawTable) throws LuaError {
        items.put(def.id(), def);
        recordOwnerContent(def.mode() == ContentDefinition.RegistrationMode.DYNAMIC ? "dynamic_item" : "item", def.id());
        registerCallbacks(def.id(), rawTable, List.of(
                "on_use", "on_finish_using", "on_release_using", "on_hurt_enemy", "on_mine_block", "on_eat"
        ));
        LuaValue curioVal = rawTable.rawget("curio");
        if (curioVal.isNil()) curioVal = rawTable.rawget("trinket");
        if (curioVal instanceof LuaTable ct) {
            ScriptSide side = runtime.activeLoadingSide();
            String loc = runtime.activeChunkName();
            registerNamedCallback(def.id(), "curio_tick", ct.rawget("on_tick"), side, loc);
            registerNamedCallback(def.id(), "curio_equip", ct.rawget("on_equip"), side, loc);
            registerNamedCallback(def.id(), "curio_unequip", ct.rawget("on_unequip"), side, loc);
            registerNamedCallback(def.id(), "curio_can_equip", ct.rawget("can_equip"), side, loc);
            registerNamedCallback(def.id(), "curio_can_unequip", ct.rawget("can_unequip"), side, loc);
        }
        registerInlineItemTextures(def, rawTable);
        generateItemAssets(def);
        if (!bootPhase && !nativeBootItems.contains(def.id())) {
            LuaCoreConstants.LOG.info("[Dual-Engine] Hot-activated dynamic item '{}' without restart!", def.id());
        }
    }

    private void registerNamedCallback(String contentId, String hookName, LuaValue fnVal, ScriptSide side, String loc) {
        if (fnVal != null && !fnVal.isNil() && fnVal.type() == Constants.TFUNCTION) {
            runtime.callbackRegistry().register(contentId, hookName, side, fnVal, loc);
        }
    }

    private void registerBlockDef(ContentDefinition.BlockDef def, LuaTable rawTable) throws LuaError {
        blocks.put(def.id(), def);
        recordOwnerContent(def.mode() == ContentDefinition.RegistrationMode.DYNAMIC ? "dynamic_block" : "block", def.id());
        registerCallbacks(def.id(), rawTable, List.of(
                "on_right_click", "on_step_on", "on_random_tick", "on_server_tick", "on_client_tick", "on_neighbor_change"
        ));
        Map<String, String> generatedFaceTextures = new LinkedHashMap<>(def.sideTextures());
        generatedFaceTextures.putAll(registerInlineBlockTextures(def, rawTable));
        generateBlockAssets(def, generatedFaceTextures);
        if (!bootPhase && !nativeBootBlocks.contains(def.id())) {
            LuaCoreConstants.LOG.info("[Dual-Engine] Hot-activated dynamic block '{}' without restart!", def.id());
        }
    }

    private void registerEntityDef(ContentDefinition.EntityDef def, LuaTable rawTable) throws LuaError {
        entities.put(def.id(), def);
        recordOwnerContent(def.mode() == ContentDefinition.RegistrationMode.DYNAMIC ? "dynamic_entity" : "entity", def.id());
        registerCallbacks(def.id(), rawTable, List.of(
                "on_spawn", "on_tick", "on_client_tick", "on_hurt", "on_death", "on_attack",
                "on_interact", "on_hit_entity", "on_hit_block", "on_ride_tick", "on_tamed",
                "on_drop_loot", "on_animation_event"
        ));
        // Register custom goal callbacks
        LuaValue aiVal = rawTable.rawget("ai");
        if (aiVal instanceof LuaTable aiTbl && aiTbl.rawget("goals") instanceof LuaTable gTbl) {
            for (int i = 1; i <= gTbl.length(); i++) {
                if (gTbl.rawget(i) instanceof LuaTable gt) {
                    String gId = LuaValueCodec.optString(gt, "id", "custom_goal_" + i);
                    registerPrefixedCallbacks(def.id(), "goal:" + gId + ":", gt,
                            List.of("can_use", "can_continue", "start", "tick", "stop"));
                }
            }
        }
        // Register Boss / Mob ability callbacks
        LuaValue abVal = rawTable.rawget("abilities");
        if (abVal instanceof LuaTable abTbl) {
            for (int i = 1; i <= abTbl.length(); i++) {
                if (abTbl.rawget(i) instanceof LuaTable at) {
                    String abId = LuaValueCodec.optString(at, "id", "ability_" + i);
                    registerPrefixedCallbacks(def.id(), "ability:" + abId + ":", at,
                            List.of("on_windup", "on_cast"));
                }
            }
        }
        // Inline entity texture (Base64 / pixel art)
        String[] parts = def.id().split(":", 2);
        String texRef = def.texture() != null && !def.texture().isBlank()
                ? def.texture() : parts[0] + ":entity/" + parts[1];
        LuaValue b64 = rawTable.rawget("texture_base64");
        if (b64.isString()) {
            virtualPacks.putAssetBytes(TextureDecoder.normalizeTextureAssetPath(texRef),
                    TextureDecoder.decodeBase64Png(b64.toString()));
        } else if (rawTable.rawget("texture_pixels") instanceof LuaTable pt) {
            virtualPacks.putAssetBytes(TextureDecoder.normalizeTextureAssetPath(texRef), decodePixelArtTable(pt));
        }

        // Auto-generate Spawn Egg item (`<id>_spawn_egg`) if enabled!
        if (def.spawnEgg() != null && def.spawnEgg().enabled()) {
            String eggId = def.id() + "_spawn_egg";
            String eggName = (def.displayName() != null && !def.displayName().isBlank()
                    ? def.displayName() : parts[1]) + " Spawn Egg";
            ContentDefinition.ItemDef eggItem = new ContentDefinition.ItemDef(
                    eggId, def.mode(), "spawn_egg", eggName, null,
                    64, 0, 0, false, false, "common", null, null, 0, 0,
                    "minecraft:item/template_spawn_egg", Map.of(), "minecraft:item/template_spawn_egg",
                    Map.of(), List.of(), List.of("<gray>Spawns " + def.id() + "</gray>"),
                    Map.of(0, def.spawnEgg().primaryColor(), 1, def.spawnEgg().secondaryColor()),
                    "luacore:main", null, "none", 0, null, List.of(),
                    null, null, null, null, null, null, def.id()
            );
            items.put(eggItem.id(), eggItem);
            generateSpawnEggAsset(eggItem);
        }

        if (!bootPhase && !nativeBootEntities.contains(def.id())) {
            LuaCoreConstants.LOG.info("[Dual-Engine] Hot-activated dynamic entity '{}' ({}) without restart!", def.id(), def.archetype());
        }
    }

    private void generateSpawnEggAsset(ContentDefinition.ItemDef egg) {
        String[] parts = egg.id().split(":", 2);
        JsonObject model = new JsonObject();
        model.addProperty("parent", "minecraft:item/template_spawn_egg");
        virtualPacks.putAssetJson("assets/" + parts[0] + "/models/item/" + parts[1] + ".json", model);
    }

    private void registerInlineItemTextures(ContentDefinition.ItemDef def, LuaTable rawTable) throws LuaError {
        String[] parts = def.id().split(":", 2);
        String defaultRef = def.texture() != null && !def.texture().isBlank()
                ? def.texture()
                : parts[0] + ":item/" + parts[1];
        String assetPath = TextureDecoder.normalizeTextureAssetPath(defaultRef);

        LuaValue b64Val = rawTable.rawget("texture_base64");
        if (b64Val.isString()) {
            try {
                virtualPacks.putAssetBytes(assetPath, TextureDecoder.decodeBase64Png(b64Val.toString()));
            } catch (IllegalArgumentException e) {
                throw new LuaError("Invalid texture_base64 for item '" + def.id() + "': " + e.getMessage());
            }
            return;
        }

        LuaValue pixVal = rawTable.rawget("texture_pixels");
        if (pixVal instanceof LuaTable pixTbl) {
            try {
                virtualPacks.putAssetBytes(assetPath, decodePixelArtTable(pixTbl));
            } catch (IllegalArgumentException e) {
                throw new LuaError("Invalid texture_pixels for item '" + def.id() + "': " + e.getMessage());
            }
        }
    }

    private Map<String, String> registerInlineBlockTextures(ContentDefinition.BlockDef def, LuaTable rawTable) throws LuaError {
        String[] parts = def.id().split(":", 2);
        String ns = parts[0], path = parts[1];
        String baseRef = def.textureAll() != null && !def.textureAll().isBlank()
                ? def.textureAll()
                : ns + ":block/" + path;
        Map<String, String> faceRefs = new LinkedHashMap<>();

        LuaValue b64Val = rawTable.rawget("texture_base64");
        if (b64Val.isString()) {
            try {
                virtualPacks.putAssetBytes(TextureDecoder.normalizeTextureAssetPath(baseRef),
                        TextureDecoder.decodeBase64Png(b64Val.toString()));
            } catch (IllegalArgumentException e) {
                throw new LuaError("Invalid texture_base64 for block '" + def.id() + "': " + e.getMessage());
            }
            return faceRefs;
        } else if (b64Val instanceof LuaTable faceTbl) {
            for (Map.Entry<String, Object> entry : LuaValueCodec.tableToMap(faceTbl).entrySet()) {
                String face = entry.getKey().toLowerCase(Locale.ROOT);
                String faceRef = ns + ":block/" + path + "_" + face;
                try {
                    virtualPacks.putAssetBytes(TextureDecoder.normalizeTextureAssetPath(faceRef),
                            TextureDecoder.decodeBase64Png(String.valueOf(entry.getValue())));
                    faceRefs.put(face, faceRef);
                } catch (IllegalArgumentException e) {
                    throw new LuaError("Invalid texture_base64." + face + " for block '" + def.id() + "': " + e.getMessage());
                }
            }
            return faceRefs;
        }

        LuaValue pixVal = rawTable.rawget("texture_pixels");
        if (pixVal instanceof LuaTable pixTbl) {
            if (!pixTbl.rawget("rows").isNil()) {
                try {
                    virtualPacks.putAssetBytes(TextureDecoder.normalizeTextureAssetPath(baseRef),
                            decodePixelArtTable(pixTbl));
                } catch (IllegalArgumentException e) {
                    throw new LuaError("Invalid texture_pixels for block '" + def.id() + "': " + e.getMessage());
                }
            } else {
                LuaValue k = Constants.NIL;
                while (true) {
                    Varargs next = pixTbl.next(k);
                    k = next.first();
                    if (k.isNil()) break;
                    if (next.arg(2) instanceof LuaTable subTbl) {
                        String face = k.toString().toLowerCase(Locale.ROOT);
                        String faceRef = ns + ":block/" + path + "_" + face;
                        try {
                            virtualPacks.putAssetBytes(TextureDecoder.normalizeTextureAssetPath(faceRef),
                                    decodePixelArtTable(subTbl));
                            faceRefs.put(face, faceRef);
                        } catch (IllegalArgumentException e) {
                            throw new LuaError("Invalid texture_pixels." + face + " for block '" + def.id() + "': " + e.getMessage());
                        }
                    }
                }
            }
        }
        return faceRefs;
    }

    private static byte[] decodePixelArtTable(LuaTable pixTbl) throws LuaError {
        Map<String, String> palette = new LinkedHashMap<>();
        LuaValue palVal = pixTbl.rawget("palette");
        if (palVal instanceof LuaTable pt) {
            for (Map.Entry<String, Object> e : LuaValueCodec.tableToMap(pt).entrySet()) {
                palette.put(e.getKey(), String.valueOf(e.getValue()));
            }
        }
        List<String> rows = LuaValueCodec.toStringList(pixTbl.rawget("rows"));
        return TextureDecoder.renderPixelArtPng(palette, rows);
    }

    private void registerCallbacks(String contentId, LuaTable tbl, List<String> hooks) {
        registerPrefixedCallbacks(contentId, "", tbl, hooks);
    }

    private void registerPrefixedCallbacks(String contentId, String prefix, LuaTable tbl, List<String> hooks) {
        ScriptSide side = runtime.activeLoadingSide();
        String loc = runtime.activeChunkName();
        for (String hook : hooks) {
            LuaValue v = tbl.rawget(hook);
            if (!v.isNil() && v.type() == Constants.TFUNCTION) {
                runtime.callbackRegistry().register(contentId, prefix + hook, side, v, loc);
            }
        }
    }

    /**
     * Generates a fallback 18x18 tinted PNG icon (or decodes inline `texture_base64`/`texture_pixels`)
     * for custom MobEffects so they NEVER render as missing black/purple squares!
     */
    private void generateMobEffectAssets(ContentDefinition.MobEffectDef def, LuaTable rawTable) throws LuaError {
        String[] parts = def.id().split(":", 2);
        String ns = parts[0], path = parts[1];
        String assetPath = "assets/" + ns + "/textures/mob_effect/" + path + ".png";

        LuaValue b64 = rawTable.rawget("texture_base64");
        if (b64.isNil()) b64 = rawTable.rawget("icon_base64");
        LuaValue pix = rawTable.rawget("texture_pixels");
        if (pix.isNil()) pix = rawTable.rawget("icon_pixels");

        if (b64.isString()) {
            virtualPacks.putAssetBytes(assetPath, TextureDecoder.decodeBase64Png(LuaUtf8.toJava(b64)));
        } else if (pix instanceof LuaTable pt) {
            virtualPacks.putAssetBytes(assetPath, decodePixelArtTable(pt));
        } else if (def.icon() != null && !def.icon().isBlank()) {
            String srcPath = TextureDecoder.normalizeTextureAssetPath(def.icon());
            virtualPacks.readClientAsset(srcPath).ifPresentOrElse(
                    bytes -> virtualPacks.putAssetBytes(assetPath, bytes),
                    () -> virtualPacks.putAssetBytes(assetPath, TextureDecoder.generateTintedIconPng(def.color(), 18))
            );
        } else {
            // Auto-generate tinted fallback icon (overridden cleanly if an on-disk PNG exists in luacore/assets!)
            virtualPacks.putAssetBytes(assetPath, TextureDecoder.generateTintedIconPng(def.color(), 18));
        }
    }

    /**
     * Populates fallback translation keys (`effect.<ns>.<path>`, `curios.identifier.<id>`, `item.*`, `block.*`, `entity.*`)
     * so custom content NEVER displays raw untranslated keys when no lang JSON exists!
     */
    public void populateDefaultLangFallbacks(com.luacore.mc.client.ClientSystems clientSystems) {
        if (clientSystems == null) return;
        for (ContentDefinition.MobEffectDef eff : mobEffects.values()) {
            String[] parts = eff.id().split(":", 2);
            if (eff.displayName() != null && !eff.displayName().isBlank()) {
                clientSystems.putDefaultLangFallback("effect." + parts[0] + "." + parts[1], eff.displayName());
            }
        }
        for (ContentDefinition.CurioSlotDef slot : curioSlots.values()) {
            String name = slot.displayName();
            if (name == null || name.isBlank()) {
                name = Character.toUpperCase(slot.id().charAt(0)) + slot.id().substring(1).replace('_', ' ');
            }
            String baseSlot = slot.id().contains("/") ? slot.id().substring(slot.id().indexOf('/') + 1) : slot.id();
            clientSystems.putDefaultLangFallback("curios.identifier." + baseSlot, name);
            clientSystems.putDefaultLangFallback("trinkets.slot." + slot.trinketGroup() + "." + baseSlot, name);
        }
        for (ContentDefinition.ItemDef item : items.values()) {
            if (item.displayName() != null && !item.displayName().isBlank()) {
                String[] parts = item.id().split(":", 2);
                clientSystems.putDefaultLangFallback("item." + parts[0] + "." + parts[1], item.displayName());
            }
        }
        for (ContentDefinition.BlockDef block : blocks.values()) {
            if (block.displayName() != null && !block.displayName().isBlank()) {
                String[] parts = block.id().split(":", 2);
                clientSystems.putDefaultLangFallback("block." + parts[0] + "." + parts[1], block.displayName());
            }
        }
        for (ContentDefinition.EntityDef entity : entities.values()) {
            if (entity.displayName() != null && !entity.displayName().isBlank()) {
                String[] parts = entity.id().split(":", 2);
                clientSystems.putDefaultLangFallback("entity." + parts[0] + "." + parts[1], entity.displayName());
            }
        }
    }

    private void generateItemAssets(ContentDefinition.ItemDef def) {
        String[] parts = def.id().split(":", 2);
        String ns = parts[0], path = parts[1];

        // Custom inline Java model JSON (`custom_model = { parent=..., elements=..., textures=... }`)
        if (!def.customModelJson().isEmpty()) {
            JsonElement el = GSON.toJsonTree(def.customModelJson());
            virtualPacks.putAssetJson("assets/" + ns + "/models/item/" + path + ".json", el);
            return;
        }

        // Items using a custom 3D `.bbmodel`/`.geo.json` rendered via BlockbenchItemRenderer use `builtin/entity`!
        if ((def.model3d() != null && !def.model3d().isBlank())
                || (def.modelBbmodelBase64() != null && !def.modelBbmodelBase64().isBlank())) {
            JsonObject builtin = new JsonObject();
            builtin.addProperty("parent", "minecraft:builtin/entity");
            builtin.addProperty("gui_light", "front");
            virtualPacks.putAssetJson("assets/" + ns + "/models/item/" + path + ".json", builtin);
            return;
        }

        JsonObject model = new JsonObject();
        model.addProperty("parent", def.parentModel() != null && !def.parentModel().isBlank()
                ? def.parentModel()
                : (isHandheldType(def.itemType()) ? "minecraft:item/handheld" : "minecraft:item/generated"));
        JsonObject textures = new JsonObject();
        if (!def.textureLayers().isEmpty()) {
            def.textureLayers().forEach(textures::addProperty);
        } else {
            textures.addProperty("layer0", def.texture() != null && !def.texture().isBlank()
                    ? def.texture()
                    : ns + ":item/" + path);
        }
        model.add("textures", textures);
        virtualPacks.putAssetJson("assets/" + ns + "/models/item/" + path + ".json", model);
    }

    private void generateBlockAssets(ContentDefinition.BlockDef def, Map<String, String> faceTextures) {
        String[] parts = def.id().split(":", 2);
        String ns = parts[0], path = parts[1];
        String modelRef = def.model() != null && !def.model().isBlank() ? def.model() : ns + ":block/" + path;

        JsonObject blockstate = new JsonObject();
        if ("cardinal".equals(def.blockType())) {
            JsonArray mp = new JsonArray();
            int[][] dirs = {{0, 0}, {1, 90}, {2, 180}, {3, 270}};
            String[] names = {"north", "east", "south", "west"};
            for (int[] d : dirs) {
                JsonObject part = new JsonObject();
                JsonObject when = new JsonObject();
                when.addProperty("facing", names[d[0]]);
                part.add("when", when);
                JsonObject apply = new JsonObject();
                apply.addProperty("model", modelRef);
                if (d[1] != 0) apply.addProperty("y", d[1]);
                part.add("apply", apply);
                mp.add(part);
            }
            blockstate.add("multipart", mp);
        } else if ("slab".equals(def.blockType())) {
            JsonObject variants = new JsonObject();
            String bottomRef = ns + ":block/" + path;
            String topRef = ns + ":block/" + path + "_top";
            String fullRef = ns + ":block/" + path + "_full";
            variants.add("type=bottom", variantObj(bottomRef));
            variants.add("type=top", variantObj(topRef));
            variants.add("type=double", variantObj(fullRef));
            blockstate.add("variants", variants);
            String tex = def.textureAll() != null && !def.textureAll().isBlank() ? def.textureAll() : ns + ":block/" + path;
            virtualPacks.putAssetJson("assets/" + ns + "/models/block/" + path + ".json", slabModel("minecraft:block/slab", tex));
            virtualPacks.putAssetJson("assets/" + ns + "/models/block/" + path + "_top.json", slabModel("minecraft:block/slab_top", tex));
            virtualPacks.putAssetJson("assets/" + ns + "/models/block/" + path + "_full.json", cubeAllModel(tex));
        } else if ("crop".equals(def.blockType())) {
            JsonObject variants = new JsonObject();
            for (int age = 0; age <= 7; age++) {
                variants.add("age=" + age, variantObj(modelRef));
            }
            blockstate.add("variants", variants);
        } else {
            JsonArray mp = new JsonArray();
            JsonObject part = new JsonObject();
            part.add("apply", variantObj(modelRef));
            mp.add(part);
            blockstate.add("multipart", mp);
        }
        virtualPacks.putAssetJson("assets/" + ns + "/blockstates/" + path + ".json", blockstate);

        if ((def.model() == null || def.model().isBlank()) && !"slab".equals(def.blockType())) {
            JsonObject blockModel = new JsonObject();
            JsonObject textures = new JsonObject();
            boolean has3d = (def.model3d() != null && !def.model3d().isBlank())
                    || (def.modelBbmodelBase64() != null && !def.modelBbmodelBase64().isBlank());
            String fallbackTex = def.textureAll() != null && !def.textureAll().isBlank()
                    ? def.textureAll() : ns + ":block/" + path;
            boolean defaultTexExists = virtualPacks.readClientAsset("assets/" + ns + "/textures/block/" + path + ".png").isPresent();

            if (has3d && (def.textureAll() == null || def.textureAll().isBlank())
                    && (faceTextures == null || faceTextures.isEmpty()) && !defaultTexExists) {
                // 3D Blockbench BlockEntity models render via DynamicBlockEntityRenderer (RenderShape.ENTITYBLOCK_ANIMATED).
                // Emit a clean particle-only block model so break particles render without a missing-texture warning!
                textures.addProperty("particle", particleFallbackForSound(def.soundType()));
            } else if ("crop".equals(def.blockType())) {
                blockModel.addProperty("parent", "minecraft:block/crop");
                textures.addProperty("crop", fallbackTex);
            } else if (faceTextures != null && !faceTextures.isEmpty()) {
                if (faceTextures.containsKey("north") || faceTextures.containsKey("south")
                        || faceTextures.containsKey("east") || faceTextures.containsKey("west")) {
                    blockModel.addProperty("parent", "minecraft:block/cube");
                    String side = firstPresent(faceTextures, fallbackTex,
                            "side", "north", "south", "east", "west", "top", "up", "bottom", "down");
                    String top = faceTextures.getOrDefault("top", faceTextures.getOrDefault("up", side));
                    String bottom = faceTextures.getOrDefault("bottom", faceTextures.getOrDefault("down", top));
                    String particle = faceTextures.getOrDefault("particle", side);
                    textures.addProperty("particle", particle);
                    textures.addProperty("up", top);
                    textures.addProperty("down", bottom);
                    textures.addProperty("north", faceTextures.getOrDefault("north", side));
                    textures.addProperty("south", faceTextures.getOrDefault("south", side));
                    textures.addProperty("east", faceTextures.getOrDefault("east", side));
                    textures.addProperty("west", faceTextures.getOrDefault("west", side));
                } else {
                    blockModel.addProperty("parent", "minecraft:block/cube_bottom_top");
                    String side = firstPresent(faceTextures, fallbackTex, "side", "top", "up", "bottom", "down");
                    String top = faceTextures.getOrDefault("top", faceTextures.getOrDefault("up", side));
                    String bottom = faceTextures.getOrDefault("bottom", faceTextures.getOrDefault("down", top));
                    textures.addProperty("top", top);
                    textures.addProperty("bottom", bottom);
                    textures.addProperty("side", side);
                }
            } else {
                blockModel.addProperty("parent", "minecraft:block/cube_all");
                textures.addProperty("all", fallbackTex);
            }
            blockModel.add("textures", textures);
            virtualPacks.putAssetJson("assets/" + ns + "/models/block/" + path + ".json", blockModel);
        }

        if (!def.noItem()) {
            JsonObject itemModel = new JsonObject();
            if ((def.model3d() != null && !def.model3d().isBlank())
                    || (def.modelBbmodelBase64() != null && !def.modelBbmodelBase64().isBlank())) {
                itemModel.addProperty("parent", "minecraft:builtin/entity");
                itemModel.addProperty("gui_light", "front");
            } else {
                itemModel.addProperty("parent", modelRef);
            }
            virtualPacks.putAssetJson("assets/" + ns + "/models/item/" + path + ".json", itemModel);
        }
    }

    private static String particleFallbackForSound(String soundType) {
        if (soundType == null) return "minecraft:block/stone";
        return switch (soundType.toLowerCase(Locale.ROOT)) {
            case "wood", "bamboo" -> "minecraft:block/oak_planks";
            case "metal", "copper", "anvil", "chain" -> "minecraft:block/iron_block";
            case "glass", "amethyst" -> "minecraft:block/glass";
            case "deepslate", "basalt", "netherrack" -> "minecraft:block/deepslate";
            case "dirt", "gravel", "grass" -> "minecraft:block/dirt";
            case "sand" -> "minecraft:block/sand";
            case "wool" -> "minecraft:block/white_wool";
            case "bone" -> "minecraft:block/bone_block_side";
            default -> "minecraft:block/stone";
        };
    }

    private static String firstPresent(Map<String, String> map, String fallback, String... keys) {
        for (String k : keys) {
            String v = map.get(k);
            if (v != null && !v.isBlank()) return v;
        }
        return fallback;
    }

    private static JsonObject variantObj(String modelRef) {
        JsonObject v = new JsonObject();
        v.addProperty("model", modelRef);
        return v;
    }

    private static JsonObject slabModel(String parent, String tex) {
        JsonObject m = new JsonObject();
        m.addProperty("parent", parent);
        JsonObject t = new JsonObject();
        t.addProperty("bottom", tex);
        t.addProperty("top", tex);
        t.addProperty("side", tex);
        m.add("textures", t);
        return m;
    }

    private static JsonObject cubeAllModel(String tex) {
        JsonObject m = new JsonObject();
        m.addProperty("parent", "minecraft:block/cube_all");
        JsonObject t = new JsonObject();
        t.addProperty("all", tex);
        m.add("textures", t);
        return m;
    }

    private void generateFluidAssets(ContentDefinition.FluidDef def) {
        String[] parts = def.id().split(":", 2);
        String ns = parts[0], path = parts[1];
        if (!def.noBucket()) {
            JsonObject bucketModel = new JsonObject();
            bucketModel.addProperty("parent", "minecraft:item/generated");
            JsonObject textures = new JsonObject();
            textures.addProperty("layer0", "minecraft:item/water_bucket");
            bucketModel.add("textures", textures);
            virtualPacks.putAssetJson("assets/" + ns + "/models/item/" + path + "_bucket.json", bucketModel);
        }
        if (!def.noBlock()) {
            JsonObject bs = new JsonObject();
            JsonArray mp = new JsonArray();
            JsonObject part = new JsonObject();
            part.add("apply", variantObj(ns + ":block/" + path));
            mp.add(part);
            bs.add("multipart", mp);
            virtualPacks.putAssetJson("assets/" + ns + "/blockstates/" + path + ".json", bs);

            JsonObject bm = new JsonObject();
            JsonObject tex = new JsonObject();
            tex.addProperty("particle", def.stillTexture());
            bm.add("textures", tex);
            virtualPacks.putAssetJson("assets/" + ns + "/models/block/" + path + ".json", bm);
        }
    }

    private static boolean isHandheldType(String type) {
        return switch (type) {
            case "sword", "pickaxe", "axe", "shovel", "hoe", "paxel" -> true;
            default -> false;
        };
    }

    // =========================================================================
    // Parsers (100% Complete — Zero Dropped Fields!)
    // =========================================================================

    private static ContentDefinition.ItemDef parseItemDef(String id, LuaTable t) throws LuaError {
        ContentDefinition.FoodDef food = null;
        LuaValue foodVal = t.rawget("food");
        if (foodVal instanceof LuaTable ft) {
            List<ContentDefinition.MobEffectChance> effs = new ArrayList<>();
            LuaValue effVal = ft.rawget("effects");
            if (effVal instanceof LuaTable et) {
                for (int i = 1; i <= et.length(); i++) {
                    if (et.rawget(i) instanceof LuaTable row) {
                        effs.add(new ContentDefinition.MobEffectChance(
                                LuaValueCodec.optString(row, "id", LuaValueCodec.optString(row, "effect", "minecraft:regeneration")),
                                LuaValueCodec.optInt(row, "duration", 100),
                                LuaValueCodec.optInt(row, "amplifier", 0),
                                LuaValueCodec.optFloat(row, "chance", LuaValueCodec.optFloat(row, "probability", 1.0f))
                        ));
                    }
                }
            }
            food = new ContentDefinition.FoodDef(
                    LuaValueCodec.optInt(ft, "nutrition", LuaValueCodec.optInt(ft, "hunger", 4)),
                    LuaValueCodec.optFloat(ft, "saturation", 0.6f),
                    LuaValueCodec.optBool(ft, "always_edible", false),
                    LuaValueCodec.optBool(ft, "fast", false),
                    LuaValueCodec.optBool(ft, "meat", false),
                    effs
            );
        }

        Map<String, String> texLayers = new LinkedHashMap<>();
        if (t.rawget("texture_layers") instanceof LuaTable lt) {
            for (var e : LuaValueCodec.tableToMap(lt).entrySet()) {
                texLayers.put(e.getKey(), String.valueOf(e.getValue()));
            }
        }

        Map<String, Object> customModelJson = t.rawget("custom_model") instanceof LuaTable cmt
                ? LuaValueCodec.tableToMap(cmt)
                : (t.rawget("model_json") instanceof LuaTable mjt ? LuaValueCodec.tableToMap(mjt) : Map.of());

        Map<Integer, Integer> tints = new LinkedHashMap<>();
        LuaValue tintVal = t.rawget("tint");
        if (!tintVal.isNil()) {
            if (tintVal instanceof LuaTable tt) {
                for (var e : LuaValueCodec.tableToMap(tt).entrySet()) {
                    try {
                        int layer = Integer.parseInt(e.getKey());
                        tints.put(layer, TextBridge.parseColorInt(String.valueOf(e.getValue()), 0xFFFFFF));
                    } catch (NumberFormatException ignored) {
                    }
                }
            } else {
                tints.put(0, TextBridge.parseColorInt(tintVal.toString(), 0xFFFFFF));
            }
        }

        List<ContentDefinition.AttributeModDef> attrs = new ArrayList<>();
        if (t.rawget("attributes") instanceof LuaTable at) {
            for (int i = 1; i <= at.length(); i++) {
                if (at.rawget(i) instanceof LuaTable row) {
                    attrs.add(new ContentDefinition.AttributeModDef(
                            LuaValueCodec.optString(row, "attribute", "minecraft:generic.attack_damage"),
                            LuaValueCodec.optString(row, "id", ""),
                            LuaValueCodec.optDouble(row, "amount", 1.0),
                            LuaValueCodec.optString(row, "operation", "add_value"),
                            LuaValueCodec.optString(row, "slot", "mainhand")
                    ));
                }
            }
        }

        ContentDefinition.CurioDef curio = null;
        LuaValue curioVal = t.rawget("curio");
        if (curioVal.isNil()) curioVal = t.rawget("trinket");
        if (curioVal instanceof LuaTable ct) {
            curio = parseCurioDef(ct);
        } else if (curioVal.isString()) {
            curio = new ContentDefinition.CurioDef(
                    List.of(curioVal.toString()), true, 20, "default",
                    false, false, false, 0, 0, List.of(), Map.of(),
                    null, true, "auto", null, null, 1.0f);
        }

        int energyCapacity = LuaValueCodec.optInt(t, "energy_capacity", LuaValueCodec.optInt(t, "max_energy", 0));
        int energyBarColor = TextBridge.parseColorInt(LuaValueCodec.optString(t, "energy_bar_color", "#00E5FF"), 0x00E5FF) & 0xFFFFFF;

        return new ContentDefinition.ItemDef(
                id,
                parseMode(LuaValueCodec.optString(t, "mode", "auto")),
                LuaValueCodec.optString(t, "type", "basic"),
                LuaValueCodec.optString(t, "name", null),
                LuaValueCodec.optString(t, "translation_key", null),
                LuaValueCodec.optInt(t, "max_stack_size", LuaValueCodec.optInt(t, "stack_size", (curio != null || energyCapacity > 0) ? 1 : 64)),
                LuaValueCodec.optInt(t, "durability", LuaValueCodec.optInt(t, "max_damage", 0)),
                LuaValueCodec.optInt(t, "burn_time", 0),
                LuaValueCodec.optBool(t, "fire_resistant", false),
                LuaValueCodec.optBool(t, "glow", false),
                LuaValueCodec.optString(t, "rarity", "common"),
                LuaValueCodec.optString(t, "container_item", null),
                LuaValueCodec.optString(t, "tier", "iron"),
                LuaValueCodec.optDouble(t, "attack_damage", 0.0),
                LuaValueCodec.optDouble(t, "attack_speed", 0.0),
                LuaValueCodec.optString(t, "texture", null),
                texLayers,
                LuaValueCodec.optString(t, "parent_model", null),
                customModelJson,
                LuaValueCodec.toStringList(t.rawget("tags")),
                LuaValueCodec.toStringList(t.rawget("tooltips")),
                tints,
                LuaValueCodec.optString(t, "tab", "luacore:main"),
                food,
                LuaValueCodec.optString(t, "use_animation", "none"),
                LuaValueCodec.optInt(t, "use_duration", 0),
                LuaValueCodec.optString(t, "jukebox_song", null),
                attrs,
                LuaValueCodec.optString(t, "model_3d", LuaValueCodec.optString(t, "bbmodel", null)),
                LuaValueCodec.optString(t, "animations", null),
                LuaValueCodec.optString(t, "emissive_texture", null),
                LuaValueCodec.optString(t, "model_bbmodel_base64", null),
                LuaValueCodec.optString(t, "armor_model", null),
                LuaValueCodec.optString(t, "projectile", null),
                LuaValueCodec.optString(t, "spawn_entity", null),
                curio,
                energyCapacity,
                energyBarColor
        );
    }

    private static ContentDefinition.CurioDef parseCurioDef(LuaTable ct) throws LuaError {
        List<String> slots = LuaValueCodec.toStringList(ct.rawget("slots"));
        if (slots.isEmpty() && !ct.rawget("slot").isNil()) {
            slots = LuaValueCodec.toStringList(ct.rawget("slot"));
        }
        List<ContentDefinition.AttributeModDef> attrs = new ArrayList<>();
        if (ct.rawget("attributes") instanceof LuaTable at) {
            for (int i = 1; i <= at.length(); i++) {
                if (at.rawget(i) instanceof LuaTable row) {
                    attrs.add(new ContentDefinition.AttributeModDef(
                            LuaValueCodec.optString(row, "attribute", "minecraft:generic.max_health"),
                            LuaValueCodec.optString(row, "id", ""),
                            LuaValueCodec.optDouble(row, "amount", 1.0),
                            LuaValueCodec.optString(row, "operation", "add_value"),
                            "curio"
                    ));
                }
            }
        }
        Map<String, Integer> extraSlots = new LinkedHashMap<>();
        if (ct.rawget("extra_slots") instanceof LuaTable est) {
            for (var e : LuaValueCodec.tableToMap(est).entrySet()) {
                if (e.getValue() instanceof Number n) extraSlots.put(e.getKey(), n.intValue());
            }
        }
        float[] offset = parseFloat3(ct.rawget("offset"), 0f);
        float[] rotation = parseFloat3(ct.rawget("rotation"), 0f);
        return new ContentDefinition.CurioDef(
                slots,
                LuaValueCodec.optBool(ct, "equip_from_use", true),
                LuaValueCodec.optInt(ct, "tick_interval", 20),
                LuaValueCodec.optString(ct, "drop_rule", "default"),
                LuaValueCodec.optBool(ct, "makes_piglins_neutral", false),
                LuaValueCodec.optBool(ct, "walk_on_powdered_snow", false),
                LuaValueCodec.optBool(ct, "ender_mask", false),
                LuaValueCodec.optInt(ct, "fortune", 0),
                LuaValueCodec.optInt(ct, "looting", 0),
                attrs,
                extraSlots,
                LuaValueCodec.optString(ct, "model", LuaValueCodec.optString(ct, "model_3d", null)),
                LuaValueCodec.optBool(ct, "render_3d", true),
                LuaValueCodec.optString(ct, "attach_bone", "auto"),
                offset,
                rotation,
                LuaValueCodec.optFloat(ct, "scale", 1.0f)
        );
    }

    private static float[] parseFloat3(LuaValue v, float def) throws LuaError {
        if (v instanceof LuaTable t && t.length() >= 3) {
            return new float[]{
                    (float) t.rawget(1).optDouble(def),
                    (float) t.rawget(2).optDouble(def),
                    (float) t.rawget(3).optDouble(def)
            };
        }
        return new float[]{def, def, def};
    }

    private static ContentDefinition.BlockDef parseBlockDef(String id, LuaTable t) throws LuaError {
        List<ContentDefinition.VoxelBox> boxes = new ArrayList<>();
        LuaValue boxesVal = t.rawget("boxes");
        if (boxesVal instanceof LuaTable bt) {
            for (int i = 1; i <= bt.length(); i++) {
                LuaValue row = bt.rawget(i);
                if (row instanceof LuaTable r && r.length() >= 6) {
                    boxes.add(new ContentDefinition.VoxelBox(
                            r.rawget(1).checkDouble(), r.rawget(2).checkDouble(), r.rawget(3).checkDouble(),
                            r.rawget(4).checkDouble(), r.rawget(5).checkDouble(), r.rawget(6).checkDouble(),
                            r.length() < 7 || r.rawget(7).toBoolean()
                    ));
                }
            }
        }

        ContentDefinition.BlockEntityDef beDef = null;
        LuaValue beVal = t.rawget("block_entity");
        if (beVal instanceof LuaTable bet) {
            Map<String, Object> defData = bet.rawget("default_data") instanceof LuaTable ddt
                    ? LuaValueCodec.tableToMap(ddt) : Map.of();
            beDef = new ContentDefinition.BlockEntityDef(
                    true,
                    LuaValueCodec.optInt(bet, "tick_interval", 1),
                    LuaValueCodec.optInt(bet, "inventory_slots", 0),
                    LuaValueCodec.optInt(bet, "energy_capacity", 0),
                    LuaValueCodec.optInt(bet, "energy_max_receive", 1000),
                    LuaValueCodec.optInt(bet, "energy_max_extract", 1000),
                    LuaValueCodec.optInt(bet, "fluid_capacity", 0),
                    LuaValueCodec.optString(bet, "menu", null),
                    defData
            );
        }

        Map<String, String> sideTextures = new LinkedHashMap<>();
        if (t.rawget("side_textures") instanceof LuaTable st) {
            for (var e : LuaValueCodec.tableToMap(st).entrySet()) {
                sideTextures.put(e.getKey().toLowerCase(Locale.ROOT), String.valueOf(e.getValue()));
            }
        }
        String model3d = LuaValueCodec.optString(t, "model_3d", LuaValueCodec.optString(t, "bbmodel", null));
        String modelJsonRef = LuaValueCodec.optString(t, "model", null);
        if (model3d == null && modelJsonRef != null && (modelJsonRef.endsWith(".bbmodel") || modelJsonRef.endsWith(".geo.json"))) {
            model3d = modelJsonRef;
            modelJsonRef = null;
        }
        int tintColor = !t.rawget("tint").isNil()
                ? TextBridge.parseColorInt(t.rawget("tint").toString(), 0) : 0;

        return new ContentDefinition.BlockDef(
                id,
                parseMode(LuaValueCodec.optString(t, "mode", "auto")),
                LuaValueCodec.optString(t, "type", "basic"),
                LuaValueCodec.optString(t, "name", null),
                LuaValueCodec.optFloat(t, "hardness", 1.5f),
                LuaValueCodec.optFloat(t, "resistance", 6.0f),
                LuaValueCodec.optBool(t, "unbreakable", false),
                LuaValueCodec.optBool(t, "requires_tool", false),
                LuaValueCodec.optString(t, "sound", "stone"),
                LuaValueCodec.optString(t, "map_color", "stone"),
                LuaValueCodec.optInt(t, "light", 0),
                LuaValueCodec.optFloat(t, "friction", 0.6f),
                LuaValueCodec.optFloat(t, "speed_factor", 1.0f),
                LuaValueCodec.optFloat(t, "jump_factor", 1.0f),
                LuaValueCodec.optString(t, "render_type", "solid"),
                LuaValueCodec.optBool(t, "opaque", true),
                LuaValueCodec.optBool(t, "full_block", boxes.isEmpty()),
                LuaValueCodec.optBool(t, "no_collision", false),
                LuaValueCodec.optBool(t, "waterlogged", false),
                LuaValueCodec.optBool(t, "redstone_conductor", true),
                LuaValueCodec.optBool(t, "no_drops", false),
                LuaValueCodec.optBool(t, "no_item", false),
                LuaValueCodec.optBool(t, "random_tick", false),
                boxes,
                LuaValueCodec.toStringList(t.rawget("properties")),
                LuaValueCodec.toStringList(t.rawget("block_tags")),
                LuaValueCodec.toStringList(t.rawget("item_tags")),
                LuaValueCodec.optString(t, "texture", null),
                sideTextures,
                modelJsonRef,
                LuaValueCodec.optString(t, "tab", "luacore:main"),
                beDef,
                model3d,
                LuaValueCodec.optString(t, "animations", null),
                LuaValueCodec.optString(t, "emissive_texture", null),
                LuaValueCodec.optString(t, "model_bbmodel_base64", null),
                tintColor
        );
    }

    private static ContentDefinition.EntityDef parseEntityDef(String id, LuaTable t) throws LuaError {
        String arch = LuaValueCodec.optString(t, "archetype", LuaValueCodec.optString(t, "type", "monster"));

        // Attributes
        ContentDefinition.EntityAttributesDef attrs = ContentDefinition.EntityAttributesDef.DEFAULT;
        LuaTable at = t.rawget("attributes") instanceof LuaTable a ? a : t;
        attrs = new ContentDefinition.EntityAttributesDef(
                LuaValueCodec.optDouble(at, "max_health", LuaValueCodec.optDouble(at, "health", 20.0)),
                LuaValueCodec.optDouble(at, "movement_speed", LuaValueCodec.optDouble(at, "speed", 0.25)),
                LuaValueCodec.optDouble(at, "flying_speed", 0.4),
                LuaValueCodec.optDouble(at, "attack_damage", LuaValueCodec.optDouble(at, "damage", 4.0)),
                LuaValueCodec.optDouble(at, "attack_knockback", 0.5),
                LuaValueCodec.optDouble(at, "armor", 0.0),
                LuaValueCodec.optDouble(at, "armor_toughness", 0.0),
                LuaValueCodec.optDouble(at, "knockback_resistance", 0.0),
                LuaValueCodec.optDouble(at, "follow_range", 24.0),
                LuaValueCodec.optDouble(at, "step_height", 0.6),
                LuaValueCodec.optDouble(at, "gravity", 0.08)
        );

        // Spawn egg
        ContentDefinition.SpawnEggDef egg = null;
        LuaValue eggVal = t.rawget("spawn_egg");
        if (eggVal instanceof LuaTable et) {
            egg = new ContentDefinition.SpawnEggDef(
                    LuaValueCodec.optBool(et, "enabled", true),
                    TextBridge.parseColorInt(LuaValueCodec.optString(et, "primary", "#AA3333"), 0xAA3333),
                    TextBridge.parseColorInt(LuaValueCodec.optString(et, "secondary", "#FFAA33"), 0xFFAA33)
            );
        } else if (eggVal.toBoolean()) {
            egg = new ContentDefinition.SpawnEggDef(true, 0xAA3333, 0xFFAA33);
        }

        // Boss bar
        ContentDefinition.BossBarDef bossBar = null;
        LuaValue bbVal = t.rawget("boss_bar");
        if (bbVal instanceof LuaTable bbt) {
            bossBar = new ContentDefinition.BossBarDef(
                    LuaValueCodec.optBool(bbt, "enabled", true),
                    LuaValueCodec.optString(bbt, "title", LuaValueCodec.optString(t, "name", id)),
                    LuaValueCodec.optString(bbt, "color", "red"),
                    LuaValueCodec.optString(bbt, "overlay", "progress"),
                    LuaValueCodec.optBool(bbt, "darken_screen", false),
                    LuaValueCodec.optBool(bbt, "create_fog", false)
            );
        } else if ("boss".equalsIgnoreCase(arch)) {
            bossBar = new ContentDefinition.BossBarDef(true, LuaValueCodec.optString(t, "name", id),
                    "red", "notched_10", false, false);
        }

        // Biome spawns
        List<ContentDefinition.BiomeSpawnDef> spawns = new ArrayList<>();
        if (t.rawget("biome_spawns") instanceof LuaTable bst) {
            for (int i = 1; i <= bst.length(); i++) {
                if (bst.rawget(i) instanceof LuaTable row) {
                    spawns.add(new ContentDefinition.BiomeSpawnDef(
                            LuaValueCodec.toStringList(row.rawget("biomes")),
                            LuaValueCodec.optInt(row, "weight", 10),
                            LuaValueCodec.optInt(row, "min", 1),
                            LuaValueCodec.optInt(row, "max", 3),
                            LuaValueCodec.optString(row, "category", "monster")
                    ));
                }
            }
        }

        // AI Goals & Targets
        boolean usePreset = true;
        List<ContentDefinition.AiGoalDef> goals = new ArrayList<>();
        List<ContentDefinition.AiTargetDef> targets = new ArrayList<>();
        if (t.rawget("ai") instanceof LuaTable aiTbl) {
            usePreset = LuaValueCodec.optBool(aiTbl, "preset", true);
            if (aiTbl.rawget("goals") instanceof LuaTable gt) {
                for (int i = 1; i <= gt.length(); i++) {
                    LuaValue item = gt.rawget(i);
                    if (item.isString()) {
                        goals.add(new ContentDefinition.AiGoalDef(item.toString(), i, null, 1.0, 8.0, 20, null, null, null));
                    } else if (item instanceof LuaTable r) {
                        goals.add(new ContentDefinition.AiGoalDef(
                                LuaValueCodec.optString(r, "type", "stroll"),
                                LuaValueCodec.optInt(r, "priority", i),
                                LuaValueCodec.optString(r, "id", "custom_goal_" + i),
                                LuaValueCodec.optDouble(r, "speed", 1.0),
                                LuaValueCodec.optDouble(r, "range", 8.0),
                                LuaValueCodec.optInt(r, "interval", 30),
                                LuaValueCodec.optString(r, "target", null),
                                LuaValueCodec.optString(r, "item", null),
                                LuaValueCodec.optString(r, "projectile", null)
                        ));
                    }
                }
            }
            if (aiTbl.rawget("targets") instanceof LuaTable tt) {
                for (int i = 1; i <= tt.length(); i++) {
                    LuaValue item = tt.rawget(i);
                    if (item.isString()) {
                        targets.add(new ContentDefinition.AiTargetDef(item.toString(), i, null, true));
                    } else if (item instanceof LuaTable r) {
                        targets.add(new ContentDefinition.AiTargetDef(
                                LuaValueCodec.optString(r, "type", "nearest_player"),
                                LuaValueCodec.optInt(r, "priority", i),
                                LuaValueCodec.optString(r, "entity", null),
                                LuaValueCodec.optBool(r, "must_see", true)
                        ));
                    }
                }
            }
        }

        // Boss / Mob Abilities
        List<ContentDefinition.AbilityDef> abilities = new ArrayList<>();
        if (t.rawget("abilities") instanceof LuaTable abTbl) {
            for (int i = 1; i <= abTbl.length(); i++) {
                if (abTbl.rawget(i) instanceof LuaTable r) {
                    abilities.add(new ContentDefinition.AbilityDef(
                            LuaValueCodec.optString(r, "id", "ability_" + i),
                            LuaValueCodec.optInt(r, "cooldown", 100),
                            LuaValueCodec.optInt(r, "windup", 15),
                            LuaValueCodec.optString(r, "anim", "attack"),
                            LuaValueCodec.optString(r, "windup_anim", null),
                            LuaValueCodec.optDouble(r, "min_range", 0.0),
                            LuaValueCodec.optDouble(r, "max_range", LuaValueCodec.optDouble(r, "range", 18.0)),
                            LuaValueCodec.optDouble(r, "phase_min_hp", 0.0),
                            LuaValueCodec.optDouble(r, "phase_max_hp", 1.0),
                            LuaValueCodec.optInt(r, "priority", i),
                            LuaValueCodec.optString(r, "sound", null),
                            LuaValueCodec.optString(r, "projectile", null),
                            LuaValueCodec.optDouble(r, "projectile_speed", 1.4)
                    ));
                }
            }
        }

        // Projectile sub-config
        ContentDefinition.ProjectileDef proj = null;
        if (t.rawget("projectile") instanceof LuaTable pt) {
            proj = new ContentDefinition.ProjectileDef(
                    LuaValueCodec.optFloat(pt, "damage", 6.0f),
                    LuaValueCodec.optFloat(pt, "gravity", 0.03f),
                    LuaValueCodec.optFloat(pt, "speed", 1.5f),
                    LuaValueCodec.optInt(pt, "pierce", 0),
                    LuaValueCodec.optBool(pt, "homing", false),
                    LuaValueCodec.optFloat(pt, "homing_strength", 0.15f),
                    LuaValueCodec.optInt(pt, "lifespan", 200),
                    LuaValueCodec.optFloat(pt, "fire_seconds", 0f),
                    LuaValueCodec.optFloat(pt, "explosion_radius", 0f),
                    LuaValueCodec.optBool(pt, "explosion_fire", false),
                    LuaValueCodec.optBool(pt, "no_clip", false),
                    LuaValueCodec.optString(pt, "item_model", null),
                    LuaValueCodec.optString(pt, "trail_particle", null),
                    LuaValueCodec.optString(pt, "hit_sound", null)
            );
        }

        // Vehicle sub-config
        ContentDefinition.VehicleDef veh = null;
        if (t.rawget("vehicle") instanceof LuaTable vt) {
            veh = new ContentDefinition.VehicleDef(
                    LuaValueCodec.optInt(vt, "seats", 1),
                    LuaValueCodec.optFloat(vt, "speed", 0.35f),
                    LuaValueCodec.optBool(vt, "can_fly", false),
                    LuaValueCodec.optBool(vt, "can_swim", true),
                    LuaValueCodec.optFloat(vt, "step_height", 1.0f),
                    LuaValueCodec.optBool(vt, "controlled_by_rider", true),
                    LuaValueCodec.optFloat(vt, "rider_y_offset", 0.4f)
            );
        }

        // Tamable sub-config
        ContentDefinition.TamableDef tam = null;
        if (t.rawget("tamable") instanceof LuaTable tt) {
            tam = new ContentDefinition.TamableDef(
                    LuaValueCodec.toStringList(tt.rawget("tame_items")),
                    LuaValueCodec.toStringList(tt.rawget("breed_items")),
                    LuaValueCodec.toStringList(tt.rawget("heal_items")),
                    LuaValueCodec.optFloat(tt, "heal_amount", 4.0f)
            );
        }

        // NPC trades (supports both `cost2` and `cost_b`, `cost` and `cost_a`!)
        List<ContentDefinition.EntityTradeDef> trades = new ArrayList<>();
        if (t.rawget("trades") instanceof LuaTable trt) {
            for (int i = 1; i <= trt.length(); i++) {
                if (trt.rawget(i) instanceof LuaTable r) {
                    trades.add(new ContentDefinition.EntityTradeDef(
                            LuaValueCodec.optString(r, "cost", LuaValueCodec.optString(r, "cost_a", "minecraft:emerald")),
                            LuaValueCodec.optString(r, "cost2", LuaValueCodec.optString(r, "cost_b", null)),
                            LuaValueCodec.optString(r, "result", "minecraft:diamond"),
                            LuaValueCodec.optInt(r, "max_uses", 12),
                            LuaValueCodec.optInt(r, "xp", 5)
                    ));
                }
            }
        }

        // Inline loot
        List<ContentDefinition.EntityLootDropDef> loot = new ArrayList<>();
        if (t.rawget("loot") instanceof LuaTable lt) {
            for (int i = 1; i <= lt.length(); i++) {
                LuaValue row = lt.rawget(i);
                if (row.isString()) {
                    ItemSpec sp = ItemSpec.parse(row.toString());
                    loot.add(new ContentDefinition.EntityLootDropDef(sp.id(), (float) sp.chance(), sp.count(), sp.count()));
                } else if (row instanceof LuaTable r) {
                    loot.add(new ContentDefinition.EntityLootDropDef(
                            LuaValueCodec.optString(r, "item", "minecraft:diamond"),
                            LuaValueCodec.optFloat(r, "chance", 1.0f),
                            LuaValueCodec.optInt(r, "min", LuaValueCodec.optInt(r, "count", 1)),
                            LuaValueCodec.optInt(r, "max", LuaValueCodec.optInt(r, "count", 1))
                    ));
                }
            }
        }

        return new ContentDefinition.EntityDef(
                id,
                parseMode(LuaValueCodec.optString(t, "mode", "auto")),
                arch,
                LuaValueCodec.optString(t, "name", id),
                LuaValueCodec.optFloat(t, "width", 0.8f),
                LuaValueCodec.optFloat(t, "height", 1.8f),
                LuaValueCodec.optFloat(t, "eye_height", 0f),
                LuaValueCodec.optFloat(t, "scale", 1.0f),
                LuaValueCodec.optFloat(t, "shadow_radius", -1f),
                LuaValueCodec.optBool(t, "fire_immune", false),
                LuaValueCodec.optBool(t, "pushable", true),
                LuaValueCodec.optBool(t, "no_gravity", false),
                LuaValueCodec.optBool(t, "despawnable", true),
                LuaValueCodec.optBool(t, "persistent", false),
                LuaValueCodec.optInt(t, "xp", 5),
                LuaValueCodec.optInt(t, "tracking_range", 64),
                LuaValueCodec.optInt(t, "update_interval", 3),
                attrs,
                LuaValueCodec.optString(t, "model", LuaValueCodec.optString(t, "bbmodel", null)),
                LuaValueCodec.optString(t, "animations", null),
                LuaValueCodec.optString(t, "texture", null),
                LuaValueCodec.optString(t, "emissive_texture", null),
                LuaValueCodec.optString(t, "model_bbmodel_base64", null),
                LuaValueCodec.optString(t, "ambient_sound", null),
                LuaValueCodec.optString(t, "hurt_sound", null),
                LuaValueCodec.optString(t, "death_sound", null),
                LuaValueCodec.optString(t, "step_sound", null),
                egg,
                spawns,
                bossBar,
                usePreset,
                goals,
                targets,
                abilities,
                proj,
                veh,
                tam,
                trades,
                loot
        );
    }

    private static ContentDefinition.FluidDef parseFluidDef(String id, LuaTable t) throws LuaError {
        String preset = LuaValueCodec.optString(t, "preset", "thin");
        boolean thick = "thick".equalsIgnoreCase(preset);
        return new ContentDefinition.FluidDef(
                id,
                preset,
                LuaValueCodec.optString(t, "name", id),
                TextBridge.parseColorInt(LuaValueCodec.optString(t, "tint", "#FFFFFF"), 0xFFFFFF),
                LuaValueCodec.optString(t, "still_texture", thick ? "minecraft:block/lava_still" : "minecraft:block/water_still"),
                LuaValueCodec.optString(t, "flowing_texture", thick ? "minecraft:block/lava_flow" : "minecraft:block/water_flow"),
                LuaValueCodec.optString(t, "render_type", thick ? "solid" : "translucent"),
                LuaValueCodec.optInt(t, "light", thick ? 15 : 0),
                LuaValueCodec.optInt(t, "density", thick ? 3000 : 1000),
                LuaValueCodec.optInt(t, "temperature", thick ? 1300 : 300),
                LuaValueCodec.optInt(t, "viscosity", thick ? 6000 : 1000),
                LuaValueCodec.optInt(t, "tick_rate", thick ? 30 : 5),
                LuaValueCodec.optInt(t, "slope_find_distance", thick ? 2 : 4),
                LuaValueCodec.optInt(t, "level_decrease", thick ? 2 : 1),
                LuaValueCodec.optBool(t, "can_swim", !thick),
                LuaValueCodec.optBool(t, "can_drown", !thick),
                LuaValueCodec.optBool(t, "can_push_entity", true),
                LuaValueCodec.optBool(t, "can_extinguish", !thick),
                LuaValueCodec.optBool(t, "can_convert_to_source", !thick),
                LuaValueCodec.optBool(t, "supports_boating", !thick),
                LuaValueCodec.optBool(t, "no_bucket", false),
                LuaValueCodec.optBool(t, "no_block", false),
                LuaValueCodec.optBool(t, "auto_generate_flowing", false),
                LuaValueCodec.optString(t, "bucket_fill_sound", thick ? "minecraft:item.bucket.fill_lava" : "minecraft:item.bucket.fill"),
                LuaValueCodec.optString(t, "bucket_empty_sound", thick ? "minecraft:item.bucket.empty_lava" : "minecraft:item.bucket.empty"),
                LuaValueCodec.optString(t, "path_type", thick ? "lava" : "water"),
                LuaValueCodec.toStringList(t.rawget("tags"))
        );
    }

    private static ContentDefinition.MobEffectDef parseMobEffectDef(String id, LuaTable t) throws LuaError {
        List<ContentDefinition.AttributeModDef> attrs = new ArrayList<>();
        if (t.rawget("attributes") instanceof LuaTable at) {
            for (int i = 1; i <= at.length(); i++) {
                if (at.rawget(i) instanceof LuaTable row) {
                    attrs.add(new ContentDefinition.AttributeModDef(
                            LuaValueCodec.optString(row, "attribute", "minecraft:generic.movement_speed"),
                            LuaValueCodec.optString(row, "id", ""),
                            LuaValueCodec.optDouble(row, "amount", 0.1),
                            LuaValueCodec.optString(row, "operation", "add_value"),
                            "any"
                    ));
                }
            }
        }
        return new ContentDefinition.MobEffectDef(
                id,
                parseMode(LuaValueCodec.optString(t, "mode", "auto")),
                LuaValueCodec.optString(t, "name", id),
                LuaValueCodec.optString(t, "category", "beneficial"),
                TextBridge.parseColorInt(LuaValueCodec.optString(t, "color", "#55FF55"), 0x55FF55),
                LuaValueCodec.optBool(t, "instant", false),
                LuaValueCodec.optInt(t, "tick_interval", 20),
                attrs,
                LuaValueCodec.optString(t, "icon", LuaValueCodec.optString(t, "texture", null))
        );
    }

    private static ContentDefinition.MenuDef parseMenuDef(String id, LuaTable t) throws LuaError {
        List<ContentDefinition.MenuSlotDef> slots = new ArrayList<>();
        LuaValue slotsVal = t.rawget("slots");
        if (slotsVal instanceof LuaTable st) {
            for (int i = 1; i <= st.length(); i++) {
                LuaTable s = st.rawget(i).checkTable();
                slots.add(new ContentDefinition.MenuSlotDef(
                        LuaValueCodec.optInt(s, "index", i - 1),
                        LuaValueCodec.optInt(s, "x", 8 + ((i - 1) % 9) * 18),
                        LuaValueCodec.optInt(s, "y", 18 + ((i - 1) / 9) * 18),
                        LuaValueCodec.optString(s, "kind", "input"),
                        LuaValueCodec.optString(s, "filter", "*")
                ));
            }
        }
        List<ContentDefinition.MenuButtonDef> buttons = new ArrayList<>();
        LuaValue btnVal = t.rawget("buttons");
        if (btnVal instanceof LuaTable bt) {
            for (int i = 1; i <= bt.length(); i++) {
                LuaTable b = bt.rawget(i).checkTable();
                buttons.add(new ContentDefinition.MenuButtonDef(
                        LuaValueCodec.optString(b, "id", "btn_" + i),
                        LuaValueCodec.optInt(b, "x", 8),
                        LuaValueCodec.optInt(b, "y", 8),
                        LuaValueCodec.optInt(b, "w", LuaValueCodec.optInt(b, "width", 60)),
                        LuaValueCodec.optInt(b, "h", LuaValueCodec.optInt(b, "height", 20)),
                        LuaValueCodec.optString(b, "label", "Click")
                ));
            }
        }
        List<ContentDefinition.MenuBarDef> bars = new ArrayList<>();
        LuaValue barsVal = t.rawget("bars");
        if (barsVal instanceof LuaTable brt) {
            for (int i = 1; i <= brt.length(); i++) {
                LuaTable b = brt.rawget(i).checkTable();
                bars.add(new ContentDefinition.MenuBarDef(
                        LuaValueCodec.optString(b, "id", "bar_" + i),
                        LuaValueCodec.optString(b, "kind", "progress"),
                        LuaValueCodec.optInt(b, "x", 8),
                        LuaValueCodec.optInt(b, "y", 50),
                        LuaValueCodec.optInt(b, "w", LuaValueCodec.optInt(b, "width", 100)),
                        LuaValueCodec.optInt(b, "h", LuaValueCodec.optInt(b, "height", 10)),
                        TextBridge.parseColorInt(LuaValueCodec.optString(b, "color", "#44FF44"), 0x44FF44),
                        LuaValueCodec.optString(b, "data_key", "progress"),
                        LuaValueCodec.optInt(b, "max_value", 100)
                ));
            }
        }
        List<ContentDefinition.MenuPanelDef> panels = new ArrayList<>();
        if (t.rawget("panels") instanceof LuaTable pt) {
            for (int i = 1; i <= pt.length(); i++) {
                LuaTable p = pt.rawget(i).checkTable();
                panels.add(new ContentDefinition.MenuPanelDef(
                        LuaValueCodec.optString(p, "id", "panel_" + i),
                        LuaValueCodec.optInt(p, "x", 8),
                        LuaValueCodec.optInt(p, "y", 8),
                        LuaValueCodec.optInt(p, "w", LuaValueCodec.optInt(p, "width", 100)),
                        LuaValueCodec.optInt(p, "h", LuaValueCodec.optInt(p, "height", 40)),
                        TextBridge.parseColorInt(LuaValueCodec.optString(p, "color", "#CC10131C"), 0xCC10131C),
                        TextBridge.parseColorInt(LuaValueCodec.optString(p, "border_color", "#FF394259"), 0xFF394259)
                ));
            }
        }
        List<ContentDefinition.MenuLabelDef> labels = new ArrayList<>();
        LuaValue labelsVal = t.rawget("labels");
        if (labelsVal.isNil()) labelsVal = t.rawget("texts");
        if (labelsVal instanceof LuaTable lt) {
            for (int i = 1; i <= lt.length(); i++) {
                LuaTable l = lt.rawget(i).checkTable();
                int mw = LuaValueCodec.optInt(l, "max_width", 0);
                if (mw <= 0 && LuaValueCodec.optBool(l, "word_wrap", false)) {
                    mw = Math.max(40, LuaValueCodec.optInt(t, "width", LuaValueCodec.optInt(t, "w", 176)) - LuaValueCodec.optInt(l, "x", 8) - 8);
                }
                labels.add(new ContentDefinition.MenuLabelDef(
                        LuaValueCodec.optString(l, "id", "label_" + i),
                        LuaValueCodec.optInt(l, "x", 8),
                        LuaValueCodec.optInt(l, "y", 8),
                        LuaValueCodec.optString(l, "text", ""),
                        TextBridge.parseColorInt(LuaValueCodec.optString(l, "color", "#FFE6EBF5"), 0xFFE6EBF5),
                        LuaValueCodec.optBool(l, "shadow", true),
                        LuaValueCodec.optBool(l, "centered", false),
                        LuaValueCodec.optFloat(l, "scale", 1.0f),
                        mw
                ));
            }
        }
        List<ContentDefinition.MenuClickableZoneDef> clickZones = new ArrayList<>();
        LuaValue czVal = t.rawget("click_zones");
        if (czVal.isNil()) czVal = t.rawget("clickable_zones");
        if (czVal instanceof LuaTable czt) {
            for (int i = 1; i <= czt.length(); i++) {
                LuaTable z = czt.rawget(i).checkTable();
                clickZones.add(new ContentDefinition.MenuClickableZoneDef(
                        LuaValueCodec.optString(z, "id", "zone_" + i),
                        LuaValueCodec.optInt(z, "x", 8),
                        LuaValueCodec.optInt(z, "y", 8),
                        LuaValueCodec.optInt(z, "w", LuaValueCodec.optInt(z, "width", 60)),
                        LuaValueCodec.optInt(z, "h", LuaValueCodec.optInt(z, "height", 16)),
                        TextBridge.parseColorInt(LuaValueCodec.optString(z, "hover_color", "#33FFFFFF"), 0x33FFFFFF),
                        LuaValueCodec.optString(z, "tooltip", null)
                ));
            }
        }
        boolean includeInv = LuaValueCodec.optBool(t, "player_inventory", true);
        return new ContentDefinition.MenuDef(
                id,
                LuaValueCodec.optString(t, "title", id),
                LuaValueCodec.optInt(t, "width", LuaValueCodec.optInt(t, "w", 176)),
                LuaValueCodec.optInt(t, "height", LuaValueCodec.optInt(t, "h", 166)),
                LuaValueCodec.optString(t, "background", ""),
                includeInv,
                LuaValueCodec.optInt(t, "player_inv_x", 8),
                LuaValueCodec.optInt(t, "player_inv_y", 84),
                slots,
                buttons,
                bars,
                LuaValueCodec.optBool(t, "show_title", true),
                LuaValueCodec.optBool(t, "show_inventory_title", includeInv),
                panels,
                labels,
                clickZones
        );
    }

    private static ContentDefinition.RegistrationMode parseMode(String raw) {
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "dynamic" -> ContentDefinition.RegistrationMode.DYNAMIC;
            case "native" -> ContentDefinition.RegistrationMode.NATIVE;
            default -> ContentDefinition.RegistrationMode.AUTO;
        };
    }

    public static Rarity parseRarity(String raw) {
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "uncommon" -> Rarity.UNCOMMON;
            case "rare" -> Rarity.RARE;
            case "epic" -> Rarity.EPIC;
            default -> Rarity.COMMON;
        };
    }

    public static SoundType parseSoundType(String raw) {
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "wood" -> SoundType.WOOD;
            case "gravel" -> SoundType.GRAVEL;
            case "grass" -> SoundType.GRASS;
            case "metal" -> SoundType.METAL;
            case "glass" -> SoundType.GLASS;
            case "wool" -> SoundType.WOOL;
            case "sand" -> SoundType.SAND;
            case "snow" -> SoundType.SNOW;
            case "amethyst" -> SoundType.AMETHYST;
            case "deepslate" -> SoundType.DEEPSLATE;
            case "slime", "slime_block" -> SoundType.SLIME_BLOCK;
            case "honey", "honey_block" -> SoundType.HONEY_BLOCK;
            case "sculk" -> SoundType.SCULK;
            case "crop" -> SoundType.CROP;
            case "empty", "none" -> SoundType.EMPTY;
            default -> SoundType.STONE;
        };
    }

    public static MapColor parseMapColor(String raw) {
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "none" -> MapColor.NONE;
            case "grass" -> MapColor.GRASS;
            case "sand" -> MapColor.SAND;
            case "wood" -> MapColor.WOOD;
            case "metal" -> MapColor.METAL;
            case "water" -> MapColor.WATER;
            case "fire" -> MapColor.FIRE;
            case "ice" -> MapColor.ICE;
            case "gold" -> MapColor.GOLD;
            case "diamond" -> MapColor.DIAMOND;
            case "emerald" -> MapColor.EMERALD;
            case "deepslate" -> MapColor.DEEPSLATE;
            case "crimson_nylium" -> MapColor.CRIMSON_NYLIUM;
            case "warped_nylium" -> MapColor.WARPED_NYLIUM;
            case "color_black" -> MapColor.COLOR_BLACK;
            case "color_red" -> MapColor.COLOR_RED;
            case "color_blue" -> MapColor.COLOR_BLUE;
            case "color_green" -> MapColor.COLOR_GREEN;
            case "color_purple" -> MapColor.COLOR_PURPLE;
            default -> MapColor.STONE;
        };
    }
}
