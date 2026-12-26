package com.luacore.mc.content;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.mc.platform.PlatformServices;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.dsl.ContentDefinition;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.ValueFactory;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.List;
import java.util.Optional;

/**
 * Dual-purpose Block powering BOTH zero-restart Dynamic Carrier blocks AND native LuaCore blocks
 * with BlockEntities, 3D Blockbench models, dynamic light levels (0..15), cardinal facing,
 * custom VoxelShapes, redstone detector signal, dynamic callbacks, and automatic menu opening!
 */
public class DynamicCarrierBlock extends BaseEntityBlock {
    public static final MapCodec<DynamicCarrierBlock> CODEC = simpleCodec(p -> new DynamicCarrierBlock(p, null));
    public static final IntegerProperty LIGHT_LEVEL = IntegerProperty.create("lc_light", 0, 15);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    private final @Nullable String nativeLogicalId;
    private final boolean has3dModel;
    private final boolean cardinalFacing;

    public DynamicCarrierBlock(Properties properties, @Nullable String nativeLogicalId) {
        this(properties, nativeLogicalId, false, false);
    }

    public DynamicCarrierBlock(Properties properties, @Nullable String nativeLogicalId, boolean has3dModel, boolean cardinalFacing) {
        super(properties.lightLevel(st -> st.hasProperty(LIGHT_LEVEL) ? st.getValue(LIGHT_LEVEL) : 0));
        this.nativeLogicalId = nativeLogicalId;
        this.has3dModel = has3dModel;
        this.cardinalFacing = cardinalFacing;
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(LIGHT_LEVEL, 0)
                .setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIGHT_LEVEL, FACING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState st = this.defaultBlockState();
        if (cardinalFacing || nativeLogicalId == null) {
            st = st.setValue(FACING, ctx.getHorizontalDirection().getOpposite());
        }
        if (nativeLogicalId != null) {
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            if (mod != null) {
                int light = mod.contentManager().getBlockDef(nativeLogicalId).map(ContentDefinition.BlockDef::light).orElse(0);
                st = st.setValue(LIGHT_LEVEL, Math.max(0, Math.min(15, light)));
            }
        }
        return st;
    }

    @Nullable
    public String nativeLogicalId() { return nativeLogicalId; }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        if (nativeLogicalId == null || has3dModel) {
            return RenderShape.ENTITYBLOCK_ANIMATED;
        }
        return RenderShape.MODEL;
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        if (nativeLogicalId == null) {
            BlockEntity be = params.getOptionalParameter(LootContextParams.BLOCK_ENTITY);
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            if (be instanceof LuaCoreBlockEntity lbe && mod != null) {
                var defOpt = mod.contentManager().getBlockDef(lbe.logicalBlockId());
                if (defOpt.isPresent() && !defOpt.get().noDrops() && !defOpt.get().noItem()) {
                    ItemStack drop = mod.contentManager().createDynamicItemStack(lbe.logicalBlockId(), 1);
                    if (!drop.isEmpty()) return List.of(drop);
                }
                return List.of();
            }
        }
        return super.getDrops(state, params);
    }

    public String resolveLogicalId(BlockGetter level, BlockPos pos) {
        if (nativeLogicalId != null) return nativeLogicalId;
        if (level.getBlockEntity(pos) instanceof LuaCoreBlockEntity be) return be.logicalBlockId();
        return "luacore:dynamic_block";
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null) {
            Optional<ContentDefinition.BlockDef> def = mod.contentManager().getBlockDef(resolveLogicalId(level, pos));
            if (def.isPresent() && !def.get().boxes().isEmpty()) {
                Direction facing = (cardinalFacing && state.hasProperty(FACING)) ? state.getValue(FACING) : Direction.NORTH;
                VoxelShape combined = Shapes.empty();
                for (ContentDefinition.VoxelBox b : def.get().boxes()) {
                    double scale = b.scale16() ? 16.0 : 1.0;
                    double x0 = b.x0() / scale, y0 = b.y0() / scale, z0 = b.z0() / scale;
                    double x1 = b.x1() / scale, y1 = b.y1() / scale, z1 = b.z1() / scale;
                    combined = Shapes.or(combined, rotatedBox(x0, y0, z0, x1, y1, z1, facing));
                }
                return combined;
            }
        }
        return super.getShape(state, level, pos, context);
    }

    private static VoxelShape rotatedBox(double x0, double y0, double z0, double x1, double y1, double z1, Direction facing) {
        return switch (facing) {
            case SOUTH -> Shapes.box(1.0 - x1, y0, 1.0 - z1, 1.0 - x0, y1, 1.0 - z0);
            case WEST -> Shapes.box(z0, y0, 1.0 - x1, z1, y1, 1.0 - x0);
            case EAST -> Shapes.box(1.0 - z1, y0, x0, 1.0 - z0, y1, x1);
            default -> Shapes.box(x0, y0, z0, x1, y1, z1);
        };
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        if (nativeLogicalId != null) {
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            if (mod != null) {
                return mod.contentManager().getBlockDef(nativeLogicalId)
                        .map(d -> "detector".equals(d.blockType())).orElse(false);
            }
        }
        return false;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        if (level.getBlockEntity(pos) instanceof LuaCoreBlockEntity be) {
            return Math.max(0, Math.min(15, be.customData().getInt("redstone_power")));
        }
        return 0;
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock, BlockPos neighborPos, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
        if (level.isClientSide()) return;
        String id = resolveLogicalId(level, pos);
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null) {
            Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(id, "on_neighbor_change");
            if (cb.isPresent() && cb.get().callable() instanceof LuaFunction fn) {
                LuaTable ctx = new LuaTable();
                ctx.rawset("level", WorldBridge.wrapLevel(level));
                ctx.rawset("pos", WorldBridge.wrapPos(pos));
                ctx.rawset("neighbor_pos", WorldBridge.wrapPos(neighborPos));
                ctx.rawset("powered", ValueFactory.valueOf(level.hasNeighborSignal(pos)));
                if (level.getBlockEntity(pos) instanceof LuaCoreBlockEntity be) ctx.rawset("be", be.asLuaUserdata());
                try {
                    mod.runtime().invokeFunction(fn, ctx);
                } catch (Exception e) {
                    mod.reportScriptError("Block " + id + " on_neighbor_change", e);
                }
            }
        }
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
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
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
