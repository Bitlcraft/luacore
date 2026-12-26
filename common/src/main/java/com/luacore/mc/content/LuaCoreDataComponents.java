package com.luacore.mc.content;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.FlowingFluid;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shared holders for LuaCore's pre-registered polymorphic Dynamic Carriers (Items, Blocks, Entities),
 * DataComponentType, BlockEntityType, MenuType, Portal Block, Fluids, Custom Tabs, and Native Entity Types.
 * Populated during loader startup registration by `:neoforge` and `:fabric`.
 */
public final class LuaCoreDataComponents {
    public static DataComponentType<ResourceLocation> DYNAMIC_ID;
    public static BlockEntityType<LuaCoreBlockEntity> DYNAMIC_BLOCK_ENTITY;
    public static MenuType<DynamicContainerMenu> DYNAMIC_MENU;
    public static CreativeModeTab MAIN_TAB;
    public static Block PORTAL_BLOCK;

    // Pre-registered polymorphic item carriers keyed by logical itemType ("basic", "sword", ..., "spawn_egg")
    public static final Map<String, Item> DYNAMIC_ITEM_CARRIERS = new ConcurrentHashMap<>();

    // Pre-registered polymorphic block carriers keyed by render/shape key ("solid", "cutout", "translucent", "no_collision", "cardinal")
    public static final Map<String, Block> DYNAMIC_BLOCK_CARRIERS = new ConcurrentHashMap<>();

    // Pre-registered polymorphic entity carriers keyed by archetype group ("monster", "animal", "projectile", "vehicle", "display", "boss", "flying", "aquatic", "npc", "passive")
    public static final Map<String, EntityType<? extends Entity>> DYNAMIC_ENTITY_CARRIERS = new ConcurrentHashMap<>();

    // Natively registered custom LuaCore entities keyed by normalized ID
    public static final Map<String, EntityType<? extends Entity>> NATIVE_ENTITIES = new ConcurrentHashMap<>();

    // Natively registered custom LuaCore fluids (source, flowing, liquid block, bucket item) keyed by normalized ID
    public static final Map<String, FlowingFluid> FLUID_SOURCES = new ConcurrentHashMap<>();
    public static final Map<String, FlowingFluid> FLUID_FLOWING = new ConcurrentHashMap<>();
    public static final Map<String, LiquidBlock> FLUID_BLOCKS = new ConcurrentHashMap<>();
    public static final Map<String, Item> FLUID_BUCKETS = new ConcurrentHashMap<>();

    // Custom Creative Tabs keyed by normalized ID
    public static final Map<String, CreativeModeTab> CUSTOM_TABS = new ConcurrentHashMap<>();

    private LuaCoreDataComponents() {}

    public static DataComponentType<ResourceLocation> createDynamicIdComponentType() {
        return DataComponentType.<ResourceLocation>builder()
                .persistent(ResourceLocation.CODEC)
                .networkSynchronized(ResourceLocation.STREAM_CODEC)
                .build();
    }

    public static Item carrierItemFor(String itemType) {
        Item exact = DYNAMIC_ITEM_CARRIERS.get(itemType);
        if (exact != null) return exact;
        if ("paxel".equals(itemType)) {
            Item pick = DYNAMIC_ITEM_CARRIERS.get("pickaxe");
            if (pick != null) return pick;
        }
        return DYNAMIC_ITEM_CARRIERS.get("basic");
    }

    public static Block carrierBlockFor(String renderType, boolean noCollision, String blockType) {
        if (noCollision) {
            Block b = DYNAMIC_BLOCK_CARRIERS.get("no_collision");
            if (b != null) return b;
        }
        if ("cardinal".equals(blockType)) {
            Block b = DYNAMIC_BLOCK_CARRIERS.get("cardinal");
            if (b != null) return b;
        }
        Block byRender = DYNAMIC_BLOCK_CARRIERS.get(renderType);
        return byRender != null ? byRender : DYNAMIC_BLOCK_CARRIERS.get("solid");
    }

    public static EntityType<? extends Entity> carrierEntityFor(String archetypeKey) {
        if (archetypeKey == null) return DYNAMIC_ENTITY_CARRIERS.get("monster");
        EntityType<? extends Entity> exact = DYNAMIC_ENTITY_CARRIERS.get(archetypeKey);
        if (exact != null) return exact;
        return switch (archetypeKey) {
            case "animal", "tamable" -> DYNAMIC_ENTITY_CARRIERS.get("animal");
            case "projectile" -> DYNAMIC_ENTITY_CARRIERS.get("projectile");
            case "vehicle" -> DYNAMIC_ENTITY_CARRIERS.get("vehicle");
            case "display", "area_effect" -> DYNAMIC_ENTITY_CARRIERS.get("display");
            default -> DYNAMIC_ENTITY_CARRIERS.get("monster");
        };
    }
}
