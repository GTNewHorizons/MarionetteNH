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

/** Mods, classes, jars, hot swapping and databases. */
public final class CodeSpecs {

    private CodeSpecs() {}

    public static final List<CommandSpec> ALL = Arrays.asList(
        CommandSpec.of("mods", CommandTable.CODE, "List the loaded mods with versions and jars.")
            .arg(string("filter", "Only mods whose id or name matches this regex."))
            .returns("count and mods with modid, name, version and jar.")
            .onDedicated()
            .example("marionette mods --filter gregtech")
            .build(),
        CommandSpec.of(
            "class-info",
            CommandTable.CODE,
            "Show a class as it really is at runtime, mixins included, and which jar it came from. Replaces javap on pack jars.")
            .arg(string("name", "Fully qualified class name.").required())
            .arg(string("member", "Only members whose name matches this regex."))
            .arg(bool("inherited", "Include members from superclasses.").def(Boolean.FALSE))
            .arg(
                integer("limit", "Most members to return.").def(300L)
                    .range(1, 5000))
            .returns("jar, superclass chain, interfaces, fields and methods.")
            .onDedicated()
            .example("marionette class-info --name gregtech.api.util.GTRecipe --member ^m")
            .build(),
        CommandSpec
            .of(
                "link-scan",
                CommandTable.CODE,
                "Check before a launch that the jars in mods/ still link: the classes, fields and methods one mod uses"
                    + " from another that the other jar doesn't have. Catches a NoSuchFieldError from a branch build"
                    + " that's newer or older than the pack in seconds instead of a failed launch. --inject runs"
                    + " ByteSearch, which sees broken mixins, reflection and changed modifiers too and says where each"
                    + " is used. Without it only the pack itself is checked, by a simpler built-in scan that skips"
                    + " integrations with absent mods and a jar's own leftovers.")
            .arg(
                string(
                    "inject",
                    "Jars, comma separated, to check as if launch had injected them. Each takes the place of the pack"
                        + " jars sharing its modid or file name stem, as in runFullPackClient. Only what breaks"
                        + " compared with those is listed, so a pack already holding the same build comes back clean."))
            .arg(
                bool("all", "With --inject, also list problems the pack already had. Built-in scan only.")
                    .def(Boolean.FALSE))
            .arg(string("from", "Only references made by jars whose file name matches this regex."))
            .arg(string("to", "Only references to classes whose name matches this regex, such as ^gregtech\\."))
            .arg(
                string(
                    "libs",
                    "Extra jars or folders, comma separated, to read parent classes from. The game folder's own"
                        + " jars, libraries/ and Forge from the Gradle cache are always used."))
            .arg(
                integer("limit", "Most references to list. The count covers them all.").def(200L)
                    .range(1, 100000))
            .returns(
                "missing, the count, and byJar, each referring jar with what it can't link. engine says which check"
                    + " ran. ByteSearch gives its finding code, the member and where it's used, as in MISSING_METHOD"
                    + " a.Api.call()V @ User:12, with warnings counting the less certain ones. It needs Java 17 or"
                    + " newer, Gradle's will do, and is downloaded once. Without either, or for a mod the pack doesn't"
                    + " have, the built-in scan runs and note says why. That one gives the jar that should have the"
                    + " member, and unresolved counts what it couldn't decide.")
            .cliOnly()
            .example(
                "marionette --dir run/fullpack/Client link-scan --inject ../GT5-Unofficial/build/libs/gregtech-5.09.55.38.jar")
            .build(),
        CommandSpec.of(
            "run",
            CommandTable.CODE,
            "Run Java of your own inside the game. For whatever no other command does: read or change anything, test"
                + " something in a loop, time a piece of code. It's compiled against the classes the running game has,"
                + " mixins included, with the names GTNH's sources use, on a pack as well. The same script again starts"
                + " at once.")
            .arg(
                string(
                    "code",
                    "An expression whose value to return, or statements that may return one. The common vanilla and"
                        + " Forge packages are imported, start with imports of your own for others."))
            .arg(
                string(
                    "file",
                    "A .java file with a class of the same name that extends"
                        + " com.gtnewhorizons.marionettenh.common.script.Script. A bare name is looked for in the"
                        + " current folder's marionette folder, then among Marionette's own scripts. MachineCost"
                        + " lists which machines take the most time. Settle runs ticks until they stop getting faster."))
            .arg(string("args", "What the script reads with arg(), such as \"dim=180 top=5\"."))
            .arg(
                choice(
                    "thread",
                    "Where it runs. server and client are the game's own threads, which wait for it, so nothing changes"
                        + " meanwhile unless the script calls runTicks. own lets the game run, for scripts that wait for"
                        + " ticks or frames and touch the game through onServer and onClient.",
                    "server",
                    "client",
                    "own").def("server"))
            .arg(
                number(
                    "timeout",
                    "Give up after this many seconds. It can't stop a loop that never calls checkTime, which hangs the"
                        + " thread it runs on.").def(60L))
            .arg(string("key", "Which compiled script to run. The CLI fills it in by itself."))
            .exactlyOneOf("code", "file")
            .returns(
                "value (what the script returned), printed, checks, samples (from time and sample: median, mean, min,"
                    + " p95, max), ms, and compileSeconds when it had to be compiled. Fails with compile_failed and the"
                    + " errors by line, script_failed and the trace, or check_failed.")
            .onDedicated()
            .example(
                "cat > Count.java <<'E'\nimport com.gtnewhorizons.marionettenh.common.script.Script;\n"
                    + "public class Count extends Script {\n    public Object run() {\n"
                    + "        return world(0).loadedTileEntityList.size();\n    }\n}\nE\n"
                    + "marionette run --file Count.java")
            .example("marionette run --code 'world(0).loadedTileEntityList.size()'")
            .example("marionette run --file MachineCost --args 'dim=0 top=5'")
            .build(),
        CommandSpec.of(
            "side-check",
            CommandTable.CODE,
            "Find code that can run on a dedicated server but uses something client only. A server strips every"
                + " @SideOnly(CLIENT) method and field as a class loads and won't load a @SideOnly(CLIENT) class, so"
                + " that line throws NoSuchMethodError, NoSuchFieldError or NoClassDefFoundError the first time it"
                + " runs there. Singleplayer strips nothing, so no singleplayer test catches it. Reads the mod's"
                + " bytecode offline, no game needed. Code counts as client only, and isn't checked, when the method,"
                + " its class or a class it's nested in is @SideOnly(CLIENT), it's a lambda, local class or other"
                + " synthetic code only used from such code, or (unless --strict) its class extends a client only"
                + " class or Forge's client API, it's the @SidedProxy client class, it overrides a @SideOnly(CLIENT)"
                + " method, it takes a client only type, or its class is only ever used from client only code. Code"
                + " that only runs on the client by convention (a tooltip helper, GT's getTexture) still shows up,"
                + " see --assume. With --diff, calls from a changed method into the mod's own methods are followed"
                + " three deep, so a helper doing it shows up with via.")
            .arg(
                string(
                    "from",
                    "Jars or class folders to check, comma separated. Default is the project's newest -dev jar in"
                        + " build/libs or its build/classes, whichever was built last."))
            .arg(
                string(
                    "project",
                    "The mod's repo, for its build, its Gradle classpath and --diff. Default is the current folder.")
                        .localPath())
            .arg(
                string(
                    "classpath",
                    "More jars or class folders, comma separated, to read @SideOnly from. They come first, then"
                        + " Minecraft and Forge (build/classes/java/patchedMc, or ForgeGradle's forgeBin jar), then"
                        + " the project's Gradle classpath."))
            .arg(
                bool(
                    "gradle",
                    "Ask Gradle for the project's compile and runtime classpath, so other mods' @SideOnly count too."
                        + " Cached in build/marionette until a build file changes.").def(Boolean.TRUE))
            .arg(
                choice(
                    "side",
                    "client finds client only things used from code that can run on a server. server is the"
                        + " reverse, @SideOnly(SERVER) things used from code that can run on a client.",
                    "client",
                    "server").def("client"))
            .arg(
                string(
                    "diff",
                    "Only methods changed since this git ref, working tree and untracked files included."
                        + " origin/master... compares the merge base with HEAD, for a review."))
            .arg(string("class", "Only check classes whose name matches this regex."))
            .arg(
                string(
                    "assume",
                    "Also count methods whose Class.method name matches this regex as client only (server only with"
                        + " --side server), for code that only runs there by convention, such as \\.getTexture$."))
            .arg(
                bool(
                    "strict",
                    "Only count code as client only through @SideOnly on it or what it's nested in, and lambdas and"
                        + " local classes used from such code. None of the rules marked unless --strict above.")
                            .def(Boolean.FALSE))
            .arg(
                integer("limit", "Most findings to list. count covers them all.").def(200L)
                    .range(1, 100000))
            .returns(
                "count and findings, each with class, method, line, source, kind (method, field or class), target"
                    + " (what it uses), why that is client only and, for a helper's use with --diff, via (the calls"
                    + " that get there). targets counts uses per target, most first."
                    + " clientOnlyMethods says how many methods were skipped as client only and why, checked how many"
                    + " were checked. Also input, classpath (where @SideOnly came from), classes, methods (with"
                    + " --diff, the changed ones), diff and seconds.")
            .cliOnly()
            .example("marionette side-check --diff origin/master...")
            .build(),
        CommandSpec
            .of(
                "hotswap",
                CommandTable.CODE,
                "Swap rebuilt classes into the running game, so a code change doesn't cost a relaunch. They go through"
                    + " the same transformers a normal load does, and changed mixins are reloaded and their targets"
                    + " rebuilt. Method bodies, plus new private static methods and lambdas on Java 8. A new field or"
                    + " other new method still needs a relaunch. Classes only, not lang files or textures.")
            .arg(
                string(
                    "from",
                    "Where the rebuilt classes are, comma separated: a jar, a classes folder, or a build/libs folder"
                        + " (newest jar of the right kind). Default is the class folders the game runs from, or in a"
                        + " Java 17+ dev run the project's build/classes/<language>/main, so a dev run after gradlew"
                        + " classes needs none."))
            .arg(string("class", "Only classes whose name matches this regex."))
            .arg(bool("dry-run", "Say what would be swapped and change nothing.").def(Boolean.FALSE))
            .arg(
                bool(
                    "build",
                    "Build first, with the task that fits the game it talks to: gradlew classes for a dev run, gradlew"
                        + " reobfJar and its build/libs for a pack. Fails with the compiler's errors when the build"
                        + " breaks.").def(Boolean.FALSE))
            .arg(
                string("project", "With build, the folder with gradlew in it. Default is the current folder.")
                    .localPath())
            .returns(
                "sources, scanned, changed, redefined, loadedToSwap (changed classes that weren't loaded yet),"
                    + " added (new classes), notLoadedYet, notLoadable (the other side's classes), mixins (changed, reloaded, targetsRedefined) and failed with"
                    + " the JVM's reason for each class it refused. staticInitChanged lists swapped classes whose"
                    + " static initialiser or constants changed, which need a relaunch to take effect. Don't time"
                    + " anything after a swap: on Java 8 Thread.getStackTrace stays several times slower until a"
                    + " relaunch. With build,"
                    + " build (task and seconds).")
            .onDedicated()
            .example("marionette hotswap --build")
            .build(),
        CommandSpec.of(
            "sqlite",
            CommandTable.CODE,
            "Run a query on a SQLite file in the game folder, read only, with the SQLite driver a mod already brought (Tempora and the like).")
            .arg(string("file", "Database file, relative to the game folder.").required())
            .arg(string("query", "SQL to run. The file is opened read only, so writes fail.").required())
            .arg(
                integer("limit", "Most rows to return.").def(200L)
                    .range(1, 100000))
            .arg(SharedArgs.TIMEOUT_30)
            .returns("columns, rows (each a list in column order), count, truncated and the driver it used.")
            .onDedicated()
            .example("marionette sqlite --file World/logs.db --query \"select name from sqlite_master\"")
            .build(),
        CommandSpec.of(
            "hold",
            CommandTable.CODE,
            "Stop the next thread that gets to a method and keep it there for a few seconds while the rest of the game"
                + " runs, so a race between two threads happens every time instead of once in a hundred. Set it, do what"
                + " leads there, wait for it with --timeout, do what the other thread should do meanwhile, then let go"
                + " with --release. Needs a game started with launch --replay --debugger. It changes no code.")
            .arg(string("class", "The class with the method, by its full name. An inner class has a $ in it."))
            .arg(
                string(
                    "method",
                    "Stop where this method starts. <init> is a constructor. With several of the name, any of them."
                        + " In a full pack vanilla's have SRG names."))
            .arg(
                integer("line", "Stop at this line of the source instead, in the method if one is given.")
                    .range(1, 1_000_000))
            .arg(string("thread", "Only a thread whose name matches this regex, such as \"Server thread\"."))
            .arg(
                integer("skip", "Let this many go by first.").def(0L)
                    .range(0, 1_000_000))
            .arg(number("for", "Let the thread go by itself after this many seconds, 300 at most.").def(10L))
            .arg(
                number(
                    "timeout",
                    "Wait up to this many seconds for a thread to be held. Left out, the reply comes at once."))
            .arg(bool("release", "Let every held thread go on, and drop the holds nothing got to.").def(Boolean.FALSE))
            .arg(integer("port", "The JVM's debugger port. The CLI finds it by itself.").range(1, 65535))
            .returns(
                "holds, the one just set or without class the last 20: id, at, state (waiting, held, released or"
                    + " dropped), and once a thread got there thread, heldMs and its stack. Each holds one thread, once."
                    + " A command that needs the held thread gets no answer until it goes on, threads and hold itself"
                    + " always do. Fails with needs_debugger, debugger_busy when an IDE is attached, not_found, or"
                    + " timeout.")
            .socketThread()
            .onDedicated()
            .example(
                "marionette hold --class net.minecraft.network.NetworkManager --method channelRead0 --thread Netty")
            .example("marionette hold --timeout 5")
            .example("marionette hold --release")
            .build());
}
