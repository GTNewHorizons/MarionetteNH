package com.gtnewhorizons.marionettenh.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;

import com.gtnewhorizons.marionettenh.cli.launch.Launcher;
import com.gtnewhorizons.marionettenh.command.CommandSpec;
import com.gtnewhorizons.marionettenh.command.CommandTable;

class CompareTest {

    /** A server whose steps take as long as it's told. */
    private static final class Server {

        final long pid;
        final double msPerTick;
        long time;
        boolean frozen;
        boolean broken;

        Server(long pid, double msPerTick, long time) {
            this.pid = pid;
            this.msPerTick = msPerTick;
            this.time = time;
        }
    }

    private final Server old = new Server(1, 2, 1000);
    private final Server fresh = new Server(2, 3, 1040);
    private final List<String> steps = new ArrayList<>();
    /** Servers that would unfreeze by themselves right now. */
    private final List<String> guards = new ArrayList<>();
    /** How slow the computer is right now. */
    private double load = 1;

    private Map<String, Object> call(String target, CommandSpec spec, Map<String, Object> args) {
        Server server = "@old".equals(target) ? old : fresh;
        Map<String, Object> out = new LinkedHashMap<>();
        switch (spec.name) {
            case "hello" -> {
                out.put("pid", server.pid);
                out.put("side", "server");
                out.put("frozen", server.frozen);
            }
            case "state" -> {
                Map<String, Object> world = new LinkedHashMap<>();
                world.put("dimension", 0L);
                world.put("time", server.time);
                world.put("tileEntities", server.pid);
                world.put("entities", 5L);
                out.put("worlds", Collections.singletonList(world));
            }
            case "tick-freeze" -> server.frozen = true;
            case "tick-unfreeze" -> server.frozen = false;
            case "tick-step" -> {
                assertTrue(old.frozen && fresh.frozen);
                assertTrue(guards.contains("@new"));
                if (server.broken) return Launcher.failure("timeout", "too slow");
                long ticks = (Long) args.get("ticks");
                steps.add(target + " " + ticks);
                server.time += ticks;
                out.put("ticks", ticks);
                out.put("ms", ticks * server.msPerTick * load);
                if (server == fresh) load *= 1.3;
            }
            default -> throw new AssertionError(spec.name);
        }
        return Launcher.success(out);
    }

    private Map<String, Object> compare(String command, String... more) throws InterruptedException {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("old", "old");
        raw.put("new", "@new");
        raw.put("command", command);
        for (int i = 0; i < more.length; i += 2) raw.put(more[i], more[i + 1]);
        return Compare.run(
            CommandTable.get("compare")
                .validate(raw),
            this::call,
            target -> {
                guards.add(target);
                return () -> guards.remove(target);
            });
    }

    @Test
    void takesTurnsOnAlignedWorldsAndLeavesThemAsTheyWere() throws Exception {
        old.frozen = true;
        Map<?, ?> result = (Map<?, ?>) compare("tick-step --ticks 10", "rounds", "3").get("result");
        assertEquals(
            Arrays.asList(
                "@old 40",
                "@old 10",
                "@new 10",
                "@new 10",
                "@old 10",
                "@old 10",
                "@new 10",
                "@new 10",
                "@old 10"),
            steps);
        assertEquals(old.time, fresh.time);
        assertTrue(old.frozen);
        assertEquals(false, fresh.frozen);
        assertEquals(Collections.singletonList("ticks"), result.get("same"));
        assertEquals(3L, result.get("rounds"));
        assertEquals(
            Arrays.asList(
                "Before the first round dimension 0 had 1 tileEntities on old and 2 on new",
                Compare.LAUNCH_NOTE),
            result.get("notes"));
    }

    @Test
    void aFailureOnOneSideSaysWhichAndLetsBothGo() throws Exception {
        fresh.broken = true;
        Map<?, ?> error = (Map<?, ?>) compare("tick-step --ticks 10").get("error");
        assertEquals("timeout", error.get("code"));
        assertEquals("new", error.get("side"));
        assertTrue(!old.frozen && !fresh.frozen);
        assertEquals(Collections.emptyList(), guards);
    }

    @Test
    void theIntervalHoldsTheRealChange95TimesIn100WhateverTheComputerDoes() {
        Random random = new Random(7);
        for (int rounds : new int[] { 3, 10, 60 }) {
            int held = 0;
            int tries = 4000;
            for (int i = 0; i < tries; i++) {
                List<Double> before = new ArrayList<>();
                List<Double> after = new ArrayList<>();
                double slowdown = 1;
                for (int round = 0; round < rounds; round++) {
                    slowdown *= 1.1;
                    before.add(100 * slowdown * Math.exp(random.nextGaussian() * 0.05));
                    after.add(120 * slowdown * Math.exp(random.nextGaussian() * 0.05));
                }
                Map<String, Object> change = Compare.change(before, after);
                if ((Double) change.get("percentLow") <= 20 && (Double) change.get("percentHigh") >= 20) held++;
            }
            assertEquals(0.95, held / (double) tries, 0.015, rounds + " rounds");
        }
    }

    @Test
    void numbersWithoutARatioCompareByDifference() {
        Map<String, Object> change = Compare.change(Arrays.asList(0.0, 0.0, 0.0), Arrays.asList(4.0, 4.0, 4.0));
        assertEquals(4.0, change.get("difference"));
        assertEquals(4.0, change.get("differenceLow"));
    }

    @Test
    void everyNumberInAReplyHasAPath() {
        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("n", 1L);
        reply.put("text", "2");
        reply.put("list", Arrays.asList(1, 2, 6));
        reply.put("rows", Collections.singletonList(Collections.singletonMap("ms", 1.5)));
        Map<String, Double> out = new LinkedHashMap<>();
        Compare.collect("", reply, out);
        Map<String, Double> expected = new LinkedHashMap<>();
        expected.put("n", 1.0);
        expected.put("list", 3.0);
        expected.put("rows[0].ms", 1.5);
        assertEquals(expected, out);
    }
}
