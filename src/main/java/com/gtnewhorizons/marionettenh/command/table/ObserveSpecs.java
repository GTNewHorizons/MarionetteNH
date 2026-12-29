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

/** Reading what a game shows and logs. */
public final class ObserveSpecs {

    private ObserveSpecs() {}

    public static final List<CommandSpec> ALL = Arrays.asList(
        CommandSpec.of(
            "state",
            CommandTable.OBSERVE,
            "Snapshot of the client: screen, world, player, ticks, fps, event cursor.")
            .returns(
                "Screen, world, player, what the crosshair is on, tick counters, fps and the event cursor. The player's y is at the eyes, feetY is the feet. On a dedicated server: worlds (frozen on one that stopped ticking its entities and tile entities because it has no players and no chunk tickets), and players as the player command gives them.")
            .onDedicated()
            .example("marionette state")
            .build(),
        CommandSpec
            .of(
                "threads",
                CommandTable.OBSERVE,
                "Show what the game's threads are doing. Still answers when the game is hung.")
            .arg(string("filter", "Only threads whose name matches this regex."))
            .arg(
                integer("frames", "Most stack frames per thread.").def(20L)
                    .range(1, 500))
            .returns("count, and threads with name, state and stack, sorted by name.")
            .socketThread()
            .onDedicated()
            .example("marionette threads --filter \"Server thread\"")
            .build(),
        CommandSpec
            .of(
                "packets",
                CommandTable.OBSERVE,
                "Watch what crosses the wire for a few seconds: every packet by class and FML channel, how many and"
                    + " how many bytes each way. For when the server has something and the client doesn't.")
            .arg(number("seconds", "How long to watch.").def(5L))
            .arg(
                choice(
                    "side",
                    "Whose connection. client is this client's own, server is every player's on the server (the"
                        + " integrated one in singleplayer). Default is client in a client.",
                    "client",
                    "server"))
            .arg(string("class", "Also dump the fields of packets whose class or channel matches this regex."))
            .arg(
                integer("limit", "Most packets to dump.").def(20L)
                    .range(1, 1000))
            .returns(
                "side, seconds, connections, received and sent (packet, count, bytes) busiest first, totals, and with"
                    + " class the dumps (direction, packet, msAfterStart, fields). Bytes are the frame sizes on a real"
                    + " connection. Singleplayer never encodes packets, so there only custom payloads have bytes.")
            .onDedicated()
            .example("marionette packets --seconds 5 --class gregtech")
            .build(),
        CommandSpec.of(
            "player",
            CommandTable.OBSERVE,
            "What the server has down for a player, which isn't always what their client shows: a screen can be open"
                + " on the client after the server refused it, or the held slots can differ.")
            .arg(string("player", "Player name. Default is you, or the only player on a server."))
            .arg(bool("inventory", "Add armor and main, every occupied slot as the server has it.").def(Boolean.FALSE))
            .returns(
                "name, dimension, x, y (the feet), z, yaw, pitch, gameMode, health, food, dead, onGround, flying,"
                    + " sneaking, hotbarSlot, held, cursor (the stack on the mouse), container (class, window and slots"
                    + " of what the server has open for them, null for only their inventory) and riding. With inventory also armor and main, each slot's index"
                    + " and item.")
            .onDedicated()
            .example("marionette player --inventory")
            .example("marionette @server player --player Developer")
            .build(),
        CommandSpec.of(
            "inventory",
            CommandTable.OBSERVE,
            "The player's inventory as the client has it, without needing a screen open. For what the server has, use player --inventory.")
            .returns(
                "hotbarSlot, held (the item in the hand), cursor (the stack on the mouse), armor and main, the last two with"
                    + " the index and item of every occupied slot.")
            .example("marionette inventory")
            .build(),
        CommandSpec.of(
            "ui",
            CommandTable.OBSERVE,
            "Widgets of the open screen: buttons, text fields, container slots, lists.")
            .arg(bool("empty-slots", "Include empty container slots.").def(Boolean.FALSE))
            .returns(
                "Screen class and size. Buttons and fields with GUI coordinates, slots with their contents, cursor (the stack on the mouse), ModularUI widgets as well."
                    + " Scrolling lists (GuiSlot, like languages, worlds and servers) with size, selection, scroll and where each visible row is.")
            .example("marionette ui")
            .build(),
        CommandSpec.of(
            "tooltip",
            CommandTable.OBSERVE,
            "Hover the real mouse over a slot or point and capture what NEI actually draws. Or read the tooltip of the held or a hotbar item with no screen open.")
            .arg(integer("slot", "Container slot index, as listed by ui."))
            .arg(integer("x", "GUI x to hover, with y."))
            .arg(integer("y", "GUI y to hover, with x."))
            .arg(bool("held", "The item in the player's hand. No screen needed."))
            .arg(integer("hotbar", "Hotbar slot 0 to 8. No screen needed.").range(0, 8))
            .arg(
                integer("frames", "Frames to hover before giving up on a tooltip.").def(5L)
                    .range(1, 600))
            .exactlyOneOf("slot", "x", "held", "hotbar")
            .returns(
                "Lines with formatting codes, the same lines as plain text, and the hovered item. For held and hotbar also"
                    + " glint, rarity and lore, built the way the pack's tooltip mod would draw them.")
            .example("marionette tooltip --slot 9")
            .build(),
        CommandSpec
            .of(
                "events",
                CommandTable.OBSERVE,
                "Read the event log from a cursor. Screen changes, chat, world changes, input, and trouble: a"
                    + " death, disconnect, crash or error screen opening, or a singleplayer join stuck for a"
                    + " minute.")
            .arg(
                integer(
                    "since",
                    "Return events after this sequence number. state's eventCursor is the newest, to see only what comes after it.")
                        .wide()
                        .def(0L))
            .arg(
                integer("limit", "Most events to return.").def(200L)
                    .range(1, 4096))
            .arg(string("type", "Only this event type."))
            .returns(
                "events, next (pass as since to continue) and dropped (true when the ring buffer overran your"
                    + " cursor). A chat event has local when client code printed the line rather than the server"
                    + " sending it.")
            .example("marionette events --since 42")
            .build(),
        CommandSpec.of("logs", CommandTable.OBSERVE, "Tail a game log, or read the newest crash report.")
            .arg(
                choice(
                    "source",
                    "Which log to read. Default is latest, or with problems fml, which has every mod's lines.",
                    "latest",
                    "fml",
                    "crash"))
            .arg(
                integer("lines", "Most lines to return.").def(200L)
                    .range(1, 100000))
            .arg(string("grep", "Only lines matching this regex."))
            .arg(
                bool("problems", "Instead of lines, list the errors, fatals and stack traces, repeats folded together.")
                    .def(Boolean.FALSE))
            .arg(bool("warnings", "With problems, count WARN lines too.").def(Boolean.FALSE))
            .arg(
                integer(
                    "cursor",
                    "With problems, only look at what was logged after this cursor, as returned by an earlier call"
                        + " or by launch.").wide()
                            .range(0, Long.MAX_VALUE))
            .arg(
                bool(
                    "since-launch",
                    "With problems, leave out what was logged while the game launch started was loading, when even a"
                        + " healthy one logs a few errors. Errors from joining a world still show.").def(Boolean.FALSE))
            .arg(
                string(
                    "baseline",
                    "With problems, leave out the ones listed in this file, as save-baseline wrote it. For the"
                        + " errors a pack always logs while loading.").localPath())
            .arg(
                string(
                    "save-baseline",
                    "With problems, write every problem found (and any baseline's) to this file, to pass as"
                        + " baseline next time.").localPath())
            .atMostOneOf("cursor", "since-launch")
            .returns(
                "path, lines, total line count and the charset it was decoded with. When the game is gone the CLI"
                    + " reads the files itself and marks the reply offline:true. With problems: distinct, occurrences,"
                    + " problems (level, logger, thread, message, count, line, stack) and cursor, to pass back next time"
                    + " so only new ones show. since-launch adds a note when launch didn't start this game, and then"
                    + " lists everything.")
            .offline()
            .onDedicated()
            .example("marionette logs --problems --since-launch")
            .example("marionette logs --source crash")
            .build(),
        CommandSpec
            .of(
                "wait-for",
                CommandTable.OBSERVE,
                "Block until a condition holds. Time passes in the game while this waits, other commands still run.")
            .arg(
                bool(
                    "ready",
                    "Wait until the game has finished loading. Works before the socket is up, and with any pack's menu."))
            .arg(string("screen", "Screen class simple name, or none for no screen."))
            .arg(bool("world", "Wait until in a world (true) or out of one (false)."))
            .arg(integer("ticks", "Wait this many client ticks.").range(1, 1000000))
            .arg(string("event", "Wait for an event of this type after since."))
            .arg(string("item", "Wait for this registry name in the slot given by slot."))
            .arg(string("log", "Wait for a new log line matching this regex."))
            .arg(bool("log-from-start", "With log, also search what is already in the log.").def(Boolean.FALSE))
            .arg(integer("slot", "Container slot index for item."))
            .arg(
                string(
                    "peek",
                    "Wait on a value read like peek reads it, a path such as mMetaTileEntity.mMaxProgresstime. Give"
                        + " equals, changes or another check with it."))
            .arg(
                string(
                    "file",
                    "Wait until this file is written: created or changed after the wait starts, then left alone for"
                        + " half a second. Relative to the folder the command runs in. For a report a command"
                        + " writes when it's done, instead of a sleep loop.").localPath())
            .arg(
                bool(
                    "exists",
                    "With file, an old copy counts too: wait until it exists and isn't empty. Delete it first for a"
                        + " fresh result."))
            .arg(
                integer("show", "With file, put this many of its last lines in the reply.").def(0L)
                    .range(0, 200))
            .arg(string("equals", "With peek, wait until the value is this: the same text, number or JSON."))
            .arg(string("not-equals", "With peek, wait until the value is anything but this."))
            .arg(
                string(
                    "matches",
                    "With peek, wait until the value matches this regex. With file, until a line of the file"
                        + " does, for a file written bit by bit."))
            .arg(number("min", "With peek, wait until the value is at least this."))
            .arg(number("max", "With peek, wait until the value is at most this."))
            .arg(
                bool("changes", "With peek, wait until the value is different from what it is now.").def(Boolean.FALSE))
            .arg(
                choice(
                    "root",
                    "With peek, where the path starts, as in peek.",
                    "tile",
                    "world",
                    "server",
                    "player",
                    "mc",
                    "screen",
                    "class").def("tile"))
            .arg(string("class", "With peek and root class, the class whose statics to read."))
            .arg(choice("side", "With peek, which side to read.", "server", "client").def("server"))
            .arg(integer("x", "With peek, block x. Default is what the crosshair is on."))
            .arg(integer("y", "With peek, block y."))
            .arg(integer("z", "With peek, block z."))
            .arg(integer("dim", "With peek, dimension. Default is the player's."))
            .arg(
                number(
                    "stuck",
                    "With peek or file, fail with code stuck once the value (or the file, after it first changes)"
                        + " hasn't changed for this many seconds. For a machine or job that stops making progress."))
            .arg(
                bool(
                    "fail-on-problems",
                    "Fail at once with code problem_logged when a new exception (a stack trace, or a FATAL) is"
                        + " logged during the wait. Ones that kept repeating before the wait started don't count."
                        + " On by default for screen, event, item, log, peek and file, off for ready, world and"
                        + " ticks."))
            .arg(string("fail-log", "Also fail at once, with code fail_log, on a new log line matching this regex."))
            .arg(string("ignore-log", "Leave log problems whose message matches this regex out of fail-on-problems."))
            .arg(
                number(
                    "since",
                    "With event: the event cursor to look from. Default is the current cursor. With file: a copy"
                        + " written since this time, in epoch milliseconds, counts as if the wait had"
                        + " started then. still_waiting's next command sets it, to pick a file wait back up."))
            .arg(
                integer("from-byte", "With file and matches: read on from this byte. still_waiting sets it too.")
                    .range(0, Long.MAX_VALUE))
            .arg(SharedArgs.ROOT_PLAYER)
            .arg(SharedArgs.TIMEOUT_30)
            .exactlyOneOf("ready", "screen", "world", "ticks", "event", "item", "log", "peek", "file")
            .returns(
                "matched:true, waitedMs and the screen now open, with peek also value, first and polls, and with"
                    + " file its path, bytes, modified, the matching line and tail. Fails with code timeout when the"
                    + " condition never held, says which screen is open, what the value was or what the file looks"
                    + " like, and how long the same wait has taken here before. Fails early with code stuck, with"
                    + " problem_logged and the problem (message and stack) when something threw, and with fail_log"
                    + " and the line. A wait that would outlast the shell call it runs in, where that has a limit (see"
                    + " launch) fails with still_waiting and next, the command that waits the rest. Fails at once"
                    + " with code trouble when a death, disconnect, crash or error screen"
                    + " opens meanwhile, unless that screen is what it waits for, or a singleplayer join is stuck"
                    + " for a minute, and so does every other command that takes a while.")
            .onDedicated()
            .example("marionette wait-for --peek mMetaTileEntity.mMaxProgresstime --equals 0 --x 10 --y 4 --z 10")
            .example("marionette wait-for --file run/client/report.log --matches \"^Checked \\d+\" --timeout 600")
            .build(),
        CommandSpec
            .of(
                "screenshot",
                CommandTable.OBSERVE,
                "Save a screenshot of the finished frame through the game's own path.")
            .arg(string("name", "File name without .png. Letters, digits, dot, dash and underscore."))
            .arg(bool("clean", "Hide the HUD and chat for this shot, like F1.").def(Boolean.FALSE))
            .arg(
                string(
                    "count",
                    "Count pixels in this region, x0,y0,x1,y1 in image pixels from the top left, ends included. Whole"
                        + " image when only colours are given."))
            .arg(string("rgb-min", "Lowest r,g,b a counted pixel may have, 0 to 255 each. Default 0,0,0."))
            .arg(string("rgb-max", "Highest r,g,b a counted pixel may have. Default 255,255,255."))
            .arg(
                string(
                    "diff",
                    "Compare with an earlier screenshot of this name (no .png) and say how many pixels differ."))
            .arg(
                integer("tolerance", "With diff, how far apart a colour channel may be before a pixel counts.").def(0L)
                    .range(0, 255))
            .arg(
                string(
                    "ignore",
                    "With diff, regions to leave out, x0,y0,x1,y1 each, separated by ;. For clouds, the held item's"
                        + " bob or the HUD, which move between two shots of the same scene."))
            .arg(string("diff-region", "With diff, only compare inside this region, x0,y0,x1,y1."))
            .arg(
                string(
                    "hover",
                    "Hold the mouse at this GUI point, x,y, for a few frames first and during the shot. Works on any"
                        + " open screen, for chat hovers and button tooltips that tooltip can't reach."))
            .arg(
                bool(
                    "no-hover",
                    "Take the mouse off everything first, to the screen's top left corner. A click leaves it where it"
                        + " clicked, and that slot's tooltip then covers the stack count.").def(Boolean.FALSE))
            .atMostOneOf("hover", "no-hover")
            .returns(
                "path, width, height, bytes and the open screen, hoveredSlot when the mouse is on a stack, and a warning when a tooltip, the chat or the pause menu got into the shot. With count or a colour: region, total, matched, fraction and the mean colour of the region."
                    + " With diff: same, different, fraction, maxDelta, meanDelta, the box around what changed, and image,"
                    + " a copy with the changed pixels in magenta.")
            .example("marionette screenshot --name after-click")
            .build(),
        CommandSpec.of(
            "video",
            CommandTable.OBSERVE,
            "Record the game's picture and sound to a file. --seconds records that long and answers when the file is ready, --start answers at once and --stop ends it. The sound is the game's own, mixed again inside the game, so it needs no loopback device, leaves out every other program and works in a muted game. Without any of them, says how a recording is getting on.")
            .arg(
                number("seconds", "How long to record. With --start, when to stop by itself. Default there is 600.")
                    .range(1, 3600))
            .arg(bool("start", "Start recording and carry on, for the commands that come next.").def(Boolean.FALSE))
            .arg(bool("stop", "Stop recording and wait for the file.").def(Boolean.FALSE))
            .arg(
                string(
                    "name",
                    "File name without its ending, inside marionette/videos. Letters, digits, dot, dash and underscore."))
            .arg(
                integer("fps", "Most frames a second. A frame the game never drew isn't made up.").def(30L)
                    .range(1, 120))
            .arg(
                integer("width", "Width in pixels, the height follows. Never bigger than the window.").def(1280L)
                    .range(160, 3840))
            .arg(bool("audio", "Record the sound too.").def(Boolean.TRUE))
            .arg(
                choice(
                    "format",
                    "mp4 is H.264, made by the ffmpeg on the PATH or in MARIONETTE_FFMPEG, or by macOS itself. With"
                        + " neither it stays the mov it's recorded as, Motion JPEG, which needs nothing but is up"
                        + " to ten times the size and which VLC and mpv play.",
                    "mp4",
                    "mov").def("mp4"))
            .arg(
                integer("sheet", "Frames to put side by side in one PNG with their times, to look at. 0 for none.")
                    .def(12L)
                    .range(0, 64))
            .atMostOneOf("start", "stop")
            .returns(
                "file, seconds, width, height, frames, fps, dropped (frames left out because compressing them fell behind), bytes, sheet, grabMs and worstGrabMs (what a frame costs the game), and audio with every sound heard: its name, times, firstAt in seconds and volume."
                    + " audio.none says why there's no sound. Sounds a mod plays through OpenAL itself aren't in it.")
            .example("marionette video --seconds 10 --name portal")
            .build());
}
