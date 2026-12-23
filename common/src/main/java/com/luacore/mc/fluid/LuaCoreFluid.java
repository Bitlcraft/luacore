package com.luacore.mc.fluid;

import com.luacore.runtime.dsl.ContentDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;

import java.util.function.Supplier;

/**
 * Full cross-loader Minecraft 1.21.1 {@link FlowingFluid} (Source + Flowing) backing `luacore.fluids.register(...)`.
 * Real in-world fluid physics, buckets, liquid blocks, light emission, viscosity, slope distance, and custom tint!
 */
public abstract class LuaCoreFluid extends FlowingFluid {
    protected final ContentDefinition.FluidDef def;
    protected final Supplier<FlowingFluid> sourceSupplier;
    protected final Supplier<FlowingFluid> flowingSupplier;
    protected final Supplier<LiquidBlock> blockSupplier;
    protected final Supplier<Item> bucketSupplier;

    protected LuaCoreFluid(
            ContentDefinition.FluidDef def,
            Supplier<FlowingFluid> sourceSupplier,
            Supplier<FlowingFluid> flowingSupplier,
            Supplier<LiquidBlock> blockSupplier,
            Supplier<Item> bucketSupplier
    ) {
        this.def = def;
        this.sourceSupplier = sourceSupplier;
        this.flowingSupplier = flowingSupplier;
        this.blockSupplier = blockSupplier;
        this.bucketSupplier = bucketSupplier;
    }

    public ContentDefinition.FluidDef definition() { return def; }

    @Override
    public Fluid getFlowing() { return flowingSupplier.get(); }

    @Override
    public Fluid getSource() { return sourceSupplier.get(); }

    @Override
    public Item getBucket() {
        Item b = bucketSupplier != null ? bucketSupplier.get() : null;
        return b != null ? b : Items.AIR;
    }

    @Override
    protected boolean canConvertToSource(Level level) {
        return def.canConvertToSource();
    }

    @Override
    protected void beforeDestroyingBlock(LevelAccessor level, BlockPos pos, BlockState state) {
        BlockEntity be = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
        Block.dropResources(state, level, pos, be);
    }

    @Override
    protected int getSlopeFindDistance(LevelReader level) {
        return Math.max(1, Math.min(8, def.slopeFindDistance()));
    }

    @Override
    protected int getDropOff(LevelReader level) {
        return Math.max(1, Math.min(4, def.levelDecreasePerBlock()));
    }

    @Override
    protected boolean canBeReplacedWith(FluidState state, BlockGetter level, BlockPos pos, Fluid fluid, Direction direction) {
        return direction == Direction.DOWN && !isSame(fluid);
    }

    @Override
    public int getTickDelay(LevelReader level) {
        return Math.max(1, def.tickRate());
    }

    @Override
    protected float getExplosionResistance() {
        return 100.0f;
    }

    @Override
    protected BlockState createLegacyBlock(FluidState state) {
        LiquidBlock lb = blockSupplier != null ? blockSupplier.get() : null;
        if (lb == null) return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        return lb.defaultBlockState().setValue(LiquidBlock.LEVEL, getLegacyLevel(state));
    }

    @Override
    public boolean isSame(Fluid fluid) {
        return fluid == getSource() || fluid == getFlowing();
    }

    public static class Source extends LuaCoreFluid {
        public Source(ContentDefinition.FluidDef def,
                      Supplier<FlowingFluid> src, Supplier<FlowingFluid> flow,
                      Supplier<LiquidBlock> blk, Supplier<Item> bucket) {
            super(def, src, flow, blk, bucket);
        }

        @Override
        public int getAmount(FluidState state) { return 8; }

        @Override
        public boolean isSource(FluidState state) { return true; }
    }

    public static class Flowing extends LuaCoreFluid {
        public Flowing(ContentDefinition.FluidDef def,
                       Supplier<FlowingFluid> src, Supplier<FlowingFluid> flow,
                       Supplier<LiquidBlock> blk, Supplier<Item> bucket) {
            super(def, src, flow, blk, bucket);
        }

        @Override
        protected void createFluidStateDefinition(StateDefinition.Builder<Fluid, FluidState> builder) {
            super.createFluidStateDefinition(builder);
            builder.add(LEVEL);
        }

        @Override
        public int getAmount(FluidState state) { return state.getValue(LEVEL); }

        @Override
        public boolean isSource(FluidState state) { return false; }
    }
}
