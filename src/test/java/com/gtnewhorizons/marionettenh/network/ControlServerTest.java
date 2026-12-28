package com.gtnewhorizons.marionettenh.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gtnewhorizons.marionettenh.cli.Connection;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Handler;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Phase;
import com.gtnewhorizons.marionettenh.session.ControlFile;
import com.gtnewhorizons.marionettenh.session.IdleTimer;
import com.gtnewhorizons.marionettenh.util.Json;

class ControlServerTest {

    @TempDir
    Path temp;

    private ControlServer server;
    private ControlFile control;
    private volatile boolean pumping = true;
    private final java.util.concurrent.CountDownLatch waitCancelled = new java.util.concurrent.CountDownLatch(1);
    private final java.util.concurrent.CountDownLatch loopStopped = new java.util.concurrent.CountDownLatch(1);
    private volatile Thread commandThread;
    private Thread pump;
    private final IdleTimer idle = new IdleTimer(-1);

    @BeforeEach
    void start() throws Exception {
        Map<String, Handler> handlers = new HashMap<>();
        handlers.put("state", args -> {
            commandThread = Thread.currentThread();
            return Collections.singletonMap("hello", "world");
        });
        handlers.put("chat", args -> { throw new CommandException("no_player", "not in a world"); });
        handlers.put("wait-for", args -> {
            long started = System.currentTimeMillis();
            return new Dispatcher.Deferred() {

                @Override
                public Object poll(Phase phase) {
                    // With ticks 5 it answers after 600ms, past one hang-up check, otherwise never
                    if (!Long.valueOf(5)
                        .equals(args.get("ticks")) || System.currentTimeMillis() - started < 600) return null;
                    return Collections.singletonMap("matched", true);
                }

                @Override
                public void cancel() {
                    waitCancelled.countDown();
                }
            };
        });
        handlers.put("mods", args -> {
            long giveUp = System.currentTimeMillis() + 10_000;
            while (!Dispatcher.callerGone()) {
                if (System.currentTimeMillis() > giveUp) throw new AssertionError("never told");
                Thread.sleep(5);
            }
            loopStopped.countDown();
            return null;
        });
        handlers.put("events", args -> Collections.singletonMap("events", Collections.emptyList()));
        handlers.put("world", args -> {
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("trouble", Collections.singletonMap("kind", "died"));
            throw new CommandException("trouble", "stopped waiting", detail);
        });
        Dispatcher dispatcher = new Dispatcher(handlers);
        File gameDir = temp.toFile();
        server = new ControlServer(dispatcher, () -> Collections.singletonMap("mod", "test"), gameDir);
        server.setIdleTimer(idle);
        server.start(0);
        control = ControlFile.read(ControlFile.location(gameDir));
        pump = new Thread(() -> {
            while (pumping) {
                dispatcher.pump(Phase.RENDER_START);
                try {
                    Thread.sleep(1);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }, "fake-client-thread");
        pump.start();
    }

    @AfterEach
    void stop() throws Exception {
        pumping = false;
        pump.join();
        server.stop();
    }

    @Test
    void whatACallerHeldIsLetGoWhenItsConnectionEnds() throws Exception {
        java.util.concurrent.CountDownLatch released = new java.util.concurrent.CountDownLatch(1);
        server.setUnlisted("hold-it", args -> {
            ControlServer.whenCallerHangsUp(released::countDown);
            return Collections.emptyMap();
        });
        try (Connection other = new Connection(control); Connection holder = new Connection(control)) {
            assertEquals(
                true,
                holder.call("hold-it", new HashMap<>(), 5_000)
                    .get("ok"));
            other.close();
            assertFalse(released.await(300, java.util.concurrent.TimeUnit.MILLISECONDS));
        }
        assertTrue(released.await(5, java.util.concurrent.TimeUnit.SECONDS));
    }

    @Test
    void quittingLeavesASecondGamesControlFileAlone() throws Exception {
        File gameDir = control.gameDir;
        // A second game started in the same folder writes its own file over ours
        ControlServer second = new ControlServer(
            new Dispatcher(new HashMap<>()),
            () -> Collections.singletonMap("mod", "second"),
            gameDir);
        second.start(0);
        try {
            ControlFile theirs = ControlFile.read(ControlFile.location(gameDir));
            server.stop();
            assertTrue(
                ControlFile.location(gameDir)
                    .isFile(),
                "the first game quitting deleted the second's control file");
            assertEquals(theirs.token, ControlFile.read(ControlFile.location(gameDir)).token);
        } finally {
            second.stop();
        }
        assertFalse(
            ControlFile.location(gameDir)
                .isFile());
    }

    /** Only commands that drive the game keep it open. A forgotten monitor polls for as long as nobody stops it. */
    @Test
    void aWatcherDoesNotCountAsUsingTheGame() throws Exception {
        try (Client client = new Client()) {
            client.call("hello", Collections.emptyMap(), control.token);
            client
                .send("{\"id\":1,\"cmd\":\"events\",\"args\":{},\"alerts\":false,\"token\":\"" + control.token + "\"}");
            assertTrue(
                client.in.readLine()
                    .contains("true"));
            assertEquals(-1, idle.closesInMs(), "nothing has driven this game yet, so the timer isn't running");
            client.call("state", Collections.emptyMap(), control.token);
            assertEquals(IdleTimer.LIMIT_MS, idle.closesInMs());
        }
    }

    private final class Client implements AutoCloseable {

        final Socket socket;
        final OutputStream out;
        final BufferedReader in;

        Client() throws IOException {
            socket = new Socket(InetAddress.getLoopbackAddress(), control.port);
            socket.setSoTimeout(15000);
            out = socket.getOutputStream();
            in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        }

        void send(String line) throws IOException {
            out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> call(String cmd, Map<String, Object> args, String token) throws IOException {
            Map<String, Object> request = new LinkedHashMap<>();
            request.put("id", 7L);
            request.put("token", token);
            request.put("cmd", cmd);
            request.put("args", args);
            send(Json.write(request));
            return (Map<String, Object>) Json.parse(in.readLine());
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }

    @Test
    void aCallerThatHangsUpStopsWhatItAskedFor() throws Exception {
        Map<String, Object> wait = new LinkedHashMap<>();
        wait.put("ticks", 100000L);
        wait.put("timeout", 60L);
        // Released within a hang-up check or two, not when the 60s run out
        hangUpDuring("wait-for", wait);
        assertTrue(waitCancelled.await(5, java.util.concurrent.TimeUnit.SECONDS), "the wait was cancelled");
        hangUpDuring("mods", new LinkedHashMap<>());
        assertTrue(loopStopped.await(5, java.util.concurrent.TimeUnit.SECONDS), "the handler's loop could tell");
    }

    private void hangUpDuring(String command, Map<String, Object> args) throws Exception {
        Client client = new Client();
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("id", 1L);
        request.put("token", control.token);
        request.put("cmd", command);
        request.put("args", args);
        client.send(Json.write(request));
        Thread.sleep(100);
        client.close();
    }

    @Test
    void aRequestSentDuringAWaitIsStillAnswered() throws Exception {
        try (Client client = new Client()) {
            Map<String, Object> wait = new LinkedHashMap<>();
            wait.put("id", 1L);
            wait.put("token", control.token);
            wait.put("cmd", "wait-for");
            wait.put("args", Collections.singletonMap("ticks", 5L));
            Map<String, Object> state = new LinkedHashMap<>(wait);
            state.put("id", 2L);
            state.put("cmd", "state");
            state.put("args", new LinkedHashMap<>());
            // Both at once, so the hang-up check finds the second waiting while the first runs
            client.send(Json.write(wait) + "\n" + Json.write(state));
            Map<?, ?> first = (Map<?, ?>) Json.parse(client.in.readLine());
            Map<?, ?> second = (Map<?, ?>) Json.parse(client.in.readLine());
            assertEquals(1L, first.get("id"), String.valueOf(first));
            assertEquals(Boolean.TRUE, first.get("ok"), String.valueOf(first));
            assertEquals(2L, second.get("id"), String.valueOf(second));
            assertEquals(Boolean.TRUE, second.get("ok"), String.valueOf(second));
        }
    }

    @Test
    void alertsRideOnTheNextReplyOnce() throws Exception {
        java.util.concurrent.atomic.AtomicInteger handedOut = new java.util.concurrent.atomic.AtomicInteger();
        server.setAlerts(
            () -> handedOut.getAndIncrement() == 0
                ? Collections.<Object>singletonList(Collections.singletonMap("kind", "died"))
                : Collections.emptyList());
        try (Client client = new Client()) {
            // events is what monitor polls, it must leave them for whoever drives the game
            Map<String, Object> events = client.call("events", new LinkedHashMap<>(), control.token);
            assertNull(events.get("alerts"));
            Map<String, Object> first = client.call("state", new LinkedHashMap<>(), control.token);
            assertEquals(Collections.singletonList(Collections.singletonMap("kind", "died")), first.get("alerts"));
            Map<String, Object> second = client.call("state", new LinkedHashMap<>(), control.token);
            assertNull(second.get("alerts"));
        }
    }

    @Test
    void aWatcherCanLeaveAlertsForTheDriver() throws Exception {
        java.util.concurrent.atomic.AtomicInteger handedOut = new java.util.concurrent.atomic.AtomicInteger();
        server.setAlerts(
            () -> handedOut.getAndIncrement() == 0
                ? Collections.<Object>singletonList(Collections.singletonMap("kind", "died"))
                : Collections.emptyList());
        try (Client watcher = new Client(); Client driver = new Client()) {
            Map<String, Object> request = new LinkedHashMap<>();
            request.put("id", 7L);
            request.put("token", control.token);
            request.put("cmd", "state");
            request.put("args", new LinkedHashMap<>());
            request.put("alerts", false);
            watcher.send(Json.write(request));
            Map<?, ?> watched = (Map<?, ?>) Json.parse(watcher.in.readLine());
            assertEquals(Boolean.TRUE, watched.get("ok"));
            assertNull(watched.get("alerts"));
            Map<String, Object> driven = driver.call("state", new LinkedHashMap<>(), control.token);
            assertEquals(Collections.singletonList(Collections.singletonMap("kind", "died")), driven.get("alerts"));
        }
    }

    @Test
    void errorDetailGoesInTheErrorObject() throws Exception {
        try (Client client = new Client()) {
            Map<String, Object> reply = client.call("world", new LinkedHashMap<>(), control.token);
            assertEquals("trouble", code(reply));
            assertEquals("died", ((Map<?, ?>) ((Map<?, ?>) reply.get("error")).get("trouble")).get("kind"));
        }
    }

    private static String code(Map<String, Object> reply) {
        return (String) ((Map<?, ?>) reply.get("error")).get("code");
    }

    @Test
    void socketIsLoopbackOnly() {
        assertTrue(
            server.boundAddress()
                .isLoopbackAddress(),
            "bound to " + server.boundAddress());
    }

    @Test
    void goodTokenRunsOnThePumpingThread() throws Exception {
        try (Client client = new Client()) {
            Map<String, Object> reply = client.call("state", new LinkedHashMap<>(), control.token);
            assertEquals(Boolean.TRUE, reply.get("ok"));
            assertEquals(7L, reply.get("id"));
            assertEquals("world", ((Map<?, ?>) reply.get("result")).get("hello"));
            assertEquals("fake-client-thread", commandThread.getName());
        }
    }

    @Test
    void oneConnectionServesManyCommands() throws Exception {
        try (Client client = new Client()) {
            for (int i = 0; i < 20; i++) {
                assertEquals(
                    Boolean.TRUE,
                    client.call("state", new LinkedHashMap<>(), control.token)
                        .get("ok"));
            }
        }
    }

    @Test
    void wrongTokenIsRefusedAndHungUpOn() throws Exception {
        try (Client client = new Client()) {
            Map<String, Object> reply = client.call("state", new LinkedHashMap<>(), "wrong");
            assertEquals("unauthorized", code(reply));
            assertNull(client.in.readLine(), "the server should close the connection");
        }
    }

    @Test
    void missingTokenIsRefused() throws Exception {
        try (Client client = new Client()) {
            client.send("{\"cmd\":\"state\"}");
            assertEquals("unauthorized", code(reply(client)));
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> reply(Client client) throws IOException {
        return (Map<String, Object>) Json.parse(client.in.readLine());
    }

    @Test
    void httpGetsNothingAndIsHungUpOn() throws Exception {
        try (Client client = new Client()) {
            client.send("GET / HTTP/1.1");
            assertEquals("bad_request", code(reply(client)));
            assertNull(client.in.readLine());
        }
    }

    @Test
    void oversizedLineDropsTheConnection() throws Exception {
        try (Client client = new Client()) {
            char[] huge = new char[(1 << 20) + 16];
            Arrays.fill(huge, 'x');
            try {
                client.send(new String(huge));
                assertNull(client.in.readLine());
            } catch (IOException expected) {
                // the server may reset the connection while we are still writing
            }
        }
    }

    @Test
    void unknownCommandAndBadArgsAreReportedNotFatal() throws Exception {
        try (Client client = new Client()) {
            assertEquals("unknown_command", code(client.call("nope", new LinkedHashMap<>(), control.token)));
            Map<String, Object> bad = new LinkedHashMap<>();
            bad.put("limit", "many");
            assertEquals("bad_args", code(client.call("events", bad, control.token)));
            assertEquals(
                Boolean.TRUE,
                client.call("state", new LinkedHashMap<>(), control.token)
                    .get("ok"));
        }
    }

    @Test
    void handlerErrorsCarryTheirCode() throws Exception {
        try (Client client = new Client()) {
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("text", "hi");
            assertEquals("no_player", code(client.call("chat", args, control.token)));
        }
    }

    @Test
    void helloIsAnsweredOffTheClientThread() throws Exception {
        pumping = false;
        pump.join();
        try (Client client = new Client()) {
            assertEquals(
                Boolean.TRUE,
                client.call("hello", new LinkedHashMap<>(), control.token)
                    .get("ok"));
        }
    }

    @Test
    void deferredThatNeverFinishesTimesOut() throws Exception {
        try (Client client = new Client()) {
            Map<String, Object> request = new LinkedHashMap<>();
            request.put("token", control.token);
            request.put("cmd", "wait-for");
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("ticks", 1L);
            args.put("timeout", 0.05d);
            request.put("args", args);
            request.put("timeoutMs", 50L);
            client.send(Json.write(request));
            assertEquals("timeout", code(reply(client)));
        }
    }
}
