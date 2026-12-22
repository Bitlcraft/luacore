package com.luacore.mc.content;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shared holders for LuaCore's pre-registered polymorphic Dynamic Carriers,
 * DataComponentType, BlockEntityType, MenuType, and main CreativeModeTab.
 * Populated during loader startup registration by `:neoforge` and `:fabric`.
 */
public final class LuaCoreDataComponents {
    public static DataComponentType<ResourceLocation> DYNAMIC_ID;
    public static BlockEntityType<LuaCoreBlockEntity> DYNAMIC_BLOCK_ENTITY;
    public static MenuType<DynamicContainerMenu> DYNAMIC_MENU;
    public static CreativeModeTab MAIN_TAB;

    // Pre-registered polymorphic item carriers keyed by logical itemType ("basic", "sword", "pickaxe", ...)
    public static final Map<String, Item> DYNAMIC_ITEM_CARRIERS = new ConcurrentHashMap<>();

    // Pre-registered polymorphic block carriers keyed by render/shape key ("solid", "cutout", "translucent", "no_collision", "cardinal")
    public static final Map<String, Block> DYNAMIC_BLOCK_CARRIERS = new ConcurrentHashMap<>();

    private LuaCoreDataComponents() {}

    public static DataComponentType<ResourceLocation> createDynamicIdComponentType() {
        return DataComponentType.<ResourceLocation>builder()
                .persistent(ResourceLocation.CODEC)
                .networkSynchronized(ResourceLocation.STREAM_CODEC)
                .build();
    }

    public static Item carrierItemFor(String itemType) {
        Item exact = DYNAMIC_ITEM_CARRIERS.get(itemType);
        return exact != null ? exact : DYNAMIC_ITEM_CARRIERS.get("basic");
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
}
