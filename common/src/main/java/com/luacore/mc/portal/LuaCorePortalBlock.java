package com.luacore.mc.portal;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.content.LuaCoreBlockEntity;
import com.luacore.mc.content.LuaCoreDataComponents;
import com.luacore.runtime.dsl.ContentDefinition;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Custom LuaCore Portal block backing ANY `luacore.portals.register(...)` portal
 * (works in BOTH native singleplayer and zero-restart / Server Plugin Mode!).
 */
public final class LuaCorePortalBlock extends BaseEntityBlock {
    public static final MapCodec<LuaCorePortalBlock> CODEC = simpleCodec(LuaCorePortalBlock::new);

    public LuaCorePortalBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    public static BlockBehaviour.Properties defaultProperties() {
        return BlockBehaviour.Properties.of()
                .noCollission()
                .strength(-1.0f)
                .sound(SoundType.GLASS)
                .lightLevel(st -> 11)
                .noLootTable()
                .noOcclusion();
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    @Override
    protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.block();
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (level.isClientSide() || entity.isPassenger() || entity.isVehicle()) return;
        if (level.getBlockEntity(pos) instanceof LuaCoreBlockEntity be) {
            String portalId = be.customData().getString("portal_id");
            if (portalId.isBlank()) portalId = be.logicalBlockId();
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            if (mod != null) {
                mod.contentManager().getPortalDef(portalId).ifPresent(def ->
                        PortalManager.teleportEntity(entity, def));
            }
        }
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        for (int i = 0; i < 2; i++) {
            double x = pos.getX() + random.nextDouble();
            double y = pos.getY() + random.nextDouble();
            double z = pos.getZ() + random.nextDouble();
            level.addParticle(ParticleTypes.PORTAL, x, y, z,
                    (random.nextDouble() - 0.5) * 0.5,
                    (random.nextDouble() - 0.5) * 0.5,
                    (random.nextDouble() - 0.5) * 0.5);
        }
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LuaCoreBlockEntity(pos, state);
    }
}
