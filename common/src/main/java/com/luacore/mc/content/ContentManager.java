package com.luacore.mc.content;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.bridge.TextBridge;
import com.luacore.mc.pack.VirtualPackManager;
import com.luacore.mc.platform.PlatformServices;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.dsl.TextureDecoder;
import com.luacore.runtime.script.ScriptSide;
import com.luacore.runtime.vm.LuaCoreRuntime;
import com.luacore.runtime.vm.LuaValueCodec;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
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
 * Brain of LuaCore's Auto-Promotion Dual-Engine:
 *  - Boot Phase (`bootRegistrationPhase = true`): registers `AUTO` and `NATIVE` items, blocks, effects, tabs NATIVELY.
 *  - Hot-Reload Phase (`bootRegistrationPhase = false`): ANY newly added item/block/menu/effect activates IMMEDIATELY
 *    via polymorphic Dynamic Carriers + 1.21 Data Components — ZERO Minecraft restart required!
 *  - Next Boot: previously-dynamic `AUTO` definitions automatically promote to native registry entries,
 *    and `migrateStackIfPromoted` seamlessly upgrades old dev dynamic stacks!
 */
public final class ContentManager {
    private static final Gson GSON = new GsonBuilder().create();
    private static final Type ITEM_LIST_TYPE = new TypeToken<List<ContentDefinition.ItemDef>>() {}.getType();
    private static final Type BLOCK_LIST_TYPE = new TypeToken<List<ContentDefinition.BlockDef>>() {}.getType();
    private static final Type MENU_LIST_TYPE = new TypeToken<List<ContentDefinition.MenuDef>>() {}.getType();

    private final LuaCoreRuntime runtime;
    private final VirtualPackManager virtualPacks;

    private final Map<String, ContentDefinition.ItemDef> items = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.BlockDef> blocks = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.FluidDef> fluids = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.MobEffectDef> mobEffects = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.ToolTierDef> toolTiers = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.ArmorTierDef> armorTiers = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.CreativeTabDef> creativeTabs = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.MenuDef> menus = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.PortalDef> portals = new ConcurrentHashMap<>();

    // Remote server-pushed definitions (take precedence while connected to a LuaCore server!)
    private final Map<String, ContentDefinition.ItemDef> remoteItems = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.BlockDef> remoteBlocks = new ConcurrentHashMap<>();
    private final Map<String, ContentDefinition.MenuDef> remoteMenus = new ConcurrentHashMap<>();

    private final Set<String> nativeBootItems = ConcurrentHashMap.newKeySet();
    private final Set<String> nativeBootBlocks = ConcurrentHashMap.newKeySet();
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
            ContentDefinition.ItemDef def = parseItemDef(idVal.checkString(), specVal.checkTable());
            registerItemDef(def, specVal.checkTable());
            return ValueFactory.valueOf(def.id());
        }));
        itemsTbl.rawset("modify", LibFunction.create((s, idVal, patchVal) -> {
            String id = ItemSpec.normalizeId(idVal.checkString());
            itemModifications.put(id, LuaValueCodec.tableToMap(patchVal.checkTable()));
            return Constants.TRUE;
        }));
        itemsTbl.rawset("list_dynamic", LibFunction.create(s -> {
            LuaTable out = new LuaTable();
            int i = 1;
            for (String id : items.keySet()) {
                if (!nativeBootItems.contains(id)) out.rawset(i++, ValueFactory.valueOf(id));
            }
            return out;
        }));
        lc.rawset("items", itemsTbl);

        // luacore.blocks
        LuaTable blocksTbl = new LuaTable();
        blocksTbl.rawset("register", LibFunction.create((s, idVal, specVal) -> {
            ContentDefinition.BlockDef def = parseBlockDef(idVal.checkString(), specVal.checkTable());
            registerBlockDef(def, specVal.checkTable());
            return ValueFactory.valueOf(def.id());
        }));
        blocksTbl.rawset("modify", LibFunction.create((s, idVal, patchVal) -> {
            String id = ItemSpec.normalizeId(idVal.checkString());
            blockModifications.put(id, LuaValueCodec.tableToMap(patchVal.checkTable()));
            return Constants.TRUE;
        }));
        lc.rawset("blocks", blocksTbl);

        // luacore.fluids
        LuaTable fluidsTbl = new LuaTable();
        fluidsTbl.rawset("register", LibFunction.create((s, idVal, specVal) -> {
            ContentDefinition.FluidDef def = parseFluidDef(idVal.checkString(), specVal.checkTable());
            fluids.put(def.id(), def);
            generateFluidAssets(def);
            return ValueFactory.valueOf(def.id());
        }));
        lc.rawset("fluids", fluidsTbl);

        // luacore.effects
        LuaTable effectsTbl = new LuaTable();
        effectsTbl.rawset("register", LibFunction.create((s, idVal, specVal) -> {
            ContentDefinition.MobEffectDef def = parseMobEffectDef(idVal.checkString(), specVal.checkTable());
            mobEffects.put(def.id(), def);
            registerCallbacks(def.id(), specVal.checkTable(), List.of("on_tick"));
            return ValueFactory.valueOf(def.id());
        }));
        lc.rawset("effects", effectsTbl);

        // luacore.tool_tiers & luacore.armor_tiers
        LuaTable toolTiersTbl = new LuaTable();
        toolTiersTbl.rawset("register", LibFunction.create((s, idVal, specVal) -> {
            LuaTable t = specVal.checkTable();
            String id = ItemSpec.normalizeId(idVal.checkString());
            toolTiers.put(id, new ContentDefinition.ToolTierDef(
                    id,
                    LuaValueCodec.optInt(t, "uses", LuaValueCodec.optInt(t, "durability", 500)),
                    LuaValueCodec.optFloat(t, "speed", 6.0f),
                    LuaValueCodec.optFloat(t, "attack_damage", 2.0f),
                    LuaValueCodec.optInt(t, "enchantment_value", 14),
                    LuaValueCodec.optString(t, "incorrect_blocks_tag", "minecraft:incorrect_for_iron_tool"),
                    LuaValueCodec.optString(t, "repair_ingredient", "#c:ingots/iron")
            ));
            return ValueFactory.valueOf(id);
        }));
        lc.rawset("tool_tiers", toolTiersTbl);

        LuaTable armorTiersTbl = new LuaTable();
        armorTiersTbl.rawset("register", LibFunction.create((s, idVal, specVal) -> {
            LuaTable t = specVal.checkTable();
            String id = ItemSpec.normalizeId(idVal.checkString());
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
            return ValueFactory.valueOf(id);
        }));
        lc.rawset("armor_tiers", armorTiersTbl);

        // luacore.tabs
        LuaTable tabsTbl = new LuaTable();
        tabsTbl.rawset("register", LibFunction.create((s, idVal, specVal) -> {
            LuaTable t = specVal.checkTable();
            String id = ItemSpec.normalizeId(idVal.checkString());
            creativeTabs.put(id, new ContentDefinition.CreativeTabDef(
                    id,
                    LuaValueCodec.optString(t, "name", id),
                    LuaValueCodec.optString(t, "icon", "minecraft:diamond"),
                    LuaValueCodec.toStringList(t.rawget("items"))
            ));
            return ValueFactory.valueOf(id);
        }));
        lc.rawset("tabs", tabsTbl);

        // luacore.menus (100% Zero-Restart!)
        LuaTable menusTbl = new LuaTable();
        menusTbl.rawset("register", LibFunction.create((s, idVal, specVal) -> {
            ContentDefinition.MenuDef def = parseMenuDef(idVal.checkString(), specVal.checkTable());
            menus.put(def.id(), def);
            registerCallbacks(def.id(), specVal.checkTable(), List.of("on_button", "on_slot_changed", "on_open", "on_close"));
            return ValueFactory.valueOf(def.id());
        }));
        lc.rawset("menus", menusTbl);

        // luacore.portals
        LuaTable portalsTbl = new LuaTable();
        portalsTbl.rawset("register", LibFunction.create((s, idVal, specVal) -> {
            LuaTable t = specVal.checkTable();
            String id = ItemSpec.normalizeId(idVal.checkString());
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
            registerCallbacks(id, t, List.of("before_teleport", "after_teleport"));
            return ValueFactory.valueOf(id);
        }));
        lc.rawset("portals", portalsTbl);

        // luacore.textures (Standalone Base64 PNG & ASCII Pixel-Art Virtual Texture API!)
        LuaTable texturesTbl = new LuaTable();
        texturesTbl.rawset("from_base64", LibFunction.create((s, refVal, b64Val) -> {
            String assetPath = TextureDecoder.normalizeTextureAssetPath(refVal.checkString());
            try {
                byte[] png = TextureDecoder.decodeBase64Png(b64Val.checkString());
                virtualPacks.putAssetBytes(assetPath, png);
                return ValueFactory.valueOf(assetPath);
            } catch (IllegalArgumentException e) {
                throw new LuaError("luacore.textures.from_base64 failed for '" + assetPath + "': " + e.getMessage());
            }
        }));
        texturesTbl.rawset("from_pixels", LibFunction.create((s, refVal, specVal) -> {
            String assetPath = TextureDecoder.normalizeTextureAssetPath(refVal.checkString());
            try {
                byte[] png = decodePixelArtTable(specVal.checkTable());
                virtualPacks.putAssetBytes(assetPath, png);
                return ValueFactory.valueOf(assetPath);
            } catch (IllegalArgumentException e) {
                throw new LuaError("luacore.textures.from_pixels failed for '" + assetPath + "': " + e.getMessage());
            }
        }));
        lc.rawset("textures", texturesTbl);
    }

    /**
     * Deterministic positive CustomModelData ID per logical LuaCore item/block ID so Dynamic Carrier
     * items render their exact custom Base64/pixel-art/PNG model even without native registration!
     */
    public static int computeCustomModelData(String id) {
        CRC32 crc = new CRC32();
        crc.update(ItemSpec.normalizeId(id).getBytes(StandardCharsets.UTF_8));
        return 10_000 + (int) (crc.getValue() % 90_000_000L);
    }

    /**
     * Determines whether an item/block should register natively in BuiltInRegistries at boot
     * or stay on pre-registered Dynamic Carriers (Server Plugin Mode!).
     */
    public boolean shouldRegisterNativelyAtBoot(ContentDefinition.RegistrationMode mode, String serverPluginMode) {
        if (mode == ContentDefinition.RegistrationMode.DYNAMIC) return false;
        if (mode == ContentDefinition.RegistrationMode.NATIVE) return true;
        String cfg = serverPluginMode == null ? "auto" : serverPluginMode.trim().toLowerCase(Locale.ROOT);
        if ("always".equals(cfg)) return false;
        if ("never".equals(cfg)) return true;
        // "auto": Dedicated Server stays 100% Dynamic Carrier mode so clients with empty luacore/ join cleanly!
        return PlatformServices.INSTANCE.isClientSide();
    }

    public void generateCarrierFallbackModels() {
        List<String> itemTypes = List.of("basic", "sword", "pickaxe", "axe", "shovel", "hoe", "shears",
                "helmet", "chestplate", "leggings", "boots", "bow", "music_disc");
        Map<String, List<Map.Entry<Integer, String>>> overridesByType = new LinkedHashMap<>();
        for (String t : itemTypes) overridesByType.put(t, new ArrayList<>());

        for (ContentDefinition.ItemDef def : allItems()) {
            String t = overridesByType.containsKey(def.itemType()) ? def.itemType() : "basic";
            String[] parts = def.id().split(":", 2);
            overridesByType.get(t).add(Map.entry(computeCustomModelData(def.id()), parts[0] + ":item/" + parts[1]));
        }
        // Dynamic block items use the `basic` carrier and point to the block's item model!
        for (ContentDefinition.BlockDef bDef : allBlocks()) {
            if (bDef.noItem()) continue;
            String[] parts = bDef.id().split(":", 2);
            overridesByType.get("basic").add(Map.entry(computeCustomModelData(bDef.id()), parts[0] + ":item/" + parts[1]));
        }

        for (String type : itemTypes) {
            JsonObject model = new JsonObject();
            model.addProperty("parent", isHandheldType(type) ? "minecraft:item/handheld" : "minecraft:item/generated");
            JsonObject textures = new JsonObject();
            textures.addProperty("layer0", "minecraft:item/nether_star");
            model.add("textures", textures);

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
            JsonObject vars = new JsonObject();
            JsonObject v = new JsonObject();
            v.addProperty("model", "minecraft:block/iron_block");
            vars.add("", v);
            bs.add("variants", vars);
            virtualPacks.putAssetJson("assets/luacore/blockstates/dynamic_block_" + bType + ".json", bs);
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

    public void finishBootPhase() {
        this.bootPhase = false;
    }

    public boolean isBootPhase() {
        return bootPhase;
    }

    public void markNativeBootItem(String id) {
        nativeBootItems.add(ItemSpec.normalizeId(id));
    }

    public void markNativeBootBlock(String id) {
        nativeBootBlocks.add(ItemSpec.normalizeId(id));
    }

    public boolean isNativeBootItem(String id) {
        return nativeBootItems.contains(ItemSpec.normalizeId(id));
    }

    public boolean isNativeBootBlock(String id) {
        return nativeBootBlocks.contains(ItemSpec.normalizeId(id));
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

    public Collection<ContentDefinition.FluidDef> allFluids() { return Collections.unmodifiableCollection(fluids.values()); }
    public Collection<ContentDefinition.MobEffectDef> allMobEffects() { return Collections.unmodifiableCollection(mobEffects.values()); }
    public Collection<ContentDefinition.CreativeTabDef> allCreativeTabs() { return Collections.unmodifiableCollection(creativeTabs.values()); }

    public Collection<ContentDefinition.MenuDef> allMenus() {
        if (remoteMenus.isEmpty()) return Collections.unmodifiableCollection(menus.values());
        Map<String, ContentDefinition.MenuDef> merged = new LinkedHashMap<>(menus);
        merged.putAll(remoteMenus);
        return Collections.unmodifiableCollection(merged.values());
    }

    public Collection<ContentDefinition.PortalDef> allPortals() { return Collections.unmodifiableCollection(portals.values()); }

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

    public Optional<ContentDefinition.MenuDef> getMenuDef(String id) {
        String norm = ItemSpec.normalizeId(id);
        ContentDefinition.MenuDef r = remoteMenus.get(norm);
        return Optional.ofNullable(r != null ? r : menus.get(norm));
    }

    public boolean hasRemoteDefinitions() {
        return !remoteItems.isEmpty() || !remoteBlocks.isEmpty() || !remoteMenus.isEmpty();
    }

    public void applyRemoteSnapshotJson(String json) {
        remoteItems.clear();
        remoteBlocks.clear();
        remoteMenus.clear();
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
            if (root.has("menus")) {
                List<ContentDefinition.MenuDef> list = GSON.fromJson(root.get("menus"), MENU_LIST_TYPE);
                if (list != null) list.forEach(d -> remoteMenus.put(ItemSpec.normalizeId(d.id()), d));
            }
            generateCarrierFallbackModels();
            LuaCoreConstants.LOG.info("[ServerSync] Loaded remote definitions: {} items, {} blocks, {} menus.",
                    remoteItems.size(), remoteBlocks.size(), remoteMenus.size());
        } catch (Exception e) {
            LuaCoreConstants.LOG.warn("[ServerSync] Failed parsing remote content snapshot: {}", e.getMessage());
        }
    }

    public void clearRemoteDefinitions() {
        remoteItems.clear();
        remoteBlocks.clear();
        remoteMenus.clear();
        generateCarrierFallbackModels();
    }

    public Map<String, Map<String, Object>> itemModifications() { return itemModifications; }
    public Map<String, Map<String, Object>> blockModifications() { return blockModifications; }

    /**
     * Instantiates a live ItemStack backed by a pre-registered Dynamic Carrier + MC 1.21.1 Data Components!
     * Allows brand-new Lua items added after boot to work immediately with ZERO restart!
     */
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
        // Also allow creating dynamic ItemStacks for hot-added / server-synced blocks!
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

    /**
     * Auto-Migration: if a stack was created as a dev Dynamic Carrier before restart,
     * and its logical ID is now natively registered in BuiltInRegistries.ITEM, promote it cleanly!
     */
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

    public static void applyItemDefComponents(ItemStack stack, ContentDefinition.ItemDef def) {
        if (def.displayName() != null && !def.displayName().isBlank()) {
            stack.set(DataComponents.ITEM_NAME, TextBridge.parseMiniString(def.displayName()));
        }
        if (def.maxStackSize() != 64 && def.durability() <= 0) {
            stack.set(DataComponents.MAX_STACK_SIZE, def.maxStackSize());
        }
        if (def.durability() > 0) {
            stack.set(DataComponents.MAX_STACK_SIZE, 1);
            stack.set(DataComponents.MAX_DAMAGE, def.durability());
        }
        if (def.glow()) {
            stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        }
        stack.set(DataComponents.RARITY, parseRarity(def.rarity()));
        if (!def.tooltips().isEmpty()) {
            List<Component> lines = def.tooltips().stream().map(line -> (Component) TextBridge.parseMiniString(line)).toList();
            stack.set(DataComponents.LORE, new ItemLore(lines));
        }
        if (def.food() != null) {
            FoodProperties.Builder fb = new FoodProperties.Builder()
                    .nutrition(def.food().nutrition())
                    .saturationModifier(def.food().saturation());
            if (def.food().alwaysEdible()) fb.alwaysEdible();
            if (def.food().fastToEat()) fb.fast();
            stack.set(DataComponents.FOOD, fb.build());
        }
        ItemAttributeModifiers attrMods = buildItemAttributes(def);
        if (attrMods != null) {
            stack.set(DataComponents.ATTRIBUTE_MODIFIERS, attrMods);
        }
    }

    public Item.Properties buildNativeItemProperties(ContentDefinition.ItemDef def) {
        Item.Properties props = new Item.Properties()
                .rarity(parseRarity(def.rarity()));
        if (def.durability() > 0) {
            props.durability(def.durability());
        } else {
            props.stacksTo(def.maxStackSize());
        }
        if (def.fireResistant()) {
            props.fireResistant();
        }
        if (def.food() != null) {
            FoodProperties.Builder fb = new FoodProperties.Builder()
                    .nutrition(def.food().nutrition())
                    .saturationModifier(def.food().saturation());
            if (def.food().alwaysEdible()) fb.alwaysEdible();
            if (def.food().fastToEat()) fb.fast();
            props.food(fb.build());
        }
        ItemAttributeModifiers attrMods = buildItemAttributes(def);
        if (attrMods != null) {
            props.attributes(attrMods);
        }
        if (isHandheldType(def.itemType()) || "shears".equals(def.itemType())) {
            props.component(DataComponents.TOOL, new Tool(List.of(), 1.5f, 1));
        }
        return props;
    }

    private static ItemAttributeModifiers buildItemAttributes(ContentDefinition.ItemDef def) {
        String t = def.itemType();
        if (isHandheldType(t)) {
            double dmg = def.attackDamage() > 0 ? def.attackDamage() : defaultAttackDamage(t);
            double spd = def.attackSpeed() != 0 ? def.attackSpeed() : defaultAttackSpeed(t);
            // Minecraft base hand damage is 1.0, so modifier adds (dmg - 1.0) to show exact total Attack Damage
            return ItemAttributeModifiers.builder()
                    .add(Attributes.ATTACK_DAMAGE,
                            new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, Math.max(0.0, dmg - 1.0), AttributeModifier.Operation.ADD_VALUE),
                            EquipmentSlotGroup.MAINHAND)
                    .add(Attributes.ATTACK_SPEED,
                            new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, spd, AttributeModifier.Operation.ADD_VALUE),
                            EquipmentSlotGroup.MAINHAND)
                    .build();
        }
        EquipmentSlotGroup armorGroup = switch (t) {
            case "helmet" -> EquipmentSlotGroup.HEAD;
            case "chestplate" -> EquipmentSlotGroup.CHEST;
            case "leggings" -> EquipmentSlotGroup.LEGS;
            case "boots" -> EquipmentSlotGroup.FEET;
            default -> null;
        };
        if (armorGroup != null) {
            double armor = switch (t) {
                case "helmet", "boots" -> 3.0;
                case "leggings" -> 6.0;
                case "chestplate" -> 8.0;
                default -> 2.0;
            };
            return ItemAttributeModifiers.builder()
                    .add(Attributes.ARMOR,
                            new AttributeModifier(LuaCoreConstants.id("armor_" + t), armor, AttributeModifier.Operation.ADD_VALUE),
                            armorGroup)
                    .build();
        }
        return null;
    }

    private static double defaultAttackDamage(String type) {
        return switch (type) {
            case "sword" -> 7.0;
            case "axe" -> 9.0;
            case "pickaxe" -> 5.0;
            case "shovel" -> 4.5;
            default -> 2.0;
        };
    }

    private static double defaultAttackSpeed(String type) {
        return switch (type) {
            case "sword" -> -2.4;
            case "axe" -> -3.0;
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
        if (!def.opaque()) props.noOcclusion();
        if (def.randomlyTicking()) props.randomTicks();
        if (def.noDrops()) props.noLootTable();
        return props;
    }

    public String serializeDynamicSnapshotJson() {
        JsonObject root = new JsonObject();
        root.add("items", GSON.toJsonTree(items.values()));
        root.add("blocks", GSON.toJsonTree(blocks.values()));
        root.add("menus", GSON.toJsonTree(menus.values()));
        return GSON.toJson(root);
    }

    private void registerItemDef(ContentDefinition.ItemDef def, LuaTable rawTable) throws LuaError {
        items.put(def.id(), def);
        registerCallbacks(def.id(), rawTable, List.of(
                "on_use", "on_finish_using", "on_release_using", "on_hurt_enemy", "on_mine_block", "on_eat"
        ));
        registerInlineItemTextures(def, rawTable);
        generateItemAssets(def);
        if (!bootPhase && !nativeBootItems.contains(def.id())) {
            LuaCoreConstants.LOG.info("[Dual-Engine] Hot-activated dynamic item '{}' without restart!", def.id());
        }
    }

    private void registerBlockDef(ContentDefinition.BlockDef def, LuaTable rawTable) throws LuaError {
        blocks.put(def.id(), def);
        registerCallbacks(def.id(), rawTable, List.of(
                "on_right_click", "on_step_on", "on_random_tick", "on_server_tick", "on_client_tick"
        ));
        Map<String, String> generatedFaceTextures = registerInlineBlockTextures(def, rawTable);
        generateBlockAssets(def, generatedFaceTextures);
        if (!bootPhase && !nativeBootBlocks.contains(def.id())) {
            LuaCoreConstants.LOG.info("[Dual-Engine] Hot-activated dynamic block '{}' without restart!", def.id());
        }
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
                // Per-face pixel art tables: { top = { palette=..., rows=... }, side = ..., bottom = ... }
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
        ScriptSide side = runtime.activeLoadingSide();
        String loc = runtime.activeChunkName();
        for (String hook : hooks) {
            LuaValue v = tbl.rawget(hook);
            if (!v.isNil() && v.type() == Constants.TFUNCTION) {
                runtime.callbackRegistry().register(contentId, hook, side, v, loc);
            }
        }
    }

    private void generateItemAssets(ContentDefinition.ItemDef def) {
        String[] parts = def.id().split(":", 2);
        String ns = parts[0], path = parts[1];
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
        JsonObject variants = new JsonObject();
        JsonObject defaultVar = new JsonObject();
        defaultVar.addProperty("model", modelRef);
        variants.add("", defaultVar);
        blockstate.add("variants", variants);
        virtualPacks.putAssetJson("assets/" + ns + "/blockstates/" + path + ".json", blockstate);

        if (def.model() == null || def.model().isBlank()) {
            JsonObject blockModel = new JsonObject();
            JsonObject textures = new JsonObject();
            String fallbackTex = def.textureAll() != null && !def.textureAll().isBlank()
                    ? def.textureAll() : ns + ":block/" + path;

            if (faceTextures != null && !faceTextures.isEmpty()) {
                if (faceTextures.containsKey("north") || faceTextures.containsKey("south")
                        || faceTextures.containsKey("east") || faceTextures.containsKey("west")) {
                    blockModel.addProperty("parent", "minecraft:block/cube");
                    String side = faceTextures.getOrDefault("side", fallbackTex);
                    String top = faceTextures.getOrDefault("top", faceTextures.getOrDefault("up", side));
                    String bottom = faceTextures.getOrDefault("bottom", faceTextures.getOrDefault("down", top));
                    textures.addProperty("particle", side);
                    textures.addProperty("up", top);
                    textures.addProperty("down", bottom);
                    textures.addProperty("north", faceTextures.getOrDefault("north", side));
                    textures.addProperty("south", faceTextures.getOrDefault("south", side));
                    textures.addProperty("east", faceTextures.getOrDefault("east", side));
                    textures.addProperty("west", faceTextures.getOrDefault("west", side));
                } else {
                    blockModel.addProperty("parent", "minecraft:block/cube_bottom_top");
                    String side = faceTextures.getOrDefault("side", fallbackTex);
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
            itemModel.addProperty("parent", modelRef);
            virtualPacks.putAssetJson("assets/" + ns + "/models/item/" + path + ".json", itemModel);
        }
    }

    private void generateFluidAssets(ContentDefinition.FluidDef def) {
        String[] parts = def.id().split(":", 2);
        String ns = parts[0], path = parts[1];
        if (!def.noBucket()) {
            JsonObject bucketModel = new JsonObject();
            bucketModel.addProperty("parent", "minecraft:item/generated");
            JsonObject textures = new JsonObject();
            textures.addProperty("layer0", "minecraft:item/bucket");
            bucketModel.add("textures", textures);
            virtualPacks.putAssetJson("assets/" + ns + "/models/item/" + path + "_bucket.json", bucketModel);
        }
    }

    private static boolean isHandheldType(String type) {
        return switch (type) {
            case "sword", "pickaxe", "axe", "shovel", "hoe" -> true;
            default -> false;
        };
    }

    private static ContentDefinition.ItemDef parseItemDef(String id, LuaTable t) throws LuaError {
        ContentDefinition.FoodDef food = null;
        LuaValue foodVal = t.rawget("food");
        if (foodVal instanceof LuaTable ft) {
            food = new ContentDefinition.FoodDef(
                    LuaValueCodec.optInt(ft, "nutrition", LuaValueCodec.optInt(ft, "hunger", 4)),
                    LuaValueCodec.optFloat(ft, "saturation", 0.6f),
                    LuaValueCodec.optBool(ft, "always_edible", false),
                    LuaValueCodec.optBool(ft, "fast", false),
                    LuaValueCodec.optBool(ft, "meat", false),
                    List.of()
            );
        }
        return new ContentDefinition.ItemDef(
                id,
                parseMode(LuaValueCodec.optString(t, "mode", "auto")),
                LuaValueCodec.optString(t, "type", "basic"),
                LuaValueCodec.optString(t, "name", null),
                LuaValueCodec.optString(t, "translation_key", null),
                LuaValueCodec.optInt(t, "max_stack_size", LuaValueCodec.optInt(t, "stack_size", 64)),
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
                Map.of(),
                LuaValueCodec.optString(t, "parent_model", null),
                Map.of(),
                LuaValueCodec.toStringList(t.rawget("tags")),
                LuaValueCodec.toStringList(t.rawget("tooltips")),
                Map.of(),
                LuaValueCodec.optString(t, "tab", "luacore:main"),
                food,
                LuaValueCodec.optString(t, "use_animation", "none"),
                LuaValueCodec.optInt(t, "use_duration", 0),
                LuaValueCodec.optString(t, "jukebox_song", null),
                List.of()
        );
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
            beDef = new ContentDefinition.BlockEntityDef(
                    true,
                    LuaValueCodec.optInt(bet, "tick_interval", 1),
                    LuaValueCodec.optInt(bet, "inventory_slots", 0),
                    LuaValueCodec.optInt(bet, "energy_capacity", 0),
                    LuaValueCodec.optInt(bet, "energy_max_receive", 1000),
                    LuaValueCodec.optInt(bet, "energy_max_extract", 1000),
                    LuaValueCodec.optInt(bet, "fluid_capacity", 0),
                    LuaValueCodec.optString(bet, "menu", null),
                    Map.of()
            );
        }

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
                Map.of(),
                LuaValueCodec.optString(t, "model", null),
                LuaValueCodec.optString(t, "tab", "luacore:main"),
                beDef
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

    private static ContentDefinition.MobEffectDef parseMobEffectDef(String id, LuaTable t) {
        return new ContentDefinition.MobEffectDef(
                id,
                parseMode(LuaValueCodec.optString(t, "mode", "auto")),
                LuaValueCodec.optString(t, "name", id),
                LuaValueCodec.optString(t, "category", "beneficial"),
                TextBridge.parseColorInt(LuaValueCodec.optString(t, "color", "#55FF55"), 0x55FF55),
                LuaValueCodec.optBool(t, "instant", false),
                LuaValueCodec.optInt(t, "tick_interval", 20),
                List.of()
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
                        LuaValueCodec.optInt(b, "w", 100),
                        LuaValueCodec.optInt(b, "h", 10),
                        TextBridge.parseColorInt(LuaValueCodec.optString(b, "color", "#44FF44"), 0x44FF44),
                        LuaValueCodec.optString(b, "data_key", "progress"),
                        LuaValueCodec.optInt(b, "max_value", 100)
                ));
            }
        }
        return new ContentDefinition.MenuDef(
                id,
                LuaValueCodec.optString(t, "title", id),
                LuaValueCodec.optInt(t, "width", 176),
                LuaValueCodec.optInt(t, "height", 166),
                LuaValueCodec.optString(t, "background", ""),
                LuaValueCodec.optBool(t, "player_inventory", true),
                LuaValueCodec.optInt(t, "player_inv_x", 8),
                LuaValueCodec.optInt(t, "player_inv_y", 84),
                slots,
                buttons,
                bars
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
