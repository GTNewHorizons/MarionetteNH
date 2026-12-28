package com.gtnewhorizons.marionettenh.common;

import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Field lookup that works in dev (MCP names) and in a real pack (SRG names). Every game-class name used with this is
 * listed in ReflectNames so a test can check the MCP half and the full pack run proves the SRG half.
 */
public final class Reflect {

    private Reflect() {}

    /**
     * Every method of a class, its superclasses and interfaces, a class at a time. Class.getMethods throws if any one
     * signature names a class that isn't installed, and optional dependencies make that common in a pack. Asking each
     * class separately only loses the class with the bad signature, and interfaces usually still cover what it
     * declared.
     */
    public static List<Method> methods(Class<?> type) {
        Set<Class<?>> types = new LinkedHashSet<>();
        collect(type, types);
        List<Method> out = new ArrayList<>();
        for (Class<?> c : types) {
            try {
                for (Method method : c.getDeclaredMethods()) {
                    out.add(method);
                }
            } catch (LinkageError e) {
                // the comment above is why this is fine
            }
        }
        return out;
    }

    private static void collect(Class<?> type, Set<Class<?>> types) {
        if (type == null || !types.add(type)) return;
        collect(type.getSuperclass(), types);
        for (Class<?> c : type.getInterfaces()) {
            collect(c, types);
        }
    }

    /** The first method with this name and argument count, made callable. Null when there is none. */
    public static Method method(Object target, String name, int arguments) {
        for (Method method : methods(target.getClass())) {
            if (!method.getName()
                .equals(name) || method.getParameterCount() != arguments) continue;
            try {
                method.setAccessible(true);
                return method;
            } catch (RuntimeException e) {
                // a JDK internal on Java 17, keep looking for a public way in
            }
        }
        return null;
    }

    /** The first method with this name that takes these arguments. The same name can mean others in a subclass. */
    public static Method methodTaking(Object target, String name, Object... arguments) {
        return methodTaking(target.getClass(), name, arguments);
    }

    public static Method methodTaking(Class<?> type, String name, Object... arguments) {
        for (Method method : methods(type)) {
            if (!method.getName()
                .equals(name) || !takes(method.getParameterTypes(), arguments)) continue;
            try {
                method.setAccessible(true);
                return method;
            } catch (RuntimeException e) {
                // as above
            }
        }
        return null;
    }

    private static boolean takes(Class<?>[] types, Object[] arguments) {
        if (types.length != arguments.length) return false;
        for (int i = 0; i < types.length; i++) {
            if (arguments[i] == null ? types[i].isPrimitive()
                : !MethodType.methodType(types[i])
                    .wrap()
                    .returnType()
                    .isInstance(arguments[i]))
                return false;
        }
        return true;
    }

    public static Field field(Class<?> owner, String... names) {
        for (Class<?> c = owner; c != null; c = c.getSuperclass()) {
            for (String name : names) {
                try {
                    Field f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    return f;
                } catch (NoSuchFieldException e) {
                    // try the next name, then the superclass
                }
            }
        }
        throw new IllegalStateException("no field " + String.join("/", names) + " on " + owner.getName());
    }
}
