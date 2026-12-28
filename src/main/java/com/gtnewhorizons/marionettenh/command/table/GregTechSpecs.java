package com.gtnewhorizons.marionettenh.command.table;

import static com.gtnewhorizons.marionettenh.command.ArgSpec.bool;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.integer;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.string;
import static com.gtnewhorizons.marionettenh.command.table.SharedArgs.DIM;

import java.util.Arrays;
import java.util.List;

import com.gtnewhorizons.marionettenh.command.CommandSpec;
import com.gtnewhorizons.marionettenh.command.CommandTable;

/** GregTech machines and ores. */
public final class GregTechSpecs {

    private GregTechSpecs() {}

    public static final List<CommandSpec> ALL = Arrays.asList(
        CommandSpec.of(
            "gt-machine",
            CommandTable.GREGTECH,
            "Everything about a GT machine: scanner text, power, progress, why it isn't running, and for a multiblock its structure errors and hatches.")
            .arg(integer("x", "Block x. Default is what the crosshair is on."))
            .arg(integer("y", "Block y."))
            .arg(integer("z", "Block z."))
            .arg(DIM)
            .arg(bool("check", "Force a structure check first.").def(Boolean.FALSE))
            .returns(
                "class, name, power and progress, scanner lines, and for a multiblock formed, structureErrors, checkRecipeResult, efficiency, maintenance and hatches with their contents. frozen when a server with nobody on has stopped ticking it, see chunk-load.")
            .onDedicated()
            .example("marionette gt-machine --check")
            .build(),
        CommandSpec.of(
            "gt-build",
            CommandTable.GREGTECH,
            "Build a GT multiblock's casings around its controller through StructureLib, the same as a creative hologram projector.")
            .arg(integer("x", "Block x. Default is what the crosshair is on."))
            .arg(integer("y", "Block y."))
            .arg(integer("z", "Block z."))
            .arg(DIM)
            .arg(
                integer("size", "Stack size given to the projector, which sets tier or length on most machines.")
                    .def(1L)
                    .range(1, 64))
            .returns("formed and structureErrors after a forced check. Hatches are not placed, use gt-place for those.")
            .onDedicated()
            .example("marionette gt-build")
            .build(),
        CommandSpec.of(
            "gt-place",
            CommandTable.GREGTECH,
            "Place a GT machine or hatch at a position through the item's own placement code, replacing what's there.")
            .arg(integer("id", "MetaTileEntity id, the meta of gregtech:gt.blockmachines.").required())
            .arg(integer("x", "Block x.").required())
            .arg(integer("y", "Block y.").required())
            .arg(integer("z", "Block z.").required())
            .arg(DIM)
            .arg(integer("facing", "Front facing, 0 down, 1 up, 2 north, 3 south, 4 west, 5 east.").range(0, 5))
            .returns("placed, the block and the machine's class and name.")
            .onDedicated()
            .example("marionette gt-place --id 301 --x 10 --y 4 --z 10 --facing 2")
            .build(),
        CommandSpec.of(
            "gt-feed",
            CommandTable.GREGTECH,
            "Give a GT machine power, items, fluid or maintenance, and optionally wait for a recipe to run. Items and fluid go in the way a conveyor or pipe would, so the machine can refuse them.")
            .arg(integer("x", "Block x. Default is what the crosshair is on."))
            .arg(integer("y", "Block y."))
            .arg(integer("z", "Block z."))
            .arg(DIM)
            .arg(bool("power", "Fill its energy buffer, or the energy hatches on a multiblock.").def(Boolean.FALSE))
            .arg(string("item", "Item to put in, modid:name or modid:name@meta, as items prints it."))
            .arg(
                integer("count", "How many of the item.").def(1L)
                    .range(1, 4096))
            .arg(string("fluid", "Fluid name to pump in."))
            .arg(
                integer("amount", "Millibuckets of the fluid.").def(1000L)
                    .range(1, Integer.MAX_VALUE))
            .arg(bool("fix", "Clear every maintenance problem on a multiblock.").def(Boolean.FALSE))
            .arg(
                bool(
                    "enable",
                    "Switch it on, as a soft mallet would. A machine that shut down on power loss stays off until"
                        + " then. run does this too.").def(Boolean.FALSE))
            .arg(
                bool("run", "Switch it on, keep it powered and wait for one recipe to start and finish.")
                    .def(Boolean.FALSE))
            .arg(SharedArgs.TIMEOUT_30)
            .returns(
                "What went in (item inserted, fluid filled, power), inventory, the same machine view as gt-machine, and with run: started, finished, recipeTicks and ticksWaited.")
            .onDedicated()
            .example("marionette gt-feed --x 10 --y 4 --z 10 --item minecraft:cobblestone --run")
            .build(),
        CommandSpec
            .of(
                "gt-ores",
                CommandTable.GREGTECH,
                "Place GregTech ores the way world gen does, so they count as natural and an ore drilling plant or"
                    + " miner takes them. One block, or a box with x2, y2 and z2.")
            .arg(
                string(
                    "material",
                    "Ore material by internal name, such as Copper or BandedIron. GT's own come first, bw: or gtpp:"
                        + " in front picks a bartworks or GT++ one.").required())
            .arg(bool("small", "Small ores instead.").def(Boolean.FALSE))
            .arg(
                string(
                    "stone",
                    "Stone type for blocks that aren't a stone already, air included, such as Stone, Netherrack or"
                        + " Endstone. Where there is stone, the ore takes on that stone like world gen does.")
                            .def("Stone"))
            .arg(integer("x", "Block x. Default is what the crosshair is on."))
            .arg(integer("y", "Block y."))
            .arg(integer("z", "Block z."))
            .arg(integer("x2", "Opposite corner x, for a box."))
            .arg(integer("y2", "Opposite corner y."))
            .arg(integer("z2", "Opposite corner z."))
            .arg(DIM)
            .returns(
                "material, small, placed, skipped, the block and meta at x, y, z, and natural, isSmall and stone as"
                    + " GT reads that ore back.")
            .onDedicated()
            .example("marionette gt-ores --material Copper --x 0 --y 10 --z 0 --x2 15 --y2 20 --z2 15")
            .build());
}
