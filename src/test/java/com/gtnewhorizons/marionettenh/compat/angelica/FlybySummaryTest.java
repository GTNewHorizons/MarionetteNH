package com.gtnewhorizons.marionettenh.compat.angelica;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class FlybySummaryTest {

    private static final String INFO = "[12:00:01] [Client thread/INFO] [Angelica/Flyby]: ";

    private static Map<?, ?> reply(String... lines) {
        FlybySummary summary = new FlybySummary();
        for (String line : lines) summary.add(line);
        assertTrue(summary.complete());
        return summary.toReply();
    }

    private static Map<?, ?> map(Object value) {
        return (Map<?, ?>) value;
    }

    @Test
    void readsEverythingANewAngelicaSays() {
        Map<?, ?> out = reply(
            "[12:00:00] [Client thread/WARN] [Angelica/Flyby]: Flyby: doDaylightCycle was on, disabled it",
            INFO + "Flyby measuring: backend=OpenGL pacing=UNCAPPED vsync=OFF discard=true camera=FIRST",
            "[12:00:01] [Server thread/INFO] [SomeMod]: Flyby pan: 1 frames in 1.00s",
            INFO + "Flyby circuit: 3000 frames in 12.50s, avg 4.17ms, p50 4.00ms, p99 9.50ms, max 21.25ms"
                + ", alloc client avg 20480B/frame, total 58.6MB, p50 19000B, p99 40000B, alloc process 90000B/frame"
                + ", gc 2 collections 31ms, cpu client 3.900ms/frame, process 8.125ms/frame"
                + ", wait fence 0.0100ms/frame, transfer 0.0000ms/frame, presents 0, empty acquires 0"
                + "; leg 0: 1800 frames, avg 4.00ms, p50 3.90ms, p99 8.00ms, max 12.00ms"
                + "; turn 0: 1200 frames, avg 4.50ms, p50 4.40ms, p99 9.90ms, max 21.25ms"
                + ", end position 1.000000 80.000000 2.000000");
        Map<?, ?> frames = map(out.get("frames"));
        assertEquals(3000L, frames.get("count"));
        assertEquals(240.0, frames.get("perSecond"));
        assertEquals(4.17, frames.get("avgMs"));
        assertEquals(9.5, frames.get("p99Ms"));
        assertEquals(21.25, frames.get("maxMs"));
        Map<?, ?> alloc = map(out.get("alloc"));
        assertEquals(20480L, alloc.get("clientBytesPerFrame"));
        assertEquals(19000L, alloc.get("clientP50Bytes"));
        assertEquals(40000L, alloc.get("clientP99Bytes"));
        assertEquals(90000L, alloc.get("processBytesPerFrame"));
        assertEquals(3.9, map(out.get("cpu")).get("clientMsPerFrame"));
        assertEquals(8.125, map(out.get("cpu")).get("processMsPerFrame"));
        assertEquals(2L, map(out.get("gc")).get("collections"));
        assertEquals(31L, map(out.get("gc")).get("ms"));
        List<?> legs = (List<?>) out.get("legs");
        assertEquals(2, legs.size());
        assertEquals("turn 0", map(legs.get(1)).get("name"));
        assertEquals(1200L, map(legs.get(1)).get("count"));
        assertEquals(9.9, map(legs.get(1)).get("p99Ms"));
        assertEquals("UNCAPPED", map(out.get("config")).get("pacing"));
        assertEquals(Arrays.asList("Flyby: doDaylightCycle was on, disabled it"), out.get("warnings"));
    }

    /** As the Java 17 pack logs it, once per dimension for some lines. */
    @Test
    void readsAPacksLog() {
        String info = "[21:27:51] [Client thread/INFO] [Angelica/Flyby/]: ";
        String warn = "[21:27:38] [Server thread/WARN] [Angelica/Flyby/]: Flyby: doDaylightCycle was on, disabled it";
        Map<?, ?> out = reply(
            warn,
            warn,
            info + "Flyby measuring: backend=OpenGL (LWJGL3) pacing=UNCAPPED vsync=OFF discard=true camera=FIRST_PERSON",
            info + "Flyby pan: 1662 frames in 6.05s, avg 3.64ms, p50 3.40ms, p99 8.00ms, max 15.74ms",
            info + "pacer: cfg=[OFF refresh=144Hz cap=0 ceiling=0Hz] no paced frames");
        assertEquals(1662L, map(out.get("frames")).get("count"));
        assertEquals("OpenGL (LWJGL3)", map(out.get("config")).get("backend"));
        assertEquals("FIRST_PERSON", map(out.get("config")).get("camera"));
        assertEquals(1, ((List<?>) out.get("warnings")).size());
    }

    /** 2.2.15 only had frame times. */
    @Test
    void leavesOutWhatAnOldAngelicaDoesNotSay() {
        Map<?, ?> out = reply(
            INFO + "Flyby pan: 100 frames in 2.00s, avg 20.00ms, p50 19.00ms, p99 30.00ms, max 31.00ms"
                + "; turn 0: 100 frames, avg 20.00ms, p50 19.00ms, p99 30.00ms, max 31.00ms"
                + ", end position 1.000000 80.000000 2.000000");
        assertEquals(50.0, map(out.get("frames")).get("perSecond"));
        for (String gone : new String[] { "alloc", "cpu", "gc", "config", "warnings", "legs" }) {
            assertFalse(out.containsKey(gone), gone);
        }
    }

    @Test
    void readsAGermanSystemsNumbers() {
        Map<?, ?> out = reply(INFO + "Flyby pan: 100 frames in 2,00s, avg 8,32ms, p50 8,10ms, p99 9,95ms, max 10,11ms");
        assertEquals(8.32, map(out.get("frames")).get("avgMs"));
        assertEquals(50.0, map(out.get("frames")).get("perSecond"));
    }

    @Test
    void isNotCompleteWithoutASummary() {
        FlybySummary summary = new FlybySummary();
        summary.add(INFO + "Flyby cancelled");
        summary.add(INFO + "Flyby pan starting at 1.0 80.0 2.0 yaw 90.0");
        assertFalse(summary.complete());
    }
}
