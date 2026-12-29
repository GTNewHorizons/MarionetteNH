package com.gtnewhorizons.marionettenh.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.gtnewhorizons.marionettenh.session.ControlFile;
import com.gtnewhorizons.marionettenh.util.Json;

class StallTest {

    private long limit;

    private long probeEvery;

    @BeforeEach
    void fast() {
        limit = Connection.stallLimitMs;
        probeEvery = Connection.probeEveryMs;
        Connection.stallLimitMs = 1_000;
        Connection.probeEveryMs = 150;
    }

    @AfterEach
    void restore() {
        Connection.stallLimitMs = limit;
        Connection.probeEveryMs = probeEvery;
    }

    private static Map<String, Object> hello(long lastFrameMsAgo, String... stack) {
        Map<String, Object> hello = new LinkedHashMap<>();
        hello.put("clientThreadRunning", true);
        hello.put("lastFrameMsAgo", lastFrameMsAgo);
        if (stack.length > 0) hello.put("clientThreadStack", Arrays.asList(stack));
        return hello;
    }

    @Test
    void aServerCanHangInAClientThatDraws() {
        Map<String, Object> hello = hello(5);
        hello.put("lastTickMsAgo", 90_000L);
        hello.put("serverThreadStack", Arrays.asList("appeng.me.Grid.loop(Grid.java:1)"));
        Map<String, Object> stalled = Stall.check(hello, 0, 60_000);
        assertNotNull(stalled);
        assertEquals(90_000L, stalled.get("lastTickMsAgo"));
        hello.put("lastTickMsAgo", 30L);
        assertNull(Stall.check(hello, 0, 60_000));
        hello.put("lastTickMsAgo", 90_000L);
        hello.put(
            "serverThreadStack",
            Arrays.asList("com.gtnewhorizons.marionettenh.network.Dispatcher.pump(Dispatcher.java:1)"));
        assertNull(Stall.check(hello, 0, 60_000));
    }

    /**
     * A fake game on a socket: the first connection is the call, which gets answered as the script says, and every
     * other connection is a probe, answered with hello or threads.
     */
    private static final class FakeGame implements AutoCloseable {

        final ServerSocket server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        volatile long lastFrameMsAgo = 10;
        /** How many probes see an old frame before the game draws the next one. */
        volatile int staleProbes;
        final List<String> probes = new ArrayList<>();
        final Thread thread;

        FakeGame(CallScript script) throws Exception {
            thread = new Thread(() -> {
                boolean first = true;
                while (!server.isClosed()) {
                    try {
                        Socket socket = server.accept();
                        if (first) {
                            first = false;
                            Thread call = new Thread(() -> {
                                try {
                                    script.run(socket);
                                } catch (Exception ignored) {}
                            });
                            call.setDaemon(true);
                            call.start();
                        } else {
                            answerProbe(socket);
                        }
                    } catch (Exception ignored) {}
                }
            });
            thread.setDaemon(true);
            thread.start();
        }

        @SuppressWarnings("unchecked")
        private void answerProbe(Socket socket) throws Exception {
            try (Socket s = socket) {
                Map<String, Object> request = (Map<String, Object>) Json.parse(
                    new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8)).readLine());
                String cmd = (String) request.get("cmd");
                synchronized (probes) {
                    probes.add(cmd);
                }
                Map<String, Object> result = new LinkedHashMap<>();
                if ("hello".equals(cmd)) {
                    result.putAll(hello(staleProbes > 0 ? 5_000 : lastFrameMsAgo));
                    if (staleProbes > 0) staleProbes--;
                } else {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("name", "Client thread");
                    row.put("state", "BLOCKED");
                    row.put("stack", Arrays.asList("com.example.Deadlock.wait(Deadlock.java:1)"));
                    result.put("threads", Arrays.asList(row));
                }
                Map<String, Object> reply = new LinkedHashMap<>();
                reply.put("id", request.get("id"));
                reply.put("ok", true);
                reply.put("result", result);
                write(s.getOutputStream(), Json.write(reply) + "\n");
            }
        }

        ControlFile control() {
            return new ControlFile(server.getLocalPort(), "token", new File("."));
        }

        @Override
        public void close() throws Exception {
            server.close();
        }
    }

    private interface CallScript {

        void run(Socket socket) throws Exception;
    }

    private static void write(OutputStream out, String text) throws Exception {
        out.write(text.getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private static String reply(long id, String value) {
        return "{\"id\":" + id + ",\"ok\":true,\"result\":{\"value\":\"" + value + "\"}}\n";
    }

    @Test
    void aGameRunningFramesIsFine() {
        assertNull(Stall.check(hello(20), 0, 90_000));
        assertNull(Stall.check(hello(80_000), 0, 90_000));
    }

    @Test
    void noFramesPastTheLimitIsAStall() {
        Map<String, Object> stalled = Stall.check(hello(95_000), 0, 90_000);
        assertNotNull(stalled);
        assertEquals(95_000L, stalled.get("lastFrameMsAgo"));
        assertTrue(((String) stalled.get("message")).contains("hasn't run a frame for 95s"));
    }

    @Test
    void loadingAWorldGetsTheLongerLimit() {
        String frame = "net.minecraft.client.Minecraft.func_71371_a(Minecraft.java:2165)";
        assertNull(Stall.check(hello(200_000, "java.lang.Thread.sleep(Native Method)", frame), 0, 90_000));
        assertNotNull(Stall.check(hello(Connection.SLOW_STALL_MS + 1, frame), 0, 90_000));
    }

    @Test
    void aGameStillLoadingOrOffIsNeverStalled() {
        Map<String, Object> loading = new LinkedHashMap<>();
        loading.put("clientThreadRunning", false);
        loading.put("lastFrameMsAgo", -1L);
        assertNull(Stall.check(loading, 0, 90_000));
        assertNull(Stall.check(hello(1_000_000), 0, 0));
    }

    @Test
    void aServerUsesItsTickAge() {
        Map<String, Object> server = new LinkedHashMap<>();
        server.put("lastTickMsAgo", 100_000L);
        Map<String, Object> stalled = Stall.check(server, 0, 90_000);
        assertNotNull(stalled);
        assertTrue(((String) stalled.get("message")).contains("hasn't run a tick"));
    }

    @Test
    void aGameThatDoesntAnswerAtAll() {
        assertNull(Stall.check(null, 30_000, 90_000));
        assertTrue(
            ((String) Stall.check(null, 91_000, 90_000)
                .get("message")).contains("hasn't answered at all"));
    }

    @Test
    void aHungGameStopsTheWaitWithTheStuckThreads() throws Exception {
        try (FakeGame game = new FakeGame(socket -> Thread.sleep(60_000))) {
            game.lastFrameMsAgo = 5_000;
            long started = System.currentTimeMillis();
            Map<String, Object> reply;
            try (Connection connection = new Connection(game.control())) {
                reply = connection.call("wait-for", new LinkedHashMap<>(), 30_000);
            }
            long took = System.currentTimeMillis() - started;
            assertTrue(took < 5_000, "took " + took);
            assertEquals(Boolean.FALSE, reply.get("ok"));
            Map<?, ?> error = (Map<?, ?>) reply.get("error");
            assertEquals("stalled", error.get("code"));
            assertTrue(((String) error.get("message")).contains("for wait-for"));
            List<?> threads = (List<?>) error.get("threads");
            assertEquals("BLOCKED", ((Map<?, ?>) threads.get(0)).get("state"));
        }
    }

    /** A long command has just ended and the next frame isn't drawn yet, so the last one is still old. */
    @Test
    void oneOldFrameIsNotAStall() throws Exception {
        try (FakeGame game = new FakeGame(socket -> {
            new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)).readLine();
            Thread.sleep(700);
            write(socket.getOutputStream(), reply(1, "after the busy command"));
        })) {
            game.staleProbes = 1;
            try (Connection connection = new Connection(game.control())) {
                Map<String, Object> reply = connection.call("state", new LinkedHashMap<>(), 30_000);
                assertEquals(Boolean.TRUE, reply.get("ok"), reply.toString());
            }
            assertEquals(0, game.staleProbes, "a probe did see the old frame");
        }
    }

    @Test
    void aBusyGameDoesntOutlastTheRun() throws Exception {
        try (FakeGame game = new FakeGame(socket -> Thread.sleep(60_000))) {
            game.lastFrameMsAgo = 0;
            Budget.set(5_000L, System.currentTimeMillis());
            long started = System.currentTimeMillis();
            try (Connection connection = new Connection(game.control())) {
                Map<String, Object> reply = connection.call("state", new LinkedHashMap<>(), 30_000);
                assertEquals("timeout", ((Map<?, ?>) reply.get("error")).get("code"));
                assertTrue(connection.stuck(), "the next command can't use this connection");
            } finally {
                Budget.set(null, 0);
            }
            assertTrue(System.currentTimeMillis() - started < 5_000);
        }
    }

    @Test
    void aSlowReplyFromAHealthyGameIsWaitedFor() throws Exception {
        try (FakeGame game = new FakeGame(socket -> {
            new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)).readLine();
            Thread.sleep(700);
            write(socket.getOutputStream(), reply(1, "late but fine"));
        })) {
            try (Connection connection = new Connection(game.control())) {
                Map<String, Object> reply = connection.call("wait-for", new LinkedHashMap<>(), 30_000);
                assertEquals(Boolean.TRUE, reply.get("ok"));
                assertEquals("late but fine", ((Map<?, ?>) reply.get("result")).get("value"));
            }
            synchronized (game.probes) {
                assertTrue(game.probes.contains("hello"), "it checked on the game while waiting");
            }
        }
    }

    @Test
    void aReplySplitAcrossAProbeArrivesWhole() throws Exception {
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 20_000; i++) big.append('x');
        String line = reply(1, big.toString());
        try (FakeGame game = new FakeGame(socket -> {
            new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)).readLine();
            write(socket.getOutputStream(), line.substring(0, 12_000));
            Thread.sleep(500);
            write(socket.getOutputStream(), line.substring(12_000));
        })) {
            try (Connection connection = new Connection(game.control())) {
                Map<String, Object> reply = connection.call("state", new LinkedHashMap<>(), 30_000);
                assertEquals(big.toString(), ((Map<?, ?>) reply.get("result")).get("value"));
            }
        }
    }

    @Test
    void aLateReplyToAStalledCallIsSkipped() throws Exception {
        try (FakeGame game = new FakeGame(socket -> {
            BufferedReader in = new BufferedReader(
                new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            in.readLine();
            in.readLine();
            // The game came back: the first call's reply, then the second's
            write(socket.getOutputStream(), reply(1, "first") + reply(2, "second"));
        })) {
            game.lastFrameMsAgo = 5_000;
            try (Connection connection = new Connection(game.control())) {
                assertEquals(
                    "stalled",
                    ((Map<?, ?>) connection.call("fill", new LinkedHashMap<>(), 30_000)
                        .get("error")).get("code"));
                game.lastFrameMsAgo = 10;
                Map<String, Object> second = connection.call("state", new LinkedHashMap<>(), 30_000);
                assertEquals("second", ((Map<?, ?>) second.get("result")).get("value"));
            }
        }
    }

    @Test
    void aThreadBusyWithAMarionetteCommandIsNotAStall() {
        Map<String, Object> busy = new LinkedHashMap<>();
        busy.put("clientThreadRunning", Boolean.TRUE);
        busy.put("lastFrameMsAgo", 400_000L);
        busy.put(
            "clientThreadStack",
            Arrays.asList(
                "gregtech.api.util.GTRecipe.toString(GTRecipe.java:10)",
                "com.gtnewhorizons.marionettenh.common.data.Dumps.recipes(Dumps.java:120)",
                "com.gtnewhorizons.marionettenh.network.Dispatcher.start(Dispatcher.java:146)",
                "com.gtnewhorizons.marionettenh.network.Dispatcher.pump(Dispatcher.java:101)"));
        assertEquals(null, Stall.check(busy, 0, 90_000));
        Map<String, Object> server = new LinkedHashMap<>();
        server.put("lastTickMsAgo", 400_000L);
        server.put(
            "serverThreadStack",
            Arrays.asList("com.gtnewhorizons.marionettenh.network.Dispatcher.pump(Dispatcher.java:101)"));
        assertEquals(null, Stall.check(server, 0, 90_000));
        // How Java 9 and up write a frame, with the class loader or module first
        busy.put(
            "clientThreadStack",
            Arrays.asList(
                "java.base/java.lang.Thread.sleep(Thread.java:509)",
                "Launch//com.gtnewhorizons.marionettenh.network.Dispatcher.pump(Dispatcher.java:101)"));
        assertEquals(null, Stall.check(busy, 0, 90_000));
        busy.put("clientThreadStack", Arrays.asList("java.lang.Object.wait(Native Method)"));
        assertTrue(Stall.check(busy, 0, 90_000) != null, "a thread stuck anywhere else still counts");
    }
}
