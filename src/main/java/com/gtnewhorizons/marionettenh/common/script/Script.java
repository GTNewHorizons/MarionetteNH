package com.gtnewhorizons.marionettenh.common.script;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

import com.gtnewhorizons.marionettenh.common.Reflect;
import com.gtnewhorizons.marionettenh.network.CommandException;
import com.gtnewhorizons.marionettenh.network.Dispatcher;

/**
 * What a script for the run command extends. It can use any class of the game directly, and what's here is for the
 * things that take more than that.
 */
public abstract class Script {

    private static final long NANOS_PER_MS = 1_000_000;
    /** Long enough that reading the clock costs next to nothing. */
    private static final long MIN_BATCH_NANOS = 2 * NANOS_PER_MS;
    private static final int MIN_BATCHES = 10;
    private static final int MAX_BATCHES = 2000;
    private static final int MAX_CALLS = 1 << 24;
    private static final int WARMUP_MS = 2000;
    private static final int WARM_WARMUP_MS = 200;
    private static final int MEASURE_MS = 1000;

    /** Takes what timed code returns, so the JIT can't drop the code. */
    public static volatile Object sink;

    final Map<String, List<Double>> samples = new LinkedHashMap<>();
    final Map<String, String> units = new LinkedHashMap<>();
    final List<Object> checks = new ArrayList<>();
    final List<String> failedChecks = new ArrayList<>();
    final StringBuilder printed = new StringBuilder();
    Map<String, String> args = Collections.emptyMap();
    /** SRG names by MCP name, for the strings in the script. Empty in a dev run. */
    Map<String, List<String>> srgNames = Collections.emptyMap();
    long deadlineMs = Long.MAX_VALUE;
    volatile boolean cancelled;
    /** This game ran the script before, so its code is compiled already. */
    boolean warm;

    /** Code to run on another thread or to time. When timed, what it returns should depend on the work. */
    public interface Body<T> {

        T call() throws Throwable;
    }

    /** What this returns goes in the reply: numbers, text, lists, arrays and maps as they are, the rest as text. */
    public abstract Object run() throws Throwable;

    // ---- arguments and results ----

    public final String arg(String name, String fallback) {
        return args.getOrDefault(name, fallback);
    }

    public final int arg(String name, int fallback) {
        String value = args.get(name);
        try {
            return value == null ? fallback : Integer.decode(value);
        } catch (NumberFormatException e) {
            throw new CommandException("bad_args", name + " must be a whole number, got " + value);
        }
    }

    public final void print(Object value) {
        printed.append(value)
            .append('\n');
    }

    /** Notes whether something holds and carries on either way. The command fails at the end when any didn't. */
    public final boolean check(String name, boolean holds) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("name", name);
        row.put("ok", holds);
        checks.add(row);
        if (!holds) failedChecks.add(name);
        return holds;
    }

    public final boolean checkEquals(String name, Object expected, Object actual) {
        boolean same = expected instanceof Number a && actual instanceof Number b
            ? a.doubleValue() == b.doubleValue() && a.longValue() == b.longValue()
            : Objects.deepEquals(expected, actual);
        return check(same ? name : name + ": expected " + expected + ", got " + actual, same);
    }

    /** One measured value. The reply has the median and spread of all of a name's. */
    public final void sample(String name, String unit, double value) {
        units.putIfAbsent(name, unit);
        samples.computeIfAbsent(name, key -> new ArrayList<>())
            .add(value);
    }

    // ---- the game ----

    public final MinecraftServer server() {
        return MinecraftServer.getServer();
    }

    /** The server's world for a dimension, loaded if it isn't yet. */
    public final WorldServer world(int dimension) {
        WorldServer world = server().worldServerForDimension(dimension);
        if (world == null) throw new CommandException("not_found", "there is no dimension " + dimension);
        return world;
    }

    /** A copy, so it stays the same while the world changes. */
    public final List<TileEntity> tileEntities(World world) {
        List<TileEntity> out = new ArrayList<>();
        for (Object tile : world.loadedTileEntityList) out.add((TileEntity) tile);
        return out;
    }

    /** Runs whole server ticks back to back, on the server thread. How long each took in nanoseconds. */
    public final long[] runTicks(int count) {
        if (!GameThread.SERVER.isCurrent()) {
            throw new IllegalStateException("runTicks needs the server thread, waitTicks works on --thread own");
        }
        long[] nanos = new long[count];
        for (int i = 0; i < count; i++) {
            checkTime();
            int before = server().getTickCounter();
            long start = System.nanoTime();
            server().tick();
            nanos[i] = System.nanoTime() - start;
            if (server().getTickCounter() == before) {
                throw new IllegalStateException("this world is paused or frozen, so runTicks can't run it");
            }
        }
        return nanos;
    }

    // ---- from --thread own ----

    public final <T> T onServer(Body<T> body) throws Throwable {
        return GameThread.SERVER.call(body, deadlineMs);
    }

    public final <T> T onClient(Body<T> body) throws Throwable {
        return GameThread.CLIENT.call(body, deadlineMs);
    }

    public final void waitTicks(int count) throws InterruptedException {
        GameThread.SERVER.await(count, deadlineMs);
    }

    public final void waitFrames(int count) throws InterruptedException {
        GameThread.CLIENT.await(count, deadlineMs);
    }

    // ---- timing ----

    /** Samples how long one call takes in nanoseconds, and the bytes it allocates on this thread. */
    public final void time(String name, Body<?> body) throws Throwable {
        time(name, 1, null, body);
    }

    /**
     * Samples the time and allocation of each of the operations in one call. The setup runs before every call and isn't
     * timed. Without one, a sample is as many calls as fill 2 ms.
     */
    public final void time(String name, int operations, Body<?> setup, Body<?> body) throws Throwable {
        long warmEnd = System.nanoTime() + arg("warmup", warm ? WARM_WARMUP_MS : WARMUP_MS) * NANOS_PER_MS;
        int calls = 1;
        do {
            long nanos = measure(setup, body, calls)[0];
            if (setup == null && nanos < MIN_BATCH_NANOS && calls < MAX_CALLS) calls *= 2;
        } while (System.nanoTime() < warmEnd);

        long end = System.nanoTime() + arg("millis", MEASURE_MS) * NANOS_PER_MS;
        for (int batch = 0; batch < MAX_BATCHES && (batch < MIN_BATCHES || System.nanoTime() < end); batch++) {
            long[] measured = measure(setup, body, calls);
            double done = (double) calls * operations;
            sample(name, "ns", measured[0] / done);
            if (measured[1] >= 0) sample(name + " allocated", "bytes", measured[1] / done);
        }
    }

    private long[] measure(Body<?> setup, Body<?> body, int calls) throws Throwable {
        checkTime();
        if (setup != null) sink = setup.call();
        long allocated = Allocation.bytes();
        long start = System.nanoTime();
        for (int i = 0; i < calls; i++) sink = body.call();
        long nanos = System.nanoTime() - start;
        return new long[] { nanos, allocated < 0 ? -1 : Allocation.bytes() - allocated };
    }

    /**
     * Stops the script once its --timeout is over or the caller is gone. For long loops, since nothing else can stop
     * one.
     */
    public final void checkTime() {
        if (cancelled || Dispatcher.callerGone()) throw new CommandException("cancelled", "the caller hung up");
        if (System.currentTimeMillis() > deadlineMs) {
            throw new CommandException("timeout", "the script ran out of time, --timeout gives it more");
        }
    }

    // ---- private members ----

    /** A field of any visibility, by its MCP or real name. From a class rather than an object, a static one. */
    public final Object get(Object target, String field) throws IllegalAccessException {
        return field(target, field).get(target instanceof Class ? null : target);
    }

    public final void set(Object target, String field, Object value) throws IllegalAccessException {
        field(target, field).set(target instanceof Class ? null : target, value);
    }

    /** A method of any visibility, as get does fields. The first one that takes these arguments. */
    public final Object call(Object target, String method, Object... arguments) throws Throwable {
        Class<?> type = target instanceof Class<?>c ? c : target.getClass();
        for (String name : realNames(method)) {
            Method found = Reflect.methodTaking(type, name, arguments);
            if (found == null) continue;
            try {
                return found.invoke(target instanceof Class ? null : target, arguments);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }
        throw new IllegalArgumentException(
            type.getName() + " has no method " + method + " that takes these " + arguments.length + " arguments");
    }

    private Field field(Object target, String name) {
        Class<?> type = target instanceof Class<?>c ? c : target.getClass();
        return Reflect.field(type, realNames(name).toArray(new String[0]));
    }

    private List<String> realNames(String name) {
        List<String> names = new ArrayList<>();
        names.add(name);
        names.addAll(srgNames.getOrDefault(name, Collections.emptyList()));
        return names;
    }
}
