package com.gtnewhorizons.marionettenh.cli;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.gtnewhorizons.marionettenh.cli.launch.Launcher;
import com.gtnewhorizons.marionettenh.command.CommandTable;
import com.gtnewhorizons.marionettenh.session.ControlFile;
import com.gtnewhorizons.marionettenh.util.Json;

/** One attached session with a running game. */
public final class Connection implements Closeable {

    /**
     * How long the game may go without running a frame (a client) or a tick (a server) before a call stops waiting for
     * its reply, rather than sitting out the whole timeout on a game that's hung. 0 turns it off. --stall or
     * MARIONETTE_STALL_SECONDS.
     */
    static long stallLimitMs = stallFromEnvironment();

    /**
     * 60 seconds. Marionette's own long commands (dumps, profiles, hot swaps) don't count towards it, since the thread
     * is
     * busy with them rather than hung, so the limit only has to outlast a long garbage collection.
     */
    static final long DEFAULT_STALL_MS = 60_000;

    /**
     * The limit while the client is busy with something that blocks it for a long time on purpose: loading a world or
     * reloading resources. Both can take a minute in a full pack with no frame at all.
     */
    static final long SLOW_STALL_MS = 300_000;

    /** How often a call waiting for its reply checks the game is still running. */
    static long probeEveryMs = 5_000;

    /**
     * How soon a game that looks hung is checked again. Right after a long command the last frame is still old until
     * the next one is drawn, so one look isn't enough.
     */
    private static final long CONFIRM_MS = 1_000;

    private static final String[] SLOW_FRAMES = { "launchIntegratedServer", "func_71371_a", "refreshResources",
        "func_110436_a", "loadWorld", "func_71353_a" };

    private final ControlFile control;
    private final Socket socket;
    private final OutputStream out;
    private final InputStream in;
    private final String token;
    private long nextId = 1;
    private final List<Object> alerts = new ArrayList<>();
    private boolean leaveAlerts;
    private boolean stuck;

    public Connection(ControlFile control) throws IOException {
        this.control = control;
        token = control.token;
        socket = connect(control.port);
        socket.setTcpNoDelay(true);
        out = socket.getOutputStream();
        in = new BufferedInputStream(socket.getInputStream());
    }

    /** With a limit, since a hung game whose queue is full takes no more connections and refuses none either. */
    private static Socket connect(int port) throws IOException {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), CONNECT_MS);
            return socket;
        } catch (IOException e) {
            socket.close();
            throw e;
        }
    }

    private static final int CONNECT_MS = 5_000;

    /** Sends a command and blocks for the reply. The socket read timeout backs up the server's own timeout. */
    @SuppressWarnings("unchecked")
    public Map<String, Object> call(String command, Map<String, Object> args, long timeoutMs) throws IOException {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("id", nextId++);
        request.put("token", token);
        request.put("cmd", command);
        request.put("args", args);
        request.put("timeoutMs", timeoutMs);
        if (leaveAlerts) request.put("alerts", false);
        out.write((Json.write(request) + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
        long wait = Math.max(timeoutMs, CommandTable.ownWaitMs(args));
        // hello is answered by the control thread at once, so the slack a game-thread command gets past its own
        // timeout only made every is-it-up check on a frozen game cost 18s, and stop --timeout 5 take 40
        long deadline = System.currentTimeMillis() + wait + ("hello".equals(command) ? 0 : 15_000);
        // Never past the time this run has, or the reply is lost with the shell call it was for
        long room = Budget.roomMs();
        boolean cut = room < deadline - System.currentTimeMillis();
        if (cut) deadline = System.currentTimeMillis() + Math.max(1_000, room);
        Object id = request.get("id");
        while (true) {
            Map<String, Object> reply;
            try {
                reply = readReply(deadline, command);
            } catch (SocketTimeoutException e) {
                stuck = true;
                if (!cut) throw e;
                return Launcher.failure(
                    "timeout",
                    "the game was still busy when this run's time was up (" + Budget.why()
                        + "), so there's no reply to "
                        + command);
            }
            stuck = "stalled".equals(code(reply));
            // A reply to an earlier call that stopped waiting on a stall, which came once the game did
            if (reply.containsKey("id") && !id.equals(reply.get("id")) && !"stalled".equals(code(reply))) continue;
            Object carried = reply.get("alerts");
            if (carried instanceof List) alerts.addAll((List<?>) carried);
            return reply;
        }
    }

    /**
     * Waits for the next reply line, checking every few seconds that the game is still running frames. Reads bytes
     * itself so a check in the middle of a long reply loses none of it.
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> readReply(long deadline, String command) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        long noAnswerSince = 0;
        boolean suspect = false;
        while (true) {
            long left = deadline - System.currentTimeMillis();
            if (left <= 0) throw new SocketTimeoutException("no reply from the game in time");
            long wait = suspect ? Math.min(probeEveryMs, CONFIRM_MS) : probeEveryMs;
            socket.setSoTimeout((int) Math.max(1, Math.min(left, wait)));
            try {
                int b;
                while ((b = in.read()) != -1) {
                    if (b == '\n')
                        return (Map<String, Object>) Json.parse(new String(line.toByteArray(), StandardCharsets.UTF_8));
                    line.write(b);
                }
                throw new IOException("the game closed the connection");
            } catch (SocketTimeoutException e) {
                if (System.currentTimeMillis() >= deadline) throw e;
                Map<String, Object> hello = probe("hello", new LinkedHashMap<>());
                long now = System.currentTimeMillis();
                if (hello == null) {
                    if (noAnswerSince == 0) noAnswerSince = now;
                } else {
                    noAnswerSince = 0;
                }
                Map<String, Object> stalled = Stall
                    .check(hello, noAnswerSince == 0 ? 0 : now - noAnswerSince, stallLimitMs);
                if (stalled != null && suspect) return Stall.reply(stalled, command, this::probe);
                suspect = stalled != null;
            }
        }
    }

    /**
     * One command on a connection of its own, for checking on the game while this one waits. Only for commands the
     * game answers on its socket thread, which still answer when the game is hung. Null when it doesn't answer.
     */
    @SuppressWarnings("unchecked")
    Map<String, Object> probe(String command, Map<String, Object> args) {
        try (Socket probe = connect(control.port)) {
            probe.setSoTimeout(5_000);
            Map<String, Object> request = new LinkedHashMap<>();
            request.put("id", 1L);
            request.put("token", token);
            request.put("cmd", command);
            request.put("args", args);
            request.put("alerts", false);
            OutputStream o = probe.getOutputStream();
            o.write((Json.write(request) + "\n").getBytes(StandardCharsets.UTF_8));
            o.flush();
            String answer = new BufferedReader(new InputStreamReader(probe.getInputStream(), StandardCharsets.UTF_8))
                .readLine();
            if (answer == null) return null;
            Map<String, Object> reply = (Map<String, Object>) Json.parse(answer);
            return Boolean.TRUE.equals(reply.get("ok")) ? (Map<String, Object>) reply.get("result") : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /**
     * Whether the last command got no reply. The game takes one at a time from a connection, so the next would wait
     * behind it, and one on a new connection doesn't.
     */
    boolean stuck() {
        return stuck;
    }

    private static Object code(Map<String, Object> reply) {
        Object error = reply.get("error");
        return error instanceof Map ? ((Map<?, ?>) error).get("code") : null;
    }

    static boolean slowFrame(List<?> stack) {
        if (stack == null) return false;
        for (Object frame : stack) {
            for (String slow : SLOW_FRAMES) {
                if (String.valueOf(frame)
                    .contains("." + slow + "(")) return true;
            }
        }
        return false;
    }

    private static long stallFromEnvironment() {
        String value = System.getenv("MARIONETTE_STALL_SECONDS");
        try {
            return value == null || value.isEmpty() ? DEFAULT_STALL_MS : (long) (Double.parseDouble(value) * 1000);
        } catch (NumberFormatException e) {
            return DEFAULT_STALL_MS;
        }
    }

    /**
     * Asks the game to keep its alerts for the session driving it. For a connection that only watches, which would
     * otherwise take them from the replies they are meant for.
     */
    Connection leaveAlerts() {
        leaveAlerts = true;
        return this;
    }

    /**
     * Every alert the replies on this connection carried. The game hands each one out once, so a caller that keeps a
     * reply to itself passes these on.
     */
    public List<Object> alerts() {
        return alerts;
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }

    private static final String[] USUAL_DIRS = { ".", "run/client", "run/fullpack/Client", "run/fullpack/Client17" };

    /**
     * Finds the game: --dir, then MARIONETTE_DIR, then a game this session launched in or next to the usual places
     * under the current folder, then the newest game in the usual places that no other session holds.
     */
    public static File findGameDir(String explicit) {
        if (explicit != null) return new File(MsysPaths.toNative(explicit));
        String env = System.getenv("MARIONETTE_DIR");
        if (env != null && !env.isEmpty()) return new File(MsysPaths.toNative(env));
        String caller = Owners.caller();
        File own = Owners.ownedBy(caller, USUAL_DIRS);
        if (own != null) return own;
        File newest = null;
        for (String candidate : USUAL_DIRS) {
            File dir = new File(candidate);
            if (Owners.heldByOther(dir, caller)) continue;
            File control = ControlFile.location(dir);
            if (control.isFile() && (newest == null || control.lastModified() > ControlFile.location(newest)
                .lastModified())) {
                newest = dir;
            }
        }
        if (newest != null) return newest;
        for (String candidate : new String[] { "run/client", "run/fullpack/Client", "run/fullpack/Client17" }) {
            if (new File(candidate, "logs").isDirectory()) return new File(candidate);
        }
        return new File(".");
    }
}
