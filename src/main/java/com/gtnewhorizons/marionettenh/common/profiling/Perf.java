package com.gtnewhorizons.marionettenh.common.profiling;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;

import com.gtnewhorizons.marionettenh.network.Dispatcher.Deferred;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Phase;

/** Measures the running game for a few seconds, from the frame or tick loop it is polled on. */
public final class Perf implements Deferred {

    private static final int TOP_CLASSES = 12;

    private final Phase framePhase;
    private final long endNanos;
    private final long startNanos = System.nanoTime();
    private final World world;
    private final List<Long> frames = new ArrayList<>();
    private final long gcCountBefore = gcCount();
    private final long gcMsBefore = gcMillis();
    private final long allocatedBefore = allocated();
    /** Ticks the server had done by the start, less than zero when there was none. */
    private final int ticksBefore = MinecraftServer.getServer() == null ? -1
        : MinecraftServer.getServer()
            .getTickCounter();
    private long last;
    private int lastTick;

    public Perf(double seconds, Phase framePhase, World world) {
        this.framePhase = framePhase;
        this.world = world;
        endNanos = startNanos + (long) (seconds * 1e9);
    }

    @Override
    public Object poll(Phase phase) {
        if (phase != framePhase) return null;
        long now = System.nanoTime();
        // A frozen server still polls this, without a tick in between
        int tick = framePhase == Phase.RENDER_END ? lastTick + 1
            : MinecraftServer.getServer()
                .getTickCounter();
        if (tick != lastTick) {
            if (last != 0) frames.add(now - last);
            last = now;
            lastTick = tick;
        }
        return now < endNanos ? null : result(now);
    }

    private Map<String, Object> result(long now) {
        double seconds = (now - startNanos) / 1e9;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("seconds", seconds);
        out.put(framePhase == Phase.RENDER_END ? "frames" : "ticks", frameStats(seconds));
        MinecraftServer server = MinecraftServer.getServer();
        if (server != null) out.put("server", serverStats(server));
        Map<String, Object> gc = new LinkedHashMap<>();
        gc.put("collections", gcCount() - gcCountBefore);
        gc.put("ms", gcMillis() - gcMsBefore);
        out.put("gc", gc);
        long allocatedNow = allocated();
        if (allocatedBefore >= 0 && allocatedNow >= 0) {
            out.put("mainThreadAllocMBPerSecond", (allocatedNow - allocatedBefore) / 1048576.0 / seconds);
        }
        Runtime runtime = Runtime.getRuntime();
        Map<String, Object> heap = new LinkedHashMap<>();
        heap.put("usedMB", (runtime.totalMemory() - runtime.freeMemory()) / 1048576);
        heap.put("maxMB", runtime.maxMemory() / 1048576);
        out.put("heap", heap);
        if (world != null) {
            out.put("entities", topClasses(world.loadedEntityList));
            out.put("tileEntities", topClasses(world.loadedTileEntityList));
        }
        return out;
    }

    private Map<String, Object> frameStats(double seconds) {
        Map<String, Object> out = new LinkedHashMap<>();
        long[] sorted = new long[frames.size()];
        long total = 0;
        for (int i = 0; i < sorted.length; i++) {
            sorted[i] = frames.get(i);
            total += sorted[i];
        }
        Arrays.sort(sorted);
        out.put("count", (long) sorted.length);
        out.put("perSecond", sorted.length / seconds);
        if (sorted.length > 0) {
            out.put("avgMs", total / 1e6 / sorted.length);
            out.put("p50Ms", sorted[sorted.length / 2] / 1e6);
            out.put("p95Ms", sorted[(int) (sorted.length * 0.95)] / 1e6);
            out.put("p99Ms", sorted[(int) (sorted.length * 0.99)] / 1e6);
            out.put("maxMs", sorted[sorted.length - 1] / 1e6);
        }
        return out;
    }

    /** Only the ticks that ran meanwhile. The game keeps the last 100, so a longer measurement has the end of it. */
    private Map<String, Object> serverStats(MinecraftServer server) {
        long total = 0;
        long max = 0;
        int count = 0;
        // The latest one can still be running, and its time in there is from a hundred ticks ago
        int end = server.getTickCounter() - 1;
        boolean same = ticksBefore >= 0 && ticksBefore <= server.getTickCounter();
        int start = Math.max(same ? ticksBefore : 0, end - server.tickTimeArray.length);
        for (int i = start + 1; i <= end; i++) {
            long tick = server.tickTimeArray[i % server.tickTimeArray.length];
            if (tick <= 0) continue;
            total += tick;
            max = Math.max(max, tick);
            count++;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        if (count == 0) {
            out.put("ticksSampled", 0L);
            out.put("tps", 0.0);
        } else {
            double mspt = total / 1e6 / count;
            out.put("ticksSampled", (long) count);
            out.put("msptAvg", mspt);
            out.put("msptMax", max / 1e6);
            out.put("tps", Math.min(20.0, 1000.0 / mspt));
        }
        return out;
    }

    private static Map<String, Object> topClasses(List<?> objects) {
        Map<String, Long> counts = new HashMap<>();
        for (Object object : new ArrayList<Object>(objects)) {
            counts.merge(
                object.getClass()
                    .getName(),
                1L,
                Long::sum);
        }
        List<Map.Entry<String, Long>> sorted = new ArrayList<>(counts.entrySet());
        Collections.sort(sorted, Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder()));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("total", (long) objects.size());
        Map<String, Object> top = new LinkedHashMap<>();
        for (Map.Entry<String, Long> entry : sorted.subList(0, Math.min(TOP_CLASSES, sorted.size()))) {
            top.put(entry.getKey(), entry.getValue());
        }
        out.put("top", top);
        return out;
    }

    public static long gcCount() {
        long total = 0;
        for (GarbageCollectorMXBean bean : ManagementFactory.getGarbageCollectorMXBeans()) {
            total += Math.max(0, bean.getCollectionCount());
        }
        return total;
    }

    public static long gcMillis() {
        long total = 0;
        for (GarbageCollectorMXBean bean : ManagementFactory.getGarbageCollectorMXBeans()) {
            total += Math.max(0, bean.getCollectionTime());
        }
        return total;
    }

    /** Bytes allocated by this thread, or -1 on a JVM without the extension. */
    private static long allocated() {
        try {
            ThreadMXBean bean = ManagementFactory.getThreadMXBean();
            Method method = Class.forName("com.sun.management.ThreadMXBean")
                .getMethod("getThreadAllocatedBytes", long.class);
            return (Long) method.invoke(
                bean,
                Thread.currentThread()
                    .getId());
        } catch (ReflectiveOperationException | RuntimeException e) {
            return -1;
        }
    }
}
