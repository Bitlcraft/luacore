package com.luacore.mc.content;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.dsl.IngredientSpec;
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

import java.util.List;
import java.util.Optional;

/**
 * 100% Zero-Restart Dynamic Container Menu!
 * Layout (slots with Ingredient filters, output slots, buttons, arbitrary custom data_key bars,
 * custom background textures) is read live from Lua's `MenuDef`.
 */
public class DynamicContainerMenu extends AbstractContainerMenu {
    private final String menuId;
    private final BlockPos blockPos;
    private final Container container;
    private final ContentDefinition.MenuDef definition;
    private final LuaCoreBlockEntity blockEntity;
    private final ContainerData syncedData;
    private final Player opener;

    public DynamicContainerMenu(int containerId, Inventory playerInv, String menuId, BlockPos blockPos) {
        super(LuaCoreDataComponents.DYNAMIC_MENU, containerId);
        this.menuId = menuId;
        this.blockPos = blockPos;
        this.opener = playerInv.player;

        LuaCoreMod mod = LuaCoreMod.getOrNull();
        this.definition = mod != null
                ? mod.contentManager().getMenuDef(menuId).orElse(defaultDef(menuId))
                : defaultDef(menuId);

        LuaCoreBlockEntity foundBe = playerInv.player.level().getBlockEntity(blockPos) instanceof LuaCoreBlockEntity be ? be : null;
        this.blockEntity = foundBe;
        Container resolved = foundBe != null ? foundBe.inventory() : null;

        // Live server->client 32-bit ContainerData sync (each int split across 2 signed 16-bit vanilla DataSlots
        // so capacities like 5,000,000 FE NEVER overflow Minecraft's 16-bit short packet limit!):
        //   slot 0..1 = energy, 2..3 = energyCap, 4..5 = fluidAmt, 6..7 = fluidCap, 8..9 = energyRate (FE/t),
        //   slot (10 + 2*i)..(11 + 2*i) = custom bar i's `data_key`!
        List<ContentDefinition.MenuBarDef> bars = definition.bars();
        int intFields = 5 + Math.max(1, bars.size());
        int dataCount = intFields * 2;
        if (foundBe != null && !playerInv.player.level().isClientSide()) {
            this.syncedData = new ContainerData() {
                private int fullValue(int fieldIdx) {
                    return switch (fieldIdx) {
                        case 0 -> foundBe.energy();
                        case 1 -> foundBe.energyCapacity();
                        case 2 -> foundBe.fluidAmountMb();
                        case 3 -> foundBe.fluidCapacityMb();
                        case 4 -> foundBe.displayedEnergyRatePerTick();
                        default -> {
                            int barIdx = fieldIdx - 5;
                            String key = (barIdx >= 0 && barIdx < bars.size() && bars.get(barIdx).dataKey() != null
                                    && !bars.get(barIdx).dataKey().isBlank())
                                    ? bars.get(barIdx).dataKey()
                                    : "progress";
                            yield (int) Math.round(foundBe.customData().contains(key)
                                    ? foundBe.customData().getDouble(key)
                                    : foundBe.customData().getInt(key));
                        }
                    };
                }
                @Override
                public int get(int index) {
                    int val = fullValue(index / 2);
                    return (index % 2 == 0) ? (val & 0xFFFF) : ((val >>> 16) & 0xFFFF);
                }
                @Override public void set(int index, int value) {}
                @Override public int getCount() { return dataCount; }
            };
        } else {
            this.syncedData = new SimpleContainerData(dataCount);
        }
        this.addDataSlots(this.syncedData);

        int neededSlots = Math.max(1, definition.slots().size());
        this.container = resolved != null && resolved.getContainerSize() >= neededSlots
                ? resolved
                : new SimpleContainer(neededSlots);

        for (ContentDefinition.MenuSlotDef slotDef : definition.slots()) {
            boolean isOutput = "output".equalsIgnoreCase(slotDef.kind());
            String filter = slotDef.filterIngredient();
            int slotIdx = slotDef.index();
            this.addSlot(new Slot(container, slotIdx, slotDef.x(), slotDef.y()) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    if (isOutput) return false;
                    if (filter == null || filter.isBlank() || "*".equals(filter)) return true;
                    return ItemBridge.matchesIngredient(IngredientSpec.parse(filter), stack);
                }

                @Override
                public void setChanged() {
                    super.setChanged();
                    fireSlotChanged(slotIdx, getItem());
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

        if (!playerInv.player.level().isClientSide()) {
            fireLifecycle("on_open", playerInv.player);
        }
    }

    public String menuId() { return menuId; }
    public BlockPos blockPos() { return blockPos; }
    public ContentDefinition.MenuDef definition() { return definition; }

    private int readSyncedInt(int fieldIdx) {
        int loIdx = fieldIdx * 2;
        if (loIdx + 1 >= syncedData.getCount()) return 0;
        int lo = syncedData.get(loIdx) & 0xFFFF;
        int hi = syncedData.get(loIdx + 1) & 0xFFFF;
        return lo | (hi << 16);
    }

    public int syncedEnergy() { return readSyncedInt(0); }
    public int syncedEnergyCapacity() { return readSyncedInt(1); }
    public int syncedFluidAmount() { return readSyncedInt(2); }
    public int syncedFluidCapacity() { return readSyncedInt(3); }
    public int syncedEnergyRate() { return readSyncedInt(4); }
    public int syncedProgress() { return readSyncedInt(5); }
    public int syncedBarValue(int barIndex) {
        return readSyncedInt(5 + barIndex);
    }

    private void fireSlotChanged(int slotIndex, ItemStack stack) {
        if (opener.level().isClientSide()) return;
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return;
        Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(menuId, "on_slot_changed");
        if (cb.isEmpty() || !(cb.get().callable() instanceof LuaFunction fn)) return;
        LuaTable ctx = new LuaTable();
        ctx.rawset("menu_id", ValueFactory.valueOf(menuId));
        ctx.rawset("slot", ValueFactory.valueOf(slotIndex));
        ctx.rawset("item", ItemBridge.wrapItemStack(stack));
        ctx.rawset("player", WorldBridge.wrapPlayer(opener));
        ctx.rawset("pos", WorldBridge.wrapPos(blockPos));
        if (blockEntity != null) ctx.rawset("be", blockEntity.asLuaUserdata());
        try {
            mod.runtime().invokeFunction(fn, ctx);
        } catch (Exception e) {
            mod.reportScriptError("Menu " + menuId + " on_slot_changed", e);
        }
    }

    private void fireLifecycle(String hook, Player player) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return;
        Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(menuId, hook);
        if (cb.isEmpty() || !(cb.get().callable() instanceof LuaFunction fn)) return;
        LuaTable ctx = new LuaTable();
        ctx.rawset("menu_id", ValueFactory.valueOf(menuId));
        ctx.rawset("player", WorldBridge.wrapPlayer(player));
        ctx.rawset("pos", WorldBridge.wrapPos(blockPos));
        if (blockEntity != null) ctx.rawset("be", blockEntity.asLuaUserdata());
        try {
            mod.runtime().invokeFunction(fn, ctx);
        } catch (Exception e) {
            mod.reportScriptError("Menu " + menuId + " " + hook, e);
        }
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!player.level().isClientSide()) {
            fireLifecycle("on_close", player);
        }
    }

    @Override
    public boolean clickMenuButton(Player player, int buttonIndex) {
        int btnCount = definition.buttons().size();
        int zoneCount = definition.clickZones().size();
        if (buttonIndex < 0 || buttonIndex >= btnCount + zoneCount) {
            return false;
        }
        String targetId;
        boolean isZone = false;
        if (buttonIndex < btnCount) {
            targetId = definition.buttons().get(buttonIndex).id();
        } else {
            targetId = definition.clickZones().get(buttonIndex - btnCount).id();
            isZone = true;
        }
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null) {
            Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(menuId, "on_button");
            if (cb.isPresent() && cb.get().callable() instanceof LuaFunction fn) {
                LuaTable ctx = new LuaTable();
                ctx.rawset("menu_id", com.luacore.runtime.vm.LuaUtf8.toLua(menuId));
                ctx.rawset("button_id", com.luacore.runtime.vm.LuaUtf8.toLua(targetId));
                ctx.rawset("is_zone", ValueFactory.valueOf(isZone));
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
        return new ContentDefinition.MenuDef(menuId, menuId, 176, 166, "", true, 8, 84, List.of(), List.of(), List.of());
    }
}
