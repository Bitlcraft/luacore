package com.luacore.mc.content;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.mc.platform.PlatformServices;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.dsl.ContentDefinition;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.ValueFactory;
import org.squiddev.cobalt.function.LuaFunction;

import org.jetbrains.annotations.Nullable;
import java.util.Optional;

/**
 * Dual-purpose Block powering BOTH zero-restart Dynamic Carrier blocks AND native LuaCore blocks
 * with BlockEntities, custom VoxelShapes, dynamic callbacks, and automatic menu opening!
 */
public class DynamicCarrierBlock extends BaseEntityBlock {
    public static final MapCodec<DynamicCarrierBlock> CODEC = simpleCodec(p -> new DynamicCarrierBlock(p, null));
    private final String nativeLogicalId;

    public DynamicCarrierBlock(Properties properties, @Nullable String nativeLogicalId) {
        super(properties);
        this.nativeLogicalId = nativeLogicalId;
    }

    @Nullable
    public String nativeLogicalId() {
        return nativeLogicalId;
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return nativeLogicalId != null ? RenderShape.MODEL : RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    protected java.util.List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        if (nativeLogicalId == null) {
            BlockEntity be = params.getOptionalParameter(LootContextParams.BLOCK_ENTITY);
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            if (be instanceof LuaCoreBlockEntity lbe && mod != null) {
                var defOpt = mod.contentManager().getBlockDef(lbe.logicalBlockId());
                if (defOpt.isPresent() && !defOpt.get().noDrops() && !defOpt.get().noItem()) {
                    ItemStack drop = mod.contentManager().createDynamicItemStack(lbe.logicalBlockId(), 1);
                    if (!drop.isEmpty()) return java.util.List.of(drop);
                }
                return java.util.List.of();
            }
        }
        return super.getDrops(state, params);
    }

    public String resolveLogicalId(BlockGetter level, BlockPos pos) {
        if (nativeLogicalId != null) {
            return nativeLogicalId;
        }
        if (level.getBlockEntity(pos) instanceof LuaCoreBlockEntity be) {
            return be.logicalBlockId();
        }
        return "luacore:dynamic_block";
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null) {
            Optional<ContentDefinition.BlockDef> def = mod.contentManager().getBlockDef(resolveLogicalId(level, pos));
            if (def.isPresent() && !def.get().boxes().isEmpty()) {
                VoxelShape combined = Shapes.empty();
                for (ContentDefinition.VoxelBox b : def.get().boxes()) {
                    double scale = b.scale16() ? 16.0 : 1.0;
                    combined = Shapes.or(combined, Shapes.box(
                            b.x0() / scale, b.y0() / scale, b.z0() / scale,
                            b.x1() / scale, b.y1() / scale, b.z1() / scale
                    ));
                }
                return combined;
            }
        }
        return super.getShape(state, level, pos, context);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        String id = resolveLogicalId(level, pos);
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null) {
            Optional<ContentDefinition.BlockDef> def = mod.contentManager().getBlockDef(id);
            if (!level.isClientSide() && player instanceof ServerPlayer sp
                    && def.isPresent() && def.get().blockEntity() != null
                    && def.get().blockEntity().menuId() != null && !def.get().blockEntity().menuId().isBlank()) {
                PlatformServices.INSTANCE.openDynamicMenu(sp, def.get().blockEntity().menuId(), pos);
                return InteractionResult.CONSUME;
            }

            Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(id, "on_right_click");
            if (cb.isPresent() && cb.get().callable() instanceof LuaFunction fn) {
                LuaTable ctx = new LuaTable();
                ctx.rawset("level", WorldBridge.wrapLevel(level));
                ctx.rawset("pos", WorldBridge.wrapPos(pos));
                ctx.rawset("block", WorldBridge.wrapBlock(level, pos));
                ctx.rawset("player", WorldBridge.wrapPlayer(player));
                ctx.rawset("is_client", ValueFactory.valueOf(level.isClientSide()));
                if (level.getBlockEntity(pos) instanceof LuaCoreBlockEntity be) {
                    ctx.rawset("be", be.asLuaUserdata());
                }
                try {
                    mod.runtime().invokeFunction(fn, ctx);
                    return InteractionResult.sidedSuccess(level.isClientSide());
                } catch (Exception e) {
                    mod.reportScriptError("Block " + id + " on_right_click", e);
                }
            }
        }
        return super.useWithoutItem(state, level, pos, player, hit);
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        String id = resolveLogicalId(level, pos);
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null) {
            Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(id, "on_step_on");
            if (cb.isPresent() && cb.get().callable() instanceof LuaFunction fn) {
                LuaTable ctx = new LuaTable();
                ctx.rawset("level", WorldBridge.wrapLevel(level));
                ctx.rawset("pos", WorldBridge.wrapPos(pos));
                ctx.rawset("entity", WorldBridge.wrapEntity(entity));
                try {
                    mod.runtime().invokeFunction(fn, ctx);
                } catch (Exception e) {
                    mod.reportScriptError("Block " + id + " on_step_on", e);
                }
            }
        }
        super.stepOn(level, pos, state, entity);
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        String id = resolveLogicalId(level, pos);
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null) {
            Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(id, "on_random_tick");
            if (cb.isPresent() && cb.get().callable() instanceof LuaFunction fn) {
                LuaTable ctx = new LuaTable();
                ctx.rawset("level", WorldBridge.wrapLevel(level));
                ctx.rawset("pos", WorldBridge.wrapPos(pos));
                ctx.rawset("block", WorldBridge.wrapBlock(level, pos));
                try {
                    mod.runtime().invokeFunction(fn, ctx);
                } catch (Exception e) {
                    mod.reportScriptError("Block " + id + " on_random_tick", e);
                }
            }
        }
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable net.minecraft.world.entity.LivingEntity placer, net.minecraft.world.item.ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (nativeLogicalId == null && LuaCoreDataComponents.DYNAMIC_ID != null) {
            var dynId = stack.get(LuaCoreDataComponents.DYNAMIC_ID);
            if (dynId != null && level.getBlockEntity(pos) instanceof LuaCoreBlockEntity be) {
                be.setLogicalBlockId(dynId.toString());
            }
        }
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LuaCoreBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, LuaCoreDataComponents.DYNAMIC_BLOCK_ENTITY, LuaCoreBlockEntity::tick);
    }
}
