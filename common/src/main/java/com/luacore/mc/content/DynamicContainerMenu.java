package com.luacore.mc.content;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.dsl.ContentDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.ValueFactory;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.Optional;

/**
 * 100% Zero-Restart Dynamic Container Menu!
 * Layout (slots, output slots, buttons, progress/energy/fluid bars) is read live from Lua's `MenuDef`.
 */
public class DynamicContainerMenu extends AbstractContainerMenu {
    private final String menuId;
    private final BlockPos blockPos;
    private final Container container;
    private final ContentDefinition.MenuDef definition;
    private final LuaCoreBlockEntity blockEntity;
    private final ContainerData syncedData;

    public DynamicContainerMenu(int containerId, Inventory playerInv, String menuId, BlockPos blockPos) {
        super(LuaCoreDataComponents.DYNAMIC_MENU, containerId);
        this.menuId = menuId;
        this.blockPos = blockPos;

        LuaCoreMod mod = LuaCoreMod.getOrNull();
        this.definition = mod != null
                ? mod.contentManager().getMenuDef(menuId).orElse(defaultDef(menuId))
                : defaultDef(menuId);

        LuaCoreBlockEntity foundBe = playerInv.player.level().getBlockEntity(blockPos) instanceof LuaCoreBlockEntity be ? be : null;
        this.blockEntity = foundBe;
        Container resolved = foundBe != null ? foundBe.inventory() : null;

        // Live server->client ContainerData sync: [0]=energy, [1]=energyCap, [2]=fluidAmt, [3]=fluidCap, [4]=progress
        if (foundBe != null && !playerInv.player.level().isClientSide()) {
            this.syncedData = new ContainerData() {
                @Override
                public int get(int index) {
                    return switch (index) {
                        case 0 -> foundBe.energy();
                        case 1 -> foundBe.energyCapacity();
                        case 2 -> foundBe.fluidAmountMb();
                        case 3 -> foundBe.fluidCapacityMb();
                        case 4 -> foundBe.customData().getInt("progress");
                        default -> 0;
                    };
                }
                @Override
                public void set(int index, int value) {}
                @Override
                public int getCount() { return 5; }
            };
        } else {
            this.syncedData = new SimpleContainerData(5);
        }
        this.addDataSlots(this.syncedData);
        int neededSlots = Math.max(1, definition.slots().size());
        this.container = resolved != null && resolved.getContainerSize() >= neededSlots
                ? resolved
                : new SimpleContainer(neededSlots);

        for (ContentDefinition.MenuSlotDef slotDef : definition.slots()) {
            boolean isOutput = "output".equalsIgnoreCase(slotDef.kind());
            this.addSlot(new Slot(container, slotDef.index(), slotDef.x(), slotDef.y()) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return !isOutput;
                }
            });
        }

        if (definition.includePlayerInventory()) {
            int baseX = definition.playerInvX() > 0 ? definition.playerInvX() : 8;
            int baseY = definition.playerInvY() > 0 ? definition.playerInvY() : 84;
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 9; col++) {
                    this.addSlot(new Slot(playerInv, col + row * 9 + 9, baseX + col * 18, baseY + row * 18));
                }
            }
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInv, col, baseX + col * 18, baseY + 58));
            }
        }
    }

    public String menuId() { return menuId; }
    public BlockPos blockPos() { return blockPos; }
    public ContentDefinition.MenuDef definition() { return definition; }
    public int syncedEnergy() { return syncedData.get(0); }
    public int syncedEnergyCapacity() { return syncedData.get(1); }
    public int syncedFluidAmount() { return syncedData.get(2); }
    public int syncedFluidCapacity() { return syncedData.get(3); }
    public int syncedProgress() { return syncedData.get(4); }

    @Override
    public boolean clickMenuButton(Player player, int buttonIndex) {
        if (buttonIndex < 0 || buttonIndex >= definition.buttons().size()) {
            return false;
        }
        ContentDefinition.MenuButtonDef btn = definition.buttons().get(buttonIndex);
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null) {
            Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(menuId, "on_button");
            if (cb.isPresent() && cb.get().callable() instanceof LuaFunction fn) {
                LuaTable ctx = new LuaTable();
                ctx.rawset("menu_id", ValueFactory.valueOf(menuId));
                ctx.rawset("button_id", ValueFactory.valueOf(btn.id()));
                ctx.rawset("player", WorldBridge.wrapPlayer(player));
                ctx.rawset("pos", WorldBridge.wrapPos(blockPos));
                if (blockEntity != null) {
                    ctx.rawset("be", blockEntity.asLuaUserdata());
                }
                try {
                    mod.runtime().invokeFunction(fn, ctx);
                    return true;
                } catch (Exception e) {
                    mod.reportScriptError("Menu " + menuId + " on_button", e);
                }
            }
        }
        return false;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        ItemStack copy = ItemStack.EMPTY;
        Slot slot = this.slots.get(index);
        if (slot.hasItem()) {
            ItemStack raw = slot.getItem();
            copy = raw.copy();
            int customCount = definition.slots().size();
            if (index < customCount) {
                if (!this.moveItemStackTo(raw, customCount, this.slots.size(), true)) {
                    return ItemStack.EMPTY;
                }
            } else if (!this.moveItemStackTo(raw, 0, customCount, false)) {
                return ItemStack.EMPTY;
            }
            if (raw.isEmpty()) {
                slot.setByPlayer(ItemStack.EMPTY);
            } else {
                slot.setChanged();
            }
        }
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }

    private static ContentDefinition.MenuDef defaultDef(String menuId) {
        return new ContentDefinition.MenuDef(menuId, menuId, 176, 166, "", true, 8, 84, java.util.List.of(), java.util.List.of(), java.util.List.of());
    }
}
