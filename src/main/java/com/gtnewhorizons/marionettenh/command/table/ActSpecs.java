package com.gtnewhorizons.marionettenh.command.table;

import static com.gtnewhorizons.marionettenh.command.ArgSpec.bool;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.choice;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.integer;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.number;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.string;

import java.util.Arrays;
import java.util.List;

import com.gtnewhorizons.marionettenh.command.ArgSpec;
import com.gtnewhorizons.marionettenh.command.CommandSpec;
import com.gtnewhorizons.marionettenh.command.CommandTable;

/** Doing what a player does: clicks, keys, chat, worlds and servers. */
public final class ActSpecs {

    private static final ArgSpec EXPECT_SCREEN = string(
        "expect-screen",
        "After the click, wait for this screen to open, as wait-for --screen takes it (none for a screen to close). Fails"
            + " with screen_not_opened when it doesn't, or problem_logged when something threw meanwhile.");
    private static final ArgSpec SYNC = bool(
        "sync",
        "Then wait as the sync command does, until the server has handled it and its answers are in. Adds sync to the"
            + " reply, the screen open by then, and problem when an exception was logged in this game meanwhile.")
                .def(Boolean.FALSE);
    private static final ArgSpec SETTLE = bool(
        "settle",
        "First wait for the server and client to catch up, when something changed since they last did (a command, a"
            + " click, or anything at all on a dedicated server). About 0.2s. Without it a click straight after placing a"
            + " block can miss it, or be ignored by a GT machine that hasn't ticked yet, and nothing says so. Skipped"
            + " while the world is frozen.").def(Boolean.TRUE);

    private static final ArgSpec SCREEN_TICKS = integer("screen-ticks", "Client ticks to wait for --expect-screen.")
        .def(100L)
        .range(1, 2400);

    private static ArgSpec[] clickTarget(String verb) {
        return new ArgSpec[] {
            integer(
                "x",
                "Block x to " + verb
                    + ", with y and z. The crosshair is put on it and checked with the game's own raytrace before"
                    + " anything is pressed, and nothing is pressed when it lands elsewhere (wrong_target, with what it"
                    + " hit, the distance and reach)."),
            integer("y", "Block y, with x and z."), integer("z", "Block z, with x and y."),
            string(
                "side",
                "Face to " + verb + ": down, up, north, south, west, east or 0 to 5. Default is any face you can see."),
            bool(
                "move",
                "When the block can't be clicked from here (out of reach, behind something, or the face points away),"
                    + " teleport to a free spot in front of the face first, flying if you can. Singleplayer only.")
                        .def(Boolean.FALSE) };
    }

    private ActSpecs() {}

    public static final List<CommandSpec> ALL = Arrays.asList(
        CommandSpec.of(
            "click-slot",
            CommandTable.ACT,
            "Click a container slot with a real mouse event, through the normal GUI and NEI handling. The mouse stays on the slot afterwards.")
            .arg(integer("slot", "Container slot index, as listed by ui.").required())
            .arg(choice("button", "Mouse button.", "left", "right", "middle").def("left"))
            .arg(bool("shift", "Hold shift during the click.").def(Boolean.FALSE))
            .arg(string("with", "Other keys held during the click, comma separated, such as LCONTROL."))
            .arg(
                integer("settle-ticks", "Client ticks to wait for the server's answer afterwards.").def(5L)
                    .range(0, 400))
            .arg(SYNC)
            .returns(
                "slotBefore and slotAfter, cursorBefore and cursorAfter (the stack on the mouse), and changed, every slot"
                    + " that changed.")
            .example("marionette click-slot --slot 36 --button right")
            .build(),
        CommandSpec.of(
            "click-at",
            CommandTable.ACT,
            "Click a GUI point with a real mouse event. For buttons, NEI panels and lists. The button stays down for a tick, as a real one does.")
            .arg(integer("x", "GUI x, as listed by ui, with y. A point off the screen is refused."))
            .arg(integer("y", "GUI y, as listed by ui, with x."))
            .arg(
                string(
                    "text",
                    "Click the middle of the button with this label instead, ignoring case and colour codes. Part of a"
                        + " label is enough when only one button has it. Fails with no_button and the labels there"
                        + " are, ambiguous, or button_disabled when it stays greyed out for 2s (Respawn is grey for"
                        + " its first second, so clicking it straight after a death waits)."))
            .arg(choice("button", "Mouse button.", "left", "right", "middle").def("left"))
            .arg(bool("shift", "Hold shift during the click.").def(Boolean.FALSE))
            .arg(string("with", "Other keys held during the click, comma separated, such as LCONTROL."))
            .arg(bool("double", "Double click, which joins a server or opens a world in a list.").def(Boolean.FALSE))
            .arg(
                bool(
                    "quick",
                    "Press and let go in the same frame, so the game reads both in one tick, the way a fast real click often lands. Catches screens that open another from a click and break on the events left in that tick.")
                        .def(Boolean.FALSE))
            .arg(
                integer("settle-ticks", "Client ticks to wait afterwards.").def(2L)
                    .range(0, 400))
            .arg(EXPECT_SCREEN)
            .arg(SCREEN_TICKS)
            .exactlyOneOf("x", "text")
            .arg(SYNC)
            .returns("The point clicked and the screen before and after.")
            .example("marionette click-at --x 200 --y 120")
            .example("marionette click-at --text \"Singleplayer\" --expect-screen GuiSelectWorld")
            .build(),
        CommandSpec.of(
            "drag",
            CommandTable.ACT,
            "Press a mouse button at one GUI point, move to another a step a frame while it's held, and let go. Drags panels, sliders, item stacks and 3D views.")
            .arg(integer("x", "GUI x to press at, as listed by ui.").required())
            .arg(integer("y", "GUI y to press at.").required())
            .arg(integer("x2", "GUI x to let go at.").required())
            .arg(integer("y2", "GUI y to let go at.").required())
            .arg(choice("button", "Mouse button.", "left", "right", "middle").def("left"))
            .arg(
                integer("steps", "How many frames the move takes.").def(10L)
                    .range(1, 600))
            .arg(string("with", "Keys held meanwhile, comma separated, such as LSHIFT."))
            .arg(
                integer("settle-ticks", "Client ticks to wait afterwards.").def(2L)
                    .range(0, 400))
            .returns("Where it pressed and let go, and the screen before and after.")
            .example("marionette drag --x 200 --y 120 --x2 260 --y2 120")
            .build(),
        CommandSpec.of(
            "click-list",
            CommandTable.ACT,
            "Click a row of a scrolling list (GuiSlot) by index with a real mouse click, scrolling it into view first.")
            .arg(
                integer("index", "Row, as listed by ui under lists.").required()
                    .range(0, 1000000))
            .arg(
                integer("list", "Which list when the screen has more than one.").def(0L)
                    .range(0, 20))
            .arg(bool("double", "Double click, which joins a server or opens a world.").def(Boolean.FALSE))
            .arg(
                integer("settle-ticks", "Client ticks to wait afterwards.").def(2L)
                    .range(0, 400))
            .returns("The row, where it clicked, the selected row before and after, and the screen before and after.")
            .example("marionette click-list --index 3")
            .build(),
        CommandSpec.of(
            "scroll",
            CommandTable.ACT,
            "Turn the mouse wheel with real events. Scrolls lists, NEI and chat, or the hotbar with no screen open.")
            .arg(
                integer("amount", "Notches, positive scrolls up (away from you), negative down.").required()
                    .range(-200, 200))
            .arg(integer("x", "GUI x to scroll at, with y. Default is where the mouse is."))
            .arg(integer("y", "GUI y to scroll at, with x."))
            .arg(string("with", "Keys held meanwhile, comma separated, such as LSHIFT."))
            .arg(
                integer("settle-ticks", "Client ticks to wait afterwards.").def(2L)
                    .range(0, 400))
            .returns(
                "The screen, the hotbar slot before and after with no screen, and each list's scroll before and after.")
            .example("marionette scroll --amount -3 --x 200 --y 100")
            .build(),
        CommandSpec.of(
            "key",
            CommandTable.ACT,
            "Press a key with a real keyboard event. KeyBindings and GUIs see it normally. To close a screen use close: Escape with no screen open is refused, since it opens the pause menu and that pauses a singleplayer server.")
            .arg(
                string(
                    "key",
                    "LWJGL key name such as E, ESCAPE, RETURN or LSHIFT. The keyboard layout's name, such as LEFT SHIFT, works too.")
                        .required())
            .arg(
                string(
                    "with",
                    "Keys held around it, comma separated, such as F3 for F3+G or LSHIFT,LCONTROL. Pressed first, let go last."))
            .arg(
                integer("hold-ticks", "Client ticks to hold it down.").def(1L)
                    .range(1, 1200))
            .arg(
                bool("allow-pause", "Press Escape even with no screen open, to open the pause menu on purpose.")
                    .def(Boolean.FALSE))
            .arg(SYNC)
            .returns(
                "key, code, the keys held with it, the screen afterwards, and in the world actions, the bindings the"
                    + " game took as pressed, and actionsNotPressed, those on this key that something else beat to it.")
            .example("marionette key --key G --with F3")
            .build(),
        CommandSpec.of(
            "close",
            CommandTable.ACT,
            "Close the open screen with a real Escape, the way a player would. Does nothing when no screen is open, so unlike key --key ESCAPE it can never open the pause menu.")
            .returns(
                "closed, the screen it closed (null when none was open), and screen, what's open afterwards. Fails with not_closed when the screen ignores Escape, as the death screen does.")
            .example("marionette close")
            .build(),
        CommandSpec.of("type", CommandTable.ACT, "Type text with real keyboard events, into whatever has focus.")
            .arg(string("text", "ASCII letters, digits, space and common punctuation.").required())
            .returns(
                "typed count, the screen, and fieldText, what the focused text field holds afterwards, so text that didn't land shows.")
            .example("marionette type --text iron")
            .build(),
        CommandSpec
            .of(
                "chat-click",
                CommandTable.ACT,
                "Click a piece of chat text with a real mouse event, the way a player would.")
            .arg(string("text", "Regex on the clickable chat text.").required())
            .arg(
                integer("nth", "Which match to click, 0 is the newest.").def(0L)
                    .range(0, 1000))
            .arg(choice("button", "Mouse button.", "left", "right", "middle").def("left"))
            .arg(
                integer("settle-ticks", "Client ticks to wait afterwards.").def(2L)
                    .range(0, 200))
            .returns(
                "The text, its click action and value if vanilla can see one, where it clicked, and the screen before and after. Leaves chat open, as a real click does.")
            .example("marionette chat-click --text \"-605\"")
            .build(),
        CommandSpec.of(
            "chat-print",
            CommandTable.ACT,
            "Print a chat component into your own chat from JSON, read the same way a chat packet is, to check how custom components (GTNHLib's and other mods') deserialise and draw.")
            .arg(string("json", "The component as /tellraw JSON, custom components included.").required())
            .arg(
                bool(
                    "client-click",
                    "Also give it GTNHLib's ClientClickEvent, which adds a client_click event when the text is clicked (try chat-click).")
                        .def(Boolean.FALSE))
            .returns(
                "class, the formatted and plain text as the client draws it, and clientClick when one was attached.")
            .example("marionette chat-print --json '{\"text\":\"hello\"}' --client-click true")
            .build(),
        CommandSpec
            .of(
                "send-packet",
                CommandTable.ACT,
                "Send the server a payload written by hand on a mod's FML channel, the way a modified client would, to"
                    + " prove what a packet handler accepts. It goes out through the channel's own pipeline, so the"
                    + " server decodes and handles it like one the mod sent.")
            .arg(string("channel", "FML channel name, such as modularui or LogisticsPipes.").required())
            .arg(
                string(
                    "parts",
                    "JSON array of the payload in order. Each part is \"type:value\": byte, short, int and long"
                        + " (a number, #modid:name for an item's id or #block:modid:name for a block's), float,"
                        + " double, bool, varint, utf (varint length and UTF-8), text (UTF-8 bytes alone), hex,"
                        + " item (vanilla PacketBuffer stack, modid:name@meta{nbt}*count or null), nbt (vanilla"
                        + " compressed compound with its short length, or null) and gzipnbt (the gzip bytes"
                        + " alone). [\"varlen\", parts...], shortlen and intlen put the inner parts after their"
                        + " length in bytes.").required())
            .arg(
                integer("count", "How many times to send it.").def(1L)
                    .range(1, 1000))
            .arg(SYNC)
            .returns("channel, bytes (payload size), sent, and hex, the payload's first 256 bytes.")
            .example(
                "marionette send-packet --channel examplemod --parts '[\"byte:1\",\"utf:hello\",\"int:42\",\"bool:true\"]'")
            .build(),
        CommandSpec.of(
            "sync",
            CommandTable.ACT,
            "Wait until the server has handled everything this client has sent, run a tick on it, and its answers"
                + " have arrived. Use it instead of a sleep between doing something and checking what came of it,"
                + " most of all to show that nothing did. Works on any server, it asks for an ordinary tab completion.")
            .arg(
                integer("ticks", "Whole server ticks to let pass at least, after it has handled what was sent.").def(1L)
                    .range(0, 200))
            .arg(SharedArgs.TIMEOUT_30)
            .returns(
                "synced, serverTicks and ms. Doesn't wait for work the server put off for longer than those ticks."
                    + " Fails with frozen, game_paused or timeout when the server isn't answering.")
            .example("marionette sync")
            .build(),
        CommandSpec
            .of(
                "window-click",
                CommandTable.ACT,
                "Send the server a vanilla slot click written by hand, the way a modified client would, to prove what a"
                    + " container accepts. It skips the open screen and its checks, and no screen has to be open. For a"
                    + " click like a real player's use click-slot.")
            .arg(integer("slot", "Slot number in the server's container, -999 for outside the window.").required())
            .arg(
                integer(
                    "button",
                    "Mouse button. With mode 2 the hotbar slot 0 to 8, with mode 4 0 drops one and 1 the stack.")
                        .def(0L))
            .arg(
                integer(
                    "mode",
                    "0 click, 1 shift click, 2 hotbar number key, 3 middle click, 4 drop, 5 drag, 6 double click.")
                        .def(0L))
            .arg(
                integer(
                    "window",
                    "Window id. Default is the open container's, 0 being the player's inventory. The server counts"
                        + " up by one for each window it opens, 1 to 100, so the next one can be guessed."))
            .arg(
                integer("count", "How many times to send it.").def(1L)
                    .range(1, 1000))
            .arg(SYNC)
            .returns(
                "window, slot, button, mode and sent. Without --sync the server's answer isn't waited for."
                    + " Read the container afterwards with ui or peek.")
            .example("marionette window-click --slot 0 --button 0 --mode 2")
            .build(),
        CommandSpec.of("look", CommandTable.ACT, "Turn the player, by angles or towards a world position.")
            .arg(number("yaw", "Yaw in degrees."))
            .arg(number("pitch", "Pitch in degrees, 90 is straight down.").range(-90, 90))
            .arg(number("x", "World x to look at, with y and z."))
            .arg(number("y", "World y to look at, with x and z."))
            .arg(number("z", "World z to look at, with x and y."))
            .returns("yaw, pitch and what the crosshair is on afterwards.")
            .example("marionette look --pitch 90")
            .build(),
        CommandSpec.of(
            "use",
            CommandTable.ACT,
            "Right click in the world with a real mouse event, or whatever the controls have use on (see bind). Places"
                + " blocks, opens machines. With --x --y --z it aims at that block first, so a click a little off"
                + " can't land on the block next to it.")
            .arg(
                integer("ticks", "Client ticks to hold the button.").def(1L)
                    .range(1, 12000))
            .args(clickTarget("use"))
            .arg(bool("pick", "Middle click (pick block) instead, which some tools act on.").def(Boolean.FALSE))
            .arg(string("with", "Keys held during the click, comma separated, such as LSHIFT to sneak."))
            .arg(EXPECT_SCREEN)
            .arg(SCREEN_TICKS)
            .arg(SETTLE)
            .arg(SYNC)
            .returns(
                "What the crosshair was on before and after and the screen afterwards, movedTo after a --move and settledMs when it waited first.")
            .example("marionette use")
            .example("marionette use --x 10 --y 4 --z 10 --side up --move --expect-screen GuiContainer")
            .build(),
        CommandSpec.of(
            "attack",
            CommandTable.ACT,
            "Left click in the world with a real mouse event, or whatever the controls have attack on (see bind), held"
                + " long enough to break things. With --x --y --z it aims at that block first.")
            .arg(
                integer("ticks", "Client ticks to hold the button.").def(1L)
                    .range(1, 12000))
            .args(clickTarget("attack"))
            .arg(string("with", "Keys held during the click, comma separated, such as LSHIFT to sneak."))
            .arg(EXPECT_SCREEN)
            .arg(SCREEN_TICKS)
            .arg(SETTLE)
            .arg(SYNC)
            .returns(
                "What the crosshair was on before and after, movedTo after a --move and settledMs when it waited first.")
            .example("marionette attack --ticks 40")
            .build(),
        CommandSpec.of(
            "bind",
            CommandTable.ACT,
            "See what the game's controls are bound to, or bind an action to another key for a test. use, attack and"
                + " play press whatever is bound. For bugs that only show with someone's own controls, or with an"
                + " action on a mouse button or a key two mods share.")
            .arg(string("action", "The action: attack, key.attack or its name in the controls menu."))
            .arg(
                string(
                    "key",
                    "What to bind it to: an LWJGL key name such as F or LCONTROL, BUTTON0 for the left mouse button,"
                        + " BUTTON1 for the right, or NONE."))
            .arg(
                string(
                    "with",
                    "CONTROL, SHIFT or ALT to bind the key together with, where the game has Controlling. Left out, the"
                        + " key counts alone."))
            .arg(string("filter", "Only list actions whose id, name or key, such as CONTROL+D, matches this regex."))
            .arg(bool("undo", "Put back every binding this changed since the game started.").def(Boolean.FALSE))
            .returns(
                "bindings with action, label, category, key, with for a combo, default when it isn't on that, and with"
                    + " Controlling context, where it counts. After binding also before, and alsoOn when other actions"
                    + " have the same key. undone with undo.")
            .example("marionette bind --action attack --key F")
            .build(),
        CommandSpec.of(
            "play",
            CommandTable.ACT,
            "Run a list of timed inputs inside the game, a tick at a time: walk, jump, turn, mine, fight. Every step"
                + " lasts exactly the ticks it says (20 a second), where a command each would cost a few frames"
                + " between them. Keys go through whatever the game's controls bind them to.")
            .arg(
                string(
                    "steps",
                    "Steps split by commas or new lines. Keys: forward, back, left, right, jump, sneak, sprint, attack,"
                        + " use, pick, drop, inventory or an LWJGL key name. `jump` or `forward sprint 20` holds them"
                        + " together for that many ticks (1 when left out), then lets go. `hold forward` keeps one"
                        + " down over the steps after it, `release forward` lets go, `release` lets go of everything."
                        + " `wait 10`. `slot 3` picks a hotbar slot (0 to 8). `look YAW PITCH 10`, `turn DYAW DPITCH"
                        + " 10` and `look-at X Y Z 10` turn over that many ticks. `track Zombie` keeps the crosshair on"
                        + " the nearest one (a class, entity or player name), `track off` stops. `go X Z` walks there,"
                        + " jumping up steps, and takes sprint or sneak after it. `until ground` waits, for ground, air,"
                        + " water, blocked, hurt, gone (what was tracked), screen NAME, target NAME (none for neither),"
                        + " or x, y, z, health, food, speed (blocks a second), distance (to what is tracked) or fall"
                        + " with <, <=, > or >= and a number, for 200 ticks unless `within TICKS` follows. `repeat 5`"
                        + " or `repeat until gone` does the steps up to `end` again.").required())
            .arg(
                integer("trace", "Note the position and angles every this many ticks, 0 for never.").def(0L)
                    .range(0, 1200))
            .arg(SharedArgs.TIMEOUT_30)
            .arg(SYNC)
            .returns(
                "ticks, from and to (x, y of the feet, z), highestY, onGround, health, damageTaken, target, the screen,"
                    + " and steps, each with the tick it began, how many it took and where it left the player (the"
                    + " first 200). trace has tick, x, y, z, yaw, pitch and onGround. A failure says the same up to"
                    + " there and which step: condition_not_met, stuck when go gets no closer for 60 ticks,"
                    + " no_entity, timeout. Whatever happens every key is let go.")
            .example("marionette play --steps \"look 0 0, hold forward sprint, wait 10, jump, until ground, release\"")
            .example(
                "marionette play --steps \"slot 0, track Zombie, repeat until gone, until distance < 3, attack, wait 10, end\"")
            .build(),
        CommandSpec.of("chat", CommandTable.ACT, "Send a chat message or /command as the player would.")
            .arg(string("text", "Message, or a command with its leading slash.").required())
            .arg(
                integer("reply-ticks", "Client ticks to collect the answer for.").def(3L)
                    .range(0, 200))
            .arg(
                bool(
                    "fail-on-problems",
                    "With a /command, also fail when a new exception is logged during the reply ticks. On by"
                        + " default, see wait-for."))
            .returns(
                "{sent:true} and replies, the chat lines that arrived in those ticks. A /command fails when it"
                    + " answers in red, the way vanilla and Forge say a command failed: code unknown_command,"
                    + " no_permission, command_usage or command_failed, with the replies and its translation key. It"
                    + " also fails with command_failed when it threw (the problem and its stack are in the error),"
                    + " or a client command failed. Give enough reply-ticks for the server's answer to arrive.")
            .example("marionette chat --text \"/give @p minecraft:stone 64\"")
            .build(),
        CommandSpec.of("world", CommandTable.ACT, "Create or load a singleplayer world from the main menu.")
            .arg(
                string("name", "Save folder name. Letters, digits, spaces, dash and underscore.")
                    .def("marionette-test"))
            .arg(
                integer("seed", "World seed.").wide()
                    .def(1L))
            .arg(
                choice(
                    "mode",
                    "Game mode. Survival by default, creative redirects the inventory screen.",
                    "survival",
                    "creative").def("survival"))
            .arg(bool("flat", "Superflat world.").def(Boolean.TRUE))
            .arg(bool("cheats", "Allow commands, needed for /give.").def(Boolean.TRUE))
            .arg(
                bool(
                    "leave",
                    "Leave the world you are in for the main menu, and wait until it has saved and stopped. Also"
                        + " shuts down the server of a singleplayer join that got stuck.").def(Boolean.FALSE))
            .arg(
                number(
                    "timeout",
                    "With --leave, give up after this many seconds. A full pack can take a while to save.").def(120L))
            .arg(
                string(
                    "snapshot",
                    "Copy the save called name aside under this snapshot name, for restore. The world can't be loaded."))
            .arg(
                string(
                    "restore",
                    "Put this snapshot back as the save called name, then load it, for a known starting state."))
            .arg(bool("snapshots", "List the snapshots.").def(Boolean.FALSE))
            .arg(
                bool(
                    "lan",
                    "Open the world you are in to LAN for a second player (see launch --username), with account checks"
                        + " off so a dev client gets in. Players joining start in creative.").def(Boolean.FALSE))
            .atMostOneOf("leave", "snapshot", "restore", "snapshots", "lan")
            .returns(
                "{starting:true}, follow with wait-for --world true. leave: left and seconds. snapshot: files and"
                    + " bytes. restore: what came back, then starting. snapshots: the list. lan: port.")
            .example("marionette world --name mytest")
            .build(),
        CommandSpec.of(
            "connect",
            CommandTable.ACT,
            "Join a multiplayer server from the menus, the same way Direct Connect does, and wait until in the world.")
            .arg(string("address", "host or host:port.").required())
            .arg(
                number(
                    "timeout",
                    "Give up after this many seconds. A server that says it is still starting is tried again until then.")
                        .def(120L))
            .returns(
                "connected, address, seconds, the screen, and tries when it took more than one. Fails with code disconnected and the server's reason when it won't let you in.")
            .example("marionette connect --address localhost:25565")
            .build(),
        CommandSpec
            .of(
                "language",
                CommandTable.ACT,
                "Switch the game's language and reload resources, the same as picking it in the language screen.")
            .arg(string("code", "Language code such as ru_RU or zh_CN. Leave out to list them."))
            .arg(number("timeout", "Give up after this many seconds, a full pack reload is slow.").def(600L))
            .returns(
                "current, previous, unicode, bidirectional and seconds the reload took. Without code: current and every available language.")
            .example("marionette language --code ru_RU")
            .build(),
        CommandSpec
            .of(
                "input-lock",
                CommandTable.ACT,
                "Lock your real mouse and keyboard out of the game, so only Marionette drives it. No keys, chat,"
                    + " Escape, looking or clicks get through, and the game never grabs the cursor. On by default"
                    + " after launch.")
            .arg(bool("off", "Give the game back to the real mouse and keyboard.").def(Boolean.FALSE))
            .returns("inputLocked, and mouseGrabbed, which is false while locked.")
            .example("marionette input-lock --off")
            .build());
}
