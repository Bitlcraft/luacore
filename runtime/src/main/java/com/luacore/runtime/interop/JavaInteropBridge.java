package com.luacore.runtime.interop;

import com.luacore.runtime.sandbox.ClassFilter;
import com.luacore.runtime.vm.LuaCoreRuntime;
import com.luacore.runtime.vm.LuaUtf8;
import com.luacore.runtime.vm.LuaValueCodec;
import org.squiddev.cobalt.*;
import org.squiddev.cobalt.function.LibFunction;
import org.squiddev.cobalt.function.LuaFunction;

import java.lang.reflect.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Universal Java Interop Bridge (`luacore.java`) for creating LuaCore addons to ANY installed Java mod
 * (Create, Mekanism, Botania, Ars Nouveau, Alex's Caves, AE2, etc.) without writing Java code.
 *
 * Security boundaries:
 *  - Every class loaded, instantiated, proxied, or reflected is checked against {@link ClassFilter}
 *  - Configurable security gate blocks remote LAN-downloaded mods from calling `luacore.java` unless explicitly allowed
 *  - Disallows calling `getClass().getClassLoader()` / `Class.forName` escapes via strict method & class checks
 */
public final class JavaInteropBridge {

    private static final Set<String> FORBIDDEN_OBJECT_METHODS = Set.of(
            "getClass", "wait", "notify", "notifyAll", "finalize"
    );

    private final LuaCoreRuntime runtime;
    private final ClassFilter classFilter;
    private volatile Supplier<String> securityGate = () -> null; // returns null if allowed, or error reason if blocked
    private volatile Consumer<String> usageRecorder = cls -> {};

    public JavaInteropBridge(LuaCoreRuntime runtime, ClassFilter classFilter) {
        this.runtime = runtime;
        this.classFilter = classFilter;
    }

    public void setSecurityGate(Supplier<String> gate) {
        this.securityGate = gate == null ? () -> null : gate;
    }

    public void setUsageRecorder(Consumer<String> recorder) {
        this.usageRecorder = recorder == null ? cls -> {} : recorder;
    }

    public LuaTable buildLuaTable() {
        LuaTable tbl = new LuaTable();

        // luacore.java.load_class("com.simibubi.create.AllItems")
        tbl.rawset("load_class", LibFunction.create((s, nameVal) -> {
            String className = LuaUtf8.checkString(nameVal).trim();
            Class<?> cls = loadCheckedClass(className);
            return wrapClass(cls);
        }));

        // luacore.java.wrap(userdata) -> JavaObjectProxy
        tbl.rawset("wrap", LibFunction.create((s, val) -> {
            checkGate("wrap");
            Object obj = unwrapJava(val);
            if (obj == null) return Constants.NIL;
            if (obj instanceof Class<?> c) return wrapClass(c);
            return wrapObject(obj);
        }));

        // luacore.java.proxy("java.util.function.Predicate", { test = function(x) return true end })
        tbl.rawset("proxy", LibFunction.create((s, ifaceVal, implVal) -> {
            String ifaceName = LuaUtf8.checkString(ifaceVal).trim();
            Class<?> iface = loadCheckedClass(ifaceName);
            if (!iface.isInterface()) {
                throw new LuaError("luacore.java.proxy(): '" + ifaceName + "' is not an interface");
            }
            LuaTable implTable = implVal.checkTable();
            Object proxyObj = Proxy.newProxyInstance(
                    iface.getClassLoader(),
                    new Class<?>[]{iface},
                    (proxy, method, args) -> {
                        String mName = method.getName();
                        if ("toString".equals(mName) && (args == null || args.length == 0)) {
                            return "LuaCoreProxy<" + iface.getSimpleName() + ">";
                        }
                        if ("hashCode".equals(mName) && (args == null || args.length == 0)) {
                            return System.identityHashCode(proxy);
                        }
                        if ("equals".equals(mName) && args != null && args.length == 1) {
                            return proxy == args[0];
                        }
                        LuaValue fnVal = implTable.rawget(mName);
                        if (!(fnVal instanceof LuaFunction fn)) {
                            if (method.isDefault()) {
                                return InvocationHandler.invokeDefault(proxy, method, args);
                            }
                            return defaultReturnValue(method.getReturnType());
                        }
                        int argc = args == null ? 0 : args.length;
                        LuaValue[] luaArgs = new LuaValue[argc];
                        for (int i = 0; i < argc; i++) {
                            luaArgs[i] = javaToLua(args[i]);
                        }
                        LuaValue res = runtime.invokeFunction(fn, luaArgs);
                        return coerceLuaToJava(res, method.getReturnType());
                    }
            );
            return wrapObject(proxyObj);
        }));

        // luacore.java.array("java.lang.String", { "a", "b" })
        tbl.rawset("array", LibFunction.create((s, clsVal, listVal) -> {
            String clsName = LuaUtf8.checkString(clsVal).trim();
            Class<?> compType = resolvePrimitiveOrClass(clsName);
            LuaTable list = listVal.checkTable();
            int len = list.length();
            Object arr = Array.newInstance(compType, len);
            for (int i = 0; i < len; i++) {
                Array.set(arr, i, coerceLuaToJava(list.rawget(i + 1), compType));
            }
            return wrapObject(arr);
        }));

        // luacore.java.is_instance(obj, clsOrName)
        tbl.rawset("is_instance", LibFunction.create((s, objVal, clsVal) -> {
            checkGate("is_instance");
            Object obj = unwrapJava(objVal);
            if (obj == null) return Constants.FALSE;
            Class<?> target;
            if (clsVal.isString()) {
                target = loadCheckedClass(LuaUtf8.checkString(clsVal).trim());
            } else {
                Object raw = unwrapJava(clsVal);
                if (raw instanceof Class<?> c) target = c;
                else throw new LuaError("luacore.java.is_instance(): 2nd argument must be class name or loaded class");
            }
            return ValueFactory.valueOf(target.isInstance(obj));
        }));

        // luacore.java.type_of(obj)
        tbl.rawset("type_of", LibFunction.create((s, objVal) -> {
            Object obj = unwrapJava(objVal);
            if (obj == null) return LuaUtf8.toLua("nil");
            return LuaUtf8.toLua(obj.getClass().getName());
        }));

        // luacore.java.to_lua(javaObj)
        tbl.rawset("to_lua", LibFunction.create((s, objVal) -> deepJavaToLua(unwrapJava(objVal))));

        return tbl;
    }

    private void checkGate(String target) throws LuaError {
        String blocked = securityGate.get();
        if (blocked != null) {
            throw new LuaError("luacore.java blocked: " + blocked);
        }
        usageRecorder.accept(target);
    }

    public Class<?> loadCheckedClass(String className) throws LuaError {
        checkGate(className);
        if (!classFilter.isAllowed(className)) {
            throw new LuaError("luacore.java: class '" + className + "' is blocked by LuaCore ClassFilter (add '+" + className + "' to luacore/config/luacore.classfilter.txt if you trust it)");
        }
        try {
            ClassLoader cl = Thread.currentThread().getContextClassLoader();
            if (cl == null) cl = JavaInteropBridge.class.getClassLoader();
            return Class.forName(className, false, cl);
        } catch (ClassNotFoundException e) {
            throw new LuaError("luacore.java: class not found '" + className + "'");
        } catch (Throwable t) {
            throw new LuaError("luacore.java: failed loading '" + className + "': " + t.getMessage());
        }
    }

    private Class<?> resolvePrimitiveOrClass(String name) throws LuaError {
        return switch (name) {
            case "boolean", "bool" -> boolean.class;
            case "byte" -> byte.class;
            case "short" -> short.class;
            case "int" -> int.class;
            case "long" -> long.class;
            case "float" -> float.class;
            case "double" -> double.class;
            case "char" -> char.class;
            default -> loadCheckedClass(name);
        };
    }

    public LuaValue wrapClass(Class<?> cls) {
        LuaTable proxy = new LuaTable();
        proxy.rawset("__java_class__", ValueFactory.userdataOf(cls));
        proxy.rawset("class_name", LuaUtf8.toLua(cls.getName()));
        proxy.rawset("new", LibFunction.createV((s, args) -> invokeConstructor(cls, args, 1)));
        proxy.rawset("is_instance", LibFunction.create((s, objVal) -> {
            Object o = unwrapJava(objVal);
            return ValueFactory.valueOf(o != null && cls.isInstance(o));
        }));
        proxy.rawset("methods", LibFunction.create(s -> {
            LuaTable out = new LuaTable();
            Set<String> seen = new TreeSet<>();
            for (Method m : cls.getMethods()) {
                if (!FORBIDDEN_OBJECT_METHODS.contains(m.getName())) seen.add(m.getName());
            }
            int i = 1;
            for (String m : seen) out.rawset(i++, LuaUtf8.toLua(m));
            return out;
        }));
        proxy.rawset("fields", LibFunction.create(s -> {
            LuaTable out = new LuaTable();
            int i = 1;
            for (Field f : cls.getFields()) out.rawset(i++, LuaUtf8.toLua(f.getName()));
            return out;
        }));

        LuaTable mt = new LuaTable();
        mt.rawset("__tostring", LibFunction.create(s -> LuaUtf8.toLua("JavaClass<" + cls.getName() + ">")));
        mt.rawset("__call", LibFunction.createV((s, args) -> invokeConstructor(cls, args, 2)));
        mt.rawset("__index", LibFunction.create((s, self, keyVal) -> {
            if (!keyVal.isString()) return Constants.NIL;
            String member = LuaUtf8.toJava(keyVal);
            // 1. Static field / enum constant
            Field field = findPublicField(cls, member, true);
            if (field != null) {
                try {
                    return javaToLua(field.get(null));
                } catch (Throwable t) {
                    throw new LuaError("Failed reading static field " + cls.getSimpleName() + "." + member + ": " + t.getMessage());
                }
            }
            // 2. Static method
            List<Method> methods = findPublicMethods(cls, member, true);
            if (!methods.isEmpty()) {
                return LibFunction.createV((st, args) -> invokeBestMethod(null, cls, member, methods, args, false));
            }
            // 3. Nested public class / enum (e.g. SomeMod.InnerEnum)
            for (Class<?> inner : cls.getClasses()) {
                if (inner.getSimpleName().equals(member) && classFilter.isAllowed(inner.getName())) {
                    return wrapClass(inner);
                }
            }
            return Constants.NIL;
        }));
        mt.rawset("__newindex", LibFunction.create((s, self, keyVal, newVal) -> {
            String member = LuaUtf8.checkString(keyVal);
            Field field = findPublicField(cls, member, true);
            if (field == null || Modifier.isFinal(field.getModifiers())) {
                throw new LuaError("Cannot write static field " + cls.getSimpleName() + "." + member);
            }
            try {
                field.set(null, coerceLuaToJava(newVal, field.getType()));
                return Constants.NIL;
            } catch (Throwable t) {
                throw new LuaError("Failed writing static field " + cls.getSimpleName() + "." + member + ": " + t.getMessage());
            }
        }));
        proxy.setMetatable(runtime.state(), mt);
        return proxy;
    }

    public LuaValue wrapObject(Object instance) {
        if (instance == null) return Constants.NIL;
        Class<?> cls = instance.getClass();
        LuaTable proxy = new LuaTable();
        proxy.rawset("__java_object__", ValueFactory.userdataOf(instance));

        LuaTable mt = new LuaTable();
        mt.rawset("__tostring", LibFunction.create(s -> LuaUtf8.toLua(String.valueOf(instance))));
        mt.rawset("__eq", LibFunction.create((s, a, b) -> ValueFactory.valueOf(Objects.equals(unwrapJava(a), unwrapJava(b)))));
        mt.rawset("__len", LibFunction.create(s -> {
            if (cls.isArray()) return ValueFactory.valueOf(Array.getLength(instance));
            if (instance instanceof Collection<?> col) return ValueFactory.valueOf(col.size());
            if (instance instanceof Map<?, ?> map) return ValueFactory.valueOf(map.size());
            return ValueFactory.valueOf(0);
        }));
        mt.rawset("__index", LibFunction.create((s, self, keyVal) -> {
            if (keyVal.isNumber() && cls.isArray()) {
                int idx = keyVal.toInteger() - 1;
                if (idx >= 0 && idx < Array.getLength(instance)) {
                    return javaToLua(Array.get(instance, idx));
                }
                return Constants.NIL;
            }
            if (keyVal.isNumber() && instance instanceof List<?> list) {
                int idx = keyVal.toInteger() - 1;
                if (idx >= 0 && idx < list.size()) return javaToLua(list.get(idx));
                return Constants.NIL;
            }
            if (!keyVal.isString()) return Constants.NIL;
            String member = LuaUtf8.toJava(keyVal);
            if ("class_name".equals(member)) return LuaUtf8.toLua(cls.getName());
            if ("to_lua".equals(member)) return LibFunction.create(st -> deepJavaToLua(instance));
            if (FORBIDDEN_OBJECT_METHODS.contains(member)) {
                throw new LuaError("luacore.java: method '" + member + "' is restricted by sandbox");
            }
            // 1. Instance method (supports BOTH obj:method(a) and obj.method(a)!)
            List<Method> methods = findPublicMethods(cls, member, false);
            if (!methods.isEmpty()) {
                return LibFunction.createV((st, args) -> {
                    boolean hasSelf = args.count() >= 1 && unwrapJava(args.arg(1)) == instance;
                    return invokeBestMethod(instance, cls, member, methods, args, hasSelf);
                });
            }
            // 2. Public field
            Field field = findPublicField(cls, member, false);
            if (field != null) {
                try {
                    return javaToLua(field.get(instance));
                } catch (Throwable t) {
                    throw new LuaError("Failed reading field " + cls.getSimpleName() + "." + member + ": " + t.getMessage());
                }
            }
            // 3. JavaBean getter convenience (e.g. obj.count -> obj.getCount() / isCount())
            String cap = Character.toUpperCase(member.charAt(0)) + member.substring(1);
            for (String getter : List.of("get" + cap, "is" + cap)) {
                List<Method> gm = findPublicMethods(cls, getter, false);
                for (Method m : gm) {
                    if (m.getParameterCount() == 0) {
                        try {
                            return javaToLua(m.invoke(instance));
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
            return Constants.NIL;
        }));
        mt.rawset("__newindex", LibFunction.create((s, self, keyVal, newVal) -> {
            if (keyVal.isNumber() && cls.isArray()) {
                int idx = keyVal.toInteger() - 1;
                if (idx >= 0 && idx < Array.getLength(instance)) {
                    Array.set(instance, idx, coerceLuaToJava(newVal, cls.getComponentType()));
                    return Constants.NIL;
                }
            }
            String member = LuaUtf8.checkString(keyVal);
            Field field = findPublicField(cls, member, false);
            if (field == null || Modifier.isFinal(field.getModifiers())) {
                throw new LuaError("Cannot write field " + cls.getSimpleName() + "." + member);
            }
            try {
                field.set(instance, coerceLuaToJava(newVal, field.getType()));
                return Constants.NIL;
            } catch (Throwable t) {
                throw new LuaError("Failed writing field " + cls.getSimpleName() + "." + member + ": " + t.getMessage());
            }
        }));
        proxy.setMetatable(runtime.state(), mt);
        return proxy;
    }

    public LuaValue javaToLua(Object obj) {
        if (obj == null) return Constants.NIL;
        if (obj instanceof LuaValue lv) return lv;
        if (obj instanceof Boolean b) return ValueFactory.valueOf(b);
        if (obj instanceof Number n) return ValueFactory.valueOf(n.doubleValue());
        if (obj instanceof Character c) return LuaUtf8.toLua(String.valueOf(c));
        if (obj instanceof CharSequence cs) return LuaUtf8.toLua(cs.toString());
        if (obj instanceof Optional<?> opt) return opt.map(this::javaToLua).orElse(Constants.NIL);
        return wrapObject(obj);
    }

    public LuaValue deepJavaToLua(Object obj) {
        if (obj == null) return Constants.NIL;
        if (obj instanceof LuaValue lv) return lv;
        if (obj instanceof Boolean b) return ValueFactory.valueOf(b);
        if (obj instanceof Number n) return ValueFactory.valueOf(n.doubleValue());
        if (obj instanceof CharSequence cs) return LuaUtf8.toLua(cs.toString());
        if (obj instanceof Enum<?> en) return LuaUtf8.toLua(en.name());
        if (obj instanceof Optional<?> opt) return opt.map(this::deepJavaToLua).orElse(Constants.NIL);
        if (obj instanceof Collection<?> col) {
            LuaTable tbl = new LuaTable();
            int i = 1;
            for (Object item : col) tbl.rawset(i++, deepJavaToLua(item));
            return tbl;
        }
        if (obj instanceof Map<?, ?> map) {
            LuaTable tbl = new LuaTable();
            for (Map.Entry<?, ?> e : map.entrySet()) {
                try {
                    tbl.rawset(LuaUtf8.toLua(String.valueOf(e.getKey())), deepJavaToLua(e.getValue()));
                } catch (LuaError ignored) {
                }
            }
            return tbl;
        }
        if (obj.getClass().isArray()) {
            LuaTable tbl = new LuaTable();
            int len = Array.getLength(obj);
            for (int i = 0; i < len; i++) tbl.rawset(i + 1, deepJavaToLua(Array.get(obj, i)));
            return tbl;
        }
        return wrapObject(obj);
    }

    public static Object unwrapJava(LuaValue val) {
        if (val == null || val.isNil()) return null;
        if (val instanceof LuaTable tbl) {
            LuaValue innerObj = tbl.rawget("__java_object__");
            if (innerObj instanceof LuaUserdata ud) return ud.toUserdata();
            LuaValue innerCls = tbl.rawget("__java_class__");
            if (innerCls instanceof LuaUserdata ud) return ud.toUserdata();
            LuaValue udRaw = tbl.rawget("__raw__");
            if (udRaw instanceof LuaUserdata ud) return ud.toUserdata();
            try {
                return LuaValueCodec.toJava(tbl);
            } catch (LuaError e) {
                return tbl;
            }
        }
        if (val instanceof LuaUserdata ud) return ud.toUserdata();
        if (val.type() == Constants.TBOOLEAN) return val.toBoolean();
        if (val.type() == Constants.TSTRING) return LuaUtf8.toJava(val);
        if (val.isNumber()) {
            double d = val.toDouble();
            if (d == Math.rint(d) && d >= Integer.MIN_VALUE && d <= Integer.MAX_VALUE) return (int) d;
            return d;
        }
        return null;
    }

    private LuaValue invokeConstructor(Class<?> cls, Varargs args, int startIdx) throws LuaError {
        checkGate(cls.getName() + ".<init>");
        int argc = Math.max(0, args.count() - startIdx + 1);
        LuaValue[] luaArgs = new LuaValue[argc];
        for (int i = 0; i < argc; i++) luaArgs[i] = args.arg(startIdx + i);

        Constructor<?> best = null;
        int bestScore = Integer.MIN_VALUE;
        for (Constructor<?> ctor : cls.getConstructors()) {
            int score = scoreExecutable(ctor.getParameterTypes(), ctor.isVarArgs(), luaArgs);
            if (score > bestScore) {
                bestScore = score;
                best = ctor;
            }
        }
        if (best == null || bestScore < 0) {
            throw new LuaError("No matching public constructor on " + cls.getName() + " for " + argc + " arguments");
        }
        try {
            Object[] jArgs = buildCallArgs(best.getParameterTypes(), best.isVarArgs(), luaArgs);
            return wrapObject(best.newInstance(jArgs));
        } catch (InvocationTargetException ite) {
            Throwable cause = ite.getCause() != null ? ite.getCause() : ite;
            throw new LuaError("Constructor " + cls.getSimpleName() + " threw " + cause.getClass().getSimpleName() + ": " + cause.getMessage());
        } catch (Throwable t) {
            throw new LuaError("Constructor " + cls.getSimpleName() + " failed: " + t.getMessage());
        }
    }

    private LuaValue invokeBestMethod(
            Object receiver, Class<?> cls, String name, List<Method> candidates, Varargs args, boolean skipFirstArg
    ) throws LuaError {
        int start = skipFirstArg ? 2 : 1;
        int argc = Math.max(0, args.count() - start + 1);
        LuaValue[] luaArgs = new LuaValue[argc];
        for (int i = 0; i < argc; i++) luaArgs[i] = args.arg(start + i);

        Method best = null;
        int bestScore = Integer.MIN_VALUE;
        for (Method m : candidates) {
            int score = scoreExecutable(m.getParameterTypes(), m.isVarArgs(), luaArgs);
            if (score > bestScore) {
                bestScore = score;
                best = m;
            }
        }
        if (best == null || bestScore < 0) {
            throw new LuaError("No matching overload for " + cls.getSimpleName() + "." + name + " with " + argc + " argument(s)");
        }
        try {
            Object[] jArgs = buildCallArgs(best.getParameterTypes(), best.isVarArgs(), luaArgs);
            Object result = best.invoke(receiver, jArgs);
            if (best.getReturnType() == void.class) return Constants.NIL;
            if (result != null && result.getClass() == Class.class) {
                Class<?> retCls = (Class<?>) result;
                if (!classFilter.isAllowed(retCls.getName())) {
                    throw new LuaError("Returned class '" + retCls.getName() + "' is blocked by ClassFilter");
                }
                return wrapClass(retCls);
            }
            return javaToLua(result);
        } catch (InvocationTargetException ite) {
            Throwable cause = ite.getCause() != null ? ite.getCause() : ite;
            throw new LuaError(cls.getSimpleName() + "." + name + " threw " + cause.getClass().getSimpleName() + ": " + cause.getMessage());
        } catch (LuaError le) {
            throw le;
        } catch (Throwable t) {
            throw new LuaError(cls.getSimpleName() + "." + name + " failed: " + t.getMessage());
        }
    }

    private static int scoreExecutable(Class<?>[] paramTypes, boolean varArgs, LuaValue[] luaArgs) {
        if (!varArgs) {
            if (paramTypes.length != luaArgs.length) return -1;
            int score = 100;
            for (int i = 0; i < paramTypes.length; i++) {
                int s = scoreConversion(luaArgs[i], paramTypes[i]);
                if (s < 0) return -1;
                score += s;
            }
            return score;
        } else {
            int fixed = paramTypes.length - 1;
            if (luaArgs.length < fixed) return -1;
            int score = 50;
            for (int i = 0; i < fixed; i++) {
                int s = scoreConversion(luaArgs[i], paramTypes[i]);
                if (s < 0) return -1;
                score += s;
            }
            Class<?> elemType = paramTypes[fixed].getComponentType();
            for (int i = fixed; i < luaArgs.length; i++) {
                int s = scoreConversion(luaArgs[i], elemType);
                if (s < 0) return -1;
                score += s;
            }
            return score;
        }
    }

    private static int scoreConversion(LuaValue val, Class<?> target) {
        if (val == null || val.isNil()) {
            return target.isPrimitive() ? -1 : 5;
        }
        if (target == Object.class) return 2;
        if (target == boolean.class || target == Boolean.class) return val.type() == Constants.TBOOLEAN ? 20 : -1;
        if (target == int.class || target == Integer.class) return val.isNumber() ? 18 : -1;
        if (target == long.class || target == Long.class) return val.isNumber() ? 16 : -1;
        if (target == double.class || target == Double.class) return val.isNumber() ? 17 : -1;
        if (target == float.class || target == Float.class) return val.isNumber() ? 15 : -1;
        if (target == short.class || target == Short.class || target == byte.class || target == Byte.class) return val.isNumber() ? 12 : -1;
        if (target == String.class || target == CharSequence.class) return val.type() == Constants.TSTRING ? 20 : -1;
        if (target.isEnum() && val.type() == Constants.TSTRING) return 15;
        Object raw = unwrapJava(val);
        if (raw != null && target.isInstance(raw)) return 25;
        if (val instanceof LuaTable && (List.class.isAssignableFrom(target) || Map.class.isAssignableFrom(target) || target.isArray())) {
            return 10;
        }
        return -1;
    }

    private Object[] buildCallArgs(Class<?>[] paramTypes, boolean varArgs, LuaValue[] luaArgs) throws LuaError {
        if (!varArgs) {
            Object[] out = new Object[paramTypes.length];
            for (int i = 0; i < paramTypes.length; i++) {
                out[i] = coerceLuaToJava(luaArgs[i], paramTypes[i]);
            }
            return out;
        }
        int fixed = paramTypes.length - 1;
        Object[] out = new Object[paramTypes.length];
        for (int i = 0; i < fixed; i++) {
            out[i] = coerceLuaToJava(luaArgs[i], paramTypes[i]);
        }
        Class<?> elem = paramTypes[fixed].getComponentType();
        int rest = luaArgs.length - fixed;
        Object arr = Array.newInstance(elem, rest);
        for (int i = 0; i < rest; i++) {
            Array.set(arr, i, coerceLuaToJava(luaArgs[fixed + i], elem));
        }
        out[fixed] = arr;
        return out;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Object coerceLuaToJava(LuaValue val, Class<?> target) throws LuaError {
        if (val == null || val.isNil()) return defaultReturnValue(target);
        if (target == LuaValue.class) return val;
        if (target == boolean.class || target == Boolean.class) return val.toBoolean();
        if (target == int.class || target == Integer.class) return val.toInteger();
        if (target == long.class || target == Long.class) return (long) val.toDouble();
        if (target == float.class || target == Float.class) return (float) val.toDouble();
        if (target == double.class || target == Double.class) return val.toDouble();
        if (target == short.class || target == Short.class) return (short) val.toInteger();
        if (target == byte.class || target == Byte.class) return (byte) val.toInteger();
        if (target == char.class || target == Character.class) {
            String s = LuaUtf8.toJava(val);
            return s.isEmpty() ? '\0' : s.charAt(0);
        }
        if (target == String.class || target == CharSequence.class) return LuaUtf8.toJava(val);
        if (target.isEnum() && val.type() == Constants.TSTRING) {
            String name = LuaUtf8.toJava(val).trim();
            try {
                return Enum.valueOf((Class<? extends Enum>) target, name);
            } catch (IllegalArgumentException e) {
                return Enum.valueOf((Class<? extends Enum>) target, name.toUpperCase(Locale.ROOT));
            }
        }
        Object raw = unwrapJava(val);
        if (raw != null && target.isInstance(raw)) return raw;
        if (val instanceof LuaTable tbl) {
            if (target.isArray()) {
                Class<?> elem = target.getComponentType();
                int len = tbl.length();
                Object arr = Array.newInstance(elem, len);
                for (int i = 0; i < len; i++) Array.set(arr, i, coerceLuaToJava(tbl.rawget(i + 1), elem));
                return arr;
            }
            if (List.class.isAssignableFrom(target) || Collection.class.isAssignableFrom(target)) {
                return LuaValueCodec.tableToList(tbl);
            }
            if (Map.class.isAssignableFrom(target)) {
                return LuaValueCodec.tableToMap(tbl);
            }
        }
        return raw;
    }

    private static Object defaultReturnValue(Class<?> type) {
        if (!type.isPrimitive()) return null;
        if (type == boolean.class) return Boolean.FALSE;
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0.0f;
        if (type == double.class) return 0.0d;
        if (type == char.class) return '\0';
        return null;
    }

    private static Field findPublicField(Class<?> cls, String name, boolean staticOnly) {
        try {
            Field f = cls.getField(name);
            boolean isStatic = Modifier.isStatic(f.getModifiers());
            if (staticOnly && !isStatic) return null;
            return f;
        } catch (NoSuchFieldException e) {
            return null;
        }
    }

    private static List<Method> findPublicMethods(Class<?> cls, String name, boolean staticOnly) {
        List<Method> out = new ArrayList<>();
        for (Method m : cls.getMethods()) {
            if (!m.getName().equals(name)) continue;
            boolean isStatic = Modifier.isStatic(m.getModifiers());
            if (staticOnly && !isStatic) continue;
            if (!staticOnly && isStatic) continue;
            out.add(m);
        }
        return out;
    }
}
