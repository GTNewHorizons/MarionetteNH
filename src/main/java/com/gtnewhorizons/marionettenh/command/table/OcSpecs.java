package com.gtnewhorizons.marionettenh.command.table;

import static com.gtnewhorizons.marionettenh.command.ArgSpec.bool;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.choice;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.integer;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.number;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.string;
import static com.gtnewhorizons.marionettenh.command.table.SharedArgs.DIM;

import java.util.Arrays;
import java.util.List;

import com.gtnewhorizons.marionettenh.command.CommandSpec;
import com.gtnewhorizons.marionettenh.command.CommandTable;

/** OpenComputers. */
public final class OcSpecs {

    private OcSpecs() {}

    public static final List<CommandSpec> ALL = Arrays.asList(
        CommandSpec.of(
            "oc-analyze",
            CommandTable.WORLD,
            "What an OpenComputers geolyzer's analyze() reports for a block, without building a computer. Fires the same event the geolyzer does, so every mod's handler adds its fields.")
            .arg(integer("x", "Block x.").required())
            .arg(integer("y", "Block y.").required())
            .arg(integer("z", "Block z.").required())
            .arg(DIM)
            .returns("cancelled and data, the table a Lua script would get.")
            .onDedicated()
            .example("marionette oc-analyze --x 10 --y 4 --z 10")
            .build(),
        CommandSpec.of(
            "oc-call",
            CommandTable.WORLD,
            "Call a callback on the component OpenComputers gives a computer for a block face, such as getSensorInformation on a GT machine. It runs as for a computer that is on no network, so one that needs its neighbours on it won't work.")
            .arg(integer("x", "Block x.").required())
            .arg(integer("y", "Block y.").required())
            .arg(integer("z", "Block z.").required())
            .arg(DIM)
            .arg(choice("side", "Face the computer touches.", "down", "up", "north", "south", "west", "east").def("up"))
            .arg(string("method", "Callback name.").required())
            .arg(string("args", "What to pass it, a JSON list. Objects and lists in it become tables."))
            .returns(
                "environment (the class that answered), result as a script would see it, signals it sent the computer, and the callbacks the block has. Fails with callback_error and what it threw.")
            .onDedicated()
            .example("marionette oc-call --x 10 --y 4 --z 10 --method getSensorInformation")
            .example("marionette oc-call --x 10 --y 4 --z 10 --method getStackInSlot --args '[1]'")
            .build(),
        CommandSpec.of(
            "oc-run",
            CommandTable.WORLD,
            "Run a Lua script on a real OpenComputers computer in the world and get back what it printed and returned."
                + " Point it at an empty spot next to a cable or adapter and it puts a creative computer with OpenOS"
                + " there, or at a computer you already have. The script has everything OpenOS has, require and all.")
            .arg(integer("x", "Block x of the computer case, or of an empty spot for one.").required())
            .arg(integer("y", "Block y.").required())
            .arg(integer("z", "Block z.").required())
            .arg(DIM)
            .arg(string("code", "The script itself."))
            .arg(string("file", "The script, from this file.").localPath())
            .arg(string("args", "What the script gets as ..., a JSON list. Objects and lists in it become tables."))
            .arg(
                string(
                    "parts",
                    "More parts to put in first, comma separated, by OpenComputers' own names: redstoneCard1,"
                        + " internetCard, dataCard3. A computer it builds already has the best CPU, memory and"
                        + " graphics card."))
            .arg(
                bool(
                    "bare",
                    "Don't start OpenOS. The script then has only component, computer and unicode, as one on an EEPROM"
                        + " does, and starts at once.").def(Boolean.FALSE))
            .arg(
                bool("restart", "Run it on a computer that's on, which ends whatever that was doing.")
                    .def(Boolean.FALSE))
            .arg(number("timeout", "Give up after this many seconds, OpenOS starting included.").def(60L))
            .exactlyOneOf("code", "file")
            .returns(
                "built (whether it put the computer there, which stays, switched off), seconds, components (what kinds"
                    + " the script could reach), output (the lines it printed), screens (what the screens it has showed at the end, as oc-screen gives them) and result, the values it returned. The"
                    + " computer's own EEPROM is put back after, and OpenOS taken out again if it had to be lent. Fails with script_error and the Lua traceback, crashed"
                    + " when the computer itself went down, no_start, or timeout, all with the output so far.")
            .onDedicated()
            .example(
                "marionette oc-run --x 10 --y 4 --z 10 --code 'return require(\"component\").gt_machine.getName()'")
            .example("marionette oc-run --x 10 --y 4 --z 10 --file monitor.lua --args '[\"once\"]'")
            .build(),
        CommandSpec.of(
            "oc-screen",
            CommandTable.WORLD,
            "Read the text on an OpenComputers screen, and type on its keyboard or touch it, from anywhere and without"
                + " opening it. Any block of a bigger screen will do.")
            .arg(integer("x", "Block x of the screen.").required())
            .arg(integer("y", "Block y.").required())
            .arg(integer("z", "Block z.").required())
            .arg(DIM)
            .arg(string("type", "Type this first, a key at a time. A new line is Enter. Needs a keyboard next to it."))
            .arg(
                string(
                    "paste",
                    "Paste this, all at once. For long text, which is a tick a letter typed. Not every program takes"
                        + " a paste."))
            .arg(string("touch", "Touch it first, a column and a row from 1, such as \"12,5\"."))
            .returns(
                "width, height, on, and lines, without the empty ones at the bottom. After type, paste or touch it waits"
                    + " until the text has stood still for half a second, 10 seconds at most.")
            .onDedicated()
            .example("marionette oc-screen --x 10 --y 5 --z 10")
            .example("marionette oc-screen --x 10 --y 5 --z 10 --type $'ls\\n'")
            .build());
}
