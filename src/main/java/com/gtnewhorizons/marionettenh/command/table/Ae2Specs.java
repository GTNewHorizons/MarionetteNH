package com.gtnewhorizons.marionettenh.command.table;

import static com.gtnewhorizons.marionettenh.command.ArgSpec.bool;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.choice;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.integer;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.number;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.string;
import static com.gtnewhorizons.marionettenh.command.table.SharedArgs.DIM;

import java.util.Arrays;
import java.util.List;

import com.gtnewhorizons.marionettenh.command.ArgSpec;
import com.gtnewhorizons.marionettenh.command.CommandSpec;
import com.gtnewhorizons.marionettenh.command.CommandTable;

/** Applied Energistics 2 networks. */
public final class Ae2Specs {

    private Ae2Specs() {}

    private static final ArgSpec[] WHERE = {
        integer("x", "Block x of anything on the network. Default is what the" + " crosshair is on."),
        integer("y", "Block y."), integer("z", "Block z."), DIM,
        choice(
            "side",
            "The part on this side of a cable, when it's on another network than the cable.",
            "down",
            "up",
            "north",
            "south",
            "west",
            "east") };

    public static final List<CommandSpec> ALL = Arrays.asList(
        CommandSpec.of(
            "ae-network",
            CommandTable.AE2,
            "An ME network from any block on it, without opening a terminal: machines, power, what's stored, patterns"
                + " and crafting CPUs with what each job still waits for. Can put items in and take them out too.")
            .args(WHERE)
            .arg(string("filter", "Only list stored things and patterns whose id@meta matches this regex."))
            .arg(
                integer("limit", "The most to list of each.").def(20L)
                    .range(0, 10000))
            .arg(string("insert", "First put count of this item in, modid:name@meta, as a machine on it would."))
            .arg(string("extract", "First take count of this item out. It's gone, not handed to anybody."))
            .arg(
                integer("count", "How many to insert or extract.").def(1L)
                    .range(1, Integer.MAX_VALUE))
            .atMostOneOf("insert", "extract")
            .returns(
                "nodes, machines by class with how many are active, booting, controller, power, items and fluids (types"
                    + " and stored), patterns (count and list with in and out) and cpus. A busy CPU has making, remaining,"
                    + " active (what it waits for from machines), pending (what it hasn't sent out yet) and storage."
                    + " inserted or extracted says how many went.")
            .onDedicated()
            .example("marionette ae-network --x 10 --y 4 --z 10 --filter iron")
            .build(),
        CommandSpec
            .of(
                "ae-pattern",
                CommandTable.AE2,
                "Encode a pattern and put it in an ME interface, with no pattern terminal and no blank patterns.")
            .args(WHERE)
            .arg(
                string(
                    "in",
                    "What goes in, comma separated as modid:name@meta*count. With crafting the grid row by row, - for"
                        + " an empty slot."))
            .arg(string("out", "What comes out, the same way. The main output first."))
            .arg(
                bool("crafting", "A crafting table recipe for a molecular assembler, not a processing one.")
                    .def(Boolean.FALSE))
            .arg(bool("substitute", "Allow ore dictionary substitutes.").def(Boolean.FALSE))
            .arg(bool("clear", "Take every pattern out of the interface instead.").def(Boolean.FALSE))
            .returns(
                "slot, in and out as AE2 read them. Fails with bad_pattern when no recipe matches, and full when there"
                    + " is no free slot. cleared with clear.")
            .onDedicated()
            .example("marionette ae-pattern --x 10 --y 4 --z 10 --in minecraft:log --out minecraft:planks*4 --crafting")
            .build(),
        CommandSpec
            .of(
                "ae-craft",
                CommandTable.AE2,
                "Order something from an ME network's autocrafting, as a terminal would, and optionally wait for it.")
            .args(WHERE)
            .arg(
                string("item", "What to craft, modid:name@meta. Some pattern on the network has to make it.")
                    .required())
            .arg(
                integer("count", "How many.").def(1L)
                    .range(1, Integer.MAX_VALUE))
            .arg(string("cpu", "The name of the crafting CPU to use. Default is whichever AE2 picks."))
            .arg(bool("plan", "Only work the plan out, don't start it.").def(Boolean.FALSE))
            .arg(bool("wait", "Wait until it's done.").def(Boolean.FALSE))
            .arg(number("timeout", "Give up waiting after this many seconds. The job goes on.").def(60L))
            .returns(
                "making, bytes, plan (each item with fromStorage and toCraft), then enough with plan, or started, done"
                    + " and ms. Fails with no_pattern, missing_items, no_cpu, cancelled, cpu_gone, or timeout with the busy cpus and what they"
                    + " wait for.")
            .onDedicated()
            .example("marionette ae-craft --x 10 --y 4 --z 10 --item minecraft:piston --count 16 --wait")
            .build());
}
