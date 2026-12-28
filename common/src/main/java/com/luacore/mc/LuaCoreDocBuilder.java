package com.luacore.mc;

import com.luacore.mc.api.LuaCorePlugin;
import com.luacore.mc.content.ContentManager;
import com.luacore.runtime.docs.DocModel;
import com.luacore.runtime.docs.DocModel.ClassDoc;
import com.luacore.runtime.docs.DocModel.EventDoc;
import com.luacore.runtime.docs.DocModel.FieldDoc;
import com.luacore.runtime.docs.DocModel.FunctionDoc;
import com.luacore.runtime.docs.DocModel.ParamDoc;
import com.luacore.runtime.dsl.ContentDefinition;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Builds the complete, 1:1 verified {@link DocModel} IR powering BOTH `/luacore dump`
 * (LuaLS `---@meta` IDE autocomplete) and `/luacore docs` (offline single-file HTML reference).
 */
public final class LuaCoreDocBuilder {
    private LuaCoreDocBuilder() {}

    public static DocModel build(LuaCoreMod mod, List<LuaCorePlugin> plugins) {
        DocModel model = new DocModel();

        // 1. Live registry literal unions (vanilla + all Java mods + LuaCore native AND zero-restart dynamic content!)
        TreeSet<String> itemIds = new TreeSet<>();
        TreeSet<String> blockIds = new TreeSet<>();
        TreeSet<String> fluidIds = new TreeSet<>();
        TreeSet<String> entityIds = new TreeSet<>();
        TreeSet<String> soundIds = new TreeSet<>();
        TreeSet<String> effectIds = new TreeSet<>();

        BuiltInRegistries.ITEM.keySet().forEach(k -> itemIds.add(k.toString()));
        BuiltInRegistries.BLOCK.keySet().forEach(k -> blockIds.add(k.toString()));
        BuiltInRegistries.FLUID.keySet().forEach(k -> fluidIds.add(k.toString()));
        BuiltInRegistries.ENTITY_TYPE.keySet().forEach(k -> entityIds.add(k.toString()));
        BuiltInRegistries.SOUND_EVENT.keySet().forEach(k -> soundIds.add(k.toString()));
        BuiltInRegistries.MOB_EFFECT.keySet().forEach(k -> effectIds.add(k.toString()));

        if (mod != null && mod.contentManager() != null) {
            ContentManager cm = mod.contentManager();
            for (ContentDefinition.ItemDef item : cm.allItems()) {
                itemIds.add(item.id());
            }
            for (ContentDefinition.BlockDef block : cm.allBlocks()) {
                blockIds.add(block.id());
                if (!block.noItem()) {
                    itemIds.add(block.id());
                }
            }
            for (ContentDefinition.EntityDef entity : cm.allEntities()) {
                entityIds.add(entity.id());
                if (entity.spawnEgg() != null && entity.spawnEgg().enabled()) {
                    itemIds.add(entity.id() + "_spawn_egg");
                }
            }
            for (ContentDefinition.FluidDef fluid : cm.allFluids()) {
                fluidIds.add(fluid.id());
            }
            for (ContentDefinition.MobEffectDef eff : cm.allMobEffects()) {
                effectIds.add(eff.id());
            }
        }

        model.addLiteralAlias("ItemId", new ArrayList<>(itemIds));
        model.addLiteralAlias("BlockId", new ArrayList<>(blockIds));
        model.addLiteralAlias("FluidId", new ArrayList<>(fluidIds));
        model.addLiteralAlias("EntityId", new ArrayList<>(entityIds));
        model.addLiteralAlias("SoundId", new ArrayList<>(soundIds));
        model.addLiteralAlias("MobEffectId", new ArrayList<>(effectIds));
        model.addLiteralAlias("TagId", List.of(
                "#minecraft:planks", "#minecraft:logs", "#minecraft:stone_ore_replaceables",
                "#minecraft:deepslate_ore_replaceables", "#minecraft:mineable/pickaxe",
                "#minecraft:mineable/axe", "#minecraft:mineable/shovel", "#minecraft:needs_iron_tool",
                "#minecraft:needs_diamond_tool", "#minecraft:pickaxes", "#minecraft:axes",
                "#minecraft:shovels", "#minecraft:swords", "#minecraft:is_overworld",
                "#minecraft:is_nether", "#minecraft:is_end", "#c:ingots/iron", "#c:gems/diamond"
        ));

        // 2. Globals
        model.addGlobal("luacore", "LuaCore");
        model.addGlobal("console", "LuaCoreConsole");
        model.addGlobal("log", "LuaCoreConsole");

        // 3. Console / Logging
        model.addClass(new ClassDoc("LuaCoreConsole", "Structured logger writing to Minecraft latest.log and luacore/logs/",
                List.of(), List.of(
                        fn("info", "Log an informational message", List.of(p("msg", "any", false, "Message")), "nil"),
                        fn("warn", "Log a warning message", List.of(p("msg", "any", false, "Message")), "nil"),
                        fn("error", "Log an error message", List.of(p("msg", "any", false, "Message")), "nil"),
                        fn("debug", "Log a debug message", List.of(p("msg", "any", false, "Message")), "nil")
                )));

        // 4. Root `luacore` namespace
        model.addClass(new ClassDoc("LuaCore", "Root LuaCore scripting & modloader API",
                List.of(
                        f("items", "LuaCoreItems", "Item registration & modification (Auto-Promotion Dual-Engine)"),
                        f("blocks", "LuaCoreBlocks", "Block & BlockEntity registration & modification"),
                        f("entities", "LuaCoreEntities", "Custom mobs, bosses, NPCs, animals, projectiles, vehicles & displays"),
                        f("models", "LuaCoreModels", "3D Blockbench (.bbmodel / .geo.json / .animation.json / .json) registration"),
                        f("fluids", "LuaCoreFluids", "Real FlowingFluid + LiquidBlock + BucketItem registration"),
                        f("portals", "LuaCorePortals", "Custom vertical & flat cross-dimension portals"),
                        f("effects", "LuaCoreEffects", "Custom MobEffect registration"),
                        f("tool_tiers", "LuaCoreToolTiers", "Custom tool material tiers"),
                        f("armor_tiers", "LuaCoreArmorTiers", "Custom armor material tiers"),
                        f("tabs", "LuaCoreTabs", "Custom Creative Mode tabs"),
                        f("menus", "LuaCoreMenus", "Zero-restart Dynamic Container Menus"),
                        f("textures", "LuaCoreTextures", "Inline Base64 PNG & Pixel-Art virtual textures"),
                        f("keybinds", "LuaCoreKeybinds", "Custom client keybinds"),
                        f("recipes", "LuaCoreRecipes", "Vanilla, custom, modify_result & schema-driven recipes"),
                        f("tags", "LuaCoreTags", "Registry tag manipulation"),
                        f("loot", "LuaCoreLoot", "Built-in Loot Engine (block, entity, chest, fishing)"),
                        f("worldgen", "LuaCoreWorldgen", "Live Worldgen DSL (ores, feature removal & structures)"),
                        f("structures", "LuaCoreStructures", "Native Structures DSL (.nbt + inline ASCII layers)"),
                        f("guides", "LuaCoreGuides", "Optional GuideME virtual book & localized Markdown generator"),
                        f("gameplay", "LuaCoreGameplay", "Villager trades, wandering trades, brewing, fuels, strippables, tillables"),
                        f("events", "LuaCoreEvents", "Target-indexed priority EventBus"),
                        f("commands", "LuaCoreCommands", "Custom chat commands (basic & Brigadier)"),
                        f("tooltips", "LuaCoreTooltips", "Server-synced static & live dynamic item tooltips"),
                        f("recipe_viewer", "LuaCoreRecipeViewer", "Unified JEI/REI/EMI API + custom machine categories"),
                        f("curios", "LuaCoreCurios", "Optional Curios API (NeoForge) & Trinkets (Fabric) slot registration"),
                        f("trinkets", "LuaCoreCurios", "Alias for luacore.curios"),
                        f("hud", "LuaCoreHud", "Client/server Painter v2 HUD overlays"),
                        f("lang", "LuaCoreLang", "Dynamic client localization overrides"),
                        f("network", "LuaCoreNetwork", "Bidirectional client <-> server custom packets"),
                        f("data", "LuaCoreData", "Server/world persistent NBT & packmode helpers"),
                        f("mod", "LuaCoreActiveMod", "Metadata & live config of the currently executing LuaCore mod"),
                        f("mods", "LuaCoreMods", "Query all installed Java and LuaCore mods, versions, hashes and statuses"),
                        f("config", "LuaCoreModConfig", "Read/write per-mod schema configuration (luacore/config/mods/<id>.json)"),
                        f("api", "LuaCoreApi", "LuaCore-to-LuaCore cross-mod addon API bus (export/get/has/list)"),
                        f("registries", "LuaCoreRegistries", "Universal registry inspector & accessor for any vanilla or modded registry"),
                        f("java", "LuaCoreJava", "Safe Java mod addon reflection bridge (ClassFilter + LAN sandbox)"),
                        f("native", "LuaCoreNative", "Subscribe directly to native NeoForge/Fabric loader events"),
                        f("sounds", "LuaCoreSounds", "Zero-restart custom .ogg sound registration"),
                        f("screens", "LuaCoreScreens", "Modloader-grade GUI screen customization & custom Lua screens"),
                        f("client", "LuaCoreClient", "Client toast notifications and LuaCore Mods screen launcher")
                ), List.of()));

        // 5. All Spec tables (enable instant field autocomplete inside register(...) calls!)
        addSpecClasses(model);

        // 6. All LuaCore namespace classes
        addNamespaceClasses(model);

        // 7. All live runtime wrapper classes (1:1 with WorldBridge, ItemBridge, LuaCoreBlockEntity, AddonBridge)
        addRuntimeWrapperClasses(model);

        // 8. Core events
        for (String[] ev : List.of(
                new String[]{"startup.init", "startup", "false", "", "EventContext", "Early startup hook"},
                new String[]{"server.loaded", "server", "false", "", "EventContext", "Server loaded"},
                new String[]{"server.unloaded", "server", "false", "", "EventContext", "Server unloading"},
                new String[]{"server.tick", "server", "false", "", "EventContext", "Every server tick (20 Hz)"},
                new String[]{"server.recipes", "server", "false", "", "EventContext", "Recipe registration & removal"},
                new String[]{"server.tags", "server", "false", "", "EventContext", "Tag modification"},
                new String[]{"server.generate_data", "server", "false", "", "EventContext", "Virtual datapack generation"},
                new String[]{"server.basic_command", "server", "true", "string", "EventContext", "Top-level basic command handler"},
                new String[]{"block.broken", "common", "true", "BlockId", "EventContext", "Fired before a block is broken"},
                new String[]{"block.placed", "common", "true", "BlockId", "EventContext", "Fired when a block is placed"},
                new String[]{"block.right_clicked", "common", "true", "BlockId", "EventContext", "Fired on block right-click"},
                new String[]{"block.left_clicked", "common", "true", "BlockId", "EventContext", "Fired on block left-click"},
                new String[]{"item.right_clicked", "common", "true", "ItemId", "EventContext", "Fired on item air right-click"},
                new String[]{"item.crafted", "common", "false", "ItemId", "EventContext", "Fired when an item is crafted"},
                new String[]{"item.food_eaten", "common", "true", "ItemId", "EventContext", "Fired when food is eaten"},
                new String[]{"entity.hurt", "server", "true", "EntityId", "EventContext", "Fired when a living entity is hurt"},
                new String[]{"entity.death", "server", "true", "EntityId", "EventContext", "Fired when a living entity dies"},
                new String[]{"entity.spawned", "server", "true", "EntityId", "EventContext", "Fired when an entity spawns"},
                new String[]{"player.logged_in", "server", "false", "", "EventContext", "Player joined server"},
                new String[]{"player.logged_out", "server", "false", "", "EventContext", "Player disconnected"},
                new String[]{"player.respawned", "server", "false", "", "EventContext", "Player respawned"},
                new String[]{"player.tick", "server", "false", "", "EventContext", "Per-player server tick"},
                new String[]{"player.chat", "server", "true", "", "EventContext", "Player chat message (cancellable)"},
                new String[]{"player.after_chat", "server", "false", "", "EventContext", "Post-chat hook (reply prints AFTER player message!)"},
                new String[]{"player.stage_added", "server", "false", "string", "EventContext", "Player gained a stage"},
                new String[]{"player.stage_removed", "server", "false", "string", "EventContext", "Player lost a stage"},
                new String[]{"level.before_explosion", "server", "true", "string", "EventContext", "Cancellable explosion hook"},
                new String[]{"network.data_received", "common", "true", "string", "EventContext", "Unified bidirectional custom data packet"}
        )) {
            model.addEvent(new EventDoc(ev[0], ev[1], Boolean.parseBoolean(ev[2]), ev[3], ev[4], ev[5]));
        }

        if (plugins != null) {
            for (LuaCorePlugin plugin : plugins) {
                plugin.contributeDocs(model);
            }
        }
        return model;
    }

    private static void addSpecClasses(DocModel model) {
        model.addClass(new ClassDoc("CurioItemSpec", "Curios (NeoForge) / Trinkets (Fabric) accessory options on an item",
                List.of(
                        f("slot?", "string", "Single slot ID (e.g. 'ring', 'battery', 'chest/amulet')"),
                        f("slots?", "string[]", "Multiple compatible slot IDs"),
                        f("equip_from_use?", "boolean", "Allow right-click to equip directly (default true)"),
                        f("drop_rule?", "\"default\"|\"keep\"|\"destroy\"|\"always_drop\"", "Death drop behavior"),
                        f("render_3d?", "boolean", "Render 3D Blockbench model on wearer (default true)"),
                        f("model_3d?", "string", "3D .bbmodel / .geo.json model reference"),
                        f("attach_bone?", "\"auto\"|\"head\"|\"body\"|\"right_arm\"|\"left_arm\"|\"right_leg\"|\"left_leg\"", "Humanoid bone anchor"),
                        f("offset?", "number[]", "{ x, y, z } translation offset in HumanoidModel limb space"),
                        f("rotation?", "number[]", "{ rx, ry, rz } rotation in degrees"),
                        f("scale?", "number", "3D render scale multiplier"),
                        f("attributes?", "table[]", "Attribute modifiers applied while equipped"),
                        f("on_equip?", "fun(ctx: CurioCallbackContext)", "Callback when equipped"),
                        f("on_unequip?", "fun(ctx: CurioCallbackContext)", "Callback when unequipped"),
                        f("on_tick?", "fun(ctx: CurioCallbackContext)", "Periodic tick callback while equipped")
                ), List.of()));

        model.addClass(new ClassDoc("ItemRegisterSpec", "Specification table for luacore.items.register(id, spec)",
                List.of(
                        f("type?", "\"basic\"|\"sword\"|\"pickaxe\"|\"axe\"|\"shovel\"|\"hoe\"|\"paxel\"|\"shears\"|\"helmet\"|\"chestplate\"|\"leggings\"|\"boots\"|\"bow\"|\"music_disc\"|\"spawn_egg\"", "Item archetype"),
                        f("mode?", "\"auto\"|\"dynamic\"|\"native\"", "Dual-Engine registration mode (default auto)"),
                        f("name?", "TextLike", "Display name (supports MiniMessage tags like <aqua><bold>...)"),
                        f("rarity?", "\"common\"|\"uncommon\"|\"rare\"|\"epic\"", "Item rarity"),
                        f("max_stack_size?", "integer", "Max stack size (default 64, or 1 for energy/curio items)"),
                        f("durability?", "integer", "Max durability"),
                        f("tier?", "string", "Tool or armor tier ID"),
                        f("attack_damage?", "number", "Bonus attack damage"),
                        f("attack_speed?", "number", "Attack speed modifier"),
                        f("burn_time?", "integer", "Furnace burn time in ticks"),
                        f("fire_resistant?", "boolean", "Immune to fire/lava like Netherite"),
                        f("glow?", "boolean", "Always display enchantment glint"),
                        f("energy_capacity?", "integer", "Built-in Forge Energy (FE) capacity"),
                        f("energy_bar_color?", "string", "Hex color for durability-style FE charge bar (e.g. '#00E5FF')"),
                        f("texture?", "string", "2D item texture ref (e.g. 'my_mod:item/sword')"),
                        f("texture_base64?", "string", "Inline Base64-encoded PNG texture"),
                        f("texture_pixels?", "table", "Inline ASCII pixel-art table { palette = {...}, rows = {...} }"),
                        f("model_3d?", "string", "3D Blockbench .bbmodel / .geo.json model ref"),
                        f("armor_model?", "string", "3D Blockbench humanoid armor .bbmodel ref"),
                        f("animations_3d?", "string", "Optional external Bedrock .animation.json ref"),
                        f("emissive_texture?", "string", "Optional full-bright emissive overlay texture"),
                        f("tab?", "string", "Creative tab ID"),
                        f("tags?", "string[]", "Item tags (e.g. { '#minecraft:pickaxes' })"),
                        f("tooltips?", "string[]", "Static MiniMessage tooltip lines"),
                        f("attributes?", "table[]", "Equipped attribute modifiers"),
                        f("food?", "table", "Food properties { nutrition, saturation, always_edible, fast, effects }"),
                        f("curio?", "CurioItemSpec|string", "Curios/Trinkets wearable accessory config"),
                        f("on_use?", "fun(ctx: ItemCallbackContext)", "Right-click use callback"),
                        f("on_hurt_enemy?", "fun(ctx: ItemCallbackContext)", "Melee hit callback"),
                        f("on_mine_block?", "fun(ctx: ItemCallbackContext)", "Block mining callback")
                ), List.of()));

        model.addClass(new ClassDoc("BlockEntitySpec", "BlockEntity config inside luacore.blocks.register(id, { block_entity = ... })",
                List.of(
                        f("tick_interval?", "integer", "Server tick cadence in ticks (default 1)"),
                        f("inventory_slots?", "integer", "Container slot count (hopper/pipe compatible)"),
                        f("energy_capacity?", "integer", "Internal FE energy buffer capacity"),
                        f("energy_max_receive?", "integer", "Max external cable FE input per call (set 0 for generators)"),
                        f("energy_max_extract?", "integer", "Max FE extraction per call"),
                        f("fluid_capacity?", "integer", "Internal fluid tank capacity in mB"),
                        f("menu?", "string", "Dynamic menu ID opened automatically on right-click"),
                        f("default_data?", "table", "Default persistent NBT keys on new BlockEntities")
                ), List.of()));

        model.addClass(new ClassDoc("BlockRegisterSpec", "Specification table for luacore.blocks.register(id, spec)",
                List.of(
                        f("type?", "\"basic\"|\"slab\"|\"stairs\"|\"fence\"|\"wall\"|\"button\"|\"pressure_plate\"|\"falling\"|\"crop\"|\"cardinal\"|\"detector\"", "Block archetype"),
                        f("mode?", "\"auto\"|\"dynamic\"|\"native\"", "Dual-Engine registration mode"),
                        f("name?", "TextLike", "Display name (MiniMessage supported)"),
                        f("hardness?", "number", "Mining hardness"),
                        f("resistance?", "number", "Explosion resistance"),
                        f("requires_tool?", "boolean", "Require matching tool tag to drop"),
                        f("sound?", "string", "Sound preset ('stone', 'metal', 'wood', 'glass', 'sand', 'grass', 'deepslate')"),
                        f("light?", "integer", "Light level 0..15"),
                        f("opaque?", "boolean", "Whether block occludes light/faces (set false for 3D models & hitboxes)"),
                        f("no_item?", "boolean", "Do not register a BlockItem"),
                        f("no_drops?", "boolean", "Drop nothing when broken"),
                        f("texture?", "string", "Block texture ref (all faces)"),
                        f("texture_base64?", "string|table", "Inline Base64 PNG (single or per-face { top, bottom, side })"),
                        f("texture_pixels?", "table", "Inline ASCII pixel-art texture"),
                        f("model?", "string", "Custom Java block model JSON ref"),
                        f("model_3d?", "string", "3D Blockbench .bbmodel / .geo.json ref"),
                        f("boxes?", "number[][]", "Custom collision/outline VoxelShape boxes in 0..16 pixel coordinates"),
                        f("tags?", "string[]", "Block tags (e.g. { '#minecraft:mineable/pickaxe' })"),
                        f("tab?", "string", "Creative tab ID"),
                        f("block_entity?", "BlockEntitySpec", "BlockEntity storage, energy, fluid, menu & ticking config"),
                        f("on_server_tick?", "fun(ctx: BlockCallbackContext)", "Periodic server BlockEntity tick callback"),
                        f("on_right_click?", "fun(ctx: BlockCallbackContext): boolean?", "Right-click block callback (return true to consume)"),
                        f("on_step_on?", "fun(ctx: BlockCallbackContext)", "Entity step-on callback"),
                        f("on_neighbor_change?", "fun(ctx: BlockCallbackContext)", "Redstone / neighbor update callback")
                ), List.of()));

        model.addClass(new ClassDoc("EntityRegisterSpec", "Specification table for luacore.entities.register(id, spec)",
                List.of(
                        f("archetype?", "\"monster\"|\"boss\"|\"animal\"|\"passive\"|\"npc\"|\"flying\"|\"aquatic\"|\"projectile\"|\"vehicle\"|\"display\"", "Entity archetype"),
                        f("name?", "TextLike", "Display name"),
                        f("width?", "number", "Hitbox width in blocks"),
                        f("height?", "number", "Hitbox height in blocks"),
                        f("scale?", "number", "Visual & hitbox scale multiplier"),
                        f("xp?", "integer", "XP dropped on death"),
                        f("model?", "string", "3D Blockbench .bbmodel / .geo.json ref"),
                        f("animations?", "string", "Optional Bedrock .animation.json ref"),
                        f("texture?", "string", "Optional explicit skin override texture"),
                        f("attributes?", "table", "{ max_health, movement_speed, attack_damage, armor, follow_range }"),
                        f("spawn_egg?", "table", "{ enabled, primary, secondary, texture, tab }"),
                        f("biome_spawns?", "table[]", "Natural world spawn rules { biomes, weight, min, max, category }"),
                        f("loot?", "table[]", "Guaranteed/chance drops { item, chance, min, max }"),
                        f("ai?", "table", "Hybrid AI goals & target selectors"),
                        f("abilities?", "table[]", "Boss / mob cooldown abilities"),
                        f("on_spawn?", "fun(ctx: EntityCallbackContext)", "Entity spawn callback"),
                        f("on_tick?", "fun(ctx: EntityCallbackContext)", "Server tick callback"),
                        f("on_attack?", "fun(ctx: EntityCallbackContext)", "Melee attack callback"),
                        f("on_hurt?", "fun(ctx: EntityCallbackContext)", "Hurt callback"),
                        f("on_death?", "fun(ctx: EntityCallbackContext)", "Death callback")
                ), List.of()));

        model.addClass(new ClassDoc("MenuRegisterSpec", "Specification table for luacore.menus.register(id, spec)",
                List.of(
                        f("title?", "TextLike", "Menu title (MiniMessage supported)"),
                        f("width?", "integer", "GUI width in pixels (default 176)"),
                        f("height?", "integer", "GUI height in pixels (default 166)"),
                        f("background?", "string", "Optional custom background texture"),
                        f("player_inventory?", "boolean", "Include player 36-slot inventory (default true)"),
                        f("panels?", "table[]", "Decorative panels { x, y, w, h, color, border }"),
                        f("slots?", "table[]", "Container slots { index, x, y, kind, filter }"),
                        f("bars?", "table[]", "Live synced 32-bit bars { id, kind='energy'|'fluid'|'progress', x, y, w, h, color, data_key, max_value }"),
                        f("labels?", "table[]", "Text labels { x, y, text, scale, color, centered, max_width }"),
                        f("buttons?", "table[]", "Clickable buttons { id, x, y, w, h, label }"),
                        f("on_button?", "fun(ctx: MenuCallbackContext)", "Button/zone click callback"),
                        f("on_slot_changed?", "fun(ctx: MenuCallbackContext)", "Slot content change callback"),
                        f("on_open?", "fun(ctx: MenuCallbackContext)", "Menu opened callback"),
                        f("on_close?", "fun(ctx: MenuCallbackContext)", "Menu closed callback")
                ), List.of()));

        model.addClass(new ClassDoc("HudWidgetSpec", "HUD overlay widget spec for player:hud_set(id, spec)",
                List.of(
                        f("type", "\"rect\"|\"text\"|\"bar\"|\"vbar\"|\"item\"|\"texture\"", "Widget visual type"),
                        f("visible?", "boolean", "Whether widget is visible (default true)"),
                        f("x?", "number", "Horizontal offset in pixels"),
                        f("y?", "number", "Vertical offset in pixels"),
                        f("z?", "number", "Draw z-order"),
                        f("w?", "number", "Width in pixels"),
                        f("h?", "number", "Height in pixels"),
                        f("width_pct?", "number", "Relative width 0.0..1.0 of screen width"),
                        f("height_pct?", "number", "Relative height 0.0..1.0 of screen height"),
                        f("align_x?", "\"left\"|\"center\"|\"right\"", "Horizontal anchor"),
                        f("align_y?", "\"top\"|\"center\"|\"bottom\"", "Vertical anchor"),
                        f("color?", "string", "Primary ARGB/RGB hex color (e.g. '#00E5FF')"),
                        f("color_bottom?", "string", "Gradient bottom hex color for vbar"),
                        f("progress?", "number", "Fill fraction 0.0..1.0 for bar/vbar"),
                        f("shimmer?", "boolean", "Animated glossy energy shimmer sweep"),
                        f("text?", "TextLike", "MiniMessage text for type='text'"),
                        f("scale?", "number", "Text scale multiplier"),
                        f("shadow?", "boolean", "Drop shadow on text"),
                        f("item?", "ItemId|string", "Item icon for type='item'"),
                        f("texture?", "string", "Texture ref for type='texture'")
                ), List.of()));
    }

    private static void addNamespaceClasses(DocModel model) {
        model.addClass(new ClassDoc("LuaCoreItems", "Custom Item registration & modification (Dual-Engine)",
                List.of(), List.of(
                        fn("register", "Register a custom item", List.of(p("id", "string", false, "Namespaced item ID"), p("spec", "ItemRegisterSpec", false, "Item definition table")), "string"),
                        fn("modify", "Patch properties of an existing item", List.of(p("id", "ItemId", false, "Target item ID"), p("patch", "table", false, "Patch properties")), "boolean"),
                        fn("list_dynamic", "List dynamic carrier items active without restart", List.of(), "string[]")
                )));

        model.addClass(new ClassDoc("LuaCoreBlocks", "Custom Block & BlockEntity registration & modification",
                List.of(), List.of(
                        fn("register", "Register a custom block or BlockEntity", List.of(p("id", "string", false, "Namespaced block ID"), p("spec", "BlockRegisterSpec", false, "Block definition table")), "string"),
                        fn("modify", "Patch properties of an existing block", List.of(p("id", "BlockId", false, "Target block ID"), p("patch", "table", false, "Patch properties")), "boolean")
                )));

        model.addClass(new ClassDoc("LuaCoreEntities", "Custom Entity registration (Dual-Engine + 3D Blockbench + AI)",
                List.of(), List.of(
                        fn("register", "Register a custom mob, boss, NPC, animal, projectile, vehicle, or display", List.of(p("id", "string", false, "Namespaced entity ID"), p("spec", "EntityRegisterSpec", false, "Entity definition table")), "string"),
                        fn("list", "List all registered custom entity IDs", List.of(), "string[]")
                )));

        model.addClass(new ClassDoc("LuaCoreModels", "Inline 3D Blockbench model registration",
                List.of(), List.of(
                        fn("register_bbmodel", "Register raw JSON or Base64 .bbmodel directly in virtual assets", List.of(p("ref", "string", false, "Model reference"), p("data", "string", false, "Raw JSON or Base64")), "string"),
                        fn("register_json", "Register a Java/Bedrock JSON model table in virtual assets", List.of(p("ref", "string", false, "Model reference"), p("model", "table", false, "Model JSON table")), "string")
                )));

        model.addClass(new ClassDoc("LuaCoreFluids", "Real FlowingFluid + LiquidBlock + BucketItem registration",
                List.of(), List.of(
                        fn("register", "Register a custom fluid", List.of(p("id", "string", false, "Namespaced fluid ID"), p("spec", "table", false, "Fluid spec")), "string")
                )));

        model.addClass(new ClassDoc("LuaCorePortals", "Custom cross-dimension portals",
                List.of(), List.of(
                        fn("register", "Register a custom portal", List.of(p("id", "string", false, "Namespaced portal ID"), p("spec", "table", false, "Portal spec")), "string")
                )));

        model.addClass(new ClassDoc("LuaCoreEffects", "Custom MobEffect registration",
                List.of(), List.of(
                        fn("register", "Register a custom MobEffect", List.of(p("id", "string", false, "Namespaced effect ID"), p("spec", "table", false, "Effect spec { name, category, color, attributes, on_tick }")), "string")
                )));

        model.addClass(new ClassDoc("LuaCoreToolTiers", "Custom tool material tiers",
                List.of(), List.of(
                        fn("register", "Register a custom tool material tier", List.of(p("id", "string", false, "Tier ID"), p("spec", "table", false, "{ uses, speed, attack_damage, enchantment_value, incorrect_blocks_tag, repair_ingredient }")), "string")
                )));

        model.addClass(new ClassDoc("LuaCoreArmorTiers", "Custom armor material tiers",
                List.of(), List.of(
                        fn("register", "Register a custom armor material tier", List.of(p("id", "string", false, "Tier ID"), p("spec", "table", false, "{ durability_multiplier, slot_protections, enchantment_value, toughness, knockback_resistance, equip_sound, repair_ingredient }")), "string")
                )));

        model.addClass(new ClassDoc("LuaCoreTabs", "Custom Creative Mode tabs",
                List.of(), List.of(
                        fn("register", "Register a custom Creative Mode tab", List.of(p("id", "string", false, "Tab ID"), p("spec", "table", false, "{ name, icon, items }")), "string")
                )));

        model.addClass(new ClassDoc("LuaCoreMenus", "Zero-restart Dynamic Container Menus",
                List.of(), List.of(
                        fn("register", "Register a dynamic container GUI menu", List.of(p("id", "string", false, "Menu ID"), p("spec", "MenuRegisterSpec", false, "Menu layout & callbacks")), "string")
                )));

        model.addClass(new ClassDoc("LuaCoreTextures", "Standalone Base64 PNG & ASCII Pixel-Art virtual textures",
                List.of(), List.of(
                        fn("from_base64", "Decode a Base64 PNG into the virtual resource pack", List.of(p("ref", "string", false, "Texture reference"), p("base64", "string", false, "Base64 PNG data")), "string"),
                        fn("from_pixels", "Render an ASCII pixel-art table into a virtual PNG texture", List.of(p("ref", "string", false, "Texture reference"), p("spec", "table", false, "{ palette = {...}, rows = {...} }")), "string")
                )));

        model.addClass(new ClassDoc("LuaCoreKeybinds", "Custom client keybind registration",
                List.of(), List.of(
                        fn("register", "Register a client keybind", List.of(p("id", "string", false, "Keybind ID"), p("spec", "table", false, "{ key, category, on_press }")), "boolean")
                )));

        model.addClass(new ClassDoc("LuaCoreRecipes", "Recipe engine (shaped, shapeless, smelting, blasting, smoking, stonecutting, smithing, modify_result, custom JSON)",
                List.of(), List.of(
                        fn("shaped", "Add a shaped crafting recipe (supports modify_result callback!)", List.of(p("spec", "table", false, "{ id?, output, pattern, key, modify_result? }")), "string"),
                        fn("shapeless", "Add a shapeless crafting recipe", List.of(p("spec", "table", false, "{ id?, output, ingredients, modify_result? }")), "string"),
                        fn("smelting", "Add a furnace smelting recipe", List.of(p("spec", "table", false, "{ id?, input, output, xp?, time? }")), "string"),
                        fn("blasting", "Add a blast furnace recipe", List.of(p("spec", "table", false, "{ id?, input, output, xp?, time? }")), "string"),
                        fn("smoking", "Add a smoker recipe", List.of(p("spec", "table", false, "{ id?, input, output, xp?, time? }")), "string"),
                        fn("campfire", "Add a campfire cooking recipe", List.of(p("spec", "table", false, "{ id?, input, output, xp?, time? }")), "string"),
                        fn("stonecutting", "Add a stonecutter recipe", List.of(p("spec", "table", false, "{ id?, input, output }")), "string"),
                        fn("smithing", "Add a smithing transform recipe", List.of(p("spec", "table", false, "{ id?, template, base, addition, output }")), "string"),
                        fn("custom", "Add a raw JSON modded recipe (Create, Mekanism, etc.)", List.of(p("json", "table", false, "Raw recipe JSON table")), "string"),
                        fn("remove", "Remove recipes matching filter ({ id, output, input, mod, type })", List.of(p("filter", "table", false, "Recipe filter")), "integer"),
                        fn("replace_input", "Replace matching ingredient across recipes", List.of(p("filter", "table", false, "Filter"), p("from", "IngredientLike", false, "Old input"), p("to", "IngredientLike", false, "New input")), "integer"),
                        fn("replace_output", "Replace matching output across recipes", List.of(p("filter", "table", false, "Filter"), p("from", "ItemStackLike", false, "Old output"), p("to", "ItemStackLike", false, "New output")), "integer")
                )));

        model.addClass(new ClassDoc("LuaCoreTags", "Registry tag manipulation (item, block, fluid, entity_type, biome)",
                List.of(), List.of(
                        fn("add", "Add entry(s) to a registry tag", List.of(p("registry", "string", false, "'item'|'block'|'fluid'|'entity_type'|'biome'"), p("tag", "TagId|string", false, "Tag ID"), p("entry", "string|string[]", false, "Value(s) to add")), "nil"),
                        fn("remove", "Remove entry(s) from a registry tag", List.of(p("registry", "string", false, "Registry kind"), p("tag", "TagId|string", false, "Tag ID"), p("entry", "string|string[]", false, "Value(s) to remove")), "nil")
                )));

        model.addClass(new ClassDoc("LuaCoreLoot", "Built-in Loot Engine for blocks, entities, chests, and fishing",
                List.of(), List.of(
                        fn("on_block", "Modify drops for a block ID", List.of(p("block_id", "BlockId", false, "Target block"), p("rule", "table", false, "{ clear?, add = { item, min?, max?, chance?, fortune? } }")), "nil"),
                        fn("on_entity", "Modify drops for an entity ID", List.of(p("entity_id", "EntityId", false, "Target entity"), p("rule", "table", false, "Loot rule table")), "nil"),
                        fn("on_chest", "Modify drops for a chest loot table", List.of(p("table_id", "string", false, "Loot table ID"), p("rule", "table", false, "Loot rule table")), "nil")
                )));

        model.addClass(new ClassDoc("LuaCoreWorldgen", "Live Worldgen DSL (ores, features)",
                List.of(), List.of(
                        fn("add_ore", "Register an underground ore vein", List.of(p("id", "string", false, "Feature ID"), p("spec", "table", false, "{ block, replace, biomes, vein_size, count, min_y, max_y, distribution }")), "string"),
                        fn("remove_ores", "Remove vanilla/modded ore features by filter", List.of(p("spec", "table", false, "{ blocks?, biomes? }")), "nil")
                )));

        model.addClass(new ClassDoc("LuaCoreStructures", "Native Structures DSL (.nbt + ASCII layers)",
                List.of(), List.of(
                        fn("register", "Register a structure template for worldgen or level:place_structure", List.of(p("id", "string", false, "Structure ID"), p("spec", "table", false, "{ nbt?, layers?, palette?, biomes?, spacing?, separation? }")), "string")
                )));

        model.addClass(new ClassDoc("LuaCoreGuides", "Optional GuideME virtual guidebook generator",
                List.of(), List.of(
                        fn("register", "Register a virtual GuideME book and localized Markdown pages", List.of(p("id", "string", false, "Book ID"), p("spec", "table", false, "{ title, item?, pages }")), "string")
                )));

        model.addClass(new ClassDoc("LuaCoreGameplay", "Vanilla & modded gameplay hooks (trades, brewing, fuels, strippables, tillables)",
                List.of(), List.of(
                        fn("add_fuel", "Register a furnace fuel", List.of(p("item", "IngredientLike", false, "Fuel item/tag"), p("burn_ticks", "integer", false, "Burn duration in ticks")), "nil"),
                        fn("add_villager_trade", "Add a villager trade offer", List.of(p("spec", "table", false, "{ profession, level, cost_a, cost_b?, result, max_uses?, xp? }")), "nil"),
                        fn("add_wandering_trade", "Add a wandering trader offer", List.of(p("spec", "table", false, "{ level?, cost_a, result, max_uses?, xp? }")), "nil"),
                        fn("add_brewing", "Add a brewing stand potion recipe", List.of(p("input_potion", "string", false, "Input potion ID"), p("reagent", "IngredientLike", false, "Reagent item"), p("output_potion", "string", false, "Output potion ID")), "nil"),
                        fn("add_strippable", "Add an axe-strippable log pair", List.of(p("from", "BlockId", false, "Input block"), p("to", "BlockId", false, "Stripped block")), "nil"),
                        fn("add_tillable", "Add a hoe-tillable block pair", List.of(p("from", "BlockId", false, "Input block"), p("to", "BlockId", false, "Tilled block")), "nil")
                )));

        model.addClass(new ClassDoc("LuaCoreEvents", "Target-indexed priority EventBus",
                List.of(), List.of(
                        new FunctionDoc("on", "Subscribe a listener to a LuaCore gameplay event",
                                List.of(p("event", "LuaCoreEventId", false, "Event ID"),
                                        p("target_or_fn", "string|fun(e: EventContext)", false, "Optional target filter (ItemId/BlockId/EntityId) or callback"),
                                        p("fn_or_priority", "fun(e: EventContext)|integer|string", true, "Callback (if target specified) or priority"),
                                        p("fn", "fun(e: EventContext)", true, "Callback when both target & priority are provided")),
                                "integer", false,
                                List.of(
                                        "fun(event: LuaCoreEventId, fn: fun(e: EventContext)): integer",
                                        "fun(event: LuaCoreEventId, target: BlockId|ItemId|EntityId|string, fn: fun(e: EventContext)): integer",
                                        "fun(event: LuaCoreEventId, target: string|nil, priority: integer|string, fn: fun(e: EventContext)): integer"
                                ))
                )));

        model.addClass(new ClassDoc("LuaCoreCommands", "Custom chat command registration",
                List.of(), List.of(
                        fn("basic", "Register a simple top-level /<name> command", List.of(p("name", "string", false, "Command literal without slash"), p("fn", "fun(e: EventContext)", false, "Handler receiving e.player, e.args, e.raw")), "nil"),
                        fn("register", "Register a typed command with permission level and arguments", List.of(p("name", "string", false, "Command name"), p("spec", "table", false, "{ permission?, args?, run }")), "nil")
                )));

        model.addClass(new ClassDoc("LuaCoreTooltips", "Server-synced static & live dynamic item tooltips",
                List.of(), List.of(
                        fn("add", "Append tooltip lines to matching items", List.of(p("target", "IngredientLike", false, "Item/tag selector"), p("lines", "string[]|string", false, "MiniMessage lines")), "nil"),
                        fn("dynamic", "Register a live tooltip callback", List.of(p("target", "IngredientLike", false, "Item/tag selector"), p("fn", "fun(ctx: TooltipContext): string[]?", false, "Callback returning extra lines or calling ctx:add(...)")), "nil"),
                        fn("clear", "Clear existing tooltip lines for matching items", List.of(p("target", "IngredientLike", false, "Item/tag selector")), "nil")
                )));

        model.addClass(new ClassDoc("LuaCoreRecipeViewer", "Unified JEI / REI / EMI API including custom machine categories",
                List.of(), List.of(
                        fn("register_category", "Register a custom JEI recipe category", List.of(p("id", "string", false, "Category ID"), p("spec", "table", false, "{ title, icon, catalysts, width, height, slots, arrows, labels }")), "string"),
                        fn("add_recipe", "Add a recipe to a custom JEI category", List.of(p("category_id", "string", false, "Category ID"), p("recipe", "table", false, "{ id, slots, inputs, outputs, labels }")), "string"),
                        fn("info", "Add a JEI/REI/EMI information page for an item or tag", List.of(p("target", "IngredientLike", false, "Item/tag"), p("lines", "string[]|string", false, "Description lines")), "boolean"),
                        fn("hide", "Hide items from recipe viewer search", List.of(p("target", "IngredientLike", false, "Item/tag")), "boolean"),
                        fn("add", "Force-show an item stack in recipe viewer search", List.of(p("item", "ItemStackLike", false, "Item stack")), "boolean"),
                        fn("remove_category", "Hide a recipe viewer category by ID", List.of(p("category_id", "string", false, "Category ID")), "boolean"),
                        fn("remove_recipe", "Hide a specific recipe by ID", List.of(p("recipe_id", "string", false, "Recipe ID")), "boolean")
                )));

        model.addClass(new ClassDoc("LuaCoreCurios", "Optional Curios API (NeoForge) & Trinkets (Fabric) slot registration",
                List.of(), List.of(
                        fn("register_slot", "Register or expand a Curios/Trinkets slot on players", List.of(p("slot_id", "string", false, "Slot ID (e.g. 'battery', 'ring')"), p("spec", "table", false, "{ name?, trinket_group?, size?, order?, icon?, icon_base64?, icon_pixels?, entities? }")), "string")
                )));

        model.addClass(new ClassDoc("LuaCoreHud", "Client-side Painter v2 HUD overlay manager",
                List.of(), List.of(
                        fn("set", "Set or update a client HUD widget", List.of(p("id", "string", false, "Widget ID"), p("spec", "HudWidgetSpec", false, "Widget definition")), "nil"),
                        fn("remove", "Remove a client HUD widget", List.of(p("id", "string", false, "Widget ID")), "nil"),
                        fn("clear", "Clear all client HUD widgets", List.of(), "nil")
                )));

        model.addClass(new ClassDoc("LuaCoreLang", "Dynamic client localization overrides",
                List.of(), List.of(
                        fn("set", "Override a translation key for a locale (or '*')", List.of(p("locale", "string", false, "e.g. 'en_us', 'ru_ru', '*'"), p("key", "string", false, "Translation key"), p("value", "string", false, "Translated string")), "nil"),
                        fn("set_all", "Bulk-register translation key/value pairs for a locale", List.of(p("locale", "string", false, "Locale code"), p("entries", "table<string, string>", false, "Key -> translation table")), "nil")
                )));

        model.addClass(new ClassDoc("LuaCoreNetwork", "Bidirectional custom data packet channel",
                List.of(), List.of(
                        fn("send_to_server", "Send a custom data table from client to server", List.of(p("channel", "string", false, "Channel ID"), p("data", "table", false, "Serializable table")), "nil"),
                        fn("send_to_player", "Send a custom data table from server to a player", List.of(p("player", "Player", false, "Target player"), p("channel", "string", false, "Channel ID"), p("data", "table", false, "Serializable table")), "nil")
                )));

        model.addClass(new ClassDoc("LuaCoreData", "Packmode & persistent data utilities",
                List.of(f("pack_mode", "string", "Currently active pack mode")), List.of()));

        model.addClass(new ClassDoc("LuaCoreActiveMod", "Metadata & live config of the currently executing LuaCore mod",
                List.of(
                        f("id", "string", "Current mod ID from luacore.mod.lua"),
                        f("name", "string", "Display name"),
                        f("version", "string", "Mod version"),
                        f("config", "table", "Live per-mod config values from config_schema")
                ), List.of()));

        model.addClass(new ClassDoc("LuaCoreMods", "Inspect installed Java and LuaCore mods",
                List.of(), List.of(
                        fn("is_loaded", "Check if a Java or LuaCore mod ID is loaded", List.of(p("mod_id", "string", false, "Mod ID")), "boolean"),
                        fn("version", "Get version string of a loaded mod", List.of(p("mod_id", "string", false, "Mod ID")), "string|nil"),
                        fn("get", "Get full metadata table for a mod", List.of(p("mod_id", "string", false, "Mod ID")), "table|nil"),
                        fn("list", "List all loaded LuaCore mod metadata tables", List.of(), "table[]"),
                        fn("current", "Get the currently executing LuaCore mod metadata", List.of(), "LuaCoreActiveMod|nil")
                )));

        model.addClass(new ClassDoc("LuaCoreModConfig", "Read/write per-mod schema configuration",
                List.of(), List.of(
                        fn("get", "Read a config key for the current (or specified) mod", List.of(p("key", "string", false, "Config key"), p("mod_id", "string", true, "Optional mod ID")), "any"),
                        fn("set", "Write a config key and persist to JSON", List.of(p("key", "string", false, "Config key"), p("value", "any", false, "New value"), p("mod_id", "string", true, "Optional mod ID")), "boolean"),
                        fn("all", "Get all config key/value pairs for a mod", List.of(p("mod_id", "string", true, "Optional mod ID")), "table")
                )));

        model.addClass(new ClassDoc("LuaCoreApi", "LuaCore-to-LuaCore cross-mod addon API bus",
                List.of(), List.of(
                        fn("export", "Export a public API table from this mod", List.of(p("name", "string", false, "API namespace"), p("api_table", "table", false, "Exported functions/data")), "nil"),
                        fn("get", "Retrieve an exported API table from another LuaCore mod", List.of(p("name", "string", false, "API namespace")), "table|nil"),
                        fn("has", "Check whether an API namespace is exported", List.of(p("name", "string", false, "API namespace")), "boolean"),
                        fn("list", "List all exported API namespaces", List.of(), "string[]")
                )));

        model.addClass(new ClassDoc("LuaCoreRegistries", "Universal Minecraft & modded registry inspector",
                List.of(), List.of(
                        fn("list", "List all built-in registry IDs", List.of(), "string[]"),
                        fn("keys", "List all entry IDs in a registry", List.of(p("registry_id", "string", false, "e.g. 'minecraft:item'")), "string[]"),
                        fn("contains", "Check if an entry exists in a registry", List.of(p("registry_id", "string", false, "Registry ID"), p("entry_id", "string", false, "Entry ID")), "boolean"),
                        fn("get", "Get the wrapped Java registry object for an entry", List.of(p("registry_id", "string", false, "Registry ID"), p("entry_id", "string", false, "Entry ID")), "any")
                )));

        model.addClass(new ClassDoc("LuaCoreJava", "Safe Java mod addon reflection bridge (ClassFilter + LAN sandbox)",
                List.of(), List.of(
                        fn("load_class", "Load an allowed Java class", List.of(p("class_name", "string", false, "Fully-qualified class name")), "any"),
                        fn("wrap", "Wrap a Java object for Lua access", List.of(p("obj", "any", false, "Java object")), "any"),
                        fn("proxy", "Create a dynamic Java interface proxy backed by Lua callbacks", List.of(p("interface_name", "string", false, "Java interface"), p("impl", "table|function", false, "Lua implementation")), "any"),
                        fn("array", "Create a typed Java array", List.of(p("element_class", "string", false, "Element class"), p("values", "table", false, "Lua array values")), "any"),
                        fn("is_instance", "Check Java instanceof", List.of(p("obj", "any", false, "Object"), p("class_name", "string", false, "Class name")), "boolean"),
                        fn("type_of", "Get Java class name of a wrapped object", List.of(p("obj", "any", false, "Object")), "string")
                )));

        model.addClass(new ClassDoc("LuaCoreNative", "Subscribe directly to native NeoForge/Fabric loader events",
                List.of(), List.of(
                        fn("on", "Subscribe to a native modloader event class", List.of(p("event_class", "string", false, "Java event class name"), p("fn", "fun(event: any)", false, "Callback")), "boolean")
                )));

        model.addClass(new ClassDoc("LuaCoreSounds", "Zero-restart custom .ogg sound registration",
                List.of(), List.of(
                        fn("register", "Register a custom sound event in sounds.json", List.of(p("sound_id", "string", false, "Sound ID"), p("spec", "table|string", false, "Sound path(s) or spec table")), "string")
                )));

        model.addClass(new ClassDoc("LuaCoreScreens", "Modloader-grade GUI screen customization & custom Lua screens",
                List.of(), List.of(
                        fn("on_init", "Hook into any Minecraft Screen init to add/hide/move buttons", List.of(p("screen_match", "string", false, "Screen name (e.g. 'TitleScreen', 'PauseScreen')"), p("fn", "fun(ctx: ScreenContext)", false, "Init callback")), "nil"),
                        fn("on_render", "Hook into post-render of a Minecraft Screen", List.of(p("screen_match", "string", false, "Screen name"), p("fn", "fun(ctx: ScreenContext)", false, "Render callback")), "nil"),
                        fn("set_title_branding", "Set custom TitleScreen splash / branding text", List.of(p("spec", "table", false, "{ splash?, bottom_left?, bottom_right? }")), "nil"),
                        fn("register", "Register a standalone custom Lua GUI Screen", List.of(p("screen_id", "string", false, "Screen ID"), p("spec", "table", false, "Screen layout & callbacks")), "string"),
                        fn("open", "Open a registered custom Lua GUI Screen", List.of(p("screen_id", "string", false, "Screen ID")), "boolean"),
                        fn("close", "Close the currently open custom screen", List.of(), "nil")
                )));

        model.addClass(new ClassDoc("LuaCoreClient", "Client UI helpers",
                List.of(), List.of(
                        fn("toast", "Show a Minecraft toast notification", List.of(p("title", "TextLike", false, "Title"), p("subtitle", "TextLike", true, "Subtitle"), p("icon", "ItemStackLike", true, "Icon item")), "nil"),
                        fn("open_mods_screen", "Open the built-in LuaCore Mods manager screen", List.of(), "nil")
                )));
    }

    private static void addRuntimeWrapperClasses(DocModel model) {
        model.addClass(new ClassDoc("BlockPos", "Immutable 3D integer block position",
                List.of(f("x", "integer", "Block X"), f("y", "integer", "Block Y"), f("z", "integer", "Block Z")),
                List.of(
                        m("above", "Position N blocks above (default 1)", List.of(p("n", "integer", true, "Offset")), "BlockPos"),
                        m("below", "Position N blocks below (default 1)", List.of(p("n", "integer", true, "Offset")), "BlockPos"),
                        m("offset", "Offset by (dx, dy, dz)", List.of(p("dx", "integer", false, "Delta X"), p("dy", "integer", false, "Delta Y"), p("dz", "integer", false, "Delta Z")), "BlockPos")
                )));

        model.addClass(new ClassDoc("Block", "Live block view at a world coordinate",
                List.of(
                        f("id", "BlockId", "Namespaced block ID"),
                        f("pos", "BlockPos", "Block position"),
                        f("x", "integer", "Block X"),
                        f("y", "integer", "Block Y"),
                        f("z", "integer", "Block Z"),
                        f("is_air", "boolean", "Whether block is air"),
                        f("be", "BlockEntity|nil", "LuaCore BlockEntity if present")
                ),
                List.of(
                        m("set", "Replace this block with another block ID", List.of(p("block_id", "BlockId", false, "Target block ID")), "boolean"),
                        m("get_capability", "Query energy/fluid/item or modded capability", List.of(p("kind", "string", false, "'energy'|'fluid'|'item'|cap_id"), p("side", "SideName", true, "Block face")), "any"),
                        m("get_block_entity", "Get wrapped raw Java BlockEntity", List.of(), "any")
                )));

        model.addClass(new ClassDoc("BlockEntity", "LuaCore BlockEntity wrapper (FE energy, fluid tank, inventory, persistent data, 3D animations)",
                List.of(
                        f("id", "BlockId", "Logical block ID"),
                        f("data", "table", "Persistent NBT table (call :mark_dirty() after edits)"),
                        f("energy", "integer", "Stored FE energy"),
                        f("energy_capacity", "integer", "Max FE energy capacity"),
                        f("fluid_id", "FluidId", "Stored fluid ID"),
                        f("fluid_amount", "integer", "Stored fluid mB"),
                        f("fluid_capacity", "integer", "Max fluid capacity mB"),
                        f("slots", "integer", "Number of inventory slots")
                ),
                List.of(
                        m("generate_energy", "Add internally generated FE directly into the buffer (bypasses energy_max_receive)", List.of(p("amount", "integer", false, "FE to generate")), "integer"),
                        m("add_energy", "Alias for :generate_energy(amount)", List.of(p("amount", "integer", false, "FE to add")), "integer"),
                        m("set_energy", "Directly set stored FE energy", List.of(p("amount", "integer", false, "New FE value")), "integer"),
                        m("receive_energy", "Receive FE respecting energy_max_receive limit", List.of(p("amount", "integer", false, "Max FE to receive")), "integer"),
                        m("extract_energy", "Extract FE respecting energy_max_extract limit", List.of(p("amount", "integer", false, "Max FE to extract")), "integer"),
                        m("push_energy", "Push FE into adjacent energy-capable BlockEntities on all 6 sides", List.of(p("max_per_side", "integer", true, "Max FE per side")), "integer"),
                        m("fill_fluid", "Fill fluid tank", List.of(p("fluid_id", "FluidId", false, "Fluid ID"), p("amount_mb", "integer", false, "Millibuckets")), "integer"),
                        m("drain_fluid", "Drain fluid tank", List.of(p("amount_mb", "integer", false, "Millibuckets")), "integer"),
                        m("set_fluid", "Directly set stored fluid", List.of(p("fluid_id", "FluidId", false, "Fluid ID"), p("amount_mb", "integer", false, "Millibuckets")), "nil"),
                        m("get_item", "Get ItemStack in 0-based inventory slot", List.of(p("slot", "integer", false, "0-based slot index")), "ItemStack"),
                        m("set_item", "Set ItemStack in 0-based inventory slot", List.of(p("slot", "integer", false, "0-based slot index"), p("item", "ItemStackLike", false, "Item to set")), "nil"),
                        m("insert_item", "Insert an item into the container and return remainder", List.of(p("item", "ItemStackLike", false, "Item to insert")), "ItemStack"),
                        m("extract_item", "Extract items from a 0-based slot", List.of(p("slot", "integer", false, "Slot index"), p("count", "integer", true, "Amount (default 1)")), "ItemStack"),
                        m("play_animation", "Play a synced 3D Blockbench animation on this BlockEntity", List.of(p("clip_name", "string", false, "Animation clip name"), p("speed_or_opts", "number|table", true, "Playback speed or { speed = 1.0 }")), "boolean"),
                        m("stop_animation", "Stop synced 3D Blockbench animation", List.of(), "nil"),
                        m("mark_dirty", "Save NBT changes and sync to nearby clients", List.of(), "nil")
                )));

        model.addClass(new ClassDoc("ItemStack", "Live Minecraft or LuaCore Dynamic Carrier ItemStack wrapper",
                List.of(
                        f("id", "ItemId", "Logical item ID (resolves Dynamic Carriers transparently)"),
                        f("raw_id", "ItemId", "Underlying native registry ID"),
                        f("mod", "string", "Item namespace / mod ID"),
                        f("count", "integer", "Stack count (read/write)"),
                        f("max_stack_size", "integer", "Maximum stack size"),
                        f("damage", "integer", "Current durability damage (read/write)"),
                        f("max_damage", "integer", "Maximum durability"),
                        f("energy", "integer", "Stored Forge Energy (FE)"),
                        f("max_energy", "integer", "Maximum Forge Energy (FE) capacity"),
                        f("energy_capacity", "integer", "Alias for max_energy"),
                        f("is_empty", "boolean", "True when stack is empty/air"),
                        f("is_dynamic", "boolean", "True if backed by a LuaCore Dynamic Carrier"),
                        f("display_name", "string", "Current localized hover name"),
                        f("tags", "string[]", "List of #tag IDs on this item"),
                        f("data", "table", "Custom NBT data table")
                ),
                List.of(
                        m("set_energy", "Set stored FE on this item stack", List.of(p("amount", "integer", false, "FE amount")), "integer"),
                        m("receive_energy", "Insert FE into this item stack", List.of(p("amount", "integer", false, "Max FE")), "integer"),
                        m("extract_energy", "Extract FE from this item stack", List.of(p("amount", "integer", false, "Max FE")), "integer"),
                        m("shrink", "Reduce stack count by N (default 1)", List.of(p("n", "integer", true, "Count")), "nil"),
                        m("grow", "Increase stack count by N (default 1)", List.of(p("n", "integer", true, "Count")), "nil"),
                        m("copy", "Clone this ItemStack", List.of(), "ItemStack"),
                        m("has_tag", "Check whether item matches a #tag", List.of(p("tag", "TagId|string", false, "Tag ID")), "boolean"),
                        m("with_name", "Set custom MiniMessage display name", List.of(p("name", "TextLike", false, "Name")), "ItemStack"),
                        m("with_lore", "Set custom MiniMessage lore lines", List.of(p("lines", "string[]", false, "Lore lines")), "ItemStack"),
                        m("get_component", "Read any 1.21 DataComponent as Lua value", List.of(p("component_id", "string", false, "Component ID")), "any"),
                        m("set_component", "Write any 1.21 DataComponent via Codec", List.of(p("component_id", "string", false, "Component ID"), p("value", "any", false, "Lua value")), "boolean"),
                        m("remove_component", "Remove a 1.21 DataComponent", List.of(p("component_id", "string", false, "Component ID")), "boolean"),
                        m("has_component", "Check if DataComponent is present", List.of(p("component_id", "string", false, "Component ID")), "boolean"),
                        m("list_components", "List all present DataComponent IDs", List.of(), "string[]")
                )));

        model.addClass(new ClassDoc("PlayerInventory", "Player inventory container wrapper",
                List.of(
                        f("size", "integer", "Total slot count"),
                        f("selected_slot", "integer", "Active hotbar slot 0..8")
                ),
                List.of(
                        m("get_item", "Read 0-based slot", List.of(p("slot", "integer", false, "Slot index")), "ItemStack"),
                        m("set_item", "Write 0-based slot", List.of(p("slot", "integer", false, "Slot index"), p("item", "ItemStackLike", false, "Item")), "boolean"),
                        m("has_item", "Check if inventory contains at least N matching items", List.of(p("spec", "IngredientLike", false, "Item/tag"), p("count", "integer", true, "Min count")), "boolean"),
                        m("count_item", "Count matching items in inventory", List.of(p("spec", "IngredientLike", false, "Item/tag")), "integer"),
                        m("remove_item", "Remove up to N matching items", List.of(p("spec", "IngredientLike", false, "Item/tag"), p("count", "integer", true, "Max remove")), "integer"),
                        m("items", "Return 1-indexed array of all non-empty ItemStacks", List.of(), "ItemStack[]")
                )));

        model.addClass(new ClassDoc("Level", "Minecraft Level / Dimension wrapper",
                List.of(
                        f("dimension", "string", "Dimension ID (e.g. 'minecraft:overworld')"),
                        f("is_client", "boolean", "True on client side"),
                        f("day_time", "number", "Time of day in ticks"),
                        f("game_time", "number", "Total world game time in ticks"),
                        f("is_day", "boolean", "True during daytime"),
                        f("is_raining", "boolean", "True when raining"),
                        f("is_thundering", "boolean", "True during thunderstorm"),
                        f("data", "table", "Persistent per-dimension SavedData table")
                ),
                List.of(
                        m("get_block", "Inspect block at BlockPos or (x, y, z)", List.of(p("pos_or_x", "BlockPos|integer", false, "BlockPos or X"), p("y", "integer", true, "Y"), p("z", "integer", true, "Z")), "Block"),
                        m("set_block", "Set block at BlockPos or (x, y, z)", List.of(p("pos_or_x", "BlockPos|integer", false, "BlockPos or X"), p("block_id_or_y", "BlockId|integer", false, "Block ID or Y"), p("z", "integer", true, "Z"), p("block_id", "BlockId", true, "Block ID")), "boolean"),
                        m("can_see_sky", "True if position has unobstructed view of the sky", List.of(p("pos_or_x", "BlockPos|integer", false, "BlockPos or X"), p("y", "integer", true, "Y"), p("z", "integer", true, "Z")), "boolean"),
                        m("sky_light", "Sky light level 0..15 at position", List.of(p("pos_or_x", "BlockPos|integer", false, "BlockPos or X"), p("y", "integer", true, "Y"), p("z", "integer", true, "Z")), "integer"),
                        m("place_structure", "Place a registered or vanilla structure template", List.of(p("structure_id", "string", false, "Structure ID"), p("pos", "BlockPos", false, "Target pos"), p("opts", "table", true, "{ rotation?, mirror?, ignore_entities?, centered? }")), "boolean"),
                        m("spawn_entity", "Spawn a vanilla or custom LuaCore entity", List.of(p("entity_id", "EntityId", false, "Entity ID"), p("x", "number", false, "X"), p("y", "number", false, "Y"), p("z", "number", false, "Z")), "Entity|nil"),
                        m("spawn_projectile", "Launch a custom LuaCore projectile", List.of(p("proj_id", "EntityId", false, "Projectile ID"), p("x", "number", false, "X"), p("y", "number", false, "Y"), p("z", "number", false, "Z"), p("vx", "number", true, "Dir X"), p("vy", "number", true, "Dir Y"), p("vz", "number", true, "Dir Z"), p("speed", "number", true, "Speed")), "Entity|nil"),
                        m("play_sound", "Play a sound in the world", List.of(p("sound_id", "SoundId", false, "Sound ID"), p("x", "number", false, "X"), p("y", "number", false, "Y"), p("z", "number", false, "Z"), p("volume", "number", true, "Volume"), p("pitch", "number", true, "Pitch")), "nil"),
                        m("explode", "Create an explosion", List.of(p("x", "number", false, "X"), p("y", "number", false, "Y"), p("z", "number", false, "Z"), p("radius", "number", true, "Radius"), p("fire", "boolean", true, "Spawn fire")), "boolean"),
                        m("get_capability", "Query energy/fluid/item/modded capability at a block", List.of(p("pos", "BlockPos", false, "BlockPos"), p("kind", "string", false, "Capability kind"), p("side", "SideName", true, "Side")), "any"),
                        m("get_block_entity", "Get wrapped Java BlockEntity", List.of(p("pos", "BlockPos", false, "BlockPos")), "any"),
                        m("java_object", "Get raw wrapped Java Level", List.of(), "any")
                )));

        model.addClass(new ClassDoc("Server", "MinecraftServer wrapper",
                List.of(
                        f("tick_count", "integer", "Total server ticks elapsed"),
                        f("data", "table", "Persistent server SavedData table"),
                        f("players", "Player[]", "Online players (supports both ipairs(server.players) and server:players())")
                ),
                List.of(
                        m("tell_all", "Broadcast a MiniMessage chat message to all players", List.of(p("msg", "TextLike", false, "Message")), "nil"),
                        m("run_command", "Execute a server console command", List.of(p("cmd", "string", false, "Command without leading slash")), "nil"),
                        m("schedule_ticks", "Schedule a Lua function to run after N ticks", List.of(p("ticks", "integer", false, "Delay in ticks"), p("fn", "fun()", false, "Callback")), "nil"),
                        m("reload_client_textures", "Push virtual assets and reload client textures", List.of(p("player", "Player", true, "Optional single target player")), "boolean")
                )));

        model.addClass(new ClassDoc("Entity", "Live Minecraft or custom LuaCore entity wrapper",
                List.of(
                        f("type", "EntityId", "Logical entity ID"),
                        f("uuid", "string", "Entity UUID"),
                        f("name", "string", "Entity display name"),
                        f("x", "number", "X position"),
                        f("y", "number", "Y position"),
                        f("z", "number", "Z position"),
                        f("pos", "BlockPos", "Current block position"),
                        f("level", "Level", "Current Level"),
                        f("health", "number", "Current health"),
                        f("max_health", "number", "Max health"),
                        f("is_alive", "boolean", "Whether entity is alive"),
                        f("is_player", "boolean", "True if this entity is a Player"),
                        f("is_tamed", "boolean", "True if tamable and tamed"),
                        f("owner", "Entity|nil", "Owner entity if tamed"),
                        f("armor", "ItemStack[]", "1-indexed equipped armor ItemStacks (boots..helmet)"),
                        f("data", "table|nil", "Persistent custom NBT data (LuaCore entities)")
                ),
                List.of(
                        m("set_health", "Set living entity health", List.of(p("hp", "number", false, "Health")), "nil"),
                        m("set_custom_name", "Set visible custom name", List.of(p("text", "TextLike", false, "Name")), "nil"),
                        m("set_velocity", "Set velocity vector (vx, vy, vz)", List.of(p("vx", "number", false, "VX"), p("vy", "number", false, "VY"), p("vz", "number", false, "VZ")), "nil"),
                        m("add_effect", "Apply a MobEffect", List.of(p("effect_id", "MobEffectId", false, "Effect ID"), p("duration_ticks", "integer", true, "Ticks (default 100)"), p("amplifier", "integer", true, "Amplifier (0 = I)")), "nil"),
                        m("clear_effects", "Remove all active MobEffects", List.of(), "nil"),
                        m("play_animation", "Play a synced 3D Blockbench animation", List.of(p("clip", "string", false, "Animation name"), p("speed_or_opts", "number|table", true, "Speed or { speed?, loop? }")), "boolean"),
                        m("stop_animation", "Stop synced animation", List.of(), "nil"),
                        m("shoot_projectile", "Launch a custom projectile", List.of(p("proj_id", "EntityId", false, "Projectile ID"), p("speed", "number", true, "Speed")), "Entity|nil"),
                        m("distance_to", "Compute Euclidean distance to entity, BlockPos, or (x,y,z)", List.of(p("target", "Entity|BlockPos|number", false, "Target")), "number"),
                        m("set_on_fire", "Ignite for N seconds", List.of(p("seconds", "number", false, "Seconds")), "nil"),
                        m("heal", "Heal entity", List.of(p("amount", "number", false, "HP")), "nil"),
                        m("hurt", "Deal generic damage", List.of(p("amount", "number", false, "Damage")), "nil"),
                        m("kill", "Kill entity", List.of(), "nil"),
                        m("teleport", "Teleport to (x, y, z)", List.of(p("x", "number", false, "X"), p("y", "number", false, "Y"), p("z", "number", false, "Z")), "nil"),
                        m("play_sound", "Play sound at entity", List.of(p("sound_id", "SoundId", false, "Sound ID"), p("volume", "number", true, "Volume"), p("pitch", "number", true, "Pitch")), "nil"),
                        m("has_curio", "Check if wearing a Curio/Trinket item", List.of(p("item_id", "ItemId", false, "Item ID")), "boolean"),
                        m("has_trinket", "Alias for :has_curio(item_id)", List.of(p("item_id", "ItemId", false, "Item ID")), "boolean"),
                        m("count_curio", "Count equipped matching Curios/Trinkets", List.of(p("item_id", "ItemId", false, "Item ID")), "integer"),
                        m("get_curios", "Return equipped Curio/Trinket ItemStacks", List.of(p("slot", "string", true, "Optional slot filter")), "ItemStack[]"),
                        m("get_trinkets", "Alias for :get_curios(slot?)", List.of(p("slot", "string", true, "Optional slot filter")), "ItemStack[]")
                )));

        model.addClass(new ClassDoc("Player", "Entity", "Live Minecraft Player wrapper",
                List.of(
                        f("is_creative", "boolean", "True in Creative mode"),
                        f("is_crouching", "boolean", "True while sneaking"),
                        f("is_shifting", "boolean", "Alias for is_crouching"),
                        f("dimension", "string", "Current dimension ID"),
                        f("food_level", "integer", "Hunger 0..20"),
                        f("xp_level", "integer", "Experience level"),
                        f("main_hand", "ItemStack", "Main-hand ItemStack"),
                        f("off_hand", "ItemStack", "Off-hand ItemStack"),
                        f("armor", "ItemStack[]", "1-indexed armor ItemStacks (boots..helmet)"),
                        f("inventory", "PlayerInventory", "Full inventory handle"),
                        f("data", "table", "Persistent per-player SavedData NBT table")
                ),
                List.of(
                        m("tell", "Send a MiniMessage chat message", List.of(p("msg", "TextLike", false, "Message")), "nil"),
                        m("actionbar", "Show a MiniMessage overlay message above hotbar", List.of(p("msg", "TextLike", false, "Message")), "nil"),
                        m("give", "Give an item stack (drops at feet if full)", List.of(p("item", "ItemStackLike", false, "Item spec or table")), "boolean"),
                        m("has_item", "Check if player has at least N matching items", List.of(p("spec", "IngredientLike", false, "Item/tag"), p("count", "integer", true, "Min count")), "boolean"),
                        m("count_item", "Count matching items in player inventory", List.of(p("spec", "IngredientLike", false, "Item/tag")), "integer"),
                        m("remove_item", "Remove up to N matching items from player inventory", List.of(p("spec", "IngredientLike", false, "Item/tag"), p("count", "integer", true, "Max remove")), "integer"),
                        m("add_stage", "Grant a progression stage (synced to client)", List.of(p("stage", "string", false, "Stage ID")), "boolean"),
                        m("remove_stage", "Revoke a progression stage", List.of(p("stage", "string", false, "Stage ID")), "boolean"),
                        m("has_stage", "Check if player has a progression stage", List.of(p("stage", "string", false, "Stage ID")), "boolean"),
                        m("hud_set", "Create or update a server-synced HUD widget", List.of(p("id", "string", false, "Widget ID"), p("spec", "HudWidgetSpec", false, "Widget spec")), "nil"),
                        m("hud_remove", "Remove a server-synced HUD widget", List.of(p("id", "string", false, "Widget ID")), "nil"),
                        m("hud_clear", "Clear all server-synced HUD widgets for this player", List.of(), "nil"),
                        m("open_menu", "Open a LuaCore Dynamic Container Menu", List.of(p("menu_id", "string", false, "Registered menu ID"), p("pos", "BlockPos", true, "Optional BlockEntity position")), "nil"),
                        m("send_data", "Send custom packet data to this player", List.of(p("channel", "string", false, "Channel ID"), p("data", "table", false, "Serializable table")), "nil"),
                        m("run_command", "Execute a command as this player", List.of(p("cmd", "string", false, "Command")), "nil"),
                        m("reload_textures", "Sync server virtual pack & reload client textures", List.of(), "boolean")
                )));

        model.addClass(new ClassDoc("EventContext", "Unified LuaCore event payload context",
                List.of(
                        f("server", "Server|nil", "Server handle (server events)"),
                        f("level", "Level|nil", "Level handle"),
                        f("player", "Player|nil", "Player involved in the event"),
                        f("entity", "Entity|nil", "Entity involved in the event"),
                        f("block", "Block|nil", "Block involved in the event"),
                        f("pos", "BlockPos|nil", "BlockPos involved in the event"),
                        f("item", "ItemStack|nil", "ItemStack involved in the event"),
                        f("hand", "\"main\"|\"off\"|nil", "Hand used"),
                        f("message", "string|nil", "Chat message text"),
                        f("stage", "string|nil", "Stage ID"),
                        f("channel", "string|nil", "Network channel ID"),
                        f("data", "table|nil", "Network packet data"),
                        f("args", "string[]|nil", "Command arguments")
                ),
                List.of(
                        m("cancel", "Cancel this event (when cancellable)", List.of(), "nil")
                )));

        model.addClass(new ClassDoc("TooltipContext", "Live context passed to luacore.tooltips.dynamic callbacks",
                List.of(
                        f("item", "ItemStack", "Hovered ItemStack"),
                        f("player", "Player|nil", "Local client player"),
                        f("shift", "boolean", "True while Shift is held"),
                        f("ctrl", "boolean", "True while Ctrl is held"),
                        f("alt", "boolean", "True while Alt is held"),
                        f("advanced", "boolean", "True when F3+H advanced tooltips are enabled"),
                        f("lines", "string[]", "Current tooltip lines")
                ),
                List.of(
                        m("add", "Append a MiniMessage tooltip line", List.of(p("line", "TextLike", false, "Line")), "nil"),
                        m("clear", "Remove all existing lines", List.of(), "nil")
                )));

        model.addClass(new ClassDoc("ScreenContext", "Context passed to luacore.screens.on_init / on_render callbacks",
                List.of(
                        f("screen", "string", "Screen class/name"),
                        f("width", "integer", "Scaled screen width"),
                        f("height", "integer", "Scaled screen height")
                ),
                List.of(
                        m("add_button", "Inject a button widget onto this screen", List.of(p("spec", "table", false, "{ id?, x, y, w, h, label, on_click }")), "nil")
                )));

        model.addClass(new ClassDoc("BlockCallbackContext", "Typed context passed to block on_server_tick / on_right_click / on_step_on / on_neighbor_change callbacks",
                List.of(
                        f("level", "Level", "Current Level"),
                        f("pos", "BlockPos", "Block position"),
                        f("block", "Block", "Block view at pos"),
                        f("be", "BlockEntity", "LuaCore BlockEntity at pos"),
                        f("is_client", "boolean", "True on client side"),
                        f("player", "Player|nil", "Interacting player (if any)"),
                        f("entity", "Entity|nil", "Stepping/triggering entity (if any)"),
                        f("item", "ItemStack|nil", "Held ItemStack (if any)"),
                        f("hand", "\"main\"|\"off\"|nil", "Hand used"),
                        f("data", "table", "Shortcut to BlockEntity persistent NBT data")
                ), List.of()));

        model.addClass(new ClassDoc("ItemCallbackContext", "Typed context passed to item on_use / on_hurt_enemy / on_mine_block callbacks",
                List.of(
                        f("level", "Level", "Current Level"),
                        f("is_client", "boolean", "True on client side"),
                        f("player", "Player", "Using/wielding player"),
                        f("entity", "Entity|nil", "User entity"),
                        f("target", "Entity|nil", "Attacked target entity (on_hurt_enemy)"),
                        f("item", "ItemStack", "Active ItemStack"),
                        f("stack", "ItemStack", "Alias for item"),
                        f("block", "Block|nil", "Mined block (on_mine_block)"),
                        f("pos", "BlockPos|nil", "Block position (on_mine_block)"),
                        f("hand", "\"main\"|\"off\"|nil", "Hand used")
                ), List.of()));

        model.addClass(new ClassDoc("EntityCallbackContext", "Typed context passed to custom entity on_spawn / on_tick / on_attack / on_hurt / on_death callbacks",
                List.of(
                        f("entity", "Entity", "The custom entity instance"),
                        f("level", "Level", "Current Level"),
                        f("pos", "BlockPos", "Entity block position"),
                        f("target", "Entity|nil", "Target entity (on_attack)"),
                        f("attacker", "Entity|nil", "Attacker entity (on_hurt / on_death)"),
                        f("source", "string|nil", "Damage source ID"),
                        f("damage", "number|nil", "Damage amount")
                ), List.of()));

        model.addClass(new ClassDoc("MenuCallbackContext", "Typed context passed to menu on_button / on_slot_changed / on_open / on_close callbacks",
                List.of(
                        f("player", "Player", "Player viewing the menu"),
                        f("level", "Level", "Current Level"),
                        f("pos", "BlockPos|nil", "Backing BlockEntity position (if any)"),
                        f("be", "BlockEntity|nil", "Backing BlockEntity (if any)"),
                        f("button_id", "string|nil", "Clicked button ID (on_button)"),
                        f("button", "string|nil", "Alias for button_id"),
                        f("slot", "integer|nil", "Changed slot index (on_slot_changed)"),
                        f("item", "ItemStack|nil", "ItemStack in changed slot")
                ), List.of()));

        model.addClass(new ClassDoc("CurioCallbackContext", "Typed context passed to curio on_equip / on_unequip / on_tick callbacks",
                List.of(
                        f("entity", "Entity", "Wearer entity"),
                        f("player", "Player|nil", "Wearer player (if wearer is a player)"),
                        f("is_client", "boolean", "True on client side"),
                        f("item", "ItemStack", "Equipped Curio/Trinket ItemStack"),
                        f("slot", "string", "Slot ID"),
                        f("level", "Level", "Current Level")
                ), List.of()));
    }

    private static FieldDoc f(String name, String type, String desc) {
        return new FieldDoc(name, type, desc);
    }

    private static ParamDoc p(String name, String type, boolean optional, String desc) {
        return new ParamDoc(name, type, optional, desc);
    }

    private static FunctionDoc fn(String name, String desc, List<ParamDoc> params, String ret) {
        return new FunctionDoc(name, desc, params, ret, false);
    }

    private static FunctionDoc m(String name, String desc, List<ParamDoc> params, String ret) {
        return new FunctionDoc(name, desc, params, ret, true);
    }
}
