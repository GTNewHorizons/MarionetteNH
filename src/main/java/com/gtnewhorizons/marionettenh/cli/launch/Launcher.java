package com.gtnewhorizons.marionettenh.cli.launch;

import java.io.File;
import java.io.IOException;
import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.gtnewhorizons.marionettenh.cli.Budget;
import com.gtnewhorizons.marionettenh.cli.Connection;
import com.gtnewhorizons.marionettenh.cli.MsysPaths;
import com.gtnewhorizons.marionettenh.cli.Owners;
import com.gtnewhorizons.marionettenh.cli.Release;
import com.gtnewhorizons.marionettenh.cli.Targets;
import com.gtnewhorizons.marionettenh.cli.Utf8Args;
import com.gtnewhorizons.marionettenh.cli.analysis.LinkScan;
import com.gtnewhorizons.marionettenh.command.ArgSpec.ArgException;
import com.gtnewhorizons.marionettenh.command.CommandSpec;
import com.gtnewhorizons.marionettenh.command.CommandTable;
import com.gtnewhorizons.marionettenh.command.Durations;
import com.gtnewhorizons.marionettenh.log.LogReader;
import com.gtnewhorizons.marionettenh.session.AgentHost;
import com.gtnewhorizons.marionettenh.session.ControlFile;
import com.gtnewhorizons.marionettenh.session.IdleClosed;
import com.gtnewhorizons.marionettenh.session.IdleTimer;
import com.gtnewhorizons.marionettenh.session.LaunchRecord;
import com.gtnewhorizons.marionettenh.session.OwnerFile;
import com.gtnewhorizons.marionettenh.session.WaitHistory;
import com.gtnewhorizons.marionettenh.util.WorldNames;

/** Commands the CLI answers itself, because the game isn't there yet or is about to go away. */
public final class Launcher {

    private static final long POLL_MS = 50;
    private static final long PROCESS_POLL_MS = 150;
    private static final int LOG_TAIL_LINES = 40;
    private static final boolean WINDOWS = System.getProperty("os.name", "")
        .toLowerCase()
        .contains("win");

    private Launcher() {}

    public static Map<String, Object> run(CommandSpec spec, Map<String, Object> args, String explicitDir,
        boolean takeOver) throws IOException, InterruptedException {
        if ("launch".equals(spec.name)) {
            try (Owners.Claim claim = new Owners.Claim(Owners.caller())) {
                return launch(args, explicitDir, claim, takeOver);
            }
        }
        if ("link-scan".equals(spec.name)) return LinkScan.run(args, explicitDir);
        if ("stop".equals(spec.name)) return stop(args, Connection.findGameDir(explicitDir));
        if ("mods-in-use".equals(spec.name)) return SharedMods.report(Connection.findGameDir(explicitDir));
        if ("instances".equals(spec.name)) return Instances.run(args, Connection.findGameDir(explicitDir));
        return failure("internal", spec.name + " has no CLI handler here");
    }

    // ---- launch ----

    private static Map<String, Object> launch(Map<String, Object> args, String explicitDir, Owners.Claim claim,
        boolean takeOver) throws IOException, InterruptedException {
        File project = new File(args.containsKey("project") ? MsysPaths.toNative((String) args.get("project")) : ".")
            .getCanonicalFile();
        String task = (String) args.get("task");
        String command = (String) args.get("command");
        String username = (String) args.get("username");
        String instance = (String) args.get("instance");
        boolean replay = Boolean.TRUE.equals(args.get("replay")) || username != null || args.get("java") != null;
        boolean structural = Boolean.TRUE.equals(args.get("structural"));
        boolean debugger = Boolean.TRUE.equals(args.get("debugger"));
        if (debugger && !replay) {
            return failure(
                "bad_args",
                "--debugger goes with --replay, or Gradle would run under a debugger as well. After one ordinary launch"
                    + " the game can be replayed");
        }
        if (args.containsKey("keep")) {
            // Before anything is stopped or started, since the game would only ignore one it can't read
            try {
                Durations.parse((String) args.get("keep"));
            } catch (ArgException e) {
                return failure("bad_args", "--keep: " + e.getMessage());
            }
        }
        if (command != null && explicitDir == null) {
            return failure("bad_args", "--command needs --dir so I know which game folder to watch");
        }
        if (command != null && replay) {
            return failure("bad_args", "replay, username and java start the recorded command, not --command");
        }
        List<String> serverArgs = args.containsKey("server-args") ? words((String) args.get("server-args"))
            : Collections.<String>emptyList();
        if (!serverArgs.isEmpty() && (command != null || !isServerTask(task) && !replay)) {
            return failure("bad_args", "--server-args goes with a server --task or a server's --replay");
        }
        if (command != null && instance != null) {
            return failure("bad_args", "--instance moves a Gradle run or a replay, not --command");
        }
        File baseDir = explicitDir != null ? new File(MsysPaths.toNative(explicitDir)).getCanonicalFile()
            : gameDirFor(project, task);
        LaunchRecord record = null;
        // Which record a replay started from and the newer builds swapped in, both merged into the reply
        Map<String, Object> replayed = null;
        if (replay) {
            File recordDir = Replay.newestRecordFolder(baseDir);
            record = recordDir == null ? null : LaunchRecord.read(recordDir);
            if (record != null && username == null) record = Replay.asPlayerOf(baseDir, recordDir, record);
            if (record != null) {
                replayed = new LinkedHashMap<>();
                replayed.put(
                    "replayRecord",
                    LaunchRecord.location(recordDir)
                        .getPath());
                List<Map<String, Object>> swapped = new ArrayList<>();
                record = record.withClasspath(Replay.newestBuilds(record.classpath, swapped));
                if (!swapped.isEmpty()) replayed.put("newerBuilds", swapped);
            }
            if (record == null) {
                return failure(
                    "no_record",
                    "no " + LaunchRecord.location(baseDir)
                        + ". Launch that game once with Marionette in it first, it writes how it was started every time");
            }
        }
        // The game would refuse it too, but only once the whole pack had loaded
        Object worldName = args.get("world");
        if (worldName != null && !WorldNames.valid((String) worldName)) {
            return failure("bad_args", "--world: " + WorldNames.RULE);
        }
        // Looked up before anything is stopped, so a missing JVM doesn't cost the running game.
        File java = null;
        if (replay) {
            try {
                java = Replay.java((String) args.get("java"), record);
            } catch (IOException e) {
                return failure("no_java", e.getMessage());
            }
        }
        File gameDir;
        try {
            if (instance != null) gameDir = Replay.cloneInstance(baseDir, instance)
                .getCanonicalFile();
            else if (username != null) gameDir = Replay.cloneFolder(baseDir, username)
                .getCanonicalFile();
            else gameDir = baseDir;
        } catch (IOException e) {
            return failure("bad_args", e.getMessage());
        }
        // Before anything is stopped, so another session's game is never the one --restart takes down
        Map<String, Object> refused = claim.take(gameDir, takeOver);
        if (refused != null) return refused;
        if (!claim.lockLaunch(gameDir)) {
            return failure(
                "already_launching",
                "another launch is starting the game in " + gameDir + " right now. wait-for --ready waits for it");
        }
        // And before anything in mods/ moves, since instances share it with the base folder and each other
        boolean install = Boolean.TRUE.equals(args.get("install"));
        String change = SharedMods.change(
            task,
            replay,
            command,
            install && Install.wouldChange(gameDir, task, project, replay),
            splitIds((String) args.get("without-mod")));
        List<File> withJars = new ArrayList<>();
        for (String path : splitIds((String) args.get("with-mod"))) {
            withJars.add(new File(MsysPaths.toNative(path)).getAbsoluteFile());
        }
        if (!withJars.isEmpty()) {
            Map<String, Object> wrong = checkWithMods(withJars, gameDir, task, replay);
            if (wrong != null) return wrong;
            if (change == null) change = "--with-mod would swap a jar";
        }
        if (change != null) {
            List<Map<String, Object>> users = SharedMods.liveUsers(gameDir, false);
            if (!users.isEmpty()) return SharedMods.refusal(gameDir, change, users);
        }
        // Without it the game loads and sits at the main menu, with nothing to tell launch it never will be ready.
        // Before --restart, so a game that's up isn't stopped for a launch that can't work.
        if (!install && command == null
            && !replay
            && Install.wantsDevJar(gameDir, task)
            && !Install.devRunHasIt(gameDir, project, (String) args.get("gradle-args"))) {
            return Install.missing(gameDir, task);
        }
        boolean up = isUp(gameDir);
        // Frozen (kill -STOP, a debugger): it answers nothing, so it looked gone and a second game started in the same
        // folder, on the same saves. Its port still taking connections is what tells it from a dead one.
        boolean frozen = !up && portTaken(gameDir) && isJavaProcess(recordedPid(gameDir));
        if (up || frozen) {
            if (!Boolean.TRUE.equals(args.get("restart"))) {
                if (frozen) {
                    return failure(
                        "not_answering",
                        "a game is still in " + gameDir
                            + " (pid "
                            + recordedPid(gameDir)
                            + ") but answers nothing, paused or hung. marionette stop kills it, or use --restart");
                }
                return failure("already_running", "a game is already running in " + gameDir + ", use --restart");
            }
            Map<String, Object> stopArgs = new LinkedHashMap<>();
            stopArgs.put("timeout", 30L);
            // Not stop: that waits for the launch holding this folder, which is this one, and a hung game never
            // comes up in time. The jars it had swapped go back below
            Map<String, Object> stopped = stopGame(stopArgs, gameDir, false);
            if (!Boolean.TRUE.equals(stopped.get("ok"))) return stopped;
        }
        if (isServerTask(task)) acceptEula(gameDir);
        // Whatever an earlier run left aside goes back first, so the pack starts out whole.
        SharedMods.Restored leftOver = SharedMods.restore(gameDir);
        List<String> withoutIds = splitIds((String) args.get("without-mod"));
        List<String> setAside = new ArrayList<>();
        if (!withoutIds.isEmpty()) {
            try {
                setAside.addAll(ModJars.setAside(gameDir, withoutIds));
            } catch (IOException e) {
                return failure("mod_not_found", e.getMessage());
            }
        }

        List<ModJars.Swap> swaps = new ArrayList<>();
        if (!withJars.isEmpty()) {
            try {
                swaps.addAll(ModJars.swapIn(gameDir, withJars));
            } catch (IOException e) {
                restoreQuietly(gameDir);
                return failure("with_mod_failed", e.getMessage());
            }
        }

        Map<String, Object> installed = null;
        if (install) {
            try {
                installed = Install.run(gameDir, task, project, replay);
            } catch (IOException e) {
                restoreQuietly(gameDir);
                return failure("install_failed", e.getMessage());
            }
        }
        List<String> moreJvm = new ArrayList<>();
        moreJvm.add(ATTACH_FLAG);
        // Java 8 won't start with an option it doesn't know when it comes through JAVA_TOOL_OPTIONS, whatever
        // IgnoreUnrecognizedVMOptions says, and it takes new private static methods without being asked anyway.
        int gameJava = java != null ? majorVersion(
            java.getAbsoluteFile()
                .getParentFile()
                .getParentFile())
            : record != null ? record.javaMajor : gameJavaMajor(baseDir, command != null ? null : task);
        Object structuralResult = null;
        if (structural) {
            if (gameJava <= 8) {
                structuralResult = "nothing to add on Java 8, it takes new private static methods already";
            } else {
                moreJvm.addAll(STRUCTURAL_FLAGS);
                structuralResult = STRUCTURAL_FLAGS;
            }
        }
        if (debugger) moreJvm.add(DEBUGGER_FLAG);
        if (args.containsKey("jvm")) moreJvm.addAll(words((String) args.get("jvm")));
        ProcessBuilder builder;
        File selfJar = null;
        if (replay) {
            if (!serverArgs.isEmpty() && record.args.contains("--gameDir") && record.args.contains("--username")) {
                restoreQuietly(gameDir);
                return failure("bad_args", "--server-args is for a server, and this folder's record is a client's");
            }
            builder = Replay.builder(record.withArgs(serverArgs), gameDir, username, java, moreJvm);
        } else {
            List<String> gradle = launchCommand(project, task, command);
            if (instance != null) gradle.addAll(1 + gradle.indexOf("--console=plain"), instanceArgs(gameDir, task));
            // The release's own mod in this repo's full pack, rather than whatever the working tree holds right now
            if (command == null) selfJar = Release.selfJar(project, gameDir, task, (String) args.get("gradle-args"));
            if (selfJar != null) gradle.add(1 + gradle.indexOf("--console=plain"), "-PfullPack.selfJar=" + selfJar);
            Object gradleArgs = args.get("gradle-args");
            if (gradleArgs != null && command == null)
                gradle.addAll(1 + gradle.indexOf("--console=plain"), words((String) gradleArgs));
            gradle.addAll(1 + gradle.lastIndexOf(task), serverArgOptions(task, serverArgs));
            builder = new ProcessBuilder(gradle);
            builder.directory(project);
        }
        File log = new File(new File(gameDir, "marionette"), "launch.log");
        log.getParentFile()
            .mkdirs();
        builder.redirectErrorStream(true);
        builder.redirectOutput(log);
        builder.redirectInput(new File(WINDOWS ? "NUL" : "/dev/null"));
        Map<String, String> env = builder.environment();
        env.remove(Utf8Args.ENV);
        if (command == null && !replay) {
            File jdk = jdkForGradle(env.get("JAVA_HOME"));
            if (jdk != null) env.put("JAVA_HOME", jdk.getPath());
        }
        // A replay puts them on its own command line, after the recorded ones so they win.
        if (!replay && !moreJvm.isEmpty()) {
            String existing = env.get("JAVA_TOOL_OPTIONS");
            env.put("JAVA_TOOL_OPTIONS", (existing == null ? "" : existing + " ") + String.join(" ", moreJvm));
        }
        // Read by LaunchRecord in the game, so what was only asked for this once isn't in the next replay as well.
        // Through Gradle they are in JAVA_TOOL_OPTIONS, which it reads itself.
        env.remove(LaunchRecord.EXTRA_JVM_ENV);
        if (replay) env.put(LaunchRecord.EXTRA_JVM_ENV, String.join("\n", moreJvm));
        // Read by InputLock in the game.
        env.put(INPUT_LOCK_ENV, String.valueOf(!Boolean.FALSE.equals(args.get("input-lock"))));
        env.put(MUTE_ENV, String.valueOf(!Boolean.TRUE.equals(args.get("sound"))));
        env.put(OwnerFile.LAUNCHED_ENV, "true");
        // Read by IdleTimer in the game. Never one left over in the caller's own environment.
        env.remove(IdleTimer.KEEP_ENV);
        if (args.containsKey("keep")) env.put(IdleTimer.KEEP_ENV, (String) args.get("keep"));
        // Read by WindowTitle in the game. With no label a title from the caller's own environment still goes through.
        String label = label(
            (String) args.get("label"),
            AgentHost.of(System.getenv()).title,
            Owners.caller(),
            username != null ? username : instance);
        if (label != null) env.put(TITLE_ENV, label);
        // An environment variable rather than -D, since Java 8 splits JAVA_TOOL_OPTIONS on the space in Program Files.
        env.remove(RENDERDOC_ENV);
        if (args.containsKey("renderdoc")) {
            File library = renderDocLibrary((String) args.get("renderdoc"));
            if (library == null || !library.isFile()) {
                restoreQuietly(gameDir);
                return failure(
                    "renderdoc_not_found",
                    "no RenderDoc library at " + library
                        + ", pass --renderdoc <path to renderdoc.dll or librenderdoc.so>");
            }
            env.put(RENDERDOC_ENV, library.getAbsolutePath());
        }

        String historyKey = "launch:" + (replay ? "replay" : command != null ? "command" : task);
        Long usualMs = WaitHistory.usualMs(gameDir, historyKey);
        long started = System.currentTimeMillis();
        long limitMs = (long) (((Number) args.get("timeout")).doubleValue() * 1000);
        // Under an agent that gives up on a shell call after a while it stops waiting first and says what's left.
        boolean cut = Budget.roomMs() < limitMs;
        long deadline = started + Math.min(limitMs, Math.max(0, Budget.roomMs()));
        // So a wait-for --ready that carries on from this launch knows which crash reports are this load's
        Files.write(startedFile(gameDir).toPath(), new byte[0]);
        // One left by a game that was killed would pass for the new one's until that writes its own
        Files.deleteIfExists(
            ControlFile.location(gameDir)
                .toPath());
        Process process = builder.start();
        String startedFrom = replay ? "replay" : command;

        // A pack task copies the mod under test back into mods/ just before the game starts, so sweep once more then.
        Runnable sweep = withoutIds.isEmpty() ? null : new Runnable() {

            private boolean done;

            @Override
            public void run() {
                if (done || !taskStarted(log, task, startedFrom)) return;
                done = true;
                try {
                    setAside.addAll(ModJars.sweep(gameDir, withoutIds));
                } catch (IOException e) {
                    // The check after loading says if it got in anyway.
                }
            }
        };
        Map<String, Object> ready = waitReady(gameDir, deadline, process, sweep, new LoadWatch(log, started), started);
        if (!Boolean.TRUE.equals(ready.get("ok"))) {
            closeUndrivable(ready, process);
            Map<String, Object> failed = describeFailure(ready, process, log, gameDir);
            @SuppressWarnings("unchecked")
            Map<String, Object> error = (Map<String, Object>) failed.get("error");
            if (usualMs != null) error.put("usualSeconds", usualMs / 1000.0);
            // Out of time before the game opened its socket reads as not running, though it's only still loading
            if (cut && process.isAlive()
                && ("timeout".equals(error.get("code")) || "not_running".equals(error.get("code")))) {
                claim.stillLoading(gameDir, pidOf(process));
                return outOfTime(error, gameDir, args, started, limitMs, false);
            }
            if (installed != null) error.put("installed", installed);
            if (replayed != null) error.putAll(replayed);
            return withRestore(failed, gameDir);
        }
        claim.launched(gameDir);
        // Anything the waits were handed on the way, which nobody else will see now
        List<Object> alerts = new ArrayList<>();
        if (ready.get("alerts") instanceof List) alerts.addAll((List<?>) ready.get("alerts"));
        long readyMs = System.currentTimeMillis() - started;
        WaitHistory.record(gameDir, historyKey, readyMs);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ready", Boolean.TRUE);
        leftOver.report(result);
        if (!withoutIds.isEmpty()) {
            result.put("withoutMods", setAside);
            List<String> loaded = loadedMods(gameDir, withoutIds);
            if (!loaded.isEmpty()) {
                return failure(
                    "still_loaded",
                    "set the jars aside but the game still loaded " + String.join(", ", loaded)
                        + ", it may come from the classpath (a dev run) rather than mods/");
            }
        }
        if (!swaps.isEmpty()) {
            List<String> notLoaded = new ArrayList<>();
            result.put("withMods", swapRows(gameDir, swaps, notLoaded));
            if (!notLoaded.isEmpty()) {
                return failure(
                    "not_loaded",
                    "the game is up but didn't load " + String.join(", ", notLoaded)
                        + " from mods/. A later copy of the mod may have won, look at marionette mods");
            }
        }
        result.put("seconds", readyMs / 1000.0);
        if (usualMs != null) result.put("usualSeconds", usualMs / 1000.0);
        result.put("gameDir", gameDir.getPath());
        if (replayed != null) result.putAll(replayed);
        result.put("log", log.getPath());
        // Everything logged from here on is this session's, so logs --problems --cursor this skips the load.
        result.put("logCursor", LogReader.markLaunched(gameDir));
        if (installed != null) result.put("installed", installed);
        if (selfJar != null) result.put("selfJar", selfJar.getPath());
        if (replay) result.put(
            "replayed",
            builder.command()
                .get(0));
        if (username != null) result.put("username", username);
        if (instance != null) result.put("instance", instance);
        if (instance != null || username != null) {
            String folder = instance != null ? instance : username;
            result.put("target", isServerTask(task) ? "@" + gameDir.getPath() : "@client:" + folder);
        }
        try (Connection connection = open(gameDir)) {
            Map<String, Object> hello = connection.call("hello", new LinkedHashMap<String, Object>(), 5_000);
            result.put("hello", hello.get("result"));
            Object trouble = hello.get("result") instanceof Map ? ((Map<?, ?>) hello.get("result")).get("trouble")
                : null;
            if (trouble instanceof Map) {
                // A screen counts as loaded, so FML's load error or a crash screen would otherwise pass as ready.
                Map<String, Object> failed = failure(
                    "trouble",
                    "the game came up on a screen that means it went wrong: " + ((Map<?, ?>) trouble).get("message"));
                ((Map<String, Object>) failed.get("error")).put("trouble", trouble);
                return withRestore(describeFailure(withAlerts(failed, alerts), process, log, gameDir), gameDir);
            }
            if (structural && hello.get("result") instanceof Map) {
                result.put("structural", structuralResult);
                result.put("redefinition", ((Map<?, ?>) hello.get("result")).get("redefinition"));
            }
            boolean dedicated = "server".equals(((Map<?, ?>) hello.get("result")).get("side"));
            Object world = args.get("world");
            if (world != null) {
                if (dedicated) {
                    result.put("world", "ignored, a dedicated server already has its world");
                } else {
                    Map<String, Object> entered = enterWorld(connection, (String) world, deadline);
                    if (cut && isTimeout(entered)) {
                        return outOfTime(
                            (Map<String, Object>) entered.get("error"),
                            gameDir,
                            args,
                            started,
                            limitMs,
                            true);
                    }
                    if (!Boolean.TRUE.equals(entered.get("ok"))) {
                        alerts.addAll(connection.alerts());
                        return withRestore(
                            describeFailure(withAlerts(entered, alerts), process, log, gameDir),
                            gameDir);
                    }
                    result.put("world", world);
                    result.put("inWorldSeconds", (System.currentTimeMillis() - started) / 1000.0);
                    if (!Boolean.FALSE.equals(args.get("safe"))) {
                        Map<String, Object> safe = connection.call(
                            "safe",
                            CommandTable.get("safe")
                                .validate(new LinkedHashMap<String, Object>()),
                            30_000);
                        if (!Boolean.TRUE.equals(safe.get("ok"))) {
                            alerts.addAll(connection.alerts());
                            return withRestore(
                                describeFailure(withAlerts(safe, alerts), process, log, gameDir),
                                gameDir);
                        }
                        result.put("safe", safe.get("result"));
                    }
                }
            }
            Object server = args.get("server");
            if (server != null) {
                if (dedicated) {
                    result.put("server", "ignored, this is the server");
                } else {
                    Map<String, Object> joined = joinServer(connection, (String) server, deadline);
                    if (cut && isTimeout(joined)) {
                        return outOfTime(
                            (Map<String, Object>) joined.get("error"),
                            gameDir,
                            args,
                            started,
                            limitMs,
                            true);
                    }
                    if (!Boolean.TRUE.equals(joined.get("ok"))) {
                        alerts.addAll(connection.alerts());
                        return withRestore(describeFailure(withAlerts(joined, alerts), process, log, gameDir), gameDir);
                    }
                    result.put("server", server);
                    result.put("inWorldSeconds", (System.currentTimeMillis() - started) / 1000.0);
                    // safe runs where the world is, which is the server's game, not this one
                    result.put(
                        "safe",
                        "not run here, the world is on the server: marionette @server safe --player <name>, and read"
                            + " its reply");
                }
            }
            alerts.addAll(connection.alerts());
        }
        return withAlerts(success(result), alerts);
    }

    /** Splits on whitespace. A blank value gives none, where split would give one empty word for Gradle or java. */
    static List<String> words(String value) {
        List<String> out = new ArrayList<>();
        for (String word : value.trim()
            .split("\\s+")) {
            if (!word.isEmpty()) out.add(word);
        }
        return out;
    }

    private static boolean isTimeout(Map<String, Object> reply) {
        return !Boolean.TRUE.equals(reply.get("ok")) && reply.get("error") instanceof Map
            && "timeout".equals(((Map<?, ?>) reply.get("error")).get("code"));
    }

    /**
     * launch ran out of this run's time rather than its own --timeout. The game carries on loading, and the reply says
     * what launch had left to do, as commands to run.
     */
    private static Map<String, Object> outOfTime(Map<String, Object> error, File gameDir, Map<String, Object> args,
        long started, long limitMs, boolean ready) {
        String at = "marionette --dir " + Budget.quote(gameDir.getPath()) + " ";
        long left = Math.max(30, (limitMs - (System.currentTimeMillis() - started)) / 1000);
        List<String> next = new ArrayList<>();
        if (!ready) next.add(at + "wait-for --ready --timeout " + left);
        Object world = args.get("world");
        if (world != null) {
            next.add(at + "world --name " + Budget.quote((String) world));
            next.add(at + "wait-for --world --timeout " + left);
            if (!Boolean.FALSE.equals(args.get("safe"))) next.add(at + "safe");
        }
        Object server = args.get("server");
        if (server != null) next.add(at + "connect --address " + Budget.quote((String) server) + " --timeout " + left);
        Map<String, Object> detail = new LinkedHashMap<>(error);
        detail.remove("code");
        detail.remove("message");
        detail.put("gameDir", gameDir.getPath());
        List<String> progress = progress(new File(new File(gameDir, "marionette"), "launch.log"));
        if (!progress.isEmpty()) detail.put("progress", progress);
        return Budget.stillWaiting(
            "the game is still " + (ready ? "joining" : "loading")
                + " after "
                + Budget.usedSeconds()
                + "s and this run has no time left to wait ("
                + Budget.why()
                + "). It carries on, so run next to finish what launch had left, in a background call or a new one",
            next,
            detail);
    }

    /**
     * Has the JVM listen for hotswap from the start. Left to itself it only begins on the first try, when a signal asks
     * it to, and once a game took that signal and never began: hotswap and jcmd both gave up on it after ten seconds.
     */
    static final String ATTACH_FLAG = "-XX:+StartAttachListener";

    /**
     * What launch --debugger adds, for hold or an IDE. Only this machine can reach it, on a port of the JVM's choosing.
     */
    static final String DEBUGGER_FLAG = "-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=127.0.0.1:0";

    /**
     * What launch --structural adds on Java 9+. The first makes a JVM that lacks one of the others ignore it rather
     * than refuse to start, so the same flags work on a stock Java 17+ and a JetBrains Runtime. Java 8 gets none, it
     * refuses an unknown option from JAVA_TOOL_OPTIONS however it's asked.
     */
    static final List<String> STRUCTURAL_FLAGS = Arrays.asList(
        "-XX:+IgnoreUnrecognizedVMOptions",
        "-XX:+AllowRedefinitionToAddDeleteMethods",
        "-XX:+AllowEnhancedClassRedefinition");

    /**
     * The Java version a game folder runs on: what the task's name says, or failing that what it recorded last time.
     * The full pack server runs on 21, other full pack and plain run tasks on 8 unless their name has a version.
     */
    static int gameJavaMajor(File gameDir, String task) {
        String name = task == null ? "" : task.toLowerCase();
        java.util.regex.Matcher version = java.util.regex.Pattern.compile("(\\d{2})$")
            .matcher(name);
        if (version.find()) return Integer.parseInt(version.group(1));
        // runClient21 records into the same folder, so the record may be another task's
        if ("runclient".equals(name) || "runserver".equals(name)) return 8;
        try {
            LaunchRecord record = LaunchRecord.read(gameDir);
            if (record != null) return record.javaMajor;
        } catch (IOException e) {
            // fall back to the task name
        }
        if (name.contains("fullpack") && name.contains("server")) return 21;
        return 8;
    }

    static final String RENDERDOC_ENV = "MARIONETTE_RENDERDOC";
    static final String INPUT_LOCK_ENV = "MARIONETTE_INPUT_LOCK";
    static final String MUTE_ENV = "MARIONETTE_MUTE";
    static final String TITLE_ENV = "MARIONETTE_TITLE";

    private static final java.util.regex.Pattern UUID = java.util.regex.Pattern
        .compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    /**
     * The window title launch asks for: --label as given, else under an agent session the agent and session,
     * with the instance or second player's folder after it. A session id that is a UUID is cut to its first part, the
     * whole thing is too long for a title bar. Null when there's neither, a person at a terminal gets the pack's own.
     */
    static String label(String given, String agent, String session, String folder) {
        if (given != null && !given.trim()
            .isEmpty()) return given.trim();
        if (session == null) return null;
        String name = UUID.matcher(session)
            .matches() ? session.substring(0, 8) : session;
        return agent + ": " + name + (folder != null ? " (" + folder + ")" : "");
    }

    static File renderDocLibrary(String value) {
        if (!"true".equalsIgnoreCase(value)) return new File(MsysPaths.toNative(value));
        if (WINDOWS) {
            String programFiles = System.getenv("ProgramFiles");
            return new File(programFiles == null ? "C:\\Program Files" : programFiles, "RenderDoc\\renderdoc.dll");
        }
        for (String path : new String[] { "/usr/lib/librenderdoc.so", "/usr/lib64/librenderdoc.so",
            "/usr/local/lib/librenderdoc.so", "/usr/lib/x86_64-linux-gnu/librenderdoc.so" }) {
            if (new File(path).isFile()) return new File(path);
        }
        return null;
    }

    /** What's wrong with --with-mod here, or null. Before anything is stopped or moved. */
    private static Map<String, Object> checkWithMods(List<File> jars, File gameDir, String task, boolean replay) {
        if (!replay) {
            return failure(
                "bad_args",
                "--with-mod needs --replay. A Gradle full pack task puts the pack's own jars back as it starts, so there"
                    + " use --gradle-args -PfullPack.extraMods=<jar>");
        }
        boolean dev = Install.wantsDevJar(gameDir, task);
        for (File jar : jars) {
            String name = jar.getName();
            if (!jar.isFile()) return failure("mod_not_found", "no jar at " + jar);
            if (name.endsWith("-sources.jar") || name.endsWith("-api.jar") || !dev && name.endsWith("-dev.jar")) {
                return failure(
                    "wrong_jar",
                    name + " isn't the one a full pack loads, that's the jar without -dev, -api or -sources");
            }
            if (ModJars.modIds(jar)
                .contains("marionettenh")) {
                return failure("wrong_jar", "--with-mod is for other mods, --install changes Marionette's own jar");
            }
        }
        return null;
    }

    /** For each build swapped in: what it replaced, and the version the game says it loaded from it. */
    private static List<Object> swapRows(File gameDir, List<ModJars.Swap> swaps, List<String> notLoaded) {
        List<?> mods = new ArrayList<>();
        try (Connection connection = open(gameDir)) {
            Object reply = connection.call(
                "mods",
                CommandTable.get("mods")
                    .validate(new LinkedHashMap<String, Object>()),
                30_000)
                .get("result");
            if (reply instanceof Map) mods = (List<?>) ((Map<?, ?>) reply).get("mods");
        } catch (IOException | RuntimeException e) {
            // Every one of them reads as not loaded below, which is the safe way to be wrong
        }
        List<Object> rows = new ArrayList<>();
        for (ModJars.Swap swap : swaps) {
            Map<String, Object> versions = new LinkedHashMap<>();
            for (Object mod : mods) {
                Map<?, ?> row = (Map<?, ?>) mod;
                if (swap.name.equals(row.get("jar")))
                    versions.put(String.valueOf(row.get("modid")), row.get("version"));
            }
            if (versions.isEmpty()) notLoaded.add(swap.jar.getName());
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("jar", swap.jar.getPath());
            out.put("replaced", swap.replaced);
            out.put("loaded", versions);
            rows.add(out);
        }
        return rows;
    }

    private static void restoreQuietly(File gameDir) {
        try {
            SharedMods.restore(gameDir);
        } catch (IOException e) {
            // The next launch or stop tries again.
        }
    }

    static List<String> splitIds(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        for (String part : raw.split(",")) {
            if (!part.trim()
                .isEmpty()) out.add(part.trim());
        }
        return out;
    }

    /** Gradle prints this line once the run task itself starts, after any pack task has finished copying jars. */
    private static boolean taskStarted(File log, String task, String command) {
        if (command != null) return true;
        try {
            String text = new String(Files.readAllBytes(log.toPath()), StandardCharsets.ISO_8859_1);
            return text.contains("> Task :" + task);
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * A game this launch started that nothing can ever drive, up without Marionette or stuck on FML's error screen, is
     * closed rather than left for someone to find, since stop can't reach it either. Only the processes LoadWatch
     * matched: started since this launch began, with --gameDir set to this folder, which the launch holds.
     */
    @SuppressWarnings("unchecked")
    private static void closeUndrivable(Map<String, Object> reply, Process process) throws InterruptedException {
        Map<String, Object> error = (Map<String, Object>) reply.get("error");
        Object code = error == null ? null : error.get("code");
        if (!"loaded_without_marionette".equals(code) && !"fml_error".equals(code)) return;
        Object pids = error.remove("gamePids");
        List<Long> closed = new ArrayList<>();
        if (pids instanceof List) {
            for (Object pid : (List<?>) pids) {
                try {
                    kill(((Number) pid).longValue());
                    closed.add(((Number) pid).longValue());
                } catch (IOException e) {
                    // Reported below as not closed
                }
            }
        }
        String message = String.valueOf(error.get("message"));
        if (closed.isEmpty()) {
            error.put(
                "message",
                message + " Couldn't find the game's process to close it, so if it's still up, stop can't reach it"
                    + " either. Close it before launching again.");
            return;
        }
        error.put("closedGame", closed);
        error.put("message", message + " Closed the game (pid " + closed.get(0) + ") since nothing can drive it.");
        // Gradle or the replay ends with it, and then the log tail has the whole story
        long until = System.currentTimeMillis() + 15_000;
        while (process.isAlive() && System.currentTimeMillis() < until) Thread.sleep(PROCESS_POLL_MS);
    }

    /** A failed launch with the game dead puts the jars straight back. A live game keeps them aside until stop. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> withRestore(Map<String, Object> reply, File gameDir) {
        Map<String, Object> error = (Map<String, Object>) reply.get("error");
        if (error == null || !Boolean.FALSE.equals(error.get("processAlive"))) return reply;
        try {
            SharedMods.restore(gameDir)
                .report(error);
        } catch (IOException e) {
            error.put("restoreFailed", e.toString());
        }
        return reply;
    }

    private static List<String> loadedMods(File gameDir, List<String> ids) {
        List<String> loaded = new ArrayList<>();
        try (Connection connection = open(gameDir)) {
            Map<String, Object> reply = connection.call(
                "mods",
                CommandTable.get("mods")
                    .validate(new LinkedHashMap<String, Object>()),
                30_000);
            Object result = reply.get("result");
            if (!(result instanceof Map)) return loaded;
            for (Object row : (List<?>) ((Map<?, ?>) result).get("mods")) {
                Object modid = ((Map<?, ?>) row).get("modid");
                for (String id : ids) {
                    if (id.equalsIgnoreCase(String.valueOf(modid))) loaded.add(String.valueOf(modid));
                }
            }
        } catch (IOException | RuntimeException e) {
            // Can't tell, so don't claim it loaded.
        }
        return loaded;
    }

    private static Connection open(File gameDir) throws IOException {
        return new Connection(ControlFile.read(ControlFile.location(gameDir)));
    }

    private static Map<String, Object> enterWorld(Connection connection, String name, long deadline)
        throws IOException {
        Map<String, Object> worldArgs = new LinkedHashMap<>();
        worldArgs.put("name", name);
        Map<String, Object> reply = connection.call(
            "world",
            CommandTable.get("world")
                .validate(worldArgs),
            30_000);
        if (!Boolean.TRUE.equals(reply.get("ok"))) return reply;
        Map<String, Object> inWorld = new LinkedHashMap<>();
        inWorld.put("world", Boolean.TRUE);
        inWorld.put("timeout", Math.max(1L, (deadline - System.currentTimeMillis()) / 1000));
        reply = connection.call(
            "wait-for",
            CommandTable.get("wait-for")
                .validate(inWorld),
            30_000);
        if (!Boolean.TRUE.equals(reply.get("ok"))) return reply;
        Map<String, Object> noScreen = new LinkedHashMap<>();
        noScreen.put("screen", "none");
        noScreen.put("timeout", Math.max(1L, (deadline - System.currentTimeMillis()) / 1000));
        return connection.call(
            "wait-for",
            CommandTable.get("wait-for")
                .validate(noScreen),
            30_000);
    }

    private static Map<String, Object> joinServer(Connection connection, String address, long deadline)
        throws IOException {
        Map<String, Object> connectArgs = new LinkedHashMap<>();
        connectArgs.put("address", address);
        connectArgs.put("timeout", Math.max(1L, (deadline - System.currentTimeMillis()) / 1000));
        Map<String, Object> reply = connection.call(
            "connect",
            CommandTable.get("connect")
                .validate(connectArgs),
            30_000);
        if (!Boolean.TRUE.equals(reply.get("ok"))) return reply;
        Map<String, Object> noScreen = new LinkedHashMap<>();
        noScreen.put("screen", "none");
        noScreen.put("timeout", Math.max(1L, (deadline - System.currentTimeMillis()) / 1000));
        return connection.call(
            "wait-for",
            CommandTable.get("wait-for")
                .validate(noScreen),
            30_000);
    }

    private static List<String> launchCommand(File project, String task, String command) {
        if (command != null) {
            return WINDOWS ? Arrays.asList("cmd", "/c", command) : Arrays.asList("sh", "-c", command);
        }
        List<String> out = new ArrayList<>();
        if (WINDOWS) {
            // A full path because cmd skips the current folder when NoDefaultCurrentDirectoryInExePath is set.
            out.addAll(Arrays.asList("cmd", "/c", new File(project, "gradlew.bat").getPath()));
        } else {
            out.add(new File(project, "gradlew").getPath());
        }
        out.add("--console=plain");
        // The pack's own setup rewrites eula.txt, so it needs telling through its flag as well.
        if (isServerTask(task) && task.toLowerCase()
            .contains("fullpack")) out.add("-PfullPack.acceptEula=true");
        out.add(task);
        return out;
    }

    /**
     * The options that hand a server task arguments for the server itself, to go right after the task. The full pack's
     * is a plain JavaExec, whose --args replaces the nogui it has of its own. The rest are RetroFuturaGradle's.
     */
    static List<String> serverArgOptions(String task, List<String> serverArgs) {
        List<String> out = new ArrayList<>();
        if (serverArgs.isEmpty()) return out;
        if (task.toLowerCase()
            .contains("fullpack")) {
            out.add("--args=" + (serverArgs.contains("nogui") ? "" : "nogui ") + String.join(" ", serverArgs));
            return out;
        }
        for (String arg : serverArgs) out.add("--mcArgs=" + arg);
        return out;
    }

    /** What a server that found its port taken logs, on its way to quitting with exit code 0. */
    private static final String BIND_FAILED = "FAILED TO BIND TO PORT";
    private static final Pattern PORT = Pattern.compile("Starting Minecraft server on \\S*?:(\\d+)");

    /** The port a server that has quit couldn't have, "?" when its log doesn't say which, null when it wasn't that. */
    static String portInUse(String log) {
        if (!log.contains(BIND_FAILED)) return null;
        Matcher at = PORT.matcher(log);
        String port = "?";
        while (at.find()) port = at.group(1);
        return port;
    }

    /**
     * Gradle arguments that run the task in an instance folder instead of its usual one. RetroFuturaGradle reads the
     * working folder when the task starts and passes it on as --gameDir, so moving it before then is enough.
     */
    private static List<String> instanceArgs(File gameDir, String task) throws IOException {
        File script = new File(new File(gameDir, "marionette"), "instance.init.gradle");
        script.getParentFile()
            .mkdirs();
        String folder = groovyString(gameDir.getAbsolutePath());
        String name = groovyString(task);
        String text = String.join(
            "\n",
            "// Written by marionette launch --instance, rewritten on every launch",
            "gradle.taskGraph.whenReady { graph ->",
            "    def moved = graph.allTasks.findAll { (it.name == " + name
                + " || it.path == "
                + name
                + ") && it.hasProperty('workingDir') }",
            "    if (moved.isEmpty()) throw new GradleException('marionette launch --instance: no task with a workingDir called ' + "
                + name
                + ")",
            "    moved.each { it.workingDir = new File(" + folder + ") }",
            "}",
            "");
        Files.write(script.toPath(), text.getBytes(StandardCharsets.UTF_8));
        // The configuration cache would hand back the task as it was set up without the script
        return new ArrayList<>(Arrays.asList("--init-script", script.getAbsolutePath(), "--no-configuration-cache"));
    }

    public static String groovyString(String value) {
        return "'" + value.replace("\\", "/")
            .replace("'", "\\'") + "'";
    }

    private static boolean isServerTask(String task) {
        return task != null && task.toLowerCase()
            .contains("server");
    }

    /** The folders RetroFuturaGradle and the full pack tasks run in. */
    static File gameDirFor(File project, String task) {
        String lower = task.toLowerCase();
        if (lower.contains("fullpack")) {
            String side = lower.contains("server") ? "Server" : lower.contains("17") ? "Client17" : "Client";
            return new File(new File(new File(project, "run"), "fullpack"), side);
        }
        return new File(new File(project, "run"), lower.contains("server") ? "server" : "client");
    }

    /** Standing permission from the user, for every Minecraft mod repo. */
    private static void acceptEula(File gameDir) throws IOException {
        gameDir.mkdirs();
        Files.write(new File(gameDir, "eula.txt").toPath(), "eula=true\n".getBytes(StandardCharsets.UTF_8));
    }

    /** Gradle 9 needs Java 17 or newer and PATH often has something older. Null means leave JAVA_HOME alone. */
    public static File jdkForGradle(String javaHome) {
        if (javaHome != null && majorVersion(new File(javaHome)) >= 17) return null;
        File best = null;
        int bestMajor = 0;
        for (Jdks.Installed installed : Jdks.installed(Jdks.folder())) {
            File jdk = installed.home;
            int major = majorVersion(jdk);
            // 21 is what this workspace's Gradle runs on, anything else 17+ is only a fallback.
            if (major == 21) return jdk;
            if (major >= 17 && (best == null || major < bestMajor)) {
                best = jdk;
                bestMajor = major;
            }
        }
        return best;
    }

    public static int majorVersion(File jdk) {
        File release = new File(jdk, "release");
        if (!release.isFile()) return 0;
        try {
            for (String line : Files.readAllLines(release.toPath(), StandardCharsets.ISO_8859_1)) {
                if (!line.startsWith("JAVA_VERSION=")) continue;
                String version = line.substring(line.indexOf('"') + 1);
                if (version.startsWith("1.")) return Integer.parseInt(version.substring(2, 3));
                int end = 0;
                while (end < version.length() && Character.isDigit(version.charAt(end))) end++;
                return end == 0 ? 0 : Integer.parseInt(version.substring(0, end));
            }
        } catch (IOException | NumberFormatException e) {
            return 0;
        }
        return 0;
    }

    // ---- attaching ----

    /** Blocks until the game says it has loaded. A dead process fails right away instead of running out the clock. */
    public static Map<String, Object> waitReady(File gameDir, long deadline, Process process)
        throws InterruptedException {
        return waitReady(gameDir, deadline, process, null, null, System.currentTimeMillis());
    }

    /**
     * watch, when there is one, ends the wait once the game's log says it loaded and still nothing answers. A crash
     * report from after since is this load's.
     */
    public static Map<String, Object> waitReady(File gameDir, long deadline, Process process, Runnable eachPoll,
        LoadWatch watch, long since) throws InterruptedException {
        String why = "no control file in " + gameDir;
        // Always asks once, or --timeout 0 calls a game that's up not running
        deadline = Math.max(deadline, System.currentTimeMillis() + 1000);
        while (System.currentTimeMillis() < deadline) {
            Map<String, Object> stopped = loadStopped(gameDir, process, since);
            if (stopped != null) return stopped;
            if (eachPoll != null) eachPoll.run();
            if (watch != null) {
                long now = System.currentTimeMillis();
                watch.poll(now);
                Map<String, Object> without = watch.failure(now, gameDir);
                if (without != null) return without;
            }
            File file = ControlFile.location(gameDir);
            if (file.isFile()) {
                try (Connection connection = new Connection(ControlFile.read(file))) {
                    Map<String, Object> reply = waitReadyOn(connection, gameDir, deadline, process, eachPoll, since);
                    if (reply != null) return reply;
                    // A token mismatch is a stale file from a game that was killed, and its replacement is on the way.
                    why = "the control file is stale";
                } catch (ConnectException e) {
                    why = "the game is not listening yet";
                } catch (IOException | RuntimeException e) {
                    // The game went away mid-wait or is still writing its file, the process check above sorts out
                    // which.
                    why = String.valueOf(e);
                }
            }
            Thread.sleep(POLL_MS);
        }
        return failure("not_running", why);
    }

    /**
     * Waits on a game that is listening. hello answers straight away even mid-load, so the process and crash reports
     * get a look several times a second until the client thread runs, then wait-for --ready goes in short slices. A
     * game sitting on a crash screen it wrote a report for ends the wait at once rather than at the timeout. Null when
     * the control file turns out to be stale.
     */
    private static Map<String, Object> waitReadyOn(Connection connection, File gameDir, long deadline, Process process,
        Runnable eachPoll, long since) throws IOException, InterruptedException {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("ready", Boolean.TRUE);
        while (System.currentTimeMillis() < deadline) {
            Map<String, Object> hello = connection.call("hello", new LinkedHashMap<String, Object>(), 5_000);
            if (!Boolean.TRUE.equals(hello.get("ok"))) {
                return "unauthorized".equals(((Map<?, ?>) hello.get("error")).get("code")) ? null : hello;
            }
            if (gameThreadRunning((Map<?, ?>) hello.get("result"))) {
                long slice = Math.max(1000, Math.min(READY_SLICE_MS, deadline - System.currentTimeMillis()));
                args.put("timeout", slice / 1000.0);
                Map<String, Object> reply = connection.call("wait-for", args, slice);
                if (Boolean.TRUE.equals(reply.get("ok"))) return withAlerts(reply, connection.alerts());
                if (!"timeout".equals(((Map<?, ?>) reply.get("error")).get("code"))) {
                    return withAlerts(reply, connection.alerts());
                }
            } else {
                Thread.sleep(LOADING_POLL_MS);
            }
            Map<String, Object> stopped = loadStopped(gameDir, process, since);
            if (stopped != null) return withAlerts(stopped, connection.alerts());
            if (eachPoll != null) eachPoll.run();
        }
        return withAlerts(
            failure("timeout", "the game was still loading when the timeout ran out"),
            connection.alerts());
    }

    /**
     * Whether the game's main thread is pumping commands yet, so a wait-for --ready can be answered. A client says
     * clientThreadRunning, a dedicated server says serverThreadRunning.
     */
    public static boolean gameThreadRunning(Map<?, ?> hello) {
        return hello != null && (Boolean.TRUE.equals(hello.get("clientThreadRunning"))
            || Boolean.TRUE.equals(hello.get("serverThreadRunning")));
    }

    private static final long READY_SLICE_MS = 2_000;
    private static final long LOADING_POLL_MS = 250;

    /** Why a load can't finish any more: the process ended, or the game wrote a crash report and sits on it. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> loadStopped(File gameDir, Process process, long since) {
        if (process != null && !process.isAlive()) {
            return failure("exited", "the launch process ended before the game was ready");
        }
        File crash = newestCrash(gameDir);
        if (crash == null || crash.lastModified() < since) return null;
        Map<String, Object> out = failure("crashed", "the game crashed while loading, see " + crash.getPath());
        ((Map<String, Object>) out.get("error")).put("crashReport", crash.getPath());
        return out;
    }

    /** Puts alerts the game handed out on the way onto the reply, so they reach whoever reads it. */
    @SuppressWarnings("unchecked")
    static Map<String, Object> withAlerts(Map<String, Object> reply, List<Object> alerts) {
        if (alerts.isEmpty()) return reply;
        Object already = reply.get("alerts");
        List<Object> all = new ArrayList<>(alerts);
        if (already instanceof List) {
            for (Object alert : (List<Object>) already) {
                if (!all.contains(alert)) all.add(alert);
            }
        }
        reply.put("alerts", all);
        return reply;
    }

    /**
     * wait-for --ready on a game whose launch is under way but that hasn't opened its socket yet, which is where a
     * launch cut short by still_waiting leaves it. Waits as launch would have.
     */
    public static Map<String, Object> waitForLoad(File gameDir, Map<String, Object> args) throws InterruptedException {
        long timeoutMs = (long) (((Number) args.get("timeout")).doubleValue() * 1000);
        long now = System.currentTimeMillis();
        // From when that launch started, or a game that crashed between the two commands would never be noticed
        long launched = startedFile(gameDir).lastModified();
        long since = launched > 0 ? Math.min(now, launched) : now;
        File log = new File(gameDir, "marionette/launch.log");
        long[] gone = { 0 };
        boolean[] died = { false };
        Map<String, Object> ready = waitReady(gameDir, now + timeoutMs, null, null, new LoadWatch(log, since) {

            @Override
            Map<String, Object> failure(long at, File dir) {
                Map<String, Object> failed = super.failure(at, dir);
                if (failed != null || at - gone[0] < 1000) return failed;
                // Twice in a row, as the game's own claim takes over from the launch's as it comes up
                boolean loading = Owners.read(dir) == null || Owners.loading(dir) || portTaken(dir);
                gone[0] = at;
                if (loading) died[0] = false;
                else if (died[0]) return exitedWhileLoading(log);
                else died[0] = true;
                return null;
            }
        }, since);
        Object error = ready.get("error");
        if (error instanceof Map && "not_running".equals(((Map<?, ?>) error).get("code")) && loading(gameDir)) {
            return failure(
                "timeout",
                "the game was still loading when the timeout ran out, it hasn't opened its control socket yet");
        }
        return ready;
    }

    private static Map<String, Object> exitedWhileLoading(File log) {
        Map<String, Object> failed = failure("exited", "the launch ended before the game was up");
        @SuppressWarnings("unchecked")
        Map<String, Object> error = (Map<String, Object>) failed.get("error");
        if (log.isFile()) {
            error.put("log", log.getPath());
            error.put("logTail", tail(log));
        }
        return failed;
    }

    private static File startedFile(File gameDir) {
        return new File(gameDir, "marionette/launch.started");
    }

    /** The process's pid, or -1 on Java 8 on Windows, which has no way to ask. */
    private static long pidOf(Process process) {
        try {
            return ((Number) Process.class.getMethod("pid")
                .invoke(process)).longValue();
        } catch (ReflectiveOperationException | RuntimeException e) {
            try {
                java.lang.reflect.Field pid = process.getClass()
                    .getDeclaredField("pid");
                pid.setAccessible(true);
                return ((Number) pid.get(process)).longValue();
            } catch (ReflectiveOperationException | RuntimeException none) {
                return -1;
            }
        }
    }

    /** A launch is under way here: its log was written in the last two minutes. */
    public static boolean loading(File gameDir) {
        File log = new File(gameDir, "marionette/launch.log");
        return log.isFile() && System.currentTimeMillis() - log.lastModified() < 120_000;
    }

    public static boolean isUp(File gameDir) {
        File file = ControlFile.location(gameDir);
        if (!file.isFile()) return false;
        try (Connection connection = new Connection(ControlFile.read(file))) {
            return Boolean.TRUE.equals(
                connection.call("hello", new LinkedHashMap<String, Object>(), 3_000)
                    .get("ok"));
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static Map<String, Object> describeFailure(Map<String, Object> reply, Process process, File log,
        File gameDir) {
        Map<?, ?> error = (Map<?, ?>) reply.get("error");
        Map<String, Object> out = failure(String.valueOf(error.get("code")), String.valueOf(error.get("message")));
        Map<String, Object> detail = (Map<String, Object>) out.get("error");
        // Such as the trouble that stopped a wait or the crash report a load died on
        for (Map.Entry<?, ?> entry : error.entrySet()) {
            detail.putIfAbsent(String.valueOf(entry.getKey()), entry.getValue());
        }
        if (reply.get("alerts") != null) out.put("alerts", reply.get("alerts"));
        detail.put("processAlive", process.isAlive());
        if (!process.isAlive()) detail.put("exitCode", (long) process.exitValue());
        detail.put("log", log.getPath());
        detail.put("logTail", tail(log));
        if (!process.isAlive()) {
            String port = null;
            try {
                port = portInUse(LogReader.text(Files.readAllBytes(log.toPath())));
            } catch (IOException e) {
                // Then it's only exited
            }
            if (port != null) {
                detail.put("code", "port_in_use");
                detail.put(
                    "message",
                    "the server quit because something else has port " + port
                        + ". Stop that, or give this one another with --server-args \"--port 25566\"");
            }
        }
        File crash = newestCrash(gameDir);
        if (crash != null) detail.put("newestCrashReport", crash.getPath());
        return out;
    }

    private static final int PROGRESS_LINES = 5;

    /**
     * The last few non-blank lines of the launch log, trimmed of log4j's time and thread, so a launch cut short says
     * where the load had got to (a Gradle task, an FML stage) rather than leaving it to a guess.
     */
    static List<String> progress(File log) {
        List<String> out = new ArrayList<>();
        List<String> lines = tail(log);
        for (int i = lines.size() - 1; i >= 0 && out.size() < PROGRESS_LINES; i--) {
            String line = lines.get(i)
                .trim();
            if (line.isEmpty()) continue;
            int at = line.indexOf("]: ");
            if (at >= 0) line = line.substring(at + 3);
            out.add(0, line.length() > 200 ? line.substring(0, 200) + "..." : line);
        }
        return out;
    }

    public static List<String> tail(File log) {
        try {
            List<String> lines = Arrays.asList(
                LogReader.text(Files.readAllBytes(log.toPath()))
                    .split("\r?\n"));
            return new ArrayList<>(lines.subList(Math.max(0, lines.size() - LOG_TAIL_LINES), lines.size()));
        } catch (IOException e) {
            return Collections.emptyList();
        }
    }

    private static File newestCrash(File gameDir) {
        File[] reports = new File(gameDir, "crash-reports").listFiles();
        if (reports == null) return null;
        File newest = null;
        for (File report : reports) {
            if (newest == null || report.lastModified() > newest.lastModified()) newest = report;
        }
        return newest;
    }

    // ---- stop ----

    @SuppressWarnings("unchecked")
    private static Map<String, Object> stop(Map<String, Object> args, File gameDir)
        throws IOException, InterruptedException {
        Map<String, Object> reply = stopGame(args, gameDir, true);
        // Jars set aside by launch --without-mod go back once the game is gone, and only then.
        Object result = reply.get("result");
        if (Boolean.TRUE.equals(reply.get("ok")) && result instanceof Map) {
            SharedMods.restore(gameDir)
                .report((Map<String, Object>) result);
        }
        return reply;
    }

    private static Map<String, Object> stopGame(Map<String, Object> args, File gameDir, boolean waitForLaunch)
        throws IOException, InterruptedException {
        long limitMs = (long) (((Number) args.get("timeout")).doubleValue() * 1000);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("gameDir", gameDir.getPath());
        long started = System.currentTimeMillis();
        // A launch still starting one: stop said nothing was there and left it to finish loading. Wait for it to come
        // up, within the timeout, and stop it as usual.
        while (waitForLaunch && !isUp(gameDir) && Owners.loading(gameDir)) {
            if (System.currentTimeMillis() - started > limitMs) {
                return failure(
                    "still_launching",
                    "a launch is still starting a game in " + gameDir
                        + " after "
                        + limitMs / 1000
                        + "s. Run stop again once it's up, or give a longer --timeout");
            }
            Thread.sleep(POLL_MS);
        }
        if (!isUp(gameDir)) {
            // Not answering but still there, so hung. Give it the timeout in case it's only slow
            long hungPid = recordedPid(gameDir);
            // The port too: a killed game's pid can be another JVM's by now, and that one must be left alone
            if (!portTaken(gameDir) || !isJavaProcess(hungPid)) {
                result.put("stopped", Boolean.FALSE);
                String idle = IdleClosed.describe(gameDir);
                result.put("reason", "nothing is listening in that folder" + (idle == null ? "" : ", " + idle));
                return success(result);
            }
            while (!isUp(gameDir)) {
                boolean alive = isJavaProcess(hungPid);
                if (alive && System.currentTimeMillis() - started <= limitMs) {
                    Thread.sleep(POLL_MS);
                    continue;
                }
                if (alive) kill(hungPid);
                result.put("stopped", Boolean.TRUE);
                result.put("forced", alive);
                if (alive) result.put("reason", "it stopped answering");
                result.put("seconds", (System.currentTimeMillis() - started) / 1000.0);
                return success(result);
            }
        }
        Long pid = null;
        try (Connection connection = open(gameDir)) {
            Object raw = ((Map<?, ?>) connection.call("hello", new LinkedHashMap<String, Object>(), 3_000)
                .get("result")).get("pid");
            if (raw instanceof Number) pid = ((Number) raw).longValue();
            connection.call("quit", new LinkedHashMap<String, Object>(), 5_000);
        } catch (IOException | RuntimeException e) {
            // Either it's already closing or the client thread is hung. Waiting below tells which.
        }
        // hello didn't say, so the pid the game wrote next to its port, as long as that is still a JVM
        if (pid == null) {
            long recorded = recordedPid(gameDir);
            if (isJavaProcess(recorded)) pid = recorded;
        }
        boolean forced = false;
        while (isUp(gameDir)) {
            if (System.currentTimeMillis() - started > limitMs) {
                if (pid == null) return failure("still_running", "it did not quit and I have no pid to kill");
                kill(pid);
                forced = true;
                break;
            }
            Thread.sleep(POLL_MS);
        }
        // The socket closes well before the world has finished saving, and a relaunch can't start until the process is
        // gone.
        while (pid != null && processAlive(pid)) {
            if (System.currentTimeMillis() - started > limitMs) {
                kill(pid);
                forced = true;
                break;
            }
            Thread.sleep(PROCESS_POLL_MS);
        }
        result.put("stopped", Boolean.TRUE);
        result.put("forced", forced);
        result.put("seconds", (System.currentTimeMillis() - started) / 1000.0);
        return success(result);
    }

    /** Whether something still takes connections on the game's control port, answering or not. */
    public static boolean portTaken(File gameDir) {
        return Owners.listening(Targets.readControl(gameDir));
    }

    private static long recordedPid(File gameDir) {
        File file = ControlFile.location(gameDir);
        if (!file.isFile()) return -1;
        try {
            return ControlFile.read(file).pid;
        } catch (IOException | RuntimeException e) {
            return -1;
        }
    }

    // A stale control file's pid can belong to something else by now, so only ever touch a JVM
    public static boolean isJavaProcess(long pid) throws IOException, InterruptedException {
        return processName(pid).contains("java");
    }

    /** A launch's own process: this CLI, Gradle, or the shell that gradlew.bat or --command runs in. */
    public static boolean isLauncherProcess(long pid) throws IOException, InterruptedException {
        String name = processName(pid);
        return name.contains("java") || name.contains("cmd.exe")
            || name.trim()
                .matches("(.*/)?-?(ba|z|da)?sh");
    }

    /** In lower case and empty when there's none. On Windows the whole line tasklist has for it. */
    private static String processName(long pid) throws IOException, InterruptedException {
        if (pid <= 0) return "";
        ProcessBuilder builder = WINDOWS ? new ProcessBuilder("tasklist", "/FI", "PID eq " + pid, "/NH")
            : new ProcessBuilder("ps", "-p", Long.toString(pid), "-o", "comm=");
        Process list = builder.redirectErrorStream(true)
            .start();
        StringBuilder text = new StringBuilder();
        try (java.io.BufferedReader in = new java.io.BufferedReader(
            new java.io.InputStreamReader(list.getInputStream()))) {
            String line;
            while ((line = in.readLine()) != null) text.append(line);
        }
        list.waitFor();
        return text.toString()
            .toLowerCase();
    }

    public static boolean processAlive(long pid) throws IOException, InterruptedException {
        if (!WINDOWS) {
            return new ProcessBuilder("kill", "-0", Long.toString(pid)).redirectErrorStream(true)
                .start()
                .waitFor() == 0;
        }
        Process list = new ProcessBuilder("tasklist", "/FI", "PID eq " + pid, "/NH").redirectErrorStream(true)
            .start();
        StringBuilder text = new StringBuilder();
        try (java.io.BufferedReader in = new java.io.BufferedReader(
            new java.io.InputStreamReader(list.getInputStream()))) {
            String line;
            while ((line = in.readLine()) != null) text.append(line);
        }
        list.waitFor();
        return text.toString()
            .contains(Long.toString(pid));
    }

    private static void kill(long pid) throws IOException, InterruptedException {
        List<String> command = WINDOWS ? Arrays.asList("taskkill", "/F", "/PID", Long.toString(pid))
            : Arrays.asList("kill", "-9", Long.toString(pid));
        new ProcessBuilder(command).redirectErrorStream(true)
            .start()
            .waitFor();
    }

    public static Map<String, Object> success(Map<String, Object> result) {
        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("ok", Boolean.TRUE);
        reply.put("result", result);
        return reply;
    }

    public static Map<String, Object> failure(String code, String message) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("code", code);
        error.put("message", message);
        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("ok", Boolean.FALSE);
        reply.put("error", error);
        return reply;
    }
}
