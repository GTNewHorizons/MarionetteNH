package com.gtnewhorizons.marionettenh.command.table;

import static com.gtnewhorizons.marionettenh.command.ArgSpec.bool;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.choice;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.integer;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.number;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.string;

import java.util.Arrays;
import java.util.List;

import com.gtnewhorizons.marionettenh.command.CommandSpec;
import com.gtnewhorizons.marionettenh.command.CommandTable;

/** Tick times and profiles. */
public final class ProfileSpecs {

    private ProfileSpecs() {}

    public static final List<CommandSpec> ALL = Arrays.asList(
        CommandSpec.of(
            "perf",
            CommandTable.PROFILE,
            "Measure the running game for a few seconds: frame times, server tick times, GC, allocation and what's loaded.")
            .arg(number("seconds", "How long to measure.").def(5L))
            .returns(
                "frames with fps and percentile ms, server mspt and tps over the ticks meanwhile (the last 100 at most), gc, allocation rate, heap, and the top entity and tile entity classes.")
            .onDedicated()
            .example("marionette perf --seconds 10")
            .build(),
        CommandSpec.of(
            "profile",
            CommandTable.PROFILE,
            "Sample where a thread spends its time and return the hottest methods. Wall clock by default, so time in file IO, sleeping, parked or blocked counts too. The file is kept for anything deeper.")
            .arg(number("seconds", "How long to record.").def(15L))
            .arg(
                string(
                    "thread",
                    "Only samples from this thread. Default is the main game thread, use all for every thread."))
            .arg(
                choice(
                    "mode",
                    "wall samples the thread every interval whatever it is doing, labelled running, native, blocked, waiting, sleeping or parked. cpu is a JFR recording, which only sees Java and native code: better for pure CPU hot spots, blind to waiting.",
                    "wall",
                    "cpu").def("wall"))
            .arg(
                number(
                    "interval",
                    "With mode wall, milliseconds between samples. Each sample stops the thread briefly, so use 10 or more with thread all.")
                        .def(2L))
            .arg(
                integer("top", "How many methods to list.").def(25L)
                    .range(1, 500))
            .arg(number("timeout", "Give up after this many seconds, counting parsing the file.").def(180L))
            .returns(
                "mode, path to the file (folded stacks for wall, .jfr for cpu), samples, self (hottest top frames) and inclusive (methods anywhere on the stack). wall adds states (share of samples running, native, blocked, waiting, sleeping, parked), seconds and sweeps. cpu adds javaSamples and nativeSamples.")
            .onDedicated()
            .example("marionette profile --seconds 20")
            .build(),
        CommandSpec.of(
            "flyby",
            CommandTable.PROFILE,
            "Run Angelica's Flyby, a fixed camera path from where the player stands, and return its frame times. For whether a change makes rendering faster: every run flies the same path with time and weather frozen, so run it on each build from the same spot. Runs on one build still vary, by 20 percent when tried with other games open, so close those and compare several runs of each. perf measures the game as it is instead. In singleplayer the world stops saving until you leave it.")
            .arg(
                choice(
                    "route",
                    "pan turns on the spot, straight flies ahead, circuit flies a square and static stands still.",
                    "pan",
                    "straight",
                    "circuit",
                    "static").def("pan"))
            .arg(
                integer(
                    "length",
                    "How far: degrees for pan (720 if left out), blocks for straight (512), blocks a side for circuit (128), ticks for static (600).")
                        .range(1, 100000))
            .arg(number("speed", "Blocks a tick for straight and circuit, 0.5 if left out."))
            .arg(
                integer("warmup", "Ticks to wait at the start before measuring, for chunks to load and build.")
                    .def(400L)
                    .range(0, 100000))
            .arg(
                number(
                    "timeout",
                    "Cancel it after this many seconds. One that can't finish in time is refused before it starts.")
                        .def(120L))
            .returns(
                "route, length, unit, ticks and warmupTicks. frames (count, seconds, perSecond, avgMs, p50Ms, p99Ms, maxMs), legs with the same for each side and turn of a circuit, alloc and cpu per frame, for the client thread and the whole process, gc, config (render backend, frame pacing, vsync), worldSavingOff, warnings (what makes runs hard to compare, such as not being in creative) and summary, the line Angelica logged. An older Angelica measures less.")
            .fails("needs_angelica", "Angelica isn't loaded, or is older than Flyby.")
            .fails("tooling_off", "Outside a dev run Flyby needs launch --jvm -Dangelica.debug.tooling=true.")
            .fails("cancelled", "It stopped early: someone cancelled it or left the world.")
            .example("marionette flyby --route straight --length 256")
            .build(),
        CommandSpec.of(
            "compare",
            CommandTable.PROFILE,
            "Run one command on two servers in turns and compare every number in the replies. For whether a build, a config or a JVM flag makes a difference. Both are frozen, so one stands still while the other works, and the one that's behind is stepped until both worlds are on the same tick. Give both a copy of the same world and the same things to load. Two launches of the same server can differ by up to 10 percent on a big base, so relaunch and compare again before trusting a small change.")
            .arg(string("old", "The server to compare with, as a game folder or @server.").required())
            .arg(string("new", "The server that has the change, the same way.").required())
            .arg(
                string(
                    "command",
                    "What to run, written as a line in a session. tick-step times ticks, run times whatever a script does, --fields keeps only some of the numbers.")
                        .required())
            .arg(
                integer("rounds", "How many times each runs it, after one round that doesn't count.").def(10L)
                    .range(3, 1000))
            .arg(
                number("timeout", "Stop after this many seconds with the rounds done by then, at least three.")
                    .def(100L))
            .arg(bool("values", "Also list each number's value in every round.").def(Boolean.FALSE))
            .returns(
                "changes, for each number that differed: old and new (medians), percent (how much higher new is, over pairs of rounds) and percentLow to percentHigh, its 95% interval. With 0 inside it the rounds don't show a difference. difference in place of percent for numbers that aren't all above zero. A list of numbers counts as its mean. Also same (numbers that never differed), notInEveryReply, rounds and notes on what isn't alike between the two.")
            .cliOnly()
            .example(
                "marionette compare --old run/old --new run/new --command 'tick-step --ticks 200' --fields changes.ms")
            .build());
}
