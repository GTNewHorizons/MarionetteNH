package com.gtnewhorizons.marionettenh.cli;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.gtnewhorizons.marionettenh.cli.analysis.SideCheck;
import com.gtnewhorizons.marionettenh.cli.launch.Launcher;
import com.gtnewhorizons.marionettenh.cli.script.Scripts;
import com.gtnewhorizons.marionettenh.command.ArgSpec;
import com.gtnewhorizons.marionettenh.command.CommandSpec;
import com.gtnewhorizons.marionettenh.command.CommandTable;
import com.gtnewhorizons.marionettenh.command.ServerForward;
import com.gtnewhorizons.marionettenh.log.LogReader;
import com.gtnewhorizons.marionettenh.session.ControlFile;
import com.gtnewhorizons.marionettenh.session.IdleClosed;

/**
 * Which game a command goes to, and one open connection per game. A command can be aimed with @client, @server or
 * a game folder after the @, so a session can drive a server and its client together.
 */
public final class Targets implements Closeable {

    private static final String[] CLIENT_DIRS = { ".", "run/client", "run/fullpack/Client", "run/fullpack/Client17" };
    private static final String[] SERVER_DIRS = { "run/server", "run/fullpack/Server" };

    /** --dir, used when a command names no target. */
    private final String defaultDir;
    private final long timeoutMs;
    /** The session sending these commands, see Owners. */
    private final String caller;
    /** --take-over, drive another session's game anyway and make it this one's. */
    private final boolean takeOver;
    private final Map<String, Connection> connections = new LinkedHashMap<>();
    /** Where monitor writes its lines as they happen. Null collects them into its reply instead, for MCP. */
    private java.util.function.Consumer<Map<String, Object>> stream;

    public Targets(String defaultDir, long timeoutMs) {
        this(defaultDir, timeoutMs, false);
    }

    public Targets(String defaultDir, long timeoutMs, boolean takeOver) {
        this(defaultDir, timeoutMs, takeOver, Owners.caller());
    }

    public Targets(String defaultDir, long timeoutMs, boolean takeOver, String caller) {
        this.defaultDir = defaultDir;
        this.timeoutMs = timeoutMs;
        this.takeOver = takeOver;
        this.caller = caller;
    }

    void streamTo(java.util.function.Consumer<Map<String, Object>> stream) {
        this.stream = stream;
    }

    static boolean isTarget(String token) {
        return token != null && token.startsWith("@") && token.length() > 1;
    }

    /**
     * The folder to use as --dir for a target. Null means the usual search. @client and @server pick whichever of their
     * usual folders has the newest running game.
     */
    String dirFor(String target) {
        if (target == null) return defaultDir;
        String name = target.startsWith("@") ? target.substring(1) : target;
        if ("client".equals(name)) return pick(CLIENT_DIRS, null, caller);
        if ("client2".equals(name)) return secondPlayer(null);
        if (name.startsWith("client:")) return secondPlayer(name.substring("client:".length()));
        if ("server".equals(name)) return pick(SERVER_DIRS, SERVER_DIRS[0], caller);
        return MsysPaths.toNative(name);
    }

    private static boolean isAlias(String target) {
        return "@client".equals(target) || "@server".equals(target)
            || "@client2".equals(target)
            || target != null && target.startsWith("@client:");
    }

    /**
     * A second player's folder, as launch --username makes it next to a usual client folder: the one for that name,
     * or with no name the one with the newest running game.
     */
    private static String secondPlayer(String username) {
        String newest = null;
        long newestTime = 0;
        for (String base : CLIENT_DIRS) {
            File folder = new File(base).getAbsoluteFile();
            File parent = folder.getParentFile();
            File[] siblings = parent == null ? null : parent.listFiles(File::isDirectory);
            if (siblings == null) continue;
            String prefix = folder.getName() + "-";
            for (File sibling : siblings) {
                String name = sibling.getName();
                if (!name.startsWith(prefix) || name.length() == prefix.length()) continue;
                if (username != null && !name.substring(prefix.length())
                    .equalsIgnoreCase(username)) continue;
                File control = ControlFile.location(sibling);
                long time = control.isFile() ? control.lastModified() : 1;
                if (time > newestTime) {
                    newest = sibling.getPath();
                    newestTime = time;
                }
            }
        }
        if (newest != null) return newest;
        return "no-second-player-" + (username == null ? "running" : username);
    }

    /**
     * The caller's own game among these folders and the instances next to them, else the newest game in them that no
     * other session holds.
     */
    static String pick(String[] candidates, String otherwise, String caller) {
        File own = Owners.ownedBy(caller, candidates);
        if (own != null) return own.getPath();
        String newest = null;
        long newestTime = 0;
        for (String candidate : candidates) {
            if (Owners.heldByOther(new File(candidate), caller)) continue;
            File control = ControlFile.location(new File(candidate));
            if (control.isFile() && control.lastModified() > newestTime) {
                newest = candidate;
                newestTime = control.lastModified();
            }
        }
        if (newest != null) return newest;
        for (String candidate : candidates) {
            if (!".".equals(candidate) && new File(candidate, "logs").isDirectory()) return candidate;
        }
        return otherwise;
    }

    /** Default timeouts up to this many seconds are guards that may shrink to fit the run's time. */
    private static final double GUARD_TIMEOUT_S = 120;

    /** Runs one command on a target and always hands back a reply, ok or not. */
    public Map<String, Object> call(String target, CommandSpec spec, Map<String, Object> args)
        throws InterruptedException {
        args = withLocalPaths(spec, args);
        // An agent may give up on the call this runs in, so nothing may block past what this run has left.
        long room = Budget.roomMs();
        if (room != Long.MAX_VALUE && !"launch".equals(spec.name) && !"monitor".equals(spec.name)) {
            long own = CommandTable.ownWaitMs(args);
            ArgSpec timeout = spec.arg("timeout");
            Object seconds = args.get("seconds");
            // The work's own length when the command says it (perf, profile), and it fits with room to spare
            boolean workFits = seconds instanceof Number && ((Number) seconds).doubleValue() * 1000 < room / 2;
            if (own > room && room >= 1000
                && timeout != null
                && timeout.defaultValue instanceof Number
                && (workFits || seconds == null && ((Number) timeout.defaultValue).doubleValue() <= GUARD_TIMEOUT_S)
                && args.get("timeout") instanceof Number
                && ((Number) timeout.defaultValue).doubleValue() == ((Number) args.get("timeout")).doubleValue()) {
                // A default of two minutes or less is only a guard, so it shrinks to what this run has left rather than
                // refusing, and so does any default when --seconds says the work itself is short. A longer default
                // with nothing saying so (dumps, language) means the work takes that long, so cutting it would only
                // fail it half done: that one is still refused, with the advice to run it in the background
                args = new LinkedHashMap<>(args);
                args.put("timeout", (double) (room / 1000));
                own = CommandTable.ownWaitMs(args);
            }
            if (own > room) {
                return "wait-for".equals(spec.name) ? waitWithin(target, spec, args, room)
                    : Budget.tooLong(spec.name, own, room);
            }
        }
        return run(target, spec, args);
    }

    /** The command itself, with whatever timeout it has. */
    private Map<String, Object> run(String target, CommandSpec spec, Map<String, Object> args)
        throws InterruptedException {
        // About this CLI, no game needed
        if ("version".equals(spec.name)) return Release.version();
        // About every game on the machine, not the one in some folder
        if ("games".equals(spec.name)) {
            try {
                return Games.run(args);
            } catch (IOException e) {
                return Launcher.failure("internal", String.valueOf(e));
            }
        }
        // On two games, neither of them this target's
        if ("compare".equals(spec.name)) return Compare.run(args, this::call, this::unfreezeOnExit);
        // Reads a mod's bytecode, no game needed
        if ("side-check".equals(spec.name)) {
            try {
                return SideCheck.run(args);
            } catch (IOException e) {
                return Launcher.failure("internal", String.valueOf(e));
            }
        }
        // launch works the folder out from its task, @server would only guess
        String dir = "launch".equals(spec.name) && isAlias(target) ? null : dirFor(target);
        try {
            if ("launch".equals(spec.name)) {
                drop(Connection.findGameDir(dir));
                // Checked inside, once it knows which folder the game goes in
                return Launcher.run(spec, args, dir, takeOver);
            }
            File gameDir = Connection.findGameDir(dir);
            Map<String, Object> refused = Owners.check(gameDir, caller, takeOver, spec.name);
            if (refused != null) return refused;
            if ("monitor".equals(spec.name)) {
                drop(gameDir);
                return Monitor.run(args, gameDir, stream);
            }
            if (spec.cliOnly) {
                drop(gameDir);
                return Launcher.run(spec, args, dir, takeOver);
            }
            // A game still loading has no socket to ask yet, so wait for it the way launch does
            if ("wait-for".equals(spec.name) && Boolean.TRUE.equals(args.get("ready"))
                && !Launcher.isUp(gameDir)
                && Launcher.loading(gameDir)) {
                drop(gameDir);
                return Launcher.waitForLoad(gameDir, args);
            }
            if (Boolean.TRUE.equals(args.get("ready"))) {
                drop(gameDir);
                long limit = (long) (((Number) args.get("timeout")).doubleValue() * 1000);
                return Launcher.waitReady(gameDir, System.currentTimeMillis() + limit, null);
            }
            if ("hotswap".equals(spec.name)) return hotswap(gameDir, spec, args);
            if ("hold".equals(spec.name)) return hold(gameDir, spec, args);
            Map<String, Object> reply = send(gameDir, spec, args);
            ServerForward forward = ServerForward.take(reply);
            if (forward != null) {
                Map<String, Object> fromServer = onItsServer(spec, forward, reply);
                if (fromServer != null) return fromServer;
            }
            if (Budget.roomMs() > CONTEXT_MS && wantsContext(spec.name, reply)) addContext(gameDir, reply);
            return reply;
        } catch (IOException e) {
            return Launcher.failure("internal", String.valueOf(e));
        }
    }

    /**
     * Runs a client's command on the dedicated server it's playing on, when that one has Marionette too. Null when
     * there's no such server, and a refusal when it's another session's.
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> onItsServer(CommandSpec spec, ServerForward forward, Map<String, Object> clientReply)
        throws IOException, InterruptedException {
        if (!spec.onDedicated) return null;
        File serverDir = Games.serverOn(forward.port);
        if (serverDir == null) {
            Map<String, Object> error = (Map<String, Object>) clientReply.get("error");
            error.put(
                "message",
                error.get("message") + ". This client is on a server on port "
                    + forward.port
                    + ", but no Marionette answers for that one");
            return null;
        }
        Map<String, Object> refused = Owners.check(serverDir, caller, takeOver, spec.name);
        if (refused != null) return refused;
        Map<String, Object> reply = send(serverDir, spec, forward.args);
        reply.put("ranOn", serverDir.getPath());
        return reply;
    }

    /** On a connection of its own, which the server takes for this process being there. */
    private Closeable unfreezeOnExit(String target) throws IOException {
        Connection connection = new Connection(
            ControlFile.read(ControlFile.location(Connection.findGameDir(dirFor(target)))));
        Map<String, Object> reply = connection.call("unfreeze-on-hang-up", new LinkedHashMap<>(), timeoutMs);
        if (Boolean.TRUE.equals(reply.get("ok"))) return connection;
        connection.close();
        throw new IOException("its Marionette is older than this one");
    }

    private Map<String, Object> send(File gameDir, CommandSpec spec, Map<String, Object> args)
        throws IOException, InterruptedException {
        if ("run".equals(spec.name)) return Scripts.run(gameDir, args, sent -> callGame(gameDir, spec, sent));
        return callGame(gameDir, spec, args);
    }

    /** What asking the game where it is may need, at least. */
    private static final long CONTEXT_MS = 3_000;

    /** Failures that say nothing about where the player is, or come from a game that can't answer anyway. */
    private static final java.util.Set<String> NO_CONTEXT = new java.util.HashSet<>(
        Arrays.asList(
            "bad_args",
            "not_running",
            "other_session",
            "unknown_command",
            "stalled",
            "trouble",
            "internal",
            "no_player",
            "command_failed",
            "command_usage",
            "no_permission"));

    /**
     * Whether a failure gets a snapshot of the game: commands that act on the game, waits and expects. With it the
     * fix is usually one step, without it the next call is a state to see what went wrong.
     */
    static boolean wantsContext(String command, Map<String, Object> reply) {
        if (Boolean.TRUE.equals(reply.get("ok"))) return false;
        Object error = reply.get("error");
        if (!(error instanceof Map) || ((Map<?, ?>) error).containsKey("context")) return false;
        if (NO_CONTEXT.contains(((Map<?, ?>) error).get("code"))) return false;
        CommandSpec spec = CommandTable.get(command);
        return spec != null
            && (CommandTable.ACT.equals(spec.group) || "wait-for".equals(command) || "expect".equals(command));
    }

    /** Puts error.context on a failed reply, for a failed expect in a session. */
    void addContext(String target, Map<String, Object> reply) {
        if (!wantsContext("expect", reply)) return;
        addContext(Connection.findGameDir(dirFor(target)), reply);
    }

    @SuppressWarnings("unchecked")
    private void addContext(File gameDir, Map<String, Object> reply) {
        Map<String, Object> state = callGame(gameDir, CommandTable.get("state"), new LinkedHashMap<String, Object>());
        Map<String, Object> context = context(state);
        if (context != null) ((Map<String, Object>) reply.get("error")).put("context", context);
    }

    /** The few things about the game that say why an action missed: screen, where the player is and looks, target. */
    static Map<String, Object> context(Map<String, Object> stateReply) {
        if (stateReply == null || !Boolean.TRUE.equals(stateReply.get("ok"))) return null;
        Map<?, ?> state = (Map<?, ?>) stateReply.get("result");
        Object player = state.get("player");
        if (!(player instanceof Map)) return null;
        Map<?, ?> p = (Map<?, ?>) player;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("screen", state.get("screen"));
        if (state.get("world") instanceof Map) out.put("dim", ((Map<?, ?>) state.get("world")).get("dimension"));
        Map<String, Object> at = new LinkedHashMap<>();
        for (String axis : new String[] { "x", "y", "z" }) at.put(axis, rounded(p.get(axis), 100));
        for (String angle : new String[] { "yaw", "pitch" }) {
            if (p.get(angle) != null) at.put(angle, rounded(p.get(angle), 10));
        }
        at.put("gameMode", p.get("gameMode"));
        at.put("health", p.get("health"));
        if (p.get("held") instanceof Map) at.put("held", ((Map<?, ?>) p.get("held")).get("id"));
        out.put("player", at);
        out.put("target", p.get("target"));
        return out;
    }

    private static Object rounded(Object value, int steps) {
        if (!(value instanceof Number)) return value;
        return Math.round(((Number) value).doubleValue() * steps) / (double) steps;
    }

    /** Only something outside the game can ask its JVM which port the debugger is on, and it changes each time. */
    private Map<String, Object> hold(File gameDir, CommandSpec spec, Map<String, Object> args)
        throws IOException, InterruptedException {
        Map<String, Object> reply = callGame(gameDir, spec, args);
        if (!(reply.get("error") instanceof Map<?, ?>error) || !"needs_debugger_port".equals(error.get("code"))) {
            return reply;
        }
        ControlFile control = readControl(gameDir);
        Integer port = control == null ? null : Attach.debuggerPort(control.pid);
        if (port == null) return reply;
        Map<String, Object> sent = new LinkedHashMap<>(args);
        sent.put("port", port.longValue());
        return callGame(gameDir, spec, sent);
    }

    /**
     * The game can't give itself the agent that redefines classes, so the first swap loads it from here. Paths are made
     * absolute too, since the game's working folder isn't the one the command was typed in.
     */
    private Map<String, Object> hotswap(File gameDir, CommandSpec spec, Map<String, Object> args)
        throws IOException, InterruptedException {
        Map<String, Object> sent = new LinkedHashMap<>(args);
        if (sent.get("from") != null) sent.put("from", absolutePaths((String) sent.get("from")));
        Map<String, Object> built = null;
        if (Boolean.TRUE.equals(args.get("build"))) {
            Map<String, Object> hello = callGame(
                gameDir,
                CommandTable.get("hello"),
                new LinkedHashMap<String, Object>());
            if (!Boolean.TRUE.equals(hello.get("ok"))) return hello;
            boolean dev = Boolean.TRUE.equals(((Map<?, ?>) hello.get("result")).get("deobf"));
            File project = new File(args.get("project") == null ? "." : (String) args.get("project"))
                .getCanonicalFile();
            Map<String, Object> build = build(project, dev ? "classes" : "reobfJar");
            if (!Boolean.TRUE.equals(build.get("ok"))) return build;
            built = (Map<String, Object>) build.get("result");
            if (sent.get("from") == null) {
                // A Java 17+ dev run loads through RetroFuturaBootstrap and has no class folders hotswap can find by
                // itself, so say where gradlew classes put them.
                File output = dev ? new File(project, "build/classes/java/main") : new File(project, "build/libs");
                if (output.exists()) sent.put("from", output.getAbsolutePath());
            }
        }
        Map<String, Object> reply = withBuild(callGame(gameDir, spec, sent), built);
        Object error = reply.get("error");
        if (!(error instanceof Map) || !"needs_agent".equals(((Map<?, ?>) error).get("code"))) return reply;
        ControlFile control = readControl(gameDir);
        if (control == null) return reply;
        String problem = Attach.load(control.pid);
        reply = withBuild(callGame(gameDir, spec, sent), built);
        error = reply.get("error");
        // The game has the last word: attaching across Java versions can report a failure that wasn't one.
        if (problem != null && error instanceof Map && "needs_agent".equals(((Map<?, ?>) error).get("code"))) {
            return Launcher.failure(
                "attach_failed",
                "could not load the agent into the game (pid " + control.pid + "): " + problem);
        }
        return reply;
    }

    /** Paths typed relative to where the CLI runs mean nothing to the game, whose working folder is its own. */
    static Map<String, Object> withLocalPaths(CommandSpec spec, Map<String, Object> args) {
        Map<String, Object> out = null;
        for (ArgSpec arg : spec.args) {
            Object value = args.get(arg.name);
            if (!arg.localPath || !(value instanceof String) || ((String) value).isEmpty()) continue;
            if (out == null) out = new LinkedHashMap<>(args);
            out.put(arg.name, new File(MsysPaths.toNative((String) value)).getAbsolutePath());
        }
        return out == null ? args : out;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> withBuild(Map<String, Object> reply, Map<String, Object> built) {
        if (built != null && reply.get("result") instanceof Map)
            ((Map<String, Object>) reply.get("result")).put("build", built);
        return reply;
    }

    /** gradlew with the task, failing with the compiler's own lines when it breaks. */
    static Map<String, Object> build(File project, String task) throws IOException, InterruptedException {
        boolean windows = File.separatorChar == '\\';
        File gradlew = new File(project, windows ? "gradlew.bat" : "gradlew");
        if (!gradlew.isFile()) return Launcher.failure("bad_args", "no " + gradlew.getName() + " in " + project);
        List<String> command = new ArrayList<>();
        if (windows) command.addAll(Arrays.asList("cmd", "/c"));
        command.add(gradlew.getPath());
        command.addAll(Arrays.asList("--console=plain", task));
        ProcessBuilder builder = new ProcessBuilder(command).directory(project)
            .redirectErrorStream(true);
        File jdk = Launcher.jdkForGradle(
            builder.environment()
                .get("JAVA_HOME"));
        if (jdk != null) builder.environment()
            .put("JAVA_HOME", jdk.getPath());
        builder.environment()
            .remove(Utf8Args.ENV);
        long started = System.currentTimeMillis();
        Process process = builder.start();
        List<String> lines = new ArrayList<>();
        try (java.io.BufferedReader in = new java.io.BufferedReader(
            new java.io.InputStreamReader(process.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) lines.add(line);
        }
        int exit = process.waitFor();
        if (exit != 0) {
            List<String> errors = new ArrayList<>();
            for (int i = 0; i < lines.size() && errors.size() < 60; i++) {
                String line = lines.get(i);
                if (line.contains("error:") || line.startsWith("* What went wrong") || line.contains("FAILED")) {
                    for (int j = i; j < Math.min(lines.size(), i + 3); j++) errors.add(lines.get(j));
                }
            }
            Map<String, Object> failed = Launcher.failure("build_failed", "gradlew " + task + " failed in " + project);
            @SuppressWarnings("unchecked")
            Map<String, Object> error = (Map<String, Object>) failed.get("error");
            error.put("errors", errors);
            error.put("tail", new ArrayList<>(lines.subList(Math.max(0, lines.size() - 30), lines.size())));
            return failed;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("task", task);
        result.put("seconds", (System.currentTimeMillis() - started) / 1000.0);
        return Launcher.success(result);
    }

    static String absolutePaths(String from) {
        StringBuilder out = new StringBuilder();
        for (String part : from.split(",")) {
            if (part.trim()
                .isEmpty()) continue;
            if (out.length() > 0) out.append(',');
            out.append(new File(MsysPaths.toNative(part.trim())).getAbsolutePath());
        }
        return out.toString();
    }

    /**
     * A wait longer than this run has left: waits what it can, and if that runs out says still_waiting with the command
     * that waits the rest, picking a file wait up where it was.
     */
    private Map<String, Object> waitWithin(String target, CommandSpec spec, Map<String, Object> args, long room)
        throws InterruptedException {
        double wanted = ((Number) args.get("timeout")).doubleValue();
        Map<String, Object> cut = new LinkedHashMap<>(args);
        cut.put("timeout", Math.max(1.0, Math.floor(room / 1000.0)));
        long started = System.currentTimeMillis();
        // Not through call, which would find a last second still too long and cut it again without end
        Map<String, Object> reply = run(target, spec, cut);
        Object error = reply.get("error");
        if (Boolean.TRUE.equals(reply.get("ok")) || !(error instanceof Map)
            || !"timeout".equals(((Map<?, ?>) error).get("code"))) return reply;
        Map<String, Object> detail = new LinkedHashMap<>((Map<String, Object>) error);
        Map<String, Object> next = new LinkedHashMap<>(args);
        next.put("timeout", Math.max(1.0, Math.ceil(wanted - (System.currentTimeMillis() - started) / 1000.0)));
        Object resume = detail.remove("resume");
        if (resume instanceof Map) next.putAll((Map<String, Object>) resume);
        detail.remove("message");
        detail.remove("code");
        String prefix = defaultDir == null ? target
            : "--dir " + Budget.quote(defaultDir) + (target == null ? "" : " " + target);
        return Budget.stillWaiting(
            "still waiting after " + (System.currentTimeMillis() - started) / 1000
                + "s of its "
                + Math.round(wanted)
                + "s, and this run has no time left to wait ("
                + Budget.why()
                + "). Run next to wait the rest, it picks up where this one stopped",
            Budget.commandLine(prefix, spec, next),
            detail);
    }

    private Map<String, Object> callGame(File gameDir, CommandSpec spec, Map<String, Object> args) {
        String key = gameDir.getAbsolutePath();
        boolean lost = false;
        for (int attempt = 0;; attempt++) {
            Connection connection = connections.get(key);
            if (connection == null) {
                ControlFile control = readControl(gameDir);
                if (control == null && lost && !spec.offline && IdleClosed.describe(gameDir) == null) {
                    // Not "not running": it was, and went away while this command ran
                    return Launcher.failure(
                        "game_exited",
                        "the game closed while " + spec.name
                            + " ran. If nobody stopped it, it crashed: logs --problems says why");
                }
                if (control == null) return offlineOrFail(spec, args, gameDir, "no control file in " + gameDir);
                try {
                    connection = new Connection(control);
                } catch (ConnectException e) {
                    if (!spec.offline && Owners.listening(control)) {
                        // It may have come up just now, so one fresh try
                        if (attempt == 0) continue;
                        return takesNoMore(gameDir);
                    }
                    return offlineOrFail(spec, args, gameDir, "the game is not listening on port " + control.port);
                } catch (IOException e) {
                    if (spec.offline || !Owners.listening(control)) {
                        return offlineOrFail(spec, args, gameDir, String.valueOf(e));
                    }
                    return takesNoMore(gameDir);
                }
                connections.put(key, connection);
            }
            try {
                Map<String, Object> reply = connection.call(spec.name, args, timeoutMs);
                if (connection.stuck()) drop(gameDir);
                return reply;
            } catch (SocketTimeoutException e) {
                // It may still be running the command, so sending it again would be wrong
                drop(gameDir);
                if (spec.offline) return offlineOrFail(spec, args, gameDir, "the game did not answer in time");
                // Not "not running": it took the connection and then said nothing, which a live game always does
                // within a second or two even while busy, as Marionette answers stalled for a hung game thread
                return Launcher.failure(
                    "not_answering",
                    "the game took the connection but never answered " + spec.name
                        + ". Its whole process is paused (a debugger, kill -STOP, a sleeping machine) or hung"
                        + " below Marionette. marionette stop kills it when it won't quit");
            } catch (IOException e) {
                // A connection to a game that has since been relaunched, one fresh try
                drop(gameDir);
                lost = true;
                if (attempt == 0) continue;
                // A Mac can take a connection a hung game's full queue has no room for and break it a moment later,
                // which looked like the game had gone
                if (!spec.offline && Owners.listening(readControl(gameDir))) return takesNoMore(gameDir);
                return offlineOrFail(spec, args, gameDir, String.valueOf(e));
            }
        }
    }

    private static Map<String, Object> takesNoMore(File gameDir) {
        return Launcher.failure(
            "not_answering",
            "the game in " + gameDir
                + " takes no more connections, so its whole process is paused or hung. marionette stop kills it");
    }

    public static ControlFile readControl(File gameDir) {
        File file = ControlFile.location(gameDir);
        if (!file.isFile()) return null;
        try {
            return ControlFile.read(file);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static Map<String, Object> offlineOrFail(CommandSpec spec, Map<String, Object> args, File gameDir,
        String why) {
        if (!spec.offline) {
            String idle = IdleClosed.describe(gameDir);
            return Launcher
                .failure("not_running", idle == null ? why : "no game is running in " + gameDir + ", " + idle);
        }
        try {
            Map<String, Object> result = LogReader.read(gameDir, args);
            result.put("offline", Boolean.TRUE);
            result.put("offlineReason", why);
            return Launcher.success(result);
        } catch (IOException e) {
            return Launcher.failure("not_running", why + ", and " + e.getMessage());
        }
    }

    private void drop(File gameDir) {
        Connection connection = connections.remove(gameDir.getAbsolutePath());
        if (connection == null) return;
        try {
            connection.close();
        } catch (IOException ignored) {
            // going away anyway
        }
    }

    @Override
    public void close() {
        for (Connection connection : connections.values()) {
            try {
                connection.close();
            } catch (IOException ignored) {
                // going away anyway
            }
        }
        connections.clear();
    }
}
