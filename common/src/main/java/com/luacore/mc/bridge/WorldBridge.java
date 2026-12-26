package com.luacore.mc.bridge;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.content.LuaCoreDataComponents;
import com.luacore.mc.data.LuaCoreSavedData;
import com.luacore.mc.entity.LuaCoreEntityBase;
import com.luacore.mc.entity.LuaCoreProjectileEntity;
import com.luacore.mc.platform.PlatformServices;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.dsl.HudWidgetSpec;
import com.luacore.runtime.dsl.IngredientSpec;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.vm.LuaUtf8;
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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.squiddev.cobalt.*;
import org.squiddev.cobalt.function.LibFunction;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight zero-wrapper Lua metatables for Minecraft Server, Level, BlockPos, BlockState, Entity, and Player.
 */
public final class WorldBridge {
    private static final Map<UUID, CompoundTag> FALLBACK_PLAYER_DATA = new ConcurrentHashMap<>();
    private static final Map<String, CompoundTag> FALLBACK_LEVEL_DATA = new ConcurrentHashMap<>();
    private static final CompoundTag FALLBACK_SERVER_DATA = new CompoundTag();
    private static volatile @Nullable LuaCoreSavedData activeSavedData;

    private WorldBridge() {}

    public static void attachSavedData(@Nullable LuaCoreSavedData savedData) {
        if (savedData != null) {
            activeSavedData = savedData;
        }
    }

    public static boolean hasAttachedSavedData() {
        return activeSavedData != null;
    }

    public static void detachSavedData() {
        LuaCoreSavedData cur = activeSavedData;
        if (cur != null) {
            cur.detach();
            activeSavedData = null;
        }
        FALLBACK_PLAYER_DATA.clear();
        FALLBACK_LEVEL_DATA.clear();
        FALLBACK_SERVER_DATA.getAllKeys().stream().toList().forEach(FALLBACK_SERVER_DATA::remove);
    }

    private static void markPersistentDirty() {
        LuaCoreSavedData cur = activeSavedData;
        if (cur != null) {
            cur.setDirty();
        }
    }

    public static CompoundTag playerData(UUID uuid) {
        LuaCoreSavedData cur = activeSavedData;
        if (cur != null) return cur.getOrCreatePlayerData(uuid);
        return FALLBACK_PLAYER_DATA.computeIfAbsent(uuid, ignored -> new CompoundTag());
    }

    public static CompoundTag levelData(Level level) {
        String dim = level.dimension().location().toString();
        LuaCoreSavedData cur = activeSavedData;
        if (cur != null) return cur.getOrCreateLevelData(dim);
        return FALLBACK_LEVEL_DATA.computeIfAbsent(dim, ignored -> new CompoundTag());
    }

    public static CompoundTag serverData() {
        LuaCoreSavedData cur = activeSavedData;
        if (cur != null) return cur.getServerData();
        return FALLBACK_SERVER_DATA;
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
                case "get_capability" -> LibFunction.createV((st, args) -> {
                    String capId = LuaUtf8.checkString(args.arg(2));
                    String side = args.count() >= 3 && args.arg(3).isString() ? LuaUtf8.toJava(args.arg(3)) : null;
                    return AddonBridge.queryBlockCapability(level, pos, capId, side);
                });
                case "get_block_entity" -> LibFunction.create((st, s2) -> {
                    var be = level.getBlockEntity(pos);
                    var mod = LuaCoreMod.getOrNull();
                    return (be != null && mod != null) ? mod.runtime().javaBridge().wrapObject(be) : Constants.NIL;
                });
                case "be" -> {
                    var be = level.getBlockEntity(pos);
                    yield be instanceof com.luacore.mc.content.LuaCoreBlockEntity lbe ? lbe.asLuaUserdata() : Constants.NIL;
                }
                default -> Constants.NIL;
            };
        }));
        return ValueFactory.userdataOf(pos.immutable(), mt);
    }

    public static LuaUserdata wrapLevel(Level level) {
        LuaTable mt = new LuaTable();
        mt.rawset("__index", LibFunction.create((s, self, keyVal) -> {
            Level lvl = (Level) ((LuaUserdata) self).toUserdata();
            return switch (LuaUtf8.checkString(keyVal)) {
                case "dimension" -> LuaUtf8.toLua(lvl.dimension().location().toString());
                case "is_client" -> ValueFactory.valueOf(lvl.isClientSide());
                case "day_time" -> ValueFactory.valueOf((double) lvl.getDayTime());
                case "game_time" -> ValueFactory.valueOf((double) lvl.getGameTime());
                case "is_day" -> ValueFactory.valueOf(lvl.isDay());
                case "is_raining" -> ValueFactory.valueOf(lvl.isRaining());
                case "is_thundering" -> ValueFactory.valueOf(lvl.isThundering());
                case "can_see_sky" -> LibFunction.createV((st, args) ->
                        ValueFactory.valueOf(lvl.canSeeSky(extractPos(args, 2))));
                case "sky_light" -> LibFunction.createV((st, args) ->
                        ValueFactory.valueOf(lvl.getBrightness(net.minecraft.world.level.LightLayer.SKY, extractPos(args, 2))));
                case "data" -> NbtBridge.wrapCompound(levelData(lvl), WorldBridge::markPersistentDirty);
                case "get_block" -> LibFunction.createV((st, args) -> {
                    BlockPos p = extractPos(args, 2);
                    return wrapBlock(lvl, p);
                });
                case "set_block" -> LibFunction.createV((st, args) -> {
                    BlockPos p;
                    String blockId;
                    if (args.arg(2) instanceof LuaUserdata ud && ud.toUserdata() instanceof BlockPos bp) {
                        p = bp;
                        blockId = LuaUtf8.checkString(args.arg(3));
                    } else {
                        p = new BlockPos(args.arg(2).checkInteger(), args.arg(3).checkInteger(), args.arg(4).checkInteger());
                        blockId = LuaUtf8.checkString(args.arg(5));
                    }
                    ResourceLocation rl = LuaCoreConstants.parseId(blockId);
                    if (BuiltInRegistries.BLOCK.containsKey(rl)) {
                        lvl.setBlockAndUpdate(p, BuiltInRegistries.BLOCK.get(rl).defaultBlockState());
                        return Constants.TRUE;
                    }
                    return Constants.FALSE;
                });
                case "place_structure", "place_template" -> LibFunction.createV((st, args) -> {
                    if (!(lvl instanceof ServerLevel sl)) return Constants.FALSE;
                    String structId = LuaUtf8.checkString(args.arg(2));
                    BlockPos p;
                    int nextArg;
                    if (args.arg(3) instanceof LuaUserdata ud && ud.toUserdata() instanceof BlockPos bp) {
                        p = bp;
                        nextArg = 4;
                    } else {
                        p = new BlockPos(args.arg(3).checkInteger(), args.arg(4).checkInteger(), args.arg(5).checkInteger());
                        nextArg = 6;
                    }
                    int rot = 0;
                    String mirror = "none";
                    boolean ignoreEntities = false;
                    boolean centered = false;
                    if (args.count() >= nextArg && !args.arg(nextArg).isNil()) {
                        LuaValue opt = args.arg(nextArg);
                        if (opt instanceof LuaTable ot) {
                            rot = LuaValueCodec.optInt(ot, "rotation", 0);
                            mirror = LuaValueCodec.optString(ot, "mirror", "none");
                            ignoreEntities = LuaValueCodec.optBool(ot, "ignore_entities", false);
                            centered = LuaValueCodec.optBool(ot, "centered", false);
                        } else {
                            if (opt.isNumber()) rot = opt.toInteger();
                            if (args.count() >= nextArg + 1 && args.arg(nextArg + 1).isString()) {
                                mirror = LuaUtf8.toJava(args.arg(nextArg + 1));
                            }
                            if (args.count() >= nextArg + 2 && !args.arg(nextArg + 2).isNil()) {
                                centered = args.arg(nextArg + 2).toBoolean();
                            }
                        }
                    }
                    LuaCoreMod mod = LuaCoreMod.getOrNull();
                    if (mod == null) return Constants.FALSE;
                    return ValueFactory.valueOf(mod.structureEngine().placeStructure(
                            sl, structId, p, rot, mirror, ignoreEntities, centered));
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
                    String id = LuaUtf8.checkString(args.arg(2));
                    double x = args.arg(3).checkDouble();
                    double y = args.arg(4).checkDouble();
                    double z = args.arg(5).checkDouble();
                    Entity entity = spawnAnyEntity(sl, id, x, y, z);
                    return entity != null ? wrapEntity(entity) : Constants.NIL;
                });
                case "spawn_projectile" -> LibFunction.createV((st, args) -> {
                    if (!(lvl instanceof ServerLevel sl)) return Constants.NIL;
                    String projId = LuaUtf8.checkString(args.arg(2));
                    double x = args.arg(3).checkDouble();
                    double y = args.arg(4).checkDouble();
                    double z = args.arg(5).checkDouble();
                    double vx = args.arg(6).optDouble(0.0);
                    double vy = args.arg(7).optDouble(0.0);
                    double vz = args.arg(8).optDouble(1.0);
                    float speed = (float) args.arg(9).optDouble(0.0);
                    LuaCoreProjectileEntity proj = LuaCoreProjectileEntity.launch(sl, null, projId,
                            new Vec3(x, y, z), new Vec3(vx, vy, vz), speed);
                    return proj != null ? wrapEntity(proj) : Constants.NIL;
                });
                case "play_sound" -> LibFunction.createV((st, args) -> {
                    ResourceLocation rl = LuaCoreConstants.parseId(LuaUtf8.checkString(args.arg(2)));
                    double x = args.arg(3).checkDouble();
                    double y = args.arg(4).checkDouble();
                    double z = args.arg(5).checkDouble();
                    float vol = (float) args.arg(6).optDouble(1.0);
                    float pitch = (float) args.arg(7).optDouble(1.0);
                    SoundEvent sound = BuiltInRegistries.SOUND_EVENT.containsKey(rl)
                            ? BuiltInRegistries.SOUND_EVENT.get(rl)
                            : SoundEvent.createVariableRangeEvent(rl);
                    if (sound != null) {
                        lvl.playSound(null, x, y, z, sound, SoundSource.MASTER, vol, pitch);
                    }
                    return Constants.NIL;
                });
                case "get_capability" -> LibFunction.createV((st, args) -> {
                    BlockPos p;
                    int next;
                    if (args.arg(2) instanceof LuaUserdata ud && ud.toUserdata() instanceof BlockPos bp) {
                        p = bp;
                        next = 3;
                    } else {
                        p = new BlockPos(args.arg(2).checkInteger(), args.arg(3).checkInteger(), args.arg(4).checkInteger());
                        next = 5;
                    }
                    String capId = LuaUtf8.checkString(args.arg(next));
                    String side = args.count() >= next + 1 && args.arg(next + 1).isString() ? LuaUtf8.toJava(args.arg(next + 1)) : null;
                    return AddonBridge.queryBlockCapability(lvl, p, capId, side);
                });
                case "get_block_entity" -> LibFunction.createV((st, args) -> {
                    BlockPos p = extractPos(args, 2);
                    var be = lvl.getBlockEntity(p);
                    var mod = LuaCoreMod.getOrNull();
                    return (be != null && mod != null) ? mod.runtime().javaBridge().wrapObject(be) : Constants.NIL;
                });
                case "java_object" -> LibFunction.create((st, s2) -> {
                    var mod = LuaCoreMod.getOrNull();
                    return mod != null ? mod.runtime().javaBridge().wrapObject(lvl) : Constants.NIL;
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
                case "type" -> ValueFactory.valueOf(e instanceof LuaCoreEntityBase lcb
                        ? lcb.logicalEntityId()
                        : BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString());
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
                case "is_tamed" -> ValueFactory.valueOf(e instanceof TamableAnimal ta && ta.isTame());
                case "owner" -> (e instanceof TamableAnimal ta && ta.getOwner() != null) ? wrapEntity(ta.getOwner()) : Constants.NIL;
                case "data" -> e instanceof LuaCoreEntityBase lcb ? NbtBridge.wrapCompound(lcb.customData()) : Constants.NIL;
                case "set_health" -> LibFunction.create((st, s2, hp) -> {
                    if (e instanceof LivingEntity le) le.setHealth((float) hp.checkDouble());
                    return Constants.NIL;
                });
                case "set_custom_name" -> LibFunction.create((st, s2, txt) -> {
                    e.setCustomName(TextBridge.fromLua(txt));
                    e.setCustomNameVisible(true);
                    return Constants.NIL;
                });
                case "set_velocity" -> LibFunction.createV((st, args) -> {
                    e.setDeltaMovement(args.arg(2).checkDouble(), args.arg(3).checkDouble(), args.arg(4).checkDouble());
                    e.hurtMarked = true;
                    return Constants.NIL;
                });
                case "add_effect" -> LibFunction.createV((st, args) -> {
                    if (e instanceof LivingEntity le) {
                        ResourceLocation rl = LuaCoreConstants.parseId(args.arg(2).checkString());
                        int dur = args.arg(3).optInteger(100);
                        int amp = args.arg(4).optInteger(0);
                        BuiltInRegistries.MOB_EFFECT.getHolder(rl).ifPresent(h ->
                                le.addEffect(new MobEffectInstance(h, dur, amp)));
                    }
                    return Constants.NIL;
                });
                case "clear_effects" -> LibFunction.create((st, s2) -> {
                    if (e instanceof LivingEntity le) le.removeAllEffects();
                    return Constants.NIL;
                });
                case "get_target" -> (e instanceof Mob m && m.getTarget() != null) ? wrapEntity(m.getTarget()) : Constants.NIL;
                case "set_target" -> LibFunction.create((st, s2, targetVal) -> {
                    if (e instanceof Mob m) {
                        if (targetVal.isNil()) m.setTarget(null);
                        else if (targetVal instanceof LuaUserdata ud && ud.toUserdata() instanceof LivingEntity le) m.setTarget(le);
                    }
                    return Constants.NIL;
                });
                case "play_animation" -> LibFunction.createV((st, args) -> {
                    if (e instanceof LuaCoreEntityBase lcb) {
                        String anim = args.arg(2).checkString();
                        float speed = 1.0f;
                        boolean loop = false;
                        if (args.count() >= 3 && args.arg(3) instanceof LuaTable opts) {
                            speed = LuaValueCodec.optFloat(opts, "speed", 1.0f);
                            loop = LuaValueCodec.optBool(opts, "loop", false);
                        } else if (args.count() >= 3 && args.arg(3).isNumber()) {
                            speed = (float) args.arg(3).toDouble();
                        }
                        lcb.playSyncedAnimation(anim, speed, loop, true);
                        return Constants.TRUE;
                    }
                    return Constants.FALSE;
                });
                case "stop_animation" -> LibFunction.create((st, s2) -> {
                    if (e instanceof LuaCoreEntityBase lcb) lcb.stopSyncedAnimation();
                    return Constants.NIL;
                });
                case "shoot_projectile" -> LibFunction.createV((st, args) -> {
                    String projId = args.arg(2).checkString();
                    float speed = (float) args.arg(3).optDouble(0.0);
                    LuaCoreProjectileEntity proj = LuaCoreProjectileEntity.launch(
                            e.level(), e, projId, e.getEyePosition(), e.getLookAngle(), speed);
                    return proj != null ? wrapEntity(proj) : Constants.NIL;
                });
                case "distance_to" -> LibFunction.createV((st, args) ->
                        ValueFactory.valueOf(computeDistanceTo(e, args)));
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
                    ResourceLocation rl = LuaCoreConstants.parseId(LuaUtf8.checkString(args.arg(2)));
                    SoundEvent sound = BuiltInRegistries.SOUND_EVENT.containsKey(rl)
                            ? BuiltInRegistries.SOUND_EVENT.get(rl)
                            : SoundEvent.createVariableRangeEvent(rl);
                    if (sound != null) {
                        e.playSound(sound, (float) args.arg(3).optDouble(1.0), (float) args.arg(4).optDouble(1.0));
                    }
                    return Constants.NIL;
                });
                case "has_curio", "has_trinket" -> LibFunction.create((st, s2, idVal) ->
                        ValueFactory.valueOf(e instanceof LivingEntity le
                                && PlatformServices.INSTANCE.hasEquippedAccessory(le, idVal.checkString())));
                case "count_curio", "count_trinket" -> LibFunction.create((st, s2, idVal) ->
                        ValueFactory.valueOf(e instanceof LivingEntity le
                                ? PlatformServices.INSTANCE.countEquippedAccessory(le, idVal.checkString()) : 0));
                case "get_curios", "get_trinkets" -> LibFunction.createV((st, args) -> {
                    LuaTable out = new LuaTable();
                    if (e instanceof LivingEntity le) {
                        String slot = args.count() >= 2 && !args.arg(2).isNil() ? args.arg(2).checkString() : null;
                        int idx = 1;
                        for (ItemStack acc : PlatformServices.INSTANCE.getEquippedAccessories(le, slot)) {
                            out.rawset(idx++, ItemBridge.wrapItemStack(acc));
                        }
                    }
                    return out;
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
            return switch (LuaUtf8.checkString(keyVal)) {
                case "name" -> LuaUtf8.toLua(p.getGameProfile().getName());
                case "uuid" -> LuaUtf8.toLua(p.getStringUUID());
                case "type" -> LuaUtf8.toLua("minecraft:player");
                case "is_player" -> Constants.TRUE;
                case "is_alive" -> ValueFactory.valueOf(p.isAlive());
                case "is_creative" -> ValueFactory.valueOf(p.isCreative());
                case "is_crouching", "is_shifting" -> ValueFactory.valueOf(p.isShiftKeyDown());
                case "x" -> ValueFactory.valueOf(p.getX());
                case "y" -> ValueFactory.valueOf(p.getY());
                case "z" -> ValueFactory.valueOf(p.getZ());
                case "pos" -> wrapPos(p.blockPosition());
                case "level" -> wrapLevel(p.level());
                case "dimension" -> LuaUtf8.toLua(p.level().dimension().location().toString());
                case "health" -> ValueFactory.valueOf(p.getHealth());
                case "max_health" -> ValueFactory.valueOf(p.getMaxHealth());
                case "food_level" -> ValueFactory.valueOf(p.getFoodData().getFoodLevel());
                case "xp_level" -> ValueFactory.valueOf(p.experienceLevel);
                case "main_hand" -> ItemBridge.wrapItemStack(p.getMainHandItem());
                case "off_hand" -> ItemBridge.wrapItemStack(p.getOffhandItem());
                case "armor" -> {
                    LuaTable arm = new LuaTable();
                    int idx = 1;
                    for (ItemStack piece : p.getInventory().armor) {
                        arm.rawset(idx++, ItemBridge.wrapItemStack(piece));
                    }
                    yield arm;
                }
                case "inventory" -> wrapPlayerInventory(p);
                case "data" -> NbtBridge.wrapCompound(playerData(p.getUUID()), WorldBridge::markPersistentDirty);
                case "tell" -> LibFunction.create((st, s2, msg) -> {
                    p.sendSystemMessage(TextBridge.fromLua(msg));
                    return Constants.NIL;
                });
                case "actionbar" -> LibFunction.create((st, s2, msg) -> {
                    p.displayClientMessage(TextBridge.fromLua(msg), true);
                    return Constants.NIL;
                });
                case "give", "give_or_drop" -> LibFunction.create((st, s2, itemVal) -> {
                    ItemStack stack = ItemBridge.toItemStack(itemVal);
                    if (!stack.isEmpty()) {
                        if (!p.getInventory().add(stack)) {
                            p.drop(stack, false);
                        }
                        return Constants.TRUE;
                    }
                    return Constants.FALSE;
                });
                case "has_item" -> LibFunction.createV((st, args) -> {
                    IngredientSpec spec = IngredientSpec.parse(LuaUtf8.checkString(args.arg(2)));
                    int minCount = args.count() >= 3 ? Math.max(1, args.arg(3).optInteger(1)) : 1;
                    return ValueFactory.valueOf(countPlayerItems(p, spec) >= minCount);
                });
                case "count_item" -> LibFunction.create((st, s2, specVal) -> {
                    IngredientSpec spec = IngredientSpec.parse(LuaUtf8.checkString(specVal));
                    return ValueFactory.valueOf(countPlayerItems(p, spec));
                });
                case "remove_item" -> LibFunction.createV((st, args) -> {
                    IngredientSpec spec = IngredientSpec.parse(LuaUtf8.checkString(args.arg(2)));
                    int maxRemove = args.count() >= 3 ? Math.max(1, args.arg(3).optInteger(1)) : 1;
                    return ValueFactory.valueOf(removePlayerItems(p, spec, maxRemove));
                });
                case "heal" -> LibFunction.create((st, s2, amt) -> {
                    p.heal((float) amt.optDouble(p.getMaxHealth()));
                    return Constants.NIL;
                });
                case "set_health" -> LibFunction.create((st, s2, hp) -> {
                    p.setHealth((float) hp.checkDouble());
                    return Constants.NIL;
                });
                case "hurt" -> LibFunction.create((st, s2, amt) -> {
                    p.hurt(p.damageSources().generic(), (float) amt.checkDouble());
                    return Constants.NIL;
                });
                case "kill" -> LibFunction.create((st, s2) -> {
                    p.kill();
                    return Constants.NIL;
                });
                case "teleport" -> LibFunction.createV((st, args) -> {
                    if (args.arg(2) instanceof LuaUserdata ud && ud.toUserdata() instanceof BlockPos bp) {
                        p.teleportTo(bp.getX() + 0.5, bp.getY(), bp.getZ() + 0.5);
                    } else {
                        p.teleportTo(args.arg(2).checkDouble(), args.arg(3).checkDouble(), args.arg(4).checkDouble());
                    }
                    return Constants.NIL;
                });
                case "distance_to" -> LibFunction.createV((st, args) ->
                        ValueFactory.valueOf(computeDistanceTo(p, args)));
                case "set_on_fire" -> LibFunction.create((st, s2, sec) -> {
                    p.igniteForSeconds((float) sec.checkDouble());
                    return Constants.NIL;
                });
                case "clear_effects" -> LibFunction.create((st, s2) -> {
                    p.removeAllEffects();
                    return Constants.NIL;
                });
                case "add_stage" -> LibFunction.create((st, s2, stageVal) -> {
                    String stage = LuaUtf8.checkString(stageVal);
                    boolean added = LuaCoreMod.get().runtime().stageStore().add(p.getUUID(), stage);
                    if (added && p instanceof ServerPlayer sp) {
                        PlatformServices.INSTANCE.syncStagesToPlayer(sp, LuaCoreMod.get().runtime().stageStore().getAll(sp.getUUID()));
                        LuaTable payload = new LuaTable();
                        payload.rawset("player", wrapPlayer(sp));
                        payload.rawset("stage", LuaUtf8.toLua(stage));
                        LuaCoreMod.get().runtime().dispatchLuaEvent("player.stage_added", stage, false, payload);
                    }
                    return ValueFactory.valueOf(added);
                });
                case "remove_stage" -> LibFunction.create((st, s2, stageVal) -> {
                    String stage = LuaUtf8.checkString(stageVal);
                    boolean removed = LuaCoreMod.get().runtime().stageStore().remove(p.getUUID(), stage);
                    if (removed && p instanceof ServerPlayer sp) {
                        PlatformServices.INSTANCE.syncStagesToPlayer(sp, LuaCoreMod.get().runtime().stageStore().getAll(sp.getUUID()));
                        LuaTable payload = new LuaTable();
                        payload.rawset("player", wrapPlayer(sp));
                        payload.rawset("stage", LuaUtf8.toLua(stage));
                        LuaCoreMod.get().runtime().dispatchLuaEvent("player.stage_removed", stage, false, payload);
                    }
                    return ValueFactory.valueOf(removed);
                });
                case "has_curio", "has_trinket" -> LibFunction.create((st, s2, idVal) ->
                        ValueFactory.valueOf(PlatformServices.INSTANCE.hasEquippedAccessory(p, LuaUtf8.checkString(idVal))));
                case "count_curio", "count_trinket" -> LibFunction.create((st, s2, idVal) ->
                        ValueFactory.valueOf(PlatformServices.INSTANCE.countEquippedAccessory(p, LuaUtf8.checkString(idVal))));
                case "get_curios", "get_trinkets" -> LibFunction.createV((st, args) -> {
                    LuaTable out = new LuaTable();
                    String slot = args.count() >= 2 && !args.arg(2).isNil() ? LuaUtf8.checkString(args.arg(2)) : null;
                    int idx = 1;
                    for (ItemStack acc : PlatformServices.INSTANCE.getEquippedAccessories(p, slot)) {
                        out.rawset(idx++, ItemBridge.wrapItemStack(acc));
                    }
                    return out;
                });
                case "has_stage" -> LibFunction.create((st, s2, stageVal) ->
                        ValueFactory.valueOf(LuaCoreMod.get().runtime().stageStore().has(p.getUUID(), LuaUtf8.checkString(stageVal))));
                case "send_data" -> LibFunction.create((st, s2, channelVal, dataVal) -> {
                    String ch = LuaUtf8.checkString(channelVal);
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
                        HudWidgetSpec widget = parseHudWidget(LuaUtf8.checkString(idVal), specVal.checkTable());
                        PlatformServices.INSTANCE.syncHudToPlayer(sp, List.of(widget), false);
                    }
                    return Constants.NIL;
                });
                case "hud_remove" -> LibFunction.create((st, s2, idVal) -> {
                    if (p instanceof ServerPlayer sp) {
                        HudWidgetSpec hide = new HudWidgetSpec(
                                LuaUtf8.checkString(idVal), "rect", false,
                                0f, 0f, 0f, 0f, 0f, "left", "top", "ingame",
                                0, 0, "", 1f, false, false, "", "", 0f, 0, 0f, 0f, false);
                        PlatformServices.INSTANCE.syncHudToPlayer(sp, List.of(hide), false);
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
                        String menuId = LuaUtf8.checkString(args.arg(2));
                        BlockPos bp = args.count() >= 3 && args.arg(3) instanceof LuaUserdata ud && ud.toUserdata() instanceof BlockPos pos
                                ? pos : sp.blockPosition();
                        PlatformServices.INSTANCE.openDynamicMenu(sp, menuId, bp);
                    }
                    return Constants.NIL;
                });
                case "run_command" -> LibFunction.create((st, s2, cmdVal) -> {
                    if (p instanceof ServerPlayer sp && sp.getServer() != null) {
                        sp.getServer().getCommands().performPrefixedCommand(sp.createCommandSourceStack(), LuaUtf8.checkString(cmdVal));
                    }
                    return Constants.NIL;
                });
                case "play_sound" -> LibFunction.createV((st, args) -> {
                    ResourceLocation rl = LuaCoreConstants.parseId(LuaUtf8.checkString(args.arg(2)));
                    SoundEvent sound = BuiltInRegistries.SOUND_EVENT.containsKey(rl)
                            ? BuiltInRegistries.SOUND_EVENT.get(rl)
                            : SoundEvent.createVariableRangeEvent(rl);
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
                case "shoot_projectile" -> LibFunction.createV((st, args) -> {
                    String projId = LuaUtf8.checkString(args.arg(2));
                    float speed = (float) args.arg(3).optDouble(0.0);
                    LuaCoreProjectileEntity proj = LuaCoreProjectileEntity.launch(
                            p.level(), p, projId, p.getEyePosition(), p.getLookAngle(), speed);
                    return proj != null ? wrapEntity(proj) : Constants.NIL;
                });
                case "add_effect" -> LibFunction.createV((st, args) -> {
                    ResourceLocation rl = LuaCoreConstants.parseId(LuaUtf8.checkString(args.arg(2)));
                    int dur = args.arg(3).optInteger(100);
                    int amp = args.arg(4).optInteger(0);
                    BuiltInRegistries.MOB_EFFECT.getHolder(rl).ifPresent(h ->
                            p.addEffect(new MobEffectInstance(h, dur, amp)));
                    return Constants.NIL;
                });
                case "set_velocity" -> LibFunction.createV((st, args) -> {
                    p.setDeltaMovement(args.arg(2).checkDouble(), args.arg(3).checkDouble(), args.arg(4).checkDouble());
                    p.hurtMarked = true;
                    return Constants.NIL;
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
            return switch (LuaUtf8.checkString(keyVal)) {
                case "tick_count" -> ValueFactory.valueOf(srv.getTickCount());
                case "data" -> NbtBridge.wrapCompound(serverData(), WorldBridge::markPersistentDirty);
                case "players" -> {
                    // Callable 1-indexed table: supports BOTH `server:players()` / `server.players()` AND `#server.players` / `ipairs(server.players)`!
                    LuaTable out = new LuaTable();
                    int i = 1;
                    if (srv.getPlayerList() != null) {
                        for (ServerPlayer sp : srv.getPlayerList().getPlayers()) {
                            out.rawset(i++, wrapPlayer(sp));
                        }
                    }
                    LuaTable listMt = new LuaTable();
                    listMt.rawset("__call", LibFunction.createV((st, args) -> out));
                    out.setMetatable(s, listMt);
                    yield out;
                }
                case "tell_all" -> LibFunction.create((st, s2, msg) -> {
                    if (srv.getPlayerList() != null) {
                        srv.getPlayerList().broadcastSystemMessage(TextBridge.fromLua(msg), false);
                    }
                    return Constants.NIL;
                });
                case "run_command" -> LibFunction.create((st, s2, cmd) -> {
                    srv.getCommands().performPrefixedCommand(srv.createCommandSourceStack(), LuaUtf8.checkString(cmd));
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
        float w = LuaValueCodec.optFloat(tbl, "w", LuaValueCodec.optFloat(tbl, "width", 64f));
        float h = LuaValueCodec.optFloat(tbl, "h", LuaValueCodec.optFloat(tbl, "height", 16f));
        int maxW = LuaValueCodec.optInt(tbl, "max_width", 0);
        if (maxW <= 0 && LuaValueCodec.optBool(tbl, "word_wrap", false)) {
            maxW = Math.max(40, Math.round(w));
        }
        return new HudWidgetSpec(
                id,
                LuaValueCodec.optString(tbl, "type", "rect"),
                LuaValueCodec.optBool(tbl, "visible", true),
                LuaValueCodec.optFloat(tbl, "x", 0f),
                LuaValueCodec.optFloat(tbl, "y", 0f),
                LuaValueCodec.optFloat(tbl, "z", 0f),
                w,
                h,
                LuaValueCodec.optString(tbl, "align_x", "left"),
                LuaValueCodec.optString(tbl, "align_y", "top"),
                LuaValueCodec.optString(tbl, "draw", LuaValueCodec.optString(tbl, "layer", "ingame")),
                TextBridge.parseColorInt(LuaValueCodec.optString(tbl, "color", "#FFFFFFFF"), 0xFFFFFFFF),
                TextBridge.parseColorInt(LuaValueCodec.optString(tbl, "color_bottom", "#FF000000"), 0xFF000000),
                LuaValueCodec.optString(tbl, "text", ""),
                LuaValueCodec.optFloat(tbl, "scale", 1.0f),
                LuaValueCodec.optBool(tbl, "shadow", true),
                LuaValueCodec.optBool(tbl, "centered", false),
                LuaValueCodec.optString(tbl, "item", ""),
                LuaValueCodec.optString(tbl, "texture", ""),
                LuaValueCodec.optFloat(tbl, "progress", 1.0f),
                maxW,
                LuaValueCodec.optFloat(tbl, "width_pct", LuaValueCodec.optFloat(tbl, "w_pct", 0f)),
                LuaValueCodec.optFloat(tbl, "height_pct", LuaValueCodec.optFloat(tbl, "h_pct", 0f)),
                LuaValueCodec.optBool(tbl, "shimmer", false)
        );
    }

    private static LuaUserdata wrapPlayerInventory(Player player) {
        LuaTable mt = new LuaTable();
        mt.rawset("__index", LibFunction.create((s, self, keyVal) -> {
            Player p = (Player) ((LuaUserdata) self).toUserdata();
            var inv = p.getInventory();
            return switch (LuaUtf8.checkString(keyVal)) {
                case "size" -> ValueFactory.valueOf(inv.getContainerSize());
                case "selected_slot" -> ValueFactory.valueOf(inv.selected);
                case "get_item" -> LibFunction.create((st, s2, slotVal) -> {
                    int idx = slotVal.checkInteger();
                    if (idx < 0 || idx >= inv.getContainerSize()) return Constants.NIL;
                    return ItemBridge.wrapItemStack(inv.getItem(idx));
                });
                case "set_item" -> LibFunction.create((st, s2, slotVal, itemVal) -> {
                    int idx = slotVal.checkInteger();
                    if (idx >= 0 && idx < inv.getContainerSize()) {
                        inv.setItem(idx, ItemBridge.toItemStack(itemVal));
                        inv.setChanged();
                        return Constants.TRUE;
                    }
                    return Constants.FALSE;
                });
                case "has", "has_item" -> LibFunction.createV((st, args) -> {
                    IngredientSpec spec = IngredientSpec.parse(LuaUtf8.checkString(args.arg(2)));
                    int minCount = args.count() >= 3 ? Math.max(1, args.arg(3).optInteger(1)) : 1;
                    return ValueFactory.valueOf(countPlayerItems(p, spec) >= minCount);
                });
                case "count", "count_item" -> LibFunction.create((st, s2, specVal) ->
                        ValueFactory.valueOf(countPlayerItems(p, IngredientSpec.parse(LuaUtf8.checkString(specVal)))));
                case "remove", "remove_item" -> LibFunction.createV((st, args) -> {
                    IngredientSpec spec = IngredientSpec.parse(LuaUtf8.checkString(args.arg(2)));
                    int maxRemove = args.count() >= 3 ? Math.max(1, args.arg(3).optInteger(1)) : 1;
                    return ValueFactory.valueOf(removePlayerItems(p, spec, maxRemove));
                });
                case "items" -> LibFunction.create((st, s2) -> {
                    LuaTable out = new LuaTable();
                    int k = 1;
                    for (int i = 0; i < inv.getContainerSize(); i++) {
                        ItemStack stack = inv.getItem(i);
                        if (!stack.isEmpty()) out.rawset(k++, ItemBridge.wrapItemStack(stack));
                    }
                    return out;
                });
                default -> Constants.NIL;
            };
        }));
        return ValueFactory.userdataOf(player, mt);
    }

    private static int countPlayerItems(Player player, IngredientSpec spec) {
        int total = 0;
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (!st.isEmpty() && ItemBridge.matchesIngredient(spec, st)) {
                total += st.getCount();
            }
        }
        return total;
    }

    private static int removePlayerItems(Player player, IngredientSpec spec, int maxRemove) {
        int remaining = maxRemove;
        int removed = 0;
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize() && remaining > 0; i++) {
            ItemStack st = inv.getItem(i);
            if (!st.isEmpty() && ItemBridge.matchesIngredient(spec, st)) {
                int take = Math.min(remaining, st.getCount());
                st.shrink(take);
                if (st.isEmpty()) inv.setItem(i, ItemStack.EMPTY);
                remaining -= take;
                removed += take;
            }
        }
        if (removed > 0) inv.setChanged();
        return removed;
    }

    private static double computeDistanceTo(Entity e, Varargs args) throws LuaError {
        if (args.count() >= 4 && args.arg(2).isNumber() && args.arg(3).isNumber() && args.arg(4).isNumber()) {
            double dx = e.getX() - args.arg(2).checkDouble();
            double dy = e.getY() - args.arg(3).checkDouble();
            double dz = e.getZ() - args.arg(4).checkDouble();
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
        if (args.count() >= 2 && args.arg(2) instanceof LuaUserdata ud) {
            Object raw = ud.toUserdata();
            if (raw instanceof Entity other) {
                return e.distanceTo(other);
            }
            if (raw instanceof BlockPos bp) {
                double dx = e.getX() - (bp.getX() + 0.5);
                double dy = e.getY() - (bp.getY() + 0.5);
                double dz = e.getZ() - (bp.getZ() + 0.5);
                return Math.sqrt(dx * dx + dy * dy + dz * dz);
            }
        }
        return -1.0;
    }

    @Nullable
    public static Entity spawnAnyEntity(ServerLevel sl, String rawId, double x, double y, double z) {
        String norm = ItemSpec.normalizeId(rawId);
        ResourceLocation rl = LuaCoreConstants.parseId(norm);
        Entity entity = null;

        if (BuiltInRegistries.ENTITY_TYPE.containsKey(rl)) {
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(rl);
            entity = type.create(sl);
            if (entity instanceof LuaCoreEntityBase lcb) {
                lcb.setLogicalEntityId(norm);
            }
        } else {
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            if (mod != null) {
                Optional<ContentDefinition.EntityDef> defOpt = mod.contentManager().getEntityDef(norm);
                if (defOpt.isPresent()) {
                    ContentDefinition.EntityDef def = defOpt.get();
                    EntityType<?> carrier = LuaCoreDataComponents.carrierEntityFor(def.carrierKey());
                    if (carrier != null) {
                        entity = carrier.create(sl);
                        if (entity instanceof LuaCoreEntityBase lcb) {
                            lcb.setLogicalEntityId(def.id());
                        }
                    }
                }
            }
        }
        if (entity != null) {
            entity.moveTo(x, y, z, 0, 0);
            sl.addFreshEntity(entity);
        }
        return entity;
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
