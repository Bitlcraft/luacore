package com.luacore.mc.content;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.NbtBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.model.AnimationController;
import com.luacore.runtime.vm.LuaUtf8;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.squiddev.cobalt.Constants;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaUserdata;
import org.squiddev.cobalt.ValueFactory;
import org.squiddev.cobalt.function.LibFunction;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;

/**
 * Universal BlockEntity powering BOTH Zero-Restart Dynamic Carrier blocks AND Native custom LuaCore machines!
 * Supports:
 *  - WorldlyContainer (hopper / pipe compatible across NeoForge & Fabric!)
 *  - FE Energy Storage (exposed via NeoForge Capabilities & Lua API)
 *  - Fluid Tank Storage (exposed via NeoForge Capabilities & Lua API)
 *  - Persistent custom NBT `data` with `default_data` initialization
 *  - Synced 3D Blockbench animations (`be:play_animation(...)` / `be:stop_animation()`)
 */
public class LuaCoreBlockEntity extends BlockEntity implements WorldlyContainer {
    private String logicalBlockId = "luacore:dynamic_block";
    private CompoundTag customData = new CompoundTag();
    private SimpleContainer inventory = new SimpleContainer(27);
    private int energy = 0;
    private int energyCapacity = 0;
    private int energyMaxReceive = 1000;
    private int energyMaxExtract = 1000;
    private String fluidId = "minecraft:empty";
    private int fluidAmountMb = 0;
    private int fluidCapacityMb = 0;
    private String syncedAnimName = "";
    private float syncedAnimSpeed = 1.0f;
    private long tickCounter = 0L;
    private long rateWindowStartTick = 0L;
    private int rateWindowStartEnergy = 0;
    private int measuredEnergyRatePerTick = 0;
    private boolean defaultsApplied = false;

    private final AnimationController clientAnimController = new AnimationController();
    private long lastClientFrameNanos = System.nanoTime();

    public LuaCoreBlockEntity(BlockPos pos, BlockState state) {
        super(LuaCoreDataComponents.DYNAMIC_BLOCK_ENTITY, pos, state);
        if (state.getBlock() instanceof DynamicCarrierBlock dcb && dcb.nativeLogicalId() != null) {
            this.logicalBlockId = dcb.nativeLogicalId();
            applyDefaultsFromDefinition();
        }
    }

    public String logicalBlockId() { return logicalBlockId; }

    public void setLogicalBlockId(String id) {
        this.logicalBlockId = id;
        this.defaultsApplied = false;
        applyDefaultsFromDefinition();
        syncToClients();
    }

    private void applyDefaultsFromDefinition() {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return;
        mod.contentManager().getBlockDef(logicalBlockId).ifPresent(def -> {
            if (def.blockEntity() != null) {
                ContentDefinition.BlockEntityDef bed = def.blockEntity();
                this.energyCapacity = Math.max(0, bed.energyCapacity());
                this.energyMaxReceive = Math.max(0, bed.energyMaxReceive());
                this.energyMaxExtract = Math.max(0, bed.energyMaxExtract());
                this.fluidCapacityMb = Math.max(0, bed.fluidCapacityMb());
                int slots = Math.max(0, bed.inventorySlots());
                if (slots > 0 && inventory.getContainerSize() != slots) {
                    this.inventory = new SimpleContainer(slots);
                }
                if (!defaultsApplied && !bed.defaultData().isEmpty()) {
                    for (Map.Entry<String, Object> e : bed.defaultData().entrySet()) {
                        if (!customData.contains(e.getKey())) {
                            Object v = e.getValue();
                            if (v instanceof Number n) customData.putDouble(e.getKey(), n.doubleValue());
                            else if (v instanceof Boolean b) customData.putBoolean(e.getKey(), b);
                            else if (v != null) customData.putString(e.getKey(), String.valueOf(v));
                        }
                    }
                }
                defaultsApplied = true;
            }
        });
    }

    public void syncToClients() {
        setChanged();
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public CompoundTag customData() { return customData; }
    public SimpleContainer inventory() { return inventory; }
    public int energy() { return energy; }
    public int energyCapacity() { return energyCapacity; }
    public int energyMaxReceive() { return energyMaxReceive; }
    public int energyMaxExtract() { return energyMaxExtract; }
    public int fluidAmountMb() { return fluidAmountMb; }
    public int fluidCapacityMb() { return fluidCapacityMb; }
    public String fluidId() { return fluidId; }
    public String syncedAnimationName() { return syncedAnimName; }
    public float syncedAnimationSpeed() { return syncedAnimSpeed; }
    public AnimationController clientAnimationController() { return clientAnimController; }

    public float pollClientDeltaSeconds() {
        long now = System.nanoTime();
        float dt = Math.min(0.1f, Math.max(0f, (now - lastClientFrameNanos) / 1_000_000_000f));
        lastClientFrameNanos = now;
        return dt;
    }

    public int receiveEnergy(int maxReceive, boolean simulate) {
        if (energyCapacity <= 0 || maxReceive <= 0 || energyMaxReceive <= 0) return 0;
        int capped = Math.min(maxReceive, energyMaxReceive);
        int accepted = Math.min(energyCapacity - energy, capped);
        if (!simulate && accepted > 0) {
            energy += accepted;
            setChanged();
        }
        return accepted;
    }

    /**
     * Adds internally generated energy directly into the buffer (bypassing external cable `energyMaxReceive`,
     * so generators with `energy_max_receive = 0` can generate at full speed!).
     */
    public int addInternalEnergy(int amount) {
        if (energyCapacity <= 0 || amount <= 0) return 0;
        int accepted = Math.min(energyCapacity - energy, amount);
        if (accepted > 0) {
            energy += accepted;
            setChanged();
        }
        return accepted;
    }

    public int setEnergyDirect(int value) {
        int clamped = energyCapacity > 0 ? Math.max(0, Math.min(energyCapacity, value)) : Math.max(0, value);
        if (this.energy != clamped) {
            this.energy = clamped;
            setChanged();
        }
        return clamped;
    }

    public int displayedEnergyRatePerTick() {
        if (customData.contains("fe_rate")) {
            return (int) Math.round(customData.getDouble("fe_rate"));
        }
        if (customData.contains("energy_rate")) {
            return (int) Math.round(customData.getDouble("energy_rate"));
        }
        return measuredEnergyRatePerTick;
    }

    public int extractEnergy(int maxExtract, boolean simulate) {
        if (maxExtract <= 0 || energyMaxExtract <= 0) return 0;
        int capped = Math.min(maxExtract, energyMaxExtract);
        int extracted = Math.min(energy, capped);
        if (!simulate && extracted > 0) {
            energy -= extracted;
            setChanged();
        }
        return extracted;
    }

    public int fillFluid(String incomingFluidId, int amountMb, boolean simulate) {
        if (fluidCapacityMb <= 0 || amountMb <= 0 || incomingFluidId == null || incomingFluidId.isBlank()) return 0;
        if (fluidAmountMb > 0 && !fluidId.equals(incomingFluidId) && !"minecraft:empty".equals(fluidId)) {
            return 0;
        }
        int accepted = Math.min(fluidCapacityMb - fluidAmountMb, amountMb);
        if (!simulate && accepted > 0) {
            fluidId = incomingFluidId;
            fluidAmountMb += accepted;
            setChanged();
        }
        return accepted;
    }

    public int drainFluid(int maxDrainMb, boolean simulate) {
        if (fluidAmountMb <= 0 || maxDrainMb <= 0) return 0;
        int drained = Math.min(fluidAmountMb, maxDrainMb);
        if (!simulate && drained > 0) {
            fluidAmountMb -= drained;
            if (fluidAmountMb <= 0) {
                fluidAmountMb = 0;
                fluidId = "minecraft:empty";
            }
            setChanged();
        }
        return drained;
    }

    // --- WorldlyContainer implementation for hoppers & item pipes across loaders ---
    @Override
    public int[] getSlotsForFace(Direction side) {
        return IntStream.range(0, inventory.getContainerSize()).toArray();
    }

    @Override
    public boolean canPlaceItemThroughFace(int index, ItemStack stack, @Nullable Direction direction) {
        return index >= 0 && index < inventory.getContainerSize();
    }

    @Override
    public boolean canTakeItemThroughFace(int index, ItemStack stack, Direction direction) {
        return index >= 0 && index < inventory.getContainerSize();
    }

    @Override public int getContainerSize() { return inventory.getContainerSize(); }
    @Override public boolean isEmpty() { return inventory.isEmpty(); }
    @Override public ItemStack getItem(int slot) { return inventory.getItem(slot); }
    @Override public ItemStack removeItem(int slot, int amount) { ItemStack s = inventory.removeItem(slot, amount); setChanged(); return s; }
    @Override public ItemStack removeItemNoUpdate(int slot) { return inventory.removeItemNoUpdate(slot); }
    @Override public void setItem(int slot, ItemStack stack) { inventory.setItem(slot, stack); setChanged(); }
    @Override public boolean stillValid(Player player) { return inventory.stillValid(player); }
    @Override public void clearContent() { inventory.clearContent(); setChanged(); }

    public static void tick(Level level, BlockPos pos, BlockState state, LuaCoreBlockEntity be) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return;

        Optional<ContentDefinition.BlockDef> defOpt = mod.contentManager().getBlockDef(be.logicalBlockId);
        int interval = defOpt.map(d -> d.blockEntity() != null ? Math.max(1, d.blockEntity().tickInterval()) : 1).orElse(1);
        be.tickCounter++;
        if (!level.isClientSide() && be.energyCapacity > 0) {
            if (be.rateWindowStartTick == 0L) {
                be.rateWindowStartTick = be.tickCounter;
                be.rateWindowStartEnergy = be.energy;
            } else if (be.tickCounter - be.rateWindowStartTick >= 10L) {
                long dtTicks = be.tickCounter - be.rateWindowStartTick;
                be.measuredEnergyRatePerTick = Math.round((float) (be.energy - be.rateWindowStartEnergy) / (float) dtTicks);
                be.rateWindowStartTick = be.tickCounter;
                be.rateWindowStartEnergy = be.energy;
            }
        }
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
        mt.rawset("__index", LibFunction.create((s, self, keyVal) -> switch (LuaUtf8.checkString(keyVal)) {
            case "id" -> LuaUtf8.toLua(logicalBlockId);
            case "data" -> NbtBridge.wrapCompound(customData, this::setChanged);
            case "energy" -> ValueFactory.valueOf(energy);
            case "energy_capacity" -> ValueFactory.valueOf(energyCapacity);
            case "fluid_id" -> LuaUtf8.toLua(fluidId);
            case "fluid_amount" -> ValueFactory.valueOf(fluidAmountMb);
            case "fluid_capacity" -> ValueFactory.valueOf(fluidCapacityMb);
            case "slots" -> ValueFactory.valueOf(inventory.getContainerSize());
            case "receive_energy" -> LibFunction.create((st, s2, amt) ->
                    ValueFactory.valueOf(receiveEnergy(amt.checkInteger(), false)));
            case "generate_energy", "add_energy" -> LibFunction.create((st, s2, amt) ->
                    ValueFactory.valueOf(addInternalEnergy(amt.checkInteger())));
            case "set_energy" -> LibFunction.create((st, s2, amt) ->
                    ValueFactory.valueOf(setEnergyDirect(amt.checkInteger())));
            case "extract_energy" -> LibFunction.create((st, s2, amt) ->
                    ValueFactory.valueOf(extractEnergy(amt.checkInteger(), false)));
            case "push_energy" -> LibFunction.createV((st, args) -> {
                int maxPerSide = args.count() >= 2 ? Math.max(1, args.arg(2).optInteger(energyMaxExtract)) : energyMaxExtract;
                int totalSent = 0;
                if (level != null && !level.isClientSide() && energy > 0) {
                    for (Direction dir : Direction.values()) {
                        if (energy <= 0) break;
                        BlockPos nPos = worldPosition.relative(dir);
                        BlockEntity nBe = level.getBlockEntity(nPos);
                        if (nBe instanceof LuaCoreBlockEntity target && target.energyCapacity() > 0) {
                            int canSend = Math.min(energy, maxPerSide);
                            int accepted = target.receiveEnergy(canSend, false);
                            if (accepted > 0) {
                                energy -= accepted;
                                totalSent += accepted;
                                setChanged();
                            }
                        }
                    }
                }
                return ValueFactory.valueOf(totalSent);
            });
            case "fill_fluid" -> LibFunction.create((st, s2, fId, amt) ->
                    ValueFactory.valueOf(fillFluid(LuaUtf8.checkString(fId), amt.checkInteger(), false)));
            case "drain_fluid" -> LibFunction.create((st, s2, amt) ->
                    ValueFactory.valueOf(drainFluid(amt.checkInteger(), false)));
            case "set_fluid" -> LibFunction.create((st, s2, fId, amt) -> {
                this.fluidId = LuaUtf8.checkString(fId);
                this.fluidAmountMb = Math.max(0, Math.min(fluidCapacityMb > 0 ? fluidCapacityMb : amt.checkInteger(), amt.checkInteger()));
                setChanged();
                return Constants.NIL;
            });
            case "get_item" -> LibFunction.create((st, s2, slotVal) -> {
                int idx = slotVal.checkInteger();
                if (idx < 0 || idx >= inventory.getContainerSize()) return Constants.NIL;
                return ItemBridge.wrapItemStack(inventory.getItem(idx));
            });
            case "set_item" -> LibFunction.create((st, s2, slotVal, itemVal) -> {
                int idx = slotVal.checkInteger();
                if (idx >= 0 && idx < inventory.getContainerSize()) {
                    inventory.setItem(idx, ItemBridge.toItemStack(itemVal));
                    setChanged();
                }
                return Constants.NIL;
            });
            case "insert_item" -> LibFunction.create((st, s2, itemVal) -> {
                ItemStack rem = inventory.addItem(ItemBridge.toItemStack(itemVal));
                setChanged();
                return ItemBridge.wrapItemStack(rem);
            });
            case "extract_item" -> LibFunction.createV((st, args) -> {
                int idx = args.arg(2).checkInteger();
                int count = args.arg(3).optInteger(1);
                if (idx < 0 || idx >= inventory.getContainerSize()) return Constants.NIL;
                ItemStack taken = inventory.removeItem(idx, count);
                setChanged();
                return ItemBridge.wrapItemStack(taken);
            });
            case "play_animation" -> LibFunction.createV((st, args) -> {
                this.syncedAnimName = LuaUtf8.checkString(args.arg(2));
                if (args.count() >= 3 && args.arg(3) instanceof LuaTable opts) {
                    this.syncedAnimSpeed = com.luacore.runtime.vm.LuaValueCodec.optFloat(opts, "speed", 1.0f);
                } else {
                    this.syncedAnimSpeed = (float) args.arg(3).optDouble(1.0);
                }
                syncToClients();
                return Constants.TRUE;
            });
            case "stop_animation" -> LibFunction.create((st, s2) -> {
                this.syncedAnimName = "";
                syncToClients();
                return Constants.NIL;
            });
            case "mark_dirty" -> LibFunction.create((st, s2) -> {
                syncToClients();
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
        tag.putString("LuaCoreAnim", syncedAnimName);
        tag.putFloat("LuaCoreAnimSpeed", syncedAnimSpeed);
        tag.put("LuaCoreItems", inventory.createTag(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("LuaCoreBlockId")) this.logicalBlockId = tag.getString("LuaCoreBlockId");
        if (tag.contains("LuaCoreData")) this.customData = tag.getCompound("LuaCoreData");
        this.energy = tag.getInt("LuaCoreEnergy");
        if (tag.contains("LuaCoreFluidId")) this.fluidId = tag.getString("LuaCoreFluidId");
        this.fluidAmountMb = tag.getInt("LuaCoreFluidAmount");
        if (tag.contains("LuaCoreAnim")) this.syncedAnimName = tag.getString("LuaCoreAnim");
        if (tag.contains("LuaCoreAnimSpeed")) this.syncedAnimSpeed = tag.getFloat("LuaCoreAnimSpeed");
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
