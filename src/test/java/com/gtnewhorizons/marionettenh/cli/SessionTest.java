package com.gtnewhorizons.marionettenh.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gtnewhorizons.marionettenh.util.Json;

class SessionTest {

    /** Runs a session with no game behind it and gives back its exit code and the replies it printed. */
    private static Object[] session(File dir, String stdin, String... options) throws Exception {
        InputStream before = System.in;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            System.setIn(new ByteArrayInputStream(stdin.getBytes(StandardCharsets.UTF_8)));
            List<String> args = new ArrayList<>(Arrays.asList("--dir", dir.getPath(), "session"));
            args.addAll(Arrays.asList(options));
            int code = new Main(new PrintStream(bytes, true, "UTF-8")).run(args);
            List<Map<String, Object>> replies = new ArrayList<>();
            for (String line : new String(bytes.toByteArray(), StandardCharsets.UTF_8).split("\r?\n")) {
                if (!line.trim()
                    .isEmpty()) replies.add(asMap(Json.parse(line)));
            }
            return new Object[] { code, replies };
        } finally {
            System.setIn(before);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        return (Map<String, Object>) value;
    }

    private static Object code(Map<String, Object> reply) {
        return asMap(reply.get("error")).get("code");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> replies(Object[] run) {
        return (List<Map<String, Object>>) run[1];
    }

    @Test
    void repliesSayWhichLineTheyAnswer(@TempDir File dir) throws Exception {
        List<Map<String, Object>> replies = replies(
            session(dir, "# a comment\nfrobnicate\n\nstate --nonsense 1\nstate --fields\n", "--keep-going"));
        List<Long> lines = new ArrayList<>();
        for (Map<String, Object> reply : replies) lines.add(((Number) reply.get("line")).longValue());
        assertEquals(Arrays.asList(2L, 4L, 5L), lines);
    }

    @Test
    void stopsAtTheFirstFailure(@TempDir File dir) throws Exception {
        Object[] run = session(dir, "frobnicate\nnever-reached\nexpect --ok true\n");
        assertEquals(1, run[0]);
        List<Map<String, Object>> replies = replies(run);
        assertEquals(2, replies.size(), String.valueOf(replies));
        assertEquals("unknown_command", code(replies.get(0)));
        Map<String, Object> stop = asMap(
            replies.get(1)
                .get("error"));
        assertEquals("session_stopped", stop.get("code"));
        assertEquals(1L, ((Number) stop.get("line")).longValue());
        assertEquals("frobnicate", stop.get("command"));
    }

    @Test
    void anExpectRightAfterAFailureDecides(@TempDir File dir) throws Exception {
        // The failure was wanted, so it carries on to the next line.
        Object[] run = session(
            dir,
            "frobnicate\nexpect --ok false\nexpect --path error.code --equals unknown_command\n");
        assertEquals(0, run[0], String.valueOf(replies(run)));
        assertEquals(3, replies(run).size());
        // Not wanted after all: it stops at the expect.
        run = session(dir, "frobnicate\nexpect --ok true\nfrobnicate\n");
        assertEquals(1, run[0]);
        List<Map<String, Object>> replies = replies(run);
        assertEquals("expect_failed", code(replies.get(1)));
        assertEquals(
            2L,
            ((Number) asMap(
                replies.get(2)
                    .get("error")).get("line")).longValue());
    }

    @Test
    void keepGoingRunsEverything(@TempDir File dir) throws Exception {
        Object[] run = session(dir, "frobnicate\n--nope\nexpect --ok false\n\nfrobnicate\n", "--keep-going");
        assertEquals(1, run[0]);
        List<Map<String, Object>> replies = replies(run);
        assertEquals(4, replies.size(), String.valueOf(replies));
        for (Map<String, Object> reply : replies) {
            assertFalse(reply.get("error") != null && "session_stopped".equals(code(reply)));
        }
    }

    @Test
    void aCleanSessionExitsZero(@TempDir File dir) throws Exception {
        Object[] run = session(dir, "frobnicate\nexpect --ok false\n");
        assertEquals(0, run[0]);
    }

    @Test
    void expectLinesAreSpotted() {
        assertTrue(Main.isExpect("expect --ok false"));
        assertTrue(Main.isExpect("@server expect --path x"));
        assertFalse(Main.isExpect("state"));
        assertFalse(Main.isExpect(""));
    }

    @Test
    void aFailureSnapshotIsSmall() {
        Map<String, Object> player = new LinkedHashMap<>();
        player.put("name", "Developer");
        player.put("x", 965.512345);
        player.put("y", 5.620000004768372);
        player.put("z", -598.5);
        player.put("yaw", 12.3456);
        player.put("pitch", 45.0);
        player.put("health", 20.0);
        player.put("hotbarSlot", 0L);
        Map<String, Object> held = new LinkedHashMap<>();
        held.put("id", "minecraft:stone");
        held.put("count", 64L);
        player.put("held", held);
        player.put("gameMode", "creative");
        player.put("target", null);
        Map<String, Object> world = new LinkedHashMap<>();
        world.put("dimension", 0L);
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("screen", "net.minecraft.client.gui.GuiChat");
        state.put("fps", 120L);
        state.put("world", world);
        state.put("player", player);
        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("ok", Boolean.TRUE);
        reply.put("result", state);
        Map<String, Object> context = Targets.context(reply);
        assertEquals(
            "{\"screen\":\"net.minecraft.client.gui.GuiChat\",\"dim\":0,\"player\":{\"x\":965.51,\"y\":5.62,"
                + "\"z\":-598.5,\"yaw\":12.3,\"pitch\":45.0,\"gameMode\":\"creative\",\"health\":20.0,"
                + "\"held\":\"minecraft:stone\"},\"target\":null}",
            Json.write(context));
        reply.put("ok", Boolean.FALSE);
        assertNull(Targets.context(reply));
    }

    @Test
    void onlyActionsWaitsAndExpectsGetOne() {
        Map<String, Object> failed = new LinkedHashMap<>();
        failed.put("ok", Boolean.FALSE);
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("code", "wrong_target");
        failed.put("error", error);
        assertTrue(Targets.wantsContext("use", failed));
        assertTrue(Targets.wantsContext("wait-for", failed));
        assertTrue(Targets.wantsContext("expect", failed));
        assertFalse(Targets.wantsContext("state", failed));
        error.put("code", "command_failed");
        assertFalse(Targets.wantsContext("chat", failed));
        error.put("code", "timeout");
        error.put("context", new LinkedHashMap<>());
        assertFalse(Targets.wantsContext("use", failed), "only once");
    }

    @Test
    void quietPrintsOnlyFailuresAndASummary(@TempDir File dir) throws Exception {
        Object[] run = session(dir, "frobnicate\nexpect --ok false\nexpect --ok false --fields held\n", "--quiet");
        assertEquals(0, run[0]);
        List<Map<String, Object>> replies = replies(run);
        // The wanted failure, the line that asked for a field, and the summary.
        assertEquals(3, replies.size(), String.valueOf(replies));
        assertEquals("unknown_command", code(replies.get(0)));
        assertEquals("{\"line\":3,\"ok\":true,\"result\":{\"held\":true}}", Json.write(replies.get(1)));
        assertEquals(
            3L,
            ((Number) asMap(
                replies.get(2)
                    .get("result")).get("commands")).longValue());
    }

    @Test
    void quietWithFailuresEndsWithACount(@TempDir File dir) throws Exception {
        Object[] run = session(dir, "frobnicate\nfrobnicate\n", "--quiet", "--keep-going");
        assertEquals(1, run[0]);
        List<Map<String, Object>> replies = replies(run);
        assertEquals(3, replies.size(), String.valueOf(replies));
        assertEquals("session_failed", code(replies.get(2)));
        assertEquals(
            2L,
            ((Number) asMap(
                replies.get(2)
                    .get("error")).get("failures")).longValue());
    }

    @Test
    void fieldsPickPathsFromTheResult() {
        Map<String, Object> player = new LinkedHashMap<>();
        player.put("x", 1.5);
        player.put("held", null);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("screen", "GuiChest");
        result.put("player", player);
        result.put("fps", 120L);
        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("id", 4L);
        reply.put("ok", Boolean.TRUE);
        reply.put("result", result);
        List<String> tokens = new ArrayList<>(
            Arrays.asList("--x", "1", "--fields", "screen,player.x, player.held,nope"));
        List<String> paths = Fields.take(tokens);
        assertEquals(Arrays.asList("--x", "1"), tokens);
        assertEquals(
            "{\"ok\":true,\"result\":{\"screen\":\"GuiChest\",\"player.x\":1.5,\"player.held\":null},\"missing\":[\"nope\"]}",
            Json.write(Fields.pick(reply, paths)));
        assertEquals(Arrays.asList("result.fps"), Fields.take(new ArrayList<>(Arrays.asList("--fields=result.fps"))));
        // A failure is printed whole.
        Map<String, Object> failed = new LinkedHashMap<>();
        failed.put("ok", Boolean.FALSE);
        failed.put("error", new LinkedHashMap<>());
        assertTrue(Fields.pick(failed, paths) == failed);
    }

    @Test
    void fieldsInARunAndBeforeTheCommand(@TempDir File dir) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int code = new Main(new PrintStream(bytes, true, "UTF-8"))
            .run(new ArrayList<>(Arrays.asList("--dir", dir.getPath(), "--fields", "screen", "state")));
        // No game, so it fails, and a failure prints whole.
        assertEquals(1, code);
        assertTrue(new String(bytes.toByteArray(), StandardCharsets.UTF_8).contains("\"error\""));
        bytes.reset();
        code = new Main(new PrintStream(bytes, true, "UTF-8"))
            .run(new ArrayList<>(Arrays.asList("--dir", dir.getPath(), "state", "--fields")));
        assertEquals(1, code);
        assertTrue(new String(bytes.toByteArray(), StandardCharsets.UTF_8).contains("bad_args"));
    }
}
