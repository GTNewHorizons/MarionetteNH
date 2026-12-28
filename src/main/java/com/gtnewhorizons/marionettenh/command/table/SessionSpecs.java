package com.gtnewhorizons.marionettenh.command.table;

import static com.gtnewhorizons.marionettenh.command.ArgSpec.bool;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.integer;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.number;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.string;

import java.util.Arrays;
import java.util.List;

import com.gtnewhorizons.marionettenh.command.CommandSpec;
import com.gtnewhorizons.marionettenh.command.CommandTable;

/** Finding, starting, stopping and watching games. */
public final class SessionSpecs {

    private SessionSpecs() {}

    public static final List<CommandSpec> ALL = Arrays.asList(
        CommandSpec
            .of(
                "version",
                CommandTable.SESSION,
                "Which Marionette this CLI is. bin/marionette runs the release built from master's last commit that"
                    + " built and passed its tests (scripts/release.py, started by the git hooks after every commit),"
                    + " bin/marionette-dev the working tree's build/cli. Needs no game.")
            .returns(
                "cli (the jar), release, commit, subject and built, or release null with a note for a working tree"
                    + " build. master is master's commit now and upToDate whether this release is it, and when it"
                    + " isn't, current (a newer release the next call runs), failed (master's commit didn't build,"
                    + " with its log) or building, and a hint.")
            .cliOnly()
            .example("marionette version")
            .build(),
        CommandSpec.of("hello", CommandTable.SESSION, "Check the connection and see which game is on the other end.")
            .returns(
                "Mod, Minecraft and Java versions, game folder, input backend, whether the client thread is"
                    + " pumping, how long since its last frame, and its stack when it looks stuck. label is what"
                    + " Marionette put in the title bar, trouble the death, crash or error screen open now (see"
                    + " monitor). idle says how long nothing has used the game and when it closes because of that,"
                    + " see keep, and a server adds players.")
            .socketThread()
            .onDedicated()
            .example("marionette hello")
            .build(),
        CommandSpec.of(
            "launch",
            CommandTable.SESSION,
            "Start the game from a Gradle task and block until it has loaded. Fails straight away if the launch dies. FML's missing blocks/items screen and other startup questions get answered yes (pass --jvm -Dfml.queryResult=cancel for no).")
            .arg(string("task", "Gradle task to run.").def("runClient"))
            .arg(string("command", "Run this shell command instead of Gradle. Needs --dir."))
            .arg(
                string(
                    "gradle-args",
                    "More Gradle arguments, space separated. To test another repo's mod in this repo's Java 17 pack:"
                        + " --task runFullPackClient17 --gradle-args -PfullPack.extraMods=../GT5-Unofficial/build/libs/gregtech.jar"))
            .arg(string("project", "Folder with gradlew in it. Default is the current folder."))
            .arg(
                string(
                    "world",
                    "Also load or create this world and wait until you are in it, then make the player safe (see"
                        + " safe) unless --safe false."))
            .arg(
                bool(
                    "safe",
                    "With --world, run safe once in the world: creative, flying, peaceful, no mob spawning and no"
                        + " hostile mob near. false for a test that needs survival or mobs.").def(Boolean.TRUE))
            .arg(
                bool(
                    "sound",
                    "Keep the game's sound on. By default it starts muted, saved in options.txt as well, and hello"
                        + " says muted.").def(Boolean.FALSE))
            .arg(
                string(
                    "server-args",
                    "Arguments for a dedicated server itself, space separated, such as --port 25566 or --world bench"
                        + " for a world of its own. A later --replay keeps them."))
            .arg(string("server", "Also join this server, host or host:port, and wait until you are in."))
            .arg(bool("restart", "Stop a game already running in that folder first.").def(Boolean.FALSE))
            .arg(
                string(
                    "keep",
                    "Hold the game open for this long whether anything uses it or not, such as 3h, see keep. For a"
                        + " long test nobody sends commands to. Without it an idle game closes itself."))
            .arg(
                string(
                    "jvm",
                    "Extra JVM arguments for this launch, such as -Duser.language=de. A later --replay leaves them out."))
            .arg(
                string(
                    "without-mod",
                    "Modids, comma separated, whose jars in mods/ sit out this run. They go back on stop or the next launch."
                        + " Refused while another game loads from the same mods/, see mods-in-use."))
            .arg(
                string(
                    "with-mod",
                    "With replay: jars, comma separated, to load this run in place of the pack's own jars of the same"
                        + " mods, to compare a fix with what the pack ships. The pack's go back on stop or the next"
                        + " launch. Refused while another game loads from the same mods/. A change to method bodies"
                        + " alone is quicker with hotswap --from. For a server and a client, launch each with it."))
            .arg(
                string(
                    "renderdoc",
                    "Load RenderDoc into the game before its window opens, so capture-frame works. Path to renderdoc.dll or"
                        + " librenderdoc.so, or true for the usual install folder."))
            .arg(
                bool(
                    "input-lock",
                    "Lock the real mouse and keyboard out from the first frame, see input-lock. false leaves them working.")
                        .def(Boolean.TRUE))
            .arg(
                string(
                    "label",
                    "Put this in the window's title bar from the moment the mod loads, so you can tell whose game"
                        + " it is. Under an agent session it is the agent and the session's name when left out, with the"
                        + " instance or username after it. See window-title."))
            .arg(
                bool(
                    "install",
                    "Put the Marionette jar that goes with this CLI in the game's mods/ first (its release's for"
                        + " bin/marionette, the newest in build/libs for bin/marionette-dev), -dev for a dev run and"
                        + " reobfuscated for a full pack, and take any other Marionette jar out of mods/ and"
                        + " mods/1.7.10/, whatever it's"
                        + " called, so two can't load as duplicates. Leaves an identical jar alone,"
                        + " and is refused when it would change mods/ while another game loads from it. Needed the first"
                        + " time in another repo's dev run, which launch refuses with no_marionette without it.")
                            .def(Boolean.FALSE))
            .arg(
                bool(
                    "structural",
                    "Start the JVM so hotswap takes more than method bodies: new private methods on Java 13+, and any"
                        + " change at all on a JetBrains Runtime (see java). Harmless on Java 8, which takes new private"
                        + " static methods anyway.").def(Boolean.FALSE))
            .arg(
                bool(
                    "debugger",
                    "With replay: start the JVM with its debugger listening, on this machine only, which hold needs and"
                        + " can't be added to a running game. An IDE can attach to it too, the port is in launch.log.")
                            .def(Boolean.FALSE))
            .arg(
                bool(
                    "replay",
                    "Start the game from the command it recorded on its last launch, skipping Gradle and any build."
                        + " The newest record among the folder and its --instance and --username folders, with any"
                        + " jar from a project's build/libs swapped for the newest build of the same mod there.")
                            .def(Boolean.FALSE))
            .arg(
                string(
                    "username",
                    "Start a second player under this name: the recorded command, as them, in a game folder of their"
                        + " own next to this one that shares its mods and config. Aim at it with @client:<name>."))
            .arg(
                string(
                    "instance",
                    "Start another game in a folder of its own next to the usual one, sharing its mods and config,"
                        + " so two sessions can each drive a game. Built and started through Gradle like a plain"
                        + " launch, or from the recorded command with replay. Aim at it with the target in the reply,"
                        + " @client:<name> for a client."))
            .arg(
                string(
                    "java",
                    "Replay on this JVM: a JDK folder, its java, or jbr for a JetBrains Runtime of the same Java"
                        + " version from ~/.gradle/jdks. With structural that takes any class change."))
            .arg(number("timeout", "Give up after this many seconds. The game is left running.").def(600L))
            .atMostOneOf("world", "server")
            .returns(
                "ready, seconds and usualSeconds (how long it has taken here before), inWorldSeconds with --world (also"
                    + " counted from the start of launch, not on top of seconds), gameDir, log, logCursor (where"
                    + " loading ended in the log, which logs --problems --since-launch starts from) and hello, the"
                    + " hello reply, whose label is what the game put in its title bar. safe with --world. installed"
                    + " with install, withMods with with-mod (jar, what it replaced, and the modids and versions loaded"
                    + " from it), withoutMods when jars were set aside, selfJar when this repo's full pack got the"
                    + " release's own mod jar (-PfullPack.selfJar) rather than building the working tree, redefinition"
                    + " with structural, and instance and target for a second player or instance. With replay: replayed"
                    + " (the java it ran), replayRecord (the record it started from) and newerBuilds (jars swapped for"
                    + " newer builds). alerts carries any trouble seen on the way. A failure also says whether the"
                    + " process is alive, its exit code, the end of its log and the newest crash report.")
            .fails(
                "still_waiting",
                "The shell call it runs in is nearly out of time (MARIONETTE_MAX_BLOCK_SECONDS, see help). The game"
                    + " carries on loading, next has the commands that finish what was left and progress the last lines"
                    + " of its log.")
            .fails(
                "no_marionette",
                "A Gradle dev run with no Marionette jar in mods/ and nothing in the project's build or --gradle-args"
                    + " naming it. Refused before Gradle starts, pass --install.")
            .fails("other_session", "Another session's game is in that folder.")
            .fails(
                "mods_in_use",
                "--install, --without-mod, --with-mod or a Gradle full pack task would change the jars in a mods/"
                    + " folder another live game loads from, which --instance folders share with their base. Refused"
                    + " before touching anything.")
            .fails("crashed", "The game wrote a crash report while loading, even if it stays up on a crash screen.")
            .fails(
                "trouble",
                "It came up on a death, crash or error screen, or its --world join is stuck for a minute.")
            .fails(
                "fml_error",
                "FML stopped before any mod's preInit: duplicate mods, a missing dependency, wrong Minecraft version, a"
                    + " dependency cycle. fmlErrors says which. launch closes the game (closedGame), nothing can drive"
                    + " it.")
            .fails(
                "loaded_without_marionette",
                "FML said it had loaded and nothing answered for ten seconds. loadedLine is that line, and launch"
                    + " closes the game.")
            .cliOnly()
            .example("marionette launch --task runFullPackClient --world mytest --restart")
            .build(),
        CommandSpec.of(
            "stop",
            CommandTable.SESSION,
            "Quit the game and wait until it has gone. Kills it if it won't quit or answer. A game a launch is still starting is waited for, then stopped.")
            .arg(number("timeout", "Seconds to wait before killing it.").def(30L))
            .returns(
                "stopped, forced and seconds, and restoredMods when launch --without-mod had set jars aside. The Gradle"
                    + " daemon a launch started isn't part of the game and stays for up to three idle hours.")
            .cliOnly()
            .example("marionette stop")
            .build(),
        CommandSpec.of(
            "keep",
            CommandTable.SESSION,
            "Hold this game open, or see when it would close. A game a session started, or a command has driven,"
                + " saves and closes itself once nothing has used it for 30 minutes: no commands, no players on a"
                + " server. A client whose mouse and keyboard are unlocked gets 2 hours without a key, click or mouse"
                + " move. The title bar and the log count down the last 5 minutes. monitor and hello don't count as"
                + " use, a command that is still running does, and a client driven only through its server needs"
                + " this. A game you start yourself and never drive stays open. -Dmarionette.idle=1h (or"
                + " MARIONETTE_IDLE) changes both limits, 0 turns them off.")
            .arg(string("for", "How long from now, such as 45m, 3h or 1h30m, at most a week."))
            .arg(bool("off", "Take back an earlier keep. The usual limit starts over.").def(Boolean.FALSE))
            .atMostOneOf("for", "off")
            .returns(
                "idleSeconds, limitSeconds, keptSeconds and closesInSeconds, which is null when it won't close by"
                    + " itself. closingSoon in the last 5 minutes.")
            .onDedicated()
            .example("marionette keep --for 3h")
            .build(),
        CommandSpec
            .of(
                "games",
                CommandTable.SESSION,
                "List every game with Marionette in it running on this machine, whichever session, project or folder it"
                    + " belongs to, dedicated servers included, and close the ones nobody uses.")
            .arg(
                bool(
                    "stop-idle",
                    "Save and close every game that nothing has used for --idle-for, whichever session it belongs"
                        + " to. It asks and never kills. Leaves alone one with players on, one being kept, one no session started and an"
                        + " unlocked client someone may be looking at.").def(Boolean.FALSE))
            .arg(string("idle-for", "How long unused counts as idle for --stop-idle.").def("10m"))
            .returns(
                "games, the largest first, each with dir, side, pid, label, session and mine, byHand when it wasn't"
                    + " started with launch, ramMb, upSeconds, idleSeconds, keptSeconds and closesInSeconds, players on"
                    + " a server, and loading, trouble, inputLocked false or answering false when that's so."
                    + " idleTimer says when its Marionette is too old to have one. ramMb is all of them together."
                    + " With stop-idle, stopped, and leftOpen with a reason each.")
            .cliOnly()
            .example("marionette games")
            .example("marionette games --stop-idle --idle-for 20m")
            .build(),
        CommandSpec
            .of(
                "mods-in-use",
                CommandTable.SESSION,
                "List the live games loading their mods from this game folder's mods/, which --instance and --username"
                    + " folders share with their base, whichever session they belong to. Run it before copying a jar"
                    + " into a mods/ folder by hand: a jar changed under a running game breaks it.")
            .returns(
                "mods (the real folder, links followed), games with dir, session, pid and mine for each, and free when"
                    + " none is running.")
            .cliOnly()
            .example("marionette --dir run/fullpack/Client mods-in-use")
            .build(),
        CommandSpec
            .of(
                "instances",
                CommandTable.SESSION,
                "List the folders launch --instance and --username made next to this game folder, or remove some. Most"
                    + " of such a folder is links into the base (mods, config and more), so never delete one by hand:"
                    + " --remove takes the links away first and only then deletes what's left.")
            .arg(string("remove", "Instance names, comma separated, to remove. Refused while a game runs in one."))
            .arg(bool("force", "Also remove one another session launched last, saves and all.").def(Boolean.FALSE))
            .returns(
                "base, and instances with name, dir, session and mine (who launched it last), live, pid, lastUsed"
                    + " and ownBytes (not counting what's behind a link). With remove, removed (freedBytes each)"
                    + " and refused with a reason, or code refused when nothing could go.")
            .cliOnly()
            .example("marionette --dir run/fullpack/Client instances --remove titletest")
            .build(),
        CommandSpec.of(
            "monitor",
            CommandTable.SESSION,
            "Print a JSON line for each thing worth knowing about the game the moment it happens: trouble (a"
                + " death, disconnect, crash or error screen, or a singleplayer join stuck for a minute), ready when"
                + " a load finishes, world_load, world_unload,"
                + " connected, disconnected, crash_report for a new report, stalled when the client thread stops"
                + " drawing or the server stops ticking for 10 seconds, idle when nothing has used the game for a"
                + " minute (see idle), closing_soon when an idle game is about to close itself (see keep), log for --log matches, and exited, also"
                + " when a launch dies before its game is up, with the end of its log. Made for a tool"
                + " that turns each line into a notification, or a background run with --until that ends on the"
                + " first one. Only reads, so it also works on another session's game, and it never takes the"
                + " alerts meant for whoever drives it. Over MCP the lines come back together at the end.")
            .arg(
                string(
                    "until",
                    "Stop at the first line of these types, comma separated, such as trouble,exited. Default: run"
                        + " until the game exits or the timeout."))
            .arg(number("timeout", "Stop after this many seconds. 0 for no limit.").def(0L))
            .arg(string("events", "More event log types to pass on, comma separated, such as chat,gui_open."))
            .arg(
                integer(
                    "idle",
                    "Print an idle line once nothing has sent the game a command for this many seconds, so a script"
                        + " that ended early is noticed. Not while the game's input is unlocked for a person. 0 for"
                        + " never.").def(60L)
                            .range(0, 86400))
            .arg(string("log", "Also print each new FML log line matching this regex."))
            .returns(
                "One line per thing that happened, each with type and atSeconds. Then stopped (the type it stopped"
                    + " at, timeout or exited), lines and seconds, and events with every line over MCP.")
            .cliOnly()
            .example("marionette monitor --until trouble,exited")
            .build(),
        CommandSpec
            .of(
                "expect",
                CommandTable.SESSION,
                "Fail when the reply before this one isn't what it should be. A session file of commands and expects"
                    + " is a test: session exits non-zero at the end when any expect failed.")
            .arg(
                string(
                    "path",
                    "Where in that reply to look, dotted with [n] for list items, such as player.gameMode or"
                        + " quests[0].name. It starts in the result, unless it starts with ok, error or result."))
            .arg(string("equals", "The value is this: the same text, number or JSON."))
            .arg(string("not-equals", "The value is anything but this."))
            .arg(string("matches", "The value matches this regex."))
            .arg(number("min", "The value is a number of at least this."))
            .arg(number("max", "The value is a number of at most this."))
            .arg(string("contains", "A list holds this, text has it in it, or an object has this key."))
            .arg(bool("exists", "The path is there (true) or isn't (false)."))
            .arg(bool("ok", "The reply was ok (true) or a failure (false)."))
            .arg(string("label", "A name for this check, put in front of the failure message."))
            .returns("held, path and value. When it doesn't hold, ok:false with code expect_failed, the value and why.")
            .cliOnly()
            .example("marionette expect --path player.gameMode --equals creative")
            .build(),
        CommandSpec
            .of(
                "quit",
                CommandTable.SESSION,
                "Close the game cleanly, through mc.shutdown() or the server's own shutdown.")
            .returns("{stopping:true}. The socket closes shortly after.")
            .onDedicated()
            .build(),
        CommandSpec
            .of(
                "window-title",
                CommandTable.SESSION,
                "Read or set the game window's title bar, so someone with several games open can tell whose this"
                    + " one is. launch sets it from --label already, this is for a game that's already up or one"
                    + " you took over. It lasts until the game closes.")
            .arg(string("text", "The new title. Leave out to read it."))
            .returns("title, and before when it was set.")
            .example("marionette window-title --text \"GT5U pr 9062 review\"")
            .build());
}
