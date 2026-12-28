package com.gtnewhorizons.marionettenh.network;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.regex.PatternSyntaxException;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.gtnewhorizons.marionettenh.command.ArgSpec.ArgException;
import com.gtnewhorizons.marionettenh.command.CommandSpec;
import com.gtnewhorizons.marionettenh.command.CommandTable;
import com.gtnewhorizons.marionettenh.session.ControlFile;
import com.gtnewhorizons.marionettenh.session.IdleTimer;
import com.gtnewhorizons.marionettenh.util.Json;
import com.gtnewhorizons.marionettenh.util.ThreadDump;

/**
 * The control socket. Binds to loopback only and wants the token on every request. One JSON request per line in, one
 * JSON reply per line out, and a connection stays open for as long as the client likes.
 */
public final class ControlServer {

    private static final Logger LOG = LogManager.getLogger("marionettenh");
    private static final int MAX_LINE_BYTES = 1 << 20;
    private static final int MAX_CONNECTIONS = 16;
    private static final long DEFAULT_TIMEOUT_MS = 30_000;
    /** A command with its own timeout argument gets this long on top to report the timeout itself. */
    private static final long TIMEOUT_GRACE_MS = 5_000;

    private final Dispatcher dispatcher;
    private final Supplier<Map<String, Object>> hello;
    private final File gameDir;
    private final byte[] token;
    private final String tokenText;
    private final AtomicInteger connections = new AtomicInteger();
    private ServerSocket socket;
    /** Trouble no reply has carried yet, handed out once. Only a client has it. */
    private volatile Supplier<List<Object>> alerts;

    /** The trouble screen open right now (death, crash, disconnect), null when none. Only a client has it. */
    private volatile Supplier<Object> openTrouble;

    /** Before start. */
    public void setAlerts(Supplier<List<Object>> alerts) {
        this.alerts = alerts;
    }

    /** Told about every command that drives the game, so it knows someone still uses it. Null in tests. */
    private volatile IdleTimer idle;

    /** Before start. */
    public void setIdleTimer(IdleTimer idle) {
        this.idle = idle;
    }

    /** Commands answered on the socket thread because one of the game's may be stuck. */
    private final Map<String, Dispatcher.Handler> offThread = new HashMap<>();
    /** Why the game may not be answering, or null. */
    private volatile Supplier<String> stuck;

    /** Before start. */
    public void setOffThread(String command, Dispatcher.Handler handler) {
        offThread.put(command, handler);
    }

    /** Each connection has a thread of its own. */
    private static final ThreadLocal<List<Runnable>> onHangUp = ThreadLocal.withInitial(ArrayList::new);

    /** Commands for the CLI's own use, answered on the socket thread and in no list or help. */
    private final Map<String, Dispatcher.Handler> unlisted = new HashMap<>();

    /** Before start. */
    public void setUnlisted(String command, Dispatcher.Handler handler) {
        unlisted.put(command, handler);
    }

    /** Before start. */
    public void setStuck(Supplier<String> stuck) {
        this.stuck = stuck;
    }

    /** Before start. */
    public void setOpenTrouble(Supplier<Object> openTrouble) {
        this.openTrouble = openTrouble;
    }

    public ControlServer(Dispatcher dispatcher, Supplier<Map<String, Object>> hello, File gameDir) {
        this.dispatcher = dispatcher;
        this.hello = hello;
        this.gameDir = gameDir;
        byte[] random = new byte[32];
        new SecureRandom().nextBytes(random);
        StringBuilder hex = new StringBuilder();
        for (byte b : random) {
            hex.append(String.format("%02x", b));
        }
        tokenText = hex.toString();
        token = tokenText.getBytes(StandardCharsets.UTF_8);
    }

    public int port() {
        return socket == null ? -1 : socket.getLocalPort();
    }

    public InetAddress boundAddress() {
        return socket.getInetAddress();
    }

    public void start(int requestedPort) throws IOException {
        socket = new ServerSocket(requestedPort, 8, InetAddress.getLoopbackAddress());
        new ControlFile(socket.getLocalPort(), tokenText, gameDir).write();
        Thread acceptor = new Thread(this::acceptLoop, "Marionette-accept");
        acceptor.setDaemon(true);
        acceptor.start();
        Runtime.getRuntime()
            .addShutdownHook(new Thread(this::stop, "Marionette-shutdown"));
        LOG.warn(
            "MarionetteNH control socket listening on {}:{}. This mod is for development only.",
            socket.getInetAddress()
                .getHostAddress(),
            socket.getLocalPort());
    }

    public void stop() {
        try {
            if (socket != null) socket.close();
        } catch (IOException ignored) {
            // shutting down anyway
        }
        // Only our own: a second game in the same folder has written its file over ours, and deleting that left the
        // game still running unreachable (not_running) once this one quit
        File file = ControlFile.location(gameDir);
        try {
            if (file.isFile() && !tokenText.equals(ControlFile.read(file).token)) return;
        } catch (IOException | RuntimeException e) {
            // unreadable, so not a file a game could use either way
        }
        file.delete();
    }

    private void acceptLoop() {
        while (!socket.isClosed()) {
            try {
                Socket client = socket.accept();
                if (connections.incrementAndGet() > MAX_CONNECTIONS) {
                    connections.decrementAndGet();
                    client.close();
                    continue;
                }
                Thread thread = new Thread(() -> serve(client), "Marionette-conn");
                thread.setDaemon(true);
                thread.start();
            } catch (IOException e) {
                if (!socket.isClosed()) LOG.warn("Marionette accept failed", e);
            }
        }
    }

    private void serve(Socket client) {
        try (Socket s = client;
            BufferedInputStream in = new BufferedInputStream(s.getInputStream());
            OutputStream out = s.getOutputStream()) {
            s.setTcpNoDelay(true);
            String line;
            while ((line = readLine(in)) != null) {
                if (line.isEmpty()) continue;
                Reply reply = handle(line, () -> hungUp(s, in));
                out.write((Json.write(reply.body) + "\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
                if (reply.close) return;
            }
        } catch (IOException e) {
            // a client going away mid-reply is normal
        } finally {
            connections.decrementAndGet();
            List<Runnable> actions = onHangUp.get();
            onHangUp.remove();
            for (Runnable action : actions) action.run();
        }
    }

    /**
     * Runs something once the caller's connection ends, however it ends, so a killed CLI leaves nothing held. For
     * handlers on the socket thread.
     */
    public static void whenCallerHangsUp(Runnable action) {
        onHangUp.get()
            .add(action);
    }

    /** Reads one line without trusting its length. Anything over the limit drops the connection. */
    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') {
                return new String(buffer.toByteArray(), StandardCharsets.UTF_8).trim();
            }
            if (buffer.size() >= MAX_LINE_BYTES) throw new IOException("request line too long");
            buffer.write(c);
        }
        return null;
    }

    private static final class Reply {

        final Map<String, Object> body;
        final boolean close;

        Reply(Map<String, Object> body, boolean close) {
            this.body = body;
            this.close = close;
        }
    }

    private boolean tokenMatches(Object given) {
        return given instanceof String
            && MessageDigest.isEqual(token, ((String) given).getBytes(StandardCharsets.UTF_8));
    }

    @SuppressWarnings("unchecked")
    Reply handle(String line) {
        return handle(line, () -> false);
    }

    /**
     * Whether the caller has closed its end, found by peeking at the next byte without taking it. A command it
     * pipelined
     * meanwhile is put back, a read that times out means it is still there.
     */
    private static boolean hungUp(Socket socket, BufferedInputStream in) {
        try {
            if (in.available() > 0) return false;
            int old = socket.getSoTimeout();
            socket.setSoTimeout(1);
            try {
                in.mark(1);
                if (in.read() == -1) return true;
                in.reset();
                return false;
            } catch (java.net.SocketTimeoutException e) {
                return false;
            } finally {
                socket.setSoTimeout(old);
            }
        } catch (IOException e) {
            return true;
        }
    }

    Reply handle(String line, java.util.function.BooleanSupplier hungUp) {
        Object id = null;
        Map<String, Object> request;
        try {
            Object parsed = Json.parse(line);
            if (!(parsed instanceof Map)) return new Reply(error(null, "bad_request", "expected a JSON object"), true);
            request = (Map<String, Object>) parsed;
        } catch (Json.ParseException e) {
            // Something that isn't our protocol, a browser or port scanner for example. Say nothing useful and hang up.
            return new Reply(error(null, "bad_request", "not JSON"), true);
        }
        id = request.get("id");
        if (!tokenMatches(request.get("token"))) {
            return new Reply(error(id, "unauthorized", "bad or missing token"), true);
        }
        Object cmd = request.get("cmd");
        if (unlisted.containsKey(cmd)) {
            Object given = request.get("args");
            Map<String, Object> unchecked = given instanceof Map ? (Map<String, Object>) given : new LinkedHashMap<>();
            return new Reply(offThread(id, unlisted.get(cmd), unchecked), false);
        }
        CommandSpec spec = cmd instanceof String ? CommandTable.get((String) cmd) : null;
        if (spec == null) {
            return new Reply(error(id, "unknown_command", "unknown command: " + cmd), false);
        }
        Object rawArgs = request.get("args");
        Map<String, Object> args;
        try {
            if (rawArgs != null && !(rawArgs instanceof Map)) throw new ArgException("args must be an object");
            args = spec.validate(rawArgs == null ? new LinkedHashMap<String, Object>() : (Map<String, Object>) rawArgs);
        } catch (ArgException e) {
            return new Reply(error(id, "bad_args", e.getMessage()), false);
        }
        if (spec.cliOnly) {
            return new Reply(error(id, "cli_only", spec.name + " is answered by the CLI, not the game"), false);
        }
        if (spec.socketThread) {
            if ("threads".equals(spec.name)) return new Reply(threads(id, args), false);
            Dispatcher.Handler handler = offThread.get(spec.name);
            if (handler != null) return new Reply(offThread(id, handler, args), false);
            return new Reply(ok(id, hello.get()), false);
        }
        // "alerts":false leaves them for whoever drives the game, for a watcher such as monitor
        boolean watcher = Boolean.FALSE.equals(request.get("alerts"));
        // A monitor left running for a session that has moved on would otherwise hold its game open for good
        IdleTimer timer = watcher ? null : idle;
        if (timer != null) timer.commandStarted();
        try {
            Map<String, Object> reply = runOnClientThread(id, spec, args, request.get("timeoutMs"), hungUp);
            return new Reply(watcher ? reply : withAlerts(spec, reply), false);
        } finally {
            if (timer != null) timer.commandEnded();
        }
    }

    /**
     * Trouble since the last reply rides along on this one, so nobody carries on blind after a death or crash screen.
     * Not on events, which monitor polls all the time and which lists the same trouble anyway.
     */
    private Map<String, Object> withAlerts(CommandSpec spec, Map<String, Object> reply) {
        Supplier<List<Object>> source = alerts;
        if (source == null || "events".equals(spec.name)) return reply;
        List<Object> unseen = source.get();
        if (!unseen.isEmpty()) reply.put("alerts", unseen);
        // An alert goes out once, when the screen opens. This goes on every reply while it stays open, so a command
        // that started after a death (and so wasn't stopped by it) still says the player is lying dead.
        Supplier<Object> open = openTrouble;
        Object trouble = open == null ? null : open.get();
        if (trouble != null) reply.put("trouble", trouble);
        return reply;
    }

    private static Map<String, Object> threads(Object id, Map<String, Object> args) {
        try {
            return ok(id, ThreadDump.dump((String) args.get("filter"), ((Number) args.get("frames")).intValue()));
        } catch (PatternSyntaxException e) {
            return error(id, "bad_args", "bad filter regex: " + e.getDescription());
        }
    }

    private Map<String, Object> offThread(Object id, Dispatcher.Handler handler, Map<String, Object> args) {
        IdleTimer timer = idle;
        if (timer != null) timer.commandStarted();
        try {
            return ok(id, handler.run(args));
        } catch (Throwable t) {
            return failure(id, Dispatcher.plain(t));
        } finally {
            if (timer != null) timer.commandEnded();
        }
    }

    /** How often a waiting request looks to see whether its caller is still there. */
    private static final long HANGUP_CHECK_MS = 250;

    private Map<String, Object> runOnClientThread(Object id, CommandSpec spec, Map<String, Object> args,
        Object requestedTimeout, java.util.function.BooleanSupplier hungUp) {
        long timeout = requestedTimeout instanceof Number ? ((Number) requestedTimeout).longValue()
            : DEFAULT_TIMEOUT_MS;
        long own = CommandTable.ownWaitMs(args);
        if (own > 0) timeout = Math.max(timeout, own + TIMEOUT_GRACE_MS);
        CompletableFuture<Object> future = dispatcher.submit(spec, args);
        long deadline = System.currentTimeMillis() + timeout;
        try {
            while (true) {
                long left = deadline - System.currentTimeMillis();
                if (left <= 0) throw new TimeoutException();
                try {
                    return ok(id, future.get(Math.min(left, HANGUP_CHECK_MS), TimeUnit.MILLISECONDS));
                } catch (TimeoutException e) {
                    if (System.currentTimeMillis() < deadline && hungUp.getAsBoolean()) {
                        // A killed CLI must not leave keys held or the mouse pinned for the rest of the wait: a
                        // cancelled job is cancelled on the next frame, which releases what it holds.
                        future.cancel(true);
                        return error(id, "cancelled", "the caller hung up");
                    }
                }
            }
        } catch (TimeoutException e) {
            future.cancel(true);
            long stale = System.currentTimeMillis() - dispatcher.lastPumpMs();
            Supplier<String> source = stuck;
            String why = source == null ? null : source.get();
            return error(
                id,
                "timeout",
                "no answer after " + timeout
                    + "ms. The client thread last ran "
                    + stale
                    + "ms ago."
                    + (why == null ? "" : " " + why));
        } catch (ExecutionException e) {
            return failure(id, e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread()
                .interrupt();
            return error(id, "internal", "interrupted");
        }
    }

    private static Map<String, Object> failure(Object id, Throwable t) {
        if (t instanceof CommandException) {
            Map<String, Object> out = error(id, ((CommandException) t).code, t.getMessage());
            Map<String, Object> detail = ((CommandException) t).detail;
            if (detail != null) {
                Map<String, Object> error = (Map<String, Object>) out.get("error");
                for (Map.Entry<String, Object> entry : detail.entrySet()) {
                    error.putIfAbsent(entry.getKey(), entry.getValue());
                }
            }
            return out;
        }
        Map<String, Object> out = error(id, "internal", String.valueOf(t));
        List<StackTraceElement> frames = Arrays.asList(t.getStackTrace());
        ((Map<String, Object>) out.get("error")).put(
            "stack",
            Arrays.toString(
                frames.subList(0, Math.min(8, frames.size()))
                    .toArray()));
        return out;
    }

    private static Map<String, Object> ok(Object id, Object result) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("ok", Boolean.TRUE);
        out.put("result", result);
        return out;
    }

    private static Map<String, Object> error(Object id, String code, String message) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("code", code);
        detail.put("message", message);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("ok", Boolean.FALSE);
        out.put("error", detail);
        return out;
    }
}
