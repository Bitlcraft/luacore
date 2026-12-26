package com.luacore.runtime.dsl;

import java.util.*;

/**
 * Pure-JVM content definition records parsed from Lua `content/*.lua` scripts.
 *
 * The exact same definition powers:
 *  - Native Minecraft registration at game boot (mode = "auto" or "native")
 *  - Zero-restart Dynamic Carrier activation during live `/luacore reload` & Server Plugin Mode
 *  - Hot-reloading of callbacks, 3D Blockbench models, textures, animations, tooltips, and recipes!
 */
public final class ContentDefinition {
    public enum RegistrationMode {
        /** Register natively on boot; hot-spawn via Dynamic Carrier if added while game is running. */
        AUTO,
        /** Always use Dynamic Carrier (instant zero-restart even on first creation). */
        DYNAMIC,
        /** Native registry entry only (requires restart if newly added after boot). */
        NATIVE
    }

    public record FoodDef(
            int nutrition,
            float saturation,
            boolean alwaysEdible,
            boolean fastToEat,
            boolean meat,
            List<MobEffectChance> effects
    ) {
        public FoodDef {
            effects = effects == null ? List.of() : List.copyOf(effects);
        }
    }

    public record MobEffectChance(String effectId, int durationTicks, int amplifier, float probability) {}

    public record AttributeModDef(String attributeId, String modifierId, double amount, String operation, String slot) {
        public AttributeModDef(String attributeId, String modifierId, double amount, String operation) {
            this(attributeId, modifierId, amount, operation, "mainhand");
        }
        public AttributeModDef {
            operation = operation == null || operation.isBlank() ? "add_value" : operation.toLowerCase(Locale.ROOT);
            slot = slot == null || slot.isBlank() ? "mainhand" : slot.toLowerCase(Locale.ROOT);
        }
    }

    public record CurioSlotDef(
            String id,
            String displayName,
            String trinketGroup,
            int size,
            int order,
            String icon,
            List<String> entities
    ) {
        public CurioSlotDef(String id, String trinketGroup, int size, int order, String icon, List<String> entities) {
            this(id, null, trinketGroup, size, order, icon, entities);
        }

        public CurioSlotDef {
            id = id == null || id.isBlank() ? "curio" : id.trim().toLowerCase(Locale.ROOT);
            String[] pair = CurioDef.mapToTrinketSlotPair(id);
            trinketGroup = trinketGroup == null || trinketGroup.isBlank() ? pair[0] : trinketGroup.trim().toLowerCase(Locale.ROOT);
            size = Math.max(1, size);
            entities = (entities == null || entities.isEmpty()) ? List.of("minecraft:player") : List.copyOf(entities);
        }
    }

    public record CurioDef(
            List<String> slots,
            boolean equipFromUse,
            int tickInterval,
            String dropRule, // default, keep, destroy, always_drop
            boolean makesPiglinsNeutral,
            boolean walkOnPowderedSnow,
            boolean enderMask,
            int fortuneBonus,
            int lootingBonus,
            List<AttributeModDef> attributes,
            Map<String, Integer> extraSlots,
            String model3d,
            boolean render3d,
            String attachBone, // auto, head, body, right_arm, left_arm, right_leg, left_leg
            float[] offset,
            float[] rotation,
            float scale
    ) {
        public CurioDef {
            if (slots == null || slots.isEmpty()) {
                slots = List.of("curio");
            } else {
                List<String> clean = new ArrayList<>();
                for (String s : slots) {
                    if (s != null && !s.isBlank()) clean.add(s.trim().toLowerCase(Locale.ROOT));
                }
                slots = clean.isEmpty() ? List.of("curio") : List.copyOf(clean);
            }
            tickInterval = Math.max(1, tickInterval);
            dropRule = dropRule == null || dropRule.isBlank() ? "default" : dropRule.trim().toLowerCase(Locale.ROOT);
            attributes = attributes == null ? List.of() : List.copyOf(attributes);
            extraSlots = extraSlots == null ? Map.of() : Map.copyOf(extraSlots);
            attachBone = attachBone == null || attachBone.isBlank() ? "auto" : attachBone.trim().toLowerCase(Locale.ROOT);
            offset = (offset == null || offset.length < 3) ? new float[]{0f, 0f, 0f} : new float[]{offset[0], offset[1], offset[2]};
            rotation = (rotation == null || rotation.length < 3) ? new float[]{0f, 0f, 0f} : new float[]{rotation[0], rotation[1], rotation[2]};
            scale = scale <= 0f ? 1.0f : scale;
        }

        public boolean matchesCuriosSlot(String slotId) {
            if (slotId == null || slotId.isBlank()) return false;
            String norm = slotId.trim().toLowerCase(Locale.ROOT);
            for (String s : slots) {
                if ("curio".equals(s) || "any".equals(s) || s.equals(norm)) return true;
                int slash = s.indexOf('/');
                if (slash > 0 && s.substring(slash + 1).equals(norm)) return true;
            }
            return false;
        }

        public boolean matchesTrinketsSlot(String group, String slot) {
            if (group == null || slot == null) return false;
            String g = group.trim().toLowerCase(Locale.ROOT);
            String sl = slot.trim().toLowerCase(Locale.ROOT);
            String combined = g + "/" + sl;
            for (String s : slots) {
                if ("curio".equals(s) || "any".equals(s) || s.equals(combined)) return true;
                String[] mapped = mapToTrinketSlotPair(s);
                if (mapped[0].equals(g) && mapped[1].equals(sl)) return true;
                if ("back".equals(s) && "chest".equals(g) && ("cape".equals(sl) || "back".equals(sl))) return true;
                if ("head".equals(s) && "head".equals(g) && ("hat".equals(sl) || "face".equals(sl))) return true;
                if ("ring".equals(s) && ("hand".equals(g) || "offhand".equals(g)) && "ring".equals(sl)) return true;
            }
            return false;
        }

        public static String[] mapToTrinketSlotPair(String rawSlot) {
            if (rawSlot == null || rawSlot.isBlank()) return new String[]{"chest", "necklace"};
            String s = rawSlot.trim().toLowerCase(Locale.ROOT);
            int slash = s.indexOf('/');
            if (slash > 0 && slash < s.length() - 1) {
                return new String[]{s.substring(0, slash), s.substring(slash + 1)};
            }
            return switch (s) {
                case "ring" -> new String[]{"hand", "ring"};
                case "bracelet" -> new String[]{"offhand", "ring"};
                case "hands", "glove", "gloves" -> new String[]{"hand", "glove"};
                case "head", "hat" -> new String[]{"head", "hat"};
                case "face" -> new String[]{"head", "face"};
                case "necklace", "charm" -> new String[]{"chest", "necklace"};
                case "back", "cape", "wings" -> new String[]{"chest", "cape"};
                case "belt" -> new String[]{"legs", "belt"};
                case "feet", "shoes", "boots" -> new String[]{"feet", "shoes"};
                default -> new String[]{"chest", s};
            };
        }

        public String resolvedAttachBone() {
            if (!"auto".equals(attachBone)) return attachBone;
            String primary = slots.get(0);
            int slash = primary.indexOf('/');
            String base = slash > 0 ? primary.substring(slash + 1) : primary;
            return switch (base) {
                case "head", "hat", "face" -> "head";
                case "ring", "hands", "glove", "gloves" -> "right_arm";
                case "bracelet" -> "left_arm";
                case "feet", "shoes" -> "right_leg";
                default -> "body";
            };
        }
    }

    public record ItemDef(
            String id,
            RegistrationMode mode,
            String itemType, // basic, sword, pickaxe, axe, shovel, hoe, shears, helmet, chestplate, leggings, boots, bow, music_disc, spawn_egg
            String displayName,
            String translationKey,
            int maxStackSize,
            int durability,
            int burnTime,
            boolean fireResistant,
            boolean glow,
            String rarity, // common, uncommon, rare, epic
            String containerItem,
            String tier,
            double attackDamage,
            double attackSpeed,
            String texture,
            Map<String, String> textureLayers,
            String parentModel,
            Map<String, Object> customModelJson,
            List<String> tags,
            List<String> tooltips,
            Map<Integer, Integer> tintColors,
            String creativeTab,
            FoodDef food,
            String useAnimation,
            int useDuration,
            String jukeboxSong,
            List<AttributeModDef> attributes,
            // 3D Blockbench & specialized item fields
            String model3d,
            String animations3d,
            String emissiveTexture,
            String modelBbmodelBase64,
            String armorModel3d,
            String projectileId,
            String spawnEntityId,
            // Optional Curios (NeoForge) / Trinkets (Fabric) accessory definition
            CurioDef curio,
            // Optional built-in FE energy storage (batteries, energy tools/paxel, energy armor!)
            int energyCapacity,
            int energyBarColor
    ) {
        public ItemDef(
                String id, RegistrationMode mode, String itemType, String displayName, String translationKey,
                int maxStackSize, int durability, int burnTime, boolean fireResistant, boolean glow,
                String rarity, String containerItem, String tier, double attackDamage, double attackSpeed,
                String texture, Map<String, String> textureLayers, String parentModel,
                Map<String, Object> customModelJson, List<String> tags, List<String> tooltips,
                Map<Integer, Integer> tintColors, String creativeTab, FoodDef food,
                String useAnimation, int useDuration, String jukeboxSong, List<AttributeModDef> attributes,
                String model3d, String animations3d, String emissiveTexture, String modelBbmodelBase64,
                String armorModel3d, String projectileId, String spawnEntityId, CurioDef curio
        ) {
            this(id, mode, itemType, displayName, translationKey, maxStackSize, durability, burnTime,
                    fireResistant, glow, rarity, containerItem, tier, attackDamage, attackSpeed,
                    texture, textureLayers, parentModel, customModelJson, tags, tooltips, tintColors,
                    creativeTab, food, useAnimation, useDuration, jukeboxSong, attributes,
                    model3d, animations3d, emissiveTexture, modelBbmodelBase64, armorModel3d,
                    projectileId, spawnEntityId, curio, 0, 0x00E5FF);
        }

        public ItemDef(
                String id, RegistrationMode mode, String itemType, String displayName, String translationKey,
                int maxStackSize, int durability, int burnTime, boolean fireResistant, boolean glow,
                String rarity, String containerItem, String tier, double attackDamage, double attackSpeed,
                String texture, Map<String, String> textureLayers, String parentModel,
                Map<String, Object> customModelJson, List<String> tags, List<String> tooltips,
                Map<Integer, Integer> tintColors, String creativeTab, FoodDef food,
                String useAnimation, int useDuration, String jukeboxSong, List<AttributeModDef> attributes,
                String model3d, String animations3d, String emissiveTexture, String modelBbmodelBase64,
                String armorModel3d, String projectileId, String spawnEntityId
        ) {
            this(id, mode, itemType, displayName, translationKey, maxStackSize, durability, burnTime,
                    fireResistant, glow, rarity, containerItem, tier, attackDamage, attackSpeed,
                    texture, textureLayers, parentModel, customModelJson, tags, tooltips, tintColors,
                    creativeTab, food, useAnimation, useDuration, jukeboxSong, attributes,
                    model3d, animations3d, emissiveTexture, modelBbmodelBase64, armorModel3d,
                    projectileId, spawnEntityId, null, 0, 0x00E5FF);
        }

        public ItemDef(
                String id, RegistrationMode mode, String itemType, String displayName, String translationKey,
                int maxStackSize, int durability, int burnTime, boolean fireResistant, boolean glow,
                String rarity, String containerItem, String tier, double attackDamage, double attackSpeed,
                String texture, Map<String, String> textureLayers, String parentModel,
                Map<String, Object> customModelJson, List<String> tags, List<String> tooltips,
                Map<Integer, Integer> tintColors, String creativeTab, FoodDef food,
                String useAnimation, int useDuration, String jukeboxSong, List<AttributeModDef> attributes
        ) {
            this(id, mode, itemType, displayName, translationKey, maxStackSize, durability, burnTime,
                    fireResistant, glow, rarity, containerItem, tier, attackDamage, attackSpeed,
                    texture, textureLayers, parentModel, customModelJson, tags, tooltips, tintColors,
                    creativeTab, food, useAnimation, useDuration, jukeboxSong, attributes,
                    null, null, null, null, null, null, null, null, 0, 0x00E5FF);
        }

        public ItemDef {
            id = ItemSpec.normalizeId(id);
            mode = mode == null ? RegistrationMode.AUTO : mode;
            itemType = itemType == null || itemType.isBlank() ? "basic" : itemType.trim().toLowerCase(Locale.ROOT);
            maxStackSize = maxStackSize <= 0 ? 64 : Math.min(99, maxStackSize);
            rarity = rarity == null || rarity.isBlank() ? "common" : rarity.trim().toLowerCase(Locale.ROOT);
            textureLayers = textureLayers == null ? Map.of() : Map.copyOf(textureLayers);
            customModelJson = customModelJson == null ? Map.of() : Map.copyOf(customModelJson);
            tags = tags == null ? List.of() : List.copyOf(tags);
            tooltips = tooltips == null ? List.of() : List.copyOf(tooltips);
            tintColors = tintColors == null ? Map.of() : Map.copyOf(tintColors);
            attributes = attributes == null ? List.of() : List.copyOf(attributes);
            energyCapacity = Math.max(0, energyCapacity);
            energyBarColor = energyBarColor == 0 ? 0x00E5FF : (energyBarColor & 0xFFFFFF);
        }
    }

    public record VoxelBox(double x0, double y0, double z0, double x1, double y1, double z1, boolean scale16) {}

    public record BlockEntityDef(
            boolean enabled,
            int tickInterval,
            int inventorySlots,
            int energyCapacity,
            int energyMaxReceive,
            int energyMaxExtract,
            int fluidCapacityMb,
            String menuId,
            Map<String, Object> defaultData
    ) {
        public BlockEntityDef {
            defaultData = defaultData == null ? Map.of() : Map.copyOf(defaultData);
        }
    }

    public record BlockDef(
            String id,
            RegistrationMode mode,
            String blockType, // basic, slab, stairs, fence, fence_gate, pressure_plate, wall, button, falling, crop, cardinal, detector
            String displayName,
            float hardness,
            float resistance,
            boolean unbreakable,
            boolean requiresTool,
            String soundType,
            String mapColor,
            int light, // unified 0..15 everywhere!
            float friction, // unified friction (default 0.6)
            float speedFactor,
            float jumpFactor,
            String renderType, // solid, cutout, cutout_mipped, translucent
            boolean opaque,
            boolean fullBlock,
            boolean noCollision,
            boolean waterlogged,
            boolean redstoneConductor,
            boolean noDrops,
            boolean noItem,
            boolean randomlyTicking,
            List<VoxelBox> boxes,
            List<String> properties,
            List<String> blockTags,
            List<String> itemTags,
            String textureAll,
            Map<String, String> sideTextures,
            String model,
            String creativeTab,
            BlockEntityDef blockEntity,
            // 3D Blockbench & tint fields
            String model3d,
            String animations3d,
            String emissiveTexture,
            String modelBbmodelBase64,
            int tintColor
    ) {
        public BlockDef(
                String id, RegistrationMode mode, String blockType, String displayName,
                float hardness, float resistance, boolean unbreakable, boolean requiresTool,
                String soundType, String mapColor, int light, float friction, float speedFactor,
                float jumpFactor, String renderType, boolean opaque, boolean fullBlock,
                boolean noCollision, boolean waterlogged, boolean redstoneConductor, boolean noDrops,
                boolean noItem, boolean randomlyTicking, List<VoxelBox> boxes, List<String> properties,
                List<String> blockTags, List<String> itemTags, String textureAll,
                Map<String, String> sideTextures, String model, String creativeTab,
                BlockEntityDef blockEntity
        ) {
            this(id, mode, blockType, displayName, hardness, resistance, unbreakable, requiresTool,
                    soundType, mapColor, light, friction, speedFactor, jumpFactor, renderType,
                    opaque, fullBlock, noCollision, waterlogged, redstoneConductor, noDrops,
                    noItem, randomlyTicking, boxes, properties, blockTags, itemTags, textureAll,
                    sideTextures, model, creativeTab, blockEntity,
                    null, null, null, null, 0);
        }

        public BlockDef {
            id = ItemSpec.normalizeId(id);
            mode = mode == null ? RegistrationMode.AUTO : mode;
            blockType = blockType == null || blockType.isBlank() ? "basic" : blockType.trim().toLowerCase(Locale.ROOT);
            soundType = soundType == null || soundType.isBlank() ? "stone" : soundType.trim().toLowerCase(Locale.ROOT);
            mapColor = mapColor == null || mapColor.isBlank() ? "stone" : mapColor.trim().toLowerCase(Locale.ROOT);
            light = Math.max(0, Math.min(15, light));
            renderType = renderType == null || renderType.isBlank() ? "solid" : renderType.trim().toLowerCase(Locale.ROOT);
            boxes = boxes == null ? List.of() : List.copyOf(boxes);
            properties = properties == null ? List.of() : List.copyOf(properties);
            blockTags = blockTags == null ? List.of() : List.copyOf(blockTags);
            itemTags = itemTags == null ? List.of() : List.copyOf(itemTags);
            sideTextures = sideTextures == null ? Map.of() : Map.copyOf(sideTextures);
        }
    }

    public record FluidDef(
            String id,
            String preset, // raw, thin, thick
            String displayName,
            int tintColor,
            String stillTexture,
            String flowingTexture,
            String renderType,
            int light,
            int density,
            int temperature,
            int viscosity,
            int tickRate,
            int slopeFindDistance,
            int levelDecreasePerBlock,
            boolean canSwim,
            boolean canDrown,
            boolean canPushEntity,
            boolean canExtinguish,
            boolean canConvertToSource,
            boolean supportsBoating,
            boolean noBucket,
            boolean noBlock,
            boolean autoGenerateFlowing,
            String bucketFillSound,
            String bucketEmptySound,
            String pathType,
            List<String> tags
    ) {
        public FluidDef {
            id = ItemSpec.normalizeId(id);
            preset = preset == null || preset.isBlank() ? "thin" : preset.trim().toLowerCase(Locale.ROOT);
            renderType = renderType == null || renderType.isBlank() ? "translucent" : renderType.trim().toLowerCase(Locale.ROOT);
            tags = tags == null ? List.of() : List.copyOf(tags);
        }
    }

    public record MobEffectDef(
            String id,
            RegistrationMode mode,
            String displayName,
            String category, // beneficial, harmful, neutral
            int color,
            boolean instant,
            int tickInterval,
            List<AttributeModDef> attributes,
            String icon
    ) {
        public MobEffectDef(
                String id, RegistrationMode mode, String displayName, String category,
                int color, boolean instant, int tickInterval, List<AttributeModDef> attributes
        ) {
            this(id, mode, displayName, category, color, instant, tickInterval, attributes, null);
        }

        public MobEffectDef {
            id = ItemSpec.normalizeId(id);
            mode = mode == null ? RegistrationMode.AUTO : mode;
            category = category == null || category.isBlank() ? "neutral" : category.trim().toLowerCase(Locale.ROOT);
            tickInterval = Math.max(1, tickInterval);
            attributes = attributes == null ? List.of() : List.copyOf(attributes);
        }
    }

    public record ToolTierDef(
            String id,
            int uses,
            float speed,
            float attackDamageBonus,
            int enchantmentValue,
            String incorrectBlocksForDropsTag,
            String repairIngredient
    ) {}

    public record ArmorTierDef(
            String id,
            int durabilityMultiplier,
            int[] slotProtections, // [boots, leggings, chestplate, helmet]
            int enchantmentValue,
            String equipSound,
            String repairIngredient,
            float toughness,
            float knockbackResistance
    ) {}

    public record CreativeTabDef(
            String id,
            String displayName,
            String iconItem,
            List<String> items
    ) {
        public CreativeTabDef {
            id = ItemSpec.normalizeId(id);
            items = items == null ? List.of() : List.copyOf(items);
        }
    }

    public record MenuSlotDef(int index, int x, int y, String kind, String filterIngredient) {}

    public record MenuButtonDef(String id, int x, int y, int width, int height, String label) {}

    public record MenuBarDef(String id, String kind, int x, int y, int width, int height, int color, String dataKey, int maxValue) {}

    public record MenuPanelDef(String id, int x, int y, int width, int height, int color, int borderColor) {}

    public record MenuLabelDef(String id, int x, int y, String text, int color, boolean shadow, boolean centered, float scale, int maxWidth) {
        public MenuLabelDef {
            text = text == null ? "" : text;
            scale = scale <= 0f ? 1.0f : scale;
            maxWidth = Math.max(0, maxWidth);
        }
    }

    public record MenuClickableZoneDef(String id, int x, int y, int width, int height, int hoverColor, String tooltip) {}

    public record MenuDef(
            String id,
            String title,
            int width,
            int height,
            String backgroundTexture,
            boolean includePlayerInventory,
            int playerInvX,
            int playerInvY,
            List<MenuSlotDef> slots,
            List<MenuButtonDef> buttons,
            List<MenuBarDef> bars,
            boolean showTitle,
            boolean showInventoryTitle,
            List<MenuPanelDef> panels,
            List<MenuLabelDef> labels,
            List<MenuClickableZoneDef> clickZones
    ) {
        public MenuDef(
                String id, String title, int width, int height, String backgroundTexture,
                boolean includePlayerInventory, int playerInvX, int playerInvY,
                List<MenuSlotDef> slots, List<MenuButtonDef> buttons, List<MenuBarDef> bars
        ) {
            this(id, title, width, height, backgroundTexture, includePlayerInventory,
                    playerInvX, playerInvY, slots, buttons, bars,
                    true, includePlayerInventory, List.of(), List.of(), List.of());
        }

        public MenuDef {
            id = ItemSpec.normalizeId(id);
            width = width <= 0 ? 176 : width;
            height = height <= 0 ? 166 : height;
            slots = slots == null ? List.of() : List.copyOf(slots);
            buttons = buttons == null ? List.of() : List.copyOf(buttons);
            bars = bars == null ? List.of() : List.copyOf(bars);
            panels = panels == null ? List.of() : List.copyOf(panels);
            labels = labels == null ? List.of() : List.copyOf(labels);
            clickZones = clickZones == null ? List.of() : List.copyOf(clickZones);
        }
    }

    public record PortalDef(
            String id,
            String frameBlock,
            String destinationDimension,
            String returnDimension,
            String ignitionItem,
            int tintColor,
            boolean flat,
            String ambientSound
    ) {
        public PortalDef {
            id = ItemSpec.normalizeId(id);
            frameBlock = ItemSpec.normalizeId(frameBlock);
            destinationDimension = ItemSpec.normalizeId(destinationDimension);
            returnDimension = returnDimension == null || returnDimension.isBlank()
                    ? "minecraft:overworld"
                    : ItemSpec.normalizeId(returnDimension);
        }
    }

    // =========================================================================
    // Custom Entity Engine Definitions (`luacore.entities.register(...)`)
    // =========================================================================

    public record EntityAttributesDef(
            double maxHealth,
            double movementSpeed,
            double flyingSpeed,
            double attackDamage,
            double attackKnockback,
            double armor,
            double armorToughness,
            double knockbackResistance,
            double followRange,
            double stepHeight,
            double gravity
    ) {
        public static final EntityAttributesDef DEFAULT = new EntityAttributesDef(
                20.0, 0.25, 0.4, 4.0, 0.5, 0.0, 0.0, 0.0, 24.0, 0.6, 0.08
        );
    }

    public record AiGoalDef(
            String type,          // float, melee_attack, ranged_attack, panic, stroll, water_avoiding_stroll, random_fly, random_swim, look_at_player, random_look, tempt, breed, follow_owner, follow_parent, sit, avoid_entity, leap_at_target, open_door, restrict_sun, flee_sun, custom
            int priority,
            String id,            // callback key for `type = "custom"`
            double speed,
            double range,
            int intervalTicks,
            String targetEntity,
            String itemFilter,
            String projectileId
    ) {}

    public record AiTargetDef(
            String type,          // hurt_by, nearest_player, nearest_entity, owner_hurt_by, owner_hurt_target
            int priority,
            String targetEntity,
            boolean mustSee
    ) {}

    public record AbilityDef(
            String id,
            int cooldownTicks,
            int windupTicks,
            String anim,
            String windupAnim,
            double minRange,
            double maxRange,
            double phaseMinHpRatio, // 0.0 .. 1.0
            double phaseMaxHpRatio, // 0.0 .. 1.0
            int priority,
            String sound,
            String projectileId,
            double projectileSpeed
    ) {
        public AbilityDef {
            cooldownTicks = Math.max(10, cooldownTicks);
            windupTicks = Math.max(0, windupTicks);
            maxRange = maxRange <= 0 ? 16.0 : maxRange;
            phaseMaxHpRatio = phaseMaxHpRatio <= 0 ? 1.0 : phaseMaxHpRatio;
            projectileSpeed = projectileSpeed <= 0 ? 1.4 : projectileSpeed;
        }
    }

    public record BossBarDef(
            boolean enabled,
            String title,
            String color,   // pink, blue, red, green, yellow, purple, white
            String overlay, // progress, notched_6, notched_10, notched_12, notched_20
            boolean darkenScreen,
            boolean createFog
    ) {}

    public record SpawnEggDef(boolean enabled, int primaryColor, int secondaryColor) {}

    public record BiomeSpawnDef(List<String> biomes, int weight, int minCount, int maxCount, String category) {
        public BiomeSpawnDef {
            biomes = biomes == null ? List.of() : List.copyOf(biomes);
            weight = Math.max(1, weight);
            minCount = Math.max(1, minCount);
            maxCount = Math.max(minCount, maxCount);
            category = category == null || category.isBlank() ? "monster" : category.toLowerCase(Locale.ROOT);
        }
    }

    public record ProjectileDef(
            float damage,
            float gravity,
            float speed,
            int pierce,
            boolean homing,
            float homingStrength,
            int lifespanTicks,
            float fireSeconds,
            float explosionRadius,
            boolean explosionFire,
            boolean noClip,
            String itemModel,
            String trailParticle,
            String hitSound
    ) {
        public static final ProjectileDef DEFAULT = new ProjectileDef(
                6.0f, 0.03f, 1.5f, 0, false, 0.15f, 200, 0f, 0f, false, false, null, null, null
        );
    }

    public record VehicleDef(
            int seats,
            float speed,
            boolean canFly,
            boolean canSwim,
            float stepHeight,
            boolean controlledByRider,
            float riderYOffset
    ) {
        public static final VehicleDef DEFAULT = new VehicleDef(1, 0.35f, false, true, 1.0f, true, 0.5f);
    }

    public record TamableDef(
            List<String> tameItems,
            List<String> breedItems,
            List<String> healItems,
            float healAmount
    ) {
        public TamableDef {
            tameItems = tameItems == null ? List.of() : List.copyOf(tameItems);
            breedItems = breedItems == null ? List.of() : List.copyOf(breedItems);
            healItems = healItems == null ? List.of() : List.copyOf(healItems);
            healAmount = healAmount <= 0 ? 4.0f : healAmount;
        }
    }

    public record EntityTradeDef(String costA, String costB, String result, int maxUses, int xp) {}

    public record EntityLootDropDef(String itemSpec, float chance, int minCount, int maxCount) {}

    public record EntityDef(
            String id,
            RegistrationMode mode,
            String archetype, // monster, animal, passive, npc, merchant, tamable, flying, aquatic, boss, projectile, vehicle, display
            String displayName,
            float width,
            float height,
            float eyeHeight,
            float scale,
            float shadowRadius,
            boolean fireImmune,
            boolean pushable,
            boolean noGravity,
            boolean despawnable,
            boolean persistent,
            int xpReward,
            int clientTrackingRange,
            int updateInterval,
            EntityAttributesDef attributes,
            String model,
            String animations,
            String texture,
            String emissiveTexture,
            String modelBbmodelBase64,
            String ambientSound,
            String hurtSound,
            String deathSound,
            String stepSound,
            SpawnEggDef spawnEgg,
            List<BiomeSpawnDef> biomeSpawns,
            BossBarDef bossBar,
            boolean useAiPreset,
            List<AiGoalDef> goals,
            List<AiTargetDef> targets,
            List<AbilityDef> abilities,
            ProjectileDef projectile,
            VehicleDef vehicle,
            TamableDef tamable,
            List<EntityTradeDef> trades,
            List<EntityLootDropDef> loot
    ) {
        public EntityDef {
            id = ItemSpec.normalizeId(id);
            mode = mode == null ? RegistrationMode.AUTO : mode;
            archetype = archetype == null || archetype.isBlank() ? "monster" : archetype.trim().toLowerCase(Locale.ROOT);
            width = width <= 0 ? 0.8f : width;
            height = height <= 0 ? 1.8f : height;
            eyeHeight = eyeHeight <= 0 ? height * 0.85f : eyeHeight;
            scale = scale <= 0 ? 1.0f : scale;
            shadowRadius = shadowRadius < 0 ? Math.max(0.25f, width * 0.5f) : shadowRadius;
            clientTrackingRange = clientTrackingRange <= 0 ? 64 : clientTrackingRange;
            updateInterval = updateInterval <= 0 ? 3 : updateInterval;
            attributes = attributes == null ? EntityAttributesDef.DEFAULT : attributes;
            biomeSpawns = biomeSpawns == null ? List.of() : List.copyOf(biomeSpawns);
            goals = goals == null ? List.of() : List.copyOf(goals);
            targets = targets == null ? List.of() : List.copyOf(targets);
            abilities = abilities == null ? List.of() : List.copyOf(abilities);
            trades = trades == null ? List.of() : List.copyOf(trades);
            loot = loot == null ? List.of() : List.copyOf(loot);
        }

        public String carrierKey() {
            return switch (archetype) {
                case "animal", "tamable" -> "animal";
                case "projectile" -> "projectile";
                case "vehicle" -> "vehicle";
                case "display", "area_effect" -> "display";
                case "boss" -> "boss";
                case "flying" -> "flying";
                case "aquatic" -> "aquatic";
                case "npc", "merchant" -> "npc";
                case "passive" -> "passive";
                default -> "monster";
            };
        }
    }

    private ContentDefinition() {}
}
