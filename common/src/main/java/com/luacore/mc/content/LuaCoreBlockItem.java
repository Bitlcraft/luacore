package com.luacore.mc.content;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.TextBridge;
import com.luacore.runtime.dsl.ContentDefinition;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

import java.util.Optional;

/**
 * Custom BlockItem for LuaCore blocks so display names support Mini-tags (`<gold>...</gold>`)
 * and hot-reload without raw `block.ns.path` translation keys.
 */
public class LuaCoreBlockItem extends BlockItem {
    private final String logicalBlockId;

    public LuaCoreBlockItem(Block block, Properties properties, String logicalBlockId) {
        super(block, properties);
        this.logicalBlockId = logicalBlockId;
    }

    @Override
    public Component getName(ItemStack stack) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null) {
            Optional<ContentDefinition.BlockDef> def = mod.contentManager().getBlockDef(logicalBlockId);
            if (def.isPresent() && def.get().displayName() != null && !def.get().displayName().isBlank()) {
                return TextBridge.parseMiniString(def.get().displayName());
            }
        }
        return super.getName(stack);
    }
}
