package com.luacore.mc.bridge;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.platform.PlatformServices;
import com.luacore.runtime.dsl.HudWidgetSpec;
import com.luacore.runtime.vm.LuaValueCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.squiddev.cobalt.*;
import org.squiddev.cobalt.function.LibFunction;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight zero-wrapper Lua metatables for Minecraft Server, Level, BlockPos, BlockState, Entity, and Player.
 */
public final class WorldBridge {
    private static final Map<UUID, CompoundTag> PLAYER_PERSISTENT_DATA = new ConcurrentHashMap<>();
    private static final Map<String, CompoundTag> LEVEL_PERSISTENT_DATA = new ConcurrentHashMap<>();
    private static final CompoundTag SERVER_PERSISTENT_DATA = new CompoundTag();

    private WorldBridge() {}

    public static CompoundTag playerData(UUID uuid) {
        return PLAYER_PERSISTENT_DATA.computeIfAbsent(uuid, ignored -> new CompoundTag());
    }

    public static CompoundTag levelData(Level level) {
        return LEVEL_PERSISTENT_DATA.computeIfAbsent(level.dimension().location().toString(), ignored -> new CompoundTag());
    }

    public static CompoundTag serverData() {
        return SERVER_PERSISTENT_DATA;
    }

    public static LuaUserdata wrapPos(BlockPos pos) {
        LuaTable mt = new LuaTable();
        mt.rawset("__index", LibFunction.create((s, self, keyVal) -> {
            BlockPos p = (BlockPos) ((LuaUserdata) self).toUserdata();
            return switch (keyVal.checkString()) {
                case "x" -> ValueFactory.valueOf(p.getX());
                case "y" -> ValueFactory.valueOf(p.getY());
                case "z" -> ValueFactory.valueOf(p.getZ());
                case "above" -> LibFunction.create((st, s2, n) -> wrapPos(p.above(n.optInteger(1))));
                case "below" -> LibFunction.create((st, s2, n) -> wrapPos(p.below(n.optInteger(1))));
                case "offset" -> LibFunction.createV((st, args) ->
                        wrapPos(p.offset(args.arg(2).checkInteger(), args.arg(3).checkInteger(), args.arg(4).checkInteger())));
                default -> Constants.NIL;
            };
        }));
        mt.rawset("__tostring", LibFunction.create((s, self) -> {
            BlockPos p = (BlockPos) ((LuaUserdata) self).toUserdata();
            return ValueFactory.valueOf("(" + p.getX() + ", " + p.getY() + ", " + p.getZ() + ")");
        }));
        return ValueFactory.userdataOf(pos.immutable(), mt);
    }

    public static LuaUserdata wrapBlock(Level level, BlockPos pos) {
        LuaTable mt = new LuaTable();
        mt.rawset("__index", LibFunction.create((s, self, keyVal) -> {
            BlockState state = level.getBlockState(pos);
            String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
            return switch (keyVal.checkString()) {
                case "id" -> ValueFactory.valueOf(id);
                case "pos" -> wrapPos(pos);
                case "x" -> ValueFactory.valueOf(pos.getX());
                case "y" -> ValueFactory.valueOf(pos.getY());
                case "z" -> ValueFactory.valueOf(pos.getZ());
                case "is_air" -> ValueFactory.valueOf(state.isAir());
                case "set" -> LibFunction.create((st, s2, blockIdVal) -> {
                    ResourceLocation rl = LuaCoreConstants.parseId(blockIdVal.checkString());
                    if (BuiltInRegistries.BLOCK.containsKey(rl)) {
                        Block b = BuiltInRegistries.BLOCK.get(rl);
                        level.setBlockAndUpdate(pos, b.defaultBlockState());
                        return Constants.TRUE;
                    }
                    return Constants.FALSE;
                });
                default -> Constants.NIL;
            };
        }));
        return ValueFactory.userdataOf(pos.immutable(), mt);
    }

    public static LuaUserdata wrapLevel(Level level) {
        LuaTable mt = new LuaTable();
        mt.rawset("__index", LibFunction.create((s, self, keyVal) -> {
            Level lvl = (Level) ((LuaUserdata) self).toUserdata();
            return switch (keyVal.checkString()) {
                case "dimension" -> ValueFactory.valueOf(lvl.dimension().location().toString());
                case "is_client" -> ValueFactory.valueOf(lvl.isClientSide());
                case "day_time" -> ValueFactory.valueOf((double) lvl.getDayTime());
                case "game_time" -> ValueFactory.valueOf((double) lvl.getGameTime());
                case "is_raining" -> ValueFactory.valueOf(lvl.isRaining());
                case "is_thundering" -> ValueFactory.valueOf(lvl.isThundering());
                case "data" -> NbtBridge.wrapCompound(levelData(lvl));
                case "get_block" -> LibFunction.createV((st, args) -> {
                    BlockPos p = extractPos(args, 2);
                    return wrapBlock(lvl, p);
                });
                case "set_block" -> LibFunction.createV((st, args) -> {
                    BlockPos p;
                    String blockId;
                    if (args.arg(2) instanceof LuaUserdata ud && ud.toUserdata() instanceof BlockPos bp) {
                        p = bp;
                        blockId = args.arg(3).checkString();
                    } else {
                        p = new BlockPos(args.arg(2).checkInteger(), args.arg(3).checkInteger(), args.arg(4).checkInteger());
                        blockId = args.arg(5).checkString();
                    }
                    ResourceLocation rl = LuaCoreConstants.parseId(blockId);
                    if (BuiltInRegistries.BLOCK.containsKey(rl)) {
                        lvl.setBlockAndUpdate(p, BuiltInRegistries.BLOCK.get(rl).defaultBlockState());
                        return Constants.TRUE;
                    }
                    return Constants.FALSE;
                });
                case "explode" -> LibFunction.createV((st, args) -> {
                    double x = args.arg(2).checkDouble();
                    double y = args.arg(3).checkDouble();
                    double z = args.arg(4).checkDouble();
                    float radius = (float) args.arg(5).optDouble(3.0);
                    boolean fire = args.arg(6).optBoolean(false);
                    lvl.explode(null, x, y, z, radius, fire, Level.ExplosionInteraction.TNT);
                    return Constants.TRUE;
                });
                case "spawn_entity" -> LibFunction.createV((st, args) -> {
                    if (!(lvl instanceof ServerLevel sl)) return Constants.NIL;
                    ResourceLocation rl = LuaCoreConstants.parseId(args.arg(2).checkString());
                    double x = args.arg(3).checkDouble();
                    double y = args.arg(4).checkDouble();
                    double z = args.arg(5).checkDouble();
                    EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(rl);
                    Entity entity = type.create(sl);
                    if (entity != null) {
                        entity.moveTo(x, y, z, 0, 0);
                        sl.addFreshEntity(entity);
                        return wrapEntity(entity);
                    }
                    return Constants.NIL;
                });
                case "play_sound" -> LibFunction.createV((st, args) -> {
                    ResourceLocation rl = LuaCoreConstants.parseId(args.arg(2).checkString());
                    double x = args.arg(3).checkDouble();
                    double y = args.arg(4).checkDouble();
                    double z = args.arg(5).checkDouble();
                    float vol = (float) args.arg(6).optDouble(1.0);
                    float pitch = (float) args.arg(7).optDouble(1.0);
                    SoundEvent sound = BuiltInRegistries.SOUND_EVENT.get(rl);
                    if (sound != null) {
                        lvl.playSound(null, x, y, z, sound, SoundSource.MASTER, vol, pitch);
                    }
                    return Constants.NIL;
                });
                default -> Constants.NIL;
            };
        }));
        return ValueFactory.userdataOf(level, mt);
    }

    public static LuaUserdata wrapEntity(Entity entity) {
        if (entity instanceof Player player) {
            return wrapPlayer(player);
        }
        LuaTable mt = new LuaTable();
        mt.rawset("__index", LibFunction.create((s, self, keyVal) -> {
            Entity e = (Entity) ((LuaUserdata) self).toUserdata();
            return switch (keyVal.checkString()) {
                case "type" -> ValueFactory.valueOf(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString());
                case "uuid" -> ValueFactory.valueOf(e.getStringUUID());
                case "name" -> ValueFactory.valueOf(e.getName().getString());
                case "x" -> ValueFactory.valueOf(e.getX());
                case "y" -> ValueFactory.valueOf(e.getY());
                case "z" -> ValueFactory.valueOf(e.getZ());
                case "pos" -> wrapPos(e.blockPosition());
                case "level" -> wrapLevel(e.level());
                case "health" -> ValueFactory.valueOf(e instanceof LivingEntity le ? le.getHealth() : 0.0);
                case "max_health" -> ValueFactory.valueOf(e instanceof LivingEntity le ? le.getMaxHealth() : 0.0);
                case "is_alive" -> ValueFactory.valueOf(e.isAlive());
                case "is_player" -> Constants.FALSE;
                case "set_on_fire" -> LibFunction.create((st, s2, sec) -> {
                    e.igniteForSeconds((float) sec.checkDouble());
                    return Constants.NIL;
                });
                case "heal" -> LibFunction.create((st, s2, amt) -> {
                    if (e instanceof LivingEntity le) le.heal((float) amt.checkDouble());
                    return Constants.NIL;
                });
                case "hurt" -> LibFunction.create((st, s2, amt) -> {
                    e.hurt(e.damageSources().generic(), (float) amt.checkDouble());
                    return Constants.NIL;
                });
                case "kill" -> LibFunction.create((st, s2) -> {
                    e.kill();
                    return Constants.NIL;
                });
                case "teleport" -> LibFunction.createV((st, args) -> {
                    e.teleportTo(args.arg(2).checkDouble(), args.arg(3).checkDouble(), args.arg(4).checkDouble());
                    return Constants.NIL;
                });
                case "play_sound" -> LibFunction.createV((st, args) -> {
                    ResourceLocation rl = LuaCoreConstants.parseId(args.arg(2).checkString());
                    SoundEvent sound = BuiltInRegistries.SOUND_EVENT.get(rl);
                    if (sound != null) {
                        e.playSound(sound, (float) args.arg(3).optDouble(1.0), (float) args.arg(4).optDouble(1.0));
                    }
                    return Constants.NIL;
                });
                default -> Constants.NIL;
            };
        }));
        return ValueFactory.userdataOf(entity, mt);
    }

    public static LuaUserdata wrapPlayer(Player player) {
        LuaTable mt = new LuaTable();
        mt.rawset("__index", LibFunction.create((s, self, keyVal) -> {
            Player p = (Player) ((LuaUserdata) self).toUserdata();
            return switch (keyVal.checkString()) {
                case "name" -> ValueFactory.valueOf(p.getGameProfile().getName());
                case "uuid" -> ValueFactory.valueOf(p.getStringUUID());
                case "is_player" -> Constants.TRUE;
                case "is_creative" -> ValueFactory.valueOf(p.isCreative());
                case "is_crouching", "is_shifting" -> ValueFactory.valueOf(p.isShiftKeyDown());
                case "x" -> ValueFactory.valueOf(p.getX());
                case "y" -> ValueFactory.valueOf(p.getY());
                case "z" -> ValueFactory.valueOf(p.getZ());
                case "pos" -> wrapPos(p.blockPosition());
                case "level" -> wrapLevel(p.level());
                case "dimension" -> ValueFactory.valueOf(p.level().dimension().location().toString());
                case "health" -> ValueFactory.valueOf(p.getHealth());
                case "max_health" -> ValueFactory.valueOf(p.getMaxHealth());
                case "food_level" -> ValueFactory.valueOf(p.getFoodData().getFoodLevel());
                case "xp_level" -> ValueFactory.valueOf(p.experienceLevel);
                case "main_hand" -> ItemBridge.wrapItemStack(p.getMainHandItem());
                case "off_hand" -> ItemBridge.wrapItemStack(p.getOffhandItem());
                case "data" -> NbtBridge.wrapCompound(playerData(p.getUUID()));
                case "tell" -> LibFunction.create((st, s2, msg) -> {
                    p.sendSystemMessage(TextBridge.fromLua(msg));
                    return Constants.NIL;
                });
                case "actionbar" -> LibFunction.create((st, s2, msg) -> {
                    p.displayClientMessage(TextBridge.fromLua(msg), true);
                    return Constants.NIL;
                });
                case "give" -> LibFunction.create((st, s2, itemVal) -> {
                    ItemStack stack = ItemBridge.toItemStack(itemVal);
                    if (!stack.isEmpty()) {
                        if (!p.getInventory().add(stack)) {
                            p.drop(stack, false);
                        }
                        return Constants.TRUE;
                    }
                    return Constants.FALSE;
                });
                case "heal" -> LibFunction.create((st, s2, amt) -> {
                    p.heal((float) amt.optDouble(p.getMaxHealth()));
                    return Constants.NIL;
                });
                case "set_on_fire" -> LibFunction.create((st, s2, sec) -> {
                    p.igniteForSeconds((float) sec.checkDouble());
                    return Constants.NIL;
                });
                case "add_stage" -> LibFunction.create((st, s2, stageVal) -> {
                    String stage = stageVal.checkString();
                    boolean added = LuaCoreMod.get().runtime().stageStore().add(p.getUUID(), stage);
                    if (added && p instanceof ServerPlayer sp) {
                        PlatformServices.INSTANCE.syncStagesToPlayer(sp, LuaCoreMod.get().runtime().stageStore().getAll(sp.getUUID()));
                        LuaTable payload = new LuaTable();
                        payload.rawset("player", wrapPlayer(sp));
                        payload.rawset("stage", ValueFactory.valueOf(stage));
                        LuaCoreMod.get().runtime().dispatchLuaEvent("player.stage_added", stage, false, payload);
                    }
                    return ValueFactory.valueOf(added);
                });
                case "remove_stage" -> LibFunction.create((st, s2, stageVal) -> {
                    String stage = stageVal.checkString();
                    boolean removed = LuaCoreMod.get().runtime().stageStore().remove(p.getUUID(), stage);
                    if (removed && p instanceof ServerPlayer sp) {
                        PlatformServices.INSTANCE.syncStagesToPlayer(sp, LuaCoreMod.get().runtime().stageStore().getAll(sp.getUUID()));
                        LuaTable payload = new LuaTable();
                        payload.rawset("player", wrapPlayer(sp));
                        payload.rawset("stage", ValueFactory.valueOf(stage));
                        LuaCoreMod.get().runtime().dispatchLuaEvent("player.stage_removed", stage, false, payload);
                    }
                    return ValueFactory.valueOf(removed);
                });
                case "has_stage" -> LibFunction.create((st, s2, stageVal) ->
                        ValueFactory.valueOf(LuaCoreMod.get().runtime().stageStore().has(p.getUUID(), stageVal.checkString())));
                case "send_data" -> LibFunction.create((st, s2, channelVal, dataVal) -> {
                    String ch = channelVal.checkString();
                    CompoundTag tag = NbtBridge.luaTableToCompound(dataVal);
                    if (p instanceof ServerPlayer sp) {
                        PlatformServices.INSTANCE.sendCustomDataToPlayer(sp, ch, tag);
                    } else {
                        PlatformServices.INSTANCE.sendCustomDataToServer(ch, tag);
                    }
                    return Constants.NIL;
                });
                case "hud_set" -> LibFunction.create((st, s2, idVal, specVal) -> {
                    if (p instanceof ServerPlayer sp) {
                        HudWidgetSpec widget = parseHudWidget(idVal.checkString(), specVal.checkTable());
                        PlatformServices.INSTANCE.syncHudToPlayer(sp, List.of(widget), false);
                    }
                    return Constants.NIL;
                });
                case "hud_clear" -> LibFunction.create((st, s2) -> {
                    if (p instanceof ServerPlayer sp) {
                        PlatformServices.INSTANCE.syncHudToPlayer(sp, List.of(), true);
                    }
                    return Constants.NIL;
                });
                case "open_menu" -> LibFunction.createV((st, args) -> {
                    if (p instanceof ServerPlayer sp) {
                        String menuId = args.arg(2).checkString();
                        BlockPos bp = args.count() >= 3 && args.arg(3) instanceof LuaUserdata ud && ud.toUserdata() instanceof BlockPos pos
                                ? pos : sp.blockPosition();
                        PlatformServices.INSTANCE.openDynamicMenu(sp, menuId, bp);
                    }
                    return Constants.NIL;
                });
                case "run_command" -> LibFunction.create((st, s2, cmdVal) -> {
                    if (p instanceof ServerPlayer sp && sp.getServer() != null) {
                        sp.getServer().getCommands().performPrefixedCommand(sp.createCommandSourceStack(), cmdVal.checkString());
                    }
                    return Constants.NIL;
                });
                case "play_sound" -> LibFunction.createV((st, args) -> {
                    ResourceLocation rl = LuaCoreConstants.parseId(args.arg(2).checkString());
                    SoundEvent sound = BuiltInRegistries.SOUND_EVENT.get(rl);
                    if (sound != null) {
                        p.playSound(sound, (float) args.arg(3).optDouble(1.0), (float) args.arg(4).optDouble(1.0));
                    }
                    return Constants.NIL;
                });
                case "reload_textures" -> LibFunction.create((st, s2) -> {
                    if (p instanceof ServerPlayer sp) {
                        LuaCoreMod.get().syncServerPackToPlayer(sp, true);
                        return Constants.TRUE;
                    }
                    return Constants.FALSE;
                });
                default -> Constants.NIL;
            };
        }));
        return ValueFactory.userdataOf(player, mt);
    }

    public static LuaUserdata wrapServer(MinecraftServer server) {
        LuaTable mt = new LuaTable();
        mt.rawset("__index", LibFunction.create((s, self, keyVal) -> {
            MinecraftServer srv = (MinecraftServer) ((LuaUserdata) self).toUserdata();
            return switch (keyVal.checkString()) {
                case "tick_count" -> ValueFactory.valueOf(srv.getTickCount());
                case "data" -> NbtBridge.wrapCompound(serverData());
                case "players" -> LibFunction.create((st, s2) -> {
                    LuaTable out = new LuaTable();
                    int i = 1;
                    for (ServerPlayer sp : srv.getPlayerList().getPlayers()) {
                        out.rawset(i++, wrapPlayer(sp));
                    }
                    return out;
                });
                case "tell_all" -> LibFunction.create((st, s2, msg) -> {
                    srv.getPlayerList().broadcastSystemMessage(TextBridge.fromLua(msg), false);
                    return Constants.NIL;
                });
                case "run_command" -> LibFunction.create((st, s2, cmd) -> {
                    srv.getCommands().performPrefixedCommand(srv.createCommandSourceStack(), cmd.checkString());
                    return Constants.NIL;
                });
                case "schedule_ticks" -> LibFunction.create((st, s2, ticksVal, fnVal) -> {
                    int delay = Math.max(1, ticksVal.checkInteger());
                    LuaFunction fn = fnVal.checkFunction();
                    LuaCoreMod.get().scheduleTicks(delay, fn);
                    return Constants.NIL;
                });
                case "reload_client_textures" -> LibFunction.createV((st, args) -> {
                    if (args.count() >= 2 && args.arg(2) instanceof LuaUserdata ud && ud.toUserdata() instanceof ServerPlayer sp) {
                        LuaCoreMod.get().syncServerPackToPlayer(sp, true);
                    } else {
                        LuaCoreMod.get().syncServerPackToAll(srv, true);
                    }
                    return Constants.TRUE;
                });
                default -> Constants.NIL;
            };
        }));
        return ValueFactory.userdataOf(server, mt);
    }

    public static HudWidgetSpec parseHudWidget(String id, LuaTable tbl) throws LuaError {
        return new HudWidgetSpec(
                id,
                LuaValueCodec.optString(tbl, "type", "rect"),
                LuaValueCodec.optBool(tbl, "visible", true),
                LuaValueCodec.optFloat(tbl, "x", 0f),
                LuaValueCodec.optFloat(tbl, "y", 0f),
                LuaValueCodec.optFloat(tbl, "z", 0f),
                LuaValueCodec.optFloat(tbl, "w", LuaValueCodec.optFloat(tbl, "width", 64f)),
                LuaValueCodec.optFloat(tbl, "h", LuaValueCodec.optFloat(tbl, "height", 16f)),
                LuaValueCodec.optString(tbl, "align_x", "left"),
                LuaValueCodec.optString(tbl, "align_y", "top"),
                LuaValueCodec.optString(tbl, "draw", "ingame"),
                TextBridge.parseColorInt(LuaValueCodec.optString(tbl, "color", "#FFFFFFFF"), 0xFFFFFFFF),
                TextBridge.parseColorInt(LuaValueCodec.optString(tbl, "color_bottom", "#FF000000"), 0xFF000000),
                LuaValueCodec.optString(tbl, "text", ""),
                LuaValueCodec.optFloat(tbl, "scale", 1.0f),
                LuaValueCodec.optBool(tbl, "shadow", true),
                LuaValueCodec.optBool(tbl, "centered", false),
                LuaValueCodec.optString(tbl, "item", ""),
                LuaValueCodec.optString(tbl, "texture", ""),
                LuaValueCodec.optFloat(tbl, "progress", 1.0f)
        );
    }

    private static BlockPos extractPos(Varargs args, int startIdx) throws LuaError {
        if (args.arg(startIdx) instanceof LuaUserdata ud && ud.toUserdata() instanceof BlockPos bp) {
            return bp;
        }
        return new BlockPos(
                args.arg(startIdx).checkInteger(),
                args.arg(startIdx + 1).checkInteger(),
                args.arg(startIdx + 2).checkInteger()
        );
    }
}
