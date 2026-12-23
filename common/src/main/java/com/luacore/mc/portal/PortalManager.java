package com.luacore.mc.portal;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.mc.content.DynamicCarrierBlock;
import com.luacore.mc.content.LuaCoreBlockEntity;
import com.luacore.mc.content.LuaCoreDataComponents;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.vm.LuaUtf8;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.squiddev.cobalt.Constants;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.function.LibFunction;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Complete custom Portal frame detector, igniter, and cross-dimension teleporter backing `luacore.portals.register(...)`.
 * Supports BOTH vertical (Nether-style) and horizontal (`flat = true`) portal frames made of vanilla, native, or dynamic blocks!
 */
public final class PortalManager {
    private static final Map<UUID, Long> TELEPORT_COOLDOWN_MS = new ConcurrentHashMap<>();
    private static final long COOLDOWN_MS = 4000L;

    private PortalManager() {}

    public static boolean tryIgnitePortal(Level level, BlockPos clickedPos, Direction face, @Nullable Player player, ItemStack stack) {
        if (level == null || stack.isEmpty() || LuaCoreDataComponents.PORTAL_BLOCK == null) return false;
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod == null) return false;

        Collection<ContentDefinition.PortalDef> all = mod.contentManager().allPortals();
        if (all.isEmpty()) return false;

        String usedItemId = ItemBridge.logicalItemId(stack);
        String clickedBlockId = resolveBlockLogicalId(level, clickedPos);

        for (ContentDefinition.PortalDef def : all) {
            if (!ItemSpec.normalizeId(def.ignitionItem()).equals(usedItemId)) continue;
            if (!ItemSpec.normalizeId(def.frameBlock()).equals(clickedBlockId)) continue;

            BlockPos startAir = clickedPos.relative(face);
            if (!level.getBlockState(startAir).isAir()) continue;

            List<BlockPos> interior = def.flat()
                    ? detectFlatInterior(level, startAir, def.frameBlock())
                    : detectVerticalInterior(level, startAir, def.frameBlock());

            if (interior != null && !interior.isEmpty()) {
                if (!level.isClientSide()) {
                    BlockState portalState = LuaCoreDataComponents.PORTAL_BLOCK.defaultBlockState();
                    for (BlockPos p : interior) {
                        level.setBlock(p, portalState, 3);
                        if (level.getBlockEntity(p) instanceof LuaCoreBlockEntity be) {
                            be.setLogicalBlockId(def.id());
                            be.customData().putString("portal_id", def.id());
                            be.customData().putInt("tint", def.tintColor());
                        }
                    }
                    level.playSound(null, startAir, SoundEvents.PORTAL_TRIGGER, SoundSource.BLOCKS, 0.9f, 1.0f);
                }
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static List<BlockPos> detectVerticalInterior(Level level, BlockPos start, String frameBlockId) {
        // Try both X-axis plane and Z-axis plane
        for (Direction horiz : List.of(Direction.EAST, Direction.SOUTH)) {
            List<BlockPos> found = floodPlane(level, start, frameBlockId, horiz, Direction.UP, 128);
            if (found != null && found.size() >= 2) return found;
        }
        return null;
    }

    @Nullable
    private static List<BlockPos> detectFlatInterior(Level level, BlockPos start, String frameBlockId) {
        return floodPlane(level, start, frameBlockId, Direction.EAST, Direction.SOUTH, 128);
    }

    @Nullable
    private static List<BlockPos> floodPlane(Level level, BlockPos start, String frameBlockId,
                                             Direction axisA, Direction axisB, int maxBlocks) {
        Set<BlockPos> visited = new LinkedHashSet<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start);
        visited.add(start);

        Direction[] dirs = {axisA, axisA.getOpposite(), axisB, axisB.getOpposite()};
        while (!queue.isEmpty()) {
            BlockPos cur = queue.poll();
            if (visited.size() > maxBlocks) return null; // Open / unclosed frame!
            for (Direction d : dirs) {
                BlockPos next = cur.relative(d);
                if (visited.contains(next)) continue;
                if (level.getBlockState(next).isAir()) {
                    visited.add(next);
                    queue.add(next);
                } else if (!ItemSpec.normalizeId(frameBlockId).equals(resolveBlockLogicalId(level, next))) {
                    return null; // Frame breached by non-frame block!
                }
            }
        }
        return new ArrayList<>(visited);
    }

    public static void teleportEntity(Entity entity, ContentDefinition.PortalDef def) {
        if (entity.level().isClientSide() || !(entity.level() instanceof ServerLevel currentLevel)) return;
        long now = System.currentTimeMillis();
        Long last = TELEPORT_COOLDOWN_MS.get(entity.getUUID());
        if (last != null && now - last < COOLDOWN_MS) return;

        MinecraftServer server = currentLevel.getServer();
        String curDim = currentLevel.dimension().location().toString();
        String targetDimStr = curDim.equals(def.destinationDimension())
                ? def.returnDimension()
                : def.destinationDimension();

        ResourceKey<Level> targetKey = ResourceKey.create(Registries.DIMENSION, LuaCoreConstants.parseId(targetDimStr));
        ServerLevel targetLevel = server.getLevel(targetKey);
        if (targetLevel == null) return;

        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null) {
            Optional<LiveCallbackRegistry.CallbackEntry> beforeCb = mod.runtime().callbackRegistry().get(def.id(), "before_teleport");
            if (beforeCb.isPresent() && beforeCb.get().callable() instanceof LuaFunction fn) {
                final boolean[] cancelled = {false};
                LuaTable ctx = new LuaTable();
                ctx.rawset("entity", WorldBridge.wrapEntity(entity));
                ctx.rawset("portal", LuaUtf8.toLua(def.id()));
                ctx.rawset("from_dimension", LuaUtf8.toLua(curDim));
                ctx.rawset("to_dimension", LuaUtf8.toLua(targetDimStr));
                ctx.rawset("cancel", LibFunction.create(st -> {
                    cancelled[0] = true;
                    return Constants.FALSE;
                }));
                try {
                    LuaValue res = mod.runtime().invokeFunction(fn, ctx);
                    // Unified LuaCore cancel standard: explicit `return false` OR `ctx:cancel()` cancels teleport!
                    if (cancelled[0] || res == Constants.FALSE) {
                        TELEPORT_COOLDOWN_MS.put(entity.getUUID(), now);
                        return;
                    }
                } catch (Exception e) {
                    mod.reportScriptError("Portal " + def.id() + " before_teleport", e);
                }
            }
        }

        TELEPORT_COOLDOWN_MS.put(entity.getUUID(), now);

        BlockPos safePos = findOrCreateSafeLanding(targetLevel, entity.blockPosition(), def.frameBlock());
        Vec3 dest = new Vec3(safePos.getX() + 0.5, safePos.getY(), safePos.getZ() + 0.5);

        DimensionTransition transition = new DimensionTransition(
                targetLevel, dest, Vec3.ZERO, entity.getYRot(), entity.getXRot(),
                DimensionTransition.PLAY_PORTAL_SOUND.then(DimensionTransition.PLACE_PORTAL_TICKET)
        );
        Entity moved = entity.changeDimension(transition);
        if (moved != null) {
            TELEPORT_COOLDOWN_MS.put(moved.getUUID(), System.currentTimeMillis());
            if (mod != null) {
                Optional<LiveCallbackRegistry.CallbackEntry> afterCb = mod.runtime().callbackRegistry().get(def.id(), "after_teleport");
                if (afterCb.isPresent() && afterCb.get().callable() instanceof LuaFunction fn) {
                    LuaTable ctx = new LuaTable();
                    ctx.rawset("entity", WorldBridge.wrapEntity(moved));
                    ctx.rawset("portal", LuaUtf8.toLua(def.id()));
                    ctx.rawset("to_dimension", LuaUtf8.toLua(targetDimStr));
                    try {
                        mod.runtime().invokeFunction(fn, ctx);
                    } catch (Exception e) {
                        mod.reportScriptError("Portal " + def.id() + " after_teleport", e);
                    }
                }
            }
        }
    }

    private static BlockPos findOrCreateSafeLanding(ServerLevel target, BlockPos approx, String frameBlockId) {
        int minY = Math.max(target.getMinBuildHeight() + 4, 16);
        int maxY = Math.min(target.getMaxBuildHeight() - 8, 120);
        int y = Math.max(minY, Math.min(maxY, approx.getY()));
        BlockPos base = new BlockPos(approx.getX(), y, approx.getZ());

        // Clear a 3x3x3 headroom pocket and ensure a solid platform underneath
        ResourceLocation frameRl = LuaCoreConstants.parseId(frameBlockId);
        Block platformBlock = BuiltInRegistries.BLOCK.containsKey(frameRl)
                ? BuiltInRegistries.BLOCK.get(frameRl) : Blocks.OBSIDIAN;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos floor = base.offset(dx, -1, dz);
                if (!target.getBlockState(floor).isSolid()) {
                    target.setBlock(floor, platformBlock.defaultBlockState(), 3);
                }
                for (int dy = 0; dy <= 2; dy++) {
                    BlockPos air = base.offset(dx, dy, dz);
                    if (!target.getBlockState(air).isAir()) {
                        target.setBlock(air, Blocks.AIR.defaultBlockState(), 3);
                    }
                }
            }
        }
        return base;
    }

    private static String resolveBlockLogicalId(Level level, BlockPos pos) {
        BlockState st = level.getBlockState(pos);
        if (st.getBlock() instanceof DynamicCarrierBlock dcb) {
            return ItemSpec.normalizeId(dcb.resolveLogicalId(level, pos));
        }
        return BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString();
    }
}
