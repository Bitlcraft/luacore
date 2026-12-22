package com.luacore.mc.content;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.NbtBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.dsl.ContentDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.squiddev.cobalt.Constants;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaUserdata;
import org.squiddev.cobalt.ValueFactory;
import org.squiddev.cobalt.function.LibFunction;
import org.squiddev.cobalt.function.LuaFunction;

import org.jetbrains.annotations.Nullable;
import java.util.Optional;

/**
 * Universal BlockEntity powering BOTH:
 *  - Zero-Restart Dynamic Carrier blocks (stores `logicalBlockId` + custom state)
 *  - Native custom LuaCore blocks that enable ticks, inventory slots, FE energy, or fluid storage!
 *
 * Cleanly separates `on_server_tick` and `on_client_tick` so script authors never hit side-check bugs.
 */
public class LuaCoreBlockEntity extends BlockEntity {
    private String logicalBlockId = "luacore:dynamic_block";
    private CompoundTag customData = new CompoundTag();
    private SimpleContainer inventory = new SimpleContainer(27);
    private int energy = 0;
    private int energyCapacity = 0;
    private String fluidId = "minecraft:empty";
    private int fluidAmountMb = 0;
    private int fluidCapacityMb = 0;
    private long tickCounter = 0L;

    public LuaCoreBlockEntity(BlockPos pos, BlockState state) {
        super(LuaCoreDataComponents.DYNAMIC_BLOCK_ENTITY, pos, state);
        if (state.getBlock() instanceof DynamicCarrierBlock dcb && dcb.nativeLogicalId() != null) {
            this.logicalBlockId = dcb.nativeLogicalId();
            applyDefaultsFromDefinition();
        }
    }

    public String logicalBlockId() {
        return logicalBlockId;
    }

    public void setLogicalBlockId(String id) {
        this.logicalBlockId = id;
        applyDefaultsFromDefinition();
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    private void applyDefaultsFromDefinition() {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return;
        mod.contentManager().getBlockDef(logicalBlockId).ifPresent(def -> {
            if (def.blockEntity() != null) {
                this.energyCapacity = Math.max(0, def.blockEntity().energyCapacity());
                this.fluidCapacityMb = Math.max(0, def.blockEntity().fluidCapacityMb());
                int slots = Math.max(0, def.blockEntity().inventorySlots());
                if (slots > 0 && inventory.getContainerSize() != slots) {
                    this.inventory = new SimpleContainer(slots);
                }
            }
        });
    }

    public CompoundTag customData() { return customData; }
    public SimpleContainer inventory() { return inventory; }
    public int energy() { return energy; }
    public int energyCapacity() { return energyCapacity; }
    public int fluidAmountMb() { return fluidAmountMb; }
    public int fluidCapacityMb() { return fluidCapacityMb; }
    public String fluidId() { return fluidId; }

    public int receiveEnergy(int maxReceive, boolean simulate) {
        if (energyCapacity <= 0 || maxReceive <= 0) return 0;
        int accepted = Math.min(energyCapacity - energy, maxReceive);
        if (!simulate && accepted > 0) {
            energy += accepted;
            setChanged();
        }
        return accepted;
    }

    public int extractEnergy(int maxExtract, boolean simulate) {
        if (maxExtract <= 0) return 0;
        int extracted = Math.min(energy, maxExtract);
        if (!simulate && extracted > 0) {
            energy -= extracted;
            setChanged();
        }
        return extracted;
    }

    public static void tick(Level level, BlockPos pos, BlockState state, LuaCoreBlockEntity be) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return;

        Optional<ContentDefinition.BlockDef> defOpt = mod.contentManager().getBlockDef(be.logicalBlockId);
        int interval = defOpt.map(d -> d.blockEntity() != null ? Math.max(1, d.blockEntity().tickInterval()) : 1).orElse(1);
        be.tickCounter++;
        if (be.tickCounter % interval != 0) return;

        String hook = level.isClientSide() ? "on_client_tick" : "on_server_tick";
        Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(be.logicalBlockId, hook);
        if (cb.isPresent() && cb.get().callable() instanceof LuaFunction fn) {
            LuaTable ctx = new LuaTable();
            ctx.rawset("level", WorldBridge.wrapLevel(level));
            ctx.rawset("pos", WorldBridge.wrapPos(pos));
            ctx.rawset("block", WorldBridge.wrapBlock(level, pos));
            ctx.rawset("be", be.asLuaUserdata());
            ctx.rawset("tick", ValueFactory.valueOf((double) be.tickCounter));
            try {
                mod.runtime().invokeFunction(fn, ctx);
            } catch (Exception e) {
                mod.reportScriptError("BlockEntity " + be.logicalBlockId + " " + hook, e);
            }
        }
    }

    public LuaUserdata asLuaUserdata() {
        LuaTable mt = new LuaTable();
        mt.rawset("__index", LibFunction.create((s, self, keyVal) -> switch (keyVal.checkString()) {
            case "id" -> ValueFactory.valueOf(logicalBlockId);
            case "data" -> NbtBridge.wrapCompound(customData);
            case "energy" -> ValueFactory.valueOf(energy);
            case "energy_capacity" -> ValueFactory.valueOf(energyCapacity);
            case "fluid_id" -> ValueFactory.valueOf(fluidId);
            case "fluid_amount" -> ValueFactory.valueOf(fluidAmountMb);
            case "fluid_capacity" -> ValueFactory.valueOf(fluidCapacityMb);
            case "receive_energy" -> LibFunction.create((st, s2, amt) ->
                    ValueFactory.valueOf(receiveEnergy(amt.checkInteger(), false)));
            case "extract_energy" -> LibFunction.create((st, s2, amt) ->
                    ValueFactory.valueOf(extractEnergy(amt.checkInteger(), false)));
            case "set_fluid" -> LibFunction.create((st, s2, fId, amt) -> {
                this.fluidId = fId.checkString();
                this.fluidAmountMb = Math.max(0, Math.min(fluidCapacityMb > 0 ? fluidCapacityMb : amt.checkInteger(), amt.checkInteger()));
                setChanged();
                return Constants.NIL;
            });
            case "mark_dirty" -> LibFunction.create((st, s2) -> {
                setChanged();
                if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
                return Constants.NIL;
            });
            default -> Constants.NIL;
        }));
        return ValueFactory.userdataOf(this, mt);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("LuaCoreBlockId", logicalBlockId);
        tag.put("LuaCoreData", customData);
        tag.putInt("LuaCoreEnergy", energy);
        tag.putString("LuaCoreFluidId", fluidId);
        tag.putInt("LuaCoreFluidAmount", fluidAmountMb);
        tag.put("LuaCoreItems", inventory.createTag(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("LuaCoreBlockId")) {
            this.logicalBlockId = tag.getString("LuaCoreBlockId");
        }
        if (tag.contains("LuaCoreData")) {
            this.customData = tag.getCompound("LuaCoreData");
        }
        this.energy = tag.getInt("LuaCoreEnergy");
        if (tag.contains("LuaCoreFluidId")) {
            this.fluidId = tag.getString("LuaCoreFluidId");
        }
        this.fluidAmountMb = tag.getInt("LuaCoreFluidAmount");
        applyDefaultsFromDefinition();
        if (tag.contains("LuaCoreItems")) {
            inventory.fromTag(tag.getList("LuaCoreItems", 10), registries);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag, registries);
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
