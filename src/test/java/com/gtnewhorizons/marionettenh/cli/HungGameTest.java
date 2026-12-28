package com.gtnewhorizons.marionettenh.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import com.gtnewhorizons.marionettenh.cli.launch.Launcher;
import com.gtnewhorizons.marionettenh.command.CommandSpec;
import com.gtnewhorizons.marionettenh.command.CommandTable;
import com.gtnewhorizons.marionettenh.session.ControlFile;
import com.gtnewhorizons.marionettenh.util.Json;

/** A game whose whole process has stopped: its port is open, but nothing takes the connections. */
@Timeout(60)
class HungGameTest {

    @TempDir
    File dir;
    private Process game;
    private final List<Socket> queued = new ArrayList<>();

    /** The game, in a JVM of its own since stop kills it. */
    public static void main(String[] args) throws Exception {
        try (ServerSocket socket = new ServerSocket(0, 2, InetAddress.getLoopbackAddress())) {
            ControlFileWriter.write(new File(args[0]), socket.getLocalPort());
            Thread.sleep(120_000);
        }
    }

    private static final class ControlFileWriter {

        static void write(File gameDir, int port) throws Exception {
            String pid = java.lang.management.ManagementFactory.getRuntimeMXBean()
                .getName();
            Map<String, Object> json = new LinkedHashMap<>();
            json.put("port", (long) port);
            json.put("token", "t");
            json.put("gameDir", gameDir.getPath());
            json.put("pid", Long.parseLong(pid.substring(0, pid.indexOf('@'))));
            File file = ControlFile.location(gameDir);
            file.getParentFile()
                .mkdirs();
            File temp = new File(file.getPath() + ".tmp");
            java.nio.file.Files.write(
                temp.toPath(),
                Json.write(json)
                    .getBytes("UTF-8"));
            java.nio.file.Files.move(temp.toPath(), file.toPath());
        }
    }

    @BeforeEach
    void start() throws Exception {
        boolean windows = File.separatorChar == '\\';
        game = new ProcessBuilder(
            new File(System.getProperty("java.home"), windows ? "bin/java.exe" : "bin/java").getPath(),
            "-cp",
            System.getProperty("java.class.path"),
            HungGameTest.class.getName(),
            dir.getPath()).inheritIO()
                .start();
        while (!ControlFile.location(dir)
            .isFile()) {
            assertTrue(game.isAlive());
            Thread.sleep(20);
        }
    }

    @AfterEach
    void end() throws Exception {
        for (Socket socket : queued) socket.close();
        game.destroyForcibly();
    }

    /** What a few minutes of commands sent to a hung game leave behind: a queue with no room for another connection. */
    private void fillTheQueue() throws Exception {
        int port = ControlFile.read(ControlFile.location(dir)).port;
        for (int i = 0; i < 200; i++) {
            Socket socket = new Socket();
            queued.add(socket);
            try {
                socket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 300);
            } catch (java.io.IOException e) {
                // Timed out, or reset on a Mac
                return;
            }
        }
        org.junit.jupiter.api.Assumptions.assumeTrue(false, "this system's queue never fills");
    }

    private Map<String, Object> call(String command, String... args) throws Exception {
        CommandSpec spec = CommandTable.get(command);
        Map<String, Object> raw = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i += 2) raw.put(args[i], args[i + 1]);
        try (Targets targets = new Targets(dir.getPath(), 2_000)) {
            return targets.call(null, spec, spec.validate(raw));
        }
    }

    @Test
    void aFullQueueIsStillARunningGame() throws Exception {
        assertTrue(Launcher.portTaken(dir));
        fillTheQueue();
        assertTrue(Launcher.portTaken(dir), "timing out isn't being refused");
        Map<String, Object> reply = call("state");
        assertEquals("not_answering", ((Map<?, ?>) reply.get("error")).get("code"), Json.write(reply));
        game.destroyForcibly()
            .waitFor(10, TimeUnit.SECONDS);
        assertFalse(Launcher.portTaken(dir));
    }

    /** What a Mac does now and then with a full queue: the connection opens and breaks a moment later. */
    @Test
    void connectionsThatBreakAreStillARunningGame(@TempDir File other) throws Exception {
        try (ServerSocket breaking = new ServerSocket(0, 50, InetAddress.getLoopbackAddress())) {
            Thread thread = new Thread(() -> {
                try {
                    while (true) {
                        Socket socket = breaking.accept();
                        socket.setSoLinger(true, 0);
                        socket.close();
                    }
                } catch (java.io.IOException e) {
                    // the test is over
                }
            });
            thread.setDaemon(true);
            thread.start();
            new ControlFile(breaking.getLocalPort(), "t", other).write();
            CommandSpec state = CommandTable.get("state");
            try (Targets targets = new Targets(other.getPath(), 2_000)) {
                Map<String, Object> reply = targets.call(null, state, state.validate(new LinkedHashMap<>()));
                assertEquals("not_answering", ((Map<?, ?>) reply.get("error")).get("code"), Json.write(reply));
            }
        }
    }

    @Test
    void stopKillsItEvenWithAFullQueue() throws Exception {
        fillTheQueue();
        Map<String, Object> reply = call("stop", "timeout", "1");
        assertEquals(Boolean.TRUE, ((Map<?, ?>) reply.get("result")).get("forced"), Json.write(reply));
        assertTrue(game.waitFor(10, TimeUnit.SECONDS));
    }

    @Test
    void launchWithRestartReplacesIt() throws Exception {
        Map<String, Object> reply = call("launch", "restart", "true", "command", "exit 3", "timeout", "50");
        // The command here is no game, so launch gets as far as seeing it end
        assertEquals("exited", ((Map<?, ?>) reply.get("error")).get("code"), Json.write(reply));
        assertFalse(game.isAlive());
    }

    @Test
    void aJvmThatOnlyHasADeadGamesPidIsNoGame() throws Exception {
        ControlFile old = ControlFile.read(ControlFile.location(dir));
        int free;
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            free = socket.getLocalPort();
        }
        // The game crashed and its pid now belongs to this JVM, which never had the game's port
        String text = new String(
            java.nio.file.Files.readAllBytes(
                ControlFile.location(dir)
                    .toPath()),
            "UTF-8");
        java.nio.file.Files.write(
            ControlFile.location(dir)
                .toPath(),
            text.replace(String.valueOf(old.port), String.valueOf(free))
                .getBytes("UTF-8"));
        Map<String, Object> state = call("state");
        assertEquals("not_running", ((Map<?, ?>) state.get("error")).get("code"), Json.write(state));
        Map<String, Object> reply = call("stop", "timeout", "1");
        assertEquals(Boolean.FALSE, ((Map<?, ?>) reply.get("result")).get("stopped"), Json.write(reply));
        assertTrue(game.isAlive());
    }
}
