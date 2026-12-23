package com.luacore.mc.bridge;

import com.luacore.runtime.vm.LuaUtf8;
import com.luacore.runtime.vm.LuaValueCodec;
import net.minecraft.nbt.*;
import org.jetbrains.annotations.Nullable;
import org.squiddev.cobalt.*;
import org.squiddev.cobalt.function.LibFunction;

import java.util.UUID;

/**
 * Bidirectional NBT CompoundTag <-> Lua bridge with live __index / __newindex metatable access!
 *
 * Restores ergonomic persistentData property syntax (`player.data.first_join = true`) in MC 1.21.1
 * (which KubeJS 7 lost), while ALSO supporting strongly-typed `luacore.nbt.*` values, automatic
 * write-back callbacks (for SavedData & ItemStack CustomData!), and full UTF-8 strings!
 */
public final class NbtBridge {
    private NbtBridge() {}

    public static LuaUserdata wrapCompound(CompoundTag tag) {
        return wrapCompound(tag, null);
    }

    public static LuaUserdata wrapCompound(CompoundTag tag, @Nullable Runnable onMutated) {
        LuaTable mt = new LuaTable();
        mt.rawset("__index", LibFunction.create((LuaState state, LuaValue self, LuaValue keyVal) -> {
            CompoundTag compound = (CompoundTag) ((LuaUserdata) self).toUserdata();
            String key = LuaUtf8.checkString(keyVal);
            return switch (key) {
                case "has" -> LibFunction.create((s, s2, k) -> ValueFactory.valueOf(compound.contains(LuaUtf8.checkString(k))));
                case "remove" -> LibFunction.create((s, s2, k) -> {
                    compound.remove(LuaUtf8.checkString(k));
                    if (onMutated != null) onMutated.run();
                    return Constants.NIL;
                });
                case "keys" -> LibFunction.create((s, s2) -> {
                    LuaTable out = new LuaTable();
                    int i = 1;
                    for (String k : compound.getAllKeys()) out.rawset(i++, LuaUtf8.toLua(k));
                    return out;
                });
                case "size" -> LibFunction.create((s, s2) -> ValueFactory.valueOf(compound.size()));
                case "is_empty" -> LibFunction.create((s, s2) -> ValueFactory.valueOf(compound.isEmpty()));
                case "copy" -> LibFunction.create((s, s2) -> wrapCompound(compound.copy()));
                case "to_table" -> LibFunction.create((s, s2) -> tagToLua(compound));
                case "to_snbt" -> LibFunction.create((s, s2) -> LuaUtf8.toLua(compound.getAsString()));
                default -> {
                    Tag child = compound.get(key);
                    if (child == null) yield Constants.NIL;
                    if (child instanceof CompoundTag nested) yield wrapCompound(nested, onMutated);
                    yield tagToLua(child);
                }
            };
        }));

        mt.rawset("__newindex", LibFunction.create((LuaState state, LuaValue self, LuaValue keyVal, LuaValue val) -> {
            CompoundTag compound = (CompoundTag) ((LuaUserdata) self).toUserdata();
            String key = LuaUtf8.checkString(keyVal);
            if (val.isNil()) {
                compound.remove(key);
            } else {
                compound.put(key, luaToTag(val));
            }
            if (onMutated != null) onMutated.run();
            return Constants.NIL;
        }));

        mt.rawset("__tostring", LibFunction.create((state, self) -> {
            CompoundTag compound = (CompoundTag) ((LuaUserdata) self).toUserdata();
            return LuaUtf8.toLua(compound.getAsString());
        }));

        return ValueFactory.userdataOf(tag, mt);
    }

    public static Tag luaToTag(LuaValue value) throws LuaError {
        if (value == null || value.isNil()) {
            return EndTag.INSTANCE;
        }
        if (value instanceof LuaUserdata ud) {
            Object raw = ud.toUserdata();
            if (raw instanceof Tag existing) {
                return existing.copy();
            }
            if (raw instanceof LuaValueCodec.NbtTypedValue typed) {
                return switch (typed.kind()) {
                    case BYTE -> ByteTag.valueOf((Byte) typed.value());
                    case SHORT -> ShortTag.valueOf((Short) typed.value());
                    case INT -> IntTag.valueOf((Integer) typed.value());
                    case LONG -> LongTag.valueOf((Long) typed.value());
                    case FLOAT -> FloatTag.valueOf((Float) typed.value());
                    case DOUBLE -> DoubleTag.valueOf((Double) typed.value());
                    case BYTE_ARRAY -> new ByteArrayTag((byte[]) typed.value());
                    case INT_ARRAY -> new IntArrayTag((int[]) typed.value());
                    case LONG_ARRAY -> new LongArrayTag((long[]) typed.value());
                    case UUID -> NbtUtils.createUUID((UUID) typed.value());
                };
            }
        }
        return switch (value.type()) {
            case Constants.TBOOLEAN -> ByteTag.valueOf(value.toBoolean());
            case Constants.TINT -> IntTag.valueOf(value.toInteger());
            case Constants.TNUMBER -> {
                double d = value.toDouble();
                if (Double.isFinite(d) && d == Math.rint(d) && d >= Integer.MIN_VALUE && d <= Integer.MAX_VALUE) {
                    yield IntTag.valueOf((int) d);
                }
                yield DoubleTag.valueOf(d);
            }
            case Constants.TSTRING -> StringTag.valueOf(LuaUtf8.toJava(value));
            case Constants.TTABLE -> {
                LuaTable tbl = (LuaTable) value;
                if (LuaValueCodec.isSequentialArray(tbl)) {
                    ListTag list = new ListTag();
                    int len = tbl.length();
                    for (int i = 1; i <= len; i++) {
                        list.add(luaToTag(tbl.rawget(i)));
                    }
                    yield list;
                }
                CompoundTag tag = new CompoundTag();
                LuaValue k = Constants.NIL;
                while (true) {
                    Varargs next = tbl.next(k);
                    k = next.first();
                    if (k.isNil()) break;
                    tag.put(LuaUtf8.toJava(k), luaToTag(next.arg(2)));
                }
                yield tag;
            }
            default -> StringTag.valueOf(LuaUtf8.formatValue(value));
        };
    }

    public static CompoundTag luaTableToCompound(LuaValue value) throws LuaError {
        if (value instanceof LuaUserdata ud && ud.toUserdata() instanceof CompoundTag existing) {
            return existing.copy();
        }
        Tag tag = luaToTag(value);
        if (tag instanceof CompoundTag ct) {
            return ct;
        }
        CompoundTag wrapper = new CompoundTag();
        wrapper.put("value", tag);
        return wrapper;
    }

    public static LuaValue tagToLua(Tag tag) throws LuaError {
        if (tag == null) return Constants.NIL;
        if (tag instanceof ByteTag b) return ValueFactory.valueOf(b.getAsByte() != 0);
        if (tag instanceof NumericTag n) return ValueFactory.valueOf(n.getAsDouble());
        if (tag instanceof StringTag s) return LuaUtf8.toLua(s.getAsString());
        if (tag instanceof ByteArrayTag ba) {
            LuaTable t = new LuaTable();
            byte[] arr = ba.getAsByteArray();
            for (int i = 0; i < arr.length; i++) t.rawset(i + 1, ValueFactory.valueOf(arr[i]));
            return t;
        }
        if (tag instanceof IntArrayTag ia) {
            LuaTable t = new LuaTable();
            int[] arr = ia.getAsIntArray();
            for (int i = 0; i < arr.length; i++) t.rawset(i + 1, ValueFactory.valueOf(arr[i]));
            return t;
        }
        if (tag instanceof LongArrayTag la) {
            LuaTable t = new LuaTable();
            long[] arr = la.getAsLongArray();
            for (int i = 0; i < arr.length; i++) t.rawset(i + 1, ValueFactory.valueOf((double) arr[i]));
            return t;
        }
        if (tag instanceof ListTag list) {
            LuaTable t = new LuaTable();
            for (int i = 0; i < list.size(); i++) t.rawset(i + 1, tagToLua(list.get(i)));
            return t;
        }
        if (tag instanceof CompoundTag ct) {
            LuaTable t = new LuaTable();
            for (String key : ct.getAllKeys()) {
                t.rawset(LuaUtf8.toLua(key), tagToLua(ct.get(key)));
            }
            return t;
        }
        return LuaUtf8.toLua(tag.getAsString());
    }
}
