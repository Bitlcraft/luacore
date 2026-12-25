package com.luacore.runtime.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Main LuaCore configuration stored directly inside Minecraft's standard `config/luacore.toml`.
 *
 * Every integration, mixin hook, UI button, networking feature, and addon bridge defaults to `true`
 * (except unsafe remote-LAN Java reflection which defaults to `false`), and carries an explicit
 * human-readable description + mod-conflict note directly inside the generated TOML and in-game Config UI.
 */
public final class LuaCoreMainConfig {

    public enum OptionType {
        BOOLEAN, INT, LONG, STRING
    }

    public record OptionDescriptor(
            String section,
            String key,
            String displayName,
            String description,
            String conflictHint,
            OptionType type,
            Object defaultValue,
            long minValue,
            long maxValue,
            List<String> allowedStrings
    ) {}

    private final Path configFile;

    // ── [general] ────────────────────────────────────────────────────────────
    public String packMode = "default";
    public boolean autoReloadOnSave = false;
    public boolean enableLegacyRootWorkspace = true;
    public boolean enableLuaModsFolder = true;
    public boolean enableDynamicHotAdd = true;
    public boolean enableAutoPromotion = true;
    public boolean migrateDynamicOnPromotion = true;
    public String serverPluginMode = "auto";
    public boolean checkModDependencies = true;
    public boolean showDependencyWarningScreen = true;

    // ── [integrations] ───────────────────────────────────────────────────────
    public boolean enableJeiIntegration = true;
    public boolean enableCuriosIntegration = true;
    public boolean enableTrinketsIntegration = true;
    public boolean enableGuideMeIntegration = true;
    public boolean enableRecipeManagerMixin = true;
    public boolean enableLootTableMixin = true;
    public boolean enableCustomArmorRendererMixin = true;
    public boolean enableClientLanguageMixin = true;
    public boolean enableCraftingAndResultMixins = true;
    public boolean enableWorldAndEntityEventMixins = true;
    public boolean enableBlockItemEventMixin = true;
    public boolean enableVirtualResourcePack = true;
    public boolean enableVirtualDataPack = true;

    // ── [modloader_ui] ───────────────────────────────────────────────────────
    public boolean enableTitleScreenModsButton = true;
    public int titleScreenButtonOffsetX = 0;
    public int titleScreenButtonOffsetY = 0;
    public boolean enablePauseScreenModsButton = true;
    public boolean enableCreateWorldModsButton = true;
    public boolean enableScreenCustomizationApi = true;
    public boolean enableHudOverlay = true;
    public boolean enableToastNotifications = true;
    public boolean enableCustomWindowBranding = true;
    public String windowTitle = "";
    public String windowIcon = "packicon.png";
    public boolean applyDefaultOptionsOnce = true;

    // ── [networking_and_lan] ─────────────────────────────────────────────────
    public boolean enableServerPackSync = true;
    public boolean enableLanModAutoDownload = true;
    public boolean autoReloadClientTextures = true;
    public boolean enforceHostModIsolation = true;
    public int maxLanDownloadMb = 32;
    public boolean allowJavaBridgeForRemoteMods = false;

    // ── [addon_bridge_and_sandbox] ───────────────────────────────────────────
    public boolean enableJavaReflectionBridge = true;
    public boolean autoAllowLoadedModPackages = true;
    public boolean enableNativeEventBridge = true;
    public boolean enableRegistriesAndCapabilitiesBridge = true;
    public boolean enableCrossModLuaApi = true;
    public long maxInstructionsPerCall = 5_000_000L;
    public long maxMillisPerCall = 3_000L;
    public int eventErrorCircuitBreakerLimit = 25;

    // ── [developer] ──────────────────────────────────────────────────────────
    public boolean debugLogging = false;
    public boolean verboseRecipeErrors = false;
    public boolean dumpTypesOnBoot = false;
    public boolean profileOnBoot = false;
    public boolean logDiscoveredMods = true;

    private static final List<OptionDescriptor> DESCRIPTORS = buildDescriptors();

    public LuaCoreMainConfig(Path gameDir) {
        this.configFile = gameDir.resolve("config").resolve("luacore.toml").toAbsolutePath().normalize();
    }

    public Path configFile() {
        return configFile;
    }

    public static List<OptionDescriptor> descriptors() {
        return DESCRIPTORS;
    }

    public void loadOrCreate() {
        if (!Files.isRegularFile(configFile)) {
            save();
            return;
        }
        try {
            String text = Files.readString(configFile, StandardCharsets.UTF_8);
            parseToml(text);
            // Re-save to append any newly introduced options while preserving values
            save();
        } catch (IOException ignored) {
        }
    }

    public void save() {
        try {
            Files.createDirectories(configFile.getParent());
            Files.writeString(configFile, serializeToml(), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }

    public void resetToDefaults() {
        for (OptionDescriptor d : DESCRIPTORS) {
            setValue(d.section(), d.key(), d.defaultValue());
        }
    }

    public Object getValue(String section, String key) {
        return switch (section + "." + key) {
            // general
            case "general.pack_mode" -> packMode;
            case "general.auto_reload_on_save" -> autoReloadOnSave;
            case "general.enable_legacy_root_workspace" -> enableLegacyRootWorkspace;
            case "general.enable_lua_mods_folder" -> enableLuaModsFolder;
            case "general.enable_dynamic_hot_add" -> enableDynamicHotAdd;
            case "general.enable_auto_promotion" -> enableAutoPromotion;
            case "general.migrate_dynamic_on_promotion" -> migrateDynamicOnPromotion;
            case "general.server_plugin_mode" -> serverPluginMode;
            case "general.check_mod_dependencies" -> checkModDependencies;
            case "general.show_dependency_warning_screen" -> showDependencyWarningScreen;
            // integrations
            case "integrations.enable_jei_integration" -> enableJeiIntegration;
            case "integrations.enable_curios_integration" -> enableCuriosIntegration;
            case "integrations.enable_trinkets_integration" -> enableTrinketsIntegration;
            case "integrations.enable_guideme_integration" -> enableGuideMeIntegration;
            case "integrations.enable_recipe_manager_mixin" -> enableRecipeManagerMixin;
            case "integrations.enable_loot_table_mixin" -> enableLootTableMixin;
            case "integrations.enable_custom_armor_renderer_mixin" -> enableCustomArmorRendererMixin;
            case "integrations.enable_client_language_mixin" -> enableClientLanguageMixin;
            case "integrations.enable_crafting_and_result_mixins" -> enableCraftingAndResultMixins;
            case "integrations.enable_world_and_entity_event_mixins" -> enableWorldAndEntityEventMixins;
            case "integrations.enable_block_item_event_mixin" -> enableBlockItemEventMixin;
            case "integrations.enable_virtual_resource_pack" -> enableVirtualResourcePack;
            case "integrations.enable_virtual_data_pack" -> enableVirtualDataPack;
            // modloader_ui
            case "modloader_ui.enable_title_screen_mods_button" -> enableTitleScreenModsButton;
            case "modloader_ui.title_screen_button_offset_x" -> titleScreenButtonOffsetX;
            case "modloader_ui.title_screen_button_offset_y" -> titleScreenButtonOffsetY;
            case "modloader_ui.enable_pause_screen_mods_button" -> enablePauseScreenModsButton;
            case "modloader_ui.enable_create_world_mods_button" -> enableCreateWorldModsButton;
            case "modloader_ui.enable_screen_customization_api" -> enableScreenCustomizationApi;
            case "modloader_ui.enable_hud_overlay" -> enableHudOverlay;
            case "modloader_ui.enable_toast_notifications" -> enableToastNotifications;
            case "modloader_ui.enable_custom_window_branding" -> enableCustomWindowBranding;
            case "modloader_ui.window_title" -> windowTitle;
            case "modloader_ui.window_icon" -> windowIcon;
            case "modloader_ui.apply_default_options_once" -> applyDefaultOptionsOnce;
            // networking_and_lan
            case "networking_and_lan.enable_server_pack_sync" -> enableServerPackSync;
            case "networking_and_lan.enable_lan_mod_auto_download" -> enableLanModAutoDownload;
            case "networking_and_lan.auto_reload_client_textures" -> autoReloadClientTextures;
            case "networking_and_lan.enforce_host_mod_isolation" -> enforceHostModIsolation;
            case "networking_and_lan.max_lan_download_mb" -> maxLanDownloadMb;
            case "networking_and_lan.allow_java_bridge_for_remote_mods" -> allowJavaBridgeForRemoteMods;
            // addon_bridge_and_sandbox
            case "addon_bridge_and_sandbox.enable_java_reflection_bridge" -> enableJavaReflectionBridge;
            case "addon_bridge_and_sandbox.auto_allow_loaded_mod_packages" -> autoAllowLoadedModPackages;
            case "addon_bridge_and_sandbox.enable_native_event_bridge" -> enableNativeEventBridge;
            case "addon_bridge_and_sandbox.enable_registries_and_capabilities_bridge" -> enableRegistriesAndCapabilitiesBridge;
            case "addon_bridge_and_sandbox.enable_cross_mod_lua_api" -> enableCrossModLuaApi;
            case "addon_bridge_and_sandbox.max_instructions_per_call" -> maxInstructionsPerCall;
            case "addon_bridge_and_sandbox.max_millis_per_call" -> maxMillisPerCall;
            case "addon_bridge_and_sandbox.event_error_circuit_breaker_limit" -> eventErrorCircuitBreakerLimit;
            // developer
            case "developer.debug_logging" -> debugLogging;
            case "developer.verbose_recipe_errors" -> verboseRecipeErrors;
            case "developer.dump_types_on_boot" -> dumpTypesOnBoot;
            case "developer.profile_on_boot" -> profileOnBoot;
            case "developer.log_discovered_mods" -> logDiscoveredMods;
            default -> null;
        };
    }

    public void setValue(String section, String key, Object value) {
        if (value == null) return;
        String full = section + "." + key;
        switch (full) {
            // general
            case "general.pack_mode" -> packMode = String.valueOf(value);
            case "general.auto_reload_on_save" -> autoReloadOnSave = asBool(value, false);
            case "general.enable_legacy_root_workspace" -> enableLegacyRootWorkspace = asBool(value, true);
            case "general.enable_lua_mods_folder" -> enableLuaModsFolder = asBool(value, true);
            case "general.enable_dynamic_hot_add" -> enableDynamicHotAdd = asBool(value, true);
            case "general.enable_auto_promotion" -> enableAutoPromotion = asBool(value, true);
            case "general.migrate_dynamic_on_promotion" -> migrateDynamicOnPromotion = asBool(value, true);
            case "general.server_plugin_mode" -> serverPluginMode = String.valueOf(value);
            case "general.check_mod_dependencies" -> checkModDependencies = asBool(value, true);
            case "general.show_dependency_warning_screen" -> showDependencyWarningScreen = asBool(value, true);
            // integrations
            case "integrations.enable_jei_integration" -> enableJeiIntegration = asBool(value, true);
            case "integrations.enable_curios_integration" -> enableCuriosIntegration = asBool(value, true);
            case "integrations.enable_trinkets_integration" -> enableTrinketsIntegration = asBool(value, true);
            case "integrations.enable_guideme_integration" -> enableGuideMeIntegration = asBool(value, true);
            case "integrations.enable_recipe_manager_mixin" -> enableRecipeManagerMixin = asBool(value, true);
            case "integrations.enable_loot_table_mixin" -> enableLootTableMixin = asBool(value, true);
            case "integrations.enable_custom_armor_renderer_mixin" -> enableCustomArmorRendererMixin = asBool(value, true);
            case "integrations.enable_client_language_mixin" -> enableClientLanguageMixin = asBool(value, true);
            case "integrations.enable_crafting_and_result_mixins" -> enableCraftingAndResultMixins = asBool(value, true);
            case "integrations.enable_world_and_entity_event_mixins" -> enableWorldAndEntityEventMixins = asBool(value, true);
            case "integrations.enable_block_item_event_mixin" -> enableBlockItemEventMixin = asBool(value, true);
            case "integrations.enable_virtual_resource_pack" -> enableVirtualResourcePack = asBool(value, true);
            case "integrations.enable_virtual_data_pack" -> enableVirtualDataPack = asBool(value, true);
            // modloader_ui
            case "modloader_ui.enable_title_screen_mods_button" -> enableTitleScreenModsButton = asBool(value, true);
            case "modloader_ui.title_screen_button_offset_x" -> titleScreenButtonOffsetX = (int) clamp(asLong(value, 0), -500, 500);
            case "modloader_ui.title_screen_button_offset_y" -> titleScreenButtonOffsetY = (int) clamp(asLong(value, 0), -500, 500);
            case "modloader_ui.enable_pause_screen_mods_button" -> enablePauseScreenModsButton = asBool(value, true);
            case "modloader_ui.enable_create_world_mods_button" -> enableCreateWorldModsButton = asBool(value, true);
            case "modloader_ui.enable_screen_customization_api" -> enableScreenCustomizationApi = asBool(value, true);
            case "modloader_ui.enable_hud_overlay" -> enableHudOverlay = asBool(value, true);
            case "modloader_ui.enable_toast_notifications" -> enableToastNotifications = asBool(value, true);
            case "modloader_ui.enable_custom_window_branding" -> enableCustomWindowBranding = asBool(value, true);
            case "modloader_ui.window_title" -> windowTitle = String.valueOf(value);
            case "modloader_ui.window_icon" -> windowIcon = String.valueOf(value);
            case "modloader_ui.apply_default_options_once" -> applyDefaultOptionsOnce = asBool(value, true);
            // networking_and_lan
            case "networking_and_lan.enable_server_pack_sync" -> enableServerPackSync = asBool(value, true);
            case "networking_and_lan.enable_lan_mod_auto_download" -> enableLanModAutoDownload = asBool(value, true);
            case "networking_and_lan.auto_reload_client_textures" -> autoReloadClientTextures = asBool(value, true);
            case "networking_and_lan.enforce_host_mod_isolation" -> enforceHostModIsolation = asBool(value, true);
            case "networking_and_lan.max_lan_download_mb" -> maxLanDownloadMb = (int) clamp(asLong(value, 32), 1, 512);
            case "networking_and_lan.allow_java_bridge_for_remote_mods" -> allowJavaBridgeForRemoteMods = asBool(value, false);
            // addon_bridge_and_sandbox
            case "addon_bridge_and_sandbox.enable_java_reflection_bridge" -> enableJavaReflectionBridge = asBool(value, true);
            case "addon_bridge_and_sandbox.auto_allow_loaded_mod_packages" -> autoAllowLoadedModPackages = asBool(value, true);
            case "addon_bridge_and_sandbox.enable_native_event_bridge" -> enableNativeEventBridge = asBool(value, true);
            case "addon_bridge_and_sandbox.enable_registries_and_capabilities_bridge" -> enableRegistriesAndCapabilitiesBridge = asBool(value, true);
            case "addon_bridge_and_sandbox.enable_cross_mod_lua_api" -> enableCrossModLuaApi = asBool(value, true);
            case "addon_bridge_and_sandbox.max_instructions_per_call" -> maxInstructionsPerCall = clamp(asLong(value, 5_000_000L), 100_000L, 100_000_000L);
            case "addon_bridge_and_sandbox.max_millis_per_call" -> maxMillisPerCall = clamp(asLong(value, 3_000L), 250L, 60_000L);
            case "addon_bridge_and_sandbox.event_error_circuit_breaker_limit" -> eventErrorCircuitBreakerLimit = (int) clamp(asLong(value, 25), 5, 1000);
            // developer
            case "developer.debug_logging" -> debugLogging = asBool(value, false);
            case "developer.verbose_recipe_errors" -> verboseRecipeErrors = asBool(value, false);
            case "developer.dump_types_on_boot" -> dumpTypesOnBoot = asBool(value, false);
            case "developer.profile_on_boot" -> profileOnBoot = asBool(value, false);
            case "developer.log_discovered_mods" -> logDiscoveredMods = asBool(value, true);
            default -> {}
        }
    }

    public String serializeToml() {
        StringBuilder sb = new StringBuilder();
        sb.append("# =============================================================================\n");
        sb.append("# LuaCore Main Configuration (config/luacore.toml)\n");
        sb.append("# =============================================================================\n");
        sb.append("# All integrations and modloader hooks are ENABLED (true) by default.\n");
        sb.append("# If a third-party mod conflicts with a specific hook or UI integration,\n");
        sb.append("# disable only the matching option below (or via Title Screen -> LuaCore Mods -> LuaCore Settings).\n");
        sb.append("# =============================================================================\n\n");

        String currentSection = "";
        for (OptionDescriptor d : DESCRIPTORS) {
            if (!d.section().equals(currentSection)) {
                if (!currentSection.isEmpty()) sb.append("\n");
                currentSection = d.section();
                sb.append("[").append(currentSection).append("]\n");
            }
            sb.append("# ").append(d.displayName()).append(": ").append(d.description()).append("\n");
            if (d.conflictHint() != null && !d.conflictHint().isBlank()) {
                sb.append("# Mod conflicts / when to disable: ").append(d.conflictHint()).append("\n");
            }
            if (!d.allowedStrings().isEmpty()) {
                sb.append("# Allowed values: ").append(String.join(", ", d.allowedStrings())).append("\n");
            } else if (d.type() == OptionType.INT || d.type() == OptionType.LONG) {
                sb.append("# Range: ").append(d.minValue()).append(" .. ").append(d.maxValue()).append("\n");
            }
            Object val = getValue(d.section(), d.key());
            sb.append(d.key()).append(" = ").append(formatTomlValue(val)).append("\n\n");
        }
        return sb.toString();
    }

    public void parseToml(String content) {
        if (content == null || content.isBlank()) return;
        String currentSection = "general";
        for (String rawLine : content.split("\\R")) {
            String line = stripTomlComment(rawLine).trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("[") && line.endsWith("]")) {
                currentSection = line.substring(1, line.length() - 1).trim();
                continue;
            }
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String key = line.substring(0, eq).trim();
            String rawVal = line.substring(eq + 1).trim();
            Object parsed = parseTomlScalar(rawVal);
            setValue(currentSection, key, parsed);
        }
    }

    private static String stripTomlComment(String line) {
        boolean inQuotes = false;
        boolean escaped = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (escaped) {
                escaped = false;
                continue;
            }
            if (c == '\\' && inQuotes) {
                escaped = true;
                continue;
            }
            if (c == '"') {
                inQuotes = !inQuotes;
            } else if (c == '#' && !inQuotes) {
                return line.substring(0, i);
            }
        }
        return line;
    }

    private static Object parseTomlScalar(String raw) {
        if (raw.startsWith("\"") && raw.endsWith("\"") && raw.length() >= 2) {
            return raw.substring(1, raw.length() - 1)
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\");
        }
        if ("true".equalsIgnoreCase(raw)) return Boolean.TRUE;
        if ("false".equalsIgnoreCase(raw)) return Boolean.FALSE;
        try {
            return Long.parseLong(raw.replace("_", ""));
        } catch (NumberFormatException ignored) {
        }
        return raw;
    }

    private static String formatTomlValue(Object val) {
        if (val instanceof Boolean b) return b ? "true" : "false";
        if (val instanceof Number n) return String.valueOf(n.longValue());
        String s = val == null ? "" : String.valueOf(val);
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static boolean asBool(Object val, boolean def) {
        if (val instanceof Boolean b) return b;
        if (val instanceof String s) {
            if ("true".equalsIgnoreCase(s)) return true;
            if ("false".equalsIgnoreCase(s)) return false;
        }
        return def;
    }

    private static long asLong(Object val, long def) {
        if (val instanceof Number n) return n.longValue();
        try {
            return Long.parseLong(String.valueOf(val).trim());
        } catch (Exception e) {
            return def;
        }
    }

    private static long clamp(long v, long min, long max) {
        return Math.max(min, Math.min(max, v));
    }

    private static OptionDescriptor boolOpt(String section, String key, String name, String desc, String conflict, boolean def) {
        return new OptionDescriptor(section, key, name, desc, conflict, OptionType.BOOLEAN, def, 0, 1, List.of());
    }

    private static OptionDescriptor intOpt(String section, String key, String name, String desc, String conflict, int def, int min, int max) {
        return new OptionDescriptor(section, key, name, desc, conflict, OptionType.INT, def, min, max, List.of());
    }

    private static OptionDescriptor longOpt(String section, String key, String name, String desc, String conflict, long def, long min, long max) {
        return new OptionDescriptor(section, key, name, desc, conflict, OptionType.LONG, def, min, max, List.of());
    }

    private static OptionDescriptor strOpt(String section, String key, String name, String desc, String conflict, String def, List<String> allowed) {
        return new OptionDescriptor(section, key, name, desc, conflict, OptionType.STRING, def, 0, 0, allowed);
    }

    private static List<OptionDescriptor> buildDescriptors() {
        List<OptionDescriptor> list = new ArrayList<>();
        // [general]
        list.add(strOpt("general", "pack_mode", "Active Pack Mode",
                "Selects which --@packmode scripts are active (e.g. default, expert, skyblock).",
                "No mod conflicts; change for modpack difficulty modes.", "default", List.of()));
        list.add(boolOpt("general", "enable_lua_mods_folder", "Load LuaCore Mods (luacore/mods/)",
                "Discovers and loads packaged LuaCore mods (folders, .luamod, .zip with luacore.mod.lua) from luacore/mods/.",
                "Disable only if you want to temporarily run zero LuaCore mods.", true));
        list.add(boolOpt("general", "enable_legacy_root_workspace", "Legacy Root Workspace (./luacore/)",
                "Keeps loading loose scripts/assets directly from ./luacore/content/, server_scripts/, client_scripts/ alongside luacore/mods/.",
                "Disable if migrating fully to packaged luacore/mods/ packs to avoid duplicate scripts.", true));
        list.add(boolOpt("general", "enable_dynamic_hot_add", "Zero-Restart Dynamic Carriers (Dual-Engine)",
                "Allows hot-adding items, blocks, entities, and menus via /luacore reload or per-world toggles without restarting.",
                "Disable only if a mod strictly requires every item/block to be natively registered at boot.", true));
        list.add(boolOpt("general", "enable_auto_promotion", "Auto-Promote Dynamic Content to Native",
                "Promotes content/ definitions to real native Minecraft registry entries on next game startup.",
                "Disable if you want to stay in 100% Dynamic Carrier mode for plugin-like servers.", true));
        list.add(boolOpt("general", "migrate_dynamic_on_promotion", "Migrate Dynamic Stacks on Promotion",
                "Automatically converts older Dynamic Carrier ItemStacks into promoted Native items when loaded.",
                "Disable if debugging raw carrier NBT components.", true));
        list.add(strOpt("general", "server_plugin_mode", "Server Plugin Mode",
                "auto = dedicated servers use Dynamic Carriers for zero-client-install sync while singleplayer auto-promotes; always = carriers everywhere; never = native boot only.",
                "Set to 'never' if every player installs matching mods and you prefer native-only registries on servers.",
                "auto", List.of("auto", "always", "never")));
        list.add(boolOpt("general", "check_mod_dependencies", "Enforce LuaCore Mod Dependencies",
                "Validates required Java mods and LuaCore mods declared in luacore.mod.lua before loading a mod.",
                "Disable only for emergency debugging when testing an addon without its base mod.", true));
        list.add(boolOpt("general", "show_dependency_warning_screen", "Show Missing Dependency Warning Screen",
                "Displays a non-blocking warning screen on Title Screen if any enabled LuaCore mod has missing dependencies or conflicts.",
                "Disable if you prefer seeing warnings only via the red badge on the LuaCore Mods button.", true));
        list.add(boolOpt("general", "auto_reload_on_save", "Auto-Reload Scripts on File Save",
                "Watches luacore/ for saved .lua changes and triggers automatic hot-reload.",
                "Keep false in production modpacks to avoid unintended reloads.", false));

        // [integrations]
        list.add(boolOpt("integrations", "enable_jei_integration", "JEI Integration",
                "Registers custom LuaCore recipe categories, hidden items, and info tabs inside Just Enough Items (JEI).",
                "Disable if you experience JEI/REI/EMI overlay conflicts or use a non-standard JEI fork.", true));
        list.add(boolOpt("integrations", "enable_curios_integration", "Curios API Integration (NeoForge)",
                "Enables custom Curios slot creation (luacore.curios.register_slot), equip/tick callbacks, and Curio datapack generation.",
                "Disable if using Accessories (Curios compat layer) and experiencing duplicate slots or render issues.", true));
        list.add(boolOpt("integrations", "enable_trinkets_integration", "Trinkets API Integration (Fabric)",
                "Enables Fabric Trinkets slot definitions, callbacks, and datapack generation.",
                "Disable if using Accessories or another Trinkets replacement causing slot conflicts.", true));
        list.add(boolOpt("integrations", "enable_guideme_integration", "GuideME Virtual Guidebooks",
                "Generates virtual GuideME books and localized UTF-8 Markdown pages from luacore.guides.register.",
                "Disable if another mod overrides GuideME resource discovery or you use Patchouli exclusively.", true));
        list.add(boolOpt("integrations", "enable_recipe_manager_mixin", "Recipe Manager Hook (luacore.recipes)",
                "Injects LuaCore's live recipe additions, removals, and replacements into Minecraft's RecipeManager.",
                "Disable if a mod completely replaces RecipeManager internals (will disable luacore.recipes modifications).", true));
        list.add(boolOpt("integrations", "enable_loot_table_mixin", "Loot Table Hook (luacore.loot)",
                "Modifies block, entity, chest, and fishing loot tables via LuaCore's built-in Loot Engine.",
                "Disable if experiencing double-drop conflicts with LootJS or aggressive custom loot modifiers.", true));
        list.add(boolOpt("integrations", "enable_custom_armor_renderer_mixin", "3D Blockbench Armor Renderer Hook",
                "Renders custom 3D .bbmodel wearable armor pieces on players and humanoid mobs.",
                "Disable if you see armor visual glitches with Iris Shaders, OptiFine, GeckoLib, Epic Fight, or FirstPersonModel.", true));
        list.add(boolOpt("integrations", "enable_client_language_mixin", "Dynamic Client Language Hook",
                "Injects LuaCore translations, MobEffect names, Curios slot names, and luacore.lang overrides without restarting.",
                "Disable if conflicting with custom language-loader or live translation mods.", true));
        list.add(boolOpt("integrations", "enable_crafting_and_result_mixins", "Crafting & Result Slot Hooks",
                "Fires item.crafted events and enables custom crafting grid durability/remainder logic.",
                "Disable if conflicting with FastWorkbench, Polymorph, or heavily rewritten CraftingMenu mods.", true));
        list.add(boolOpt("integrations", "enable_world_and_entity_event_mixins", "Explosion & Living Entity Hooks",
                "Fires explosion, living tick, and item.food_eaten LuaCore events across NeoForge and Fabric.",
                "Disable if conflicting with physics/explosion overhaul mods (e.g. Physics Mod, Valkyrien Skies).", true));
        list.add(boolOpt("integrations", "enable_block_item_event_mixin", "Block Placement Mixin (Fabric)",
                "Fires block.placed events reliably on Fabric when placing blocks with BlockItem.",
                "Disable on Fabric if another mod wraps BlockItem.place in an incompatible way.", true));
        list.add(boolOpt("integrations", "enable_virtual_resource_pack", "Virtual Resource Pack (assets/)",
                "Mounts LuaCore mod textures, 3D models, blockstates, and sounds.json as a built-in resource pack.",
                "Disable only for diagnosing resource pack ordering conflicts with texture-overhaul mods.", true));
        list.add(boolOpt("integrations", "enable_virtual_data_pack", "Virtual Data Pack (data/)",
                "Mounts LuaCore mod recipes, tags, worldgen, structures, Curios slots, and dimensions as a built-in datapack.",
                "Disable only for diagnosing datapack conflicts.", true));

        // [modloader_ui]
        list.add(boolOpt("modloader_ui", "enable_title_screen_mods_button", "Title Screen 'LuaCore Mods' Button",
                "Adds the 'LuaCore Mods' button (with problem badge) directly onto the Minecraft Title Screen.",
                "Disable if using FancyMenu, PackMenu, or CustomMainMenu and the button overlaps your custom layout (or adjust X/Y offsets below).", true));
        list.add(intOpt("modloader_ui", "title_screen_button_offset_x", "Title Screen Button Offset X",
                "Horizontal pixel offset for the 'LuaCore Mods' button on Title Screen.",
                "Adjust if another mod (e.g. ModMenu, Essential, FancyMenu) occupies the same slot.", 0, -500, 500));
        list.add(intOpt("modloader_ui", "title_screen_button_offset_y", "Title Screen Button Offset Y",
                "Vertical pixel offset for the 'LuaCore Mods' button on Title Screen.",
                "Adjust if another mod occupies the same row.", 0, -500, 500));
        list.add(boolOpt("modloader_ui", "enable_pause_screen_mods_button", "Pause Menu 'LuaCore Mods' Button",
                "Adds a quick 'LuaCore Mods' button on the in-game Pause Screen to inspect active mods and configs.",
                "Disable if conflicting with BetterPauseScreen, Essential, or ModMenu pause layouts.", true));
        list.add(boolOpt("modloader_ui", "enable_create_world_mods_button", "Create World 'LuaCore Mods...' Button",
                "Adds the per-world LuaCore mod selector button onto the Create New World screen.",
                "Disable if a mod completely replaces CreateWorldScreen (you can still edit <world>/luacore_world_mods.json).", true));
        list.add(boolOpt("modloader_ui", "enable_screen_customization_api", "Lua Screen Customization API (luacore.screens)",
                "Allows LuaCore mods to customize TitleScreen, PauseScreen, and other menus or open custom Lua GUI screens.",
                "Disable if FancyMenu / PackMenu handles your menus and you want to prevent Lua mods from altering screens.", true));
        list.add(boolOpt("modloader_ui", "enable_hud_overlay", "HUD Overlay Renderer (luacore.hud)",
                "Renders server-synced and client-side LuaCore HUD widgets.",
                "Disable if conflicting with custom HUD overhaul mods.", true));
        list.add(boolOpt("modloader_ui", "enable_toast_notifications", "Toast Notifications (luacore.client.toast)",
                "Shows Minecraft toast popups for LuaCore mod alerts, LAN download completions, and script notifications.",
                "Disable if using a toast-blocker mod (e.g. Toast Control).", true));
        list.add(boolOpt("modloader_ui", "enable_custom_window_branding", "Custom Window Title & Icon",
                "Allows LuaCore packs to customize the Minecraft window icon and title.",
                "Disable if another branding mod (e.g. FancyMenu / CustomWindowTitle) sets the window title/icon.", true));
        list.add(strOpt("modloader_ui", "window_title", "Custom Window Title",
                "Optional custom Minecraft window title (leave blank to keep default).",
                "Leave blank if using another window title mod.", "", List.of()));
        list.add(strOpt("modloader_ui", "window_icon", "Custom Window Icon Filename",
                "Icon PNG path relative to luacore/config/ (e.g. packicon.png).",
                "No conflicts when file does not exist.", "packicon.png", List.of()));
        list.add(boolOpt("modloader_ui", "apply_default_options_once", "Apply defaultoptions.txt Once",
                "Copies luacore/config/defaultoptions.txt into Minecraft options on first launch.",
                "Disable if using the Default Options mod separately.", true));

        // [networking_and_lan]
        list.add(boolOpt("networking_and_lan", "enable_server_pack_sync", "Server -> Client Dynamic Pack Sync",
                "Streams server-side virtual assets, dynamic content definitions, and client scripts to joining players.",
                "Disable if you distribute a static modpack and want zero network pack syncing.", true));
        list.add(boolOpt("networking_and_lan", "enable_lan_mod_auto_download", "LAN / Server Required Mod Download Prompt",
                "Prompts joining players to download missing required LuaCore mods from the LAN host or server with SHA-256 verification.",
                "Disable if you prefer manual mod installation only.", true));
        list.add(boolOpt("networking_and_lan", "auto_reload_client_textures", "Auto-Reload Client Textures on Sync",
                "Automatically triggers a Minecraft resource reload on clients when a server pushes new textures or LAN mods.",
                "Disable if joining frequently with slow resource-pack reloads (press F3+T manually instead).", true));
        list.add(boolOpt("networking_and_lan", "enforce_host_mod_isolation", "Isolate Extra Local Mods on Foreign Servers/LAN",
                "Temporarily disables a joining client's extra local LuaCore mods that are NOT active in the host's world.",
                "Keep true so a player's personal content mods do not bleed into another player's LAN world.", true));
        list.add(intOpt("networking_and_lan", "max_lan_download_mb", "Max LAN/Server Mod Download Size (MB)",
                "Safety limit for the maximum total size of LuaCore mods accepted from a host.",
                "Increase if hosting large 3D/audio LuaCore mods over LAN.", 32, 1, 512));
        list.add(boolOpt("networking_and_lan", "allow_java_bridge_for_remote_mods", "Allow luacore.java for Remote LAN Mods",
                "SECURITY: Defaults to FALSE! When false, mods downloaded over LAN/multiplayer cannot call luacore.java reflection.",
                "Only enable if you 100% trust the LAN host/server owner.", false));

        // [addon_bridge_and_sandbox]
        list.add(boolOpt("addon_bridge_and_sandbox", "enable_java_reflection_bridge", "Universal Java Mod Bridge (luacore.java)",
                "Enables safe reflection access to Minecraft and third-party Java mod APIs (classes, methods, fields, proxies) under ClassFilter.",
                "Disable for strict script-only sandboxing with zero Java interop.", true));
        list.add(boolOpt("addon_bridge_and_sandbox", "auto_allow_loaded_mod_packages", "Auto-Allow Installed Java Mod Classes",
                "Allows local LuaCore mods to call classes from installed Java mods (Create, Mekanism, Botania, etc.) while keeping the JVM system blacklist active.",
                "Disable to require manual whitelisting in luacore/config/luacore.classfilter.txt.", true));
        list.add(boolOpt("addon_bridge_and_sandbox", "enable_native_event_bridge", "Native Loader Event Bridge (luacore.native.on)",
                "Allows LuaCore mods to subscribe directly to NeoForge EVENT_BUS / MOD_BUS and Fabric callback events from any mod.",
                "Disable if a mod fires non-standard events that fail reflection wrapping.", true));
        list.add(boolOpt("addon_bridge_and_sandbox", "enable_registries_and_capabilities_bridge", "Registries, Capabilities & DataComponents Bridge",
                "Exposes luacore.registries, block_entity:get_capability, and item:get_component/set_component for cross-mod addons.",
                "Disable only if diagnosing a broken third-party DataComponent Codec.", true));
        list.add(boolOpt("addon_bridge_and_sandbox", "enable_cross_mod_lua_api", "LuaCore-to-LuaCore API Bus (luacore.api)",
                "Allows LuaCore mods to export and consume public Lua APIs (luacore.api.export / get) to build addons for other LuaCore mods.",
                "No known mod conflicts.", true));
        list.add(longOpt("addon_bridge_and_sandbox", "max_instructions_per_call", "Watchdog Max Instructions per Call",
                "Maximum Cobalt Lua VM bytecode instructions allowed in a single script call before aborting infinite loops.",
                "Increase if heavy worldgen or structure scripts legitimately need more cycles.", 5_000_000L, 100_000L, 100_000_000L));
        list.add(longOpt("addon_bridge_and_sandbox", "max_millis_per_call", "Watchdog Max Milliseconds per Call",
                "Maximum wall-clock milliseconds allowed for a single Lua callback before aborting.",
                "Increase on slow hardware or large script loads.", 3_000L, 250L, 60_000L));
        list.add(intOpt("addon_bridge_and_sandbox", "event_error_circuit_breaker_limit", "Event Listener Circuit-Breaker Limit",
                "Consecutive errors from one Lua event listener before muting it until /luacore reload (prevents log spam).",
                "No mod conflicts.", 25, 5, 1000));

        // [developer]
        list.add(boolOpt("developer", "debug_logging", "Verbose Debug Logging",
                "Logs detailed LuaCore modloader, virtual pack, and event diagnostics to latest.log.",
                "Disable in normal play to keep logs clean.", false));
        list.add(boolOpt("developer", "verbose_recipe_errors", "Verbose Recipe Errors",
                "Prints full stack traces for malformed recipe definitions.",
                "Helpful when authoring new recipe schemas.", false));
        list.add(boolOpt("developer", "dump_types_on_boot", "Auto-Dump LuaLS Stubs on Boot",
                "Automatically runs /luacore dump during startup to refresh IDE autocomplete stubs.",
                "Enable during active development.", false));
        list.add(boolOpt("developer", "profile_on_boot", "Start Profiler on Boot",
                "Records Lua callback execution timings from startup for /luacore profile.",
                "Small overhead; enable only when profiling.", false));
        list.add(boolOpt("developer", "log_discovered_mods", "Log Discovered LuaCore Mods on Startup",
                "Prints a neat summary table of all discovered LuaCore mods, versions, hashes, and statuses to the log.",
                "No mod conflicts.", true));

        return Collections.unmodifiableList(list);
    }
}
