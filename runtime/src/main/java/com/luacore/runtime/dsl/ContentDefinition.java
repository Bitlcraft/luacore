package com.luacore.runtime.dsl;

import java.util.*;

/**
 * Pure-JVM content definition records parsed from Lua `content/*.lua` scripts.
 *
 * The exact same definition powers:
 *  - Native Minecraft registration at game boot (mode = "auto" or "native")
 *  - Zero-restart Dynamic Carrier activation during live `/luacore reload` (mode = "auto" or "dynamic")
 *  - Hot-reloading of callbacks, models, textures, tooltips, and recipes!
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
    ) {}

    public record MobEffectChance(String effectId, int durationTicks, int amplifier, float probability) {}

    public record AttributeModDef(String attributeId, String modifierId, double amount, String operation) {}

    public record ItemDef(
            String id,
            RegistrationMode mode,
            String itemType, // basic, sword, pickaxe, axe, shovel, hoe, shears, helmet, chestplate, leggings, boots, bow, music_disc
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
            List<AttributeModDef> attributes
    ) {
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
    ) {}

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
            BlockEntityDef blockEntity
    ) {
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

    private ContentDefinition() {}
}
