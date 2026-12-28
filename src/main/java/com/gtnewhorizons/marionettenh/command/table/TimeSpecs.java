package com.gtnewhorizons.marionettenh.command.table;

import static com.gtnewhorizons.marionettenh.command.ArgSpec.integer;

import java.util.Arrays;
import java.util.List;

import com.gtnewhorizons.marionettenh.command.CommandSpec;
import com.gtnewhorizons.marionettenh.command.CommandTable;

/** Freezing, stepping and speeding up time. */
public final class TimeSpecs {

    private TimeSpecs() {}

    public static final List<CommandSpec> ALL = Arrays.asList(
        CommandSpec
            .of(
                "tick-freeze",
                CommandTable.TIME,
                "Stop the world, in singleplayer or on a dedicated server. In singleplayer GUIs and rendering keep"
                    + " running. A server still answers commands, but players on it lose their connection after 20"
                    + " seconds. Waits for ticks or a changing value only time out meanwhile.")
            .returns("frozen:true and the world time it stopped at. A warning when players are on the server.")
            .onDedicated()
            .example("marionette tick-freeze")
            .build(),
        CommandSpec.of(
            "tick-unfreeze",
            CommandTable.TIME,
            "Let the world run again. A dedicated server first catches up on up to two seconds of ticks, as after any lag.")
            .returns("frozen:false.")
            .onDedicated()
            .build(),
        CommandSpec.of("tick-step", CommandTable.TIME, "While frozen, run exactly N ticks and stop again.")
            .arg(
                integer("ticks", "Ticks to run.").def(1L)
                    .range(1, 72000))
            .arg(SharedArgs.TIMEOUT_30)
            .returns(
                "ticks and the server's world time before and after. A dedicated server runs them back to back and adds"
                    + " ms, how long they took.")
            .onDedicated()
            .example("marionette tick-step --ticks 20")
            .build(),
        CommandSpec.of(
            "tick-warp",
            CommandTable.TIME,
            "Run the server faster than 20 ticks a second by adding whole extra ticks after each real one, FML tick events included, so AE2, conduits and gates keep their timing relative to tile entities.")
            .arg(
                integer("speed", "Ticks per real tick. 1 is normal, 0 runs as many as fit in each real tick.")
                    .range(0, 1000))
            .returns(
                "speed, ticksPerSecond actually reached, extraTicksRun and msPerExtraTick. Without --speed it only reports.")
            .onDedicated()
            .example("marionette tick-warp --speed 0")
            .build());
}
