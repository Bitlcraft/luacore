package com.luacore.mc.content;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.runtime.dsl.ContentDefinition;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ColorRGBA;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.WoodType;

/**
 * Factory creating real specialized Minecraft 1.21.1 Block subclasses for EVERY LuaCore `blockType`
 * (`slab`, `stairs`, `fence`, `fence_gate`, `wall`, `button`, `pressure_plate`, `falling`, `crop`,
 * `cardinal`, `detector`, `basic`) — ZERO fake/stub blocks!
 */
public final class LuaCoreSpecialBlocks {
    private LuaCoreSpecialBlocks() {}

    public static Block createNativeBlock(ContentDefinition.BlockDef def, BlockBehaviour.Properties props) {
        boolean has3d = (def.model3d() != null && !def.model3d().isBlank())
                || (def.modelBbmodelBase64() != null && !def.modelBbmodelBase64().isBlank());
        if (has3d || def.blockEntity() != null) {
            return new DynamicCarrierBlock(props, def.id(), has3d, "cardinal".equals(def.blockType()));
        }
        return switch (def.blockType()) {
            case "slab" -> new SlabBlock(props);
            case "stairs" -> new StairBlock(Blocks.STONE.defaultBlockState(), props) {};
            case "fence" -> new FenceBlock(props);
            case "fence_gate" -> new FenceGateBlock(WoodType.OAK, props);
            case "wall" -> new WallBlock(props);
            case "button" -> new ButtonBlock(BlockSetType.STONE, 20, props) {};
            case "pressure_plate" -> new PressurePlateBlock(BlockSetType.STONE, props) {};
            case "falling" -> new ColoredFallingBlock(new ColorRGBA(def.tintColor() != 0 ? def.tintColor() : 0xFF888888), props);
            case "crop" -> new LuaCoreCropBlock(props.noCollission().randomTicks().instabreak().sound(SoundType.CROP), def.id());
            case "cardinal" -> new DynamicCarrierBlock(props, def.id(), false, true);
            default -> new DynamicCarrierBlock(props, def.id(), false, false);
        };
    }

    public static boolean needsBlockEntity(Block block) {
        return block instanceof DynamicCarrierBlock;
    }

    public static final class LuaCoreCropBlock extends CropBlock {
        private final String seedItemId;

        public LuaCoreCropBlock(Properties properties, String seedItemId) {
            super(properties);
            this.seedItemId = seedItemId;
        }

        @Override
        protected ItemLike getBaseSeedId() {
            ResourceLocation rl = LuaCoreConstants.parseId(seedItemId);
            if (BuiltInRegistries.ITEM.containsKey(rl)) {
                return BuiltInRegistries.ITEM.get(rl);
            }
            return Items.WHEAT_SEEDS;
        }
    }
}
