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
            String spawnEntityId
    ) {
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
                    null, null, null, null, null, null, null);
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
            List<AttributeModDef> attributes
    ) {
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
            List<MenuBarDef> bars
    ) {
        public MenuDef {
            id = ItemSpec.normalizeId(id);
            width = width <= 0 ? 176 : width;
            height = height <= 0 ? 166 : height;
            slots = slots == null ? List.of() : List.copyOf(slots);
            buttons = buttons == null ? List.of() : List.copyOf(buttons);
            bars = bars == null ? List.of() : List.copyOf(bars);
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
